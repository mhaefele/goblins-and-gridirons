"""Load Kotlin expert JSONL dumps into gym Dict + gather keys for clone.

Owner: dump line → npz tensors (``scripts/import_expert``). Kotlin writes packed
``ExpertStepRecord`` lines; clone pads per minibatch. No HTTP. See ``ai/OWNERSHIP.md``.

Soft-mask is not part of the expert dump (or is ignored if an old line still has
``softMaskLegal``). ``episodeFamily`` is optional (stats only); missing → kind mix
**total** only. Clone scores plain logits; PPO soft-mask comes from the live env.
"""

from __future__ import annotations

import gzip
import json
import logging
from collections import Counter
from pathlib import Path
from typing import Any, Iterator

import numpy as np

from gridiron_ai.model.constants import (
    LEGAL_GATHER_PAD,
    OBS_KEY_LEGAL_CATALOG_INDEX,
    OBS_KEY_LEGAL_GATHER_COUNT,
    OBS_KEY_LEGAL_PITCH_ACTOR_LIN,
    OBS_KEY_LEGAL_PITCH_DEST_LIN,
    OBS_KEY_PITCH,
    OBS_KEY_SOFT_MASK_LEGAL,
    OBS_KEYS_GAME_STATE,
    SCHEMA_VERSION,
)
from gridiron_ai.model.heads import GYM_CATALOG_N
from gridiron_ai.model.expert_clone.expert_stats import (
    add_kind_to_breakdown,
    bucket_for_episode_family,
    empty_kind_breakdown,
    format_kind_breakdown,
    wire_kind_from_action_id,
    write_kind_stats,
)
from gridiron_ai.model.obs import dict_observation_space, obs_flat_to_dict

logger = logging.getLogger(__name__)

NPZ_KEY_ACTION = "action"
NPZ_KEY_SCHEMA_VERSION = "schema_version"
# Ragged gather: flat[offset[i]:offset[i+1]] = (catalogIndex, pitchActorLin, pitchDestLin).
NPZ_KEY_LEGAL_GATHER_FLAT = "legal_gather_flat"
NPZ_KEY_LEGAL_ROW_OFFSET = "legal_row_offset"
# Legacy join-era keys — load rejects dumps that still only have these.
NPZ_KEY_LEGAL_MOVES_FLAT = "legal_moves_flat"


def load_jsonl_records(path: Path) -> Iterator[dict[str, Any]]:
    """Yield one ExpertStepRecord dict per line. ``.gz`` / ``.jsonl.gz`` is decompressed."""
    opener = gzip.open if _is_gzip(path) else open
    with opener(path, "rt", encoding="utf-8") as handle:
        for line_number, raw in enumerate(handle, start=1):
            line = raw.strip()
            if not line:
                continue
            try:
                record = json.loads(line)
            except json.JSONDecodeError as exc:
                raise ValueError(f"{path}:{line_number} is not JSON: {exc}") from None
            if not isinstance(record, dict):
                raise ValueError(f"{path}:{line_number} is not a JSON object")
            yield record


def pack_record(record: dict[str, Any]) -> tuple[dict[str, np.ndarray], np.ndarray, np.ndarray]:
    """One dump line → (game-state Dict, ragged gather rows ``(n, 3)``, chosen catalog index)."""
    schema = int(record.get("schemaVersion") or 0)
    if schema != SCHEMA_VERSION:
        raise ValueError(f"expert schemaVersion={schema} (harness expects {SCHEMA_VERSION})")
    if "state" in record or "legals" in record:
        raise ValueError(
            "expert JSONL is nested (pre-packed-dump format); re-run --export-expert after the "
            "packed ExpertStepRecord change"
        )
    if "chosenCatalogIndex" not in record:
        raise ValueError("expert record missing chosenCatalogIndex")
    game_obs = obs_flat_to_dict(record["obs"])
    gather = _ragged_gather(record)
    chosen = int(record["chosenCatalogIndex"])
    if not 0 <= chosen < GYM_CATALOG_N:
        raise ValueError(f"chosenCatalogIndex {chosen} out of range 0..{GYM_CATALOG_N - 1}")
    if chosen not in gather[:, 0]:
        raise ValueError(f"chosenCatalogIndex {chosen} not in legalCatalogIndex")
    action = np.asarray([chosen], dtype=np.int64)
    return game_obs, gather, action


def count_dump(path: Path) -> tuple[int, int]:
    """Pass 1: ``(n_steps, n_legal_rows)`` so pass 2 can preallocate (no list→stack peak)."""
    n_steps = 0
    n_rows = 0
    for record in load_jsonl_records(path):
        if "state" in record or "legals" in record:
            raise ValueError(
                "expert JSONL is nested (pre-packed-dump format); re-run --export-expert after the "
                "packed ExpertStepRecord change"
            )
        catalog = record.get("legalCatalogIndex")
        if not isinstance(catalog, list):
            raise ValueError("expert record missing legalCatalogIndex list")
        n_steps += 1
        n_rows += len(catalog)
        if n_steps % 50_000 == 0:
            logger.info("counted %s expert steps (%s legal rows)", n_steps, n_rows)
    if n_steps == 0:
        raise ValueError("expert dump contained no steps")
    logger.info("count done: %s steps, %s legal rows", n_steps, n_rows)
    return n_steps, n_rows


