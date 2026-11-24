package com.mhaefele.gridiron.api.ai.training.bank

import com.mhaefele.gridiron.api.ai.training.AbstractTrainingScenario
import com.mhaefele.gridiron.api.ai.training.TrainingScenarios
import com.mhaefele.gridiron.api.ai.training.claim.ClaimFillerSelector
import com.mhaefele.gridiron.api.ai.training.claim.scenario.ClaimCleanSweepTrainingScenario
import com.mhaefele.gridiron.api.dto.response.LegalAction
import com.mhaefele.gridiron.game.legalmoves.LegalMovesGenerator
import com.mhaefele.gridiron.game.turn.MatchActionRunner
import com.mhaefele.gridiron.game.turn.MatchMutator
import com.mhaefele.gridiron.model.MatchDiceScript
import com.mhaefele.gridiron.model.MatchState
import com.mhaefele.gridiron.model.TrainingDrillStatus
import com.mhaefele.gridiron.model.TrainingScenarioEnum
import com.mhaefele.gridiron.shared.TeamSide
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import kotlin.random.Random
import kotlin.reflect.KClass

/**
 * Offline seeded-dice expand — recursive eval into a [ScenarioBankExpandCache].
 *
 * Entry ([expand]) is the outline; [Eval.eval] is the recursion; [ScenarioBankMoveAccumulator]
 * and the cache own their jobs.
 */
