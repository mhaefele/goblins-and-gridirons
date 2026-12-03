package com.mhaefele.gridiron.integration

import com.mhaefele.gridiron.api.ai.training.TrainingScenarios
import com.mhaefele.gridiron.integration.support.BaseApiTest
import com.mhaefele.gridiron.integration.support.MatchTestDice
import com.mhaefele.gridiron.model.TrainingDrillResult
import com.mhaefele.gridiron.model.TrainingDrillStatus
import com.mhaefele.gridiron.model.TrainingScenarioEnum
import com.mhaefele.gridiron.shared.CoachControl
import com.mhaefele.gridiron.shared.LegalActionId
import com.mhaefele.gridiron.shared.MatchId
import com.mhaefele.gridiron.shared.TeamSide
import com.mhaefele.gridiron.shared.TrainingEpisodeMode
import com.mhaefele.gridiron.shared.TurnPhase
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import org.springframework.beans.factory.annotation.Autowired
import java.util.UUID
import java.util.stream.Stream

/**
 * Lesson-path invariants for every drill with [AbstractTrainingScenario.hasPassingLessonPath]:
 *
 * 1. While [TrainingDrillStatus.ON_PATH], the harness menu always offers ≥1 ``passingLegal``.
 * 2. Every **opening** ``passingLegal`` can start a walk that reaches [TrainingDrillStatus.PASS].
 *    Any draw final ([TrainingDrillResult.DRAW]) is allowed only for [DRAW_OK_ON_PATH_WALK] — dice can
 *    derail mid-path without a completing last-click PASS. Re-seed per first row; later steps
 *    pick a random ``passingLegal``.
 *
 * Runs once under each [WalkDice] for the **walk only** (create/placement stays on reset dice).
 *
 * Exposure-only boards live in [TrainingScenarioSoftMaskWalkTest].
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class TrainingScenarioPassingPathTest : BaseApiTest() {

    @Autowired
    private lateinit var trainingScenarios: TrainingScenarios

    @ParameterizedTest(name = "{0} d{1} {2}")
    @MethodSource("scenarioDifficulties")
    fun `passingLegal path reaches drill PASS`(
        scenario: TrainingScenarioEnum,
        difficulty: Int,
        walkDice: WalkDice,
    ) {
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
        val openingState = loadMatch(created.matchId)
        val openingStep = api.aiStep(matchId, forSeat = TeamSide.HOME)
        val openingPassing = openingStep.harness.legalRows.filter { it.passingLegal }
        assertThat(openingPassing)
            .withFailMessage(
                "$scenario d$difficulty $walkDice: no opening passingLegal " + "(kinds=${openingStep.harness.legalRows.map { it.action::class.simpleName }})\n" + getDomainEventsString(matchId),)
            .isNotEmpty()

        for (first in openingPassing) {
            // New id per branch — seedMatch(state) keeps state.id and would pile events / confuse dumps.
            matchId = seedMatch(openingState.copy(id = MatchId(UUID.randomUUID().toString())))
            walkDice.arm(dice)
            walkPassingPath(
                scenario = scenario,
                difficulty = difficulty,
                walkDice = walkDice,
                scriptExpectedBudget = script.expectedBudgetedActions,
                firstActionId = first.action.id,
            )
        }
    }

    private fun walkPassingPath(
        scenario: TrainingScenarioEnum,
        difficulty: Int,
        walkDice: WalkDice,
        scriptExpectedBudget: Int,
        firstActionId: LegalActionId,
    ) {
        var current = loadMatch(matchId)
        var steps = 0
        var playedFirst = false
        val drawOk = scenario in DRAW_OK_ON_PATH_WALK
        while (current.trainingEpisode!!.drillStatus.isInProgress) {
            check(++steps <= 32) { "$scenario d$difficulty $walkDice first=$firstActionId: too many steps without PASS\n${getDomainEventsString(matchId)}" }
            if (current.currentTurnState.activeCoach != TeamSide.HOME) {
                check(drawOk) { "$scenario d$difficulty $walkDice first=$firstActionId: HOME lost the turn before PASS\n${getDomainEventsString(matchId)}" }
                break
            }
            if (current.currentTurnState.phase == TurnPhase.PLAYER_ACTION) {
                val used = current.currentTurnState.actionsThisTurn.count { !it.isFree }
                check(used <= scriptExpectedBudget) { "$scenario d$difficulty $walkDice first=$firstActionId: used $used/$scriptExpectedBudget budgeted actions without PASS\n${getDomainEventsString(matchId)}" }
            }
            val status = current.trainingEpisode!!.drillStatus
            check(status != TrainingDrillStatus.OFF_PATH) { "$scenario d$difficulty $walkDice first=$firstActionId: left the passing track while walking only passingLegal\n${getDomainEventsString(matchId)}" }
            val step = api.aiStep(matchId, forSeat = TeamSide.HOME)
            current = loadMatch(matchId)
            if (!current.trainingEpisode!!.drillStatus.isInProgress) break
            val passing = step.harness.legalRows.filter { it.passingLegal }
            if (current.trainingEpisode!!.drillStatus == TrainingDrillStatus.ON_PATH) {
                assertThat(passing)
                    .withFailMessage(
                        "$scenario d$difficulty $walkDice first=$firstActionId: no passingLegal while ON_PATH " + "(kinds=${step.harness.legalRows.map { it.action::class.simpleName }})\n" + getDomainEventsString(matchId),)
                    .isNotEmpty()
            }
            if (passing.isEmpty()) break
            if (!playedFirst) {
                assertThat(passing.map { it.action.id })
                    .withFailMessage(
                        "$scenario d$difficulty $walkDice: opening menu missing first action $firstActionId\n" + getDomainEventsString(matchId),)
                    .contains(firstActionId)
                api.play(matchId, firstActionId)
                playedFirst = true
            } else {
                api.play(matchId, passing.random().action.id)
            }
            current = loadMatch(matchId)
        }
        val finalStatus = current.trainingEpisode!!.drillStatus
        if (drawOk) {
            assertThat(finalStatus)
                .withFailMessage(
                    "$scenario d$difficulty $walkDice first=$firstActionId: expected PASS or a draw final " +
                        "after following passingLegal (was $finalStatus, steps=$steps)\n" + getDomainEventsString(matchId),
                )
                .satisfiesAnyOf(
                    { assertThat(it).isEqualTo(TrainingDrillStatus.PASS) },
                    { assertThat(it!!.result).isEqualTo(TrainingDrillResult.DRAW) },
                )
        } else {
            assertThat(finalStatus)
                .withFailMessage(
                    "$scenario d$difficulty $walkDice first=$firstActionId: expected PASS after following passingLegal " + "(was $finalStatus, steps=$steps)\n" + getDomainEventsString(matchId),)
                .isEqualTo(TrainingDrillStatus.PASS)
        }
        assertThat(steps).isGreaterThan(0)
    }

    fun scenarioDifficulties(): Stream<Arguments> =
        TrainingScenarioEnum.entries
            .filter { trainingScenarios.implementation(it).hasPassingLessonPath }
            .flatMap { scenario ->
                (0..5).flatMap { difficulty ->
                    WalkDice.entries.map { walkDice -> Arguments.of(scenario, difficulty, walkDice) }
                }
            }
            .stream()

    private companion object {
        /** Mid-path dice can pollute without a completing PASS — draw is an acceptable walk end. */
        val DRAW_OK_ON_PATH_WALK = setOf(
            TrainingScenarioEnum.CLAIM_CLEAN_SWEEP,
            TrainingScenarioEnum.CLAIM_ALL_HANDS,
            // Sidestep→Run→Mark chain; AWESOME/TERRIBLE mid-path can still bank a wrong-lesson draw.
            TrainingScenarioEnum.CLAIM_STAR_TURN,
        )
    }
}

/** Forever-supply for the path walk only — [MatchTestDice.useAwesome] / [MatchTestDice.useTerrible]. */
enum class WalkDice {
    AWESOME,
    TERRIBLE,
    ;

    fun arm(dice: MatchTestDice) = when (this) {
        AWESOME  -> dice.useAwesome()
        TERRIBLE -> dice.useTerrible()
    }
}
