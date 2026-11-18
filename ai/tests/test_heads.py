"""Partitioned Discrete catalog masks + resolve from typed legal rows."""

from __future__ import annotations

import pytest

from gridiron_ai.model.heads import (
    BAND_H2_H3,
    BAND_H7,
    BAND_H8,
    GYM_CATALOG_N,
    H1E_ESCAPE_INDEX,
    build_head_action_mask,
    encode_h1,
    encode_h1e_escape,
    encode_h1e_take,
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


def test_gym_catalog_width() -> None:
    assert GYM_CATALOG_N == 1855
    assert H1E_ESCAPE_INDEX == 1650


def test_h1_mask_and_resolve_unique_catalog_cell() -> None:
    # Kotlin AiCatalogPickOne already collapses twins; Python sees one row per cell.
    rows = [
        _row(action={"id": "mark", "kind": "mark"}, actorIndex=1, dest={"x": 2, "y": 3}),
        _row(action={"id": "other", "kind": "run"}, actorIndex=2, dest={"x": 0, "y": 0}),
    ]
    mask = build_head_action_mask(rows)
    assert mask.shape == (GYM_CATALOG_N,)
    dest_lin = 3 * 11 + 2
    idx = encode_h1(0, dest_lin)
    other = encode_h1(1, 0)
    assert mask[idx]
    assert mask[other]
    assert not mask[encode_h1(5, 0)]
    assert not mask[BAND_H7]  # other bands stay cold

    action_id, kind, _ = resolve_head_action(idx, legal_rows=rows)
    assert action_id == "mark"
    assert kind == "mark"


def test_h1e_shares_geometry_band_and_escape_slot() -> None:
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
    mask = build_head_action_mask(rows)
    take_i = encode_h1e_take(0, 1 * 11 + 1)
    assert take_i == encode_h1(0, 1 * 11 + 1)  # shared geometry encoding
    assert mask[take_i]
    assert mask[H1E_ESCAPE_INDEX]
    assert encode_h1e_escape() == H1E_ESCAPE_INDEX

    action_id, kind, _ = resolve_head_action(H1E_ESCAPE_INDEX, legal_rows=rows)
    assert action_id == "skip"
    assert kind == "skip"


def test_h2_h3_share_challenge_band() -> None:
    rows = [
        {
            "action": {"id": "claim", "kind": "claimChallenge"},
            "policyHead": "CLAIM_CHALLENGE",
            "atomicAction": "ClaimChallenge",
            "challengeType": 4,
            "passingLegal": False,
            "softMaskLegal": False,
        },
    ]
    mask = build_head_action_mask(rows)
    assert mask[BAND_H2_H3 + 4]
    assert not mask[0]
    action_id, _, _ = resolve_head_action(BAND_H2_H3 + 4, legal_rows=rows)
    assert action_id == "claim"


def test_h7_and_h8_bands_disjoint() -> None:
    h7_rows = [
        {
            "action": {"id": "decline", "kind": "declineBonus"},
            "policyHead": "PLAY_BONUS_OR_DECLINE",
            "atomicAction": "Decline",
            "playBonusIndex": 12,
            "passingLegal": False,
            "softMaskLegal": False,
        },
    ]
    mask = build_head_action_mask(h7_rows)
    assert mask[BAND_H7 + 12]
    assert not mask[BAND_H8]

    h8_rows = [
        {
            "action": {"id": "place", "kind": "placeLooseBall"},
            "policyHead": "BALL_GUARD",
            "atomicAction": "PlaceLooseBall",
            "actorIndex": 1,
            "dest": {"x": 3, "y": 2},
            "passingLegal": False,
            "softMaskLegal": False,
        },
    ]
    mask8 = build_head_action_mask(h8_rows)
    dest = 2 * 11 + 3
    assert mask8[BAND_H8 + dest]
    assert not mask8[BAND_H7 + 12]


def test_resolve_miss_raises() -> None:
    rows = [_row(actorIndex=1, dest={"x": 0, "y": 0})]
    with pytest.raises(RuntimeError, match="No legal row"):
        resolve_head_action(encode_h1(5, 0), legal_rows=rows)
