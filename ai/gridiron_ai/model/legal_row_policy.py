"""Retired join-score policy — re-exports multi-head.

Join-score ``row_scorer(cross_attn(map, row) ‖ …)`` / Discrete(1024) is gone.
Import ``MultiHeadActorCriticPolicy`` from ``multi_head_policy`` for new code.
"""

from gridiron_ai.model.multi_head_policy import (
    LegalRowActorCriticPolicy,
    MultiHeadActorCriticPolicy,
    POLICY_NET_ARCH,
    maskable_ppo_policy_kwargs,
)

__all__ = [
    "LegalRowActorCriticPolicy",
    "MultiHeadActorCriticPolicy",
    "POLICY_NET_ARCH",
    "maskable_ppo_policy_kwargs",
]
