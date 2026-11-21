"""Opening catalog-logit diagnostics and score-bit formatting for scenario eval.

Owner: per-game opening mispick diag + batch ``opening_*`` aggregates / ``expected_p``
format (including prior→current deltas). Episode metrics lines live in ``metrics.py``.
Throwaway turn1 logging stays in ``eval_debug.py``. See ``ai/OWNERSHIP.md``.

Ranks / probs are over this step's legal menu (``legal_row_meta``), scored from
``Discrete(GYM_CATALOG_N)`` logits at each row's ``catalogIndex``.
"""

from __future__ import annotations

from typing import Any

import numpy as np
import torch as th

from gridiron_ai.model.constants import OBS_KEY_SOFT_MASK_LEGAL, SOFT_MASK_LOGIT_BIAS
from gridiron_ai.model.reward import player_by_id, us_ball_carrier
from gridiron_ai.train.api.harness_wire import AiLegalChoiceDict, HarnessRewardSnapshotDict, LegalActionDict


def _masked_softmax(logits: np.ndarray, mask: np.ndarray) -> np.ndarray:
    masked = np.full_like(logits, -1.0e8, dtype=np.float64)
    masked[mask] = logits[mask].astype(np.float64)
    masked = masked - masked.max()
    exp = np.exp(masked)
    exp[~mask] = 0.0
    total = exp.sum()
    if total <= 0.0:
        return np.zeros_like(exp)
    return exp / total


def _snapshot_policy_obs(policy_obs: dict[str, np.ndarray]) -> dict[str, np.ndarray]:
    return {key: np.asarray(value).copy() for key, value in policy_obs.items()}


def ball_carrier_player_index(rewards: HarnessRewardSnapshotDict) -> int | None:
    """US ball-carrier roster ``playerIndex`` from harness rewards, if any."""
    carrier = us_ball_carrier(rewards)
    if carrier is None:
        return None
    return int(carrier["playerIndex"])


def preferred_row_rank(*, logits: np.ndarray, legal_count: int, preferred: np.ndarray) -> dict[str, Any] | None:
    """Best preferred live row by logit rank (1 = argmax). None when no preferred flags."""
    n = int(legal_count)
    if n <= 0:
        return None
    live = np.asarray(logits[:n], dtype=np.float64)
    pref = np.asarray(preferred[:n], dtype=bool)
    pref_idx = np.flatnonzero(pref)
    if pref_idx.size == 0:
        return None
    order = np.argsort(-live)
    ranks = np.empty(n, dtype=np.int32)
    ranks[order] = np.arange(1, n + 1)
    best_i = int(pref_idx[np.argmin(ranks[pref_idx])])
    argmax_i = int(order[0])
    return {
        "best_rank": int(ranks[best_i]),
        "best_index": best_i,
        "n_preferred": int(pref_idx.size),
        "legal_count": n,
        "argmax_index": argmax_i,
        "logit_gap": float(live[argmax_i] - live[best_i]),
    }


def snapshot_opening_mispick(
    *,
    rewards: HarnessRewardSnapshotDict,
    policy_obs: dict[str, np.ndarray],
    passing_legal: list[bool],
    soft_mask_legal: list[bool],
    legal_row_meta: list[AiLegalChoiceDict],
    chosen_row_index: int,
    chosen_label: str,
) -> dict[str, Any]:
    """Frozen decision state for ``diagnose_opening_mispick`` after the episode."""
    return {
        "policy_obs": _snapshot_policy_obs(policy_obs),
        "rewards": rewards,
        "passing_legal": np.asarray(passing_legal, dtype=np.int8).copy(),
        "soft_mask_legal": np.asarray(soft_mask_legal, dtype=np.int8).copy(),
        "legal_row_meta": list(legal_row_meta),
        "chosen_row_index": int(chosen_row_index),
        "chosen_label": chosen_label,
    }


def _rank_by_index_from_probs(probs: np.ndarray) -> dict[int, tuple[int, float]]:
    """Map legal-row index → (1-based rank, p) from a dense menu probability vector."""
    if probs.size == 0:
        return {}
    order = np.argsort(-probs)
    return {int(idx): (rank, float(probs[idx])) for rank, idx in enumerate(order, start=1)}


