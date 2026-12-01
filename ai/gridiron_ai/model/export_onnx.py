"""Freeze a trained MaskablePPO catalog policy into ONNX for the Kotlin product.

Training uses Python + SB3. The product needs a portable graph that Kotlin runs
without Python. Soft-mask curriculum bias is omitted — product seats play the
learned preference only.

Graph I/O (schema 27):
  packed_obs + legal gather pads → Discrete(GYM_CATALOG_N) logits.
Kotlin masked-argmaxes over live ``catalogIndex`` rows.
"""

from __future__ import annotations

import json
from pathlib import Path
from typing import Any

import numpy as np
import torch as th
from torch import nn

from gridiron_ai.model.constants import (
    ACTIVE_CHALLENGE_SLOTS,
    BENCH_SLOTS,
    BOARD_SLOT_COUNT,
    BONUS_HAND_SLOTS,
    DECK_FIELD_COUNT,
    HELD_BALL_AT_ACTION_WINDOW_OPEN_COUNT,
    HELD_CHECK_FIELD_COUNT,
    LEGAL_GATHER_PAD,
    NUMBERS_PER_BOARD_CELL,
    OBSERVATION_VECTOR_LENGTH,
    OBS_KEY_BENCHES,
    OBS_KEY_CHALLENGES,
    OBS_KEY_DECK,
    OBS_KEY_HAND,
    OBS_KEY_HELD_BALL_AT_ACTION_WINDOW_OPEN,
    OBS_KEY_HELD_CHECK,
    OBS_KEY_PITCH,
    OBS_KEY_SCALARS,
    OBS_KEY_TURN_ACTION_LOG,
    PITCH_SQUARE_COUNT,
    PLAY_HEIGHT,
    PLAY_WIDTH,
    SCALAR_COUNT,
    SCHEMA_VERSION,
    TURN_ACTION_LOG_FIELDS,
    TURN_ACTION_LOG_PACK,
    TURN_ACTION_LOG_SLOTS,
)
from gridiron_ai.model.features import GridironFeaturesExtractor
from gridiron_ai.model.heads import GYM_CATALOG_N
from gridiron_ai.model.multi_head_policy import MultiHeadActorCriticPolicy
from gridiron_ai.model.reward import REWARD_PROFILES
from gridiron_ai.train.paths import AI_ROOT, OUTPUT_DIR

BACKEND_AI_OPPONENT_ROOT = AI_ROOT.parent / "backend" / "src" / "main" / "resources" / "ai-opponent"
EXPORTED_DIR = OUTPUT_DIR / "exported"
POLICY_ONNX_NAME = "policy.onnx"
MANIFEST_NAME = "manifest.json"

# ONNX graph I/O names — wire strings shared with Kotlin OnnxPolicySession (not a closed enum).
INPUT_OBS_NAME = "packed_obs"
INPUT_CATALOG_NAME = "legal_catalog_index"
INPUT_ACTOR_LIN_NAME = "legal_pitch_actor_lin"
INPUT_DEST_LIN_NAME = "legal_pitch_dest_lin"
INPUT_GATHER_COUNT_NAME = "legal_gather_count"
OUTPUT_NAME = "catalog_logits"

# Manifest blurbs only — product titles/descriptions live on Kotlin OnnxOpponentProfile.
PROFILE_DESCRIPTIONS: dict[str, str] = {
    "baseline": "Unshaped PPO control — score margin and win/loss only.",
    "general": "Balanced trained policy — all-round play.",
    "spread": "Trained for field coverage and ball progress together.",
    "td": "Trained to push scoring and ball progress.",
    "defense": "Trained to contest the ball and punish carriers.",
}
assert set(PROFILE_DESCRIPTIONS) == set(REWARD_PROFILES)


