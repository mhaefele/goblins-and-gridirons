"""Slice Kotlin-packed obs into the Dict observation the policy reads.

Owner: float vector → gym Dict keys/spaces. Kotlin owns field values and packing
(``AiObsPacker`` / expert dump). Legal menus are typed harness rows (not in this Dict).
Used by ``env``. See ``ai/OWNERSHIP.md`` / ``DESIGN.md``.

**Do not reverse-engineer this vector for harness concerns.** Eval / reward / curriculum
read ``rewards`` + ``legalRows`` JSON. Turn-action log for humans:
``HarnessRewardSnapshotDto.turnActionLog`` — not the packed ``turn_action_log`` band.
"""

from __future__ import annotations

import numpy as np
from gymnasium import spaces

from gridiron_ai.model.constants import (
    ACTIVE_CHALLENGE_SLOTS,
    HELD_BALL_AT_ACTION_WINDOW_OPEN_COUNT,
    BENCH_SLOTS,
    BONUS_HAND_SLOTS,
    BOARD_SLOT_COUNT,
    DECK_FIELD_COUNT,
    HELD_CHECK_FIELD_COUNT,
    LEGAL_GATHER_PAD,
    MISSING_OPTIONAL_FIELD,
    NUMBERS_PER_BOARD_CELL,
    OBSERVATION_VECTOR_LENGTH,
    OBS_KEY_HELD_BALL_AT_ACTION_WINDOW_OPEN,
    OBS_KEY_BENCHES,
    OBS_KEY_CHALLENGES,
    OBS_KEY_DECK,
    OBS_KEY_HAND,
    OBS_KEY_HELD_CHECK,
    OBS_KEY_LEGAL_CATALOG_INDEX,
    OBS_KEY_LEGAL_GATHER_COUNT,
    OBS_KEY_LEGAL_PITCH_ACTOR_LIN,
    OBS_KEY_LEGAL_PITCH_DEST_LIN,
    OBS_KEY_PITCH,
    OBS_KEY_SCALARS,
    OBS_KEY_SOFT_MASK_LEGAL,
    OBS_KEY_TURN_ACTION_LOG,
    PITCH_SQUARE_COUNT,
    PLAY_HEIGHT,
    PLAY_WIDTH,
    SCALAR_COUNT,
    TURN_ACTION_LOG_FIELDS,
    TURN_ACTION_LOG_PACK,
    TURN_ACTION_LOG_SLOTS,
)
from gridiron_ai.model.heads import GYM_CATALOG_N


def dict_observation_space() -> spaces.Dict:
    """Board / hand Dict + soft-mask + spatial gather keys for MaskablePPO.

    Soft-mask Box is train sampling juice (policy logit bias), not a board feature —
    the features extractor ignores it. Strength stays on ``policy.soft_mask_strength``.

    Gather keys (``legal_*`` pad) are finish-B spatial bind inputs — not an annotation
    sidecar. FE ignores them; policy gathers the CNN map at stamped pitch lins.

    # DEVIATION / DO NOT: SB3 pickles this entire Dict into every model zip. Treat shapes/dtypes
    # as a frozen wire schema. Strength / curriculum knobs stay off this Box.
    """
    cell_low = float(MISSING_OPTIONAL_FIELD)
    return spaces.Dict(
        {
            OBS_KEY_SCALARS: spaces.Box(low=cell_low, high=1.0e6, shape=(SCALAR_COUNT,), dtype=np.float32),
            OBS_KEY_HELD_BALL_AT_ACTION_WINDOW_OPEN: spaces.Box(
                low=cell_low, high=1.0e6, shape=(HELD_BALL_AT_ACTION_WINDOW_OPEN_COUNT,), dtype=np.float32
            ),
            OBS_KEY_TURN_ACTION_LOG: spaces.Box(
                low=cell_low,
                high=1.0e6,
                shape=(TURN_ACTION_LOG_SLOTS, TURN_ACTION_LOG_FIELDS),
                dtype=np.float32,
            ),
            OBS_KEY_CHALLENGES: spaces.Box(
                low=0.0, high=1.0e6, shape=(ACTIVE_CHALLENGE_SLOTS, 2), dtype=np.float32
            ),
            OBS_KEY_DECK: spaces.Box(low=0.0, high=1.0e6, shape=(DECK_FIELD_COUNT,), dtype=np.float32),
            OBS_KEY_HAND: spaces.Box(low=0.0, high=1.0e6, shape=(BONUS_HAND_SLOTS,), dtype=np.float32),
            OBS_KEY_HELD_CHECK: spaces.Box(
                low=0.0, high=1.0e6, shape=(HELD_CHECK_FIELD_COUNT,), dtype=np.float32
            ),
            OBS_KEY_PITCH: spaces.Box(
                low=cell_low,
                high=1.0e6,
                shape=(NUMBERS_PER_BOARD_CELL, PLAY_HEIGHT, PLAY_WIDTH),
                dtype=np.float32,
            ),
            OBS_KEY_BENCHES: spaces.Box(
                low=cell_low,
                high=1.0e6,
                shape=(2, BENCH_SLOTS, NUMBERS_PER_BOARD_CELL),
                dtype=np.float32,
            ),
            # Bias channel only — extractor does not read this; do not treat as features.
            OBS_KEY_SOFT_MASK_LEGAL: spaces.Box(
                low=0, high=1, shape=(GYM_CATALOG_N,), dtype=np.int8
            ),
            # Finish-B gather (spatial B) — pad unused slots with -1; count is live length.
            OBS_KEY_LEGAL_CATALOG_INDEX: spaces.Box(
                low=-1, high=GYM_CATALOG_N, shape=(LEGAL_GATHER_PAD,), dtype=np.int32
            ),
            OBS_KEY_LEGAL_PITCH_ACTOR_LIN: spaces.Box(
                low=-1, high=PITCH_SQUARE_COUNT, shape=(LEGAL_GATHER_PAD,), dtype=np.int32
            ),
            OBS_KEY_LEGAL_PITCH_DEST_LIN: spaces.Box(
                low=-1, high=PITCH_SQUARE_COUNT, shape=(LEGAL_GATHER_PAD,), dtype=np.int32
            ),
            OBS_KEY_LEGAL_GATHER_COUNT: spaces.Box(
                low=0, high=LEGAL_GATHER_PAD, shape=(1,), dtype=np.int32
            ),
        }
    )


