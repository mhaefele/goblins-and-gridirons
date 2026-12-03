"""Elapsed-time mix buckets for the train/eval cycle log.

Owner: persist + summarize *where time went* this cycle (scenario train vs
heuristic/lookahead/onnx train vs the matching evals). Amounts/cadence stay in
``train_mix``; the cycle driver records seconds into these columns.

Track the closed bucket set on every cycle (0 when skipped). Summarize collapses
to a percent mix; ``other`` is residual vs total ``time_s`` (load, checkpoint,
probes outside segments, …).

**Why a sidecar TSV:** ``train_eval_cycles.tsv`` freezes its header on first write
and grows dynamic per-drill columns later — new ``time_*_s`` fields never land in
that header mid-run. ``train_eval_cycle_times.tsv`` is the fixed-schema ledger
summarize / ``summary.sh`` read.
"""

from __future__ import annotations

from pathlib import Path
from typing import Mapping

# Closed set → ``time_<bucket>_s`` columns (always written on the sidecar / cycle row).
TIME_BUCKETS: tuple[str, ...] = (
    "train_scenario",
    "train_heuristic",
    "train_lookahead",
    "train_onnx",
    "eval_scenario",
    "eval_heuristic",
    "eval_lookahead",
    "eval_onnx",
)

_TIME_COLUMN_PREFIX = "time_"
_TIME_COLUMN_SUFFIX = "_s"
_TOTAL_TIME_COLUMN = "time_s"


def time_column(bucket: str) -> str:
    return f"{_TIME_COLUMN_PREFIX}{bucket}{_TIME_COLUMN_SUFFIX}"


def seed_time_fields() -> dict[str, str]:
    """Zeroed columns so every cycle row carries a stable header set."""
    return {time_column(bucket): "0.000" for bucket in TIME_BUCKETS}


def time_log_row(
    *,
    cycle: int,
    phase: str,
    checkpoint_key: str,
    profile: str,
    start_utc: str,
    end_utc: str,
    time_s: float,
    buckets: Mapping[str, float],
) -> dict[str, str]:
    """Fixed-column row for ``CYCLE_TIME_LOG_PATH`` (header never drifts)."""
    row: dict[str, str] = {
        "cycle": str(cycle),
        "phase": phase,
        "checkpoint_key": checkpoint_key,
        "profile": profile,
        "start_utc": start_utc,
        "end_utc": end_utc,
        _TOTAL_TIME_COLUMN: f"{float(time_s):.3f}",
    }
    for bucket in TIME_BUCKETS:
        row[time_column(bucket)] = f"{float(buckets.get(bucket, 0.0)):.3f}"
    return row


def job_key_bucket(job_key: str) -> str | None:
    """Map cycle job keys (``train_heuristic``, ``train_onnx_general``, …) → bucket."""
    if job_key.startswith("train_onnx"):
        return "train_onnx"
    if job_key.startswith("eval_onnx"):
        return "eval_onnx"
    if job_key in TIME_BUCKETS:
        return job_key
    return None


def add_time(row: dict[str, object], bucket: str, seconds: float) -> None:
    if bucket not in TIME_BUCKETS:
        raise KeyError(f"unknown time bucket: {bucket}")
    if seconds <= 0:
        return
    col = time_column(bucket)
    prev = float(row.get(col, 0) or 0)
    row[col] = f"{prev + float(seconds):.3f}"


def add_time_from_stats(row: dict[str, object], bucket: str, stats: dict[str, object]) -> None:
    elapsed = stats.get("elapsed_s")
    if elapsed is None:
        return
    add_time(row, bucket, float(elapsed))


def is_time_bucket_column(name: str) -> bool:
    return (
        name.startswith(_TIME_COLUMN_PREFIX)
        and name.endswith(_TIME_COLUMN_SUFFIX)
        and name != _TOTAL_TIME_COLUMN
    )


def merge_segment_row(dst: dict[str, object], src: dict[str, object]) -> None:
    """Fold a segment dict into the cycle row: time buckets add; other keys overwrite."""
    for key, value in src.items():
        if is_time_bucket_column(key):
            bucket = key[len(_TIME_COLUMN_PREFIX) : -len(_TIME_COLUMN_SUFFIX)]
            if bucket in TIME_BUCKETS:
                add_time(dst, bucket, float(value or 0))
            continue
        dst[key] = value


def times_from_row(row: dict[str, object]) -> dict[str, float]:
    out: dict[str, float] = {bucket: 0.0 for bucket in TIME_BUCKETS}
    for bucket in TIME_BUCKETS:
        raw = row.get(time_column(bucket), "")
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
    tracked = sum(max(0.0, seconds.get(bucket, 0.0)) for bucket in TIME_BUCKETS)
    total = float(total_s) if total_s is not None else tracked
    if total <= 0:
        return "time mix: (no time)"
    bits: list[str] = []
    for bucket in TIME_BUCKETS:
        dt = max(0.0, seconds.get(bucket, 0.0))
        if dt <= 0:
            continue
        bits.append(f"{bucket} {100.0 * dt / total:.0f}% ({_fmt_duration(dt)})")
    other = total - tracked
    if other > 0.5:
        bits.append(f"other {100.0 * other / total:.0f}% ({_fmt_duration(other)})")
    if not bits:
        return "time mix: (no tracked segments)"
    return "time mix: " + " | ".join(bits)


def last_cycle_log_times(path: Path) -> tuple[dict[str, float], float] | None:
    """Read the last data row's ``time_*_s`` + ``time_s``.

    Returns ``(bucket_seconds, total_time_s)``, or ``None`` when the file is empty /
    missing. Missing columns → 0.
    """
    if not path.is_file() or path.stat().st_size == 0:
        return None
    with path.open(encoding="utf-8") as f:
        header_line = f.readline()
        if not header_line:
            return None
        columns = header_line.rstrip("\n").split("\t")
        index = {name: i for i, name in enumerate(columns)}
        total_idx = index.get(_TOTAL_TIME_COLUMN)
        bucket_idx = {
            bucket: index[time_column(bucket)]
            for bucket in TIME_BUCKETS
            if time_column(bucket) in index
        }
        last: list[str] | None = None
        for line in f:
            if line.strip():
                last = line.rstrip("\n").split("\t")
    if last is None:
        return None
    buckets = {bucket: 0.0 for bucket in TIME_BUCKETS}
    total_time = 0.0
    if total_idx is not None and total_idx < len(last) and last[total_idx]:
        total_time = float(last[total_idx])
    for bucket, idx in bucket_idx.items():
        if idx < len(last) and last[idx]:
            buckets[bucket] = float(last[idx])
    return buckets, total_time


def _fmt_duration(seconds: float) -> str:
    if seconds < 0.05:
        return f"{seconds * 1000:.0f}ms"
    if seconds < 60:
        return f"{seconds:.1f}s"
    minutes = int(seconds // 60)
    return f"{minutes}m {seconds % 60:.0f}s"
