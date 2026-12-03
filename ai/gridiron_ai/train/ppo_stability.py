"""Cycle-adaptive PPO stability knobs (lr / n_epochs / target_kl / ent_coef).

Why this exists
---------------
SB3 MaskablePPO does not adapt hypers mid-run. Our catalog ``Discrete(1870)`` +
raised lr can either (a) thrash updates (high approx_kl / clip_fraction) or
(b) peak the policy onto a few favorites (policy entropy collapse). Those are
**opposite** prescriptions — smaller steps vs more exploration — so one shared
``level`` cannot own both.

Two independent axes (same sidecar, same ``observe()`` call):

* ``level`` / KL-lr ladder — “updates are too violent → cut step size”
* ``ent_level`` / ent_coef ladder — “policy is too peaked → raise entropy bonus”

A stem can be high on one and stock on the other. Classic case: ``general`` at
~0.48 nats (summarize ``bad``) with calm KL — bump ``ent_coef`` only, do not
cut lr.

Bands match ``summarize_models`` train-health (ok / watch / bad) so the dashboard
and the controller shout about the same numbers. Sidecar
``{stem}.ppo_stability.json`` keeps the leash across resume.

Chronic first-epoch KL early-stop
---------------------------------
When ``target_kl`` is set, SB3 aborts remaining PPO epochs if approx KL >
1.5×target. Median KL can sit in the *watch* band while ``n_epochs`` is
effectively 1. ``KlEarlyStopStats`` counts those trips so we escalate even when
median health alone would hold.
"""

from __future__ import annotations

import json
from dataclasses import dataclass
from pathlib import Path
from typing import Any

from gridiron_ai.train.persistence.json_io import atomic_write_json

_SUFFIX = ".ppo_stability.json"

# --- summarize_models train-health bands (keep in lockstep with that script) ---
# KL / clip: ok ≤ OK, watch until BAD, bad above BAD.
_KL_OK = 0.02
_KL_BAD = 0.05
_CLIP_OK = 0.05
_CLIP_BAD = 0.2
# Policy entropy in nats (= -SB3 entropy_loss). summarize._policy_entropy_level:
#   bad < 0.5 | watch [0.5, 0.8) | ok [0.8, 2.5] | watch > 2.5 (too flat — we do not
#   auto-cut ent_coef for the high side; only collapse is handled).
_ENTROPY_BAD = 0.5
_ENTROPY_OK = 0.8
# Require two consecutive "good" cycles before relaxing — one lucky quiet cycle
# should not yank the leash while the stem is still bouncing.
_CALM_STREAK_TO_RELAX = 2

# SB3 prints ``Early stopping at step {epoch}`` with 0-based epoch index.
# "Chronic" = most updates in the cycle die at epoch 0 or 1 (≥50%, ≥3 updates).
_EARLY_STOP_CHRONIC_STEP_MAX = 1
_EARLY_STOP_CHRONIC_MIN_UPDATES = 3
_EARLY_STOP_CHRONIC_RATE = 0.5

# KL/lr ladder: TRAINING_ROADMAP § PPO vs SB3 stock → progressively tighter.
# Each tuple is (learning_rate, n_epochs, target_kl).
#   0 stock — our raised lr, full epochs, no KL early-stop
#   1 leash — same lr, fewer epochs + target_kl so SB3 can abort thrash
#   2 cool  — SB3-ish lr
#   3 emergency — very small lr + tighter KL
_LEVELS: tuple[tuple[float, int, float | None], ...] = (
    (1e-3, 10, None),  # 0 — ours stock
    (1e-3, 6, 0.02),  # 1 — KL early-stop + fewer epochs
    (3e-4, 4, 0.02),  # 2 — SB3-ish lr
    (1e-4, 4, 0.015),  # 3 — emergency
)

