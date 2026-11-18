"""Multi-head action space — masks + resolve from typed harness legal rows.

Owner: MultiDiscrete axes (actor / dest / escape / challenge / binary / face /
play-bonus) ↔ ``AiLegalChoiceDto`` head keys from Kotlin. No packed int-row
encoding. See ``ai/action-heads/HEADS.md``.

# DEVIATION: inactive axes are hard-masked to index 0 (always sampled 0).
# DEVIATION: H1 (actor,dest) collisions → first matching row (TODO pick-one).
# TODO(move sidecars): bonus / throw% / block dice / ball encounter on rows.
# TODO(soft-mask): remap softMaskLegal onto active-axis logit bias (not features).
"""

from __future__ import annotations

from enum import IntEnum
from typing import Any, Mapping, Sequence

import numpy as np
from gymnasium import spaces

from gridiron_ai.train.api.harness_wire import AiLegalChoiceDict, LegalActionDict

# Must match Kotlin ``AiPolicyHeadAxes.NVEC`` / ``AiPolicyHead`` ordinals.
HEAD_ACTION_NVEC: tuple[int, ...] = (10, 165, 2, 15, 3, 6, 13)
AXIS_ACTOR = 0
AXIS_DEST = 1
AXIS_ESCAPE = 2
AXIS_CHALLENGE = 3
AXIS_BINARY = 4
AXIS_FACE = 5
AXIS_PLAY_BONUS = 6

PLAY_WIDTH = 11
H7_DECLINE_INDEX = 12


class AiPolicyHead(IntEnum):
    """Kotlin ``AiPolicyHead`` ordinals — keep in sync."""

    REGULAR_PLAYER_ACTION = 0
    GEOMETRY_OR_ESCAPE = 1
    CLAIM_CHALLENGE = 2
    REPLACE_CHALLENGE = 3
    KEEP_OR_REROLL = 4
    DO_OVER_OR_DECLINE = 5
    BLOCK_FACE_ORDER = 6
    PLAY_BONUS_OR_DECLINE = 7
    BALL_GUARD = 8


def head_action_space() -> spaces.MultiDiscrete:
    return spaces.MultiDiscrete(np.asarray(HEAD_ACTION_NVEC, dtype=np.int64))


def head_action_mask_width() -> int:
    return int(sum(HEAD_ACTION_NVEC))


def _dest_linear(dest: Mapping[str, Any] | None) -> int | None:
    if dest is None:
        return None
    x = int(dest["x"])
    y = int(dest["y"])
    return y * PLAY_WIDTH + x


def _actor_axis(actor_index: int | None) -> int | None:
    if actor_index is None:
        return None
    return int(actor_index) - 1


def menu_policy_head(legal_rows: Sequence[AiLegalChoiceDict]) -> AiPolicyHead:
    if not legal_rows:
        raise RuntimeError("empty legalRows — no policy head")
    name = str(legal_rows[0]["policyHead"])
    return AiPolicyHead[name]


def build_head_action_mask(legal_rows: Sequence[AiLegalChoiceDict]) -> np.ndarray:
    """Flat bool mask length ``sum(nvec)`` for MaskableMultiCategoricalDistribution."""
    nvec = HEAD_ACTION_NVEC
    mask = np.zeros(sum(nvec), dtype=np.bool_)
    # Inactive axes: only index 0 legal.
    offset = 0
    for width in nvec:
        mask[offset] = True
        offset += width
    if not legal_rows:
        return mask

    head = menu_policy_head(legal_rows)
    actors: set[int] = set()
    dests: set[int] = set()
    escapes: set[int] = set()
    challenges: set[int] = set()
    binaries: set[int] = set()
    faces: set[int] = set()
    plays: set[int] = set()
    # H1e: dests only from take rows; escape from escape rows.
    for row in legal_rows:
        ax = _actor_axis(row.get("actorIndex"))
        dl = _dest_linear(row.get("dest"))
        if head in (AiPolicyHead.REGULAR_PLAYER_ACTION, AiPolicyHead.BALL_GUARD):
            if ax is not None:
                actors.add(ax)
            if dl is not None:
                dests.add(dl)
        elif head == AiPolicyHead.GEOMETRY_OR_ESCAPE:
            esc = row.get("escape")
            if esc is True:
                escapes.add(1)
            else:
                escapes.add(0)
                if ax is not None:
                    actors.add(ax)
                if dl is not None:
                    dests.add(dl)
        elif head in (AiPolicyHead.CLAIM_CHALLENGE, AiPolicyHead.REPLACE_CHALLENGE):
            ct = row.get("challengeType")
            if ct is not None:
                challenges.add(int(ct))
        elif head in (AiPolicyHead.KEEP_OR_REROLL, AiPolicyHead.DO_OVER_OR_DECLINE):
            bc = row.get("binaryChoice")
            if bc is not None:
                binaries.add(int(bc))
        elif head == AiPolicyHead.BLOCK_FACE_ORDER:
            fo = row.get("faceOrderIndex")
            if fo is not None:
                faces.add(int(fo))
        elif head == AiPolicyHead.PLAY_BONUS_OR_DECLINE:
            pb = row.get("playBonusIndex")
            if pb is not None:
                plays.add(int(pb))

    def _set_axis(axis: int, allowed: set[int]) -> None:
        start = sum(nvec[:axis])
        width = nvec[axis]
        if not allowed:
            mask[start : start + width] = False
            mask[start] = True
            return
        mask[start : start + width] = False
        for i in allowed:
            if 0 <= i < width:
                mask[start + i] = True

    if head in (
        AiPolicyHead.REGULAR_PLAYER_ACTION,
        AiPolicyHead.BALL_GUARD,
        AiPolicyHead.GEOMETRY_OR_ESCAPE,
    ):
        _set_axis(AXIS_ACTOR, actors)
        _set_axis(AXIS_DEST, dests)
    if head == AiPolicyHead.GEOMETRY_OR_ESCAPE:
        _set_axis(AXIS_ESCAPE, escapes)
    if head in (AiPolicyHead.CLAIM_CHALLENGE, AiPolicyHead.REPLACE_CHALLENGE):
        _set_axis(AXIS_CHALLENGE, challenges)
    if head in (AiPolicyHead.KEEP_OR_REROLL, AiPolicyHead.DO_OVER_OR_DECLINE):
        _set_axis(AXIS_BINARY, binaries)
    if head == AiPolicyHead.BLOCK_FACE_ORDER:
        _set_axis(AXIS_FACE, faces)
    if head == AiPolicyHead.PLAY_BONUS_OR_DECLINE:
        _set_axis(AXIS_PLAY_BONUS, plays)
    return mask


