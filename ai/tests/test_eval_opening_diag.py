"""Tests for scenario opening-mispick policy diagnostics (catalog logits)."""

from __future__ import annotations

import numpy as np
import pytest

from gridiron_ai.debug.eval_opening_diag import (
    aggregate_decision_steps,
    aggregate_opening_move_scores,
    annotate_move_label,
    ball_carrier_player_index,
    format_decision_step_bits,
    format_opening_mispick_diag,
    format_opening_score_bits,
    opening_score_fields,
    preferred_row_rank,
)


def test_preferred_row_rank_reports_best_expected() -> None:
    logits = np.array([1.0, 5.0, 3.0, 0.5], dtype=np.float64)
    preferred = np.array([True, False, True, False])
    stats = preferred_row_rank(logits=logits, legal_count=4, preferred=preferred)
    assert stats is not None
    assert stats["argmax_index"] == 1
    assert stats["best_index"] == 2  # logit 3.0 beats preferred 1.0
    assert stats["best_rank"] == 2
    assert stats["n_preferred"] == 2
    assert stats["logit_gap"] == 2.0


def test_preferred_row_rank_none_without_flags() -> None:
    assert preferred_row_rank(logits=np.ones(3), legal_count=3, preferred=np.zeros(3, dtype=bool)) is None


def test_annotate_move_label_appends_rank_and_p() -> None:
    from gridiron_ai.debug.eval_opening_diag import best_passing_p

    assert annotate_move_label("run(1,2->3,4)", None) == "run(1,2->3,4)"
    assert annotate_move_label("run(1,2->3,4)", {"rank": 7, "p": 0.0123}) == "run(1,2->3,4) [rank=7 p=0.012]"
    assert (
        annotate_move_label("block(1,2->3,4)", {"rank": 1, "p": 0.5}, reward=0.25)
        == "block(1,2->3,4) [rank=1 p=0.500 reward=+0.25]"
    )
    assert annotate_move_label("reserves(p1)", reward=-1.0) == "reserves(p1) [reward=-1]"
    assert (
        annotate_move_label("run(1,2->3,4)", {"rank": 5, "p": 0.1}, pass_p=0.02)
        == "run(1,2->3,4) [rank=5 p=0.100 pass=0.020]"
    )
    assert best_passing_p({"expected": [{"p": 0.01}, {"p": 0.04}, {"rank": 3}]}) == 0.04
    assert best_passing_p({"expected": []}) is None


def test_aggregate_opening_move_scores_means() -> None:
    stats = aggregate_opening_move_scores(
        [
            {
                "opening_move_scores": {
                    "chosen": {"rank": 1, "p": 0.20},
                    "expected": [
                        {"rank": 10, "p": 0.02},
                        {"rank": 4, "p": 0.08},
                    ],
                    "expected_pref": {
                        "best_rank": 4,
                        "legal_count": 100,
                        "n_preferred": 2,
                        "logit_gap": 0.5,
                    },
                }
            },
            {
                "opening_move_scores": {
                    "chosen": {"rank": 2, "p": 0.10},
                    "expected": [
                        {"rank": 6, "p": 0.04},
                        {"rank": 8, "p": 0.06},
                    ],
                    "expected_pref": {
                        "best_rank": 6,
                        "legal_count": 200,
                        "n_preferred": 2,
                        "logit_gap": 1.5,
                    },
                }
            },
            {"opening_move_scores": None},
        ]
    )
    assert stats["opening_chosen_p_mean"] == pytest.approx(0.15)
    assert stats["opening_expected_p_mean"] == pytest.approx(0.05)  # mean of (0.05, 0.05)
    assert stats["opening_expected_p_best_mean"] == pytest.approx(0.07)  # mean of (0.08, 0.06)
    assert stats["opening_expected_rank_best_mean"] == pytest.approx(5.0)  # mean of (4, 6)
    assert stats["opening_expected_legal_count_mean"] == pytest.approx(150.0)
    assert stats["opening_expected_n_preferred_mean"] == pytest.approx(2.0)
    assert stats["opening_expected_logit_gap_mean"] == pytest.approx(1.0)


