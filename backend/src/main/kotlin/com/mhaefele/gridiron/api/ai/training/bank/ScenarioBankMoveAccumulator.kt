package com.mhaefele.gridiron.api.ai.training.bank

import com.mhaefele.gridiron.api.dto.response.LegalAction
import com.mhaefele.gridiron.shared.LegalActionId

/**
 * Collects per-legal live `passingLegal` vs expand labels while expanding one state.
 *
 * Child [ScenarioBankExpandOutcome.Active] (incl. PASS terminal) ⇒ this legal **reaches PASS**
 * under the seeded tape; [ScenarioBankExpandOutcome.Dead] ⇒ not.
 */
class ScenarioBankMoveAccumulator {
    private val rows = ArrayList<Row>()

    fun add(legal: LegalAction, heuristicPassing: Boolean, childOutcome: ScenarioBankExpandOutcome) {
        rows += Row(
            actionId = legal.id,
            heuristicPassing = heuristicPassing,
            reachesPass = childOutcome is ScenarioBankExpandOutcome.Active,
        )
    }

    fun containsWin(): Boolean = rows.any { it.reachesPass }

    /** Expand reaches PASS, heuristic did not. */
    fun nonHeuristicPasses(): List<LegalActionId> =
        rows.filter { !it.heuristicPassing && it.reachesPass }.map { it.actionId }

    /** Heuristic yes, expand cannot reach PASS. */
    fun heuristicFails(): List<LegalActionId> =
        rows.filter { it.heuristicPassing && !it.reachesPass }.map { it.actionId }

    fun disagree(): ScenarioBankDisagreeBucket =
        rows.fold(ScenarioBankDisagreeBucket()) { bucket, row ->
            bucket.plus(
                ScenarioBankDisagreeBucket(
                    legals = 1,
                    heuristicYes = if (row.heuristicPassing) 1 else 0,
                    reachesPassYes = if (row.reachesPass) 1 else 0,
                    agree = if (row.heuristicPassing == row.reachesPass) 1 else 0,
                    heuristicOnly = if (row.heuristicPassing && !row.reachesPass) 1 else 0,
                    reachesPassOnly = if (!row.heuristicPassing && row.reachesPass) 1 else 0,
                ),
            )
        }

    fun reachesPassCount(): Int = rows.count { it.reachesPass }

    private data class Row(
        val actionId: LegalActionId,
        val heuristicPassing: Boolean,
        val reachesPass: Boolean,
    )
}
