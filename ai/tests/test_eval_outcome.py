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
    assert format_eval_outcome({"training_outcome": "DRAW", "training_terminal": "LEFT_PATH"}) == "LEFT_PATH"
    assert format_eval_outcome({"training_outcome": "DRAW", "training_terminal": "UNGRADED"}) == "UNGRADED"
    assert (
        format_eval_outcome(
            {
                "training_outcome": "THEM",
                "training_terminal": "CLOSED",
                "training_outcome_why": "Expected 2 points but only got 0",
            }
        )
        == "THEM(Expected 2 points but only got 0)"
    )
    assert (
        format_eval_outcome(
            {
                "training_outcome": "DRAW",
                "training_terminal": "LEFT_PATH",
                "training_outcome_why": "did not claim Star Turn!",
            }
        )
        == "LEFT_PATH(did not claim Star Turn!)"
    )
    assert (
        format_eval_outcome(
            {
                "training_outcome": "DRAW",
                "training_terminal": "UNGRADED",
                "training_outcome_why": "BlindSpot exposure — no score oracle",
            }
        )
        == "UNGRADED(BlindSpot exposure — no score oracle)"
    )
