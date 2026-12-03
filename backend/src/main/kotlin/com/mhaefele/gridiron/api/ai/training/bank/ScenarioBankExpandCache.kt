package com.mhaefele.gridiron.api.ai.training.bank

import com.mhaefele.gridiron.model.MatchState

/**
 * Memo for [ScenarioBankExpander] eval — keyed by fingerprint + remaining dice
 * ([ScenarioBankReachabilityKey]).
 *
 * Active entries carry heuristic↔expand deltas and disagree counts for the JSONL / stats line.
 * Dead entries are reachability only — no disagree aggregation.
 */
internal class ScenarioBankExpandCache {
    private val byKey = HashMap<ScenarioBankReachabilityKey, ScenarioBankExpandOutcome>()

    fun get(key: ScenarioBankReachabilityKey): ScenarioBankExpandOutcome? = byKey[key]

    fun put(key: ScenarioBankReachabilityKey, outcome: ScenarioBankExpandOutcome) {
        byKey[key] = outcome
    }

    fun toOpeningRecord(
        opening: MatchState,
        diceSeed: ScenarioBankDiceSeed,
        applyCount: Int,
    ): ScenarioBankOpeningRecord {
        val deltasByMoveIndex = sortedMapOf<Int, MutableList<ScenarioBankFingerprintedDelta>>()
        val disagreeByMoveIndex = sortedMapOf<Int, ScenarioBankDisagreeBucket>()
        var disagreeLastStep = ScenarioBankDisagreeBucket()
        var classificationCount = 0
        var maxReachesPassFanout = 0

        for (outcome in byKey.values) {
            when (outcome) {
                is ScenarioBankExpandOutcome.Dead   -> Unit
                is ScenarioBankExpandOutcome.Active -> {
                    classificationCount++
                    maxReachesPassFanout = maxOf(maxReachesPassFanout, outcome.disagree.reachesPassYes)
                    disagreeByMoveIndex[outcome.moveIndex] =
                        (disagreeByMoveIndex[outcome.moveIndex] ?: ScenarioBankDisagreeBucket()).plus(outcome.disagree)
                    if (outcome.lastBudgetedStep) disagreeLastStep = disagreeLastStep.plus(outcome.disagree)
                    if (outcome.addPassing.isNotEmpty() || outcome.removePassing.isNotEmpty()) {
                        deltasByMoveIndex.getOrPut(outcome.moveIndex) { ArrayList() }.add(
                            ScenarioBankFingerprintedDelta(
                                fingerprint = outcome.fingerprint,
                                addPassing = outcome.addPassing,
                                removePassing = outcome.removePassing,
                            ),
                        )
                    }
                }
            }
        }

        val disagreeTotal = disagreeByMoveIndex.values
            .fold(ScenarioBankDisagreeBucket()) { left, right -> left.plus(right) }

        return ScenarioBankOpeningRecord(
            state = opening,
            diceSeed = diceSeed,
            expandKind = ScenarioBankExpandKind.SEEDED_DICE_REACHABILITY,
            deltas = deltasByMoveIndex.map { (moveIndex, nodes) -> ScenarioBankDepthDeltas(moveIndex, nodes) },
            stats = ScenarioBankOpeningStats(
                classificationCount = classificationCount,
                maxReachesPassFanout = maxReachesPassFanout,
                expansions = applyCount,
                disagree = disagreeTotal,
                disagreeLastStep = disagreeLastStep,
                disagreeByMoveIndex = disagreeByMoveIndex.toMap(),
            ),
        )
    }
}
