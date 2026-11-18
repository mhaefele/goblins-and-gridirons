package com.mhaefele.gridiron.api.ai.dto

import com.mhaefele.gridiron.model.catalog.BonusPlay

/**
 * Fixed MultiDiscrete axis widths for [AiPolicyHead] (must match Python `HEAD_ACTION_NVEC`).
 *
 * # DEVIATION / TEMP: one shared additive `NVEC` (inactive→0) — **not** product architecture.
 * Target: per-head complete-move catalogs (cross products) — `ai/action-heads/BACKLOG.md` / HEADS.md.
 */
object AiPolicyHeadAxes {
    const val ACTOR = 10
    const val DEST = AiObsLayout.PITCH_SQUARE_COUNT // 165
    const val ESCAPE = 2
    const val CHALLENGE_TYPE = 15 // ChallengeClaimCondition.entries
    /**
     * Keep|reroll (H4) uses 0/1; Do-Over|decline (H5) uses 0/1; when both co-list on one
     * menu under H4, 0=keep 1=reroll 2=do-over (width 3). # DEVIATION from HEADS.md 2+2 —
     * co-list needs a third slot; revisit when splitting heads again.
     */
    const val BINARY = 3
    const val FACE_ORDER = 6 // 3!
    const val PLAY_BONUS_OR_DECLINE = 13 // 12 leftover + decline

    /** Gym MultiDiscrete nvec order — unused axes masked to slot 0 when inactive. */
    val NVEC: IntArray = intArrayOf(
        ACTOR,
        DEST,
        ESCAPE,
        CHALLENGE_TYPE,
        BINARY,
        FACE_ORDER,
        PLAY_BONUS_OR_DECLINE,
    )

    const val AXIS_ACTOR = 0
    const val AXIS_DEST = 1
    const val AXIS_ESCAPE = 2
    const val AXIS_CHALLENGE = 3
    const val AXIS_BINARY = 4
    const val AXIS_FACE = 5
    const val AXIS_PLAY_BONUS = 6

    /**
     * H7 leftover Play* catalog order (not full [BonusPlay]). Index 12 = decline.
     * Keep in sync with Python `H7_LEFTOVER_PLAYS`.
     */
    val H7_LEFTOVER_PLAYS: List<BonusPlay> = listOf(
        BonusPlay.`Gang Up`,
        BonusPlay.`Hold the Line`,
        BonusPlay.`Extra Effort`,
        BonusPlay.Sprint,
        BonusPlay.`Stick Close`,
        BonusPlay.Brace,
        BonusPlay.Underdog,
        BonusPlay.`Spiked Gauntlets`,
        BonusPlay.`Back on Your Feet`,
        BonusPlay.`Fresh Legs`,
        BonusPlay.`Dead Eye`,
        BonusPlay.`Hail Mary Pass`,
    )

    const val H7_DECLINE_INDEX = 12

    init {
        check(H7_LEFTOVER_PLAYS.size == 12) { "H7 leftover plays=${H7_LEFTOVER_PLAYS.size} != 12" }
        check(H7_DECLINE_INDEX == H7_LEFTOVER_PLAYS.size)
        check(NVEC.sum() == ACTOR + DEST + ESCAPE + CHALLENGE_TYPE + BINARY + FACE_ORDER + PLAY_BONUS_OR_DECLINE)
        check(com.mhaefele.gridiron.model.catalog.ChallengeClaimCondition.entries.size == CHALLENGE_TYPE) { "ChallengeClaimCondition.entries != CHALLENGE_TYPE=$CHALLENGE_TYPE" }
    }

    fun destLinearIndex(dest: AiPitchSquare): Int = dest.y * AiObsLayout.PLAY_WIDTH + dest.x

    fun actorAxisIndex(actorIndex: Int): Int {
        require(actorIndex in 1..ACTOR) { "actorIndex=$actorIndex out of 1..$ACTOR" }
        return actorIndex - 1
    }
}
