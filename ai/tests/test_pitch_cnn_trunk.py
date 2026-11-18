"""Pitch CNN GAP still feeds the value trunk; map is stashed for finish-B gather."""

from __future__ import annotations

import pytest
import torch as th

from gridiron_ai.model.constants import (
    NUMBERS_PER_BOARD_CELL,
    OBS_KEYS_GAME_STATE,
    PLAY_HEIGHT,
    PLAY_WIDTH,
)
from gridiron_ai.model.features import (
    _PITCH_CNN_OUT,
    _PROJECTED_FEATURES,
    _concat_width,
    GridironFeaturesExtractor,
)
from gridiron_ai.model.obs import dict_observation_space, empty_step_observation


def test_pitch_cnn_gap_and_value_features() -> None:
    obs_space = dict_observation_space()
    fe = GridironFeaturesExtractor(obs_space)
    assert fe.features_dim == _PROJECTED_FEATURES
    assert fe.proj.in_features == _concat_width()

    pitch = th.zeros(2, NUMBERS_PER_BOARD_CELL, PLAY_HEIGHT, PLAY_WIDTH)
    pitch_vec = fe._encode_pitch(pitch)
    assert pitch_vec.shape == (2, _PITCH_CNN_OUT)

    step = empty_step_observation()
    out = fe({k: th.as_tensor(step[k]).unsqueeze(0) for k in OBS_KEYS_GAME_STATE})
    assert out.shape == (1, _PROJECTED_FEATURES)


def test_consume_pitch_map_returns_cnn_spatial() -> None:
    obs_space = dict_observation_space()
    fe = GridironFeaturesExtractor(obs_space)
    step = empty_step_observation()
    _ = fe({k: th.as_tensor(step[k]).unsqueeze(0) for k in OBS_KEYS_GAME_STATE})
    pitch_map = fe.consume_pitch_map()
    assert pitch_map.shape == (1, _PITCH_CNN_OUT, PLAY_HEIGHT, PLAY_WIDTH)
    with pytest.raises(RuntimeError, match="no pitch map stashed"):
        fe.consume_pitch_map()
