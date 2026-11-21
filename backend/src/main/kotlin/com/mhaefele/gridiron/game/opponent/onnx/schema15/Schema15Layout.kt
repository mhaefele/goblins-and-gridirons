package com.mhaefele.gridiron.game.opponent.onnx.schema15

/** SCHEMA15_DELETE — delete this file with the schema15 package (see Schema15Delete; grep SCHEMA15_DELETE). */

import com.mhaefele.gridiron.api.ai.dto.AiObsLayout

/**
 * Frozen MultiDiscrete / factor-logit **and** float-obs layout for classpath ONNX schemaVersion=15.
 *
 * Delete this whole `schema15` package once all opponents are re-exported at schema 16+.
 * Kind ordinals, head sizes, and [OBSERVATION_VECTOR_LENGTH] must stay byte-stable —
 * do not reorder [Schema15LegalKind] or thin/grow the obs pack to match live [AiObsLayout].
 */
object Schema15Layout {
    const val SCHEMA_VERSION = 15

    const val PITCH_SQUARE_COUNT = AiObsLayout.PITCH_SQUARE_COUNT
    const val MAX_PLAYERS_PER_TEAM = AiObsLayout.MAX_PLAYERS_PER_TEAM
    const val BOARD_SLOT_COUNT = AiObsLayout.BOARD_SLOT_COUNT
    const val ACTIVE_CHALLENGE_SLOTS = AiObsLayout.ACTIVE_CHALLENGE_SLOTS
    const val BONUS_HAND_SLOTS = AiObsLayout.BONUS_HAND_SLOTS
    const val MAX_HELD_BLOCK_FACES = AiObsLayout.MAX_HELD_BLOCK_FACES
    /** Pack width: kind + d6 + [MAX_HELD_BLOCK_FACES] face slots. */
    const val HELD_CHECK_FIELD_COUNT = 1 + 1 + MAX_HELD_BLOCK_FACES
    const val SCALAR_COUNT = 17
    const val DECK_FIELD_COUNT = 3
    /**
     * terrain + hasBall + 19 player fields (stats + affordances + reach bbox).
     * Live [AiObsLayout.NUMBERS_PER_BOARD_CELL] is thinner (schema 25+) — do not alias.
     */
    const val NUMBERS_PER_BOARD_CELL = 21
    /** Absent optional ints on the schema-15 float vector. */
    const val SENTINEL = -1
    /**
     * No free actor on this kind / empty cell playerIndex pad.
     * Live learning pack uses [AiObsLayout.SENTINEL] (−1); schema-15 ONNX was trained with **0**.
     */
    const val UNUSED_PLAYER_INDEX = 0

    /** Packed legal-row width: actor×kind, boardTarget, challengeSlot. */
    const val ACTION_FACTOR_COUNT = 3

    val ACTOR_KIND_HEAD_SIZE: Int = (MAX_PLAYERS_PER_TEAM + 1) * Schema15LegalKind.entries.size
    val BOARD_TARGET_HEAD_SIZE: Int = PITCH_SQUARE_COUNT + 1
    val CHALLENGE_SLOT_HEAD_SIZE: Int = ACTIVE_CHALLENGE_SLOTS + 1
    val ACTION_HEAD_SIZES: IntArray = intArrayOf(ACTOR_KIND_HEAD_SIZE, BOARD_TARGET_HEAD_SIZE, CHALLENGE_SLOT_HEAD_SIZE)
    val ACTION_LOGIT_WIDTH: Int = ACTION_HEAD_SIZES.sum()

    const val FACTOR_ACTOR_KIND = 0
    const val FACTOR_BOARD_TARGET = 1
    const val FACTOR_CHALLENGE_SLOT = 2
    val FACTOR_SAMPLE_ORDER: IntArray = intArrayOf(FACTOR_ACTOR_KIND, FACTOR_BOARD_TARGET, FACTOR_CHALLENGE_SLOT)

    /**
     * Classpath product ONNX input width (manifest `observationVectorLength`).
     * Frozen at schema-15 export — **not** live [AiObsLayout.OBSERVATION_VECTOR_LENGTH].
     * Flatten via [Schema15ObsPacker], never live [com.mhaefele.gridiron.api.ai.mapping.AiObsPacker].
     */
    const val OBSERVATION_VECTOR_LENGTH = SCALAR_COUNT + ACTIVE_CHALLENGE_SLOTS * 2 + DECK_FIELD_COUNT + BONUS_HAND_SLOTS + HELD_CHECK_FIELD_COUNT + BOARD_SLOT_COUNT * NUMBERS_PER_BOARD_CELL

    init {
        check(OBSERVATION_VECTOR_LENGTH == 3922) { "schema-15 obs length must stay 3922 (was $OBSERVATION_VECTOR_LENGTH)" }
        check(ACTOR_KIND_HEAD_SIZE == 374) { "schema-15 actor×kind head must stay 374 (was $ACTOR_KIND_HEAD_SIZE)" }
        check(ACTION_LOGIT_WIDTH == 544) { "schema-15 logit width must stay 544 (was $ACTION_LOGIT_WIDTH)" }
    }
}
