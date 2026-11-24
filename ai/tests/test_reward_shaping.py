"""Unit tests for empty-EZ slap + spread covering-radius shaping."""

from __future__ import annotations

from dataclasses import replace

from gridiron_ai.model.constants import PLAY_HEIGHT, PLAY_WIDTH
from gridiron_ai.model.reward import PROFILE_SHAPING, covering_radius, shaping_reward


def _coord(x: int, y: int) -> dict:
    return {"x": x, "y": y}


def _player(
    *,
    player_id: str,
    player_index: int,
    team_rel: str,
    coordinate: dict | None,
    status: str | None = None,
) -> dict:
    if status is None:
        status = "RESERVES" if coordinate is None else "STANDING"
    return {
        "playerId": player_id,
        "playerIndex": player_index,
        "teamRel": team_rel,
        "coordinate": coordinate,
        "status": status,
    }


def _obs(
    *,
    ball: tuple[int, int] | None = None,
    us: list[tuple[int, int]] | None = None,
    us_holds: bool = False,
    them: tuple[int, int] | None = None,
    them_holds: bool = False,
    them_status: str = "STANDING",
    them_in_dugout: int = 0,
) -> dict:
    players: list[dict] = []
    us_coords = list(us or [])
    for i, (x, y) in enumerate(us_coords):
        players.append(
            _player(
                player_id=f"h{i}",
                player_index=i + 1,
                team_rel="US",
                coordinate=_coord(x, y),
            )
        )
    if them is not None:
        players.append(
            _player(
                player_id="a0",
                player_index=1,
                team_rel="THEM",
                coordinate=_coord(*them),
                status=them_status,
            )
        )
    for i in range(them_in_dugout):
        players.append(
            _player(
                player_id=f"a_dug{i}",
                player_index=min(i + 2, 10),
                team_rel="THEM",
                coordinate=None,
                status="RESERVES",
            )
        )
    ball_coordinate = None
    if us_holds and us_coords:
        ball_coordinate = _coord(*us_coords[0])
    elif them_holds and them is not None:
        ball_coordinate = _coord(*them)
    elif ball is not None:
        ball_coordinate = _coord(*ball)
    return {
        "players": players,
        "ballCoordinate": ball_coordinate,
        "scoreUs": 0,
        "scoreThem": 0,
        "turnNumber": 1,
        "bonusHandUs": 0,
    }


def _run_choice(x: int, y: int, *, actor: int = 1) -> dict:
    return {
        "kind": "run",
        "playerId": f"h{actor - 1}",
        "targetCoordinate": _coord(x, y),
        "potentialChallengeClaims": [],
    }


def _empty_scoring(**overrides) -> dict:
    scoring = {
        "touchdownsUs": 0,
        "touchdownsThem": 0,
        "challengeClaimsUs": [],
        "challengeClaimsThem": [],
        "bonusPlaysUs": [],
        "bonusPlaysThem": [],
        "bonusHandDeltaUs": 0,
        "bonusHandDeltaThem": 0,
    }
    scoring.update(overrides)
    claims_us = scoring["challengeClaimsUs"]
    plays_us = scoring["bonusPlaysUs"]
    claims_them = scoring["challengeClaimsThem"]
    plays_them = scoring["bonusPlaysThem"]
    if "bonusHandDeltaUs" not in overrides:
        scoring["bonusHandDeltaUs"] = len(claims_us) - len(plays_us)
    if "bonusHandDeltaThem" not in overrides:
        scoring["bonusHandDeltaThem"] = len(claims_them) - len(plays_them)
    return scoring


def _delta(
    before: dict,
    after: dict,
    choice: dict,
    *,
    shaping,
    scoring: dict | None = None,
) -> float:
    return shaping_reward(
        rewards_before=before,
        rewards_after=after,
        turn_start_score_us=0,
        shaping=shaping,
        scoring=scoring,
        legal_choice=choice,
        perspective_seat="HOME",
    )


def test_bonus_hand_delta_shared_on_shaped_profiles() -> None:
    shaping = PROFILE_SHAPING["general"]
    before = _obs()
    after = _obs()
    choice = _run_choice(5, 5)
    v = shaping.bonus_hand_delta_bonus
    gain = _empty_scoring(
        challengeClaimsUs=[{"challenge": "GRAB_IT", "bonusPlay": "Stick Close"}]
    )
    spend = _empty_scoring(bonusPlaysUs=["Sprint"])
    them_gain = _empty_scoring(challengeClaimsThem=["GRAB_IT"])
    them_spend = _empty_scoring(bonusPlaysThem=["Sprint"])
    assert _delta(before, after, choice, shaping=shaping, scoring=gain) == v
    assert _delta(before, after, choice, shaping=shaping, scoring=spend) == -v
    assert _delta(before, after, choice, shaping=shaping, scoring=them_gain) == -v
    assert _delta(before, after, choice, shaping=shaping, scoring=them_spend) == v
    # (us − them) * v; claim+play same submit nets 0 on that side.
    both = _empty_scoring(
        challengeClaimsUs=[{"challenge": "GRAB_IT", "bonusPlay": "Stick Close"}],
        bonusPlaysUs=["Sprint"],
        challengeClaimsThem=["STRIP_IT"],
    )
    assert _delta(before, after, choice, shaping=shaping, scoring=both) == -v
    assert PROFILE_SHAPING["baseline"].bonus_hand_delta_bonus == 0.0


