package com.mhaefele.gridiron.api.ai.dto

import com.mhaefele.gridiron.shared.Coordinate
import com.mhaefele.gridiron.shared.TeamSide

/**
 * Fixed board sizes and non-enum pack codes for [AiNestedObsDto] / [AiGameStateMapper] (schema v1).
 *
 * ## Enums on the DTO
 *
 * Prefer domain / AI enums and optional ints on the intermediate DTO (`null` = absent).
 * When flattening to a numeric vector, use [com.mhaefele.gridiron.api.ai.dto.internal.AiObsEncoding].
 *
 * ## Board indices (pitch + benches)
 *
 * | Index range | Meaning |
 * |-------------|---------|
 * | `0 .. [PITCH_SQUARE_COUNT]-1` (165) | Playable pitch (perspective-relative when [perspectiveSeat] is AWAY) |
 * | `[HOME_BENCH_START] .. +9` (165..174) | Perspective “us” dugout slots |
 * | `[AWAY_BENCH_START] .. +9` (175..184) | Perspective “them” dugout slots |
 *
 * Pitch: `index = (y - 1) * [PLAY_WIDTH] + (x - 1)` with `x ∈ [1, W]`, `y ∈ [1, H]`.
 * Obs [AiNestedObsDto.cells] use the full board space (linear pitch + benches). Packed legal-row
 * actor is a **roster player index** (same id on the cell that holds them). Dest / source pitch
 * in the pack are perspective [AiPitchSquare] (0-based) — harness [LegalAction] stays absolute.
 * Pathfinding / adjacency use pitch only.
 */
