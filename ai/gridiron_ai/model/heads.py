"""Per-menu complete-move catalogs — mask + resolve from typed harness legal rows.

Mental model: the gym ``Discrete`` **enumerates real complete moves** for the live
menu (e.g. actor×dest, challenge type, play-or-decline) — not a factor soup and
not a pad of anonymous legal-row slots. Hard mask = which of those moves are
legal this step. See ``ai/action-heads/PLAN.md`` § Gym space + ``HEADS.md``.

Owner: Kotlin ``AiPolicyHead`` chooses which catalog is live; gym samples one
``Discrete`` index in that head's **band** (one complete move), then resolve → id.

# DEVIATION: one gym ``Discrete(GYM_CATALOG_N)`` with **non-overlapping bands**
# (H1/H1e share geometry; H2/H3 share challenge type; one shared escape slot).
# Not true per-head ``Discrete(n)`` — BACKLOG Settled S1 / Must true per-head.
# DEVIATION: H1 (actor,dest) collisions → first matching row (TODO pick-one).
# TODO(soft-mask): remap softMaskLegal onto catalog logit bias (not features).
# TODO(move sidecars): bonus / throw% / block dice / ball encounter on rows.
"""

from __future__ import annotations

from enum import IntEnum
from typing import Any, Mapping, Sequence

import numpy as np
from gymnasium import spaces

from gridiron_ai.model.constants import MAX_PLAYERS_PER_TEAM, PITCH_SQUARE_COUNT, PLAY_WIDTH
from gridiron_ai.train.api.harness_wire import AiLegalChoiceDict, LegalActionDict

# Free-axis widths (must match Kotlin ``AiPolicyHeadAxes``).
ACTOR_N = MAX_PLAYERS_PER_TEAM  # 10
DEST_N = PITCH_SQUARE_COUNT  # 165
CHALLENGE_N = 15
# H4 co-list keep|reroll|DoOver → width 3; H5 alone uses 0..1.
BINARY_N = 3
H5_BINARY_N = 2
FACE_N = 6
PLAY_BONUS_N = 13  # 12 leftover + decline
H7_DECLINE_INDEX = 12

# Natural catalog widths (complete-move products within each band).
H1_CATALOG_N = ACTOR_N * DEST_N  # 1650 — shared with H1e takes
H1E_ESCAPE_N = 1  # shared escape slot for any head that uses escape (H1e today)
H2_H3_CATALOG_N = CHALLENGE_N  # claim + replace share type band
H4_CATALOG_N = BINARY_N
H5_CATALOG_N = H5_BINARY_N
H6_CATALOG_N = FACE_N
H7_CATALOG_N = PLAY_BONUS_N
# H8 dest-linear 165 — soft revisit Discrete(~8); may never change.
H8_CATALOG_N = DEST_N

# Non-overlapping bands: each cell is one complete move (must match Kotlin
# ``AiPolicyHeadAxes``). Gym width = sum of band widths, not a factor product.
# [0, 1650)           shared H1 + H1e geometry (actor×dest complete moves)
# [1650, 1651)        shared escape slot
# [1651, 1666)        shared H2+H3 challenge type
# [1666, 1669)        H4 binary
# [1669, 1671)        H5 binary
# [1671, 1677)        H6 face order
# [1677, 1690)        H7 play/decline
# [1690, 1855)        H8 dest-linear
BAND_H1_H1E_GEOMETRY = 0
BAND_ESCAPE = BAND_H1_H1E_GEOMETRY + H1_CATALOG_N  # 1650
BAND_H2_H3 = BAND_ESCAPE + H1E_ESCAPE_N  # 1651
BAND_H4 = BAND_H2_H3 + H2_H3_CATALOG_N  # 1666
BAND_H5 = BAND_H4 + H4_CATALOG_N  # 1669
BAND_H6 = BAND_H5 + H5_CATALOG_N  # 1671
BAND_H7 = BAND_H6 + H6_CATALOG_N  # 1677
BAND_H8 = BAND_H7 + H7_CATALOG_N  # 1690
GYM_CATALOG_N = BAND_H8 + H8_CATALOG_N  # 1855 — catalog cells, not factor junk

