"""Complete-move catalog mask + resolve from harness ``legalRows``.

Mental model: the gym ``Discrete`` enumerates real complete moves (banded H1–H8);
hard mask = which cells are legal this step. Kotlin stamps ``catalogIndex`` on each
row — Python only reads that index (no band re-encode). See
``ai/PPO_STRATEGY.md``; bands in Kotlin ``AiPolicyHeadAxes``.

# DEVIATION: one ``Discrete(GYM_CATALOG_N)`` with server-owned bands (multi-head
# per-family spaces deferred). Pick-one collapses twins in Kotlin (S4b).
# Soft-mask: ``build_catalog_soft_mask`` → obs channel → policy logit bias (not features).
# TODO(move sidecars): see ``ai/PPO_STRATEGY.md`` § Next model upgrades.
"""

from __future__ import annotations

from typing import Sequence

import numpy as np
from gymnasium import spaces

from gridiron_ai.train.api.harness_wire import AiLegalChoiceDict, LegalActionDict

# Must match Kotlin ``AiPolicyHeadAxes.GYM_CATALOG_N`` (band layout is server-owned).
GYM_CATALOG_N = 1870


def head_action_space() -> spaces.Discrete:
    """Fixed gym space; mask = legal complete moves this step."""
    return spaces.Discrete(GYM_CATALOG_N)


def catalog_index_for_row(row: AiLegalChoiceDict) -> int:
    """Gym Discrete index stamped by Kotlin ``AiLegalChoiceDto.catalogIndex``."""
    raw = row.get("catalogIndex")
    if raw is None:
        raise RuntimeError("legal row missing catalogIndex (server must stamp Discrete index)")
    idx = int(raw)
    if not 0 <= idx < GYM_CATALOG_N:
        raise RuntimeError(f"catalogIndex {idx} out of range 0..{GYM_CATALOG_N - 1}")
    return idx


def build_head_action_mask(legal_rows: Sequence[AiLegalChoiceDict]) -> np.ndarray:
    """Bool mask length ``GYM_CATALOG_N`` — True = that complete move is legal now."""
    mask = np.zeros(GYM_CATALOG_N, dtype=np.bool_)
    if not legal_rows:
        mask[0] = True
        return mask
    for row in legal_rows:
        mask[catalog_index_for_row(row)] = True
    if not mask.any():
        mask[0] = True
    return mask


def build_catalog_soft_mask(
    legal_rows: Sequence[AiLegalChoiceDict],
    *,
    enabled: bool,
) -> np.ndarray:
    """int8 length ``GYM_CATALOG_N`` — 1 at soft-masked catalog cells (train sampling tilt).

    Not a feature the net reads; policy adds ``SOFT_MASK_LOGIT_BIAS`` on these indices.
    ``enabled=False`` (eval / product) → all zeros.
    """
    flags = np.zeros(GYM_CATALOG_N, dtype=np.int8)
    if not enabled or not legal_rows:
        return flags
    for row in legal_rows:
        if row.get("softMaskLegal"):
            flags[catalog_index_for_row(row)] = 1
    return flags


def resolve_head_action(
    action: np.ndarray | Sequence[int] | int,
    *,
    legal_rows: Sequence[AiLegalChoiceDict],
) -> tuple[str, str, LegalActionDict]:
    """Map Discrete catalog index → (legalActionId, kind, LegalAction dict).

    Kotlin ``AiCatalogPickOne`` already collapses catalog twins on ``legalRows``;
    at most one row per index is expected (defense: first match).
    """
    if not legal_rows:
        raise RuntimeError("No legal rows to resolve")
    raw = np.asarray(action, dtype=np.int64).reshape(-1)
    if raw.size != 1:
        raise RuntimeError(f"Expected Discrete action (scalar), got shape={raw.shape}")
    index = int(raw[0])
    if not 0 <= index < GYM_CATALOG_N:
        raise RuntimeError(f"catalog index {index} out of range 0..{GYM_CATALOG_N - 1}")
    matches: list[AiLegalChoiceDict] = []
    for row in legal_rows:
        if catalog_index_for_row(row) == index:
            matches.append(row)
    if not matches:
        raise RuntimeError(
            f"No legal row for catalog_index={index} (menu size={len(legal_rows)})"
        )
    chosen = matches[0]
    action_obj = chosen.get("action")
    if not isinstance(action_obj, dict):
        raise RuntimeError("legal row missing action object")
    kind_name = str(action_obj.get("kind") or "other")
    return str(action_obj["id"]), kind_name, action_obj