def diagnose_opening_mispick(
    policy: Any,
    snapshot: dict[str, Any],
    *,
    all_rows: bool = False,
) -> dict[str, Any]:
    """Score the opening legal menu (plain vs soft-mask-biased) at the mispick.

    Hot path (``all_rows=False``): chosen + PASS aggregates + slim top/carrier bits — no
    per-legal ``format_action`` labels. Full annotated ``ranked_rows`` only when
    ``all_rows`` (``--super-verbose`` mispick menu).
    """
    policy.set_training_mode(False)
    obs_tensor, _ = policy.obs_to_tensor(snapshot["policy_obs"])
    with th.no_grad():
        _values, logits_t = policy.board_and_catalog_logits(obs_tensor)
    catalog_logits = logits_t[0].detach().cpu().numpy().astype(np.float64)

    legal_row_meta = list(snapshot["legal_row_meta"] or [])
    legal_count = len(legal_row_meta)
    soft_mask = np.asarray(snapshot["soft_mask_legal"][:legal_count], dtype=bool)
    passing = np.asarray(snapshot["passing_legal"][:legal_count], dtype=bool)
    chosen_i = int(snapshot["chosen_row_index"])
    rewards = snapshot["rewards"]

    catalog_idxs = np.asarray(
        [int(row["catalogIndex"]) for row in legal_row_meta],
        dtype=np.int64,
    )
    if catalog_idxs.size and (
        catalog_idxs.min() < 0 or catalog_idxs.max() >= catalog_logits.shape[0]
    ):
        raise RuntimeError(
            f"catalogIndex out of range for logits width {catalog_logits.shape[0]}: "
            f"min={int(catalog_idxs.min())} max={int(catalog_idxs.max())}"
        )

    mask = np.zeros(catalog_logits.shape[0], dtype=bool)
    if legal_count:
        mask[catalog_idxs] = True
    # Forward logits already include obs soft-mask bias when strength>0 and flags packed.
    # Strip whatever was in obs, then re-apply server per-row flags for plain vs biased.
    acting_catalog = catalog_logits
    obs_soft_src = snapshot["policy_obs"].get(OBS_KEY_SOFT_MASK_LEGAL)
    obs_soft = np.zeros(catalog_logits.shape[0], dtype=bool)
    if obs_soft_src is not None:
        obs_soft = np.asarray(obs_soft_src).reshape(-1)[: catalog_logits.shape[0]] > 0
    plain_catalog = acting_catalog.copy()
    plain_catalog[obs_soft] -= SOFT_MASK_LOGIT_BIAS
    biased_catalog = plain_catalog.copy()
    if legal_count:
        biased_catalog[catalog_idxs[soft_mask]] += SOFT_MASK_LOGIT_BIAS
    prob_plain_cat = _masked_softmax(plain_catalog, mask)
    prob_biased_cat = _masked_softmax(biased_catalog, mask)
    acting_biased = bool(obs_soft.any())

    # Dense menu views (length = legal_count) for rank / preferred helpers.
    acting = (
        acting_catalog[catalog_idxs] if legal_count else np.zeros(0, dtype=np.float64)
    )
    plain = plain_catalog[catalog_idxs] if legal_count else np.zeros(0, dtype=np.float64)
    prob_plain = (
        prob_plain_cat[catalog_idxs] if legal_count else np.zeros(0, dtype=np.float64)
    )
    prob_biased = (
        prob_biased_cat[catalog_idxs] if legal_count else np.zeros(0, dtype=np.float64)
    )

    def _row_action(index: int) -> LegalActionDict:
        if 0 <= index < len(legal_row_meta):
            row = legal_row_meta[index]
            action = row["action"] if isinstance(row.get("action"), dict) else row
            if isinstance(action, dict):
                return action  # type: ignore[return-value]
        return {"id": "", "kind": "?"}

    def _row_kind(index: int) -> str:
        return str(_row_action(index).get("kind") or "?")

    def _row_actor(index: int) -> int:
        action = _row_action(index)
        player_id = action.get("playerId")
        if not isinstance(player_id, str):
            return 0
        player = player_by_id(rewards, player_id)
        if player is None:
            return 0
        return int(player["playerIndex"])

    chosen_ok = 0 <= chosen_i < legal_count
    # Ranks / gap use acting logits (what deterministic predict actually ranked).
    order = np.argsort(-acting) if legal_count else np.zeros(0, dtype=np.int64)
    ranks = np.empty(legal_count, dtype=np.int32)
    if legal_count:
        ranks[order] = np.arange(1, legal_count + 1)

    expected_rank = preferred_row_rank(logits=acting, legal_count=legal_count, preferred=passing)
    soft_rank = preferred_row_rank(logits=acting, legal_count=legal_count, preferred=soft_mask)

    p_key = "p_biased" if acting_biased else "p_plain"
    # Same order as ``_format_expected_moves`` labels; display sorts by rank and keeps the best.
    passing_indices = [int(index) for index in np.flatnonzero(passing)]
    expected_rows = [
        {
            "index": index,
            "rank": int(ranks[index]),
            "p": float(prob_biased[index] if acting_biased else prob_plain[index]),
            "logit": float(acting[index]),
        }
        for index in passing_indices
    ]

    # Slim top / carrier — kinds only (no format_action); enough for policy_diag.
    acting_probs = prob_biased if acting_biased else prob_plain
    top_order = np.argsort(-acting_probs) if legal_count else np.zeros(0, dtype=np.int64)
    top_rows = [
        {
            "kind": _row_kind(int(idx)),
            "p_plain": float(prob_plain[int(idx)]),
            "p_biased": float(prob_biased[int(idx)]),
        }
        for idx in top_order[:6]
    ]
    carrier = ball_carrier_player_index(rewards)
    carrier_kinds: dict[str, dict[str, float]] = {}
    if carrier is not None:
        for index in range(legal_count):
            if _row_actor(index) != carrier:
                continue
            kind = _row_kind(index)
            bucket = carrier_kinds.setdefault(kind, {"p_plain": 0.0, "p_biased": 0.0})
            bucket["p_plain"] = max(bucket["p_plain"], float(prob_plain[index]))
            bucket["p_biased"] = max(bucket["p_biased"], float(prob_biased[index]))

    ranked_rows: list[dict[str, Any]] | None = None
    if all_rows and legal_count:
        from gridiron_ai.debug.eval_debug import ScenarioEvalDebug

        # Acting order (same as former full-menu sort).
        ranked_rows = []
        for rank, raw_index in enumerate(top_order, start=1):
            index = int(raw_index)
            action = _row_action(index)
            ranked_rows.append(
                {
                    "index": index,
                    "catalog_index": int(catalog_idxs[index]),
                    "actor": _row_actor(index),
                    "kind": _row_kind(index),
                    "label": ScenarioEvalDebug.format_action(
                        action,
                        rewards=rewards,
                        expected_move=bool(passing[index]),
                    ),
                    "p_plain": float(prob_plain[index]),
                    "p_biased": float(prob_biased[index]),
                    "logit": float(plain[index]),
                    "logit_acting": float(acting[index]),
                    "soft_mask": bool(soft_mask[index]),
                    "passing": bool(passing[index]),
                    "rank": rank,
                }
            )

    return {
        "chosen": snapshot.get("chosen_label"),
        "chosen_row": {
            "index": chosen_i,
            "actor": _row_actor(chosen_i) if chosen_ok else None,
            "kind": _row_kind(chosen_i) if chosen_ok else None,
            "rank": int(ranks[chosen_i]) if chosen_ok else None,
            "p_plain": float(prob_plain[chosen_i]) if chosen_ok else 0.0,
            "p_biased": float(prob_biased[chosen_i]) if chosen_ok else 0.0,
            "soft_mask": bool(soft_mask[chosen_i]) if chosen_ok else False,
            "passing": bool(passing[chosen_i]) if chosen_ok else False,
        },
        "expected_rank": expected_rank,
        "expected_rows": expected_rows,
        "soft_rank": soft_rank,
        "ball_carrier_player_index": carrier,
        "carrier_kind_mass": carrier_kinds,
        "top_rows": top_rows,
        "ranked_rows": ranked_rows,
        "plain_rank_by_index": _rank_by_index_from_probs(prob_plain),
        "acting_biased": acting_biased,
        "soft_mask_bias": SOFT_MASK_LOGIT_BIAS,
        "legal_count": legal_count,
        "passing_row_count": int(passing.sum()),
        "soft_mask_row_count": int(soft_mask.sum()),
        "opening_move_scores": {
            "chosen": (
                {
                    "rank": int(ranks[chosen_i]),
                    "p": float(prob_biased[chosen_i] if acting_biased else prob_plain[chosen_i]),
                    "logit": float(acting[chosen_i]),
                }
                if chosen_ok
                else None
            ),
            "expected": expected_rows,
            # Preferred-set summary (PASS rows) for drill aggregates — same shape as policy_diag.
            "expected_pref": expected_rank,
            "p_key": p_key,
        },
    }


