"""Cycle-adaptive PPO stability knobs (lr / n_epochs / target_kl).

Reads the same health bands ``summarize_models`` shouts about (approx_kl, clip_fraction).
After each train cycle: escalate when updates look violent, ease back toward stock after
consecutive calm cycles. Persists beside the checkpoint stem so resume keeps the leash.

Also escalates when SB3 KL early-stop fires at epoch 0/1 on most PPO updates in the
cycle (median KL can sit in the watch band while ``n_epochs`` is effectively 1).
"""

from __future__ import annotations

import json
from dataclasses import dataclass
from pathlib import Path
from typing import Any

from gridiron_ai.train.persistence.json_io import atomic_write_json

_SUFFIX = ".ppo_stability.json"

# Match summarize_models train-health bands (ok / watch / bad).
_KL_OK = 0.02
_KL_BAD = 0.05
_CLIP_OK = 0.05
_CLIP_BAD = 0.2
_CALM_STREAK_TO_RELAX = 2
# Chronic first-epoch trip: SB3 prints ``Early stopping at step {epoch}`` (0-based).
_EARLY_STOP_CHRONIC_STEP_MAX = 1
_EARLY_STOP_CHRONIC_MIN_UPDATES = 3
_EARLY_STOP_CHRONIC_RATE = 0.5

# Stock knobs (TRAINING_ROADMAP § PPO vs SB3 stock) → progressively tighter when violent.
_LEVELS: tuple[tuple[float, int, float | None], ...] = (
    (1e-3, 10, None),  # 0 — ours stock
    (1e-3, 6, 0.02),  # 1 — KL early-stop + fewer epochs
    (3e-4, 4, 0.02),  # 2 — SB3-ish lr
    (1e-4, 4, 0.015),  # 3 — emergency
)


@dataclass(frozen=True)
class PpoKnobs:
    """Live MaskablePPO stability knobs for one train cycle."""

    learning_rate: float
    n_epochs: int
    target_kl: float | None

    def label(self) -> str:
        kl = "None" if self.target_kl is None else f"{self.target_kl:g}"
        return f"lr={self.learning_rate:g} n_epochs={self.n_epochs} target_kl={kl}"


@dataclass
class KlEarlyStopStats:
    """Per-cycle counts from SB3 ``target_kl`` early-stop (one ``train()`` = one update)."""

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
        """True when most updates abort at epoch 0/1 (leash on, lr still too hot)."""
        rate = self.first_epoch_trip_rate
        if rate is None:
            return False
        return (
            self.updates >= _EARLY_STOP_CHRONIC_MIN_UPDATES
            and rate >= _EARLY_STOP_CHRONIC_RATE
        )


def knobs_for_level(level: int) -> PpoKnobs:
    """Clamp ``level`` into the ladder and return knobs."""
    idx = max(0, min(int(level), len(_LEVELS) - 1))
    lr, epochs, target_kl = _LEVELS[idx]
    return PpoKnobs(learning_rate=lr, n_epochs=epochs, target_kl=target_kl)


def path_for_stability(save_stem: Path) -> Path:
    """``…/maskable_ppo_selfplay_final.ppo_stability.json`` beside the zip."""
    return Path(str(save_stem) + _SUFFIX)


def _median(values: list[float]) -> float | None:
    if not values:
        return None
    ordered = sorted(values)
    return ordered[len(ordered) // 2]


def _is_violent(*, approx_kl: float | None, clip_fraction: float | None) -> bool:
    if approx_kl is not None and approx_kl > _KL_BAD:
        return True
    if clip_fraction is not None and clip_fraction > _CLIP_BAD:
        return True
    return False


def _is_calm(*, approx_kl: float | None, clip_fraction: float | None) -> bool:
    """Both signals in summarize ``ok`` bands (missing signal does not count as calm)."""
    if approx_kl is None or clip_fraction is None:
        return False
    return approx_kl <= _KL_OK and clip_fraction <= _CLIP_OK


@dataclass
class PpoStabilityController:
    """Escalates / relaxes PPO knobs from per-cycle train-health medians."""

    level: int = 0
    calm_streak: int = 0
    last_approx_kl: float | None = None
    last_clip_fraction: float | None = None

    @property
    def knobs(self) -> PpoKnobs:
        return knobs_for_level(self.level)

    @classmethod
    def load(cls, save_stem: Path) -> PpoStabilityController:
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
            last_approx_kl=_maybe_float(data.get("last_approx_kl")),
            last_clip_fraction=_maybe_float(data.get("last_clip_fraction")),
        )

    def save(self, save_stem: Path) -> None:
        atomic_write_json(
            path_for_stability(save_stem),
            {
                "level": self.level,
                "calm_streak": self.calm_streak,
                "last_approx_kl": self.last_approx_kl,
                "last_clip_fraction": self.last_clip_fraction,
            },
        )

    def observe(
        self,
        samples: list[dict[str, float]],
        *,
        early_stop: KlEarlyStopStats | None = None,
    ) -> str | None:
        """Update level from one cycle's train-health samples. Returns a log line or None."""
        kl = _median([s["approx_kl"] for s in samples if "approx_kl" in s])
        clip = _median([s["clip_fraction"] for s in samples if "clip_fraction" in s])
        chronic = early_stop.is_chronic_first_epoch() if early_stop is not None else False
        if kl is None and clip is None and not chronic:
            return None
        self.last_approx_kl = kl
        self.last_clip_fraction = clip
        before = self.level
        before_knobs = self.knobs
        reason = "health"

        if _is_violent(approx_kl=kl, clip_fraction=clip) or chronic:
            self.calm_streak = 0
            if self.level < len(_LEVELS) - 1:
                self.level += 1
            if chronic and not _is_violent(approx_kl=kl, clip_fraction=clip):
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
            self.calm_streak = 0

        early_bit = ""
        if early_stop is not None and early_stop.updates > 0:
            rate = early_stop.first_epoch_trip_rate
            rate_s = "—" if rate is None else f"{rate:.0%}"
            early_bit = (
                f" early_stop_le1={early_stop.trips_le1}/{early_stop.updates} ({rate_s})"
            )

        if self.level == before:
            return (
                f"ppo stability: hold level={self.level} ({self.knobs.label()}) "
                f"approx_kl={_fmt(kl)} clip_fraction={_fmt(clip)} "
                f"calm_streak={self.calm_streak}{early_bit}"
            )
        return (
            f"ppo stability: level {before}→{self.level} "
            f"({before_knobs.label()} → {self.knobs.label()}) "
            f"reason={reason} approx_kl={_fmt(kl)} clip_fraction={_fmt(clip)}{early_bit}"
        )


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
