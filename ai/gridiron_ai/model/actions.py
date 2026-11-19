"""Policy action ↔ submit id (per-menu catalogs).

Owner: Discrete catalog sample → ``legalActionId`` via typed harness rows
(``heads.py``). Kotlin owns which ``AiPolicyHead`` is live. See
``AiPolicyHeadAxes`` / ``ai/OWNERSHIP.md`` / ``ai/PPO_STRATEGY.md``.
"""

from __future__ import annotations

from typing import NamedTuple

import numpy as np

from gridiron_ai.model.heads import (
    GYM_CATALOG_N,
    build_head_action_mask,
    head_action_space,
    resolve_head_action,
)
from gridiron_ai.train.api.harness_wire import AiLegalChoiceDict, LegalActionDict


class ResolvedAction(NamedTuple):
    """Submit id, kind name, and engine LegalAction wire object (absolute coords)."""

    legal_action_id: str
    sampled_kind: str
    legal_choice: LegalActionDict


def resolve_head_sample(
    action: np.ndarray | list[int] | tuple[int, ...] | int,
    *,
    legal_rows: list[AiLegalChoiceDict],
) -> ResolvedAction:
    action_id, kind_name, action_obj = resolve_head_action(action, legal_rows=legal_rows)
    return ResolvedAction(action_id, kind_name, action_obj)


__all__ = [
    "GYM_CATALOG_N",
    "ResolvedAction",
    "build_head_action_mask",
    "head_action_space",
    "resolve_head_sample",
]
