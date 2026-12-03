"""Eval game-line outcome labels from episode summaries."""

from __future__ import annotations

from typing import Any


def format_eval_outcome(summary: dict[str, Any] | None) -> str:
    """US/THEM/terminal/DRAW/ERROR/OPEN from a bb_episode-style summary.

    Win/loss keep ``US`` / ``THEM`` (with why when set). Draws prefer
    ``training_terminal`` (LEFT_PATH / PATH_EMPTY / UNGRADED / …) so the dump names
    the reason, not a catch-all. Full-game winners stay bare ``US`` / ``THEM``.
    """
    if summary is None:
        return "OPEN"
    if summary.get("submit_error"):
        return "ERROR"
    training = summary.get("training_outcome")
    if training is not None:
        label = str(training)
        why = summary.get("training_outcome_why")
        terminal = summary.get("training_terminal")
        if label == "US":
            return f"US({why})" if why else "US(pass)"
        if label == "THEM":
            return f"THEM({why})" if why else "THEM(closed)"
        # DRAW (and legacy DISTRACTED / UNGRADED outcome strings) — name the terminal.
        dump_label = str(terminal) if terminal else label
        if why:
            return f"{dump_label}({why})"
        return dump_label
    winner = summary.get("result_winner_rel")
    if winner:
        return str(winner)
    if summary.get("result_kind"):
        return "DRAW"
    return "OPEN"
