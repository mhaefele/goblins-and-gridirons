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
import com.mhaefele.gridiron.model.catalog.ChallengeClaimCondition
import com.mhaefele.gridiron.model.catalog.ChallengeClaimCondition.ALL_HANDS
import com.mhaefele.gridiron.model.catalog.ChallengeClaimCondition.KEEP_RUNNING
import com.mhaefele.gridiron.shared.PlayerId
import com.mhaefele.gridiron.shared.TeamSide
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import kotlin.random.Random
import kotlin.reflect.KClass

/**
 * Offline seeded-dice expand — classify menus into a [ScenarioBankExpandCache].
 *
 * Outline ([expand]): seed → [Eval.classify] → record.
 *
 * Per seat, each legal is labeled with short-circuit [Eval.reachesPass] (not a full classify of
 * the child). Keep Running / All Hands then deepen **one** winning path per unused player so
 * path-destination soup does not recurse 80³ classifications; Star Turn / Clean Sweep deepen
 * every winning in-progress child.
 */
@Component
internal class ScenarioBankExpander(
    private val trainingScenarios: TrainingScenarios,
    implementations: List<AbstractTrainingScenario>,
    private val matchActionRunner: MatchActionRunner,
    private val legalMovesGenerator: LegalMovesGenerator,
    private val fingerprints: ScenarioBankFingerprints,
) {
    private val byKind: Map<TrainingScenarioEnum, AbstractTrainingScenario> =
        implementations.associateBy { it.scenario }

    fun expand(opening: MatchState, diceSeed: ScenarioBankDiceSeed = ScenarioBankDiceSeed(Random.nextLong())): ScenarioBankOpeningRecord {
        val episode = requireNotNull(opening.trainingEpisode) { "ScenarioBankExpander requires trainingEpisode" }
        val cache = ScenarioBankExpandCache()
        val seededOpening = opening.copy(dice = MatchDiceScript.fromSeed(diceSeed.value))
        val eval = Eval(episode.scenario, episode.trainerSide, byKind.getValue(episode.scenario), cache)
        eval.classify(seededOpening, moveIndex = 0)
        val rootKey = ScenarioBankReachabilityKey(fingerprints.of(seededOpening), seededOpening.dice)
        check(cache.get(rootKey) is ScenarioBankExpandOutcome.Active) { "${episode.scenario.name} d${episode.difficulty}: opening is Dead under seeded dice" }
        return cache.toOpeningRecord(opening, diceSeed, eval.applyCount)
    }

    /** Per-opening workspace. Spring collaborators stay on the outer [@Component]. */
    private inner class Eval(
        private val scenario: TrainingScenarioEnum,
        private val trainerSide: TeamSide,
        private val script: AbstractTrainingScenario,
        private val cache: ScenarioBankExpandCache,
    ) {
        var applyCount: Int = 0
            private set

        /** Existential PASS reachability — short-circuits on the first winning legal. */
        private val reachByKey = HashMap<ScenarioBankReachabilityKey, Boolean>()

        fun classify(state: MatchState, moveIndex: Int) {
            val fingerprint = fingerprints.of(state)
            val key = ScenarioBankReachabilityKey(fingerprint, state.dice)
            if (cache.get(key) != null) return

            terminalOutcome(state, moveIndex, fingerprint)?.let { terminal ->
                cache.put(key, terminal)
                return
            }

            val moveAccumulator = ScenarioBankMoveAccumulator()
            val followUps = ArrayList<MatchState>()
            val deepenedPlayers = HashSet<PlayerId>()
            val deepenOnePathPerPlayer = scenario == TrainingScenarioEnum.CLAIM_KEEP_RUNNING || scenario == TrainingScenarioEnum.CLAIM_ALL_HANDS

            for (legal in filteredLegals(state)) {
                logApply()
                val childState = matchActionRunner.play(state, legal)
                val heuristicPassing = trainingScenarios.isPassingLegal(legal, state)
                // Keep-replace Dead-proofs exhaust run/path soup; skip search when focus title is gone.
                val childReachesPass = when {
                    legal is LegalAction.ReplaceChallenge && !heuristicPassing -> keepReplaceMayStillReachPass(childState) && reachesPass(childState)
                    else                                                       -> reachesPass(childState)
                }
                // Keep/focus replace that still reaches PASS under this seed — lesson is “discard the
                // bait”; bank that opening would teach the wrong discard. Retry a new seat/seed.
                if (legal is LegalAction.ReplaceChallenge && !heuristicPassing && childReachesPass) {
                    throw IllegalStateException(
                        "${scenario.name}: keep-replace ${legal.id} (slot=${legal.slotIndex} ${legal.claimCondition}) " + "still reaches PASS under seeded dice — discard opening",)
                }
                moveAccumulator.add(legal, heuristicPassing, childReachesPass)
                if (!childReachesPass) continue
                if (!childState.trainingEpisode!!.drillStatus.isInProgress) continue
                // One winning path per player for Run/Mark/… soup; always deepen claim/replace/skip.
                if (deepenOnePathPerPlayer && legal is LegalAction.PlayerLegalAction) {
                    if (!deepenedPlayers.add(legal.playerId)) continue
                }
                followUps += childState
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
            for (followUp in followUps) classify(followUp, moveIndex + 1)
        }

        private fun reachesPass(state: MatchState): Boolean {
            val key = ScenarioBankReachabilityKey(fingerprints.of(state), state.dice)
            reachByKey[key]?.let { return it }
            val result = computeReachesPass(state)
            reachByKey[key] = result
            return result
        }

        private fun computeReachesPass(state: MatchState): Boolean {
            val drillStatus = state.trainingEpisode!!.drillStatus
            if (drillStatus == TrainingDrillStatus.PASS) return true
            if (!drillStatus.isInProgress) return false
            val matchSession = MatchMutator(state)
            if (matchSession.matchOver || !matchSession.needsPlayerInput()) return false
            for (legal in filteredLegals(state)) {
                logApply()
                val childState = matchActionRunner.play(state, legal)
                if (legal is LegalAction.ReplaceChallenge && !trainingScenarios.isPassingLegal(legal, state) && !keepReplaceMayStillReachPass(childState)) {
                    continue
                }
                if (reachesPass(childState)) return true
            }
            return false
        }

        /**
         * After discarding a keep/focus title, full [reachesPass] Dead search is path soup.
         * If that title is not active and not already banked, the claim lesson cannot PASS.
         */
        private fun keepReplaceMayStillReachPass(stateAfterKeepReplace: MatchState): Boolean {
            val titles = focusTitlesForKeepReplace() ?: return true
            val active = stateAfterKeepReplace.cards.activeChallengeClaims().toSet()
            val hand = stateAfterKeepReplace.cards.handCards(trainerSide).map { it.challenge }.toSet()
            return titles.any { it in active || it in hand }
        }

        private fun focusTitlesForKeepReplace(): Set<ChallengeClaimCondition>? = when (scenario) {
            TrainingScenarioEnum.CLAIM_KEEP_RUNNING -> setOf(KEEP_RUNNING)
            TrainingScenarioEnum.CLAIM_ALL_HANDS    -> setOf(ALL_HANDS)
            TrainingScenarioEnum.CLAIM_STAR_TURN    -> setOf(ChallengeClaimCondition.STAR_TURN)
            TrainingScenarioEnum.CLAIM_CLEAN_SWEEP  -> ClaimCleanSweepTrainingScenario.TRIO.toSet()
            else                                    -> null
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
            // CLOSED / draw finals / other finals stick on play — trust status, do not re-derive turn/budget.
            if (!drillStatus.isInProgress) return ScenarioBankExpandOutcome.Dead
            val matchSession = MatchMutator(state)
            // Board expand stop — no menu to branch; not a lesson-grade signal.
            if (matchSession.matchOver || !matchSession.needsPlayerInput()) return ScenarioBankExpandOutcome.Dead
            return null
        }

        private fun filteredLegals(state: MatchState): List<LegalAction> {
            val annotated = ClaimFillerSelector.attachClaimHints(state, legalMovesGenerator.forActingCoach(state))
            var legals = annotated.sortedByDescending { trainingScenarios.isPassingLegal(it, state) }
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
            if (scenario == TrainingScenarioEnum.CLAIM_CLEAN_SWEEP) {
                val claimableTrio = state.cards.activeChallengeClaims()
                    .filter { it in ClaimCleanSweepTrainingScenario.TRIO }
                    .toSet()
                return legals.filter { legal ->
                    legal is LegalAction.ClaimChallenge || legal is LegalAction.ReplaceChallenge || legal is LegalAction.Skip ||
                        legal.potentialChallengeClaims.any { it.claimCondition in claimableTrio }
                }
            }
            // Keep Running / All Hands: subtract players (and types) that can no longer progress the
            // card. Do **not** gate on isPassingLegal — bank search informs that heuristic.
            if (scenario == TrainingScenarioEnum.CLAIM_KEEP_RUNNING) {
                val playersDone = state.currentTurnState.actionsThisTurn.map { it.playerId }.toSet()
                return legals.filter { legal ->
                    when (legal) {
                        is LegalAction.ClaimChallenge, is LegalAction.ReplaceChallenge, is LegalAction.Skip -> true
                        is LegalAction.Run                                                                  -> legal.playerId !in playersDone
                        else                                                                                -> false
                    }
                }
            }
            if (scenario == TrainingScenarioEnum.CLAIM_ALL_HANDS) {
                val log = state.currentTurnState.actionsThisTurn
                val playersDone = log.map { it.playerId }.toSet()
                val typesDone = log.map { it.actionType }.toSet()
                return legals.filter { legal ->
                    when (legal) {
                        is LegalAction.ClaimChallenge, is LegalAction.ReplaceChallenge, is LegalAction.Skip -> true
                        is LegalAction.BasicPlayerAction                                                    -> legal.playerId !in playersDone && legal.actionType !in typesDone
                        else                                                                                -> false
                    }
                }
            }
            val allowedActionKinds: List<KClass<out LegalAction>>? = when (scenario) {
                TrainingScenarioEnum.CLAIM_STAR_TURN -> listOf(LegalAction.Sidestep::class, LegalAction.Run::class, LegalAction.Mark::class, LegalAction.Block::class)
                else                                 -> null
            }
            if (allowedActionKinds == null) return legals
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
