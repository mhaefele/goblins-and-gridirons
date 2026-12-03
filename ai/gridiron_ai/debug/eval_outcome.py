"""Eval game-line outcome labels from episode summaries."""

from __future__ import annotations

from typing import Any


def format_eval_outcome(summary: dict[str, Any] | None) -> str:
    """US/THEM/DISTRACTED/UNGRADED/DRAW/ERROR/OPEN from a bb_episode-style summary.

    When ``training_outcome`` is present (scenario coach-window grade), annotate the
    drill reason: ``US(pass)``, ``THEM(closed)``, ``DISTRACTED``, ``UNGRADED``.
    Full-game winners stay bare ``US`` / ``THEM``.
    """
    if summary is None:
        return "OPEN"
    if summary.get("submit_error"):
        return "ERROR"
    training = summary.get("training_outcome")
    if training is not None:
        label = str(training)
        if label == "US":
            return "US(pass)"
        if label == "THEM":
            return "THEM(closed)"
        if label == "DISTRACTED":
            return "DISTRACTED"
        if label == "UNGRADED":
            return "UNGRADED"
    winner = summary.get("result_winner_rel")
    if winner:
        return str(winner)
    if summary.get("result_kind"):
        return "DRAW"
    return "OPEN"