def format_step_reward(reward: float) -> str:
    """Always-signed step reward for turn1 / expected annotations."""
    return f"{float(reward):+.3g}"


def best_passing_p(scores: dict[str, Any] | None) -> float | None:
    """Highest ``p`` among scored ``passingLegal`` / expected rows (None when empty)."""
    if not isinstance(scores, dict):
        return None
    expected = scores.get("expected")
    if not isinstance(expected, list) or not expected:
        return None
    values: list[float] = []
    for row in expected:
        if isinstance(row, dict) and row.get("p") is not None:
            values.append(float(row["p"]))
    return max(values) if values else None


def annotate_move_label(
    label: str,
    score: dict[str, Any] | None = None,
    *,
    reward: float | None = None,
    pass_p: float | None = None,
) -> str:
    """Append ``rank=`` / ``p=`` / ``pass=`` / ``reward=`` bits when present.

    ``pass=`` is best-passing menu mass (no rank — #1 in the preferred set by definition).
    """
    bits: list[str] = []
    if score is not None and score.get("rank") is not None:
        bits.append(f"rank={int(score['rank'])}")
        bits.append(f"p={float(score.get('p') or 0.0):.3f}")
    if pass_p is not None:
        bits.append(f"pass={float(pass_p):.3f}")
    if reward is not None:
        bits.append(f"reward={format_step_reward(reward)}")
    if not bits:
        return label
    return f"{label} [{' '.join(bits)}]"


