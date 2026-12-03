"""Throwaway scenario-eval debug helpers — not part of the learning contract.

Owner: optional first-action / failure logging for scenario eval. Safe to delete.
See ``ai/OWNERSHIP.md``.
"""

from __future__ import annotations

import fcntl
from pathlib import Path
from typing import Any

import numpy as np

from gridiron_ai.model.constants import PLAY_HEIGHT
from gridiron_ai.train.api.harness_wire import (
    AiLegalChoiceDict,
    EpisodeMode,
    HarnessRewardSnapshotDict,
    HarnessTurnActionLogSlotDict,
    LegalActionDict,
    ScenarioName,
    TeamRel,
    TeamSide,
)
from gridiron_ai.train.paths import SCENARIO_DRAWS_LOG_PATH
from gridiron_ai.model.reward import (
    action_actor_coordinate,
    action_target_coordinate,
    ball_xy,
    coordinate_xy,
    player_by_id,
)

# Throw-family kinds: targetCoordinate is the catch destination; ball may bounce elsewhere.
_THROW_KINDS = frozenset({"throw", "throwTeammate", "quickReleaseThrow"})

# ChallengeClaimCondition enum names the drill is allowed to bank (Clean Sweep = trio).
# Used only for draw-log ``off_lesson_claims=`` — not a reward / soft-mask signal.
_SCENARIO_LESSON_CLAIM_TITLES: dict[str, frozenset[str]] = {
    "CLAIM_GRAB_IT": frozenset({"GRAB_IT"}),
    "CLAIM_PUSH_FORWARD": frozenset({"PUSH_FORWARD"}),
    "CLAIM_PLAY_TO_THE_STANDS": frozenset({"PLAY_TO_THE_STANDS"}),
    "CLAIM_FAN_OUT": frozenset({"FAN_OUT"}),
    "CLAIM_KEEP_RUNNING": frozenset({"KEEP_RUNNING"}),
    "CLAIM_ALL_HANDS": frozenset({"ALL_HANDS"}),
    "CLAIM_STAR_TURN": frozenset({"STAR_TURN"}),
    "CLAIM_HUDDLE_UP": frozenset({"HUDDLE_UP"}),
    "CLAIM_CLEAN_SWEEP": frozenset({"GRAB_IT", "DROP_THEM", "HUDDLE_UP"}),
    "CLAIM_DROP_THEM": frozenset({"DROP_THEM"}),
    "CLAIM_SEND_THEM_OFF": frozenset({"SEND_THEM_OFF"}),
    "CLAIM_SEND_THEM_OFF_FOUL": frozenset({"SEND_THEM_OFF"}),
    "CLAIM_STRIP_IT": frozenset({"STRIP_IT"}),
    "CLAIM_CONNECT": frozenset({"CONNECT"}),
    "CLAIM_THREAD_THE_NEEDLE": frozenset({"THREAD_THE_NEEDLE"}),
    "CLAIM_LOCK_THEM_DOWN": frozenset({"LOCK_THEM_DOWN"}),
    "CLAIM_HOLD_THE_PIT": frozenset({"HOLD_THE_PIT"}),
}


def _claimed_title(label: str) -> str:
    """``Push Forward!@slot0(...)`` / ``Grab It!(run...)`` → display title before ``@`` / ``(``."""
    head = label.split("@", 1)[0]
    return head.split("(", 1)[0].strip()


def _title_key(title: str) -> str:
    """Compare catalog titles with/without trailing ``!`` (compact logs omit it)."""
    return title.rstrip("!").strip().casefold()


def off_lesson_claim_titles(scenario: str, claimed: list[str]) -> list[str]:
    """Claimed titles outside the drill keep-set (e.g. Push Forward on a Grab It episode)."""
    lesson = _SCENARIO_LESSON_CLAIM_TITLES.get(scenario)
    if lesson is None or not claimed:
        return []
    lesson_keys = {_title_key(t) for t in lesson}
    out: list[str] = []
    for raw in claimed:
        title = _claimed_title(raw)
        if title and _title_key(title) not in lesson_keys:
            out.append(title)
    return out


