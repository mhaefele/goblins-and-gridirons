"""Product ONNX export — schema-26 catalog seat not implemented yet.

Join-score ``encode_legal_rows`` / ``row_scorer`` export was deleted with Discrete(1024).
Schema **15** opponents stay on the existing classpath graphs until further notice.
Schema **26** product seat lands later, then SCHEMA15_DELETE — see
``ai/action-heads/BACKLOG.md`` § Sidecars / ONNX.
"""

from __future__ import annotations

from pathlib import Path
from typing import Any


def _not_ready(what: str) -> RuntimeError:
    return RuntimeError(
        f"{what}: schema-26 catalog ONNX export is not implemented yet "
        "(join-score export deleted). Keep schema-15 opponents; see "
        "ai/action-heads/BACKLOG.md § Sidecars / ONNX."
    )


def export_policy_onnx(
    policy: Any,
    *,
    profile: str,
    checkpoint_key: str,
    checkpoint_zip: Path,
    out_dir: Path | None = None,
) -> Path:
    """Raise until the catalog Discrete(GYM_CATALOG_N) ONNX seat exists."""
    raise _not_ready("export_policy_onnx")


def smoke_compare_action(policy: Any, onnx_path: Path) -> None:
    """Raise until catalog ONNX export exists."""
    raise _not_ready("smoke_compare_action")