def _mean(values: list[float]) -> float | None:
    if not values:
        return None
    return float(sum(values) / len(values))


def _aggregate_one_move_scores(scores: dict[str, Any]) -> dict[str, float | None]:
    """Slim means for one decision's ``opening_move_scores`` blob (single game)."""
    expected_mean: float | None = None
    expected_best: float | None = None
    expected_best_rank: float | None = None
    chosen_p: float | None = None
    legal_count: float | None = None
    n_preferred: float | None = None
    logit_gap: float | None = None
    expected = scores.get("expected") or []
    if isinstance(expected, list) and expected:
        ps = [float(row["p"]) for row in expected if isinstance(row, dict) and row.get("p") is not None]
        ranks = [
            float(row["rank"])
            for row in expected
            if isinstance(row, dict) and row.get("rank") is not None
        ]
        if ps:
            expected_mean = sum(ps) / len(ps)
            expected_best = max(ps)
        if ranks:
            expected_best_rank = min(ranks)
    pref = scores.get("expected_pref")
    if isinstance(pref, dict):
        if pref.get("legal_count") is not None:
            legal_count = float(pref["legal_count"])
        if pref.get("n_preferred") is not None:
            n_preferred = float(pref["n_preferred"])
        if pref.get("logit_gap") is not None:
            logit_gap = float(pref["logit_gap"])
        if pref.get("best_rank") is not None and expected_best_rank is None:
            expected_best_rank = float(pref["best_rank"])
    chosen = scores.get("chosen")
    if isinstance(chosen, dict) and chosen.get("p") is not None:
        chosen_p = float(chosen["p"])
    return {
        "opening_expected_p_mean": expected_mean,
        "opening_expected_p_best_mean": expected_best,
        "opening_chosen_p_mean": chosen_p,
        "opening_expected_rank_best_mean": expected_best_rank,
        "opening_expected_legal_count_mean": legal_count,
        "opening_expected_n_preferred_mean": n_preferred,
        "opening_expected_logit_gap_mean": logit_gap,
    }


