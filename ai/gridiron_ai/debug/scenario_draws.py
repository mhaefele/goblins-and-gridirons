"""Mine ``scenario_draws.log`` for claim-drill failure patterns.

Owner: throwaway ops digest for ``summarize_models`` / ``./summary.sh``.
Not part of the learning contract — see ``ai/OWNERSHIP.md``.
"""

from __future__ import annotations

from collections import Counter, defaultdict
from pathlib import Path
from typing import Sequence

from gridiron_ai.debug.eval_debug import off_lesson_claim_titles
from gridiron_ai.train.paths import SCENARIO_DRAWS_LOG_PATH

# Default tail when summarizing — keeps IO bounded on multi‑GB logs.
_DEFAULT_TAIL_MB = 3.0
_DEFAULT_LAST_N = 40
_DEFAULT_SAMPLE_BAD = 2


def parse_claimed_labels(line: str) -> list[str]:
    """Split ``claimed=`` payloads. Titles contain spaces (``All Hands!``) so whitespace-split is wrong."""
    if not line:
        return []
    labels: list[str] = []
    buf: list[str] = []
    for tok in line.split():
        buf.append(tok)
        joined = " ".join(buf)
        if "!" not in joined:
            continue
        if "(" in joined:
            if joined.count("(") == joined.count(")"):
                labels.append(joined)
                buf = []
        elif "@" in joined:
            labels.append(joined)
            buf = []
    if buf:
        labels.append(" ".join(buf))
    return labels


def _parse_eval_blocks(text: str) -> list[tuple[dict[str, str], str]]:
    out: list[tuple[dict[str, str], str]] = []
    for raw in text.split("=== "):
        raw = raw.strip()
        if not raw:
            continue
        head, _, body = raw.partition("\n")
        parts: dict[str, str] = {}
        for tok in head.split():
            if "=" in tok:
                k, v = tok.split("=", 1)
                parts[k] = v
        if parts.get("mode") != "EVAL":
            continue
        out.append((parts, body))
    return out


def _field(body: str, prefix: str) -> str:
    for line in body.splitlines():
        line = line.strip()
        if line.startswith(prefix):
            return line[len(prefix) :]
    return ""


def load_recent_eval_draws(
    *,
    log_path: Path | None = None,
    tail_mb: float = _DEFAULT_TAIL_MB,
) -> list[tuple[dict[str, str], str]]:
    """EVAL blocks from the last ``tail_mb`` of ``scenario_draws.log`` (empty if missing)."""
    path = log_path if log_path is not None else SCENARIO_DRAWS_LOG_PATH
    if not path.is_file():
        return []
    nbytes = max(1, int(tail_mb * 1024 * 1024))
    data = path.read_bytes()
    text = (
        data[-nbytes:].decode("utf-8", errors="replace")
        if len(data) > nbytes
        else data.decode("utf-8", errors="replace")
    )
    return _parse_eval_blocks(text)


def format_imperfect_draws_section(
    imperfect: Sequence[tuple[str, str, int]],
    *,
    log_path: Path | None = None,
    tail_mb: float = _DEFAULT_TAIL_MB,
    last_n: int = _DEFAULT_LAST_N,
    sample_bad: int = _DEFAULT_SAMPLE_BAD,
) -> str | None:
    """Compact digest for imperfect drills (scenario, short_name, difficulty).

    One line per drill with outcome counts, off-lesson claim titles, and a couple
    of non-US ``turn1=`` samples from the recent EVAL tail.
    """
    if not imperfect:
        return None
    focus = {name for name, _, _ in imperfect}
    short_by = {name: short for name, short, _ in imperfect}
    level_by = {name: level for name, _, level in imperfect}
    by: dict[str, list[tuple[str, str, str, list[str]]]] = defaultdict(list)
    for parts, body in load_recent_eval_draws(log_path=log_path, tail_mb=tail_mb):
        sc = parts.get("scenario")
        if sc not in focus:
            continue
        claimed = parse_claimed_labels(_field(body, "claimed="))
        off = off_lesson_claim_titles(sc or "", claimed)
        by[sc].append(
            (
                parts.get("d", "?"),
                parts.get("outcome", "?"),
                _field(body, "turn1=")[:100],
                off,
            )
        )

    lines = [
        "scenario draws (recent EVAL tail; imperfect drills @ current d):",
    ]
    found = False
    name_width = max((len(short) for short in short_by.values()), default=0)
    for name, short, _level in imperfect:
        rows = by.get(name) or []
        if not rows:
            continue
        sample = rows[-last_n :]
        # Prefer rows at the current curriculum d when present.
        at_d = [r for r in sample if r[0] == str(level_by[name])]
        use = at_d if at_d else sample
        outcomes = Counter(o for _, o, _, _ in use)
        if not outcomes:
            continue
        found = True
        off_hits = Counter(t for *_, off in use for t in off)
        oc = " ".join(f"{k}={v}" for k, v in sorted(outcomes.items(), key=lambda kv: (-kv[1], kv[0])))
        off_bit = ""
        if off_hits:
            top = ", ".join(f"{t}×{n}" for t, n in off_hits.most_common(3))
            off_bit = f"  off={top}"
        bad = [r for r in use if r[1] not in ("US", "PASS")]
        samples = " | ".join(t for *_, t, _ in bad[:sample_bad] if t)
        sample_bit = f"  e.g. {samples}" if samples else ""
        lines.append(
            f"  {short:<{name_width}}  d{level_by[name]}  {oc}{off_bit}{sample_bit}"
        )
    if not found:
        return None
    return "\n".join(lines)