def test_aggregate_opening_move_scores_empty() -> None:
    stats = aggregate_opening_move_scores([{}, {"opening_move_scores": {}}])
    assert stats["opening_chosen_p_mean"] is None
    assert stats["opening_expected_p_mean"] is None
    assert stats["opening_expected_p_best_mean"] is None
    assert stats["opening_expected_rank_best_mean"] is None


def test_aggregate_decision_steps_by_index() -> None:
    steps = aggregate_decision_steps(
        [
            {
                "decision_step_scores": [
                    {
                        "index": 0,
                        "kind": "replaceChallenge",
                        "scores": {
                            "chosen": {"p": 0.9},
                            "expected": [{"rank": 1, "p": 0.9}],
                            "expected_pref": {
                                "best_rank": 1,
                                "legal_count": 3,
                                "n_preferred": 1,
                                "logit_gap": 0.0,
                            },
                        },
                    },
                    {
                        "index": 1,
                        "kind": "run",
                        "scores": {
                            "chosen": {"p": 0.1},
                            "expected": [{"rank": 10, "p": 0.02}],
                            "expected_pref": {
                                "best_rank": 10,
                                "legal_count": 200,
                                "n_preferred": 1,
                                "logit_gap": 1.0,
                            },
                        },
                    },
                ]
            },
            {
                "decision_step_scores": [
                    {
                        "index": 0,
                        "kind": "replaceChallenge",
                        "scores": {
                            "chosen": {"p": 0.7},
                            "expected": [{"rank": 1, "p": 0.7}],
                            "expected_pref": {
                                "best_rank": 1,
                                "legal_count": 3,
                                "n_preferred": 1,
                                "logit_gap": 0.2,
                            },
                        },
                    },
                    {
                        "index": 1,
                        "kind": "run",
                        "scores": {
                            "chosen": {"p": 0.3},
                            "expected": [{"rank": 4, "p": 0.08}],
                            "expected_pref": {
                                "best_rank": 4,
                                "legal_count": 180,
                                "n_preferred": 1,
                                "logit_gap": 0.5,
                            },
                        },
                    },
                ]
            },
        ]
    )
    assert len(steps) == 2
    assert steps[0]["index"] == 0
    assert steps[0]["kind"] == "replaceChallenge"
    assert steps[0]["opening_chosen_p_mean"] == pytest.approx(0.8)
    assert steps[0]["opening_expected_rank_best_mean"] == pytest.approx(1.0)
    assert steps[1]["index"] == 1
    assert steps[1]["kind"] == "run"
    assert steps[1]["opening_expected_rank_best_mean"] == pytest.approx(7.0)
    assert steps[1]["opening_expected_legal_count_mean"] == pytest.approx(190.0)


def test_format_decision_step_bits_multi_replaces_legacy() -> None:
    assert format_decision_step_bits({}) == ""
    assert format_decision_step_bits({"decision_steps": [{"index": 0, "kind": "run"}]}) == ""
    stats = {
        "decision_steps": [
            {
                "index": 0,
                "kind": "replaceChallenge",
                "opening_expected_p_best_mean": 0.9,
                "opening_chosen_p_mean": 0.9,
                "opening_expected_rank_best_mean": 1.0,
                "opening_expected_legal_count_mean": 3.0,
                "opening_expected_n_preferred_mean": 1.0,
                "opening_expected_logit_gap_mean": 0.0,
            },
            {
                "index": 1,
                "kind": "run",
                "opening_expected_p_best_mean": 0.02,
                "opening_chosen_p_mean": 0.1,
                "opening_expected_rank_best_mean": 10.0,
                "opening_expected_legal_count_mean": 200.0,
                "opening_expected_n_preferred_mean": 1.0,
                "opening_expected_logit_gap_mean": 1.0,
            },
            {
                "index": 2,
                "kind": "block",
                "opening_expected_p_best_mean": 0.05,
                "opening_chosen_p_mean": 0.2,
                "opening_expected_rank_best_mean": 8.0,
                "opening_expected_legal_count_mean": 180.0,
                "opening_expected_n_preferred_mean": 2.0,
                "opening_expected_logit_gap_mean": 0.5,
            },
            {
                "index": 3,
                "kind": "reserves",
                "opening_expected_p_best_mean": 0.01,
                "opening_chosen_p_mean": 0.3,
                "opening_expected_rank_best_mean": 20.0,
                "opening_expected_legal_count_mean": 50.0,
                "opening_expected_n_preferred_mean": 1.0,
                "opening_expected_logit_gap_mean": 2.0,
            },
        ],
        # Legacy first-actor fields — ignored when multi-step strip wins.
        "opening_expected_p_best_mean": 0.02,
        "opening_chosen_p_mean": 0.1,
        "opening_expected_rank_best_mean": 10.0,
    }
    multi = format_opening_score_bits(stats)
    # Lesson slice: first non-replace (+ one follow-up); drop replace and the long tail.
    assert multi.startswith(" s1=run expected:")
    assert "; s2=block expected:" in multi
    assert "replaceChallenge" not in multi
    assert "reserves" not in multi
    assert "first_p=0.100" in multi
    assert "first_p=0.200" in multi
    assert "first_p=0.900" not in multi


