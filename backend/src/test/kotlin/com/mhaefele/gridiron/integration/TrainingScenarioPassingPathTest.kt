package com.mhaefele.gridiron.integration

import com.mhaefele.gridiron.api.ai.training.TrainingScenarios
import com.mhaefele.gridiron.integration.support.BaseApiTest
import com.mhaefele.gridiron.model.TrainingDrillStatus
import com.mhaefele.gridiron.model.TrainingScenarioEnum
import com.mhaefele.gridiron.shared.CoachControl
import com.mhaefele.gridiron.shared.TeamSide
import com.mhaefele.gridiron.shared.TrainingEpisodeMode
import com.mhaefele.gridiron.shared.TurnPhase
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import org.springframework.beans.factory.annotation.Autowired
import java.util.stream.Stream

/**
 * Lesson-path invariants for every drill with [AbstractTrainingScenario.hasPassingLessonPath]:
 *
 * 1. While [TrainingDrillStatus.ON_PATH], the harness menu always offers ≥1 ``passingLegal``.
 * 2. Following only ``passingLegal`` rows eventually reaches [TrainingDrillStatus.PASS]
 *    (path-dried is allowed mid-walk only if the scenario still PASSes afterward).
 *
 * Exposure-only boards live in [TrainingScenarioSoftMaskWalkTest].
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class TrainingScenarioPassingPathTest : BaseApiTest() {

    @Autowired
    private lateinit var trainingScenarios: TrainingScenarios

    @BeforeEach
    fun randomDice() {
        dice.usePassThrough()
    }

    @ParameterizedTest(name = "{0} d{1}")
    @MethodSource("scenarioDifficulties")
    fun `passingLegal path reaches drill PASS`(scenario: TrainingScenarioEnum, difficulty: Int) {
        withRandomDiceRetries {
            val script = trainingScenarios.implementation(scenario)
            val created = api.createScenarioMatch(
                scenarioMatchRequest(
                    scenario = scenario,
                    difficulty = difficulty,
                    episodeMode = TrainingEpisodeMode.EVAL,
                    awayControlledBy = CoachControl.HUMAN,
                ),
            )
            matchId = created.matchId
            var current = loadMatch(created.matchId)
            var steps = 0
            while (current.trainingEpisode!!.drillStatus.isInProgress) {
                check(++steps <= 32) { "$scenario d$difficulty: too many steps without PASS\n${getDomainEventsString(matchId)}" }
                check(current.currentTurnState.activeCoach == TeamSide.HOME) { "$scenario d$difficulty: HOME lost the turn before PASS\n${getDomainEventsString(matchId)}" }
                if (current.currentTurnState.phase == TurnPhase.PLAYER_ACTION) {
                    val used = current.currentTurnState.actionsThisTurn.count { !it.isFree }
                    check(used <= script.expectedBudgetedActions) { "$scenario d$difficulty: used $used/${script.expectedBudgetedActions} budgeted actions without PASS\n${getDomainEventsString(matchId)}" }
                }
                val status = current.trainingEpisode!!.drillStatus
                check(status != TrainingDrillStatus.OFF_PATH) { "$scenario d$difficulty: left the passing track while walking only passingLegal\n${getDomainEventsString(matchId)}" }
                val step = api.aiStep(matchId, forSeat = TeamSide.HOME)
                current = loadMatch(matchId)
                if (!current.trainingEpisode!!.drillStatus.isInProgress) break
                val passing = step.harness.legalRows.filter { it.passingLegal }
                if (current.trainingEpisode!!.drillStatus == TrainingDrillStatus.ON_PATH) {
                    assertThat(passing)
                        .withFailMessage(
                            "$scenario d$difficulty: no passingLegal while ON_PATH " + "(kinds=${step.harness.legalRows.map { it.action::class.simpleName }})\n" + getDomainEventsString(matchId),)
                        .isNotEmpty()
                }
                if (passing.isEmpty()) break
                api.play(matchId, passing.first().action.id)
                current = loadMatch(matchId)
            }
            assertThat(current.trainingEpisode!!.drillStatus)
                .withFailMessage(
                    "$scenario d$difficulty: expected PASS after following passingLegal " + "(was ${current.trainingEpisode!!.drillStatus}, steps=$steps)\n" + getDomainEventsString(matchId),)
                .isEqualTo(TrainingDrillStatus.PASS)
            assertThat(steps).isGreaterThan(0)
        }
    }

    fun scenarioDifficulties(): Stream<Arguments> =
        TrainingScenarioEnum.entries
            .filter { trainingScenarios.implementation(it).hasPassingLessonPath }
            .flatMap { scenario -> (0..5).map { difficulty -> Arguments.of(scenario, difficulty) } }
            .stream()
}
