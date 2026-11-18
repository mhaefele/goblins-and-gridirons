"""Policy action ↔ submit id (per-menu catalogs).

Owner: Discrete catalog sample → ``legalActionId`` via typed harness rows
(``heads.py``). Kotlin owns which ``AiPolicyHead`` is live. See
``ai/action-heads/HEADS.md`` / ``ai/OWNERSHIP.md``.
"""

from __future__ import annotations

from typing import NamedTuple

import numpy as np

from gridiron_ai.model.heads import (
    GYM_CATALOG_N,
    HEAD_ACTION_NVEC,
    build_head_action_mask,
    head_action_mask_width,
    head_action_space,
    resolve_head_action,
)
from gridiron_ai.train.api.harness_wire import AiLegalChoiceDict, LegalActionDict


class ResolvedAction(NamedTuple):
    """Submit id, kind name, and engine LegalAction wire object (absolute coords)."""

    legal_action_id: str
    sampled_kind: str
    legal_choice: LegalActionDict


def legal_row_action_n() -> int:
    """Deprecated name — gym Discrete catalog width."""
    return head_action_mask_width()


def legal_row_action_mask(*, legal_move_count: int) -> np.ndarray:
    """Deprecated — env should call ``build_head_action_mask(legal_rows)``."""
    raise RuntimeError("use build_head_action_mask(legal_rows); row-index masks are retired")


def resolve_legal_row_index(
    row_index: int | np.ndarray | list[int] | tuple[int, ...],
    *,
    legal_moves: np.ndarray | list[list[int]],
    legal_rows: list[AiLegalChoiceDict],
) -> ResolvedAction:
    """Deprecated — use ``resolve_head_sample``."""
    raise RuntimeError("use resolve_head_sample; packed legal-row index resolve is retired")


def resolve_head_sample(
    action: np.ndarray | list[int] | tuple[int, ...] | int,
    *,
    legal_rows: list[AiLegalChoiceDict],
) -> ResolvedAction:
    action_id, kind_name, action_obj = resolve_head_action(action, legal_rows=legal_rows)
    return ResolvedAction(action_id, kind_name, action_obj)


__all__ = [
    "GYM_CATALOG_N",
    "HEAD_ACTION_NVEC",
    "ResolvedAction",
    "build_head_action_mask",
    "head_action_mask_width",
    "head_action_space",
    "legal_row_action_mask",
    "legal_row_action_n",
    "resolve_head_sample",
    "resolve_legal_row_index",
]
