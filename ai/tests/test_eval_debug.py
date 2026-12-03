"""Tests for scenario-eval action label formatting."""

from __future__ import annotations

from gridiron_ai.model.constants import PLAY_HEIGHT
from gridiron_ai.debug.eval_debug import (
    ScenarioEvalDebug,
    _format_expected_moves,
    apply_post_replace_expected_line,
    format_available_challenge_cards,
)


def _rewards(*, players: list[dict], ball: dict | None = None) -> dict:
    return {"players": players, "ballCoordinate": ball}


def test_format_available_challenge_cards() -> None:
    assert format_available_challenge_cards({"players": []}) is None  # type: ignore[arg-type]
    assert (
        format_available_challenge_cards(
            {
                "activeChallenges": [
                    {"challengeTitle": "Grab It!", "points": 1},
                    {"challengeTitle": None, "points": None},
                    {"challengeTitle": "Send Them Off!", "points": 3},
                ]
            }  # type: ignore[arg-type]
        )
        == '"Grab It!"(+1), —, "Send Them Off!"(+3)'
    )


def test_format_action_joins_actor_via_player_id() -> None:
    choice = {
        "kind": "throw",
        "playerId": "h0",
        "targetCoordinate": {"x": 4, "y": 14},
    }
    rewards = _rewards(
        players=[
            {
                "playerId": "h0",
                "playerIndex": 1,
                "teamRel": "US",
                "coordinate": {"x": 1, "y": 13},
            }
        ]
    )
    assert ScenarioEvalDebug.format_action(choice, rewards=rewards) == "throw(1,13->4,14)"


def test_format_action_throw_annotates_ball_when_off_destination() -> None:
    choice = {
        "kind": "throw",
        "playerId": "h0",
        "targetCoordinate": {"x": 7, "y": 15},
    }
    before = _rewards(
        players=[
            {
                "playerId": "h0",
                "playerIndex": 1,
                "teamRel": "US",
                "coordinate": {"x": 1, "y": 10},
            }
        ],
        ball={"x": 1, "y": 10},
    )
    after_miss = _rewards(players=before["players"], ball={"x": 2, "y": 14})
    after_catch = _rewards(players=before["players"], ball={"x": 7, "y": 15})
    assert (
        ScenarioEvalDebug.format_action(choice, rewards=before, rewards_after=after_miss)
        == "throw(1,10->7,15)(ball->2,14)"
    )
    assert (
        ScenarioEvalDebug.format_action(choice, rewards=before, rewards_after=after_catch)
        == "throw(1,10->7,15)"
    )


def test_format_action_marks_expected_scored_and_card_suffixes() -> None:
    choice = {"kind": "run"}
    assert ScenarioEvalDebug.format_action(choice, expected_move=True) == "run*"
    assert ScenarioEvalDebug.format_action(choice, scored_touchdown=True) == "run!"
    assert ScenarioEvalDebug.format_action(choice, acquired_card=True) == "run+"
    assert ScenarioEvalDebug.format_action(choice, expected_move=True, scored_touchdown=True) == "run*!"
    assert ScenarioEvalDebug.format_action(choice, expected_move=True, acquired_card=True) == "run*+"


def test_format_expected_moves_shown_for_one_or_two_flags() -> None:
    rewards = _rewards(
        players=[
            {
                "playerId": "h0",
                "playerIndex": 1,
                "teamRel": "US",
                "coordinate": {"x": 2, "y": 3},
            }
        ]
    )
    run = {
        "action": {"kind": "run", "playerId": "h0", "targetCoordinate": {"x": 2, "y": PLAY_HEIGHT}},
        "softMaskLegal": False,
        "passingLegal": True,
    }
    block = {
        "action": {"kind": "block", "playerId": "h0", "targetCoordinate": {"x": 3, "y": 3}},
        "softMaskLegal": False,
        "passingLegal": True,
    }

    one = _format_expected_moves(
        rewards=rewards, legal_row_meta=[run, block], passing_legal=[True, False]
    )
    assert one == (1, ["run(2,3->2,15)"])

    two = _format_expected_moves(
        rewards=rewards, legal_row_meta=[run, block], passing_legal=[True, True]
    )
    assert two == (2, ["run(2,3->2,15)", "block(2,3->3,3)"])

    many = _format_expected_moves(
        rewards=rewards, legal_row_meta=[run, block, block], passing_legal=[True, True, True]
    )
    assert many == (3, ["run(2,3->2,15)", "block(2,3->3,3)", "block(2,3->3,3)"])

    none = _format_expected_moves(
        rewards=rewards, legal_row_meta=[run, block], passing_legal=[False, False]
    )
    assert none is None


