"""Soft-mask catalog channel biases Discrete logits (train sampling tilt)."""

from __future__ import annotations

import numpy as np
import torch as th
from gymnasium import spaces

from gridiron_ai.model.constants import OBS_KEY_SOFT_MASK_LEGAL, SOFT_MASK_LOGIT_BIAS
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
