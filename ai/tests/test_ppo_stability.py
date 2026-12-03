"""Cycle-adaptive PPO stability ladder."""

from __future__ import annotations

from pathlib import Path

from gridiron_ai.train.ppo_stability import (
    KlEarlyStopStats,
    PpoStabilityController,
    knobs_for_level,
)


def test_knobs_ladder_clamps() -> None:
    assert knobs_for_level(0).n_epochs == 10
    assert knobs_for_level(0).target_kl is None
    assert knobs_for_level(0).ent_coef == 0.005
    assert knobs_for_level(1).target_kl == 0.02
    assert knobs_for_level(2).learning_rate == 3e-4
    assert knobs_for_level(99).n_epochs == knobs_for_level(3).n_epochs
    assert knobs_for_level(0, ent_level=1).ent_coef == 0.01
    assert knobs_for_level(0, ent_level=99).ent_coef == 0.02


def test_escalate_on_violent_kl(tmp_path: Path) -> None:
    ctrl = PpoStabilityController()
    msg = ctrl.observe([{"approx_kl": 1.17, "clip_fraction": 0.58}])
    assert ctrl.level == 1
    assert ctrl.knobs.target_kl == 0.02
    assert msg is not None and "0→1" in msg
    ctrl.save(tmp_path / "stem")
    loaded = PpoStabilityController.load(tmp_path / "stem")
    assert loaded.level == 1
    assert loaded.ent_level == 0


def test_escalate_again_then_relax_after_calm_streak() -> None:
    ctrl = PpoStabilityController(level=1)
    ctrl.observe([{"approx_kl": 0.08, "clip_fraction": 0.25}])
    assert ctrl.level == 2
    # Watch band — hold, reset calm streak.
    ctrl.observe([{"approx_kl": 0.03, "clip_fraction": 0.10}])
    assert ctrl.level == 2
    assert ctrl.calm_streak == 0
    ctrl.observe([{"approx_kl": 0.01, "clip_fraction": 0.02}])
    assert ctrl.level == 2
    assert ctrl.calm_streak == 1
    ctrl.observe([{"approx_kl": 0.01, "clip_fraction": 0.02}])
    assert ctrl.level == 1
    assert ctrl.calm_streak == 0


def test_escalate_on_chronic_first_epoch_kl_trip() -> None:
    """Watch-band medians alone hold; majority step≤1 early-stops escalate."""
    ctrl = PpoStabilityController(level=2)
    early = KlEarlyStopStats()
    for _ in range(4):
        early.note_update()
        early.note_trip(step=1)
    assert early.is_chronic_first_epoch()
    msg = ctrl.observe(
        [{"approx_kl": 0.026, "clip_fraction": 0.06}],
        early_stop=early,
    )
    assert ctrl.level == 3
    assert ctrl.knobs.learning_rate == 1e-4
    assert msg is not None
    assert "2→3" in msg
    assert "chronic_first_epoch_kl" in msg
    assert "early_stop_le1=4/4" in msg


def test_watch_band_without_chronic_trips_holds() -> None:
    ctrl = PpoStabilityController(level=2)
    early = KlEarlyStopStats()
    for _ in range(4):
        early.note_update()
    early.note_trip(step=1)  # 25% — below chronic rate
    msg = ctrl.observe(
        [{"approx_kl": 0.026, "clip_fraction": 0.06}],
        early_stop=early,
    )
    assert ctrl.level == 2
    assert msg is not None and "hold level=2" in msg
    assert "early_stop_le1=1/4" in msg


def test_missing_samples_noop() -> None:
    ctrl = PpoStabilityController(level=2)
    assert ctrl.observe([]) is None
    assert ctrl.level == 2


def test_escalate_ent_coef_on_entropy_collapse(tmp_path: Path) -> None:
    """summarize bad band (<0.5 nats) bumps ent_coef; KL axis stays put."""
    ctrl = PpoStabilityController()
    msg = ctrl.observe(
        [{"approx_kl": 0.03, "clip_fraction": 0.06, "policy_entropy": 0.48}]
    )
    assert ctrl.level == 0
    assert ctrl.ent_level == 1
    assert ctrl.knobs.ent_coef == 0.01
    assert msg is not None
    assert "ent_level 0→1" in msg
    assert "entropy_collapse" in msg
    ctrl.save(tmp_path / "stem")
    loaded = PpoStabilityController.load(tmp_path / "stem")
    assert loaded.ent_level == 1
    assert loaded.last_policy_entropy == 0.48


def test_entropy_watch_does_not_escalate() -> None:
    ctrl = PpoStabilityController()
    ctrl.observe([{"policy_entropy": 0.70}])
    assert ctrl.ent_level == 0
    assert ctrl.ent_calm_streak == 0


def test_entropy_relax_after_ok_streak() -> None:
    ctrl = PpoStabilityController(ent_level=1)
    ctrl.observe([{"policy_entropy": 0.90}])
    assert ctrl.ent_level == 1
    assert ctrl.ent_calm_streak == 1
    ctrl.observe([{"policy_entropy": 1.10}])
    assert ctrl.ent_level == 0
    assert ctrl.ent_calm_streak == 0
    assert ctrl.knobs.ent_coef == 0.005


def test_entropy_and_kl_axes_independent() -> None:
    ctrl = PpoStabilityController()
    ctrl.observe(
        [{"approx_kl": 0.08, "clip_fraction": 0.25, "policy_entropy": 0.40}]
    )
    assert ctrl.level == 1
    assert ctrl.ent_level == 1
    assert ctrl.knobs.learning_rate == 1e-3
    assert ctrl.knobs.ent_coef == 0.01
