from pathlib import Path

from gridiron_ai.train.cycle_time import (
    TIME_BUCKETS,
    add_time,
    add_time_from_stats,
    format_mix_line,
    job_key_bucket,
    last_cycle_log_times,
    merge_segment_row,
    seed_time_fields,
    time_column,
    time_log_row,
    times_from_row,
)


def test_job_key_bucket_maps_onnx_and_plain() -> None:
    assert job_key_bucket("train_heuristic") == "train_heuristic"
    assert job_key_bucket("eval_lookahead") == "eval_lookahead"
    assert job_key_bucket("train_onnx_general") == "train_onnx"
    assert job_key_bucket("eval_onnx_defense") == "eval_onnx"
    assert job_key_bucket("train_scenario_td_run") is None


def test_add_time_and_merge_accumulate() -> None:
    row = seed_time_fields()
    add_time(row, "train_scenario", 10.0)
    add_time_from_stats(row, "eval_scenario", {"elapsed_s": 2.5})
    segment = {time_column("train_scenario"): "5.000", "eval_scenario_td_run_winrate": "0.5"}
    merge_segment_row(row, segment)
    assert row[time_column("train_scenario")] == "15.000"
    assert row[time_column("eval_scenario")] == "2.500"
    assert row["eval_scenario_td_run_winrate"] == "0.5"
    assert times_from_row(row)["train_scenario"] == 15.0


def test_format_mix_line_percents_and_other() -> None:
    seconds = {bucket: 0.0 for bucket in TIME_BUCKETS}
    seconds["train_scenario"] = 60.0
    seconds["train_lookahead"] = 30.0
    line = format_mix_line(seconds, total_s=100.0)
    assert "train_scenario 60%" in line
    assert "train_lookahead 30%" in line
    assert "other 10%" in line
    assert line.startswith("time mix:")


def test_time_log_row_fixed_columns() -> None:
    row = time_log_row(
        cycle=3,
        phase="scenario_a",
        checkpoint_key="scenario_a",
        profile="baseline",
        start_utc="2026-01-01T00:00:00Z",
        end_utc="2026-01-01T00:01:00Z",
        time_s=90.0,
        buckets={"train_scenario": 60.0, "eval_scenario": 20.0},
    )
    assert list(row)[:7] == [
        "cycle",
        "phase",
        "checkpoint_key",
        "profile",
        "start_utc",
        "end_utc",
        "time_s",
    ]
    assert [k for k in row if k.startswith("time_") and k != "time_s"] == [
        time_column(b) for b in TIME_BUCKETS
    ]
    assert row[time_column("train_scenario")] == "60.000"
    assert row[time_column("train_heuristic")] == "0.000"


def test_last_cycle_log_times(tmp_path: Path) -> None:
    path = tmp_path / "train_eval_cycle_times.tsv"
    row1 = time_log_row(
        cycle=1,
        phase="scenario_a",
        checkpoint_key="scenario_a",
        profile="baseline",
        start_utc="a",
        end_utc="b",
        time_s=100.0,
        buckets={"train_scenario": 40.0, "train_heuristic": 10.0, "eval_lookahead": 5.0},
    )
    row2 = time_log_row(
        cycle=2,
        phase="scenario_a",
        checkpoint_key="scenario_a",
        profile="baseline",
        start_utc="c",
        end_utc="d",
        time_s=50.0,
        buckets={"train_scenario": 20.0, "train_lookahead": 15.0},
    )
    cols = list(row1)
    path.write_text(
        "\t".join(cols)
        + "\n"
        + "\t".join(row1[c] for c in cols)
        + "\n"
        + "\t".join(row2[c] for c in cols)
        + "\n",
        encoding="utf-8",
    )
    parsed = last_cycle_log_times(path)
    assert parsed is not None
    buckets, total_time = parsed
    assert total_time == 50.0
    assert buckets["train_scenario"] == 20.0
    assert buckets["train_lookahead"] == 15.0
    assert buckets["train_heuristic"] == 0.0
    assert last_cycle_log_times(tmp_path / "missing.tsv") is None
