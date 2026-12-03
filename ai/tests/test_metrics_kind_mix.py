"""Session kind totals + mix table from episode summaries."""

from __future__ import annotations

from collections import Counter
from pathlib import Path

import gridiron_ai.train.metrics as metrics
from gridiron_ai.model.expert_clone.expert_stats import BUCKET_GAMES, BUCKET_SCENARIOS, BUCKET_TOTAL
from gridiron_ai.train.metrics import (
    accumulate_kind_totals,
    aggregate_episodes,
    format_metrics_extras_line,
    format_metrics_line,
    format_scenario_eval_headline,
    format_scenario_learn_line,
    format_scenario_success_line,
    load_kind_breakdown,
    load_kind_totals,
    print_kind_mix,
)


def test_aggregate_prefers_training_outcome_over_match_winner() -> None:
    """BlindSpot EXPOSURE dump: UNGRADED terminal must not count match US as W."""
    stats = aggregate_episodes(
        [
            {
                "result_kind": "FULL",
                "result_winner_rel": "US",  # match W/L leak (old bug)
                "training_outcome": "DRAW",
                "training_terminal": "UNGRADED",
            },
            {
                "result_kind": "scenario",
                "result_winner_rel": None,
                "training_outcome": "DRAW",
                "training_terminal": "UNGRADED",
            },
            {
                "result_kind": "scenario",
                "result_winner_rel": None,
                "training_outcome": "DRAW",
                "training_terminal": "LEFT_PATH",
            },
            {
                "result_kind": "scenario",
                "result_winner_rel": "US",
                "training_outcome": "US",
                "training_terminal": "PASS",
            },
        ]
    )
    assert stats["wins"] == 1
    assert stats["losses"] == 0
    assert stats["draws"] == 1  # LEFT_PATH
    assert stats["ungraded"] == 2
    assert stats["winrate"] == 0.25
    line = format_scenario_eval_headline(
        short_name="blindspot_exposure",
        difficulty=0,
        stats={**stats, "scenario_difficulty": 0, "episodes": 4},
    )
    assert "W1/L0/D1/U2 (4 ep)" in line


def test_aggregate_episodes_kind_totals() -> None:
    stats = aggregate_episodes(
        [
            {"kind_count": {"run": 2, "block": 1}, "result_kind": "FULL", "result_winner_rel": "US"},
            {"kind_count": {"run": 1, "throw": 1}, "result_kind": "FULL", "result_winner_rel": "US"},
        ]
    )
    assert stats["kind_totals"] == {"block": 1, "run": 3, "throw": 1}
    assert stats["kind_count"]["run"] == 1.5
    assert stats["kind_breakdown"][BUCKET_GAMES] == {"block": 1, "run": 3, "throw": 1}
    assert stats["kind_breakdown"][BUCKET_SCENARIOS] == {}
    assert stats["kind_breakdown"][BUCKET_TOTAL] == {"block": 1, "run": 3, "throw": 1}


def test_aggregate_episodes_splits_scenario_vs_game() -> None:
    stats = aggregate_episodes(
        [
            {
                "kind_count": {"run": 2},
                "scenario_difficulty": 1,
                "result_kind": "scenario",
                "result_winner_rel": "US",
            },
            {"kind_count": {"throw": 3}, "result_kind": "FULL", "result_winner_rel": "US"},
        ]
    )
    assert stats["kind_breakdown"][BUCKET_SCENARIOS] == {"run": 2}
    assert stats["kind_breakdown"][BUCKET_GAMES] == {"throw": 3}
    assert stats["kind_breakdown"][BUCKET_TOTAL] == {"run": 2, "throw": 3}
    assert stats["kind_totals"] == {"run": 2, "throw": 3}


def test_print_kind_mix_stdout(capsys) -> None:
    print_kind_mix(
        "Train test",
        {
            "kind_breakdown": {
                BUCKET_SCENARIOS: {"run": 2},
                BUCKET_GAMES: {"block": 1},
                BUCKET_TOTAL: {"run": 2, "block": 1},
            }
        },
    )
    out = capsys.readouterr().out
    assert "Train test chosen-move kinds" in out
    assert "=== scenarios ===" in out and "=== games ===" in out and "=== total ===" in out
    assert "run" in out and "block" in out
    assert "TOTAL" in out


