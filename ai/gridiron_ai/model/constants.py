"""Fixed sizes for the Python training harness (must match Kotlin AI schema).

Owner: ``SCHEMA_VERSION`` + obs pack widths shared by ``obs`` / ``features``.
Bump on both sides when packing, gym Dict, or pack columns change. Field semantics:
Kotlin DTOs. See ``ai/OWNERSHIP.md`` / ``DESIGN.md`` / ``PPO_STRATEGY.md``.

Packed ``obs`` is policy-only. Do **not** reverse-engineer the float vector for eval /
reward / curriculum — harness JSON (``rewards``, ``legalRows``) is the readable contract.
Turn-action history: ``rewards.turnActionLog``, not the packed turn-log band.
"""

# v27: turn-action log (6× actor+verb) + heldBallAtActionWindowOpen (us/not-us from Grab It! set).
#      Harness additive (no pack bump): rewards.turnActionLog JSON twin — read that, not obs.
# v26: complete-move Discrete(1870); drop packed legalMoves / join-score Discrete(1024);
# harness legalRows carry catalogIndex + typed resolve keys.
# v25: cell pack drops menu-summary affordance/reach bbox; pitchX/Y/dist after hasBall.
# Schema 15 is the only dual-path ONNX fork (legacy).
SCHEMA_VERSION = 27

PLAY_WIDTH = 11
PLAY_HEIGHT = 15
PITCH_SQUARE_COUNT = PLAY_WIDTH * PLAY_HEIGHT  # 165
MAX_PLAYERS_PER_TEAM = 10  # catalog max roster; actor / cell playerIndex upper bound
BENCH_SLOTS = MAX_PLAYERS_PER_TEAM
BOARD_SLOT_COUNT = PITCH_SQUARE_COUNT + 2 * BENCH_SLOTS  # 185

ACTIVE_CHALLENGE_SLOTS = 3
# Legal-row / hand BonusPlay: SENTINEL (-1) = none; 0..BONUS_PLAY_COUNT-1 = ordinal.
BONUS_PLAY_COUNT = 20
BLOCK_FACE_PACK_SIZE = 5  # live BlockDieFace ordinals; SENTINEL = unused
# Mid-turn max: ≤3 after EOT trim + up to 3 claims (Clean Sweep); pad unused with null.
BONUS_HAND_SLOTS = 6
MISSING_OPTIONAL_FIELD = -1  # = Kotlin AiObsLayout.SENTINEL

ATOMIC_ACTION_COUNT = 18  # Kotlin AtomicAction.entries (must match)
ACTION_TYPE_COUNT = 33  # Kotlin ActionType.entries (must match; turn-log verb ordinals)
# Actor playerIndex: SENTINEL = unused; 1..MAX_PLAYERS_PER_TEAM = roster slot + 1.
# Emb table still has a pad row at index 0 (wire -1 → emb 0).
ACTOR_PLAYER_INDEX_COUNT = MAX_PLAYERS_PER_TEAM + 1  # emb rows: pad + 1..MAX

# terrain, hasBall, pitchX/Y, distToBall, then occupant (playerIndex … canThrowTeammate)
NUMBERS_PER_BOARD_CELL = 15
CELL_CH_TERRAIN = 0
CELL_CH_HAS_BALL = 1
CELL_CH_PITCH_X = 2
CELL_CH_PITCH_Y = 3
CELL_CH_DIST_TO_BALL = 4
CELL_CH_PLAYER_INDEX = 5
CELL_CH_TEAM_REL = 6
CELL_CH_STATUS = 7
CELL_CH_TURN_ENDED = 8
CELL_CH_MOVE = 9
CELL_CH_BLOCK_DICE = 10
CELL_CH_THROW_STAT = 11
CELL_CH_ARMOUR = 12
CELL_CH_ABILITY = 13
CELL_CH_CAN_THROW_TEAMMATE = 14

# Match scalars before heldBallAtActionWindowOpen / turnActionLog / challenges / … (DTO order).
SCALAR_COUNT = 17
SCALAR_CH_PHASE = 1  # embedded separately in the feature extractor
HELD_BALL_AT_ACTION_WINDOW_OPEN_COUNT = 1
TURN_ACTION_LOG_SLOTS = 6
TURN_ACTION_LOG_FIELDS = 2  # actorIndex, verb
TURN_ACTION_LOG_PACK = TURN_ACTION_LOG_SLOTS * TURN_ACTION_LOG_FIELDS
DECK_FIELD_COUNT = 3
MAX_HELD_BLOCK_FACES = 3
HELD_CHECK_FIELD_COUNT = 1 + 1 + MAX_HELD_BLOCK_FACES  # kind, d6, face0..2