def format_available_challenge_cards(rewards: HarnessRewardSnapshotDict) -> str | None:
    """Opening tableau for eval ``cards=`` — harness ``activeChallenges``, slot order.

    Filled slots: ``\"Title\"(+N)``; empties ``—``. Same grain as BlindSpot arena dumps.
    """
    raw = rewards.get("activeChallenges")
    if not isinstance(raw, list) or not raw:
        return None
    parts: list[str] = []
    for slot in raw:
        if not isinstance(slot, dict):
            parts.append("—")
            continue
        title = slot.get("challengeTitle")
        points = slot.get("points")
        if title is None or points is None:
            parts.append("—")
        else:
            parts.append(f"\"{title}\"(+{int(points)})")
    return ", ".join(parts) if parts else None


def _scoring_endzone_row_y(*, policy_seat: TeamSide) -> int:
    """Perspective-relative row y (`1..PLAY_HEIGHT`) of the end zone the policy seat scores in."""
    if policy_seat == TeamSide.HOME:
        return PLAY_HEIGHT
    if policy_seat == TeamSide.AWAY:
        return 1
    raise ValueError(f"policy_seat must be HOME or AWAY, got {policy_seat!r}")


class ScenarioEvalDebug:
    """Per-episode first-turn action trace for scenario eval loss lines."""

    def __init__(self) -> None:
        self._start_turn: int | None = None
        self._actions: list[str] = []
        self._action_rewards: list[float] = []
        self._initial_ball: str | None = None
        self._us_positions: str | None = None
        self._them_positions: str | None = None
        self._endzone_y: int | None = None
        self._first_action_legal_count: int | None = None
        self._expected_move_count: int = 0
        self._expected_moves: list[str] = []
        # Scripted-prefix / already-logged actions at seat handoff (`~` in turn1).
        self._prior_actions: list[str] = []
        # Every trainer decision on the opening coach turn (replace, RPA, claim, …).
        self._decision_snapshots: list[dict[str, Any]] = []
        # First *player-action* snapshot (has playerId) — legacy opening_* / mispick.
        self._opening_decision_snapshot: dict[str, Any] | None = None
        self._opening_was_expected: bool = False
        self._available_cards: str | None = None
        self._satisfied_claims: list[str] = []
        # CERTAIN titles on the last player-action row — Skip auto-claim has empty hints.
        self._last_certain_claim_titles: list[str] = []

    def reset(self) -> None:
        self._start_turn = None
        self._actions = []
        self._action_rewards = []
        self._prior_actions = []
        self._initial_ball = None
        self._us_positions = None
        self._them_positions = None
        self._endzone_y = None
        self._first_action_legal_count = None
        self._expected_move_count = 0
        self._expected_moves = []
        self._decision_snapshots = []
        self._opening_decision_snapshot = None
        self._opening_was_expected = False
        self._available_cards = None
        self._satisfied_claims = []
        self._last_certain_claim_titles = []

    def on_scenario_start(
        self,
        turn_number: int,
        rewards: HarnessRewardSnapshotDict,
        *,
        policy_seat: TeamSide,
        first_action_legal_count: int,
        legal_row_meta: list[AiLegalChoiceDict] | None = None,
        passing_legal: list[bool] | None = None,
    ) -> None:
        """``rewards`` is harness [HarnessRewardSnapshotDto] — board snapshot for log headers."""
        self._start_turn = int(turn_number)
        self._first_action_legal_count = int(first_action_legal_count)
        ball = ball_xy(rewards)
        if ball is not None:
            self._initial_ball = _abs_xy_label(*ball)
        us, them = _pitch_player_position_labels(rewards)
        self._us_positions = ";".join(us) if us else None
        self._them_positions = ";".join(them) if them else None
        self._endzone_y = _scoring_endzone_row_y(policy_seat=policy_seat)
        # Scripted prefix (d≥1 multi-move drills) already sits on rewards.turnActionLog.
        self._prior_actions = _format_prior_turn_actions(rewards)
        meta = legal_row_meta or []
        self._available_cards = format_available_challenge_cards(rewards)
        expected = _format_expected_moves(
            rewards=rewards,
            legal_row_meta=meta,
            passing_legal=passing_legal or [],
        )
        if expected is not None:
            self._expected_move_count, self._expected_moves = expected

    def maybe_record_action(
        self,
        *,
        turn_number: int,
        rewards: HarnessRewardSnapshotDict,
        legal_choice: LegalActionDict,
        scored_touchdown: bool = False,
        expected_move: bool = False,
        acquired_card: bool = False,
        acquired_claim_titles: list[str] | None = None,
        step_reward: float | None = None,
        rewards_after: HarnessRewardSnapshotDict | None = None,
        policy_obs: dict[str, np.ndarray] | None = None,
        passing_legal: list[bool] | None = None,
        soft_mask_legal: list[bool] | None = None,
        legal_row_meta: list[AiLegalChoiceDict] | None = None,
        chosen_row_index: int | None = None,
    ) -> None:
        if (
            policy_obs is not None
            and passing_legal is not None
            and soft_mask_legal is not None
            and chosen_row_index is not None
        ):
            self._capture_decision_if_needed(
                turn_number=turn_number,
                rewards=rewards,
                policy_obs=policy_obs,
                passing_legal=passing_legal,
                soft_mask_legal=soft_mask_legal,
                legal_row_meta=legal_row_meta or [],
                chosen_row_index=chosen_row_index,
                legal_choice=legal_choice,
                was_expected=expected_move,
            )
        if self._start_turn is not None and turn_number == self._start_turn:
            action_label = self.format_action(
                legal_choice,
                rewards=rewards,
                rewards_after=rewards_after,
                scored_touchdown=scored_touchdown,
                expected_move=expected_move,
                acquired_card=acquired_card,
            )
            self._actions.append(action_label)
            if step_reward is not None:
                self._action_rewards.append(float(step_reward))
            certain_titles = _certain_claim_titles(legal_choice)
            if certain_titles:
                self._last_certain_claim_titles = certain_titles
            elif not _is_skip_kind(legal_choice.get("kind")):
                self._last_certain_claim_titles = []
            if acquired_card or acquired_claim_titles:
                claim_label = _describe_satisfied_claim(
                    legal_choice,
                    action_label=action_label,
                    claim_titles=acquired_claim_titles,
                    fallback_titles=self._last_certain_claim_titles,
                )
                if claim_label is not None:
                    self._satisfied_claims.append(claim_label)

    def format_scenario_draw_log(
        self,
        *,
        scenario: ScenarioName,
        difficulty: int,
        episode_mode: EpisodeMode,
        summary: dict[str, Any],
    ) -> str:
        """Multi-line text block for ``scenario_draws.log`` (one draw per episode)."""
        from gridiron_ai.debug.eval_outcome import format_eval_outcome

        outcome = format_eval_outcome(summary)
        header = (
            f"=== scenario={scenario} d={difficulty} mode={episode_mode} "
            f"outcome={outcome} score={summary.get('score_us')}-{summary.get('score_them')} ==="
        )
        indent = "  "
        setup_bits: list[str] = []
        ball = summary.get("scenario_initial_ball")
        if ball:
            setup_bits.append(f"ball={ball}")
        us = summary.get("scenario_us_positions")
        if us:
            setup_bits.append(f"us={us}")
        them = summary.get("scenario_them_positions")
        if them:
            setup_bits.append(f"them={them}")
        lines = [header]
        if setup_bits:
            lines.append(f"{indent}" + " ".join(setup_bits))
        cards = summary.get("scenario_available_cards")
        if cards:
            lines.append(f"{indent}cards={cards}")
        prior = summary.get("first_turn_prior_actions") or []
        actions = summary.get("first_turn_actions") or []
        turn1 = list(prior) + list(actions)
        if turn1:
            lines.append(f"{indent}turn1=" + " ".join(turn1))
        claimed = summary.get("scenario_satisfied_claims") or []
        if claimed:
            lines.append(f"{indent}claimed=" + " ".join(claimed))
            off = off_lesson_claim_titles(str(scenario), list(claimed))
            if off:
                lines.append(f"{indent}off_lesson_claims=" + " ".join(off))
        return "\n".join(lines) + "\n"

    def episode_fields(self) -> dict[str, Any]:
        fields: dict[str, Any] = {}
        if self._first_action_legal_count is not None:
            fields["first_action_legal_count"] = self._first_action_legal_count
        if self._initial_ball is not None:
            fields["scenario_initial_ball"] = self._initial_ball
        if self._us_positions is not None:
            fields["scenario_us_positions"] = self._us_positions
        if self._them_positions is not None:
            fields["scenario_them_positions"] = self._them_positions
        if self._endzone_y is not None:
            fields["scenario_endzone_y"] = self._endzone_y
        if self._prior_actions:
            fields["first_turn_prior_actions"] = list(self._prior_actions)
        if self._actions:
            fields["first_turn_actions"] = list(self._actions)
        if self._action_rewards:
            fields["first_turn_step_rewards"] = list(self._action_rewards)
        if self._available_cards is not None:
            fields["scenario_available_cards"] = self._available_cards
        if self._satisfied_claims:
            fields["scenario_satisfied_claims"] = list(self._satisfied_claims)
        if self._expected_move_count:
            fields["expected_move_count"] = self._expected_move_count
            fields["expected_moves"] = list(self._expected_moves)
        if self._opening_decision_snapshot is not None and not self._opening_was_expected:
            fields["opening_mispick"] = True
            fields["opening_mispick_chosen"] = self._opening_decision_snapshot.get("chosen_label")
        return fields

    def opening_decision_snapshot(self) -> dict[str, Any] | None:
        """First player-action decision on the opening turn (legacy opening_* / mispick)."""
        return self._opening_decision_snapshot

    def decision_snapshots(self) -> list[dict[str, Any]]:
        """All trainer decisions on the opening coach turn (replace → RPA → …)."""
        return list(self._decision_snapshots)

    @staticmethod
    def turn1_log_suffix(summary: dict[str, Any]) -> str:
        """Extra lines after the game summary: ball/setup, then turn1 (heavy indent)."""
        from gridiron_ai.debug.eval_opening_diag import annotate_move_label, format_step_reward

        indent = "            "
        scores = summary.get("opening_move_scores") or {}
        line1_bits: list[str] = []
        legals = summary.get("first_action_legal_count")
        if legals is not None:
            line1_bits.append(f"legals={legals}")

        line2_bits: list[str] = []
        ball = summary.get("scenario_initial_ball")
        if ball:
            line2_bits.append(f"ball={ball}")
        us = summary.get("scenario_us_positions")
        if us:
            line2_bits.append(f"us={us}")
        them = summary.get("scenario_them_positions")
        if them:
            line2_bits.append(f"them={them}")
        endzone_y = summary.get("scenario_endzone_y")
        if endzone_y is not None:
            line2_bits.append(f"endzone_y={endzone_y}")

        expected_count = int(summary.get("expected_move_count") or 0)
        expected = summary.get("expected_moves") or []
        # Post-replace retarget (claim drills) pairs against the next menu's scores.
        expected_scored = summary.get("expected_line_scores")
        if not isinstance(expected_scored, list):
            expected_scored = scores.get("expected") or []
        paired = [
            (label, expected_scored[index] if index < len(expected_scored) else None)
            for index, label in enumerate(expected)
        ]
        # Best (lowest) rank first; unscored keep relative order after scored.
        paired.sort(
            key=lambda item: (
                0 if item[1] and item[1].get("rank") is not None else 1,
                int(item[1]["rank"]) if item[1] and item[1].get("rank") is not None else 0,
            )
        )
        shown = paired if expected_count <= 2 else paired[:2]
        expected_bits = [annotate_move_label(label, score) for label, score in shown]
        if expected_count:
            if expected_count <= 2:
                line3 = f"{indent}expected=" + " ".join(expected_bits)
            else:
                line3 = f"{indent}expected={expected_count} " + " ".join(expected_bits)
        else:
            line3 = ""

        cards = summary.get("scenario_available_cards")
        line_cards = f"\n{indent}cards={cards}" if cards else ""

        prior = summary.get("first_turn_prior_actions") or []
        actions = summary.get("first_turn_actions") or []
        if prior or actions:
            from gridiron_ai.debug.eval_opening_diag import best_passing_p

            step_rewards = summary.get("first_turn_step_rewards") or []
            step_by_index: dict[int, dict[str, Any]] = {}
            for row in summary.get("decision_step_scores") or []:
                if not isinstance(row, dict):
                    continue
                try:
                    step_by_index[int(row["index"])] = row
                except (KeyError, TypeError, ValueError):
                    continue
            # Priors (`~`) have no learner step reward / opening rank — only learner rows do.
            action_bits = [str(label) for label in prior]
            for index, label in enumerate(actions):
                reward = (
                    float(step_rewards[index])
                    if index < len(step_rewards)
                    else None
                )
                score: dict[str, Any] | None = None
                pass_p: float | None = None
                step = step_by_index.get(index)
                step_scores = step.get("scores") if isinstance(step, dict) else None
                if isinstance(step_scores, dict):
                    chosen = step_scores.get("chosen")
                    score = chosen if isinstance(chosen, dict) else None
                    pass_p = best_passing_p(step_scores)
                elif index == 0 and isinstance(scores, dict):
                    # Legacy: only first player-action scores when decision steps absent.
                    chosen = scores.get("chosen")
                    score = chosen if isinstance(chosen, dict) else None
                    pass_p = best_passing_p(scores)
                action_bits.append(
                    annotate_move_label(label, score, reward=reward, pass_p=pass_p)
                )
            # Prefix = turn return (sum of per-step); each move still shows its step reward.
            if step_rewards:
                turn_reward = sum(float(value) for value in step_rewards)
                line4 = (
                    f"{indent}turn1 [reward={format_step_reward(turn_reward)}]="
                    + " ".join(action_bits)
                )
            else:
                line4 = f"{indent}turn1=" + " ".join(action_bits)
        else:
            line4 = ""

        claimed = summary.get("scenario_satisfied_claims") or []
        line_claimed = f"\n{indent}claimed=" + " ".join(claimed) if claimed else ""

        line5 = ""
        policy_diag = summary.get("opening_mispick_diag")
        if policy_diag:
            from gridiron_ai.debug.eval_opening_diag import format_opening_mispick_diag

            line5 = format_opening_mispick_diag(policy_diag)
        elif summary.get("opening_mispick"):
            line5 = "\n            policy_diag=pending"

        parts: list[str] = []
        if line1_bits:
            parts.append(" " + " ".join(line1_bits))
        if line2_bits:
            parts.append(f"\n{indent}" + " ".join(line2_bits))
        if line3:
            parts.append(f"\n{line3}")
        if line_cards:
            parts.append(line_cards)
        if line4:
            parts.append(f"\n{line4}")
        if line_claimed:
            parts.append(line_claimed)
        if line5:
            parts.append(line5)
        return "".join(parts)

    @staticmethod
    def format_action(
        legal_choice: LegalActionDict,
        *,
        rewards: HarnessRewardSnapshotDict | None = None,
        rewards_after: HarnessRewardSnapshotDict | None = None,
        scored_touchdown: bool = False,
        expected_move: bool = False,
        acquired_card: bool = False,
    ) -> str:
        """Compact label for logs. Actor geometry joins ``playerId`` → ``rewards.players``.

        Throws: when ``rewards_after`` is set and the ball did not land on
        ``targetCoordinate``, append ``(ball->x,y)`` after the throw coords.
        """
        tag = str(legal_choice.get("kind") or "?")

        challenge_slot = _challenge_slot(legal_choice)
        attached_bonus = None
        bonus = legal_choice.get("requiredBonusCard")
        if bonus is not None:
            attached_bonus = str(bonus)

        target_xy = action_target_coordinate(legal_choice)
        source_xy = action_actor_coordinate(rewards, legal_choice) if rewards is not None else None
        actor_player_index = None
        if source_xy is None and rewards is not None:
            player_id = legal_choice.get("playerId")
            if isinstance(player_id, str):
                player = player_by_id(rewards, player_id)
                if player is not None:
                    actor_player_index = int(player["playerIndex"])

        extras: list[str] = []
        if challenge_slot is not None:
            extras.append(str(challenge_slot))
        if attached_bonus is not None:
            extras.append(attached_bonus)

        suffix = ("*" if expected_move else "") + ("!" if scored_touchdown else "") + ("+" if acquired_card else "")
        ball_bit = ""
        if tag in _THROW_KINDS and rewards_after is not None and target_xy is not None:
            landed = ball_xy(rewards_after)
            if landed is not None and landed != target_xy:
                ball_bit = f"(ball->{_abs_xy_label(*landed)})"

        if source_xy is not None and target_xy is not None:
            from_label = _abs_xy_label(*source_xy)
            to_label = _abs_xy_label(*target_xy)
            body = from_label if source_xy == target_xy else f"{from_label}->{to_label}"
        elif source_xy is not None:
            body = _abs_xy_label(*source_xy)
        elif actor_player_index is not None:
            body = f"p{actor_player_index}"
        elif target_xy is not None:
            body = _abs_xy_label(*target_xy)
        elif extras:
            body = ",".join(extras)
        else:
            return f"{tag}{ball_bit}{suffix}"

        if extras and (source_xy is not None or actor_player_index is not None or target_xy is not None):
            body = f"{body},{','.join(extras)}"
        return f"{tag}({body}){ball_bit}{suffix}"

    def _capture_decision_if_needed(
        self,
        *,
        turn_number: int,
        rewards: HarnessRewardSnapshotDict,
        policy_obs: dict[str, np.ndarray],
        passing_legal: list[bool],
        soft_mask_legal: list[bool],
        legal_row_meta: list[AiLegalChoiceDict],
        chosen_row_index: int,
        legal_choice: LegalActionDict,
        was_expected: bool,
    ) -> None:
        """Every trainer decision on the opening coach turn (replace, RPA, claim, …).

        Appends to ``decision_snapshots``. The first *player-action* (has ``playerId``)
        also becomes the legacy opening snapshot used for ``opening_*`` aggregates /
        mispick — coach-only replace is still recorded in the full step list.
        """
        if self._start_turn is None or turn_number != self._start_turn:
            return
        from gridiron_ai.debug.eval_opening_diag import snapshot_opening_mispick

        snap = snapshot_opening_mispick(
            rewards=rewards,
            policy_obs=policy_obs,
            passing_legal=passing_legal,
            soft_mask_legal=soft_mask_legal,
            legal_row_meta=legal_row_meta,
            chosen_row_index=chosen_row_index,
            chosen_label=self.format_action(legal_choice, rewards=rewards),
        )
        snap["kind"] = str(legal_choice.get("kind") or "?")
        snap["has_actor"] = _has_actor(legal_choice)
        self._decision_snapshots.append(snap)
        if self._opening_decision_snapshot is None and snap["has_actor"]:
            self._opening_decision_snapshot = snap
            self._opening_was_expected = bool(was_expected)