# Entropy ladder: stock ent_coef 0.005 (intentional vs SB3 0.0 — large Discrete
# peaks fast at 0). Bumps are mild; shaping surgery stays manual if this fails.
# Units are SB3 ``ent_coef`` (weight on +H in the loss), not nats.
_ENT_LEVELS: tuple[float, ...] = (
    0.005,  # 0 — stock
    0.01,  # 1 — mild
    0.02,  # 2 — strong
)


@dataclass(frozen=True)
class PpoKnobs:
    """Resolved MaskablePPO hypers for one train cycle (both ladders folded in)."""

    learning_rate: float
    n_epochs: int
    target_kl: float | None
    ent_coef: float

    def label(self) -> str:
        kl = "None" if self.target_kl is None else f"{self.target_kl:g}"
        return (
            f"lr={self.learning_rate:g} n_epochs={self.n_epochs} target_kl={kl} "
            f"ent_coef={self.ent_coef:g}"
        )


@dataclass
class KlEarlyStopStats:
    """Per-cycle counters from SB3 ``target_kl`` early-stop.

    One ``model.train()`` = one PPO update. ``trips_le1`` counts updates that
    aborted at epoch 0 or 1 — the "leash on but lr still too hot" smell that
    median approx_kl in the watch band cannot see.
    """

    updates: int = 0
    trips: int = 0
    trips_le1: int = 0

    def note_update(self) -> None:
        self.updates += 1

    def note_trip(self, *, step: int) -> None:
        self.trips += 1
        if step <= _EARLY_STOP_CHRONIC_STEP_MAX:
            self.trips_le1 += 1

    @property
    def first_epoch_trip_rate(self) -> float | None:
        if self.updates <= 0:
            return None
        return self.trips_le1 / self.updates

    def is_chronic_first_epoch(self) -> bool:
        """True when most updates abort at epoch 0/1 (need a hotter leash / cooler lr)."""
        rate = self.first_epoch_trip_rate
        if rate is None:
            return False
        return (
            self.updates >= _EARLY_STOP_CHRONIC_MIN_UPDATES
            and rate >= _EARLY_STOP_CHRONIC_RATE
        )


def knobs_for_level(level: int, *, ent_level: int = 0) -> PpoKnobs:
    """Clamp each ladder index independently and fold into one ``PpoKnobs``."""
    idx = max(0, min(int(level), len(_LEVELS) - 1))
    ent_idx = max(0, min(int(ent_level), len(_ENT_LEVELS) - 1))
    lr, epochs, target_kl = _LEVELS[idx]
    return PpoKnobs(
        learning_rate=lr,
        n_epochs=epochs,
        target_kl=target_kl,
        ent_coef=_ENT_LEVELS[ent_idx],
    )


def path_for_stability(save_stem: Path) -> Path:
    """``…/maskable_ppo_selfplay_final.ppo_stability.json`` beside the zip."""
    return Path(str(save_stem) + _SUFFIX)


