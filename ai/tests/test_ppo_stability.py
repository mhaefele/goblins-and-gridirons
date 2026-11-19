"""Cycle-adaptive PPO stability ladder."""

from __future__ import annotations

from pathlib import Path

from gridiron_ai.train.ppo_stability import PpoStabilityController, knobs_for_level


def test_knobs_ladder_clamps() -> None:
    assert knobs_for_level(0).n_epochs == 10
    assert knobs_for_level(0).target_kl is None
    assert knobs_for_level(1).target_kl == 0.02
    assert knobs_for_level(2).learning_rate == 3e-4
    assert knobs_for_level(99).n_epochs == knobs_for_level(3).n_epochs


def test_escalate_on_violent_kl(tmp_path: Path) -> None:
    ctrl = PpoStabilityController()
    msg = ctrl.observe([{"approx_kl": 1.17, "clip_fraction": 0.58}])
    assert ctrl.level == 1
    assert ctrl.knobs.target_kl == 0.02
    assert msg is not None and "0→1" in msg
    ctrl.save(tmp_path / "stem")
    loaded = PpoStabilityController.load(tmp_path / "stem")
    assert loaded.level == 1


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


def test_missing_samples_noop() -> None:
    ctrl = PpoStabilityController(level=2)
    assert ctrl.observe([]) is None
    assert ctrl.level == 2