def format_eval_game_line(
    summary: dict[str, Any] | None,
    *,
    game_num: int,
    games: int,
    truncated: bool = False,
    scenario: str | None = None,
) -> str:
    """Train/eval stdout game line + scenario turn1 / expected suffix."""
    from gridiron_ai.debug.eval_outcome import format_eval_outcome

    if summary is None:
        return (
            f"  game {game_num}/{games} MISSING bb_episode "
            f"(truncated={truncated}) — not counted"
        )
    outcome = format_eval_outcome(summary)
    line = (
        f"  game {game_num}/{games} outcome={outcome} "
        f"score={summary.get('score_us')}-{summary.get('score_them')} "
        f"td={summary.get('touchdowns')}/{summary.get('touchdowns_them')} "
        f"cards={summary.get('challenge_cards')}/{summary.get('challenge_cards_them')} "
        f"ball={summary.get('ball_rate_us', 0):.2f}/{summary.get('ball_rate_them', 0):.2f} "
        f"opp_half={summary.get('ball_opp_half_rate_us', 0):.2f}/"
        f"{summary.get('ball_opp_half_rate_them', 0):.2f} "
        f"prox={summary.get('ball_proximity_us', 0):.2f} "
        f"gained={summary.get('ball_gained_us', 0)}/{summary.get('ball_gained_them', 0)}"
    )
    if scenario is not None:
        difficulty = summary.get("scenario_difficulty")
        if difficulty is not None:
            line += f" difficulty={difficulty}"
        line += ScenarioEvalDebug.turn1_log_suffix(summary)
    return line


