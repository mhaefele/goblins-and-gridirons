package com.mhaefele.gridiron.shared

/**
 * Policy-facing verb / don’t — many [ActionType]s map to one atom.
 *
 * See `ai/action-heads/atomic-actions.md` and `ai/action-heads/action-type-menu.md`.
 */
enum class AtomicAction {
    Run,
    Mark,
    Sidestep,
    Throw,
    ThrowTeammateSelect,
    ThrowTeammate,
    Block,
    Foul,
    StandUp,
    Reserves,
    PlaceLooseBall,
    Decline,
    PlayBonus,
    DoOver,
    Reroll,
    FaceOrder,
    ClaimChallenge,
    ReplaceChallenge,
}