def records_to_arrays(jsonl_path: Path) -> tuple[dict[str, np.ndarray], dict[str, Counter[str]]]:
    """Two-pass pack: preallocate game-state + ragged gather flats, then fill.

    Also tallies chosen-move wire kinds into scenarios / games / total for pack summary.
    """
    n_steps, n_rows = count_dump(jsonl_path)
    space = dict_observation_space()
    arrays: dict[str, np.ndarray] = {
        key: np.empty((n_steps, *space.spaces[key].shape), dtype=space.spaces[key].dtype)
        for key in OBS_KEYS_GAME_STATE
    }
    gather_flat = np.empty((n_rows, 3), dtype=np.int32)
    offsets = np.empty((n_steps + 1,), dtype=np.int64)
    actions = np.empty((n_steps,), dtype=np.int64)
    kind_breakdown = empty_kind_breakdown()
    offsets[0] = 0
    row_cursor = 0
    for index, record in enumerate(load_jsonl_records(jsonl_path)):
        game_obs, gather, action = pack_record(record)
        for key in OBS_KEYS_GAME_STATE:
            arrays[key][index] = game_obs[key]
        n = int(gather.shape[0])
        end = row_cursor + n
        if n:
            gather_flat[row_cursor:end] = gather
        row_cursor = end
        offsets[index + 1] = row_cursor
        actions[index] = int(action.reshape(-1)[0])
        add_kind_to_breakdown(
            kind_breakdown,
            wire_kind_from_action_id(record.get("chosenLegalActionId")),
            bucket=bucket_for_episode_family(record.get("episodeFamily")),
        )
        if (index + 1) % 50_000 == 0:
            logger.info("packed %s / %s expert steps", index + 1, n_steps)
    if row_cursor != n_rows:
        raise RuntimeError(f"legal row count drifted: filled {row_cursor} vs counted {n_rows}")
    arrays[NPZ_KEY_LEGAL_GATHER_FLAT] = gather_flat
    arrays[NPZ_KEY_LEGAL_ROW_OFFSET] = offsets
    arrays[NPZ_KEY_ACTION] = actions
    arrays[NPZ_KEY_SCHEMA_VERSION] = np.int32(SCHEMA_VERSION)
    nbytes = sum(int(arr.nbytes) for arr in arrays.values())
    logger.info(
        "fill done: %s steps, %s legal rows, ~%.1f GiB arrays (next: np.savez_compressed)",
        n_steps,
        n_rows,
        nbytes / (1024**3),
    )
    return arrays, kind_breakdown


def jsonl_to_npz(jsonl_path: Path, npz_path: Path) -> dict[str, np.ndarray]:
    """Read Kotlin JSONL, slice tensors, write ``npz_path`` (creates parent dirs).

    Also writes ``{stem}_kind_stats.txt`` beside the npz and logs scenarios / games / total.
    """
    arrays, kind_breakdown = records_to_arrays(jsonl_path)
    npz_path.parent.mkdir(parents=True, exist_ok=True)
    logger.info("writing compressed npz → %s (can be slow / RAM-heavy)", npz_path)
    np.savez_compressed(npz_path, **arrays)
    n = int(arrays[NPZ_KEY_ACTION].shape[0])
    pitch = arrays[OBS_KEY_PITCH].shape
    n_rows = int(arrays[NPZ_KEY_LEGAL_GATHER_FLAT].shape[0])
    logger.info(
        "wrote %s steps pitch=%s legal_rows=%s action=%s → %s",
        n,
        pitch,
        n_rows,
        arrays[NPZ_KEY_ACTION].shape,
        npz_path,
    )
    stats_path = npz_path.with_name(f"{npz_path.stem}_kind_stats.txt")
    write_kind_stats(stats_path, kind_breakdown)
    logger.info("expert chosen-move kinds → %s\n%s", stats_path, format_kind_breakdown(kind_breakdown))
    return arrays