def append_scenario_draw_log(block: str, *, path: Path | None = None) -> None:
    """Append one draw block to the shared log (fcntl lock — safe under SubprocVecEnv)."""
    log_path = path or SCENARIO_DRAWS_LOG_PATH
    log_path.parent.mkdir(parents=True, exist_ok=True)
    with log_path.open("a", encoding="utf-8") as handle:
        fcntl.flock(handle.fileno(), fcntl.LOCK_EX)
        try:
            handle.write(block)
        finally:
            fcntl.flock(handle.fileno(), fcntl.LOCK_UN)


def _has_actor(legal_choice: LegalActionDict) -> bool:
    """Player actions carry ``playerId``. Coach-only rows (replace, decline, claim) do not."""
    player_id = legal_choice.get("playerId")
    return isinstance(player_id, str) and bool(player_id)


def _challenge_slot(legal_choice: LegalActionDict) -> int | None:
    if "slotIndex" in legal_choice and legal_choice["slotIndex"] is not None:
        return int(legal_choice["slotIndex"])
    return None


def _is_claim_challenge_kind(kind: object) -> bool:
    return str(kind or "").lower().replace("_", "") == "claimchallenge"


def _is_skip_kind(kind: object) -> bool:
    return str(kind or "").lower().replace("_", "") == "skip"