class PackedObsAndGatherToLogits(nn.Module):
    """ONNX-friendly module: packed board + gather pads → catalog logits.

    Mirrors product play (soft-mask off). Gather replace matches
    ``MultiHeadActorCriticPolicy._replace_geometry_logits_from_gather`` but uses
    always-on gather/scatter so the graph traces cleanly under ONNX.
    """

    def __init__(self, policy: MultiHeadActorCriticPolicy) -> None:
        super().__init__()
        if not isinstance(policy.features_extractor, GridironFeaturesExtractor):
            raise TypeError(
                "ONNX export requires GridironFeaturesExtractor "
                f"(got {type(policy.features_extractor)})"
            )
        self.features_extractor = policy.features_extractor
        self.mlp_extractor = policy.mlp_extractor
        self.action_net = policy.action_net
        self.spatial_gather_mlp = policy.spatial_gather_mlp

    def forward(
        self,
        packed_obs: th.Tensor,
        legal_catalog_index: th.Tensor,
        legal_pitch_actor_lin: th.Tensor,
        legal_pitch_dest_lin: th.Tensor,
        legal_gather_count: th.Tensor,
    ) -> th.Tensor:
        obs = _slice_packed_obs(packed_obs)
        features = self.features_extractor(obs)
        pitch_map = self.features_extractor.consume_pitch_map()
        latent_pi, _latent_vf = self.mlp_extractor(features)
        logits = self.action_net(latent_pi)
        return _replace_geometry_logits_onnx(
            logits,
            pitch_map,
            legal_catalog_index,
            legal_pitch_actor_lin,
            legal_pitch_dest_lin,
            legal_gather_count,
            self.spatial_gather_mlp,
        )


def _replace_geometry_logits_onnx(
    logits: th.Tensor,
    pitch_map: th.Tensor,
    catalog: th.Tensor,
    actor_lin: th.Tensor,
    dest_lin: th.Tensor,
    count: th.Tensor,
    spatial_gather_mlp: nn.Module,
) -> th.Tensor:
    """ONNX-safe gather replace: always scatter; non-geometry slots write the prior value back."""
    catalog = catalog.to(dtype=th.long)
    actor_lin = actor_lin.to(dtype=th.long)
    dest_lin = dest_lin.to(dtype=th.long)
    count = count.to(dtype=th.long).reshape(logits.shape[0])
    n, channels, height, width = pitch_map.shape
    if n != logits.shape[0]:
        raise RuntimeError(f"pitch map batch {n} != logits batch {logits.shape[0]}")
    if height * width != PITCH_SQUARE_COUNT:
        raise RuntimeError(f"pitch map spatial {height}x{width} != {PITCH_SQUARE_COUNT}")
    flat = pitch_map.reshape(n, channels, height * width)
    pad = catalog.shape[1]
    slot = th.arange(pad, device=logits.device).unsqueeze(0).expand(n, pad)
    live = slot < count.unsqueeze(1)
    geom = live & (dest_lin >= 0)

    d_idx = dest_lin.clamp(0, PITCH_SQUARE_COUNT - 1)
    a_idx = actor_lin.clamp(0, PITCH_SQUARE_COUNT - 1)
    dest_feat = flat.gather(2, d_idx.unsqueeze(1).expand(-1, channels, -1))
    actor_feat = flat.gather(2, a_idx.unsqueeze(1).expand(-1, channels, -1))
    actor_valid = (actor_lin >= 0).unsqueeze(1).to(dtype=actor_feat.dtype)
    actor_feat = actor_feat * actor_valid
    gathered = th.cat([dest_feat, actor_feat], dim=1).permute(0, 2, 1).reshape(n * pad, 2 * channels)
    scores = spatial_gather_mlp(gathered).reshape(n, pad)

    safe_cat = catalog.clamp(0, GYM_CATALOG_N - 1)
    current = logits.gather(1, safe_cat)
    blended = th.where(geom, scores, current)
    return logits.scatter(1, safe_cat, blended)