H1E_ESCAPE_INDEX = BAND_ESCAPE  # sole escape slot

# Back-compat name some imports still use.
HEAD_ACTION_NVEC: tuple[int, ...] = (GYM_CATALOG_N,)


class AiPolicyHead(IntEnum):
    """Kotlin ``AiPolicyHead`` names — temporary mirror; prefer server metadata later."""

    REGULAR_PLAYER_ACTION = 0
    GEOMETRY_OR_ESCAPE = 1
    CLAIM_CHALLENGE = 2
    REPLACE_CHALLENGE = 3
    KEEP_OR_REROLL = 4
    DO_OVER_OR_DECLINE = 5
    BLOCK_FACE_ORDER = 6
    PLAY_BONUS_OR_DECLINE = 7
    BALL_GUARD = 8


def head_band_offset(head: AiPolicyHead) -> int:
    """Gym index base for this head's complete-move band."""
    if head == AiPolicyHead.REGULAR_PLAYER_ACTION:
        return BAND_H1_H1E_GEOMETRY
    if head == AiPolicyHead.GEOMETRY_OR_ESCAPE:
        return BAND_H1_H1E_GEOMETRY  # takes share geometry; escape uses H1E_ESCAPE_INDEX
    if head in (AiPolicyHead.CLAIM_CHALLENGE, AiPolicyHead.REPLACE_CHALLENGE):
        return BAND_H2_H3
    if head == AiPolicyHead.KEEP_OR_REROLL:
        return BAND_H4
    if head == AiPolicyHead.DO_OVER_OR_DECLINE:
        return BAND_H5
    if head == AiPolicyHead.BLOCK_FACE_ORDER:
        return BAND_H6
    if head == AiPolicyHead.PLAY_BONUS_OR_DECLINE:
        return BAND_H7
    if head == AiPolicyHead.BALL_GUARD:
        return BAND_H8
    raise RuntimeError(f"unknown head {head}")


def head_catalog_n(head: AiPolicyHead) -> int:
    """Width of the head's local catalog (not counting shared escape for H1e)."""
    if head in (AiPolicyHead.REGULAR_PLAYER_ACTION, AiPolicyHead.GEOMETRY_OR_ESCAPE):
        return H1_CATALOG_N
    if head in (AiPolicyHead.CLAIM_CHALLENGE, AiPolicyHead.REPLACE_CHALLENGE):
        return H2_H3_CATALOG_N
    if head == AiPolicyHead.KEEP_OR_REROLL:
        return H4_CATALOG_N
    if head == AiPolicyHead.DO_OVER_OR_DECLINE:
        return H5_CATALOG_N
    if head == AiPolicyHead.BLOCK_FACE_ORDER:
        return H6_CATALOG_N
    if head == AiPolicyHead.PLAY_BONUS_OR_DECLINE:
        return H7_CATALOG_N
    if head == AiPolicyHead.BALL_GUARD:
        return H8_CATALOG_N
    raise RuntimeError(f"unknown head {head}")


def head_action_space() -> spaces.Discrete:
    """Fixed gym space: partitioned complete-move catalog; mask = legal this step."""
    return spaces.Discrete(GYM_CATALOG_N)


def head_action_mask_width() -> int:
    return GYM_CATALOG_N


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


def encode_geometry_local(actor_i: int, dest_i: int) -> int:
    """Local index in the shared H1/H1e geometry band."""
    return actor_i * DEST_N + dest_i


def encode_h1(actor_i: int, dest_i: int) -> int:
    """Gym index for an H1 (or H1e take) complete move."""
    return BAND_H1_H1E_GEOMETRY + encode_geometry_local(actor_i, dest_i)


def encode_h1e_take(actor_i: int, dest_i: int) -> int:
    return encode_h1(actor_i, dest_i)


def encode_h1e_escape() -> int:
    return H1E_ESCAPE_INDEX


def encode_in_band(head: AiPolicyHead, local: int) -> int:
    return head_band_offset(head) + int(local)


