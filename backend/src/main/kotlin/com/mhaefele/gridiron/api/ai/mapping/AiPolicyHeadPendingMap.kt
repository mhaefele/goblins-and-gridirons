package com.mhaefele.gridiron.api.ai.mapping

import com.mhaefele.gridiron.api.ai.dto.AiPolicyHead
import com.mhaefele.gridiron.api.ai.dto.AiPolicyHead.BALL_GUARD
import com.mhaefele.gridiron.api.ai.dto.AiPolicyHead.BLOCK_FACE_ORDER
import com.mhaefele.gridiron.api.ai.dto.AiPolicyHead.CLAIM_CHALLENGE
import com.mhaefele.gridiron.api.ai.dto.AiPolicyHead.DO_OVER_OR_DECLINE
import com.mhaefele.gridiron.api.ai.dto.AiPolicyHead.GEOMETRY_OR_ESCAPE
import com.mhaefele.gridiron.api.ai.dto.AiPolicyHead.KEEP_OR_REROLL
import com.mhaefele.gridiron.api.ai.dto.AiPolicyHead.PLAY_BONUS_OR_DECLINE
import com.mhaefele.gridiron.api.ai.dto.AiPolicyHead.REGULAR_PLAYER_ACTION
import com.mhaefele.gridiron.api.ai.dto.AiPolicyHead.REPLACE_CHALLENGE
import com.mhaefele.gridiron.game.action.pending.armourcheck.OngoingArmourCheck.ArmourCheckStage.HANDLE_ARMOUR_DO_OVER
import com.mhaefele.gridiron.game.action.pending.armourcheck.OngoingArmourCheck.ArmourCheckStage.HANDLE_BLADED
import com.mhaefele.gridiron.game.action.pending.ballguard.OngoingBallGuard.BallGuardStage.HANDLE_PLACE
import com.mhaefele.gridiron.game.action.pending.block.OngoingBlock.BlockStage.DELEGATE_ARMOUR_CHECK as BLOCK_DELEGATE_ARMOUR_CHECK
import com.mhaefele.gridiron.game.action.pending.block.OngoingBlock.BlockStage.DELEGATE_FREE_ACTION
import com.mhaefele.gridiron.game.action.pending.block.OngoingBlock.BlockStage.DELEGATE_KNOCK_DOWN_BLOCKER
import com.mhaefele.gridiron.game.action.pending.block.OngoingBlock.BlockStage.DELEGATE_KNOCK_DOWN_TARGET
import com.mhaefele.gridiron.game.action.pending.block.OngoingBlock.BlockStage.HANDLE_ABILITY_FOLLOW_UP as BLOCK_HANDLE_ABILITY_FOLLOW_UP
import com.mhaefele.gridiron.game.action.pending.block.OngoingBlock.BlockStage.HANDLE_BRACE
import com.mhaefele.gridiron.game.action.pending.block.OngoingBlock.BlockStage.HANDLE_ENFORCER_ORDER
import com.mhaefele.gridiron.game.action.pending.block.OngoingBlock.BlockStage.HANDLE_POST_POOL
import com.mhaefele.gridiron.game.action.pending.block.OngoingBlock.BlockStage.HANDLE_QUICK_RELEASE
import com.mhaefele.gridiron.game.action.pending.block.OngoingBlock.BlockStage.HANDLE_SHOVE_FOLLOWUP
import com.mhaefele.gridiron.game.action.pending.block.OngoingBlock.BlockStage.HANDLE_UNDERDOG
import com.mhaefele.gridiron.game.action.pending.mark.OngoingMark.MarkStage.DELEGATE_ABILITY_FREE_ACTION as MARK_DELEGATE_ABILITY_FREE_ACTION
import com.mhaefele.gridiron.game.action.pending.mark.OngoingMark.MarkStage.DELEGATE_INTERRUPT_SIDESTEP
import com.mhaefele.gridiron.game.action.pending.mark.OngoingMark.MarkStage.DELEGATE_MARK_BONUS_FREE_BLOCK
import com.mhaefele.gridiron.game.action.pending.mark.OngoingMark.MarkStage.HANDLE_ABILITY_FOLLOW_UP as MARK_HANDLE_ABILITY_FOLLOW_UP
import com.mhaefele.gridiron.game.action.pending.mark.OngoingMark.MarkStage.HANDLE_MARK_BONUS_CARDS
import com.mhaefele.gridiron.game.action.pending.mark.OngoingMark.MarkStage.HANDLE_SLIP_AWAY
import com.mhaefele.gridiron.game.action.pending.reserves.OngoingReserves.ReservesStage.HANDLE_FRESH_LEGS_BONUS
import com.mhaefele.gridiron.game.action.pending.run.OngoingRun.RunStage.AWAITING_PATH
import com.mhaefele.gridiron.game.action.pending.run.OngoingRun.RunStage.DELEGATE_ABILITY_FREE_ACTION as RUN_DELEGATE_ABILITY_FREE_ACTION
import com.mhaefele.gridiron.game.action.pending.run.OngoingRun.RunStage.DELEGATE_INTERRUPT_MARK
import com.mhaefele.gridiron.game.action.pending.run.OngoingRun.RunStage.HANDLE_ABILITY_FOLLOW_UP as RUN_HANDLE_ABILITY_FOLLOW_UP
import com.mhaefele.gridiron.game.action.pending.run.OngoingRun.RunStage.HANDLE_CUT_OFF
import com.mhaefele.gridiron.game.action.pending.run.OngoingRun.RunStage.HANDLE_SPRINT
import com.mhaefele.gridiron.game.action.pending.sidestep.OngoingSidestep.SidestepStage.HANDLE_STICK_CLOSE
import com.mhaefele.gridiron.game.action.pending.standup.OngoingStandUp.StandUpStage.HANDLE_BACK_ON_YOUR_FEET
import com.mhaefele.gridiron.game.action.pending.throwball.OngoingThrow.ThrowStage.APPLY_POST_ROLL_ABILITIES
import com.mhaefele.gridiron.game.action.pending.throwball.OngoingThrow.ThrowStage.DELEGATE_ABILITY_FREE_ACTION as THROW_DELEGATE_ABILITY_FREE_ACTION
import com.mhaefele.gridiron.game.action.pending.throwball.OngoingThrow.ThrowStage.HANDLE_ABILITY_FOLLOW_UP as THROW_HANDLE_ABILITY_FOLLOW_UP
import com.mhaefele.gridiron.game.action.pending.throwball.OngoingThrow.ThrowStage.HANDLE_BONUS_CARD_OFFER
import com.mhaefele.gridiron.game.action.pending.throwteammate.OngoingThrowTeammate.ThrowTeammateStage.AWAITING_LANDING
import com.mhaefele.gridiron.game.action.pending.throwteammate.OngoingThrowTeammate.ThrowTeammateStage.DELEGATE_ARMOUR_CHECK as TT_DELEGATE_ARMOUR_CHECK
import com.mhaefele.gridiron.game.action.pending.throwteammate.OngoingThrowTeammate.ThrowTeammateStage.DELEGATE_KNOCK_DOWN_OCCUPANT
import com.mhaefele.gridiron.game.action.pending.throwteammate.OngoingThrowTeammate.ThrowTeammateStage.DELEGATE_KNOCK_DOWN_THROWN
import com.mhaefele.gridiron.model.pending.PlayerDecisionType
import com.mhaefele.gridiron.model.pending.PlayerDecisionType.ARMOUR_CHECK_CONTINUE
import com.mhaefele.gridiron.model.pending.PlayerDecisionType.BALL_GUARD_CONTINUE
import com.mhaefele.gridiron.model.pending.PlayerDecisionType.BLOCK_CONTINUE
import com.mhaefele.gridiron.model.pending.PlayerDecisionType.CLAIM_CHALLENGE as PENDING_CLAIM_CHALLENGE
import com.mhaefele.gridiron.model.pending.PlayerDecisionType.DANCE_STEP_OFFER
import com.mhaefele.gridiron.model.pending.PlayerDecisionType.EMERGENCY_RESERVES
import com.mhaefele.gridiron.model.pending.PlayerDecisionType.EXTRA_EFFORT_OFFER
import com.mhaefele.gridiron.model.pending.PlayerDecisionType.GANG_UP_OFFER
import com.mhaefele.gridiron.model.pending.PlayerDecisionType.HOLD_THE_LINE_OFFER
import com.mhaefele.gridiron.model.pending.PlayerDecisionType.INITIAL_PLAYER_PLACEMENT
import com.mhaefele.gridiron.model.pending.PlayerDecisionType.MARK_CONTINUE
import com.mhaefele.gridiron.model.pending.PlayerDecisionType.REGULAR_PLAYER_ACTION as PENDING_REGULAR_PLAYER_ACTION
import com.mhaefele.gridiron.model.pending.PlayerDecisionType.REPLACE_CHALLENGE as PENDING_REPLACE_CHALLENGE
import com.mhaefele.gridiron.model.pending.PlayerDecisionType.RESERVES_CONTINUE
import com.mhaefele.gridiron.model.pending.PlayerDecisionType.RUN_CONTINUE
import com.mhaefele.gridiron.model.pending.PlayerDecisionType.SIDESTEP_CONTINUE
import com.mhaefele.gridiron.model.pending.PlayerDecisionType.STAND_UP_CONTINUE
import com.mhaefele.gridiron.model.pending.PlayerDecisionType.THROW_CONTINUE
import com.mhaefele.gridiron.model.pending.PlayerDecisionType.THROW_TEAMMATE_CONTINUE
import com.mhaefele.gridiron.model.pending.PlayerDecisionType.UNDYING_OFFER