@Component
class ScenarioBankExpander(
    private val trainingScenarios: TrainingScenarios,
    private val matchActionRunner: MatchActionRunner,
    private val legalMovesGenerator: LegalMovesGenerator,
    private val fingerprints: ScenarioBankFingerprints,
) {
    fun expand(opening: MatchState, diceSeed: ScenarioBankDiceSeed = ScenarioBankDiceSeed(Random.nextLong())): ScenarioBankOpeningRecord {
        val episode = requireNotNull(opening.trainingEpisode) { "ScenarioBankExpander requires trainingEpisode" }
        val cache = ScenarioBankExpandCache()
        val seededOpening = opening.copy(dice = MatchDiceScript.fromSeed(diceSeed.value))
        val eval = Eval(episode.scenario, episode.trainerSide, trainingScenarios.implementation(episode.scenario), cache)
        val rootOutcome = eval.eval(seededOpening, moveIndex = 0)
        check(rootOutcome is ScenarioBankExpandOutcome.Active) { "${episode.scenario.name} d${episode.difficulty}: opening is Dead under seeded dice" }
        return cache.toOpeningRecord(opening, diceSeed, eval.applyCount)
    }

    /** Per-opening recursion. Spring collaborators stay on the outer [@Component]. */
    private inner class Eval(
        private val scenario: TrainingScenarioEnum,
        private val trainerSide: TeamSide,
        private val script: AbstractTrainingScenario,
        private val cache: ScenarioBankExpandCache,
    ) {
        var applyCount: Int = 0
            private set

        fun eval(state: MatchState, moveIndex: Int): ScenarioBankExpandOutcome {
            val fingerprint = fingerprints.of(state)
            val key = ScenarioBankReachabilityKey(fingerprint, state.dice)
            cache.get(key)?.let { return it }

            terminalOutcome(state, moveIndex, fingerprint)?.let { terminal ->
                cache.put(key, terminal)
                return terminal
            }

            val moveAccumulator = ScenarioBankMoveAccumulator()
            for (legal in filteredLegals(state)) {
                logApply()
                val childState = matchActionRunner.play(state, legal)
                val childOutcome = eval(childState, moveIndex + 1)
                val heuristicPassing = trainingScenarios.isPassingScenarioMove(legal, state)
                // Keep/focus replace that still reaches PASS under this seed — lesson is “discard the
                // bait”; bank that opening would teach the wrong discard. Retry a new seat/seed.
                if (legal is LegalAction.ReplaceChallenge && !heuristicPassing && childOutcome is ScenarioBankExpandOutcome.Active) {
                    throw IllegalStateException(
                        "${scenario.name}: keep-replace ${legal.id} (slot=${legal.slotIndex} ${legal.claimCondition}) " + "still reaches PASS under seeded dice — discard opening",)
                }
                moveAccumulator.add(legal, heuristicPassing, childOutcome)
            }

            val outcome = if (moveAccumulator.containsWin()) {
                ScenarioBankExpandOutcome.Active(
                    moveIndex = moveIndex,
                    fingerprint = fingerprint,
                    lastBudgetedStep = script.budgetedActionsStillNeededForPass(state) == 1,
                    disagree = moveAccumulator.disagree(),
                    addPassing = moveAccumulator.nonHeuristicPasses(),
                    removePassing = moveAccumulator.heuristicFails(),
                )
            } else {
                ScenarioBankExpandOutcome.Dead
            }
            cache.put(key, outcome)
            return outcome
        }

        private fun terminalOutcome(
            state: MatchState,
            moveIndex: Int,
            fingerprint: ScenarioBankFingerprint,
        ): ScenarioBankExpandOutcome? {
            val drillStatus = state.trainingEpisode!!.drillStatus
            if (drillStatus == TrainingDrillStatus.PASS) {
                return ScenarioBankExpandOutcome.Active(
                    moveIndex = moveIndex,
                    fingerprint = fingerprint,
                    lastBudgetedStep = script.budgetedActionsStillNeededForPass(state) == 1,
                    disagree = ScenarioBankDisagreeBucket(),
                    addPassing = emptyList(),
                    removePassing = emptyList(),
                )
            }
            // CLOSED / DISTRACTED / other finals stick on play — trust status, do not re-derive turn/budget.
            if (!drillStatus.isInProgress) return ScenarioBankExpandOutcome.Dead
            val matchSession = MatchMutator(state)
            // Board expand stop — no menu to branch; not a lesson-grade signal.
            if (matchSession.matchOver || !matchSession.needsPlayerInput()) return ScenarioBankExpandOutcome.Dead
            return null
        }

        private fun filteredLegals(state: MatchState): List<LegalAction> {
            val annotated = ClaimFillerSelector.attachClaimHints(state, legalMovesGenerator.forActingCoach(state))
            var legals = annotated.sortedByDescending { trainingScenarios.isPassingScenarioMove(it, state) }
            // Star Turn lesson is one cast — only that player's rows (claim/replace/skip stay).
            if (scenario == TrainingScenarioEnum.CLAIM_STAR_TURN) {
                val starId = state.trainingEpisode?.starTurnStarId
                if (starId != null) {
                    legals = legals.filter { legal ->
                        legal !is LegalAction.PlayerLegalAction || legal.playerId == starId
                    }
                }
            }
            // Mid-action: keep full continuation menu (path squares, rerolls, …).
            if (state.currentTurnState.currentPlayerAction != null) return legals
            // Clean Sweep: each budgeted click banks a remaining trio title (replace/claim/skip stay).
            // Kind soup (Throw/Foul/every Run) is dead for PASS on this cast — do not DFS it.
            if (scenario == TrainingScenarioEnum.CLAIM_CLEAN_SWEEP) {
                // Claimable now: active ∩ TRIO. Unheld-but-off-tableau titles have no legal to expand.
                val claimableTrio = state.cards.activeChallengeClaims()
                    .filter { it in ClaimCleanSweepTrainingScenario.TRIO }
                    .toSet()
                return legals.filter { legal ->
                    legal is LegalAction.ClaimChallenge || legal is LegalAction.ReplaceChallenge || legal is LegalAction.Skip ||
                        legal.potentialChallengeClaims.any { it.claimCondition in claimableTrio }
                }
            }
            val allowedActionKinds: List<KClass<out LegalAction>>? = when (scenario) {
                TrainingScenarioEnum.CLAIM_KEEP_RUNNING -> listOf(LegalAction.Run::class)
                TrainingScenarioEnum.CLAIM_ALL_HANDS    -> listOf(LegalAction.Run::class, LegalAction.Mark::class, LegalAction.Block::class)
                TrainingScenarioEnum.CLAIM_STAR_TURN    -> listOf(LegalAction.Sidestep::class, LegalAction.Run::class, LegalAction.Mark::class, LegalAction.Block::class)
                else                                    -> null
            }
            if (allowedActionKinds == null) return legals
            // Coach-select / claim / replace: restrict budgeted kinds; keep claim|replace|skip prompts.
            return legals.filter { legal ->
                legal is LegalAction.ClaimChallenge || legal is LegalAction.ReplaceChallenge || legal is LegalAction.Skip ||
                    allowedActionKinds.any { it.isInstance(legal) }
            }
        }

        private fun logApply() {
            check(++applyCount <= MAX_APPLIES) { "${scenario.name}: bank expand exceeded $MAX_APPLIES applies" }
            if (applyCount % 50_000 == 0) {
                log.info("scenario-bank expand {} applies={}", scenario.name, applyCount)
            }
        }
    }

    private companion object {
        const val MAX_APPLIES = 2_000_000
        private val log = LoggerFactory.getLogger(ScenarioBankExpander::class.java)
    }
}