def aggregate_opening_move_scores(episodes: list[dict[str, Any]]) -> dict[str, float | None]:
    """Batch means from per-game ``opening_move_scores`` (None when no scored openings).

    ``opening_*`` tracks the **first player-action** decision (legacy). Prefer
    ``decision_steps`` when drills have replace → RPA → … sequences.
    """
    expected_means: list[float] = []
    expected_bests: list[float] = []
    chosen_ps: list[float] = []
    expected_best_ranks: list[float] = []
    legal_counts: list[float] = []
    n_preferreds: list[float] = []
    logit_gaps: list[float] = []
    for episode in episodes:
        scores = episode.get("opening_move_scores")
        if not isinstance(scores, dict):
            continue
        one = _aggregate_one_move_scores(scores)
        if one["opening_expected_p_mean"] is not None:
            expected_means.append(float(one["opening_expected_p_mean"]))
        if one["opening_expected_p_best_mean"] is not None:
            expected_bests.append(float(one["opening_expected_p_best_mean"]))
        if one["opening_chosen_p_mean"] is not None:
            chosen_ps.append(float(one["opening_chosen_p_mean"]))
        if one["opening_expected_rank_best_mean"] is not None:
            expected_best_ranks.append(float(one["opening_expected_rank_best_mean"]))
        if one["opening_expected_legal_count_mean"] is not None:
            legal_counts.append(float(one["opening_expected_legal_count_mean"]))
        if one["opening_expected_n_preferred_mean"] is not None:
            n_preferreds.append(float(one["opening_expected_n_preferred_mean"]))
        if one["opening_expected_logit_gap_mean"] is not None:
            logit_gaps.append(float(one["opening_expected_logit_gap_mean"]))
    return {
        "opening_expected_p_mean": _mean(expected_means),
        "opening_expected_p_best_mean": _mean(expected_bests),
        "opening_chosen_p_mean": _mean(chosen_ps),
        "opening_expected_rank_best_mean": _mean(expected_best_ranks),
        "opening_expected_legal_count_mean": _mean(legal_counts),
        "opening_expected_n_preferred_mean": _mean(n_preferreds),
        "opening_expected_logit_gap_mean": _mean(logit_gaps),
    }


def aggregate_decision_steps(episodes: list[dict[str, Any]]) -> list[dict[str, Any]]:
    """Per-index batch means from ``decision_step_scores`` (opening-turn decisions).

    Each entry: ``index``, modal ``kind``, plus the same ``opening_*`` fields as a
    single-step aggregate. Empty when no episode recorded multi/single step scores.
    """
    by_index: dict[int, list[dict[str, Any]]] = {}
    for episode in episodes:
        steps = episode.get("decision_step_scores")
        if not isinstance(steps, list):
            continue
        for step in steps:
            if not isinstance(step, dict):
                continue
            try:
                index = int(step["index"])
            except (KeyError, TypeError, ValueError):
                continue
            by_index.setdefault(index, []).append(step)
    out: list[dict[str, Any]] = []
    for index in sorted(by_index):
        rows = by_index[index]
        kinds = [str(row.get("kind") or "?") for row in rows]
        kind = max(set(kinds), key=kinds.count) if kinds else "?"
        score_eps = [{"opening_move_scores": row.get("scores")} for row in rows if isinstance(row.get("scores"), dict)]
        means = aggregate_opening_move_scores(score_eps)
        out.append({"index": index, "kind": kind, **means})
    return out


