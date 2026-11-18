package com.mhaefele.gridiron.api.ai.dto

import com.mhaefele.gridiron.api.dto.response.LegalAction
import com.mhaefele.gridiron.shared.AtomicAction

/**
 * One harness legal row for multi-head policy — engine [LegalAction] plus head resolve keys.
 *
 * Policy samples head axes ([AiPolicyHead]); resolve matches these keys to a row and submits
 * [action].id. No packed int-row encoding — sidecars / richer row meta are TODO
 * (`ai/action-heads/PLAN.md` per-move metadata).
 */
data class AiLegalChoiceDto(
    val action: LegalAction,
    val policyHead: AiPolicyHead,
    val atomicAction: AtomicAction,
    /**
     * Roster playerIndex `1..MAX_PLAYERS_PER_TEAM` when the head uses an actor axis; else null.
     * TODO(H1 TT actor): one-shot ThrowTeammate packs thrown id today — confirm axis story.
     */
    val actorIndex: Int? = null,
    /** Perspective 0-based pitch dest when the head uses dest; else null. */
    val dest: AiPitchSquare? = null,
    /**
     * H1e only: `false` = take geometry row, `true` = escape (Decline). Null on other heads.
     */
    val escape: Boolean? = null,
    /** H2/H3: [com.mhaefele.gridiron.model.catalog.ChallengeClaimCondition.ordinal]. */
    val challengeType: Int? = null,
    /**
     * H4: `0` = keep (Decline), `1` = reroll.
     * H5: `0` = adjust (Do-Over), `1` = decline.
     */
    val binaryChoice: Int? = null,
    /** H6: index into distinct face-order permutations of the rolled bag (`0..5`). */
    val faceOrderIndex: Int? = null,
    /**
     * H7: `0..11` leftover Play* type index ([AiPolicyHeadAxes.H7_LEFTOVER_PLAYS]),
     * or `12` = decline.
     */
    val playBonusIndex: Int? = null,
    /**
     * Would grade [TrainingDrillStatus.PASS] on the opening coach turn.
     * Choice drills may flag a strict PASS subset while [softMaskLegal] covers a wider class.
     */
    val passingLegal: Boolean = false,
    /**
     * Rows that receive soft-mask logit bias (train sampling tilt). Does **not** remove other
     * legal rows. Remap onto active head axes in Python — not a policy feature.
     */
    val softMaskLegal: Boolean = false,
)
