package com.mhaefele.gridiron.api.ai.mapping

import com.mhaefele.gridiron.api.ai.dto.AiLegalChoiceDto
import com.mhaefele.gridiron.shared.AtomicAction

/**
 * Collapse AI harness rows that share one complete-move catalog cell so the policy
 * never sees collisions (BACKLOG S4b).
 *
 * Engine menus may still list twins (Run vs Mark, Sprint vs Weave, …). Keep one row
 * per [AiLegalChoiceDto.catalogIndex]: bare > bonus, Mark > Run, lower BonusPlay.ordinal.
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
                    { if (it.action.actionType.atomicAction == AtomicAction.Mark) 0 else 1 },
                    { it.action.requiredBonusCard?.ordinal ?: Int.MAX_VALUE },
                ),
            )
        }

    /** Collisions are Mark/Run ± bonus twins on the same catalog cell — nothing else. */
    private fun checkExpectedTwins(rows: List<AiLegalChoiceDto>) {
        if (rows.size <= 1) return
        val atoms = rows.map { it.action.actionType.atomicAction }.toSet()
        check(atoms.all { it == AtomicAction.Mark || it == AtomicAction.Run }) { "unexpected catalog collision atoms=$atoms ids=${rows.map { it.action.id }}" }
    }
}
