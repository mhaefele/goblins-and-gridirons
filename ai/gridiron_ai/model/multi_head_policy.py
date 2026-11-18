"""Stock MaskablePPO policy over a Discrete catalog of complete moves.

Mental model: logits are over **real moves** in partitioned bands (actor×dest,
challenge type, …), not factor axes and not anonymous legal-row slots. Env hard
mask keeps the live Kotlin head's legal cells. Soft-mask adds a fixed logit bias
on catalog cells flagged in obs (train sampling tilt — not a feature / not reward).
See ``ai/action-heads/PLAN.md`` § Gym space + ``ai/PPO_STRATEGY.md``.

Owner: board features → Discrete(GYM_CATALOG_N) logits. Replaces join-score and
the franken MultiDiscrete.

# DEVIATION: stock SB3 ``net_arch`` is ``pi/vf=[64,64]``; empty pi keeps features
# for the Discrete action net; vf MLP stays empty so value uses extractor GAP.
# DEVIATION: one Linear → GYM_CATALOG_N (partitioned bands); true per-head spaces
# / separate towers are BACKLOG Must / Settled S1.
# Soft-mask: int8×GYM_CATALOG_N in obs; FE ignores it; bias applied on logits only.
"""

from __future__ import annotations

from typing import Any

import torch as th
from gymnasium import spaces
from sb3_contrib.common.maskable.distributions import MaskableDistribution
from sb3_contrib.common.maskable.policies import MaskableActorCriticPolicy
from stable_baselines3.common.torch_layers import BaseFeaturesExtractor
from stable_baselines3.common.type_aliases import PyTorchObs

from gridiron_ai.model.constants import OBS_KEY_SOFT_MASK_LEGAL, SOFT_MASK_LOGIT_BIAS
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
        # Curriculum knob: 1.0 = full soft-mask bias; 0.0 = off (eval / product).
        self.soft_mask_strength = 1.0
        self._soft_mask_obs: PyTorchObs | None = None
        if not self.share_features_extractor:
            raise ValueError("MultiHeadActorCriticPolicy requires share_features_extractor=True")
        if not isinstance(self.features_extractor, GridironFeaturesExtractor):
            raise TypeError(
                "MultiHeadActorCriticPolicy requires GridironFeaturesExtractor "
                f"(got {type(self.features_extractor)})"
            )

    def extract_features(
        self, obs: PyTorchObs, features_extractor: BaseFeaturesExtractor | None = None
    ) -> th.Tensor | tuple[th.Tensor, th.Tensor]:
        """Stash obs so ``_get_action_dist_from_latent`` can soft-mask (see that method)."""
        self._soft_mask_obs = obs
        return super().extract_features(obs, features_extractor)

    def get_distribution(
        self, obs: PyTorchObs, action_masks: Any = None
    ) -> MaskableDistribution:
        """Stock ``get_distribution`` calls ``super().extract_features`` and skips ours — stash here."""
        self._soft_mask_obs = obs
        return super().get_distribution(obs, action_masks)

    def _get_action_dist_from_latent(self, latent_pi: th.Tensor) -> MaskableDistribution:
        """action_net logits + soft-mask bias.

        Why not the honest place: MaskableActorCriticPolicy builds the categorical from
        ``latent_pi`` only — ``_get_action_dist_from_latent`` never sees ``obs``, so it cannot
        read ``soft_mask_legal``. What lies: we pretend the bias is part of the latent→logit
        map, while the flags actually rode in on a stashed Dict obs from
        ``extract_features`` / ``get_distribution``. Real signal: ``obs[soft_mask_legal]``
        stamped by the env from harness rows (0 when eval / ``soft_mask_bias=False``).

        # TODO(spidey): this stash is a lot of glue for “add bias to flagged logits” —
        # see BACKLOG Soft-mask · Spidey-sense.
        """
        logits = self.action_net(latent_pi)
        logits = logits + self._soft_mask_logit_delta(self._soft_mask_obs, logits)
        return self.action_dist.proba_distribution(action_logits=logits)

    def _soft_mask_logit_delta(self, obs: PyTorchObs | None, logits: th.Tensor) -> th.Tensor:
        """``SOFT_MASK_LOGIT_BIAS × strength`` on flagged catalog cells; else zeros."""
        strength = float(self.soft_mask_strength)
        if strength == 0.0 or obs is None or not (isinstance(obs, dict) or hasattr(obs, "keys")):
            return th.zeros_like(logits)
        try:
            soft = obs[OBS_KEY_SOFT_MASK_LEGAL]
        except (KeyError, TypeError):
            return th.zeros_like(logits)
        if not isinstance(soft, th.Tensor):
            soft = th.as_tensor(soft, device=logits.device)
        else:
            soft = soft.to(device=logits.device)
        soft = soft.reshape(logits.shape[0], -1).to(dtype=logits.dtype)
        if soft.shape[1] != logits.shape[1]:
            raise RuntimeError(
                f"soft_mask_legal width {soft.shape[1]} != catalog logits {logits.shape[1]}"
            )
        return soft * (SOFT_MASK_LOGIT_BIAS * strength)


# Back-compat alias while train scripts / docs migrate.
LegalRowActorCriticPolicy = MultiHeadActorCriticPolicy
