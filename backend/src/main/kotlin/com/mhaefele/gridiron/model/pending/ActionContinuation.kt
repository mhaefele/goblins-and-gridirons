package com.mhaefele.gridiron.model.pending

import com.fasterxml.jackson.annotation.JsonSubTypes
import com.fasterxml.jackson.annotation.JsonTypeInfo
import com.mhaefele.gridiron.shared.TurnPhase

/** Open player-action FSM. Nested-only — park under RegularPlayerAction.delegate. */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, include = JsonTypeInfo.As.PROPERTY, property = "kind")
@JsonSubTypes(
    JsonSubTypes.Type(value = RunContinuation::class, name = "runContinue"),
    JsonSubTypes.Type(value = MarkContinuation::class, name = "markContinue"),
    JsonSubTypes.Type(value = SidestepContinuation::class, name = "sidestepContinue"),
    JsonSubTypes.Type(value = BallGuardContinuation::class, name = "ballGuardContinue"),
    JsonSubTypes.Type(value = KnockDownContinuation::class, name = "knockDownContinue"),
    JsonSubTypes.Type(value = ArmourCheckContinuation::class, name = "armourCheckContinue"),
    JsonSubTypes.Type(value = ThrowContinuation::class, name = "throwContinue"),
    JsonSubTypes.Type(value = ThrowTeammateContinuation::class, name = "throwTeammateContinue"),
    JsonSubTypes.Type(value = BlockContinuation::class, name = "blockContinue"),
    JsonSubTypes.Type(value = FoulContinuation::class, name = "foulContinue"),
    JsonSubTypes.Type(value = StandUpContinuation::class, name = "standUpContinue"),
    JsonSubTypes.Type(value = ReservesContinuation::class, name = "reservesContinue"),
)
sealed class ActionContinuation : PendingDecision(), PendingDecisionSlot.NestedOnly {
    override val phase: TurnPhase = TurnPhase.PLAYER_ACTION
    override fun awaitsOpenActionComplete(): Boolean = isFinished()
}
