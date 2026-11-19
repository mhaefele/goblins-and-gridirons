package com.mhaefele.gridiron.api.ai.mapping

import com.mhaefele.gridiron.api.ai.dto.AiPolicyHead
import com.mhaefele.gridiron.api.dto.response.LegalAction
import com.mhaefele.gridiron.model.MatchState
import com.mhaefele.gridiron.model.pending.PlayerDecisionType
import com.mhaefele.gridiron.shared.AtomicAction

/**
 * Same live menu ⇒ one [AiPolicyHead].
 *
 * **H1 (locked):** stamped from pending [PlayerDecisionType], not from sniffing the legal
 * list — open RPA / placement / emergency reserves are state-owned asks.
 *
 * **H4 Do-Over:** keep|reroll|Do-Over share H4’s width-3 band (accepted co-list). Do-Over alone
 * still stamps [KEEP_OR_REROLL] — **exception** [ARMOUR_CHECK_CONTINUE] → [DO_OVER_OR_DECLINE]
 * (true H5-only ask). Full pending+stage map still R11 (`ai/action-heads/BACKLOG.md`).
 *
 * **Everything else (interim):** atom-set heuristic until that map lands.
 */
object AiPolicyHeadAssigner {

    fun assign(actions: List<LegalAction>, state: MatchState): AiPolicyHead {
        require(actions.isNotEmpty()) { "AiPolicyHeadAssigner.assign requires a non-empty legal menu" }
        val pending = checkNotNull(state.currentTurnState.pendingDecision) { "live AI menu requires a pending decision" }
        return assign(actions, pending.playDecisionType)
    }

    /** Test / call-site helper — [pendingType] is [PendingDecision.playDecisionType]. */
    fun assign(actions: List<LegalAction>, pendingType: PlayerDecisionType): AiPolicyHead {
        require(actions.isNotEmpty()) { "AiPolicyHeadAssigner.assign requires a non-empty legal menu" }
        if (pendingType in AiPolicyHeadPendingMap.H1_PENDING_TYPES) {
            return AiPolicyHead.REGULAR_PLAYER_ACTION
        }
        return assignByAtomHeuristic(actions, pendingType)
    }

    /**
     * Interim classifier for non-H1 windows. Owner signal should be pending/stage —
     * this only sniffs the list until that map exists.
     */
    private fun assignByAtomHeuristic(actions: List<LegalAction>, pendingType: PlayerDecisionType): AiPolicyHead {
        val atoms = actions.map { it.actionType.atomicAction }.toSet()
        return when {
            AtomicAction.FaceOrder in atoms        -> AiPolicyHead.BLOCK_FACE_ORDER
            AtomicAction.ClaimChallenge in atoms   -> AiPolicyHead.CLAIM_CHALLENGE
            AtomicAction.ReplaceChallenge in atoms -> AiPolicyHead.REPLACE_CHALLENGE
            AtomicAction.PlaceLooseBall in atoms   -> AiPolicyHead.BALL_GUARD
            AtomicAction.PlayBonus in atoms        -> AiPolicyHead.PLAY_BONUS_OR_DECLINE
            // H5 exception: armour Do-Over is the only true Do-Over-only family here.
            AtomicAction.DoOver in atoms && pendingType == PlayerDecisionType.ARMOUR_CHECK_CONTINUE -> AiPolicyHead.DO_OVER_OR_DECLINE
            // H4 owns keep|reroll|Do-Over (alone or co-listed) — PLAN #6 width-3.
            AtomicAction.DoOver in atoms || AtomicAction.Reroll in atoms -> AiPolicyHead.KEEP_OR_REROLL
            // Skip / DeclineBonus / cancelTT share Decline — never H1 (no dest).
            AtomicAction.Decline in atoms -> AiPolicyHead.GEOMETRY_OR_ESCAPE
            else                          -> error("non-H1 pending menu has no heuristic head atoms=$atoms " + "(H1 is pending-stamped only — no REGULAR_PLAYER_ACTION fallback)",)
        }
    }
}