def test_accumulate_kind_totals_persists(tmp_path: Path, monkeypatch) -> None:
    monkeypatch.setattr("gridiron_ai.train.persistence.kind_totals.RUNS_DIR", tmp_path)
    assert load_kind_totals("scenario_a") == Counter()
    first = accumulate_kind_totals(
        "scenario_a",
        {
            BUCKET_SCENARIOS: {"run": 2, "block": 1},
            BUCKET_GAMES: {},
            BUCKET_TOTAL: {"run": 2, "block": 1},
        },
    )
    assert first[BUCKET_SCENARIOS]["run"] == 2 and first[BUCKET_TOTAL]["block"] == 1
    second = accumulate_kind_totals(
        "scenario_a",
        {
            BUCKET_SCENARIOS: {},
            BUCKET_GAMES: {"run": 1, "throw": 4},
            BUCKET_TOTAL: {"run": 1, "throw": 4},
        },
    )
    assert second[BUCKET_SCENARIOS]["run"] == 2
    assert second[BUCKET_GAMES]["throw"] == 4
    assert second[BUCKET_TOTAL]["run"] == 3 and second[BUCKET_TOTAL]["throw"] == 4
    assert load_kind_breakdown("scenario_a") == second
    assert load_kind_totals("scenario_a") == second[BUCKET_TOTAL]
    txt = (tmp_path / "scenario_a" / "kind_totals.txt").read_text(encoding="utf-8")
    # Both families populated → scenarios + games + total.
    assert "=== scenarios ===" in txt and "=== games ===" in txt and "=== total ===" in txt
    assert "run" in txt and "TOTAL" in txt


def test_accumulate_kind_totals_single_family_txt_omits_empty(tmp_path: Path, monkeypatch) -> None:
    monkeypatch.setattr("gridiron_ai.train.persistence.kind_totals.RUNS_DIR", tmp_path)
    accumulate_kind_totals(
        "scenario_a",
        {
            BUCKET_SCENARIOS: {"run": 2},
            BUCKET_GAMES: {},
            BUCKET_TOTAL: {"run": 2},
        },
    )
    txt = (tmp_path / "scenario_a" / "kind_totals.txt").read_text(encoding="utf-8")
    assert "=== scenarios ===" not in txt
    assert "=== games ===" not in txt
    assert "=== total ===" not in txt
    assert "run" in txt and "TOTAL" in txt


def test_accumulate_kind_totals_legacy_flat(tmp_path: Path, monkeypatch) -> None:
    monkeypatch.setattr("gridiron_ai.train.persistence.kind_totals.RUNS_DIR", tmp_path)
    lifetime = accumulate_kind_totals("scenario_a", {"run": 2, "block": 1})
    assert lifetime[BUCKET_TOTAL]["run"] == 2
    assert lifetime[BUCKET_SCENARIOS] == Counter()
    assert lifetime[BUCKET_GAMES] == Counter()
    txt = (tmp_path / "scenario_a" / "kind_totals.txt").read_text(encoding="utf-8")
    assert "=== total ===" not in txt
    assert "=== scenarios ===" not in txt
    assert "run" in txt and "block" in txt


def test_load_kind_breakdown_legacy_counts_json(tmp_path: Path, monkeypatch) -> None:
    monkeypatch.setattr("gridiron_ai.train.persistence.kind_totals.RUNS_DIR", tmp_path)
    root = tmp_path / "scenario_a"
    root.mkdir(parents=True)
    (root / "kind_totals.json").write_text(
        '{"counts": {"run": 5, "block": 2}}\n',
        encoding="utf-8",
    )
    loaded = load_kind_breakdown("scenario_a")
    assert loaded[BUCKET_TOTAL] == Counter({"run": 5, "block": 2})
    assert loaded[BUCKET_SCENARIOS] == Counter()
    assert loaded[BUCKET_GAMES] == Counter()
    # Next accumulate rewrites the new shape without dropping the legacy total.
    updated = accumulate_kind_totals(
        "scenario_a",
        {BUCKET_GAMES: {"throw": 1}, BUCKET_SCENARIOS: {}, BUCKET_TOTAL: {"throw": 1}},
    )
    assert updated[BUCKET_TOTAL]["run"] == 5 and updated[BUCKET_TOTAL]["throw"] == 1