def _slice_packed_obs(packed_obs: th.Tensor) -> dict[str, th.Tensor]:
    """Cut the flat Kotlin obs vector into the named tensors the extractor uses."""
    if packed_obs.dim() != 2 or packed_obs.shape[1] != OBSERVATION_VECTOR_LENGTH:
        raise ValueError(
            f"packed_obs shape {tuple(packed_obs.shape)} != (N, {OBSERVATION_VECTOR_LENGTH})"
        )
    i = 0

    def take(n: int) -> th.Tensor:
        nonlocal i
        chunk = packed_obs[:, i : i + n]
        i += n
        return chunk

    scalars = take(SCALAR_COUNT)
    held_ball = take(HELD_BALL_AT_ACTION_WINDOW_OPEN_COUNT)
    turn_action_log = take(TURN_ACTION_LOG_PACK).reshape(-1, TURN_ACTION_LOG_SLOTS, TURN_ACTION_LOG_FIELDS)
    challenges = take(ACTIVE_CHALLENGE_SLOTS * 2).reshape(-1, ACTIVE_CHALLENGE_SLOTS, 2)
    deck = take(DECK_FIELD_COUNT)
    hand = take(BONUS_HAND_SLOTS)
    held_check = take(HELD_CHECK_FIELD_COUNT)
    cells = take(BOARD_SLOT_COUNT * NUMBERS_PER_BOARD_CELL).reshape(
        -1, BOARD_SLOT_COUNT, NUMBERS_PER_BOARD_CELL
    )
    if i != OBSERVATION_VECTOR_LENGTH:
        raise RuntimeError(f"obs slice cursor {i} != {OBSERVATION_VECTOR_LENGTH}")

    pitch_hwc = cells[:, :PITCH_SQUARE_COUNT].reshape(
        -1, PLAY_HEIGHT, PLAY_WIDTH, NUMBERS_PER_BOARD_CELL
    )
    pitch = pitch_hwc.permute(0, 3, 1, 2).contiguous()
    benches = cells[:, PITCH_SQUARE_COUNT:].reshape(-1, 2, BENCH_SLOTS, NUMBERS_PER_BOARD_CELL)
    return {
        OBS_KEY_SCALARS: scalars,
        OBS_KEY_HELD_BALL_AT_ACTION_WINDOW_OPEN: held_ball,
        OBS_KEY_TURN_ACTION_LOG: turn_action_log,
        OBS_KEY_CHALLENGES: challenges,
        OBS_KEY_DECK: deck,
        OBS_KEY_HAND: hand,
        OBS_KEY_HELD_CHECK: held_check,
        OBS_KEY_PITCH: pitch,
        OBS_KEY_BENCHES: benches,
    }


def export_dir_for(profile: str) -> Path:
    """Backend resource folder for one reward-profile opponent (``…/ai-opponent/{profile}``)."""
    return BACKEND_AI_OPPONENT_ROOT / profile


def export_policy_onnx(
    policy: Any,
    *,
    profile: str,
    checkpoint_key: str,
    checkpoint_zip: Path,
    out_dir: Path | None = None,
) -> Path:
    """Write ``policy.onnx`` + ``manifest.json`` next to the Java classpath resources."""
    if not isinstance(policy, MultiHeadActorCriticPolicy):
        raise TypeError(f"export requires MultiHeadActorCriticPolicy (got {type(policy)})")

    destination = out_dir or export_dir_for(profile)
    destination.mkdir(parents=True, exist_ok=True)
    onnx_path = destination / POLICY_ONNX_NAME

    module = PackedObsAndGatherToLogits(policy).eval()
    dummy_obs = th.zeros((1, OBSERVATION_VECTOR_LENGTH), dtype=th.float32)
    dummy_catalog = th.full((1, LEGAL_GATHER_PAD), -1, dtype=th.long)
    dummy_actor = th.full((1, LEGAL_GATHER_PAD), -1, dtype=th.long)
    dummy_dest = th.full((1, LEGAL_GATHER_PAD), -1, dtype=th.long)
    dummy_count = th.zeros((1, 1), dtype=th.long)
    # One live geometry row so gather/scatter stay in the traced graph.
    dummy_catalog[0, 0] = 0
    dummy_actor[0, 0] = 0
    dummy_dest[0, 0] = 0
    dummy_count[0, 0] = 1
    with th.no_grad():
        logits = module(dummy_obs, dummy_catalog, dummy_actor, dummy_dest, dummy_count)
    if logits.shape != (1, GYM_CATALOG_N):
        raise RuntimeError(f"logits shape {tuple(logits.shape)} != (1, {GYM_CATALOG_N})")

    th.onnx.export(
        module,
        (dummy_obs, dummy_catalog, dummy_actor, dummy_dest, dummy_count),
        str(onnx_path),
        input_names=[
            INPUT_OBS_NAME,
            INPUT_CATALOG_NAME,
            INPUT_ACTOR_LIN_NAME,
            INPUT_DEST_LIN_NAME,
            INPUT_GATHER_COUNT_NAME,
        ],
        output_names=[OUTPUT_NAME],
        dynamic_axes={
            INPUT_OBS_NAME: {0: "batch"},
            INPUT_CATALOG_NAME: {0: "batch"},
            INPUT_ACTOR_LIN_NAME: {0: "batch"},
            INPUT_DEST_LIN_NAME: {0: "batch"},
            INPUT_GATHER_COUNT_NAME: {0: "batch"},
            OUTPUT_NAME: {0: "batch"},
        },
        opset_version=17,
        dynamo=False,
    )

    if profile not in REWARD_PROFILES:
        raise ValueError(f"unknown reward profile for ONNX export: {profile!r}")
    manifest: dict[str, Any] = {
        "schemaVersion": SCHEMA_VERSION,
        "profile": profile,
        "title": profile.replace("_", " ").title(),
        "description": PROFILE_DESCRIPTIONS[profile],
        "checkpointKey": checkpoint_key,
        "observationVectorLength": OBSERVATION_VECTOR_LENGTH,
        "gymCatalogN": GYM_CATALOG_N,
        "legalGatherPad": LEGAL_GATHER_PAD,
        "inputObsName": INPUT_OBS_NAME,
        "inputCatalogName": INPUT_CATALOG_NAME,
        "inputActorLinName": INPUT_ACTOR_LIN_NAME,
        "inputDestLinName": INPUT_DEST_LIN_NAME,
        "inputGatherCountName": INPUT_GATHER_COUNT_NAME,
        "outputName": OUTPUT_NAME,
        "onnxFile": POLICY_ONNX_NAME,
    }
    (destination / MANIFEST_NAME).write_text(json.dumps(manifest, indent=2) + "\n", encoding="utf-8")

    scratch = EXPORTED_DIR / profile
    scratch.mkdir(parents=True, exist_ok=True)
    (scratch / POLICY_ONNX_NAME).write_bytes(onnx_path.read_bytes())
    scratch_manifest = {**manifest, "checkpointZip": str(checkpoint_zip.resolve())}
    (scratch / MANIFEST_NAME).write_text(json.dumps(scratch_manifest, indent=2) + "\n", encoding="utf-8")
    return destination


