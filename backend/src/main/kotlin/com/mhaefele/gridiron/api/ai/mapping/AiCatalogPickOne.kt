package com.mhaefele.gridiron.api.ai.mapping

import com.mhaefele.gridiron.api.ai.dto.AiLegalChoiceDto
import com.mhaefele.gridiron.shared.AtomicAction

/**
 * Collapse AI harness rows that share one complete-move catalog cell so the policy
 * never sees collisions (BACKLOG S4b).
 *
 * Engine menus may still list twins (Run vs Mark, Sprint vs Weave, …). Keep one row
 * per [AiLegalChoiceDto.catalogIndex]: bare > bonus, Mark > ThrowTeammate > Run,
 * lower BonusPlay.ordinal.
 *
 * Why ThrowTeammate is in the twin set: H1 actor = **thrown** (PLAN settled), so a
 * one-shot TT landing can share `(actor, dest)` with that teammate’s own Run/Mark.
 * (Thrower’s path actions stay on a different actor axis.)
 *
 * GUI `/legal-actions` is unchanged — only [AiLegalChoiceMapper] / harness `legalRows`.
 */
object AiCatalogPickOne {

    fun collapse(choices: List<AiLegalChoiceDto>): List<AiLegalChoiceDto> =
        choices.groupBy { it.catalogIndex }.values.map { group ->
            checkExpectedTwins(group)
            group.minWith(
                compareBy(
                    { if (it.action.requiredBonusCard == null) 0 else 1 },
                    { pathTwinRank(it.action.actionType.atomicAction) },
                    { it.action.requiredBonusCard?.ordinal ?: Int.MAX_VALUE },
                ),
            )
        }

    /** Mark > ThrowTeammate > Run; other atoms should not share a cell. */
    private fun pathTwinRank(atom: AtomicAction): Int = when (atom) {
        AtomicAction.Mark          -> 0
        AtomicAction.ThrowTeammate -> 1
        AtomicAction.Run           -> 2
        else                       -> 3
    }

    /** Collisions: Mark/Run/ThrowTeammate ± bonus on the same catalog cell — nothing else. */
    private fun checkExpectedTwins(rows: List<AiLegalChoiceDto>) {
        if (rows.size <= 1) return
        val atoms = rows.map { it.action.actionType.atomicAction }.toSet()
        check(atoms.all { it == AtomicAction.Mark || it == AtomicAction.Run || it == AtomicAction.ThrowTeammate }) { "unexpected catalog collision atoms=$atoms ids=${rows.map { it.action.id }}" }
    }
}