def catalog_index_for_row(row: AiLegalChoiceDict, head: AiPolicyHead) -> int | None:
    """Gym Discrete index for one harness row under ``head``, or None if incomplete."""
    if head == AiPolicyHead.REGULAR_PLAYER_ACTION:
        ax = _actor_axis(row.get("actorIndex"))
        dl = _dest_linear(row.get("dest"))
        if ax is None or dl is None:
            return None
        return encode_h1(ax, dl)
    if head == AiPolicyHead.GEOMETRY_OR_ESCAPE:
        if row.get("escape") is True:
            return encode_h1e_escape()
        ax = _actor_axis(row.get("actorIndex"))
        dl = _dest_linear(row.get("dest"))
        if ax is None or dl is None:
            return None
        return encode_h1e_take(ax, dl)
    if head == AiPolicyHead.BALL_GUARD:
        dl = _dest_linear(row.get("dest"))
        return None if dl is None else encode_in_band(head, dl)
    if head in (AiPolicyHead.CLAIM_CHALLENGE, AiPolicyHead.REPLACE_CHALLENGE):
        ct = row.get("challengeType")
        return None if ct is None else encode_in_band(head, int(ct))
    if head in (AiPolicyHead.KEEP_OR_REROLL, AiPolicyHead.DO_OVER_OR_DECLINE):
        bc = row.get("binaryChoice")
        return None if bc is None else encode_in_band(head, int(bc))
    if head == AiPolicyHead.BLOCK_FACE_ORDER:
        fo = row.get("faceOrderIndex")
        return None if fo is None else encode_in_band(head, int(fo))
    if head == AiPolicyHead.PLAY_BONUS_OR_DECLINE:
        pb = row.get("playBonusIndex")
        return None if pb is None else encode_in_band(head, int(pb))
    return None


def build_head_action_mask(legal_rows: Sequence[AiLegalChoiceDict]) -> np.ndarray:
    """Bool mask length ``GYM_CATALOG_N`` — True = that complete move is legal now."""
    mask = np.zeros(GYM_CATALOG_N, dtype=np.bool_)
    if not legal_rows:
        mask[0] = True
        return mask
    head = menu_policy_head(legal_rows)
    for row in legal_rows:
        idx = catalog_index_for_row(row, head)
        if idx is None:
            continue
        if 0 <= idx < GYM_CATALOG_N:
            mask[idx] = True
    if not mask.any():
        mask[0] = True
    return mask


def resolve_head_action(
    action: np.ndarray | Sequence[int] | int,
    *,
    legal_rows: Sequence[AiLegalChoiceDict],
) -> tuple[str, str, LegalActionDict]:
    """Map Discrete band index → (legalActionId, kind, LegalAction dict).

    TODO(pick-one): when several rows share the same catalog index, take the first.
    """
    if not legal_rows:
        raise RuntimeError("No legal rows to resolve")
    raw = np.asarray(action, dtype=np.int64).reshape(-1)
    if raw.size != 1:
        raise RuntimeError(f"Expected Discrete action (scalar), got shape={raw.shape}")
    index = int(raw[0])
    if not 0 <= index < GYM_CATALOG_N:
        raise RuntimeError(f"catalog index {index} out of range 0..{GYM_CATALOG_N - 1}")
    head = menu_policy_head(legal_rows)
    matches: list[AiLegalChoiceDict] = []
    for row in legal_rows:
        row_i = catalog_index_for_row(row, head)
        if row_i is not None and row_i == index:
            matches.append(row)
    if not matches:
        raise RuntimeError(
            f"No legal row for head={head.name} catalog_index={index} "
            f"(menu size={len(legal_rows)})"
        )
    # TODO(pick-one): learned / rule-based disambiguation for H1 collisions.
    chosen = matches[0]
    action_obj = chosen.get("action")
    if not isinstance(action_obj, dict):
        raise RuntimeError("legal row missing action object")
    kind_name = str(action_obj.get("kind") or "other")
    return str(action_obj["id"]), kind_name, action_obj