object AiObsLayout {
    /**
     * Learning-contract version (Kotlin DTO **and** Python gym / model packing).
     * Bump here and in `ai/gridiron_ai/constants.py` together when DTO fields, gym Dict
     * keys/shapes, or legal-row pack column widths change — not only when a JSON field is added.
     * v6: [AiCellObs.hasBall] replaced separate looseBall / holdsBall flags.
     * v7: gym Dict splits cells into pitch `(C,H,W)` + benches table (same 0..184 index space).
     * v8: drop play-bonus `HandSlot` (identity = kind); `BoardTarget` pack column is pitch-only.
     * v9: free factors only + sugarFactors; declineOffer / reroll / adjustByDoOver merges;
     * drop Reroll MultiDiscrete axis; omit CancelThrowTeammate from AI legals.
     * v10: Actor = roster playerIndex (1..MAX); same id on cell occupant; joint actor×kind
     * MultiDiscrete (pre–join-score); 0 = no-actor kinds.
     * v11: [AiHeldCheckObs] — held block faces / throw D6 / armour D6 for mid-check decisions.
     * v12: gym ``preferred_legal`` row flags for soft-mask sampling (DTO wire unchanged).
     * v13: per-player [AiPlayerAffordance] on [AiCellPlayerObs] (TD / claims / ball reach / reach bbox).
     * v14: training episode end + [AiHarnessStepDto.trainingOutcome] ([AiTrainingOutcome] drill grade).
     * v15: drop faceOrder MultiDiscrete head; AttachedBonus → sugar; omit chooseBlockFaceOrder
     * from AI kinds; add playSprint (RandomD6 Sprint mid-check).
     * v16: gym action = masked index into this step's legal rows (join-score policy);
     * legal-row pack = actor, kind, boardTarget, challengeSlot, attachedBonus, face0..2;
     * restore cancelThrowTeammate / chooseBlockFaceOrder; unmerge decline/adjust kinds;
     * ONNX emits chosen row index (masked argmax).
     * v17: legal-row pack appends sourceSquare metadata + per-step menu shuffle.
     * v18: source metadata is pitch `(x, y)` ints from Kotlin (not a linear board index)
     * so the encoder does not decode index→coords.
     * v19: dest / source are [AiPitchSquare] on the harness row (pack targetX/targetY,
     * sourceX/sourceY); drop linear dest index.
     * v20: harness `legalRows` wrap [com.mhaefele.gridiron.api.dto.response.LegalAction] + AI
     * flags only — drop wire factors / sugar / kindIndex / pitch sidecars; packer maps
     * absolute action → perspective pack ints. Schema 15 remains the only dual-path ONNX
     * fork — mutate 16+ in place / bump freely.
     * v21: harness [HarnessRewardSnapshotDto.players] (absolute coords + playerId) +
     * `ballCoordinate`; legal rows = LegalAction + curriculum flags only.
     * v22: [AiCellObs.pitchX]/[pitchY]/[distToBall] ints on the cell; reach bbox 0-based;
     * feature extractor stops inventing / renormalizing board geometry.
     * v23: legal-row pack appends actorHasBall / targetHasBall metadata (0/1; same sense as
     * [AiCellObs.hasBall]); bonus column = full [BonusPlay] vocab (hand codes) for any
     * [com.mhaefele.gridiron.api.dto.response.LegalAction.requiredBonusCard] (geometry twins
     * and Play* / Do-Over); per-play [AiLegalKind]s unchanged — folded before any dump used 23.
     * v24: legal-row pack appends throwSuccessChancePercent + blockDiceCount; N/A on optional
     * axes is [SENTINEL] (`-1`) — same as board optional ints (pitch dest/source, challenge slot,
     * actor, bonus, faces, throw %, block dice). Folded before dump used 24.
     * v25: cell pack drops menu-summary [AiPlayerAffordance] channels (TD/claim/pickup/reach bbox);
     * pitchX/Y/distToBall move next to terrain/hasBall so occupant fields are last. Nested JSON
     * may still carry affordance for tests; flat pack does not. Candidate row bits → PPO_STRATEGY.
     * Legal-row pack reordered (same 15 cols): kind → source square (aBall, srcXY, actor) →
     * dest (tBall, tgtXY) → block/throw → cards/faces — rhymes with cell hasBall/pitch/playerIndex
     * then blockDice/throwStat (folded before dump used 25).
     * v26: multi-head policy — drop packed `legalMoves` int matrix / join-score Discrete(1024).
     * Harness `legalRows` = [LegalAction] + catalogIndex + train stamps; [AiPolicyHead] is a
     * peer of the list on the step. Soft-mask stays on rows (train sampling). ONNX / expert
     * clone need re-export.
     * v27: ordered turn-action log (6× actorIndex+verb) + heldBallAtActionWindowOpen
     * (us/not-us from existing Grab It! set) — Markov facts for mid-turn claims.
     * Harness additive (no pack bump): [HarnessRewardSnapshotDto.turnActionLog] JSON twin
     * of the packed turn log — eval/debug must read that, not unpack policy `obs`.
     * Also harness-only: [HarnessRewardSnapshotDto.activeChallenges] (tableau titles for dumps).
     * Harness additive (no pack bump): [AiHarnessStepDto.trainingOutcomeWhy] +
     * [AiHarnessStepDto.trainingTerminal] — terminal reason + why next to win/loss/draw
     * [AiHarnessStepDto.trainingOutcome] for eval dumps.
     */
    const val SCHEMA_VERSION = 27

    const val PLAY_WIDTH = 11
    const val PLAY_HEIGHT = 15
    const val PITCH_SQUARE_COUNT = PLAY_WIDTH * PLAY_HEIGHT // 165

    /** Catalog max roster size per team — actor / cell playerIndex upper bound. */
    const val MAX_PLAYERS_PER_TEAM = 10
    const val BENCH_SLOTS = MAX_PLAYERS_PER_TEAM
    const val HOME_BENCH_START = PITCH_SQUARE_COUNT // 165
    const val AWAY_BENCH_START = HOME_BENCH_START + BENCH_SLOTS // 175
    const val BOARD_SLOT_COUNT = PITCH_SQUARE_COUNT + 2 * BENCH_SLOTS // 185

    /**
     * Absent / unused on the packed vector — [com.mhaefele.gridiron.api.ai.dto.internal.AiObsEncoding]
     * maps `null` → this. Present enums = raw ordinal; present ints = the value.
     */
    const val SENTINEL = -1

    /** Cap on block-die faces in one pool (Underdog / assisted max). */
    const val MAX_HELD_BLOCK_FACES = 3
    /** Pack width: kind + d6 + [MAX_HELD_BLOCK_FACES] face slots. */
    const val HELD_CHECK_FIELD_COUNT = 1 + 1 + MAX_HELD_BLOCK_FACES

