package com.mhaefele.gridiron.api.ai.mapping

import com.mhaefele.gridiron.api.ai.dto.AiLegalChoiceDto
import com.mhaefele.gridiron.api.ai.dto.AiPitchSquare
import com.mhaefele.gridiron.api.ai.dto.AiPolicyHead
import com.mhaefele.gridiron.shared.AtomicAction

/**
 * Collapse AI harness rows that share one complete-move catalog cell so the policy
 * never sees collisions (BACKLOG S4b).
 *
 * Engine menus may still list twins (Run vs Mark, Sprint vs Weave, …). The AI API
 * keeps **one** row per catalog key with this order:
 * 1. Prefer **no** [LegalAction.requiredBonusCard]
 * 2. Prefer [AtomicAction.Mark] over [AtomicAction.Run] **only when both are Mark/Run**
 *    (ThrowTeammate / other atoms are not demoted under Run)
 * 3. Prefer lower [BonusPlay.ordinal] (“first” bonus index)
 * 4. Stable: lower index in the pre-collapse list
 *
 * GUI `/legal-actions` is unchanged — only [AiLegalChoiceMapper] / harness `legalRows`.
 */
object AiCatalogPickOne {

    /** Catalog cell identity for the live head (matches Python band encode keys). */
    data class CatalogKey(
        val head: AiPolicyHead,
        val actorIndex: Int? = null,
        val dest: AiPitchSquare? = null,
        val escape: Boolean? = null,
        val challengeType: Int? = null,
        val binaryChoice: Int? = null,
        val faceOrderIndex: Int? = null,
        val playBonusIndex: Int? = null,
    )

    fun catalogKey(choice: AiLegalChoiceDto): CatalogKey = when (choice.policyHead) {
        AiPolicyHead.REGULAR_PLAYER_ACTION,
        AiPolicyHead.BALL_GUARD         -> CatalogKey(
            head = choice.policyHead,
            actorIndex = choice.actorIndex,
            dest = choice.dest,
        )
        AiPolicyHead.GEOMETRY_OR_ESCAPE -> if (choice.escape == true) {
            CatalogKey(head = choice.policyHead, escape = true)
        } else {
            CatalogKey(
                head = choice.policyHead,
                actorIndex = choice.actorIndex,
                dest = choice.dest,
                escape = false,
            )
        }
        AiPolicyHead.CLAIM_CHALLENGE,
        AiPolicyHead.REPLACE_CHALLENGE -> CatalogKey(
            head = choice.policyHead,
            challengeType = choice.challengeType,
        )
        AiPolicyHead.KEEP_OR_REROLL,
        AiPolicyHead.DO_OVER_OR_DECLINE    -> CatalogKey(
            head = choice.policyHead,
            binaryChoice = choice.binaryChoice,
        )
        AiPolicyHead.BLOCK_FACE_ORDER      -> CatalogKey(
            head = choice.policyHead,
            faceOrderIndex = choice.faceOrderIndex,
        )
        AiPolicyHead.PLAY_BONUS_OR_DECLINE -> CatalogKey(
            head = choice.policyHead,
            playBonusIndex = choice.playBonusIndex,
        )
    }

    fun collapse(choices: List<AiLegalChoiceDto>): List<AiLegalChoiceDto> {
        if (choices.size <= 1) return choices
        val winners = LinkedHashMap<CatalogKey, IndexedChoice>()
        choices.forEachIndexed { index, choice ->
            val key = catalogKey(choice)
            val candidate = IndexedChoice(index, choice)
            val prev = winners[key]
            if (prev == null || prefer(candidate, prev) < 0) {
                winners[key] = candidate
            }
        }
        return winners.values.sortedBy { it.index }.map { it.choice }
    }

    /** Negative if [a] beats [b] under the pick-one rule. */
    fun prefer(a: AiLegalChoiceDto, b: AiLegalChoiceDto): Int =
        prefer(IndexedChoice(0, a), IndexedChoice(1, b))

    private data class IndexedChoice(val index: Int, val choice: AiLegalChoiceDto)

    private fun prefer(a: IndexedChoice, b: IndexedChoice): Int {
        val bonusCmp = compareValues(bonusRank(a.choice), bonusRank(b.choice))
        if (bonusCmp != 0) return bonusCmp
        val aAtom = a.choice.atomicAction
        val bAtom = b.choice.atomicAction
        if (isMarkOrRun(aAtom) && isMarkOrRun(bAtom)) {
            val atomCmp = compareValues(markRunRank(aAtom), markRunRank(bAtom))
            if (atomCmp != 0) return atomCmp
        }
        val cardCmp = compareValues(bonusOrdinal(a.choice), bonusOrdinal(b.choice))
        if (cardCmp != 0) return cardCmp
        return compareValues(a.index, b.index)
    }

    /** 0 = no bonus card (preferred), 1 = spends a bonus. */
    private fun bonusRank(choice: AiLegalChoiceDto): Int =
        if (choice.action.requiredBonusCard == null) 0 else 1

    private fun isMarkOrRun(atom: AtomicAction): Boolean =
        atom == AtomicAction.Mark || atom == AtomicAction.Run

    private fun markRunRank(atom: AtomicAction): Int = when (atom) {
        AtomicAction.Mark -> 0
        AtomicAction.Run  -> 1
        else              -> error("markRunRank only for Mark/Run")
    }

    private fun bonusOrdinal(choice: AiLegalChoiceDto): Int =
        choice.action.requiredBonusCard?.ordinal ?: Int.MAX_VALUE
}
