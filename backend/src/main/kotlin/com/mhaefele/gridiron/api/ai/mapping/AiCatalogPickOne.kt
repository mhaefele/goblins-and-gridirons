package com.mhaefele.gridiron.api.ai.mapping

import com.mhaefele.gridiron.api.ai.dto.AiLegalChoiceDto
import com.mhaefele.gridiron.api.dto.response.LegalAction
import com.mhaefele.gridiron.shared.AtomicAction

/**
 * Collapse AI harness rows that share one complete-move catalog cell so the policy
 * never sees collisions (BACKLOG S4b).
 *
 * Engine menus may still list twins. Keep one row per [AiLegalChoiceDto.catalogIndex]:
 * bare > bonus, then Block > Foul > Mark > Throw > ThrowTeammate > Run > Sidestep, then
 * lower BonusPlay.ordinal, then lower challenge slotIndex (Claim / Replace).
 *
 * **H1 / TT:** actor = **thrown**, so one-shot TT can share `(actor, dest)` with that
 * teammate’s Run/Mark (empty landing), Block/Foul (occupied landing), or **Throw** when
 * the thrown player also has a ball-throw to the same square. Thrower’s path stays on a
 * different actor axis.
 *
 * **H2 / H3:** catalog axis is challenge **type**, not slot. The deck has multiple
 * physical cards per [ChallengeClaimCondition] title — two occupied slots can share a
 * type and collide. Obs only packs condition/points (not bonus reverse), so slots with
 * the same title are indistinguishable to the policy; pick lower slotIndex.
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
                    { challengeSlotRank(it.action) },
                ),
            )
        }

    /**
     * Block > Foul > Mark > Throw > ThrowTeammate > Run > Sidestep.
     * Occupied-dest combat beats TT onto that square; empty-dest Mark beats TT/Run;
     * ball Throw beats TT when the thrown player can also throw to that square.
     * Claim/Replace rank unused among mixed atoms (they live on H2/H3 alone).
     */
    private fun pathTwinRank(atom: AtomicAction): Int = when (atom) {
        AtomicAction.Block            -> 0
        AtomicAction.Foul             -> 1
        AtomicAction.Mark             -> 2
        AtomicAction.Throw            -> 3
        AtomicAction.ThrowTeammate    -> 4
        AtomicAction.Run              -> 5
        AtomicAction.Sidestep         -> 6
        AtomicAction.ClaimChallenge   -> 7
        AtomicAction.ReplaceChallenge -> 7
        else                          -> 8
    }

    private fun challengeSlotRank(action: LegalAction): Int = when (action) {
        is LegalAction.ReplaceChallenge -> action.slotIndex
        is LegalAction.ClaimChallenge   -> action.slotIndex
        else                            -> 0
    }

    /** Named twin classes only — anything else is a new expectation to document. */
    private fun checkExpectedTwins(rows: List<AiLegalChoiceDto>) {
        if (rows.size <= 1) return
        val atoms = rows.map { it.action.actionType.atomicAction }.toSet()
        check(atoms.all { it in EXPECTED_TWIN_ATOMS }) { "unexpected catalog collision atoms=$atoms ids=${rows.map { it.action.id }}" }
    }

    private val EXPECTED_TWIN_ATOMS = setOf(
        AtomicAction.Block,
        AtomicAction.Foul,
        AtomicAction.Mark,
        AtomicAction.Throw,
        AtomicAction.ThrowTeammate,
        AtomicAction.Run,
        AtomicAction.Sidestep,
        AtomicAction.ClaimChallenge,
        AtomicAction.ReplaceChallenge,
    )
}
