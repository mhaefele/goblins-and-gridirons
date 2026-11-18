package com.mhaefele.gridiron.api.ai.mapping

import com.mhaefele.gridiron.api.ai.dto.AiPolicyHead
import com.mhaefele.gridiron.api.dto.response.LegalAction
import com.mhaefele.gridiron.model.MatchState
import com.mhaefele.gridiron.model.pending.PlayerDecisionType
import com.mhaefele.gridiron.shared.AtomicAction

/**
 * Same live menu ⇒ one [AiPolicyHead] (HEADS.md rule 1).
 *
 * **H1 (locked):** stamped from pending [PlayerDecisionType], not from sniffing the legal
 * list — open RPA / placement / emergency reserves are state-owned asks (HEADS.md H1).
 *
 * **Everything else (interim):** atom-set heuristic until a full pending→head map lands
 * (R11 / D0c). Do not treat that heuristic as the product owner.
 */
object AiPolicyHeadAssigner {
    /** Pending types whose coach ask is the H1 catalog (HEADS § H1 owns menus). */
    private val H1_PENDING_TYPES: Set<PlayerDecisionType> = setOf(
        PlayerDecisionType.REGULAR_PLAYER_ACTION,
        PlayerDecisionType.INITIAL_PLAYER_PLACEMENT,
        PlayerDecisionType.EMERGENCY_RESERVES,
    )

    fun assign(actions: List<LegalAction>, state: MatchState): AiPolicyHead {
        require(actions.isNotEmpty()) { "AiPolicyHeadAssigner.assign requires a non-empty legal menu" }
        val pending = checkNotNull(state.currentTurnState.pendingDecision) { "live AI menu requires a pending decision" }
        return assign(actions, pending.playDecisionType)
    }

    /** Test / call-site helper — [pendingType] is [PendingDecision.playDecisionType]. */
    fun assign(actions: List<LegalAction>, pendingType: PlayerDecisionType): AiPolicyHead {
        require(actions.isNotEmpty()) { "AiPolicyHeadAssigner.assign requires a non-empty legal menu" }
        if (pendingType in H1_PENDING_TYPES) {
            return AiPolicyHead.REGULAR_PLAYER_ACTION
        }
        return assignByAtomHeuristic(actions)
    }

    /**
     * Interim classifier for non-H1 windows. Owner signal should be pending/stage —
     * this only sniffs the list until that map exists.
     */
    private fun assignByAtomHeuristic(actions: List<LegalAction>): AiPolicyHead {
        val atoms = actions.map { it.actionType.atomicAction }.toSet()
        return when {
            AtomicAction.FaceOrder in atoms        -> AiPolicyHead.BLOCK_FACE_ORDER
            AtomicAction.ClaimChallenge in atoms   -> AiPolicyHead.CLAIM_CHALLENGE
            AtomicAction.ReplaceChallenge in atoms -> AiPolicyHead.REPLACE_CHALLENGE
            AtomicAction.PlaceLooseBall in atoms   -> AiPolicyHead.BALL_GUARD
            AtomicAction.PlayBonus in atoms        -> AiPolicyHead.PLAY_BONUS_OR_DECLINE
            // Co-listed keep/reroll + Do-Over → H4 with binary width-3 (see AiPolicyHeadAxes.BINARY).
            AtomicAction.DoOver in atoms && AtomicAction.Reroll in atoms -> AiPolicyHead.KEEP_OR_REROLL
            AtomicAction.DoOver in atoms                                 -> AiPolicyHead.DO_OVER_OR_DECLINE
            AtomicAction.Reroll in atoms                                 -> AiPolicyHead.KEEP_OR_REROLL
            // Skip / DeclineBonus / cancelTT share Decline — never H1 (no dest).
            AtomicAction.Decline in atoms -> AiPolicyHead.GEOMETRY_OR_ESCAPE
            else                          -> error("non-H1 pending menu has no heuristic head atoms=$atoms " + "(H1 is pending-stamped only — no REGULAR_PLAYER_ACTION fallback)",)
        }
    }
}