def test_turn1_log_suffix_includes_expected_moves() -> None:
    suffix = ScenarioEvalDebug.turn1_log_suffix(
        {
            "first_action_legal_count": 12,
            "expected_move_count": 1,
            "expected_moves": ["R(2,3->2,15)"],
            "first_turn_actions": ["R(2,3->3,4)*", "R(2,3->4,4)"],
        }
    )
    assert "expected=R(2,3->2,15)" in suffix
    assert "turn1=R(2,3->3,4)* R(2,3->4,4)" in suffix

    many_suffix = ScenarioEvalDebug.turn1_log_suffix(
        {
            "expected_move_count": 47,
            "expected_moves": ["R(7,2->7,3)", "R(8,3->9,2)", "R(9,1->9,2)"],
        }
    )
    assert "expected=47 R(7,2->7,3) R(8,3->9,2)" in many_suffix
    assert "R(9,1->9,2)" not in many_suffix


def test_turn1_log_suffix_annotates_rank_and_p() -> None:
    suffix = ScenarioEvalDebug.turn1_log_suffix(
        {
            "expected_move_count": 1,
            "expected_moves": ["run(6,13->5,14)"],
            "first_turn_actions": ["run(6,13->10,15)", "reserves(p1)"],
            "first_turn_step_rewards": [0.12, -1.0],
            "opening_move_scores": {
                "chosen": {"rank": 1, "p": 0.42, "logit": 1.5},
                "expected": [{"rank": 52, "p": 0.001, "logit": -2.0}],
            },
        }
    )
    assert "expected=run(6,13->5,14) [rank=52 p=0.001]" in suffix
    assert (
        "turn1 [reward=-0.88]=run(6,13->10,15) [rank=1 p=0.420 pass=0.001 reward=+0.12] "
        "reserves(p1) [reward=-1]"
    ) in suffix


def test_turn1_log_suffix_annotates_each_decision_step() -> None:
    suffix = ScenarioEvalDebug.turn1_log_suffix(
        {
            "first_turn_actions": [
                "replaceChallenge(1)*",
                "run(6,15->6,11)",
                "mark(6,1->6,2)",
            ],
            "first_turn_step_rewards": [0.25, 0.0, 0.0],
            "decision_step_scores": [
                {
                    "index": 0,
                    "kind": "replaceChallenge",
                    "scores": {
                        "chosen": {"rank": 1, "p": 0.079},
                        "expected": [{"rank": 1, "p": 0.079}, {"rank": 2, "p": 0.05}],
                    },
                },
                {
                    "index": 1,
                    "kind": "run",
                    "scores": {
                        "chosen": {"rank": 40, "p": 0.01},
                        "expected": [{"rank": 12, "p": 0.04}],
                    },
                },
                {
                    "index": 2,
                    "kind": "mark",
                    "scores": {
                        "chosen": {"rank": 8, "p": 0.03},
                        "expected": [],
                    },
                },
            ],
        }
    )
    assert (
        "replaceChallenge(1)* [rank=1 p=0.079 pass=0.079 reward=+0.25]" in suffix
    )
    assert "run(6,15->6,11) [rank=40 p=0.010 pass=0.040 reward=+0]" in suffix
    # No pass= when that menu had no passingLegal rows.
    assert "mark(6,1->6,2) [rank=8 p=0.030 reward=+0]" in suffix


def test_on_scenario_start_reads_prior_turn_action_log() -> None:
    debug = ScenarioEvalDebug()
    rewards = {
        "players": [
            {
                "playerId": "h0",
                "playerIndex": 2,
                "teamRel": "US",
                "coordinate": {"x": 10, "y": 7},
            }
        ],
        "ballCoordinate": None,
        "turnActionLog": [{"actorIndex": 2, "verb": "RUN"}],
    }
    debug.on_scenario_start(
        3,
        rewards,  # type: ignore[arg-type]
        policy_seat="HOME",
        first_action_legal_count=10,
    )
    fields = debug.episode_fields()
    assert fields["first_turn_prior_actions"] == ["run(10,7)~"]


def test_turn1_log_suffix_prepends_prior_actions() -> None:
    suffix = ScenarioEvalDebug.turn1_log_suffix(
        {
            "first_turn_prior_actions": ["run(10,7)~"],
            "first_turn_actions": ["block(4,2->3,2)*", "mark(7,8->6,7)*+"],
            "first_turn_step_rewards": [1.0, 3.5],
        }
    )
    assert (
        "turn1 [reward=+4.5]=run(10,7)~ block(4,2->3,2)* [reward=+1] "
        "mark(7,8->6,7)*+ [reward=+3.5]"
    ) in suffix