def test_empty_scoring_endzone_penalty() -> None:
    shaping = PROFILE_SHAPING["general"]
    before = _obs(ball=(6, 5), us=[(5, 4)])
    after = _obs(ball=(6, 5), us=[(5, PLAY_HEIGHT)])
    choice = _run_choice(5, PLAY_HEIGHT)
    with_slap = _delta(before, after, choice, shaping=shaping)
    without = _delta(
        before,
        after,
        choice,
        shaping=replace(shaping, empty_scoring_endzone_penalty=0.0),
    )
    assert with_slap == without - shaping.empty_scoring_endzone_penalty


def test_no_empty_ez_penalty_when_holding() -> None:
    shaping = PROFILE_SHAPING["general"]
    before = _obs(us=[(5, 4)], us_holds=True)
    after = _obs(us=[(5, PLAY_HEIGHT)], us_holds=True)
    choice = _run_choice(5, PLAY_HEIGHT)
    with_slap = _delta(before, after, choice, shaping=shaping)
    without = _delta(
        before,
        after,
        choice,
        shaping=replace(shaping, empty_scoring_endzone_penalty=0.0),
    )
    assert with_slap == without


def test_spread_rewards_covering_radius_shrink() -> None:
    shaping = PROFILE_SHAPING["spread"]
    before = _obs(us=[(1, 1), (2, 1)])
    after = _obs(us=[(1, 1), (PLAY_WIDTH, PLAY_HEIGHT)])
    assert covering_radius(after) < covering_radius(before)
    choice = _run_choice(PLAY_WIDTH, PLAY_HEIGHT, actor=2)
    with_cover = _delta(before, after, choice, shaping=shaping)
    without = _delta(
        before,
        after,
        choice,
        shaping=replace(shaping, covering_radius_delta_bonus=0.0),
    )
    drop = covering_radius(before) - covering_radius(after)
    assert with_cover == without + shaping.covering_radius_delta_bonus * drop


def test_spread_penalizes_covering_radius_grow() -> None:
    shaping = PROFILE_SHAPING["spread"]
    before = _obs(us=[(1, 1), (PLAY_WIDTH, PLAY_HEIGHT)])
    after = _obs(us=[(1, 1), (2, 1)])
    assert covering_radius(after) > covering_radius(before)
    choice = _run_choice(2, 1, actor=2)
    with_cover = _delta(before, after, choice, shaping=shaping)
    without = _delta(
        before,
        after,
        choice,
        shaping=replace(shaping, covering_radius_delta_bonus=0.0),
    )
    grow = covering_radius(after) - covering_radius(before)
    assert with_cover == without - shaping.covering_radius_delta_bonus * grow


def test_spread_round_trip_nets_zero_cover() -> None:
    shaping = replace(
        PROFILE_SHAPING["spread"],
        idle_turn_penalty=0.0,
        ball_possession_bonus=0.0,
        approach_ball_bonus=0.0,
        us_gained_ball_bonus=0.0,
        uncertain_challenge_bonus=0.0,
        them_lost_ball_bonus=0.0,
        any_block_bonus=0.0,
        block_ball_carrier_bonus=0.0,
        ball_carrier_action_bonus=0.0,
        empty_scoring_endzone_penalty=0.0,
    )
    clumped = _obs(us=[(1, 1), (2, 1)])
    spread_out = _obs(us=[(1, 1), (PLAY_WIDTH, PLAY_HEIGHT)])
    out = _delta(clumped, spread_out, _run_choice(PLAY_WIDTH, PLAY_HEIGHT, actor=2), shaping=shaping)
    back = _delta(spread_out, clumped, _run_choice(2, 1, actor=2), shaping=shaping)
    assert out == -back
    assert out + back == 0.0


