"""MultiDiscrete head masks + resolve from typed legal rows."""

from __future__ import annotations

import numpy as np
import pytest

from gridiron_ai.model.heads import (
    AXIS_ACTOR,
    AXIS_DEST,
    HEAD_ACTION_NVEC,
    build_head_action_mask,
    resolve_head_action,
)


def _row(**kwargs):
    base = {
        "action": {"id": "a1", "kind": "run"},
        "policyHead": "REGULAR_PLAYER_ACTION",
        "atomicAction": "Run",
        "passingLegal": False,
        "softMaskLegal": False,
    }
    base.update(kwargs)
    return base


def test_h1_mask_and_resolve_pick_first() -> None:
    rows = [
        _row(action={"id": "first", "kind": "run"}, actorIndex=1, dest={"x": 2, "y": 3}),
        _row(action={"id": "second", "kind": "mark"}, actorIndex=1, dest={"x": 2, "y": 3}),
        _row(action={"id": "other", "kind": "run"}, actorIndex=2, dest={"x": 0, "y": 0}),
    ]
    mask = build_head_action_mask(rows)
    assert mask.shape == (sum(HEAD_ACTION_NVEC),)
    assert mask[AXIS_ACTOR + 0]
    assert mask[AXIS_ACTOR + 1]
    dest_lin = 3 * 11 + 2
    assert mask[sum(HEAD_ACTION_NVEC[:AXIS_DEST]) + dest_lin]

    action = np.zeros(len(HEAD_ACTION_NVEC), dtype=np.int64)
    action[AXIS_ACTOR] = 0  # playerIndex 1
    action[AXIS_DEST] = dest_lin
    action_id, kind, _ = resolve_head_action(action, legal_rows=rows)
    assert action_id == "first"
    assert kind == "run"


def test_h1e_escape_resolve() -> None:
    rows = [
        {
            "action": {"id": "take", "kind": "sidestep"},
            "policyHead": "GEOMETRY_OR_ESCAPE",
            "atomicAction": "Sidestep",
            "actorIndex": 1,
            "dest": {"x": 1, "y": 1},
            "escape": False,
            "passingLegal": False,
            "softMaskLegal": False,
        },
        {
            "action": {"id": "skip", "kind": "skip"},
            "policyHead": "GEOMETRY_OR_ESCAPE",
            "atomicAction": "Decline",
            "escape": True,
            "passingLegal": False,
            "softMaskLegal": False,
        },
    ]
    action = np.zeros(len(HEAD_ACTION_NVEC), dtype=np.int64)
    action[2] = 1  # AXIS_ESCAPE
    action_id, kind, _ = resolve_head_action(action, legal_rows=rows)
    assert action_id == "skip"
    assert kind == "skip"


def test_resolve_miss_raises() -> None:
    rows = [_row(actorIndex=1, dest={"x": 0, "y": 0})]
    action = np.zeros(len(HEAD_ACTION_NVEC), dtype=np.int64)
    action[AXIS_ACTOR] = 5
    with pytest.raises(RuntimeError, match="No legal row"):
        resolve_head_action(action, legal_rows=rows)