def _median(values: list[float]) -> float | None:
    """Per-cycle median — one noisy PPO update must not yank the leash."""
    if not values:
        return None
    ordered = sorted(values)
    return ordered[len(ordered) // 2]


def _is_violent(*, approx_kl: float | None, clip_fraction: float | None) -> bool:
    """summarize ``bad`` on either signal → escalate KL/lr ladder."""
    if approx_kl is not None and approx_kl > _KL_BAD:
        return True
    if clip_fraction is not None and clip_fraction > _CLIP_BAD:
        return True
    return False


def _is_calm(*, approx_kl: float | None, clip_fraction: float | None) -> bool:
    """Both signals in summarize ``ok`` (missing signal ≠ calm — do not relax blind)."""
    if approx_kl is None or clip_fraction is None:
        return False
    return approx_kl <= _KL_OK and clip_fraction <= _CLIP_OK


def _entropy_collapsed(policy_entropy: float | None) -> bool:
    """summarize ``bad`` — mass collapsed onto a few catalog cells; raise ent_coef."""
    return policy_entropy is not None and policy_entropy < _ENTROPY_BAD


def _entropy_ok(policy_entropy: float | None) -> bool:
    """At/above summarize ``ok`` floor — safe to start counting toward ent_coef relax."""
    return policy_entropy is not None and policy_entropy >= _ENTROPY_OK


@dataclass
class PpoStabilityController:
    """Per-stem adaptive hypers from one cycle of train-health samples.

    Call ``observe(samples)`` after each train cycle (scenario + full-game
    segments append into the same ``samples`` list). Then ``save`` + push
    ``knobs`` onto the live model via ``_apply_ppo_knobs``.

    Axes (do not merge):
    - ``level`` + ``calm_streak`` — KL / clip violence
    - ``ent_level`` + ``ent_calm_streak`` — policy entropy collapse

    Watch bands hold and **reset** the matching calm streak (a watch cycle does
    not count toward relax). Missing entropy samples leave ``ent_level`` alone.
    """

    level: int = 0
    calm_streak: int = 0
    ent_level: int = 0
    ent_calm_streak: int = 0
    last_approx_kl: float | None = None
    last_clip_fraction: float | None = None
    last_policy_entropy: float | None = None

    @property
    def knobs(self) -> PpoKnobs:
        return knobs_for_level(self.level, ent_level=self.ent_level)

    @classmethod
    def load(cls, save_stem: Path) -> PpoStabilityController:
        """Resume leash from sidecar; corrupt/missing → stock both axes."""
        path = path_for_stability(save_stem)
        if not path.is_file():
            return cls()
        try:
            data = json.loads(path.read_text(encoding="utf-8"))
        except (OSError, json.JSONDecodeError):
            return cls()
        if not isinstance(data, dict):
            return cls()
        return cls(
            level=int(data.get("level") or 0),
            calm_streak=int(data.get("calm_streak") or 0),
            ent_level=int(data.get("ent_level") or 0),
            ent_calm_streak=int(data.get("ent_calm_streak") or 0),
            last_approx_kl=_maybe_float(data.get("last_approx_kl")),
            last_clip_fraction=_maybe_float(data.get("last_clip_fraction")),
            last_policy_entropy=_maybe_float(data.get("last_policy_entropy")),
        )

    def save(self, save_stem: Path) -> None:
        atomic_write_json(
            path_for_stability(save_stem),
            {
                "level": self.level,
                "calm_streak": self.calm_streak,
                "ent_level": self.ent_level,
                "ent_calm_streak": self.ent_calm_streak,
                "last_approx_kl": self.last_approx_kl,
                "last_clip_fraction": self.last_clip_fraction,
                "last_policy_entropy": self.last_policy_entropy,
            },
        )

    def observe(
        self,
        samples: list[dict[str, float]],
        *,
        early_stop: KlEarlyStopStats | None = None,
    ) -> str | None:
        """Update both ladders from one cycle's health samples.

        ``samples`` entries are dicts from ``_ppo_train_health`` (approx_kl,
        clip_fraction, policy_entropy — keys optional per sample). Returns a
        one-line log string, or ``None`` when there was nothing to observe
        (empty cycle / eval-only).
        """
        kl = _median([s["approx_kl"] for s in samples if "approx_kl" in s])
        clip = _median([s["clip_fraction"] for s in samples if "clip_fraction" in s])
        entropy = _median([s["policy_entropy"] for s in samples if "policy_entropy" in s])
        chronic = early_stop.is_chronic_first_epoch() if early_stop is not None else False
        if kl is None and clip is None and entropy is None and not chronic:
            return None
        self.last_approx_kl = kl
        self.last_clip_fraction = clip
        self.last_policy_entropy = entropy
        before = self.level
        before_ent = self.ent_level
        before_knobs = self.knobs
        reason = "health"

        # --- KL / clip axis -------------------------------------------------
        # Violent or chronic early-stop → escalate one level, clear calm streak.
        # Calm ok-band → count toward relax; watch → hold + clear streak.
        if _is_violent(approx_kl=kl, clip_fraction=clip) or chronic:
            self.calm_streak = 0
            if self.level < len(_LEVELS) - 1:
                self.level += 1
            if chronic and not _is_violent(approx_kl=kl, clip_fraction=clip):
                # Median looks "only watch" but SB3 is aborting almost every update.
                reason = "chronic_first_epoch_kl"
            elif chronic:
                reason = "health+chronic_first_epoch_kl"
        elif _is_calm(approx_kl=kl, clip_fraction=clip):
            self.calm_streak += 1
            if self.calm_streak >= _CALM_STREAK_TO_RELAX and self.level > 0:
                self.level -= 1
                self.calm_streak = 0
                reason = "calm"
        else:
            # Watch band (or partial missing): hold level, do not credit calm.
            self.calm_streak = 0

        # --- Entropy axis (independent) -------------------------------------
        ent_reason = self._observe_entropy(entropy)

        early_bit = ""
        if early_stop is not None and early_stop.updates > 0:
            rate = early_stop.first_epoch_trip_rate
            rate_s = "—" if rate is None else f"{rate:.0%}"
            early_bit = (
                f" early_stop_le1={early_stop.trips_le1}/{early_stop.updates} ({rate_s})"
            )

        if self.level == before and self.ent_level == before_ent:
            return (
                f"ppo stability: hold level={self.level} ent_level={self.ent_level} "
                f"({self.knobs.label()}) "
                f"approx_kl={_fmt(kl)} clip_fraction={_fmt(clip)} "
                f"policy_entropy={_fmt(entropy)} "
                f"calm_streak={self.calm_streak} ent_calm_streak={self.ent_calm_streak}"
                f"{early_bit}"
            )
        bits = []
        if self.level != before:
            bits.append(f"level {before}→{self.level} reason={reason}")
        if self.ent_level != before_ent:
            bits.append(f"ent_level {before_ent}→{self.ent_level} reason={ent_reason}")
        return (
            f"ppo stability: {'; '.join(bits)} "
            f"({before_knobs.label()} → {self.knobs.label()}) "
            f"approx_kl={_fmt(kl)} clip_fraction={_fmt(clip)} "
            f"policy_entropy={_fmt(entropy)}{early_bit}"
        )

    def _observe_entropy(self, policy_entropy: float | None) -> str:
        """Entropy-axis step; return a reason token for the log line.

        Why not the KL ladder: cutting lr when entropy is low makes peaking
        *worse* (policy freezes on favorites). We only touch ``ent_coef``.

        Why not soften profile shaping here: shaping is a reward-design choice
        per profile; auto-editing it would hide the real failure mode. ``ent_coef``
        is the stock exploration dial.

        Branches (one reason each):
        - collapse (``bad``) → escalate ``ent_level``, clear ent calm streak
        - ok → credit streak; after 2 ok cycles, drop one ``ent_level``
        - watch / missing → hold; clear streak (watch must not count as ok)
        """
        if _entropy_collapsed(policy_entropy):
            self.ent_calm_streak = 0
            if self.ent_level < len(_ENT_LEVELS) - 1:
                self.ent_level += 1
            return "entropy_collapse"
        if _entropy_ok(policy_entropy):
            self.ent_calm_streak += 1
            if self.ent_calm_streak >= _CALM_STREAK_TO_RELAX and self.ent_level > 0:
                self.ent_level -= 1
                self.ent_calm_streak = 0
                return "entropy_ok"
            return "entropy_ok_hold"
        # watch [0.5, 0.8) or no sample this cycle
        self.ent_calm_streak = 0
        return "entropy_watch"


def _maybe_float(raw: Any) -> float | None:
    if raw is None:
        return None
    try:
        return float(raw)
    except (TypeError, ValueError):
        return None


def _fmt(value: float | None) -> str:
    if value is None:
        return "—"
    return f"{value:.4f}"