def load_npz(path: Path) -> dict[str, np.ndarray]:
    """Read an import_expert npz (ragged gather). Validates schema_version and keys."""
    with np.load(path) as packed:
        arrays = {key: packed[key] for key in packed.files}
    schema = int(arrays[NPZ_KEY_SCHEMA_VERSION])
    if schema != SCHEMA_VERSION:
        raise ValueError(f"{path} schema_version={schema} (harness expects {SCHEMA_VERSION})")
    if "board" in arrays and "pitch" not in arrays:
        raise ValueError(f"{path} is a pre-split 2067-vector dump; re-run import_expert")
    if NPZ_KEY_LEGAL_MOVES_FLAT in arrays and NPZ_KEY_LEGAL_GATHER_FLAT not in arrays:
        raise ValueError(f"{path} has join-era legal_moves_flat; re-run import_expert for catalog gather")
    missing_game = [key for key in OBS_KEYS_GAME_STATE if key not in arrays]
    if missing_game:
        raise ValueError(f"{path} missing game-state keys {missing_game}")
    for key in (NPZ_KEY_LEGAL_GATHER_FLAT, NPZ_KEY_LEGAL_ROW_OFFSET, NPZ_KEY_ACTION):
        if key not in arrays:
            raise ValueError(f"{path} missing gather key {key!r}; re-run import_expert")
    n = int(arrays[NPZ_KEY_ACTION].shape[0])
    offsets = arrays[NPZ_KEY_LEGAL_ROW_OFFSET]
    if offsets.shape != (n + 1,):
        raise ValueError(f"{path} legal_row_offset shape {offsets.shape} != ({n + 1},)")
    flat = arrays[NPZ_KEY_LEGAL_GATHER_FLAT]
    if flat.ndim != 2 or flat.shape[1] != 3:
        raise ValueError(f"{path} legal_gather_flat shape {flat.shape} != (n, 3)")
    if int(offsets[0]) != 0 or int(offsets[-1]) != int(flat.shape[0]):
        raise ValueError(f"{path} legal_row_offset does not cover legal_gather_flat")
    return arrays


def batch_gym_obs(arrays: dict[str, np.ndarray], idx: np.ndarray) -> dict[str, np.ndarray]:
    """Index steps and pad ragged gather to ``LEGAL_GATHER_PAD`` for the policy Dict.

    Soft-mask obs is always zeros — expert dumps do not carry preference flags into clone.
    """
    obs = {key: arrays[key][idx] for key in OBS_KEYS_GAME_STATE}
    offsets = arrays[NPZ_KEY_LEGAL_ROW_OFFSET]
    flat = arrays[NPZ_KEY_LEGAL_GATHER_FLAT]
    batch = int(idx.shape[0])
    catalog = np.full((batch, LEGAL_GATHER_PAD), -1, dtype=np.int32)
    actor = np.full((batch, LEGAL_GATHER_PAD), -1, dtype=np.int32)
    dest = np.full((batch, LEGAL_GATHER_PAD), -1, dtype=np.int32)
    counts = np.zeros((batch, 1), dtype=np.int32)
    for j, step_i in enumerate(idx):
        start = int(offsets[step_i])
        end = int(offsets[step_i + 1])
        n = end - start
        if n > LEGAL_GATHER_PAD:
            raise ValueError(f"step {int(step_i)} has {n} legal rows > LEGAL_GATHER_PAD={LEGAL_GATHER_PAD}")
        if n:
            rows = flat[start:end]
            catalog[j, :n] = rows[:, 0]
            actor[j, :n] = rows[:, 1]
            dest[j, :n] = rows[:, 2]
        counts[j, 0] = n
    obs[OBS_KEY_LEGAL_CATALOG_INDEX] = catalog
    obs[OBS_KEY_LEGAL_PITCH_ACTOR_LIN] = actor
    obs[OBS_KEY_LEGAL_PITCH_DEST_LIN] = dest
    obs[OBS_KEY_LEGAL_GATHER_COUNT] = counts
    # Clone always zeros soft-mask — plain logits; shape matches live catalog obs.
    obs[OBS_KEY_SOFT_MASK_LEGAL] = np.zeros((batch, GYM_CATALOG_N), dtype=np.int8)
    return obs


def _ragged_gather(record: dict[str, Any]) -> np.ndarray:
    catalog = np.asarray(record["legalCatalogIndex"], dtype=np.int32).reshape(-1)
    actor = np.asarray(record["legalPitchActorLin"], dtype=np.int32).reshape(-1)
    dest = np.asarray(record["legalPitchDestLin"], dtype=np.int32).reshape(-1)
    if catalog.size == 0:
        raise ValueError("expert step has zero legal gather rows")
    if not (catalog.size == actor.size == dest.size):
        raise ValueError(
            f"legal gather size mismatch catalog={catalog.size} actor={actor.size} dest={dest.size}"
        )
    if catalog.size > LEGAL_GATHER_PAD:
        raise ValueError(
            f"Step has {catalog.size} legal gather rows > LEGAL_GATHER_PAD={LEGAL_GATHER_PAD}"
        )
    return np.stack([catalog, actor, dest], axis=1)


def _is_gzip(path: Path) -> bool:
    name = path.name.lower()
    return name.endswith(".gz") or path.suffix == ".gz"