/**
 * REVIEW DRAFT — proposed `playDecisionType` (+ Ongoing* stage) → [AiPolicyHead].
 *
 * Review draft for full pending→head (R11). [AiPolicyHeadAssigner] already shares
 * [H1_PENDING_TYPES]; H4/H5 Do-Over rule matches rows below (armour = H5 exception).
 *
 * Keys use [PendingDecision.playDecisionType] on the **root** pending. Important gap:
 * only some roots unwrap one level (e.g. RegularPlayerAction / Offer*); most
 * `*Continuation` types **keep their own** decision type even when delegate is a
 * nested Ball Guard / Mark / … — so nested asks often still show the parent type +
 * a `DELEGATE_*` stage. Rows below call that out.
 *
 * Draft pending→head map (not wired into assigner yet — BACKLOG R11).
 * Sizes: [com.mhaefele.gridiron.api.ai.dto.AiPolicyHeadAxes]; open work: `ai/action-heads/BACKLOG.md`.
 *
 * [Entry.stage] is `Enum<*>?` so any Ongoing* stage enum fits. One row per
 * (decisionType, stage) — co-listed Do-Over lives inside H4’s width-3 band
 * (PLAN #6), not a second head for the same stage.
 *
 * Clash aliases (`RUN_HANDLE_ABILITY_FOLLOW_UP`, …) only where several Ongoing*
 * enums share the same constant name.
 */
