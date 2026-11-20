package com.mhaefele.gridiron.integration

import com.mhaefele.gridiron.api.ai.training.TrainingScenarios
import com.mhaefele.gridiron.integration.support.BaseApiTest
import com.mhaefele.gridiron.model.TrainingDrillStatus
import com.mhaefele.gridiron.model.TrainingScenarioEnum
import com.mhaefele.gridiron.shared.CoachControl
import com.mhaefele.gridiron.shared.TeamSide
import com.mhaefele.gridiron.shared.TrainingEpisodeMode
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import org.springframework.beans.factory.annotation.Autowired
import java.util.stream.Stream

/**
 * Exposure-only drills ([AbstractTrainingScenario.hasPassingLessonPath] == false): walk
 * ``softMaskLegal`` rows while any exist. No PASS / DISTRACTED assertions yet — smoke that the
 * episode opens and soft-mask sampling does not crash. Strengthen as exposure contracts firm up.
 *
 * Lesson-path drills stay in [TrainingScenarioPassingPathTest].
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class TrainingScenarioSoftMaskWalkTest : BaseApiTest() {

    @Autowired
    private lateinit var trainingScenarios: TrainingScenarios

    @BeforeEach
    fun randomDice() {
        dice.usePassThrough()
    }

    @ParameterizedTest(name = "{0} d{1}")
    @MethodSource("exposureDifficulties")
    fun `softMask walk does not crash`(scenario: TrainingScenarioEnum, difficulty: Int) {
        withRandomDiceRetries {
            val created = api.createScenarioMatch(
                scenarioMatchRequest(
                    scenario = scenario,
                    difficulty = difficulty,
                    episodeMode = TrainingEpisodeMode.EVAL,
                    awayControlledBy = CoachControl.HUMAN,
                ),
            )
            matchId = created.matchId
            var steps = 0
            while (steps < 16) {
                val current = loadMatch(matchId)
                if (!current.trainingEpisode!!.drillStatus.isInProgress) break
                if (current.currentTurnState.activeCoach != TeamSide.HOME) break
                val step = api.aiStep(matchId, forSeat = TeamSide.HOME)
                val soft = step.harness.legalRows.filter { it.softMaskLegal }
                if (soft.isEmpty()) break
                api.play(matchId, soft.first().action.id)
                steps++
            }
        }
    }

    fun exposureDifficulties(): Stream<Arguments> =
        TrainingScenarioEnum.entries
            .filter { !trainingScenarios.implementation(it).hasPassingLessonPath }
            .flatMap { scenario -> (0..5).map { difficulty -> Arguments.of(scenario, difficulty) } }
            .stream()
}