_OPENING_SCORE_KEYS = (
    "opening_expected_p_mean",
    "opening_expected_p_best_mean",
    "opening_chosen_p_mean",
    "opening_expected_rank_best_mean",
    "opening_expected_legal_count_mean",
    "opening_expected_n_preferred_mean",
    "opening_expected_logit_gap_mean",
)


def opening_score_fields(stats: dict[str, Any]) -> dict[str, float | None]:
    """Four opening aggregates from ``stats``, or recompute from ``episodes_raw``."""
    if any(stats.get(key) is not None for key in _OPENING_SCORE_KEYS):
        return {key: (float(stats[key]) if stats.get(key) is not None else None) for key in _OPENING_SCORE_KEYS}
    raw = stats.get("episodes_raw")
    if isinstance(raw, list) and raw:
        return aggregate_opening_move_scores(raw)
    return {key: None for key in _OPENING_SCORE_KEYS}


def fmt_metric_delta(before: float | None, after: float | None, *, digits: int = 3) -> str | None:
    """``0.300→0.400`` when ``before`` is set, else ``0.400``; ``None`` if after missing."""
    if after is None:
        return None
    if before is None:
        return f"{after:.{digits}f}"
    return f"{before:.{digits}f}→{after:.{digits}f}"


def _fmt_rank_trail(ranks: list[float]) -> str | None:
    """``18.8`` or ``20.5→19.5→20.1→18.8`` (oldest→newest)."""
    if not ranks:
        return None
    return "→".join(f"{rank:.1f}" for rank in ranks)


def _format_one_step_score_bits(
    step: dict[str, Any],
    *,
    prior_step: dict[str, Any] | None = None,
    rank_history: list[float] | None = None,
) -> str:
    """``expected: … first_p=…`` for one step dict (no leading space); empty if no expected."""
    fields = opening_score_fields(step)
    prior_fields = opening_score_fields(prior_step) if prior_step is not None else None

    def _f(key: str) -> float | None:
        return fields.get(key)

    def _p(key: str) -> float | None:
        return None if prior_fields is None else prior_fields.get(key)

    p_after = _f("opening_expected_p_best_mean")
    rank_after = _f("opening_expected_rank_best_mean")
    legal_after = _f("opening_expected_legal_count_mean")
    n_after = _f("opening_expected_n_preferred_mean")
    gap_after = _f("opening_expected_logit_gap_mean")
    p_before = _p("opening_expected_p_best_mean")
    rank_before = _p("opening_expected_rank_best_mean")
    gap_before = _p("opening_expected_logit_gap_mean")
    has_expected = any(
        v is not None
        for v in (p_after, rank_after, legal_after, n_after, gap_after, p_before, rank_before)
    ) or bool(rank_history)
    if not has_expected:
        return ""
    expected_parts: list[str] = []
    if rank_history:
        trail_ranks = [float(r) for r in rank_history if r is not None][-4:]
    else:
        trail_ranks = [r for r in (rank_before, rank_after) if r is not None]
    head = _fmt_rank_trail(trail_ranks)
    if head is not None:
        expected_parts.append(head)
    if n_after is not None and legal_after is not None:
        expected_parts.append(f"(n={n_after:.0f}/{legal_after:.0f})")
    elif n_after is not None:
        expected_parts.append(f"(n={n_after:.0f})")
    p_rendered = fmt_metric_delta(p_before, p_after, digits=3)
    if p_rendered is not None:
        expected_parts.append(f"p={p_rendered}")
    gap_rendered = fmt_metric_delta(gap_before, gap_after, digits=2)
    if gap_rendered is not None:
        # Leading sign on the single-value form (matches policy_diag).
        if gap_before is None and gap_after is not None:
            gap_rendered = f"{gap_after:+.2f}"
        expected_parts.append(f"logit_gap={gap_rendered}")
    bits: list[str] = []
    if expected_parts:
        bits.append(f"expected: {' '.join(expected_parts)}")
    first_rendered = fmt_metric_delta(_p("opening_chosen_p_mean"), _f("opening_chosen_p_mean"), digits=3)
    if first_rendered is not None:
        bits.append(f"first_p={first_rendered}")
    return " ".join(bits)


