package com.mhaefele.gridiron.api.ai.mapping

import com.mhaefele.gridiron.api.ai.dto.AiPolicyHead
import com.mhaefele.gridiron.api.dto.response.LegalAction
import com.mhaefele.gridiron.shared.AtomicAction

/**
 * Same live menu ⇒ one [AiPolicyHead] (HEADS.md rule 1).
 *
 * Classifies from the **typed action set**, not pending alone — Extra Effort / Dance-Step
 * nest under other pendings but the menu shape is what the policy sees.
 */
object AiPolicyHeadAssigner {
    private val GEOMETRY_ATOMS: Set<AtomicAction> = setOf(
        AtomicAction.Run,
        AtomicAction.Mark,
        AtomicAction.Sidestep,
        AtomicAction.Throw,
        AtomicAction.ThrowTeammate,
        AtomicAction.ThrowTeammateSelect,
        AtomicAction.Block,
        AtomicAction.Foul,
        AtomicAction.StandUp,
        AtomicAction.Reserves,
    )

    fun assign(actions: List<LegalAction>): AiPolicyHead {
        if (actions.isEmpty()) {
            // Terminal / empty — unused; callers should not map empty live menus.
            return AiPolicyHead.REGULAR_PLAYER_ACTION
        }
        val atoms = actions.map { it.actionType.atomicAction }.toSet()
        return when {
            AtomicAction.FaceOrder in atoms        -> AiPolicyHead.BLOCK_FACE_ORDER
            AtomicAction.ClaimChallenge in atoms   -> AiPolicyHead.CLAIM_CHALLENGE
            AtomicAction.ReplaceChallenge in atoms -> AiPolicyHead.REPLACE_CHALLENGE
            AtomicAction.PlaceLooseBall in atoms   -> AiPolicyHead.BALL_GUARD
            AtomicAction.PlayBonus in atoms        -> AiPolicyHead.PLAY_BONUS_OR_DECLINE
            // Co-listed keep/reroll + Do-Over → H4 with binary width-3 (see AiPolicyHeadAxes.BINARY).
            AtomicAction.DoOver in atoms && AtomicAction.Reroll in atoms        -> AiPolicyHead.KEEP_OR_REROLL
            AtomicAction.DoOver in atoms                                        -> AiPolicyHead.DO_OVER_OR_DECLINE
            AtomicAction.Reroll in atoms                                        -> AiPolicyHead.KEEP_OR_REROLL
            AtomicAction.Decline in atoms && atoms.any { it in GEOMETRY_ATOMS } ->
                AiPolicyHead.GEOMETRY_OR_ESCAPE
            else                                                                -> AiPolicyHead.REGULAR_PLAYER_ACTION
        }
    }
}