def empty_step_observation() -> dict[str, np.ndarray]:
    """Zero observation with the gym Dict shapes (dummy env bootstrap)."""
    space = dict_observation_space()
    packed: dict[str, np.ndarray] = {}
    for key, box in space.spaces.items():
        assert isinstance(box, spaces.Box)
        packed[key] = np.zeros(box.shape, dtype=box.dtype)
    # Unused gather slots are SENTINEL (-1); count stays 0.
    packed[OBS_KEY_LEGAL_CATALOG_INDEX].fill(-1)
    packed[OBS_KEY_LEGAL_PITCH_ACTOR_LIN].fill(-1)
    packed[OBS_KEY_LEGAL_PITCH_DEST_LIN].fill(-1)
    return packed


def obs_flat_to_dict(obs_flat: np.ndarray | list[float]) -> dict[str, np.ndarray]:
    """Slice packed ``obs`` (length OBSERVATION_VECTOR_LENGTH) into gym Dict game-state keys."""
    vector = np.asarray(obs_flat, dtype=np.float32).reshape(-1)
    if vector.size != OBSERVATION_VECTOR_LENGTH:
        raise ValueError(f"obs length {vector.size} != {OBSERVATION_VECTOR_LENGTH}")
    i = 0

    def take(n: int) -> np.ndarray:
        nonlocal i
        chunk = vector[i : i + n]
        i += n
        return chunk

    scalars = take(SCALAR_COUNT)
    held_ball_at_action_window_open = take(HELD_BALL_AT_ACTION_WINDOW_OPEN_COUNT)
    turn_action_log = take(TURN_ACTION_LOG_PACK).reshape(TURN_ACTION_LOG_SLOTS, TURN_ACTION_LOG_FIELDS)
    challenges = take(ACTIVE_CHALLENGE_SLOTS * 2).reshape(ACTIVE_CHALLENGE_SLOTS, 2)
    deck = take(DECK_FIELD_COUNT)
    hand = take(BONUS_HAND_SLOTS)
    held_check = take(HELD_CHECK_FIELD_COUNT)
    cells = take(BOARD_SLOT_COUNT * NUMBERS_PER_BOARD_CELL).reshape(
        BOARD_SLOT_COUNT, NUMBERS_PER_BOARD_CELL
    )
    if i != OBSERVATION_VECTOR_LENGTH:
        raise RuntimeError(f"obs slice cursor {i} != {OBSERVATION_VECTOR_LENGTH}")

    pitch = cells[:PITCH_SQUARE_COUNT].reshape(PLAY_HEIGHT, PLAY_WIDTH, NUMBERS_PER_BOARD_CELL).transpose(
        2, 0, 1
    )
    benches = cells[PITCH_SQUARE_COUNT:].reshape(2, BENCH_SLOTS, NUMBERS_PER_BOARD_CELL)

    packed = {
        OBS_KEY_SCALARS: np.asarray(scalars, dtype=np.float32),
        OBS_KEY_HELD_BALL_AT_ACTION_WINDOW_OPEN: np.asarray(held_ball_at_action_window_open, dtype=np.float32),
        OBS_KEY_TURN_ACTION_LOG: np.asarray(turn_action_log, dtype=np.float32),
        OBS_KEY_CHALLENGES: np.asarray(challenges, dtype=np.float32),
        OBS_KEY_DECK: np.asarray(deck, dtype=np.float32),
        OBS_KEY_HAND: np.asarray(hand, dtype=np.float32),
        OBS_KEY_HELD_CHECK: np.asarray(held_check, dtype=np.float32),
        OBS_KEY_PITCH: np.ascontiguousarray(pitch, dtype=np.float32),
        OBS_KEY_BENCHES: np.asarray(benches, dtype=np.float32),
    }
    _check_packed_field_count(packed)
    return packed


def slice_packed_step(*, obs_flat: np.ndarray | list[float]) -> dict[str, np.ndarray]:
    """Packed HTTP ``obs`` → gym Dict board/hand keys (soft-mask stamped by the env)."""
    return obs_flat_to_dict(obs_flat)


def _check_packed_field_count(packed: dict[str, np.ndarray]) -> None:
    """Same numbers as the DTO concat checksum — split, not a second layout."""
    n = (
        packed[OBS_KEY_SCALARS].size
        + packed[OBS_KEY_HELD_BALL_AT_ACTION_WINDOW_OPEN].size
        + packed[OBS_KEY_TURN_ACTION_LOG].size
        + packed[OBS_KEY_CHALLENGES].size
        + packed[OBS_KEY_DECK].size
        + packed[OBS_KEY_HAND].size
        + packed[OBS_KEY_HELD_CHECK].size
        + packed[OBS_KEY_PITCH].size
        + packed[OBS_KEY_BENCHES].size
    )
    if n != OBSERVATION_VECTOR_LENGTH:
        raise RuntimeError(f"packed DTO field count {n} != expected {OBSERVATION_VECTOR_LENGTH}")