def resolve_head_action(
    action: np.ndarray | Sequence[int],
    *,
    legal_rows: Sequence[AiLegalChoiceDict],
) -> tuple[str, str, LegalActionDict]:
    """Map MultiDiscrete sample → (legalActionId, kind, LegalAction dict).

    TODO(pick-one): when several rows match, take the first in generator order.
    """
    if not legal_rows:
        raise RuntimeError("No legal rows to resolve")
    vec = np.asarray(action, dtype=np.int64).reshape(-1)
    if vec.size != len(HEAD_ACTION_NVEC):
        raise RuntimeError(f"Expected MultiDiscrete len={len(HEAD_ACTION_NVEC)}, got {vec.size}")
    head = menu_policy_head(legal_rows)
    actor_i = int(vec[AXIS_ACTOR])
    dest_i = int(vec[AXIS_DEST])
    escape_i = int(vec[AXIS_ESCAPE])
    challenge_i = int(vec[AXIS_CHALLENGE])
    binary_i = int(vec[AXIS_BINARY])
    face_i = int(vec[AXIS_FACE])
    play_i = int(vec[AXIS_PLAY_BONUS])

    matches: list[AiLegalChoiceDict] = []
    for row in legal_rows:
        if head in (AiPolicyHead.REGULAR_PLAYER_ACTION, AiPolicyHead.BALL_GUARD):
            if _actor_axis(row.get("actorIndex")) != actor_i:
                continue
            if _dest_linear(row.get("dest")) != dest_i:
                continue
            matches.append(row)
        elif head == AiPolicyHead.GEOMETRY_OR_ESCAPE:
            esc = bool(row.get("escape"))
            if escape_i == 1:
                if esc:
                    matches.append(row)
            else:
                if esc:
                    continue
                if _actor_axis(row.get("actorIndex")) != actor_i:
                    continue
                if _dest_linear(row.get("dest")) != dest_i:
                    continue
                matches.append(row)
        elif head in (AiPolicyHead.CLAIM_CHALLENGE, AiPolicyHead.REPLACE_CHALLENGE):
            if int(row.get("challengeType") or -1) == challenge_i:
                matches.append(row)
        elif head in (AiPolicyHead.KEEP_OR_REROLL, AiPolicyHead.DO_OVER_OR_DECLINE):
            if int(row.get("binaryChoice") or -1) == binary_i:
                matches.append(row)
        elif head == AiPolicyHead.BLOCK_FACE_ORDER:
            if int(row.get("faceOrderIndex") or -1) == face_i:
                matches.append(row)
        elif head == AiPolicyHead.PLAY_BONUS_OR_DECLINE:
            if int(row.get("playBonusIndex") or -1) == play_i:
                matches.append(row)

    if not matches:
        raise RuntimeError(
            f"No legal row for head={head.name} action={vec.tolist()} "
            f"(menu size={len(legal_rows)})"
        )
    # TODO(pick-one): learned / rule-based disambiguation for H1 collisions.
    chosen = matches[0]
    action_obj = chosen.get("action")
    if not isinstance(action_obj, dict):
        raise RuntimeError("legal row missing action object")
    kind_name = str(action_obj.get("kind") or "other")
    return str(action_obj["id"]), kind_name, action_obj