def smoke_compare_action(policy: Any, onnx_path: Path) -> None:
    """Fail loudly if ONNX and Torch disagree on masked argmax for a random batch."""
    import onnxruntime as ort

    if not isinstance(policy, MultiHeadActorCriticPolicy):
        raise TypeError(f"smoke requires MultiHeadActorCriticPolicy (got {type(policy)})")

    module = PackedObsAndGatherToLogits(policy).eval()
    packed = th.randn((2, OBSERVATION_VECTOR_LENGTH), dtype=th.float32)
    catalog = th.full((2, LEGAL_GATHER_PAD), -1, dtype=th.long)
    actor = th.full((2, LEGAL_GATHER_PAD), -1, dtype=th.long)
    dest = th.full((2, LEGAL_GATHER_PAD), -1, dtype=th.long)
    count = th.zeros((2, 1), dtype=th.long)
    # Five live rows: mix geometry + non-geometry catalog cells.
    for b in range(2):
        for i in range(5):
            catalog[b, i] = 10 + i * 17
            if i % 2 == 0:
                actor[b, i] = i
                dest[b, i] = 20 + i
            count[b, 0] = 5

    with th.no_grad():
        torch_logits = module(packed, catalog, actor, dest, count).numpy()

    session = ort.InferenceSession(str(onnx_path), providers=["CPUExecutionProvider"])
    onnx_logits = session.run(
        None,
        {
            INPUT_OBS_NAME: packed.numpy(),
            INPUT_CATALOG_NAME: catalog.numpy(),
            INPUT_ACTOR_LIN_NAME: actor.numpy(),
            INPUT_DEST_LIN_NAME: dest.numpy(),
            INPUT_GATHER_COUNT_NAME: count.numpy(),
        },
    )[0]
    if torch_logits.shape != onnx_logits.shape:
        raise RuntimeError(f"ONNX logits shape {onnx_logits.shape} != Torch {torch_logits.shape}")
    if not np.allclose(torch_logits, onnx_logits, rtol=1e-4, atol=1e-4):
        max_err = float(np.max(np.abs(torch_logits - onnx_logits)))
        raise RuntimeError(f"ONNX logits disagree with Torch (max abs err={max_err})")

    live = catalog[:, :5].numpy()
    for b in range(2):
        torch_pick = int(live[b, int(np.argmax(torch_logits[b, live[b]]))])
        onnx_pick = int(live[b, int(np.argmax(onnx_logits[b, live[b]]))])
        if torch_pick != onnx_pick:
            raise RuntimeError(f"ONNX masked argmax {onnx_pick} != Torch {torch_pick} (batch {b})")
