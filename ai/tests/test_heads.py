"""Catalog mask + resolve from stamped ``catalogIndex`` (band math is fixture-only)."""

from __future__ import annotations

import pytest

from gridiron_ai.model.heads import (
    GYM_CATALOG_N,
    build_catalog_soft_mask,
    build_head_action_mask,
    resolve_head_action,
)

# Offline fixtures — match Kotlin ``AiPolicyHeadAxes`` band bases (not live encode).
_DEST = 165
_H1E_ESCAPE = 1650
_BAND_H2 = 1651
_BAND_H3 = 1666
_BAND_H7 = 1692
_BAND_H8 = 1705


def _h1(actor_axis: int, dest_lin: int) -> int:
    return actor_axis * _DEST + dest_lin


def _row(**kwargs):
    base = {
        "action": {"id": "a1", "kind": "run"},
        "catalogIndex": 0,
        "pitchActorLin": -1,
        "pitchDestLin": -1,
        "passingLegal": False,
        "softMaskLegal": False,
    }
    base.update(kwargs)
    return base


def test_gym_catalog_width() -> None:
    assert GYM_CATALOG_N == 1870
    assert _BAND_H3 == _BAND_H2 + 15
    assert _BAND_H8 == 1705
    assert _BAND_H8 + _DEST == GYM_CATALOG_N


def test_h1_mask_and_resolve_unique_catalog_cell() -> None:
    dest_lin = 3 * 11 + 2
    idx = _h1(0, dest_lin)
    other = _h1(1, 0)
    rows = [
        _row(action={"id": "mark", "kind": "mark"}, catalogIndex=idx),
        _row(action={"id": "other", "kind": "run"}, catalogIndex=other),
    ]
    mask = build_head_action_mask(rows)
    assert mask.shape == (GYM_CATALOG_N,)
    assert mask[idx]
    assert mask[other]
    assert not mask[_h1(5, 0)]
    assert not mask[_BAND_H7]

    action_id, kind, _ = resolve_head_action(idx, legal_rows=rows)
    assert action_id == "mark"
    assert kind == "mark"


def test_h1e_escape_slot() -> None:
    take_i = _h1(0, 1 * 11 + 1)
    rows = [
        _row(action={"id": "take", "kind": "sidestep"}, catalogIndex=take_i),
        _row(action={"id": "skip", "kind": "skip"}, catalogIndex=_H1E_ESCAPE),
    ]
    mask = build_head_action_mask(rows)
    assert mask[take_i]
    assert mask[_H1E_ESCAPE]
    action_id, kind, _ = resolve_head_action(_H1E_ESCAPE, legal_rows=rows)
    assert action_id == "skip"
    assert kind == "skip"


def test_h2_and_h3_have_disjoint_challenge_bands() -> None:
    claim_i = _BAND_H2 + 4
    claim_rows = [_row(action={"id": "claim", "kind": "claimChallenge"}, catalogIndex=claim_i)]
    mask = build_head_action_mask(claim_rows)
    assert mask[claim_i]
    assert not mask[_BAND_H3 + 4]
    assert resolve_head_action(claim_i, legal_rows=claim_rows)[0] == "claim"

    replace_i = _BAND_H3 + 4
    replace_rows = [_row(action={"id": "replace", "kind": "replaceChallenge"}, catalogIndex=replace_i)]
    mask_r = build_head_action_mask(replace_rows)
    assert mask_r[replace_i]
    assert not mask_r[claim_i]
    assert resolve_head_action(replace_i, legal_rows=replace_rows)[0] == "replace"


def test_h7_and_h8_bands_disjoint() -> None:
    h7_i = _BAND_H7 + 12
    h7_rows = [_row(action={"id": "decline", "kind": "declineBonus"}, catalogIndex=h7_i)]
    mask = build_head_action_mask(h7_rows)
    assert mask[h7_i]
    assert not mask[_BAND_H8]

    dest = 2 * 11 + 3
    h8_i = _BAND_H8 + dest
    h8_rows = [_row(action={"id": "place", "kind": "placeLooseBall"}, catalogIndex=h8_i)]
    mask8 = build_head_action_mask(h8_rows)
    assert mask8[h8_i]
    assert not mask8[h7_i]


def test_resolve_miss_raises() -> None:
    rows = [_row(catalogIndex=_h1(0, 0))]
    with pytest.raises(RuntimeError, match="No legal row"):
        resolve_head_action(_h1(5, 0), legal_rows=rows)


def test_missing_catalog_index_raises() -> None:
    rows = [{"action": {"id": "a1", "kind": "run"}, "passingLegal": False, "softMaskLegal": False}]
    with pytest.raises(RuntimeError, match="missing catalogIndex"):
        build_head_action_mask(rows)


def test_catalog_soft_mask_maps_flags_to_catalog_cells() -> None:
    idx = _h1(0, 3)
    rows = [
        _row(action={"id": "pick", "kind": "run"}, catalogIndex=idx, softMaskLegal=True),
        _row(action={"id": "other", "kind": "run"}, catalogIndex=_h1(1, 0), softMaskLegal=False),
    ]
    off = build_catalog_soft_mask(rows, enabled=False)
    assert off.shape == (GYM_CATALOG_N,)
    assert int(off.sum()) == 0
    on = build_catalog_soft_mask(rows, enabled=True)
    assert on[idx] == 1
    assert on[_h1(1, 0)] == 0
    assert int(on.sum()) == 1
