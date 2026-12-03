package com.mhaefele.gridiron.integration

import com.mhaefele.gridiron.api.ai.training.TrainingScenarios
import com.mhaefele.gridiron.api.dto.response.LegalAction
import com.mhaefele.gridiron.game.opponent.lookahead.LookaheadOpponentStrategy
import com.mhaefele.gridiron.game.opponent.lookahead.LookaheadScorer
import com.mhaefele.gridiron.integration.support.BaseApiTest
import com.mhaefele.gridiron.model.MatchState
import com.mhaefele.gridiron.model.TrainingScenarioEnum
import com.mhaefele.gridiron.shared.CoachControl
import com.mhaefele.gridiron.shared.TeamSide
import com.mhaefele.gridiron.shared.TrainingEpisodeMode
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import java.util.stream.Stream

/**
 * Invariant: non-proxy drills with [TrainingScenarios.lookaheadSolveEval] true — real
 * [LookaheadOpponentStrategy] must [MatchState.isTrainingLessonPass] within
 * [TrainingScenarios.expectedBudgetedActions] (same oracle as expert export).
 *
 * Done / PASS come from [MatchState] stamps — do not poke `drillStatus` here.
 * [TrainingScenarios.lookaheadSolveEval] false → still choose→submit; do **not** require PASS.
 *
 * Placement + playthrough RNG is live ([BaseApiTest.withRandomDiceRetries]).
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class TrainingScenarioLookaheadTest : BaseApiTest() {
    private val log = LoggerFactory.getLogger(javaClass)

    @Autowired
    private lateinit var trainingScenarios: TrainingScenarios

    @Autowired
    private lateinit var lookahead: LookaheadOpponentStrategy

    @BeforeEach
    fun randomDice() {
        dice.usePassThrough()
    }

    @ParameterizedTest(name = "{0} d{1}")
    @MethodSource("scenarioDifficulties")
    fun `lookahead plays every non-proxy scenario`(scenario: TrainingScenarioEnum, difficulty: Int) {
        withRandomDiceRetries {
            val requirePass = trainingScenarios.lookaheadSolveEval(scenario)
            val created = api.createScenarioMatch(
                scenarioMatchRequest(
                    scenario = scenario,
                    difficulty = difficulty,
                    episodeMode = TrainingEpisodeMode.EVAL,
                    awayControlledBy = CoachControl.COMPUTER,
                ),
            )
            matchId = created.matchId
            log.info(
                "Starting claim cards: {}",
                created.snapshot.gameState.challenges.activeSlots.joinToString { it?.challengeCondition?.toString() ?: "empty" },
            )
            var current = loadMatch(created.matchId)
            val maxBudgeted = trainingScenarios.expectedBudgetedActions(scenario)
            var budgeted = 0
            var steps = 0
            var submits = 0
            var deferredFailure: String? = null
            val highNotes = mutableListOf<String>()
            while (steps < 48) {
                if (current.isTrainingLessonFinished()) break
                if (!current.isTrainingLessonInProgress()) break
                steps++
                val beforeActions = current.currentTurnState.actionsRemaining
                val beforeCards = current.progress.homeChallengeCards
                val beforePoints = LookaheadScorer.points(current, TeamSide.HOME)
                val legals = api.legalActions(created.matchId)
                val chosen = lookahead.chooseActionForTest(current, legals)
                val pick = chosen.action
                noteDecisiveSearch(highNotes, chosen.search, pick)
                api.play(created.matchId, pick)
                current = loadMatch(created.matchId)
                submits++
                val afterPoints = LookaheadScorer.points(current, TeamSide.HOME)
                if (afterPoints > beforePoints) {
                    highNotes +=
                        "banked +${afterPoints - beforePoints} pts ($beforePoints→$afterPoints) after ${describePick(pick)}"
                }
                if (current.isTrainingLessonPass()) {
                    deferredFailure = null
                    break
                }
                if (current.currentTurnState.actionsRemaining < beforeActions || current.progress.homeChallengeCards > beforeCards) {
                    budgeted++
                    // Path-length budget only — score-oracle BlindSpot has no passing path.
                    if (requirePass && trainingScenarios.hasPassingLessonPath(scenario) && budgeted > maxBudgeted && deferredFailure == null) {
                        deferredFailure =
                            "$scenario d$difficulty: used $budgeted/$maxBudgeted budgeted actions\n" + "Remaining challenge claims: ${current.cards.activeChallengeClaims()}"
                    }
                }
            }
            assertThat(submits).isGreaterThan(0)
            if (requirePass && deferredFailure == null && !current.isTrainingLessonPass()) {
                deferredFailure =
                    "$scenario d$difficulty: expected lesson PASS, finished=${current.isTrainingLessonFinished()} " + "terminal=${current.trainingTerminal()} " + "why=${current.trainingOutcomeWhy()}\n" + "Remaining challenge claims: ${current.cards.activeChallengeClaims()}"
            }
            if (deferredFailure != null) {
                val highs =
                    if (highNotes.isEmpty()) ""
                    else "\nHigh EV while missing the lesson:\n" + highNotes.joinToString("\n") { "  - $it" }
                error("$deferredFailure$highs\n${getDomainEventsString(created.matchId)}")
            }
            if (requirePass) {
                check(steps <= 48) { "$scenario d$difficulty: too many Lookahead steps\n${getDomainEventsString(created.matchId)}" }
                assertThat(current.isTrainingLessonPass()).isTrue()
            }
        }
    }

    private fun noteDecisiveSearch(highNotes: MutableList<String>, search: LookaheadOpponentStrategy.SearchScores, pick: LegalAction) {
        if (!search.decisive) return
        highNotes +=
            "LA leaf baseline=${"%.1f".format(search.baseline)} best=${"%.1f".format(search.bestScore)} " + "(+${"%.1f".format(search.bestScore - search.baseline)}) pick=${describePick(pick)}"
    }

    private fun describePick(pick: LegalAction): String =
        when (pick) {
            is LegalAction.ReplaceChallenge -> "Replace(slot=${pick.slotIndex}, discard=${pick.claimCondition})"
            is LegalAction.Run              -> "Run(${pick.playerId.value}→${pick.path.squares.last()}${pick.ballEncounter?.let { "/$it" } ?: ""})"
            is LegalAction.Mark             -> "Mark(${pick.playerId.value}→${pick.path.squares.last()})"
            is LegalAction.Throw            -> "Throw(${pick.playerId.value}→${pick.target.destination})"
            is LegalAction.Block            -> "Block(${pick.playerId.value}@${pick.destination})"
            else                            -> pick::class.simpleName ?: pick.toString()
        }

    fun scenarioDifficulties(): Stream<Arguments> =
        TrainingScenarioEnum.entries
            .filter { trainingScenarios.difficultyProxy(it) == null }
            .flatMap { scenario -> (0..5).map { difficulty -> Arguments.of(scenario, difficulty) } }
            .stream()
}
