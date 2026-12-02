from pathlib import Path

from gridiron_ai.train.cycle_wall import (
    WALL_BUCKETS,
    add_wall,
    add_wall_from_stats,
    format_mix_line,
    job_key_bucket,
    merge_segment_row,
    seed_wall_fields,
    sum_cycle_log_walls,
    wall_column,
    walls_from_row,
)


def test_job_key_bucket_maps_onnx_and_plain() -> None:
    assert job_key_bucket("train_heuristic") == "train_heuristic"
    assert job_key_bucket("eval_lookahead") == "eval_lookahead"
    assert job_key_bucket("train_onnx_general") == "train_onnx"
    assert job_key_bucket("eval_onnx_defense") == "eval_onnx"
    assert job_key_bucket("train_scenario_td_run") is None


def test_add_wall_and_merge_accumulate() -> None:
    row = seed_wall_fields()
    add_wall(row, "train_scenario", 10.0)
    add_wall_from_stats(row, "eval_scenario", {"wall_s": 2.5})
    segment = {wall_column("train_scenario"): "5.000", "eval_scenario_td_run_winrate": "0.5"}
    merge_segment_row(row, segment)
    assert row[wall_column("train_scenario")] == "15.000"
    assert row[wall_column("eval_scenario")] == "2.500"
    assert row["eval_scenario_td_run_winrate"] == "0.5"
    assert walls_from_row(row)["train_scenario"] == 15.0


def test_format_mix_line_percents_and_other() -> None:
    seconds = {bucket: 0.0 for bucket in WALL_BUCKETS}
    seconds["train_scenario"] = 60.0
    seconds["train_lookahead"] = 30.0
    line = format_mix_line(seconds, total_s=100.0)
    assert "train_scenario 60%" in line
    assert "train_lookahead 30%" in line
    assert "other 10%" in line


def test_sum_cycle_log_walls(tmp_path: Path) -> None:
    path = tmp_path / "train_eval_cycles.tsv"
    cols = [
        "cycle",
        "wall_s",
        wall_column("train_scenario"),
        wall_column("train_heuristic"),
        wall_column("eval_lookahead"),
    ]
    rows = [
        ["1", "100.0", "40.0", "10.0", "5.0"],
        ["2", "50.0", "20.0", "0.0", "0.0"],
    ]
    path.write_text(
        "\t".join(cols)
        + "\n"
        + "\n".join("\t".join(cells) for cells in rows)
        + "\n",
        encoding="utf-8",
    )
    buckets, total_wall, n_rows = sum_cycle_log_walls(path)
    assert n_rows == 2
    assert total_wall == 150.0
    assert buckets["train_scenario"] == 60.0
    assert buckets["train_heuristic"] == 10.0
    assert buckets["eval_lookahead"] == 5.0
    assert buckets["train_onnx"] == 0.0
