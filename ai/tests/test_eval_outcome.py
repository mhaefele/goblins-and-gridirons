"""Tests for eval game-line outcome labels."""

from __future__ import annotations

from gridiron_ai.debug.eval_outcome import format_eval_outcome


def test_format_eval_outcome_submit_error() -> None:
    assert format_eval_outcome({"submit_error": True}) == "ERROR"
    assert format_eval_outcome({"submit_error": True, "result_winner_rel": "US"}) == "ERROR"


def test_format_eval_outcome_winner_draw_open() -> None:
    assert format_eval_outcome({"result_winner_rel": "THEM"}) == "THEM"
    assert format_eval_outcome({"result_kind": "FULL"}) == "DRAW"
    assert format_eval_outcome({}) == "OPEN"
    assert format_eval_outcome(None) == "OPEN"


def test_format_eval_outcome_training_drill_reason() -> None:
    assert format_eval_outcome({"training_outcome": "US", "result_winner_rel": "US"}) == "US(pass)"
    assert format_eval_outcome({"training_outcome": "THEM", "result_winner_rel": "THEM"}) == "THEM(closed)"
    assert format_eval_outcome({"training_outcome": "DISTRACTED"}) == "DISTRACTED"
    assert format_eval_outcome({"training_outcome": "UNGRADED"}) == "UNGRADED"