    const val ACTIVE_CHALLENGE_SLOTS = 3
    /** [com.mhaefele.gridiron.model.catalog.BonusPlay.entries] — hand emb vocab. */
    const val BONUS_PLAY_COUNT = 20
    /** [com.mhaefele.gridiron.shared.AtomicAction.entries] — policy-facing verb on legal rows. */
    val ATOMIC_ACTION_COUNT: Int = com.mhaefele.gridiron.shared.AtomicAction.entries.size
    /** [com.mhaefele.gridiron.shared.ActionType.entries] — turn-log verb wire ordinals. */
    val ACTION_TYPE_COUNT: Int = com.mhaefele.gridiron.shared.ActionType.entries.size
    /** Live [BlockDieFace.ordinal]s on held-check obs. */
    val BLOCK_FACE_PACK_SIZE: Int = 5

    /**
     * Mid-turn hand capacity for obs: end-of-turn trim keeps 3, Clean Sweep allows 3 claims in one
     * turn → up to 6 before trim. Pad unused slots with null in obs.
     */
    const val BONUS_HAND_SLOTS = 6
    /** Match scalars on [AiNestedObsDto] before held-ball-at-window-open / turn log / challenges / …. */
    const val SCALAR_COUNT = 17
    /** Us/not-us from [com.mhaefele.gridiron.model.CardState.ballsPossessedAtTurnStart] — see [AiNestedObsDto.heldBallAtActionWindowOpen]. */
    const val HELD_BALL_AT_ACTION_WINDOW_OPEN_COUNT = 1
    /** Ordered pitch-action pad this coach turn — (actorIndex, verb) per slot. */
    const val TURN_ACTION_LOG_SLOTS = 6
    const val TURN_ACTION_LOG_FIELDS = 2
    const val TURN_ACTION_LOG_PACK = TURN_ACTION_LOG_SLOTS * TURN_ACTION_LOG_FIELDS
    const val DECK_FIELD_COUNT = 3
    /**
     * terrain + hasBall + pitchX + pitchY + distToBall + 10 occupant fields
     * (playerIndex … canThrowTeammate). No menu-summary affordance / reach bbox on the pack.
     */
    const val NUMBERS_PER_BOARD_CELL = 15

    /** Perspective 0-based pitch column from absolute playable coord. */
    fun pitchX0(absolute: Coordinate, perspectiveSeat: TeamSide): Int =
        toPerspectivePitchXy0(absolute, perspectiveSeat).x

    /** Perspective 0-based pitch row from absolute playable coord. */
    fun pitchY0(absolute: Coordinate, perspectiveSeat: TeamSide): Int =
        toPerspectivePitchXy0(absolute, perspectiveSeat).y

    /** Chebyshev steps; [SENTINEL] when [ball] is null. */
    fun distToBall(cell: Coordinate, ball: Coordinate?): Int {
        if (ball == null) return SENTINEL
        return maxOf(kotlin.math.abs(cell.x - ball.x), kotlin.math.abs(cell.y - ball.y))
    }

    /**
     * Packed learning obs length (declaration-order concat on [AiNestedObsDto]).
     * Must match `ai/gridiron_ai/model/constants.py` `OBSERVATION_VECTOR_LENGTH`.
     */
    const val OBSERVATION_VECTOR_LENGTH =
        SCALAR_COUNT + HELD_BALL_AT_ACTION_WINDOW_OPEN_COUNT + TURN_ACTION_LOG_PACK +
            ACTIVE_CHALLENGE_SLOTS * 2 + DECK_FIELD_COUNT + BONUS_HAND_SLOTS + HELD_CHECK_FIELD_COUNT +
            BOARD_SLOT_COUNT * NUMBERS_PER_BOARD_CELL

    // --- move pack (sealed MoveValue): 1..6 fixed; 7 = RandomD6 ---
    const val MOVE_RANDOM_D6 = 7

    // --- throw pack (sealed ThrowStat): 1 = Unthrowable; 2..6 = threshold ---
    const val THROW_UNTHROWABLE = 1

    // --- armour pack (sealed ArmourStat): 1 = NoArmour; 2..6 = threshold ---
    const val ARMOUR_NONE = 1

    fun squareIndex(x: Int, y: Int): Int {
        require(x in 1..PLAY_WIDTH && y in 1..PLAY_HEIGHT) { "Playable coord out of range: ($x,$y)" }
        return (y - 1) * PLAY_WIDTH + (x - 1)
    }

