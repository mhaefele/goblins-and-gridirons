"""Offline wiring smokes (no backend).

Catches arity / import drift in env factories. Import / ``python -m`` boot failures
belong in ``test_entrypoint_imports.py``. Live harness path: ``test_train_live_smoke.py``.
"""

from __future__ import annotations

import inspect

from gymnasium import spaces

from gridiron_ai.model.reward import RewardConfig
from scripts.train_self_play import (
    DEFAULT_N_ENVS,
    _close_sb3_logger,
    _env_thunk,
    _ppo_train_health,
    make_bootstrap_vec_env,
    make_env,
    make_vec_env,
)


def test_make_bootstrap_vec_env_runs_once() -> None:
    """Build the same DummyVecEnv stack ``_load_or_create_model`` uses (n_envs=1)."""
    env = make_bootstrap_vec_env(
        base_url="http://127.0.0.1:9",
        reward_config=RewardConfig(),
        n_envs=1,
        verbose=False,
    )
    try:
        assert env.num_envs == 1
        assert isinstance(env.action_space, spaces.Discrete)
        assert isinstance(env.observation_space, spaces.Dict)
    finally:
        env.close()


def test_make_env_runs_once() -> None:
    """Single wrapped GridironEnv constructs without hitting the API (reset not called)."""
    root = make_env(
        "http://127.0.0.1:9",
        500,
        reward_config=RewardConfig(),
        verbose=False,
    )
    try:
        assert isinstance(root.unwrapped.action_space, spaces.Discrete)
        assert root.unwrapped.verbose is False
    finally:
        root.close()


def test_env_thunk_verbose_is_keyword_only() -> None:
    """Trailing flags stay keyword-only so forgotten positionals fail loudly at call sites."""
    params = inspect.signature(_env_thunk).parameters
    assert params["verbose"].kind is inspect.Parameter.KEYWORD_ONLY


def test_make_vec_env_signature_accepts_verbose() -> None:
    """``make_vec_env`` must keep forwarding verbose (WorkerPool spawn path)."""
    assert "verbose" in inspect.signature(make_vec_env).parameters
    assert "verbose" in inspect.signature(make_bootstrap_vec_env).parameters
    assert DEFAULT_N_ENVS >= 1


def test_eval_loop_passes_action_masks_to_predict() -> None:
    """Manual eval predict must mask — learn() gets masks via ActionMasker; eval does not."""
    import scripts.train_self_play as tsp

    src = inspect.getsource(tsp._eval_segment)
    assert "_vec_action_masks" in src
    assert "action_masks=" in src


def test_close_sb3_logger_closes_auto_logger_keeps_health_readable() -> None:
    """Multi-segment learn orphans TB writer threads unless we close after each learn()."""
    closed: list[bool] = []

    class _FakeLogger:
        name_to_value = {"train/approx_kl": 0.02, "train/entropy_loss": -0.48}

        def close(self) -> None:
            closed.append(True)

    fake = _FakeLogger()
    # SB3 exposes logger as a property over _logger; duck-type both for the health helper.
    model = type("M", (), {"_logger": fake, "logger": fake, "_custom_logger": False})()
    _close_sb3_logger(model)  # type: ignore[arg-type]
    assert closed == [True]
    assert _ppo_train_health(model) == {"approx_kl": 0.02, "policy_entropy": 0.48}  # type: ignore[arg-type]


def test_close_sb3_logger_skips_custom_logger() -> None:
    """Custom loggers are process-owned — do not close them between segments."""
    closed: list[bool] = []

    class _FakeLogger:
        def close(self) -> None:
            closed.append(True)

    model = type("M", (), {"_logger": _FakeLogger(), "_custom_logger": True})()
    _close_sb3_logger(model)  # type: ignore[arg-type]
    assert closed == []