# Packed ``obs`` concat (AiObsPacker / AiObsLayout) — same numbers as the gym Dict split.
OBSERVATION_VECTOR_LENGTH = (
    SCALAR_COUNT
    + HELD_BALL_AT_ACTION_WINDOW_OPEN_COUNT
    + TURN_ACTION_LOG_PACK
    + ACTIVE_CHALLENGE_SLOTS * 2
    + DECK_FIELD_COUNT
    + BONUS_HAND_SLOTS
    + HELD_CHECK_FIELD_COUNT
    + BOARD_SLOT_COUNT * NUMBERS_PER_BOARD_CELL
)
assert OBSERVATION_VECTOR_LENGTH == 2825

# Embedding row counts = enum size + 1 pad row (wire -1 → last emb row).
# Sync with TurnPhase / AiTerrain / AiTeamRel / PlayerStatus / ChallengeClaimCondition /
# BonusPlay / PlayerAbility / AiHeldCheckKind / BlockDieFace when those enums gain a value.
TURN_PHASE_VOCAB = 7 + 1
AI_TERRAIN_VOCAB = 6 + 1
AI_TEAM_REL_VOCAB = 2 + 1
PLAYER_STATUS_VOCAB = 3 + 1
CHALLENGE_CONDITION_VOCAB = 15 + 1
BONUS_PLAY_VOCAB = BONUS_PLAY_COUNT + 1
PLAYER_ABILITY_VOCAB = 31 + 1
# playerIndex emb: row 0 = pad (wire -1); rows 1..MAX = roster.
PLAYER_INDEX_VOCAB = ACTOR_PLAYER_INDEX_COUNT
AI_HELD_CHECK_KIND_VOCAB = 3 + 1  # BLOCK_FACES / THROW_D6 / ARMOUR_D6
BLOCK_DIE_FACE_VOCAB = 5 + 1  # SMASH / FLATTEN / SHOVE / TACKLE / MISS
# Turn-log verb = ActionType ordinal (+ pad). Non-pitch rows pack SENTINEL verb (actor kept).
ACTION_TYPE_VOCAB = ACTION_TYPE_COUNT + 1

# Dict observation keys (env → policy). Legal menus are harness-only (typed rows), not obs tensors.
OBS_KEY_SCALARS = "scalars"
OBS_KEY_HELD_BALL_AT_ACTION_WINDOW_OPEN = "held_ball_at_action_window_open"
OBS_KEY_TURN_ACTION_LOG = "turn_action_log"
OBS_KEY_CHALLENGES = "challenges"
OBS_KEY_DECK = "deck"
OBS_KEY_HAND = "hand"
OBS_KEY_HELD_CHECK = "held_check"
OBS_KEY_PITCH = "pitch"
OBS_KEY_BENCHES = "benches"
# Catalog soft-mask flags (int8 × GYM_CATALOG_N) — train logit bias only, not FE features.
OBS_KEY_SOFT_MASK_LEGAL = "soft_mask_legal"
SOFT_MASK_LOGIT_BIAS = 2.5

# Spatial finish-B gather keys (pad covers expert max menu ~835). Not an annotation
# sidecar — policy gathers CNN map @ pitchActorLin/pitchDestLin for geometry cells.
LEGAL_GATHER_PAD = 1024
OBS_KEY_LEGAL_CATALOG_INDEX = "legal_catalog_index"
OBS_KEY_LEGAL_PITCH_ACTOR_LIN = "legal_pitch_actor_lin"
OBS_KEY_LEGAL_PITCH_DEST_LIN = "legal_pitch_dest_lin"
OBS_KEY_LEGAL_GATHER_COUNT = "legal_gather_count"

# Gym keys the feature extractor reads.
OBS_KEYS_GAME_STATE = (
    OBS_KEY_SCALARS,
    OBS_KEY_HELD_BALL_AT_ACTION_WINDOW_OPEN,
    OBS_KEY_TURN_ACTION_LOG,
    OBS_KEY_CHALLENGES,
    OBS_KEY_DECK,
    OBS_KEY_HAND,
    OBS_KEY_HELD_CHECK,
    OBS_KEY_PITCH,
    OBS_KEY_BENCHES,
)