def _decision_steps_for_strip(steps: list[Any]) -> list[dict[str, Any]]:
    """Pick the lesson decision (+ optional follow-up), not the full s0…sN chain.

    Claim drills often open on replaceChallenge then a long RPA sequence. Prefer the first
    non-replace step that has expected-row scores; include at most one following step.
    If every step is replace (or none have expected), fall back to the first two steps.
    """
    parsed: list[dict[str, Any]] = []
    for step in steps:
        if isinstance(step, dict) and step.get("index") is not None:
            parsed.append(step)
    if len(parsed) < 2:
        return parsed

    def _has_expected(step: dict[str, Any]) -> bool:
        return any(
            step.get(key) is not None
            for key in (
                "opening_expected_p_best_mean",
                "opening_expected_rank_best_mean",
                "opening_expected_n_preferred_mean",
            )
        )

    non_replace = [
        step
        for step in parsed
        if str(step.get("kind") or "").lower() not in {"replacechallenge", "replace_challenge"}
    ]
    focus_pool = non_replace or parsed
    focus = next((step for step in focus_pool if _has_expected(step)), focus_pool[0])
    focus_index = parsed.index(focus)
    chosen = [focus]
    if focus_index + 1 < len(parsed):
        chosen.append(parsed[focus_index + 1])
    return chosen


def format_decision_step_bits(
    stats: dict[str, Any],
    *,
    prior: dict[str, Any] | None = None,
) -> str:
    """Multi-step strip `` s1=run expected: …; s2=…`` when ≥2 steps (lesson slice only).

    Single-step (or absent) returns empty — callers keep the legacy opening strip.
    Prior is matched by ``index`` when present (latest-only when no prior step).
    Prints the important non-replace decision plus at most one follow-up — not s0…s6.
    """
    steps = stats.get("decision_steps")
    if not isinstance(steps, list) or len(steps) < 2:
        return ""
    prior_by_index: dict[int, dict[str, Any]] = {}
    if prior is not None:
        prior_steps = prior.get("decision_steps")
        if isinstance(prior_steps, list):
            for row in prior_steps:
                if isinstance(row, dict) and row.get("index") is not None:
                    try:
                        prior_by_index[int(row["index"])] = row
                    except (TypeError, ValueError):
                        continue
    parts: list[str] = []
    for step in _decision_steps_for_strip(steps):
        try:
            index = int(step["index"])
        except (KeyError, TypeError, ValueError):
            continue
        kind = str(step.get("kind") or "?")
        body = _format_one_step_score_bits(step, prior_step=prior_by_index.get(index))
        if body:
            parts.append(f"s{index}={kind} {body}")
        else:
            chosen = step.get("opening_chosen_p_mean")
            if chosen is not None:
                parts.append(f"s{index}={kind} first_p={float(chosen):.3f}")
            else:
                parts.append(f"s{index}={kind}")
    return (" " + "; ".join(parts)) if parts else ""


def format_opening_score_bits(
    stats: dict[str, Any],
    *,
    prior: dict[str, Any] | None = None,
    rank_history: list[float] | None = None,
) -> str:
    """Compact opening strip, or multi-step ``s0=…; s1=…`` when ``decision_steps`` has ≥2.

    Legacy single-decision form: `` expected: 20.5→…→18.8 (n=1/145) p=… logit_gap=… first_p=…``.
    Rank uses ``rank_history`` when provided (up to 4, oldest→newest, includes current);
    otherwise falls back to prior→current or current alone. ``n=pref/legal`` is latest-only.
    ``p`` / ``logit_gap`` / ``first_p`` stay prior→current. Omits the strip when neither side
    has expected-row scores — chosen-only ``first_p`` alone is noise.

    When ``decision_steps`` has two or more entries (replace → RPA → …), that multi-step
    strip replaces the single expected/first_p line. Legacy ``opening_*`` fields stay on
    stats for STUCK / trends (first player-action).
    """
    multi = format_decision_step_bits(stats, prior=prior)
    if multi:
        return multi
    body = _format_one_step_score_bits(stats, prior_step=prior, rank_history=rank_history)
    return (" " + body) if body else ""