def test_general_ignores_covering_radius() -> None:
    shaping = PROFILE_SHAPING["general"]
    before = _obs(us=[(1, 1), (2, 1)])
    after = _obs(us=[(1, 1), (PLAY_WIDTH, PLAY_HEIGHT)])
    choice = _run_choice(PLAY_WIDTH, PLAY_HEIGHT, actor=2)
    assert shaping.covering_radius_delta_bonus == 0.0
    assert _delta(before, after, choice, shaping=shaping) == _delta(
        before,
        after,
        choice,
        shaping=replace(shaping, covering_radius_delta_bonus=0.0),
    )


def test_block_shaping_joins_them_ball_via_ball_coordinate() -> None:
    """Initiate-block carrier join still works on knobs (general keeps a light any_block)."""
    before = _obs(them=(1, 1), them_holds=True)
    hit_choice = {"kind": "block", "playerId": "h0", "targetCoordinate": _coord(1, 1)}
    miss_choice = {"kind": "block", "playerId": "h0", "targetCoordinate": _coord(2, 1)}
    shaping = replace(
        PROFILE_SHAPING["general"],
        them_lost_ball_bonus=0.0,
        them_holds_ball_step_penalty=0.0,
        them_gained_ball_penalty=0.0,
        opponent_dugout_delta_bonus=0.0,
        opponent_prone_delta_bonus=0.0,
        idle_turn_penalty=0.0,
        ball_possession_bonus=0.0,
        approach_ball_bonus=0.0,
        us_gained_ball_bonus=0.0,
        uncertain_challenge_bonus=0.0,
        ball_carrier_action_bonus=0.0,
        empty_scoring_endzone_penalty=0.0,
        any_block_bonus=0.0,
        block_ball_carrier_bonus=1.0,
        block_non_carrier_penalty=0.3,
    )
    hit = _delta(before, before, hit_choice, shaping=shaping)
    miss = _delta(before, before, miss_choice, shaping=shaping)
    assert hit == shaping.block_ball_carrier_bonus
    assert miss == -shaping.block_non_carrier_penalty


def test_defense_has_no_initiate_block_shaping() -> None:
    defense = PROFILE_SHAPING["defense"]
    assert defense.any_block_bonus == 0.0
    assert defense.block_ball_carrier_bonus == 0.0
    assert defense.block_non_carrier_penalty == 0.0
    assert defense.opponent_prone_delta_bonus > 0.0
    assert defense.opponent_dugout_delta_bonus > 0.0
    assert defense.them_lost_ball_bonus > 0.0


def _defense_outcome_only():
    """Zero hold/idle noise — isolate prone / dugout / free-ball outcomes."""
    return replace(
        PROFILE_SHAPING["defense"],
        idle_turn_penalty=0.0,
        ball_possession_bonus=0.0,
        approach_ball_bonus=0.0,
        uncertain_challenge_bonus=0.0,
        them_gained_ball_penalty=0.0,
        them_holds_ball_step_penalty=0.0,
        ball_carrier_action_bonus=0.0,
        empty_scoring_endzone_penalty=0.0,
    )


def test_defense_rewards_knock_prone() -> None:
    before = _obs(them=(3, 3), them_status="STANDING")
    after = _obs(them=(3, 3), them_status="PRONE")
    shaping = _defense_outcome_only()
    assert shaping.opponent_prone_delta_bonus == 0.5
    assert _delta(before, after, {"kind": "block", "playerId": "h0"}, shaping=shaping) == (
        shaping.opponent_prone_delta_bonus
    )


def test_defense_rewards_send_to_reserves() -> None:
    before = _obs(them=(3, 3), them_status="PRONE")
    after = _obs(them_in_dugout=1)
    shaping = _defense_outcome_only()
    assert shaping.opponent_dugout_delta_bonus == 1.0
    assert _delta(before, after, {"kind": "block", "playerId": "h0"}, shaping=shaping) == (
        shaping.opponent_dugout_delta_bonus
    )


def test_defense_rewards_freeing_the_ball() -> None:
    before = _obs(them=(3, 3), them_holds=True)
    after_loose = _obs(them=(3, 3), them_holds=False, ball=(4, 4))
    after_us = _obs(us=[(5, 5)], us_holds=True, them=(3, 3))
    shaping = _defense_outcome_only()
    assert shaping.them_lost_ball_bonus == PROFILE_SHAPING["defense"].them_lost_ball_bonus
    assert shaping.us_gained_ball_bonus == PROFILE_SHAPING["defense"].us_gained_ball_bonus
    assert _delta(before, after_loose, {"kind": "block", "playerId": "h0"}, shaping=shaping) == (
        shaping.them_lost_ball_bonus
    )
    assert _delta(before, after_us, {"kind": "block", "playerId": "h0"}, shaping=shaping) == (
        shaping.them_lost_ball_bonus + shaping.us_gained_ball_bonus
    )