def _claim_title_from_action(legal_choice: LegalActionDict) -> str | None:
    """``ClaimChallenge`` carries the title on the action — not under ``potentialChallengeClaims``."""
    title = legal_choice.get("challengeTitle") or legal_choice.get("claimCondition")
    if title is None:
        return None
    text = str(title).strip()
    return text or None


def _certain_claim_titles(legal_choice: LegalActionDict) -> list[str]:
    claims = legal_choice.get("potentialChallengeClaims") or []
    titles = [
        str(claim.get("challengeTitle") or claim.get("claimCondition"))
        for claim in claims
        if claim.get("certainty") == "CERTAIN"
        and (claim.get("challengeTitle") or claim.get("claimCondition"))
    ]
    return [title for title in titles if title]


def _describe_satisfied_claim(
    legal_choice: LegalActionDict,
    *,
    action_label: str,
    claim_titles: list[str] | None = None,
    fallback_titles: list[str] | None = None,
) -> str | None:
    """Which challenge card this action banked — prefer scoring DTO titles, else menu hints."""
    slot = _challenge_slot(legal_choice)
    slot_bit = f"@slot{slot}" if slot is not None else ""
    # Honest owner: submit scoring.challengeClaimsUs[].challenge (enum name on the server).
    if claim_titles:
        if len(claim_titles) == 1:
            return f"{claim_titles[0]}{slot_bit}({action_label})"
        return f"[{','.join(claim_titles)}]{slot_bit}({action_label})"
    # Explicit claim pick: title lives on the action row itself.
    if _is_claim_challenge_kind(legal_choice.get("kind")):
        title = _claim_title_from_action(legal_choice)
        if title is not None:
            return f"{title}{slot_bit}({action_label})"
    claims = legal_choice.get("potentialChallengeClaims") or []
    certain = [claim for claim in claims if claim.get("certainty") == "CERTAIN"]
    pool = certain or claims
    if pool:
        if len(pool) == 1:
            title = pool[0].get("challengeTitle") or pool[0].get("claimCondition")
            return f"{title}{slot_bit}({action_label})"
        titles = [str(claim.get("challengeTitle") or claim.get("claimCondition")) for claim in pool]
        return f"one-of[{','.join(titles)}]{slot_bit}({action_label})"
    # Auto-claim on Skip after a annotated player action — Skip row has no claim hints.
    if fallback_titles:
        if len(fallback_titles) == 1:
            return f"{fallback_titles[0]}{slot_bit}({action_label})"
        return f"one-of[{','.join(fallback_titles)}]{slot_bit}({action_label})"
    return f"unknown({action_label})"