def format_opening_mispick_diag(diag: dict[str, Any]) -> str:
    """Summary line after ``turn1=``; optional full ranked menu when ``ranked_rows`` present.

    Soft-mask bits (``soft_best``, ``sm=N/M``, ``p=(…sm)``) only when acting logits were
    soft-mask-biased (``acting_biased`` / episode_mode=TRAIN). Eval still has soft-mask
    *flags* on rows — that alone must not print soft bits.
    """
    if diag.get("error"):
        return f"\n            policy_diag=error:{diag['error']}"
    chosen = diag.get("chosen_row") or {}
    soft_masking = bool(diag.get("acting_biased"))
    sm_rows = int(diag.get("soft_mask_row_count") or 0)
    p_plain = float(chosen.get("p_plain", 0))
    p_bit = (
        f"p={p_plain:.3f}({float(chosen.get('p_biased', 0)):.3f}sm)"
        if soft_masking
        else f"p={p_plain:.3f}"
    )
    parts = [
        f"picked={diag.get('chosen')}",
        f"kind={chosen.get('kind')}",
        f"rank={chosen.get('rank')}/{diag.get('legal_count')}",
        p_bit,
    ]
    expected = diag.get("expected_rank")
    if expected is not None:
        parts.append(
            f"expected_best={expected['best_rank']}/{expected['legal_count']}"
            f"(n={expected['n_preferred']} logit_gap={expected['logit_gap']:+.2f})"
        )
    soft = diag.get("soft_rank")
    legal_rows = diag.get("legal_count")
    if soft_masking and soft is not None:
        parts.append(
            f"soft_best={soft['best_rank']}/{soft['legal_count']}"
            f"(n={soft['n_preferred']} logit_gap={soft['logit_gap']:+.2f})"
        )
    if soft_masking and legal_rows is not None:
        parts.append(f"sm={sm_rows}/{legal_rows}")
    if soft_masking and chosen.get("soft_mask"):
        parts.append("picked_sm")
    if chosen.get("passing"):
        parts.append("picked_pass")
    carrier = diag.get("ball_carrier_player_index")
    masses = diag.get("carrier_kind_mass") or {}
    if carrier is not None and masses:
        kind_bits = []
        for kind in ("sidestep", "run", "block", "mark", "throw"):
            if kind in masses:
                m = masses[kind]
                kind_bits.append(f"{kind}={m['p_plain']:.2f}/{m['p_biased']:.2f}")
        if kind_bits:
            parts.append(f"carrier_p{carrier}:" + ",".join(kind_bits))
    top = diag.get("top_rows") or []
    if top:
        leader = top[0]
        parts.append(f"top={leader['kind']}@{leader['p_plain']:.2f}")
    out = "\n            policy_diag=" + " ".join(parts)
    ranked = diag.get("ranked_rows") or []
    if not ranked:
        return out
    acting_biased = bool(diag.get("acting_biased"))
    chosen_index = chosen.get("index")
    lines = [out, "\n            policy_menu="]
    for row in ranked:
        flags: list[str] = []
        if row.get("passing"):
            flags.append("*")
        if row.get("soft_mask"):
            flags.append("sm")
        if chosen_index is not None and row.get("index") == chosen_index:
            flags.append("<<<")
        flag_bit = f" {' '.join(flags)}" if flags else ""
        p_act = row["p_biased"] if acting_biased else row["p_plain"]
        lines.append(
            f"\n              #{row['rank']} idx={row['index']} {row.get('label') or row.get('kind')} "
            f"p={p_act:.4f} plain={row['p_plain']:.4f} sm={row['p_biased']:.4f} "
            f"logit={row.get('logit_acting', row.get('logit', 0)):.3f}{flag_bit}"
        )
    return "".join(lines)
