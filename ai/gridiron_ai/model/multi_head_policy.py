"""Stock MaskablePPO policy over a Discrete catalog of complete moves.

Mental model: logits are over **real moves** in partitioned bands (actor×dest,
challenge type, …), not factor axes and not anonymous legal-row slots. Env hard
mask keeps the live Kotlin head's legal cells. Soft-mask adds a fixed logit bias
on catalog cells flagged in obs (train sampling tilt — not a feature / not reward).
Geometry cells (pitchDestLin ≥ 0) replace action_net scores with a gather-at-dest
(+ actor) MLP over the CNN map — finish-B interim (D0b). See
``ai/action-heads/PLAN.md`` § Gym space + ``ai/PPO_STRATEGY.md``.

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
from torch import nn

from gridiron_ai.model.constants import (
    OBS_KEY_LEGAL_CATALOG_INDEX,
    OBS_KEY_LEGAL_GATHER_COUNT,
    OBS_KEY_LEGAL_PITCH_ACTOR_LIN,
    OBS_KEY_LEGAL_PITCH_DEST_LIN,
    OBS_KEY_SOFT_MASK_LEGAL,
    PITCH_SQUARE_COUNT,
    SOFT_MASK_LOGIT_BIAS,
)
from gridiron_ai.model.features import GridironFeaturesExtractor, _PITCH_CNN_OUT, _PROJECTED_FEATURES
from gridiron_ai.model.heads import GYM_CATALOG_N

# DEVIATION: stock SB3 ``net_arch`` is ``pi/vf=[64,64]``; empty keeps value features intact.
POLICY_NET_ARCH: dict[str, list[int]] = dict(pi=[], vf=[])
_GATHER_MLP_HIDDEN = 128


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
        # dest ‖ actor CNN features → one catalog logit (geometry cells only).
        # Rebuild optimizer after super() so these params are included (SB3 opts in _build).
        self.spatial_gather_mlp = nn.Sequential(
            nn.Linear(2 * _PITCH_CNN_OUT, _GATHER_MLP_HIDDEN),
            nn.ReLU(),
            nn.Linear(_GATHER_MLP_HIDDEN, 1),
        )
        self.optimizer = self.optimizer_class(
            self.parameters(),
            lr=lr_schedule(1),
            **self.optimizer_kwargs,
        )

    def extract_features(
        self, obs: PyTorchObs, features_extractor: BaseFeaturesExtractor | None = None
    ) -> th.Tensor | tuple[th.Tensor, th.Tensor]:
        """Stash obs so ``_get_action_dist_from_latent`` can soft-mask / gather (see that method)."""
        self._soft_mask_obs = obs
        return super().extract_features(obs, features_extractor)

    def get_distribution(
        self, obs: PyTorchObs, action_masks: Any = None
    ) -> MaskableDistribution:
        """Stock ``get_distribution`` calls ``super().extract_features`` and skips ours — stash here."""
        self._soft_mask_obs = obs
        return super().get_distribution(obs, action_masks)

    def board_and_catalog_logits(self, obs: PyTorchObs) -> tuple[th.Tensor, th.Tensor]:
        """Critic values + Discrete(GYM_CATALOG_N) logits (gather + soft-mask applied).

        Eval / opening-mispick diagnostics need the same forward path as sampling without
        drawing an action.
        """
        features = self.extract_features(obs, self.features_extractor)
        latent_pi, latent_vf = self.mlp_extractor(features)
        distribution = self._get_action_dist_from_latent(latent_pi)
        values = self.value_net(latent_vf)
        logits = distribution.distribution.logits
        return values, logits

    def _get_action_dist_from_latent(self, latent_pi: th.Tensor) -> MaskableDistribution:
        """action_net logits, then spatial gather replace, then soft-mask bias.

        Why not the honest place: MaskableActorCriticPolicy builds the categorical from
        ``latent_pi`` only — ``_get_action_dist_from_latent`` never sees ``obs``, so it cannot
        read ``soft_mask_legal`` or gather keys. What lies: we pretend bias / gather are part
        of the latent→logit map, while flags and pitch lins rode in on a stashed Dict obs from
        ``extract_features`` / ``get_distribution``, and the CNN map was stashed inside the
        features extractor. Real signal: env-stamped gather keys + ``obs[soft_mask_legal]``.

        # TODO(spidey): this stash is a lot of glue for “add bias to flagged logits” —
        # see BACKLOG Soft-mask · Spidey-sense.
        """
        logits = self.action_net(latent_pi)
        pitch_map = self.features_extractor.consume_pitch_map()
        logits = self._replace_geometry_logits_from_gather(logits, self._soft_mask_obs, pitch_map)
        logits = logits + self._soft_mask_logit_delta(self._soft_mask_obs, logits)
        return self.action_dist.proba_distribution(action_logits=logits)

    def _replace_geometry_logits_from_gather(
        self, logits: th.Tensor, obs: PyTorchObs | None, pitch_map: th.Tensor
    ) -> th.Tensor:
        """Replace catalog logits for geometry rows by gathering CNN features at dest (+ actor).

        Why not the honest place: a true spatial policy would bind catalog cells inside a
        head that already owns the map and the move product — SB3's action_net is a flat
        Linear over GAP features and never sees squares. What lies: we overwrite action_net
        scores for dest_lin≥0 cells as if the Discrete head had attended those squares,
        while non-geometry keeps the GAP Linear and illegal cells stay whatever action_net
        left (hard mask drops them). Real signal: Kotlin ``pitchActorLin`` / ``pitchDestLin``
        on legal gather rows (−1 = no square). D0b interim — disliked gather; revisit plane /
        named attn later (BACKLOG D0b).
        """
        if obs is None or not (isinstance(obs, dict) or hasattr(obs, "keys")):
            return logits
        try:
            catalog = obs[OBS_KEY_LEGAL_CATALOG_INDEX]
            actor_lin = obs[OBS_KEY_LEGAL_PITCH_ACTOR_LIN]
            dest_lin = obs[OBS_KEY_LEGAL_PITCH_DEST_LIN]
            count = obs[OBS_KEY_LEGAL_GATHER_COUNT]
        except (KeyError, TypeError):
            return logits
        catalog = self._as_long(catalog, logits.device).reshape(logits.shape[0], -1)
        actor_lin = self._as_long(actor_lin, logits.device).reshape(logits.shape[0], -1)
        dest_lin = self._as_long(dest_lin, logits.device).reshape(logits.shape[0], -1)
        count = self._as_long(count, logits.device).reshape(logits.shape[0])
        n, channels, height, width = pitch_map.shape
        if n != logits.shape[0]:
            raise RuntimeError(f"pitch map batch {n} != logits batch {logits.shape[0]}")
        if height * width != PITCH_SQUARE_COUNT:
            raise RuntimeError(f"pitch map spatial {height}x{width} != {PITCH_SQUARE_COUNT}")
        flat = pitch_map.reshape(n, channels, height * width)
        pad = catalog.shape[1]
        batch_idx = th.arange(n, device=logits.device).unsqueeze(1).expand(n, pad)
        slot = th.arange(pad, device=logits.device).unsqueeze(0).expand(n, pad)
        live = slot < count.unsqueeze(1)
        geom = live & (dest_lin >= 0)
        if not geom.any():
            return logits
        b_idx = batch_idx[geom]
        d_idx = dest_lin[geom].clamp(0, PITCH_SQUARE_COUNT - 1)
        dest_feat = flat[b_idx, :, d_idx]
        a_raw = actor_lin[geom]
        a_valid = a_raw >= 0
        actor_feat = th.zeros_like(dest_feat)
        if a_valid.any():
            a_idx = a_raw.clamp(0, PITCH_SQUARE_COUNT - 1)
            actor_feat[a_valid] = flat[b_idx[a_valid], :, a_idx[a_valid]]
        scores = self.spatial_gather_mlp(th.cat([dest_feat, actor_feat], dim=-1)).squeeze(-1)
        out = logits.clone()
        out[b_idx, catalog[geom]] = scores
        return out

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

    @staticmethod
    def _as_long(value: Any, device: th.device) -> th.Tensor:
        if isinstance(value, th.Tensor):
            return value.to(device=device, dtype=th.long)
        return th.as_tensor(value, device=device, dtype=th.long)
