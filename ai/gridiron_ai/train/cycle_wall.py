"""Wall-clock mix buckets for the train/eval cycle log.

Owner: persist + summarize *where time went* this cycle (scenario train vs
heuristic/lookahead/onnx train vs the matching evals). Amounts/cadence stay in
``train_mix``; the cycle driver records seconds into these columns.

Track the closed bucket set on every cycle (0 when skipped). Summarize collapses
to a percent mix; ``other`` is residual vs total ``wall_s`` (load, checkpoint,
probes outside segments, …).
"""

from __future__ import annotations

from pathlib import Path

# Closed set → cycle-TSV ``wall_<bucket>_s`` columns (always written).
WALL_BUCKETS: tuple[str, ...] = (
    "train_scenario",
    "train_heuristic",
    "train_lookahead",
    "train_onnx",
    "eval_scenario",
    "eval_heuristic",
    "eval_lookahead",
    "eval_onnx",
)

_WALL_COLUMN_PREFIX = "wall_"
_WALL_COLUMN_SUFFIX = "_s"


def wall_column(bucket: str) -> str:
    return f"{_WALL_COLUMN_PREFIX}{bucket}{_WALL_COLUMN_SUFFIX}"


def seed_wall_fields() -> dict[str, str]:
    """Zeroed columns so every cycle row carries a stable header set."""
    return {wall_column(bucket): "0.000" for bucket in WALL_BUCKETS}


def job_key_bucket(job_key: str) -> str | None:
    """Map cycle job keys (``train_heuristic``, ``train_onnx_general``, …) → bucket."""
    if job_key.startswith("train_onnx"):
        return "train_onnx"
    if job_key.startswith("eval_onnx"):
        return "eval_onnx"
    if job_key in WALL_BUCKETS:
        return job_key
    return None


def add_wall(row: dict[str, object], bucket: str, seconds: float) -> None:
    if bucket not in WALL_BUCKETS:
        raise KeyError(f"unknown wall bucket: {bucket}")
    if seconds <= 0:
        return
    col = wall_column(bucket)
    prev = float(row.get(col, 0) or 0)
    row[col] = f"{prev + float(seconds):.3f}"


def add_wall_from_stats(row: dict[str, object], bucket: str, stats: dict[str, object]) -> None:
    wall = stats.get("wall_s")
    if wall is None:
        return
    add_wall(row, bucket, float(wall))


def is_wall_bucket_column(name: str) -> bool:
    return name.startswith(_WALL_COLUMN_PREFIX) and name.endswith(_WALL_COLUMN_SUFFIX) and name != "wall_s"


def merge_segment_row(dst: dict[str, object], src: dict[str, object]) -> None:
    """Fold a segment dict into the cycle row: wall buckets add; other keys overwrite."""
    for key, value in src.items():
        if is_wall_bucket_column(key):
            bucket = key[len(_WALL_COLUMN_PREFIX) : -len(_WALL_COLUMN_SUFFIX)]
            if bucket in WALL_BUCKETS:
                add_wall(dst, bucket, float(value or 0))
            continue
        dst[key] = value


def walls_from_row(row: dict[str, object]) -> dict[str, float]:
    out: dict[str, float] = {bucket: 0.0 for bucket in WALL_BUCKETS}
    for bucket in WALL_BUCKETS:
        raw = row.get(wall_column(bucket), "")
        if raw == "" or raw is None:
            continue
        out[bucket] = float(raw)
    return out


def format_mix_line(
    seconds: dict[str, float],
    *,
    total_s: float | None = None,
) -> str:
    """One stdout / summarize line: non-zero buckets as % of total (+ residual other)."""
    tracked = sum(max(0.0, seconds.get(bucket, 0.0)) for bucket in WALL_BUCKETS)
    total = float(total_s) if total_s is not None else tracked
    if total <= 0:
        return "mix wall: (no time)"
    bits: list[str] = []
    for bucket in WALL_BUCKETS:
        dt = max(0.0, seconds.get(bucket, 0.0))
        if dt <= 0:
            continue
        bits.append(f"{bucket} {100.0 * dt / total:.0f}% ({_fmt_wall(dt)})")
    other = total - tracked
    if other > 0.5:
        bits.append(f"other {100.0 * other / total:.0f}% ({_fmt_wall(other)})")
    if not bits:
        return "mix wall: (no tracked segments)"
    return "mix wall: " + " | ".join(bits)


def sum_cycle_log_walls(path: Path) -> tuple[dict[str, float], float, int]:
    """Sum ``wall_*_s`` + ``wall_s`` across the cycle TSV.

    Returns ``(bucket_seconds, total_wall_s, n_data_rows)``. Missing columns → 0.
    """
    totals = {bucket: 0.0 for bucket in WALL_BUCKETS}
    total_wall = 0.0
    n_rows = 0
    if not path.is_file() or path.stat().st_size == 0:
        return totals, total_wall, n_rows
    with path.open(encoding="utf-8") as f:
        header_line = f.readline()
        if not header_line:
            return totals, total_wall, n_rows
        columns = header_line.rstrip("\n").split("\t")
        index = {name: i for i, name in enumerate(columns)}
        wall_idx = index.get("wall_s")
        bucket_idx = {
            bucket: index[wall_column(bucket)]
            for bucket in WALL_BUCKETS
            if wall_column(bucket) in index
        }
        for line in f:
            if not line.strip():
                continue
            cells = line.rstrip("\n").split("\t")
            n_rows += 1
            if wall_idx is not None and wall_idx < len(cells) and cells[wall_idx]:
                total_wall += float(cells[wall_idx])
            for bucket, idx in bucket_idx.items():
                if idx < len(cells) and cells[idx]:
                    totals[bucket] += float(cells[idx])
    return totals, total_wall, n_rows


def _fmt_wall(seconds: float) -> str:
    if seconds < 0.05:
        return f"{seconds * 1000:.0f}ms"
    if seconds < 60:
        return f"{seconds:.1f}s"
    minutes = int(seconds // 60)
    return f"{minutes}m {seconds % 60:.0f}s"