def _is_replace_challenge_kind(kind: object) -> bool:
    return str(kind or "").lower().replace("_", "") == "replacechallenge"


def _snap_chose_passing(snap: dict[str, Any]) -> bool:
    """True when the snapshot's chosen legal-row index was ``passingLegal``."""
    raw_passing = snap.get("passing_legal")
    if raw_passing is None:
        return False
    passing = list(raw_passing)
    try:
        chosen = int(snap["chosen_row_index"])
    except (KeyError, TypeError, ValueError):
        return False
    return 0 <= chosen < len(passing) and bool(passing[chosen])


def apply_post_replace_expected_line(
    summary: dict[str, Any],
    *,
    decisions: list[Any],
    step_scores: list[dict[str, Any]],
) -> None:
    """Retarget per-game ``expected=`` to the menu after a passing bait replace.

    Claim drills open on ``replaceChallenge``; opening ``passingLegal`` is just bait
    discards. Once the coach picks a passing replace, the lesson is the *next*
    decision — rewrite ``expected_moves`` / ``expected_line_scores`` from that snap
    so rank/p pair against the claim line, not the 3-row replace menu.
    No-op when open is not replace, replace was off-path, or there is no follow-up.
    """
    if len(decisions) < 2:
        return
    first = decisions[0]
    second = decisions[1]
    if not isinstance(first, dict) or not isinstance(second, dict):
        return
    if not _is_replace_challenge_kind(first.get("kind")):
        return
    if not _snap_chose_passing(first):
        return
    rewards = second.get("rewards")
    raw_meta = second.get("legal_row_meta")
    raw_passing = second.get("passing_legal")
    if not isinstance(rewards, dict) or raw_meta is None or raw_passing is None:
        return
    formatted = _format_expected_moves(
        rewards=rewards,  # type: ignore[arg-type]
        legal_row_meta=list(raw_meta),
        passing_legal=[bool(flag) for flag in list(raw_passing)],
    )
    if formatted is None:
        return
    count, labels = formatted
    summary["expected_move_count"] = count
    summary["expected_moves"] = labels
    follow_expected: list[Any] | None = None
    for row in step_scores:
        if not isinstance(row, dict):
            continue
        try:
            index = int(row["index"])
        except (KeyError, TypeError, ValueError):
            continue
        if index != 1:
            continue
        scores = row.get("scores")
        if isinstance(scores, dict) and isinstance(scores.get("expected"), list):
            follow_expected = list(scores["expected"])
        break
    if follow_expected is not None:
        summary["expected_line_scores"] = follow_expected
    else:
        summary.pop("expected_line_scores", None)