def test_format_metrics_line_winrate_delta_vs_prior() -> None:
    stats = aggregate_episodes(
        [{"kind_count": {"run": 1}, "result_kind": "FULL", "result_winner_rel": "THEM"}]
    )
    stats["opening_expected_p_best_mean"] = 0.006
    stats["opening_expected_rank_best_mean"] = 17.5
    stats["opening_expected_legal_count_mean"] = 200
    stats["opening_expected_n_preferred_mean"] = 1
    stats["opening_expected_logit_gap_mean"] = 0.20
    stats["win_by_4_rate"] = 0.0
    prior = {
        "winrate": 0.2,
        "opening_expected_p_best_mean": 0.05,
        "opening_expected_rank_best_mean": 10.0,
        "opening_expected_legal_count_mean": 180,
        "opening_expected_n_preferred_mean": 1,
        "opening_expected_logit_gap_mean": 0.05,
    }
    expected_bit = "expected: 10.0→17.5 (n=1/200) p=0.050→0.006 logit_gap=0.05→0.20"
    line = format_metrics_line("Eval [baseline] vs-x", stats, prior=prior)
    assert "winrate=0.200→0.000" in line
    assert expected_bit in line
    headline = format_scenario_eval_headline(
        short_name="loose_ball_run",
        difficulty=1,
        stats={**stats, "scenario_difficulty": 1, "episodes": 10, "wins": 0, "losses": 10, "draws": 0},
        prior=prior,
    )
    assert headline.startswith("loose_ball_run  d1  @d1 drill_rate=20%→0%")
    assert "W0/L10/D0 (10 ep)" in headline
    assert expected_bit in headline
    promoted = format_scenario_eval_headline(
        short_name="strip_and_score",
        difficulty=1,
        stats={**stats, "scenario_difficulty": 0, "episodes": 100, "wins": 100, "losses": 0, "draws": 0},
        eval_difficulty=0,
    )
    assert promoted.startswith("strip_and_score  d1↑  @d0 ")
    demoted = format_scenario_eval_headline(
        short_name="marked_run",
        difficulty=4,
        stats={**stats, "scenario_difficulty": 5, "episodes": 10, "wins": 5, "losses": 5, "draws": 0},
        eval_difficulty=5,
    )
    assert demoted.startswith("marked_run  d4↓  @d5 ")
    trail = format_scenario_eval_headline(
        short_name="marked_run",
        difficulty=0,
        stats={**stats, "scenario_difficulty": 0, "episodes": 50, "wins": 14, "losses": 36, "draws": 0, "winrate": 0.28},
        winrate_history=[0.40, 0.34, 0.30, 0.28],
    )
    assert "drill_rate=40%→34%→30%→28%" in trail
    tagged = format_scenario_eval_headline(
        short_name="loose_ball_run",
        difficulty=0,
        stats={**stats, "scenario_difficulty": 0, "episodes": 100, "wins": 38, "losses": 62, "draws": 0, "winrate": 0.38},
        winrate_trail=[(0.61, "before"), (0.06, "after"), (0.65, "before"), (0.38, "after")],
    )
    assert "drill_rate=61%(b)→6%(a)→65%(b)→38%(a)" in tagged
    kl_line = format_scenario_eval_headline(
        short_name="loose_ball_run",
        difficulty=0,
        stats={
            **stats,
            "scenario_difficulty": 0,
            "episodes": 100,
            "wins": 10,
            "losses": 90,
            "draws": 0,
            "approx_kl": 5e-5,
        },
        prior={"approx_kl": 1.2e-3, "winrate": 0.08},
    )
    assert "approx_kl=0.00120→0.00005" in kl_line
    extras = format_metrics_extras_line(stats)
    assert "score=" in extras
    assert "kinds[" in extras
    assert "winrate=" not in extras
    assert "expected:" not in extras
    success = format_scenario_success_line(stats, prior=prior)
    assert success.startswith("  scenario success: drill_rate=0.200→0.000")
    assert expected_bit in success
    learn = format_scenario_learn_line(
        scenario="TD_RUN",
        difficulty=1,
        after=stats,
        before=prior,
    )
    assert "scenario learn: TD_RUN d1" in learn
    assert "drill_rate 0.200→0.000 (Δ=-0.200)" in learn
    assert expected_bit in learn
    assert "before=" not in learn