    fun coordinate(pitchIndex: Int): Pair<Int, Int> {
        require(pitchIndex in 0 until PITCH_SQUARE_COUNT) { "Pitch index out of range: $pitchIndex" }
        val y = pitchIndex / PLAY_WIDTH + 1
        val x = pitchIndex % PLAY_WIDTH + 1
        return x to y
    }

    /**
     * Perspective-relative [AiPitchSquare] from absolute playable [Coordinate] (`1..W` / `1..H`).
     * HOME identity; AWAY 180° rotate. Pack-private dest / source columns.
     */
    fun toPerspectivePitchXy0(absolute: Coordinate, perspectiveSeat: TeamSide): AiPitchSquare {
        require(absolute.x in 1..PLAY_WIDTH && absolute.y in 1..PLAY_HEIGHT) {
            "Playable coord out of range: (${absolute.x},${absolute.y})"
        }
        val x0 = absolute.x - 1
        val y0 = absolute.y - 1
        return when (perspectiveSeat) {
            TeamSide.HOME -> AiPitchSquare(x0, y0)
            TeamSide.AWAY -> AiPitchSquare(PLAY_WIDTH - 1 - x0, PLAY_HEIGHT - 1 - y0)
        }
    }

    fun isPitchIndex(index: Int): Boolean = index in 0 until PITCH_SQUARE_COUNT

    fun isHomeBenchIndex(index: Int): Boolean = index in HOME_BENCH_START until (HOME_BENCH_START + BENCH_SLOTS)

    fun isAwayBenchIndex(index: Int): Boolean = index in AWAY_BENCH_START until (AWAY_BENCH_START + BENCH_SLOTS)

    fun isBenchIndex(index: Int): Boolean = isHomeBenchIndex(index) || isAwayBenchIndex(index)

    fun benchSlot(index: Int): Int =
        when {
            isHomeBenchIndex(index) -> index - HOME_BENCH_START
            isAwayBenchIndex(index) -> index - AWAY_BENCH_START
            else                    -> throw IllegalArgumentException("Not a bench index: $index")
        }

    fun homeBenchIndex(slot: Int): Int {
        require(slot in 0 until BENCH_SLOTS) { "Bench slot out of range: $slot" }
        return HOME_BENCH_START + slot
    }

    fun awayBenchIndex(slot: Int): Int {
        require(slot in 0 until BENCH_SLOTS) { "Bench slot out of range: $slot" }
        return AWAY_BENCH_START + slot
    }

    /**
     * Map an absolute pitch/bench index into the obs / legal-factor index for [perspectiveSeat].
     *
     * HOME → identity. AWAY → 180° pitch rotation plus bench regions swapped so `165..174` is always
     * “us” and `175..184` is always “them”.
     */
    fun toPerspectiveIndex(absoluteIndex: Int, perspectiveSeat: TeamSide): Int =
        when (perspectiveSeat) {
            TeamSide.HOME -> absoluteIndex
            TeamSide.AWAY ->
                when {
                    isPitchIndex(absoluteIndex)     -> {
                        val (x, y) = coordinate(absoluteIndex)
                        squareIndex(PLAY_WIDTH - x + 1, PLAY_HEIGHT - y + 1)
                    }
                    isHomeBenchIndex(absoluteIndex) -> awayBenchIndex(benchSlot(absoluteIndex))
                    isAwayBenchIndex(absoluteIndex) -> homeBenchIndex(benchSlot(absoluteIndex))
                    else                            -> throw IllegalArgumentException("Board index out of range: $absoluteIndex")
                }
        }
}

/** Relative to [AiHarnessStepDto.perspectiveSeat] — not absolute [TeamSide]. */
enum class AiTeamRel {
    US,
    THEM,
    ;

    fun reverse(): AiTeamRel =
        when (this) {
            US   -> THEM
            THEM -> US
        }
}

/**
 * Pitch / dugout terrain for [AiCellObs].
 *
 * Cell *index* is perspective-relative. End-zone codes are too: [END_ZONE_HOME] = perspective’s
 * own end, [END_ZONE_AWAY] = opponent’s (scoring) end — legacy wire names, not absolute [TeamSide].
 */
enum class AiTerrain {
    FIELD,
    END_ZONE_HOME,
    END_ZONE_AWAY,
    TRAPDOOR,
    BLOCKED,
    BENCH,
}

