"""Soft-mask catalog channel biases Discrete logits (train sampling tilt)."""

from __future__ import annotations

import numpy as np
import torch as th
from gymnasium import spaces

from gridiron_ai.model.constants import (
    LEGAL_GATHER_PAD,
    OBS_KEY_LEGAL_CATALOG_INDEX,
    OBS_KEY_LEGAL_GATHER_COUNT,
    OBS_KEY_LEGAL_PITCH_ACTOR_LIN,
    OBS_KEY_LEGAL_PITCH_DEST_LIN,
    OBS_KEY_SOFT_MASK_LEGAL,
    SOFT_MASK_LOGIT_BIAS,
)
from gridiron_ai.model.heads import GYM_CATALOG_N
from gridiron_ai.model.multi_head_policy import MultiHeadActorCriticPolicy, maskable_ppo_policy_kwargs
from gridiron_ai.model.obs import dict_observation_space, empty_step_observation


def _policy() -> MultiHeadActorCriticPolicy:
    return MultiHeadActorCriticPolicy(
        dict_observation_space(),
        spaces.Discrete(GYM_CATALOG_N),
        lr_schedule=lambda _: 1e-3,
        **maskable_ppo_policy_kwargs(),
    )


def test_soft_mask_logit_delta_on_flagged_cell() -> None:
    policy = _policy()
    policy.soft_mask_strength = 1.0
    step = empty_step_observation()
    flagged = 42
    soft = np.zeros(GYM_CATALOG_N, dtype=np.int8)
    soft[flagged] = 1
    obs = {k: th.as_tensor(v).unsqueeze(0) for k, v in step.items()}
    obs[OBS_KEY_SOFT_MASK_LEGAL] = th.as_tensor(soft).unsqueeze(0)
    logits = th.zeros(1, GYM_CATALOG_N)
    delta = policy._soft_mask_logit_delta(obs, logits)
    assert abs(float(delta[0, flagged]) - SOFT_MASK_LOGIT_BIAS) < 1e-5
    assert abs(float(delta[0, flagged + 1])) < 1e-5


def test_soft_mask_strength_zero_disables_bias() -> None:
    policy = _policy()
    policy.soft_mask_strength = 0.0
    step = empty_step_observation()
    soft = np.zeros(GYM_CATALOG_N, dtype=np.int8)
    soft[7] = 1
    obs = {k: th.as_tensor(v).unsqueeze(0) for k, v in step.items()}
    obs[OBS_KEY_SOFT_MASK_LEGAL] = th.as_tensor(soft).unsqueeze(0)
    logits = th.zeros(1, GYM_CATALOG_N)
    delta = policy._soft_mask_logit_delta(obs, logits)
    assert th.count_nonzero(delta) == 0


def test_soft_mask_raises_sampling_mass_on_flagged_cell() -> None:
    policy = _policy()
    policy.set_training_mode(False)
    policy.soft_mask_strength = 1.0
    step = empty_step_observation()
    flagged = 42
    soft = np.zeros(GYM_CATALOG_N, dtype=np.int8)
    soft[flagged] = 1
    plain = {k: th.as_tensor(v).unsqueeze(0) for k, v in step.items()}
    biased = {k: th.as_tensor(v).unsqueeze(0) for k, v in step.items()}
    biased[OBS_KEY_SOFT_MASK_LEGAL] = th.as_tensor(soft).unsqueeze(0)
    mask = np.zeros(GYM_CATALOG_N, dtype=np.bool_)
    mask[40:50] = True
    with th.no_grad():
        p_plain = policy.get_distribution(plain, mask).distribution.probs[0]
        p_biased = policy.get_distribution(biased, mask).distribution.probs[0]
    assert float(p_biased[flagged]) > float(p_plain[flagged])


def test_geometry_gather_replaces_catalog_logit() -> None:
    """dest_lin ≥ 0 cells take gather-MLP scores; non-geometry keeps action_net."""
    policy = _policy()
    policy.set_training_mode(False)
    policy.soft_mask_strength = 0.0
    step = empty_step_observation()
    geom_cat = 3
    non_geom_cat = 7
    catalog = np.full(LEGAL_GATHER_PAD, -1, dtype=np.int32)
    actor = np.full(LEGAL_GATHER_PAD, -1, dtype=np.int32)
    dest = np.full(LEGAL_GATHER_PAD, -1, dtype=np.int32)
    catalog[0] = geom_cat
    actor[0] = 0
    dest[0] = 1
    catalog[1] = non_geom_cat
    # dest_lin < 0 → keep action_net
    step[OBS_KEY_LEGAL_CATALOG_INDEX] = catalog
    step[OBS_KEY_LEGAL_PITCH_ACTOR_LIN] = actor
    step[OBS_KEY_LEGAL_PITCH_DEST_LIN] = dest
    step[OBS_KEY_LEGAL_GATHER_COUNT] = np.asarray([2], dtype=np.int32)
    obs = {k: th.as_tensor(v).unsqueeze(0) for k, v in step.items()}
    with th.no_grad():
        features = policy.extract_features(obs)
        if isinstance(features, tuple):
            latent_pi, _latent_vf = policy.mlp_extractor(features[0])
        else:
            latent_pi, _latent_vf = policy.mlp_extractor(features)
        base = policy.action_net(latent_pi)
        pitch_map = policy.features_extractor.consume_pitch_map()
        gathered = policy._replace_geometry_logits_from_gather(base.clone(), obs, pitch_map)
    assert gathered.shape == base.shape
    assert abs(float(gathered[0, geom_cat] - base[0, geom_cat])) > 1e-5
    assert abs(float(gathered[0, non_geom_cat] - base[0, non_geom_cat])) < 1e-5