def test_format_opening_score_bits_and_episodes_raw_fallback() -> None:
    assert format_opening_score_bits({}) == ""
    assert format_opening_score_bits({"opening_chosen_p_mean": 0.631}) == ""
    # Mean expected p alone is ignored — only best p / rank drive the strip.
    assert format_opening_score_bits({"opening_expected_p_mean": 0.01}) == ""
    assert (
        format_opening_score_bits(
            {
                "opening_expected_p_mean": 0.01,
                "opening_expected_p_best_mean": 0.02,
                "opening_chosen_p_mean": 0.1,
                "opening_expected_rank_best_mean": 12,
                "opening_expected_legal_count_mean": 168,
                "opening_expected_n_preferred_mean": 1,
                "opening_expected_logit_gap_mean": 0.07,
            }
        )
        == " expected: 12.0 (n=1/168) p=0.020 logit_gap=+0.07 first_p=0.100"
    )
    assert (
        format_opening_score_bits(
            {
                "opening_expected_p_mean": 0.006,
                "opening_expected_p_best_mean": 0.006,
                "opening_chosen_p_mean": 0.157,
                "opening_expected_rank_best_mean": 17.5,
                "opening_expected_legal_count_mean": 200,
                "opening_expected_n_preferred_mean": 1,
                "opening_expected_logit_gap_mean": 0.20,
            },
            prior={
                "opening_expected_p_mean": 0.05,
                "opening_expected_p_best_mean": 0.08,
                "opening_chosen_p_mean": 0.2,
                "opening_expected_rank_best_mean": 10.0,
                "opening_expected_legal_count_mean": 180,
                "opening_expected_n_preferred_mean": 1,
                "opening_expected_logit_gap_mean": 0.05,
            },
        )
        == " expected: 10.0→17.5 (n=1/200) p=0.080→0.006 logit_gap=0.05→0.20 first_p=0.200→0.157"
    )
    assert (
        format_opening_score_bits(
            {
                "opening_expected_p_best_mean": 0.014,
                "opening_chosen_p_mean": 0.015,
                "opening_expected_rank_best_mean": 18.8,
                "opening_expected_legal_count_mean": 145,
                "opening_expected_n_preferred_mean": 1,
                "opening_expected_logit_gap_mean": 0.12,
            },
            prior={
                "opening_expected_p_best_mean": 0.015,
                "opening_chosen_p_mean": 0.016,
                "opening_expected_rank_best_mean": 20.1,
                "opening_expected_logit_gap_mean": 0.11,
            },
            rank_history=[20.5, 19.5, 20.1, 18.8],
        )
        == " expected: 20.5→19.5→20.1→18.8 (n=1/145) p=0.015→0.014 logit_gap=0.11→0.12 first_p=0.016→0.015"
    )
    fields = opening_score_fields(
        {
            "episodes_raw": [
                {
                    "opening_move_scores": {
                        "chosen": {"p": 0.2},
                        "expected": [{"rank": 3, "p": 0.05}],
                    }
                }
            ]
        }
    )
    assert fields["opening_chosen_p_mean"] == pytest.approx(0.2)
    assert fields["opening_expected_rank_best_mean"] == pytest.approx(3.0)


