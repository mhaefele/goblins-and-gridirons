"""Stock MaskablePPO policy over a Discrete catalog of complete moves.

Mental model: logits are over **real moves** in partitioned bands (actor×dest,
challenge type, …), not factor axes and not anonymous legal-row slots. Env hard
mask keeps the live Kotlin head's legal cells. See ``ai/action-heads/PLAN.md``
§ Gym space + ``ai/PPO_STRATEGY.md``.

Owner: board features → Discrete(GYM_CATALOG_N) logits. Replaces join-score and
the franken MultiDiscrete.

# DEVIATION: stock SB3 ``net_arch`` is ``pi/vf=[64,64]``; empty pi keeps features
# for the Discrete action net; vf MLP stays empty so value uses extractor GAP.
# DEVIATION: one Linear → GYM_CATALOG_N (partitioned bands); true per-head spaces
# / separate towers are BACKLOG Must / Settled S1.
# TODO(soft-mask): catalog logit bias from softMaskLegal rows.
"""

from __future__ import annotations

from typing import Any

from gymnasium import spaces
from sb3_contrib.common.maskable.policies import MaskableActorCriticPolicy
from stable_baselines3.common.torch_layers import BaseFeaturesExtractor

from gridiron_ai.model.features import GridironFeaturesExtractor, _PROJECTED_FEATURES
from gridiron_ai.model.heads import GYM_CATALOG_N

# DEVIATION: stock SB3 ``net_arch`` is ``pi/vf=[64,64]``; empty keeps value features intact.
POLICY_NET_ARCH: dict[str, list[int]] = dict(pi=[], vf=[])


def maskable_ppo_policy_kwargs() -> dict[str, Any]:
    """Kwargs passed into MaskablePPO so create/resume share the same architecture knobs."""
    return {
        "net_arch": POLICY_NET_ARCH,
        "features_extractor_kwargs": {"features_dim": _PROJECTED_FEATURES},
    }


class MultiHeadActorCriticPolicy(MaskableActorCriticPolicy):
    """MaskablePPO over a Discrete catalog of complete moves (Kotlin picks live head)."""

    def __init__(
        self,
        observation_space: spaces.Space,
        action_space: spaces.Space,
        lr_schedule: Any,
        *,
        features_extractor_class: type[BaseFeaturesExtractor] = GridironFeaturesExtractor,
        **kwargs: Any,
    ) -> None:
        if not isinstance(observation_space, spaces.Dict):
            raise TypeError(
                "MultiHeadActorCriticPolicy requires Dict observation_space "
                f"(got {type(observation_space)})"
            )
        if not isinstance(action_space, spaces.Discrete):
            raise TypeError(
                "MultiHeadActorCriticPolicy requires Discrete action_space "
                f"(got {type(action_space)})"
            )
        if int(action_space.n) != GYM_CATALOG_N:
            raise ValueError(f"Discrete.n={action_space.n} != GYM_CATALOG_N={GYM_CATALOG_N}")
        super().__init__(
            observation_space,
            action_space,
            lr_schedule,
            features_extractor_class=features_extractor_class,
            **kwargs,
        )
        # Curriculum knob retained for train scripts; soft-mask remap is TODO.
        self.soft_mask_strength = 1.0
        if not self.share_features_extractor:
            raise ValueError("MultiHeadActorCriticPolicy requires share_features_extractor=True")
        if not isinstance(self.features_extractor, GridironFeaturesExtractor):
            raise TypeError(
                "MultiHeadActorCriticPolicy requires GridironFeaturesExtractor "
                f"(got {type(self.features_extractor)})"
            )


# Back-compat alias while train scripts / docs migrate.
LegalRowActorCriticPolicy = MultiHeadActorCriticPolicy