def test_apply_post_replace_expected_line_retargets_to_follow_up() -> None:
    rewards = _rewards(players=[])
    replace_run = {
        "action": {"id": "r0", "kind": "run", "playerId": "h0", "targetCoordinate": {"x": 3, "y": 14}},
        "catalogIndex": 10,
    }
    summary = {
        "expected_move_count": 2,
        "expected_moves": ["replaceChallenge(1)", "replaceChallenge(2)"],
    }
    decisions = [
        {
            "kind": "replaceChallenge",
            "chosen_row_index": 1,
            "passing_legal": [False, True, True],
            "legal_row_meta": [],
            "rewards": rewards,
        },
        {
            "kind": "run",
            "chosen_row_index": 0,
            "passing_legal": [True, False],
            "legal_row_meta": [replace_run, {"action": {"id": "x", "kind": "block"}, "catalogIndex": 11}],
            "rewards": rewards,
        },
    ]
    step_scores = [
        {"index": 0, "kind": "replaceChallenge", "scores": {"expected": [{"rank": 1, "p": 0.5}]}},
        {
            "index": 1,
            "kind": "run",
            "scores": {"expected": [{"rank": 12, "p": 0.04, "logit": 0.1}]},
        },
    ]
    apply_post_replace_expected_line(summary, decisions=decisions, step_scores=step_scores)
    assert summary["expected_move_count"] == 1
    assert summary["expected_moves"] == ["run(3,14)"]
    assert summary["expected_line_scores"] == [{"rank": 12, "p": 0.04, "logit": 0.1}]

    # Off-path replace keeps opening expected.
    keep = {
        "expected_move_count": 2,
        "expected_moves": ["replaceChallenge(1)", "replaceChallenge(2)"],
    }
    bad = [
        {
            "kind": "replaceChallenge",
            "chosen_row_index": 0,
            "passing_legal": [False, True, True],
            "legal_row_meta": [],
            "rewards": rewards,
        },
        decisions[1],
    ]
    apply_post_replace_expected_line(keep, decisions=bad, step_scores=step_scores)
    assert keep["expected_moves"] == ["replaceChallenge(1)", "replaceChallenge(2)"]
    assert "expected_line_scores" not in keep


def test_turn1_log_suffix_uses_expected_line_scores_when_present() -> None:
    suffix = ScenarioEvalDebug.turn1_log_suffix(
        {
            "expected_move_count": 1,
            "expected_moves": ["run(3,14->3,11)"],
            "expected_line_scores": [{"rank": 7, "p": 0.05}],
            "opening_move_scores": {
                "expected": [{"rank": 99, "p": 0.001}],
            },
        }
    )
    assert "expected=run(3,14->3,11) [rank=7 p=0.050]" in suffix
    assert "rank=99" not in suffix


def test_turn1_log_suffix_orders_expected_by_best_rank() -> None:
    suffix = ScenarioEvalDebug.turn1_log_suffix(
        {
            "expected_move_count": 2,
            "expected_moves": ["run(1,13->6,15)", "run(1,13->4,15)"],
            "opening_move_scores": {
                "expected": [
                    {"rank": 38, "p": 0.007},
                    {"rank": 33, "p": 0.007},
                ],
            },
        }
    )
    assert (
        "expected=run(1,13->4,15) [rank=33 p=0.007] run(1,13->6,15) [rank=38 p=0.007]"
        in suffix
    )

    many = ScenarioEvalDebug.turn1_log_suffix(
        {
            "expected_move_count": 3,
            "expected_moves": [
                "run(1,13->6,15)",
                "run(1,13->4,15)",
                "run(1,13->2,15)",
            ],
            "opening_move_scores": {
                "expected": [
                    {"rank": 38, "p": 0.007},
                    {"rank": 33, "p": 0.007},
                    {"rank": 90, "p": 0.001},
                ],
            },
        }
    )
    assert (
        "expected=3 run(1,13->4,15) [rank=33 p=0.007] run(1,13->6,15) [rank=38 p=0.007]"
        in many
    )
    assert "run(1,13->2,15)" not in many


def test_describe_satisfied_claim_on_attached_claim() -> None:
    from gridiron_ai.debug.eval_debug import _describe_satisfied_claim

    choice = {
        "kind": "run",
        "potentialChallengeClaims": [
            {"claimCondition": "PUSH_FORWARD", "challengeTitle": "Push Forward", "certainty": "CERTAIN"}
        ],
    }
    assert _describe_satisfied_claim(choice, action_label="R(2,3->3,4)+") == "Push Forward(R(2,3->3,4)+)"


