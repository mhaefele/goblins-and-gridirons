"""Stock MaskablePPO policy over MultiDiscrete head axes.

Owner: board features → MultiCategorical logits (one tower per axis). Masks come
from typed harness rows (``heads.build_head_action_mask``). Replaces join-score
``LegalRowActorCriticPolicy``.

# DEVIATION: stock SB3 ``net_arch`` is ``pi/vf=[64,64]``; empty pi keeps features
# for the MultiDiscrete action net; vf MLP stays empty so value uses extractor GAP.
# TODO(soft-mask): axis logit bias from softMaskLegal rows.
# TODO(spatial join): board×move cross-attn retired with join-score — revisit if a
# head needs dest-conditioned board attention beyond the shared CNN trunk.
"""

from __future__ import annotations

from typing import Any

from gymnasium import spaces
from sb3_contrib.common.maskable.policies import MaskableActorCriticPolicy
from stable_baselines3.common.torch_layers import BaseFeaturesExtractor

from gridiron_ai.model.features import GridironFeaturesExtractor, _PROJECTED_FEATURES
from gridiron_ai.model.heads import HEAD_ACTION_NVEC

# DEVIATION: stock SB3 ``net_arch`` is ``pi/vf=[64,64]``; empty keeps value features intact.
POLICY_NET_ARCH: dict[str, list[int]] = dict(pi=[], vf=[])


def maskable_ppo_policy_kwargs() -> dict[str, Any]:
    """Kwargs passed into MaskablePPO so create/resume share the same architecture knobs."""
    return {
        "net_arch": POLICY_NET_ARCH,
        "features_extractor_kwargs": {"features_dim": _PROJECTED_FEATURES},
    }


class MultiHeadActorCriticPolicy(MaskableActorCriticPolicy):
    """MaskablePPO: MultiDiscrete head axes over shared board features (no row scorer)."""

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
        if not isinstance(action_space, spaces.MultiDiscrete):
            raise TypeError(
                "MultiHeadActorCriticPolicy requires MultiDiscrete action_space "
                f"(got {type(action_space)})"
            )
        expected = list(HEAD_ACTION_NVEC)
        got = list(int(x) for x in action_space.nvec)
        if got != expected:
            raise ValueError(f"MultiDiscrete.nvec={got} != HEAD_ACTION_NVEC={expected}")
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
