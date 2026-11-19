package com.mhaefele.gridiron.api.ai.dto

/**
 * Which policy menu family owns this step's legal menu (same menu ⇒ one head).
 *
 * Axes / sizes: [AiPolicyHeadAxes]. Stamped once on [AiHarnessStepDto.policyHead];
 * each row carries [AiLegalChoiceDto.catalogIndex] into that family's band.
 * Learning narrative: `ai/PPO_STRATEGY.md`; open work: `ai/action-heads/BACKLOG.md`.
 */
enum class AiPolicyHead {
    /** H1 — open RPA / placement; catalog actor×dest (1650). */
    REGULAR_PLAYER_ACTION,

    /** H1e — geometry+escape; takes share H1 geometry; escape is one shared slot. */
    GEOMETRY_OR_ESCAPE,

    /** H2 — challenge condition type (Claim); catalog size 15. */
    CLAIM_CHALLENGE,

    /** H3 — challenge condition type (Replace); catalog size 15 (own menu). */
    REPLACE_CHALLENGE,

    /** H4 — keep | reroll (| Do-Over when co-listed); catalog size 3. */
    KEEP_OR_REROLL,

    /** H5 — adjust (Do-Over) | decline; catalog size 2. */
    DO_OVER_OR_DECLINE,

    /** H6 — block face permutation (3!); catalog size 6. */
    BLOCK_FACE_ORDER,

    /** H7 — leftover Play* type or decline; catalog size 13. */
    PLAY_BONUS_OR_DECLINE,

    /** H8 — Ball Guard; dest-linear 165 by coordinate (not direction). */
    BALL_GUARD,
}