object AiPolicyHeadPendingMap {

    /**
     * @param inventoryId short letter id (A1, E2, …) for tests / cross-read.
     * @param stage coach-facing Ongoing* stage, or null when decision type alone is the ask.
     * @param note co-list / nesting caveats.
     */
    data class Entry(
        val decisionType: PlayerDecisionType,
        val stage: Enum<*>? = null,
        val head: AiPolicyHead,
        val inventoryId: String,
        val note: String = "",
    )

    /** Expected head for each coach-facing pending/stage combo (draft). */
    val EXPECTED: List<Entry> = listOf(
        // —— A / B: open RPA + placement (H1) ——
        Entry(PENDING_REGULAR_PLAYER_ACTION, null, REGULAR_PLAYER_ACTION, "A1/A2/A3", "open SELECT; also Extra Effort after Accept"),
        Entry(INITIAL_PLAYER_PLACEMENT, null, REGULAR_PLAYER_ACTION, "B1", "reserves only; mandatory"),
        Entry(EMERGENCY_RESERVES, null, REGULAR_PLAYER_ACTION, "B2"),

        // —— B3 / C: pre-turn / after-third offers ——
        Entry(UNDYING_OFFER, null, GEOMETRY_OR_ESCAPE, "B3", "standUp + optional Skip"),
        Entry(GANG_UP_OFFER, null, PLAY_BONUS_OR_DECLINE, "C1"),
        Entry(HOLD_THE_LINE_OFFER, null, PLAY_BONUS_OR_DECLINE, "C2"),
        Entry(EXTRA_EFFORT_OFFER, null, PLAY_BONUS_OR_DECLINE, "C3", "offer arm only; after Accept → REGULAR_PLAYER_ACTION / A1"),
        Entry(DANCE_STEP_OFFER, null, GEOMETRY_OR_ESCAPE, "C4", "offer arm: Sidestep + Skip; Stick Close nest → SIDESTEP_CONTINUE"),

        // —— D: challenges ——
        Entry(PENDING_CLAIM_CHALLENGE, null, CLAIM_CHALLENGE, "D2"),
        Entry(PENDING_REPLACE_CHALLENGE, null, REPLACE_CHALLENGE, "D1"),

        // —— E: RunContinuation ——
        Entry(RUN_CONTINUE, AWAITING_PATH, GEOMETRY_OR_ESCAPE, "E1", "Run + Skip"),
        Entry(RUN_CONTINUE, HANDLE_SPRINT, PLAY_BONUS_OR_DECLINE, "E2"),
        Entry(RUN_CONTINUE, HANDLE_CUT_OFF, GEOMETRY_OR_ESCAPE, "E3", "Mark(Cut Off) + DeclineBonus"),
        Entry(RUN_CONTINUE, RUN_HANDLE_ABILITY_FOLLOW_UP, GEOMETRY_OR_ESCAPE, "E4*", "ability geometry + Skip"),
        Entry(RUN_CONTINUE, DELEGATE_INTERRUPT_MARK, GEOMETRY_OR_ESCAPE, "E→F", "type stays RUN_CONTINUE; nested Mark menu"),
        Entry(RUN_CONTINUE, RUN_DELEGATE_ABILITY_FREE_ACTION, GEOMETRY_OR_ESCAPE, "E→H", "type stays RUN_CONTINUE; nested Throw"),

        // —— F: MarkContinuation ——
        Entry(MARK_CONTINUE, HANDLE_SLIP_AWAY, GEOMETRY_OR_ESCAPE, "F1"),
        Entry(MARK_CONTINUE, MARK_HANDLE_ABILITY_FOLLOW_UP, GEOMETRY_OR_ESCAPE, "F2*", "Block/StandUp + Skip"),
        Entry(MARK_CONTINUE, HANDLE_MARK_BONUS_CARDS, GEOMETRY_OR_ESCAPE, "F3", "Block(tagged) + DeclineBonus"),
        Entry(MARK_CONTINUE, DELEGATE_INTERRUPT_SIDESTEP, PLAY_BONUS_OR_DECLINE, "F→G", "type stays MARK_CONTINUE; Stick Close nest often H7"),
        Entry(MARK_CONTINUE, MARK_DELEGATE_ABILITY_FREE_ACTION, GEOMETRY_OR_ESCAPE, "F→I", "nested Block"),
        Entry(MARK_CONTINUE, DELEGATE_MARK_BONUS_FREE_BLOCK, GEOMETRY_OR_ESCAPE, "F3-nest", "nested free Block"),

        // —— G: SidestepContinuation ——
        Entry(SIDESTEP_CONTINUE, HANDLE_STICK_CLOSE, PLAY_BONUS_OR_DECLINE, "G1"),

        // —— H: ThrowContinuation ——
        Entry(THROW_CONTINUE, HANDLE_BONUS_CARD_OFFER, PLAY_BONUS_OR_DECLINE, "H1"),
        Entry(THROW_CONTINUE, APPLY_POST_ROLL_ABILITIES, KEEP_OR_REROLL, "H2", "Pinpoint keep|reroll|Do-Over all in H4 band"),
        Entry(THROW_CONTINUE, THROW_HANDLE_ABILITY_FOLLOW_UP, GEOMETRY_OR_ESCAPE, "H4*", "ability + Skip"),
        Entry(THROW_CONTINUE, THROW_DELEGATE_ABILITY_FREE_ACTION, GEOMETRY_OR_ESCAPE, "H→E", "type stays THROW_CONTINUE; nested Run"),

        // —— I: BlockContinuation ——
        Entry(BLOCK_CONTINUE, HANDLE_QUICK_RELEASE, GEOMETRY_OR_ESCAPE, "I1", "Throw + Skip"),
        Entry(BLOCK_CONTINUE, HANDLE_BRACE, PLAY_BONUS_OR_DECLINE, "I2"),
        Entry(BLOCK_CONTINUE, HANDLE_UNDERDOG, PLAY_BONUS_OR_DECLINE, "I3"),
        Entry(BLOCK_CONTINUE, HANDLE_POST_POOL, KEEP_OR_REROLL, "I4", "Second Swing keep|reroll|Do-Over all in H4 band"),
        Entry(BLOCK_CONTINUE, HANDLE_ENFORCER_ORDER, BLOCK_FACE_ORDER, "I6"),
        Entry(BLOCK_CONTINUE, HANDLE_SHOVE_FOLLOWUP, GEOMETRY_OR_ESCAPE, "I7"),
        Entry(BLOCK_CONTINUE, BLOCK_HANDLE_ABILITY_FOLLOW_UP, GEOMETRY_OR_ESCAPE, "I8*", "ability + Skip"),
        Entry(BLOCK_CONTINUE, DELEGATE_KNOCK_DOWN_TARGET, BALL_GUARD, "I→K", "type stays BLOCK_CONTINUE; nested KnockDown→BallGuard (or Armour → L)"),
        Entry(BLOCK_CONTINUE, DELEGATE_KNOCK_DOWN_BLOCKER, BALL_GUARD, "I→K", "same; target vs blocker"),
        Entry(BLOCK_CONTINUE, BLOCK_DELEGATE_ARMOUR_CHECK, PLAY_BONUS_OR_DECLINE, "I→L", "or DO_OVER_OR_DECLINE by nested armour stage"),
        Entry(BLOCK_CONTINUE, DELEGATE_FREE_ACTION, GEOMETRY_OR_ESCAPE, "I8-nest", "nested Run/Block free follow-up"),

        // —— J: Throw teammate ——
        Entry(THROW_TEAMMATE_CONTINUE, AWAITING_LANDING, GEOMETRY_OR_ESCAPE, "J1", "ThrowTeammate + Cancel; AI prefers H1 one-shot"),
        Entry(THROW_TEAMMATE_CONTINUE, DELEGATE_KNOCK_DOWN_THROWN, BALL_GUARD, "J→K", "type stays THROW_TEAMMATE_CONTINUE"),
        Entry(THROW_TEAMMATE_CONTINUE, DELEGATE_KNOCK_DOWN_OCCUPANT, BALL_GUARD, "J→K"),
        Entry(THROW_TEAMMATE_CONTINUE, TT_DELEGATE_ARMOUR_CHECK, PLAY_BONUS_OR_DECLINE, "J→L"),

        // —— K / L / M as direct decision types (when parent unwraps or root parks them) ——
        Entry(BALL_GUARD_CONTINUE, HANDLE_PLACE, BALL_GUARD, "K1", "rare as playDecisionType today — parents usually stick"),
        Entry(ARMOUR_CHECK_CONTINUE, HANDLE_BLADED, PLAY_BONUS_OR_DECLINE, "L1", "same unwrap caveat"),
        Entry(ARMOUR_CHECK_CONTINUE, HANDLE_ARMOUR_DO_OVER, DO_OVER_OR_DECLINE, "L2"),
        Entry(STAND_UP_CONTINUE, HANDLE_BACK_ON_YOUR_FEET, PLAY_BONUS_OR_DECLINE, "M1"),
        Entry(RESERVES_CONTINUE, HANDLE_FRESH_LEGS_BONUS, PLAY_BONUS_OR_DECLINE, "M2"),

        // FOUL_CONTINUE / KNOCK_DOWN_CONTINUE omitted as coach-facing roots (NestedOnly / no menu).
    )

    /** H1 rows the live assigner already stamps from pending type (must stay aligned). */
    val H1_PENDING_TYPES: Set<PlayerDecisionType> =
        EXPECTED.filter { it.head == REGULAR_PLAYER_ACTION && it.stage == null }
            .map { it.decisionType }
            .toSet()
}