def test_describe_satisfied_claim_on_claim_challenge_action() -> None:
    from gridiron_ai.debug.eval_debug import _describe_satisfied_claim

    choice = {
        "kind": "claimChallenge",
        "slotIndex": 0,
        "claimCondition": "GRAB_IT",
        "challengeTitle": "Grab It!",
    }
    assert (
        _describe_satisfied_claim(choice, action_label="claimChallenge(0)*+")
        == "Grab It!@slot0(claimChallenge(0)*+)"
    )


def test_describe_satisfied_claim_skip_uses_prior_certain_titles() -> None:
    from gridiron_ai.debug.eval_debug import _describe_satisfied_claim

    choice = {"kind": "skip", "playerId": "h1"}
    assert (
        _describe_satisfied_claim(
            choice,
            action_label="skip(6,6)*+",
            fallback_titles=["Grab It!"],
        )
        == "Grab It!(skip(6,6)*+)"
    )


def test_maybe_record_action_claim_challenge_names_card() -> None:
    debug = ScenarioEvalDebug()
    debug.on_scenario_start(
        turn_number=3,
        rewards={"turnNumber": 3, "players": [], "ballCoordinate": None},
        policy_seat="HOME",
        first_action_legal_count=1,
    )
    debug.maybe_record_action(
        turn_number=3,
        rewards={"turnNumber": 3, "players": [], "ballCoordinate": None},
        legal_choice={
            "kind": "claimChallenge",
            "slotIndex": 1,
            "claimCondition": "PUSH_FORWARD",
            "challengeTitle": "Push Forward!",
        },
        acquired_card=True,
        expected_move=True,
    )
    assert debug.episode_fields()["scenario_satisfied_claims"] == [
        "Push Forward!@slot1(claimChallenge(1)*+)"
    ]


def test_maybe_record_action_prefers_scoring_claim_titles() -> None:
    """Submit scoring.challengeClaimsUs[].challenge is the honest owner — beats menu / unknown."""
    debug = ScenarioEvalDebug()
    debug.on_scenario_start(
        turn_number=3,
        rewards={"turnNumber": 3, "players": [], "ballCoordinate": None},
        policy_seat="HOME",
        first_action_legal_count=1,
    )
    debug.maybe_record_action(
        turn_number=3,
        rewards={"turnNumber": 3, "players": [], "ballCoordinate": None},
        legal_choice={"kind": "skip", "playerId": "h1"},
        acquired_card=True,
        acquired_claim_titles=["GRAB_IT"],
        expected_move=True,
    )
    assert debug.episode_fields()["scenario_satisfied_claims"] == ["GRAB_IT(skip*+)"]


def test_format_scenario_draw_log_block() -> None:
    debug = ScenarioEvalDebug()
    summary = {
        "result_winner_rel": "US",
        "score_us": 2,
        "score_them": 0,
        "scenario_initial_ball": "4,7",
        "scenario_us_positions": "2,3",
        "training_outcome": "US",
        "scenario_available_cards": '"Grab It!"(+1), —, —',
        "first_turn_actions": ["R(2,3->3,4)+"],
        "scenario_satisfied_claims": ["PUSH_FORWARD(R(2,3->3,4)+)"],
    }
    block = debug.format_scenario_draw_log(
        scenario="CLAIM_PUSH_FORWARD",
        difficulty=2,
        episode_mode="EVAL",
        summary=summary,
    )
    assert "scenario=CLAIM_PUSH_FORWARD d=2 mode=EVAL outcome=US(pass)" in block
    assert "ball=4,7 us=2,3" in block
    assert 'cards="Grab It!"(+1), —, —' in block
    assert "turn1=R(2,3->3,4)+" in block
    assert "claimed=PUSH_FORWARD(R(2,3->3,4)+)" in block
    assert "off_lesson_claims=" not in block


def test_format_scenario_draw_log_flags_off_lesson_claims() -> None:
    from gridiron_ai.debug.eval_debug import ScenarioEvalDebug, off_lesson_claim_titles

    claimed = [
        "PUSH_FORWARD@slot0(claimChallenge(0)*+)",
        "PLAY_TO_THE_STANDS(run(8,15->9,15)!+)",
    ]
    assert off_lesson_claim_titles("CLAIM_GRAB_IT", claimed) == [
        "PUSH_FORWARD",
        "PLAY_TO_THE_STANDS",
    ]
    block = ScenarioEvalDebug().format_scenario_draw_log(
        scenario="CLAIM_GRAB_IT",
        difficulty=4,
        episode_mode="EVAL",
        summary={
            "result_winner_rel": "DRAW",
            "score_us": 1,
            "score_them": 0,
            "scenario_satisfied_claims": claimed,
        },
    )
    assert "off_lesson_claims=PUSH_FORWARD PLAY_TO_THE_STANDS" in block
