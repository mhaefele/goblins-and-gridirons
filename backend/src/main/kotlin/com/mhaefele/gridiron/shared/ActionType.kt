package com.mhaefele.gridiron.shared

enum class ActionType(val atomicAction: AtomicAction) {
    RUN(AtomicAction.Run),
    MARK(AtomicAction.Mark),
    THROW(AtomicAction.Throw),
    /** Ogre / Troll / Oakwalker throw an adjacent smaller team-mate — select which teammate. */
    THROW_TEAMMATE_SELECT(AtomicAction.ThrowTeammateSelect),
    /** Throw Team-mate landing (or non-human one-shot with teammate + dest). */
    THROW_TEAMMATE(AtomicAction.ThrowTeammate),
    BLOCK(AtomicAction.Block),
    /** Open player vs adjacent Prone opposition (digest § Foul). */
    FOUL(AtomicAction.Foul),
    SIDESTEP(AtomicAction.Sidestep),
    STAND_UP(AtomicAction.StandUp),
    RESERVES(AtomicAction.Reserves),
    /** Shared don’t: skip grant, decline bonus, decline QR free throw, keep held roll, … */
    DECLINE(AtomicAction.Decline),
    /** Decline Throw Team-mate after selecting a team-mate — restores the regular action pick. Until undo. */
    CANCEL_THROW_TEAMMATE(AtomicAction.Decline),
    CHOOSE_BLOCK_REROLL(AtomicAction.Reroll),
    CHOOSE_BLOCK_FACE_ORDER(AtomicAction.FaceOrder),
    CHOOSE_THROW_REROLL(AtomicAction.Reroll),
    /** Do-Over — re-roll a held throw check. */
    ADJUST_THROW_BY_DO_OVER(AtomicAction.DoOver),
    /** Do-Over — re-roll held block dice. */
    ADJUST_BLOCK_BY_DO_OVER(AtomicAction.DoOver),
    /** Do-Over — re-roll a held armour check. */
    ADJUST_ARMOUR_BY_DO_OVER(AtomicAction.DoOver),
    PLACE_LOOSE_BALL(AtomicAction.PlaceLooseBall),
    PLAY_GANG_UP(AtomicAction.PlayBonus),
    PLAY_HOLD_THE_LINE(AtomicAction.PlayBonus),
    PLAY_EXTRA_EFFORT(AtomicAction.PlayBonus),
    PLAY_STICK_CLOSE(AtomicAction.PlayBonus),
    PLAY_BACK_ON_YOUR_FEET(AtomicAction.PlayBonus),
    PLAY_FRESH_LEGS(AtomicAction.PlayBonus),
    PLAY_BRACE(AtomicAction.PlayBonus),
    PLAY_UNDERDOG(AtomicAction.PlayBonus),
    PLAY_SPIKED_GAUNTLETS(AtomicAction.PlayBonus),
    PLAY_DEAD_EYE(AtomicAction.PlayBonus),
    PLAY_HAIL_MARY(AtomicAction.PlayBonus),
    PLAY_SPRINT(AtomicAction.PlayBonus),
    CLAIM_CHALLENGE(AtomicAction.ClaimChallenge),
    REPLACE_CHALLENGE(AtomicAction.ReplaceChallenge),
}
