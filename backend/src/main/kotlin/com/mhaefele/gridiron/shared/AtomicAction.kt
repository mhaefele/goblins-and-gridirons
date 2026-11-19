package com.mhaefele.gridiron.shared

/**
 * Policy-facing verb / don’t — many [ActionType]s map to one atom.
 *
 * Many [com.mhaefele.gridiron.model.ActionType]s map here; GUI/menu work → `ai/BACKLOG.md` AI2.33–35.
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