def test_ball_carrier_player_index_from_rewards() -> None:
    rewards = {
        "ballCoordinate": {"x": 3, "y": 4},
        "players": [
            {"playerId": "h0", "playerIndex": 1, "teamRel": "US", "coordinate": {"x": 1, "y": 1}},
            {"playerId": "h1", "playerIndex": 4, "teamRel": "US", "coordinate": {"x": 3, "y": 4}},
        ],
    }
    assert ball_carrier_player_index(rewards) == 4


def test_format_opening_mispick_diag_includes_ranks() -> None:
    line = format_opening_mispick_diag(
        {
            "chosen": "throw(8,7->2,5)",
            "chosen_row": {
                "index": 3,
                "kind": "throw",
                "rank": 1,
                "p_plain": 0.4,
                "p_biased": 0.35,
                "soft_mask": False,
                "passing": False,
            },
            "expected_rank": {
                "best_rank": 47,
                "legal_count": 311,
                "n_preferred": 10,
                "logit_gap": 2.15,
            },
            "soft_rank": {
                "best_rank": 47,
                "legal_count": 311,
                "n_preferred": 10,
                "logit_gap": 2.15,
            },
            "ball_carrier_player_index": 4,
            "carrier_kind_mass": {
                "sidestep": {"p_plain": 0.2, "p_biased": 0.45},
                "throw": {"p_plain": 0.4, "p_biased": 0.35},
            },
            "top_rows": [{"kind": "throw", "p_plain": 0.4}],
            "acting_biased": True,
            "soft_mask_row_count": 10,
            "legal_count": 311,
        }
    )
    assert "policy_diag=" in line
    assert "expected_best=47/311" in line
    assert "soft_best=47/311" in line
    assert "sm=10/311" in line
    assert "p=0.400(0.350sm)" in line
    assert "logit_gap=+2.15" in line
    assert "carrier_p4:" in line
    assert "rank=1/311" in line
    assert "policy_menu=" not in line


def test_format_opening_mispick_diag_omits_soft_bits_when_eval_unbiased() -> None:
    # Eval still packs softMaskLegal flags (sm rows > 0) but acting logits are unbiased.
    line = format_opening_mispick_diag(
        {
            "chosen": "run(2,11->5,15)",
            "chosen_row": {
                "index": 0,
                "kind": "run",
                "rank": 1,
                "p_plain": 0.018,
                "p_biased": 0.015,
                "soft_mask": False,
                "passing": False,
            },
            "expected_rank": {
                "best_rank": 13,
                "legal_count": 138,
                "n_preferred": 1,
                "logit_gap": 0.10,
            },
            "soft_rank": {
                "best_rank": 13,
                "legal_count": 138,
                "n_preferred": 1,
                "logit_gap": 0.10,
            },
            "top_rows": [{"kind": "run", "p_plain": 0.02}],
            "acting_biased": False,
            "soft_mask_row_count": 1,
            "legal_count": 138,
        }
    )
    assert "expected_best=13/138" in line
    assert "soft_best=" not in line
    assert "sm=" not in line
    assert "p=0.018" in line
    assert "(0.015sm)" not in line


def test_format_opening_mispick_diag_super_verbose_menu() -> None:
    line = format_opening_mispick_diag(
        {
            "chosen": "throw(2,9->1,7)",
            "chosen_row": {"index": 3, "kind": "throw", "rank": 1, "p_plain": 0.5, "p_biased": 0.4},
            "acting_biased": False,
            "legal_count": 2,
            "ranked_rows": [
                {
                    "rank": 1,
                    "index": 3,
                    "label": "throw(2,9->1,7)",
                    "p_plain": 0.5,
                    "p_biased": 0.4,
                    "logit_acting": 1.2,
                    "passing": False,
                    "soft_mask": False,
                },
                {
                    "rank": 2,
                    "index": 7,
                    "label": "run(2,9->5,15)*",
                    "p_plain": 0.3,
                    "p_biased": 0.45,
                    "logit_acting": 0.8,
                    "passing": True,
                    "soft_mask": True,
                },
            ],
        }
    )
    assert "policy_menu=" in line
    assert "#1 idx=3 throw(2,9->1,7)" in line
    assert "<<<" in line
    assert "#2 idx=7 run(2,9->5,15)*" in line
    assert "sm" in line.split("#2", 1)[1]