def _format_expected_moves(
    *,
    rewards: HarnessRewardSnapshotDict,
    legal_row_meta: list[AiLegalChoiceDict],
    passing_legal: list[bool],
) -> tuple[int, list[str]] | None:
    """Total passing-scenario rows and all labels (display sorts by rank; shows best two if many)."""
    if not legal_row_meta:
        return None
    if len(passing_legal) < len(legal_row_meta):
        passing_legal = list(passing_legal) + [False] * (len(legal_row_meta) - len(passing_legal))
    expected_indices = [index for index, passing in enumerate(passing_legal[: len(legal_row_meta)]) if passing]
    if not expected_indices:
        return None
    labels: list[str] = []
    for index in expected_indices:
        row = legal_row_meta[index]
        choice = row["action"] if isinstance(row.get("action"), dict) else row
        labels.append(ScenarioEvalDebug.format_action(choice, rewards=rewards))
    return len(labels), labels


def _abs_xy_label(x: int, y: int) -> str:
    return f"{x},{y}"


def _format_prior_turn_actions(rewards: HarnessRewardSnapshotDict) -> list[str]:
    """Labels for ``rewards.turnActionLog`` already present at seat handoff (``~`` suffix).

    Actor geometry joins ``actorIndex`` → US ``players.playerIndex`` (post-move square).
    Verb is the harness enum **name** (``RUN`` → ``run``); null verb → ``other``.
    """
    raw_log = rewards.get("turnActionLog") or []
    if not raw_log:
        return []
    by_index: dict[int, Any] = {}
    for player in rewards.get("players") or []:
        if not isinstance(player, dict) or player.get("teamRel") != TeamRel.US:
            continue
        try:
            index = int(player["playerIndex"])
        except (KeyError, TypeError, ValueError):
            continue
        by_index[index] = player
    labels: list[str] = []
    for slot in raw_log:
        if not isinstance(slot, dict):
            continue
        typed: HarnessTurnActionLogSlotDict = slot  # type: ignore[assignment]
        try:
            actor_index = int(typed["actorIndex"])
        except (KeyError, TypeError, ValueError):
            continue
        verb = typed.get("verb")
        tag = str(verb).lower() if verb else "other"
        player = by_index.get(actor_index)
        xy = coordinate_xy(player.get("coordinate")) if isinstance(player, dict) else None
        body = _abs_xy_label(*xy) if xy is not None else f"p{actor_index}"
        labels.append(f"{tag}({body})~")
    return labels


def _pitch_player_position_labels(rewards: HarnessRewardSnapshotDict) -> tuple[list[str], list[str]]:
    """Absolute pitch ``x,y`` labels for US / THEM from harness ``rewards.players``."""
    us: list[str] = []
    them: list[str] = []
    for player in rewards.get("players") or []:
        if not isinstance(player, dict):
            continue
        xy = coordinate_xy(player.get("coordinate"))
        if xy is None:
            continue
        label = _abs_xy_label(*xy)
        team_rel = player.get("teamRel")
        if team_rel == TeamRel.US:
            us.append(label)
        elif team_rel == TeamRel.THEM:
            them.append(label)
    return us, them

