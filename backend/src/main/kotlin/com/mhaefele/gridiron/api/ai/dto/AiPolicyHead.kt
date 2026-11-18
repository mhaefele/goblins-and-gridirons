package com.mhaefele.gridiron.api.ai.dto

/**
 * Which policy head owns this step's legal menu (same menu ⇒ same head).
 *
 * Axes / sizes: `ai/action-heads/HEADS.md`. Resolve keys ride on [AiLegalChoiceDto]
 * (actor / dest / escape / …) — not a packed int row.
 *
 * Ordinals are stable wire ids for Python [MultiDiscrete] routing.
 */
enum class AiPolicyHead {
    /** H1 — open RPA / placement; target catalog actor×dest (1650). Collisions → pick-first TEMP. */
    REGULAR_PLAYER_ACTION,

    /** H1e — geometry+escape; target catalog actor×dest×escape (3300). */
    GEOMETRY_OR_ESCAPE,

    /** H2 — challenge condition type (Claim); catalog size 15. */
    CLAIM_CHALLENGE,

    /** H3 — challenge condition type (Replace); catalog size 15 (own menu). */
    REPLACE_CHALLENGE,

    /** H4 — keep | reroll; catalog size 2. */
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
