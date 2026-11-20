"""Board Dict → value features for MaskablePPO.

Kotlin packs the board + cards; ``obs.py`` slices into a Dict. This module
embeds cells, runs a pitch CNN, GAP-pools for the SB3 critic features vector.
Policy finish-B consumes the pre-GAP spatial map via ``consume_pitch_map``.

See ``ai/PPO_STRATEGY.md`` and ``ai/OWNERSHIP.md``.

# DEVIATION: stock SB3 ``CombinedExtractor`` would flatten each Dict Box raw.
# We embed cells and run a pitch CNN instead.
"""

from __future__ import annotations

import torch as th
from gymnasium import spaces
from stable_baselines3.common.torch_layers import BaseFeaturesExtractor
from stable_baselines3.common.type_aliases import TensorDict
from torch import nn

from gridiron_ai.model.constants import (
    ACTIVE_CHALLENGE_SLOTS,
    AI_HELD_CHECK_KIND_VOCAB,
    AI_TEAM_REL_VOCAB,
    AI_TERRAIN_VOCAB,
    BENCH_SLOTS,
    BLOCK_DIE_FACE_VOCAB,
    BONUS_HAND_SLOTS,
    BONUS_PLAY_VOCAB,
    CELL_CH_ABILITY,
    CELL_CH_ARMOUR,
    CELL_CH_BLOCK_DICE,
    CELL_CH_CAN_THROW_TEAMMATE,
    CELL_CH_DIST_TO_BALL,
    CELL_CH_HAS_BALL,
    CELL_CH_MOVE,
    CELL_CH_PITCH_X,
    CELL_CH_PITCH_Y,
    CELL_CH_PLAYER_INDEX,
    CELL_CH_STATUS,
    CELL_CH_TEAM_REL,
    CELL_CH_TERRAIN,
    CELL_CH_THROW_STAT,
    CELL_CH_TURN_ENDED,
    CHALLENGE_CONDITION_VOCAB,
    HELD_CHECK_FIELD_COUNT,
    MAX_HELD_BLOCK_FACES,
    NUMBERS_PER_BOARD_CELL,
    OBS_KEY_HELD_BALL_AT_ACTION_WINDOW_OPEN,
    OBS_KEY_BENCHES,
    OBS_KEY_CHALLENGES,
    OBS_KEY_DECK,
    OBS_KEY_HAND,
    OBS_KEY_HELD_CHECK,
    OBS_KEY_PITCH,
    OBS_KEY_SCALARS,
    OBS_KEY_TURN_ACTION_LOG,
    PLAYER_ABILITY_VOCAB,
    PLAYER_INDEX_VOCAB,
    PLAYER_STATUS_VOCAB,
    PLAY_HEIGHT,
    PLAY_WIDTH,
    SCALAR_CH_PHASE,
    SCALAR_COUNT,
    TURN_ACTION_LOG_SLOTS,
    ACTION_TYPE_VOCAB,
    TURN_PHASE_VOCAB,
)

# Width of every enum / player-index / pitch-axis embedding vector.
EMBED_DIM = 8
# Pitch emb tables: live coords 0..W-1 / 0..H-1; last row = pad for SENTINEL (-1).
PITCH_X_VOCAB = PLAY_WIDTH + 1
PITCH_Y_VOCAB = PLAY_HEIGHT + 1
# Divide raw magnitudes so they land roughly in 0..1 (coords are embedded, not scaled).
_DIST_TO_BALL_NORM = float(max(PLAY_WIDTH, PLAY_HEIGHT))
_MOVE_NORM = 10.0
_BLOCK_DICE_NORM = 3.0
_THROW_ARMOUR_NORM = 10.0
_CHALLENGE_POINTS_NORM = 5.0
_DECK_COUNT_NORM = 30.0
_D6_NORM = 6.0
# Scalars other than phase (phase goes through an embedding). Order matches the pack.
_SCALAR_NORMS = (
    20.0,  # turnNumber
    3.0,  # actionsRemaining
    10.0,  # scoreUs
    10.0,  # scoreThem
    5.0,  # touchdownsUs
    5.0,  # touchdownsThem
    10.0,  # challengeCardsUs
    10.0,  # challengeCardsThem
    10.0,  # pointsVictoryTurnsRemaining (code / count-ish)
    5.0,  # emergencyReservesUs
    5.0,  # emergencyReservesThem
    5.0,  # claimsThisTurn
    6.0,  # oppHandSize
    1.0,  # modHoldTheLine (0/1 code)
    1.0,  # modGangUp
    1.0,  # modAllInTackleProneAfterBlock
)
# One square / bench slot after embedding: terrain + ball + xy + dist + player bits.
_OCCUPANT_WIDTH = (
    EMBED_DIM  # terrain
    + 1  # hasBall
    + 2 * EMBED_DIM  # pitch x/y
    + 1  # distToBall
    + 4 * EMBED_DIM  # playerIndex, teamRel, status, ability
    + 6  # turnEnded, move, blockDice, throwStat, armour, canThrowTeammate
)
# Mid-check window: kind emb + scaled d6 + up to 3 block-face embs.
_HELD_CHECK_WIDTH = EMBED_DIM + 1 + MAX_HELD_BLOCK_FACES * EMBED_DIM
# Pitch CNN channel widths. Value path averages the map (GAP).
_PITCH_CNN_WIDTH = 64
_PITCH_CNN_OUT = 128
PITCH_TOKEN_COUNT = PLAY_HEIGHT * PLAY_WIDTH  # 165
# SB3 value-trunk width after Linear(GAP‖non-pitch → this).
_PROJECTED_FEATURES = 512


def _non_pitch_width() -> int:
    """Benches + turn scalars + ball-at-start + turn log + challenges + deck + hand + held-check."""
    benches = 2 * BENCH_SLOTS * _OCCUPANT_WIDTH
    scalars = EMBED_DIM + (SCALAR_COUNT - 1)
    held_ball_at_action_window_open = 1
    turn_action_log = TURN_ACTION_LOG_SLOTS * (2 * EMBED_DIM)  # actor + verb per slot
    challenges = ACTIVE_CHALLENGE_SLOTS * (EMBED_DIM + 1)
    deck = EMBED_DIM + 2
    hand = BONUS_HAND_SLOTS * EMBED_DIM
    return benches + scalars + held_ball_at_action_window_open + turn_action_log + challenges + deck + hand + _HELD_CHECK_WIDTH


def _concat_width() -> int:
    """Input size of the value-trunk Linear: GAP'd pitch summary + non-pitch."""
    return _PITCH_CNN_OUT + _non_pitch_width()


class GridironFeaturesExtractor(BaseFeaturesExtractor):
    """Encode the board Dict into SB3 value features (CNN GAP ‖ non-pitch)."""

    def __init__(self, observation_space: spaces.Dict, features_dim: int = _PROJECTED_FEATURES) -> None:
        """Build embedding tables, the pitch CNN, and the value projection Linear.

        ``features_dim`` is the length of the vector SB3's critic sees (default 512).
        """
        super().__init__(observation_space, features_dim=features_dim)
        # Learned lookup tables: discrete wire codes → EMBED_DIM floats each.
        self.phase_emb = nn.Embedding(TURN_PHASE_VOCAB, EMBED_DIM)
        self.turn_log_action_type_emb = nn.Embedding(ACTION_TYPE_VOCAB, EMBED_DIM)
        self.terrain_emb = nn.Embedding(AI_TERRAIN_VOCAB, EMBED_DIM)
        self.player_index_emb = nn.Embedding(PLAYER_INDEX_VOCAB, EMBED_DIM)
        self.team_emb = nn.Embedding(AI_TEAM_REL_VOCAB, EMBED_DIM)
        self.status_emb = nn.Embedding(PLAYER_STATUS_VOCAB, EMBED_DIM)
        self.ability_emb = nn.Embedding(PLAYER_ABILITY_VOCAB, EMBED_DIM)
        self.challenge_emb = nn.Embedding(CHALLENGE_CONDITION_VOCAB, EMBED_DIM)
        self.bonus_emb = nn.Embedding(BONUS_PLAY_VOCAB, EMBED_DIM)
        self.held_kind_emb = nn.Embedding(AI_HELD_CHECK_KIND_VOCAB, EMBED_DIM)
        self.block_face_emb = nn.Embedding(BLOCK_DIE_FACE_VOCAB, EMBED_DIM)
        self.pitch_x_emb = nn.Embedding(PITCH_X_VOCAB, EMBED_DIM)
        self.pitch_y_emb = nn.Embedding(PITCH_Y_VOCAB, EMBED_DIM)
        # Three small conv layers over the pitch; pad=1 keeps H×W = 15×11.
        self.pitch_cnn = nn.Sequential(
            nn.Conv2d(_OCCUPANT_WIDTH, _PITCH_CNN_WIDTH, kernel_size=3, padding=1),
            nn.ReLU(),
            nn.Conv2d(_PITCH_CNN_WIDTH, _PITCH_CNN_WIDTH, kernel_size=3, padding=1),
            nn.ReLU(),
            nn.Conv2d(_PITCH_CNN_WIDTH, _PITCH_CNN_OUT, kernel_size=3, padding=1),
            nn.ReLU(),
        )
        # Average every square → one (_PITCH_CNN_OUT,) vector for the value path.
        self.pitch_gap = nn.AdaptiveAvgPool2d(1)
        self.proj = nn.Linear(_concat_width(), features_dim)
        self.proj_act = nn.ReLU()
        # Stashed by ``_encode_pitch`` for policy gather (finish-B); cleared by ``consume_pitch_map``.
        self._pitch_map: th.Tensor | None = None

    def forward(self, observations: TensorDict) -> th.Tensor:
        """Encode the Dict obs into SB3's single value-features vector (GAP ‖ non-pitch → 512)."""
        scalars = self._encode_scalars(observations[OBS_KEY_SCALARS].float())
        held_ball_at_action_window_open = self._encode_held_ball_at_action_window_open(observations[OBS_KEY_HELD_BALL_AT_ACTION_WINDOW_OPEN].float())
        turn_action_log = self._encode_turn_action_log(observations[OBS_KEY_TURN_ACTION_LOG].float())
        challenges = self._encode_challenges(observations[OBS_KEY_CHALLENGES].float())
        deck = self._encode_deck(observations[OBS_KEY_DECK].float())
        hand = self._encode_hand(observations[OBS_KEY_HAND].float())
        held = self._encode_held_check(observations[OBS_KEY_HELD_CHECK].float())
        pitch_gap = self._encode_pitch(observations[OBS_KEY_PITCH].float())
        benches = self._encode_benches(observations[OBS_KEY_BENCHES].float())
        return self.proj_act(
            self.proj(
                th.cat(
                    [scalars, held_ball_at_action_window_open, turn_action_log, challenges, deck, hand, held, pitch_gap, benches],
                    dim=1,
                )
            )
        )

    def consume_pitch_map(self) -> th.Tensor:
        """Return the stashed CNN map ``(N, C, H, W)`` and clear it. Requires a prior ``forward``."""
        if self._pitch_map is None:
            raise RuntimeError("no pitch map stashed — features forward must run first")
        pitch_map = self._pitch_map
        self._pitch_map = None
        return pitch_map


    def _encode_scalars(self, scalars: th.Tensor) -> th.Tensor:
        """Encode turn-level numbers: embed phase, scale the other 16 into ~0..1.

        Input shape ``(batch, 17)``. Phase is a discrete enum; the rest are
        counts/scores that we divide by fixed norms so large and small values
        sit on a similar scale for the Linear layers.
        """
        phase = self.phase_emb(self._enum_index(scalars[:, SCALAR_CH_PHASE], TURN_PHASE_VOCAB))
        rest_idx = [i for i in range(SCALAR_COUNT) if i != SCALAR_CH_PHASE]
        rest = scalars[:, rest_idx]
        norms = th.tensor(_SCALAR_NORMS, device=rest.device, dtype=rest.dtype)
        rest = (rest / norms).clamp(0.0, 1.0)
        return th.cat([phase, rest], dim=1)

    def _encode_held_ball_at_action_window_open(self, ball: th.Tensor) -> th.Tensor:
        """Us/not-us 0/1 from Grab It! set (PLAYER_ACTION/SEED). Shape ``(batch, 1)``."""
        return ball[:, 0:1].clamp(0.0, 1.0)

    def _encode_turn_action_log(self, log: th.Tensor) -> th.Tensor:
        """Embed ordered turn log slots. Shape ``(batch, 6, 2)`` → flatten actor+verb embs."""
        actors = self.player_index_emb(self._roster_index(log[:, :, 0]))
        verbs = self.turn_log_action_type_emb(self._enum_index(log[:, :, 1], ACTION_TYPE_VOCAB))
        return th.cat([actors, verbs], dim=-1).flatten(1)

    def _encode_challenges(self, challenges: th.Tensor) -> th.Tensor:
        """Encode the three active challenge slots: condition emb + scaled points.

        Input shape ``(batch, 3, 2)``. Flattened so they concatenate with other
        non-pitch features into one long vector per batch item.
        """
        cond = self.challenge_emb(self._enum_index(challenges[:, :, 0], CHALLENGE_CONDITION_VOCAB))
        points = (challenges[:, :, 1:2].float() / _CHALLENGE_POINTS_NORM).clamp(0.0, 1.0)
        return th.cat([cond, points], dim=-1).flatten(1)

    def _encode_deck(self, deck: th.Tensor) -> th.Tensor:
        """Encode the challenge deck top card + deck/discard sizes.

        Input shape ``(batch, 3)`` = top condition, deckSize, discardSize.
        """
        cond = self.challenge_emb(self._enum_index(deck[:, 0], CHALLENGE_CONDITION_VOCAB))
        counts = (deck[:, 1:].float() / _DECK_COUNT_NORM).clamp(0.0, 1.0)
        return th.cat([cond, counts], dim=1)

    def _encode_hand(self, hand: th.Tensor) -> th.Tensor:
        """Encode our bonus-play hand (up to 6 card codes; 0 = empty slot).

        Input shape ``(batch, 6)``. Each code → emb, then flatten.
        """
        return self.bonus_emb(self._enum_index(hand, BONUS_PLAY_VOCAB)).flatten(1)

    def _encode_held_check(self, held: th.Tensor) -> th.Tensor:
        """Encode a mid-check dice window (skill / block face offer), if any.

        Input shape ``(batch, 5)`` = kind, d6, face0, face1, face2. When no check
        is held, Kotlin still packs a fixed-width row of SENTINELs / zeros.
        """
        if held.shape[-1] != HELD_CHECK_FIELD_COUNT:
            raise ValueError(f"held_check width {held.shape[-1]} != {HELD_CHECK_FIELD_COUNT}")
        kind = self.held_kind_emb(self._enum_index(held[:, 0], AI_HELD_CHECK_KIND_VOCAB))
        d6 = (held[:, 1:2].clamp(min=0.0) / _D6_NORM).clamp(0.0, 1.0)
        faces = self.block_face_emb(self._enum_index(held[:, 2:], BLOCK_DIE_FACE_VOCAB)).flatten(1)
        return th.cat([kind, d6, faces], dim=1)

    def _encode_pitch(self, pitch: th.Tensor) -> th.Tensor:
        """Run the pitch through embeddings + CNN; stash map, return GAP for the value trunk."""
        if pitch.shape[1] != NUMBERS_PER_BOARD_CELL:
            raise ValueError(f"pitch channel count {pitch.shape[1]} != {NUMBERS_PER_BOARD_CELL}")
        if pitch.shape[2] != PLAY_HEIGHT or pitch.shape[3] != PLAY_WIDTH:
            raise ValueError(
                f"pitch spatial shape {tuple(pitch.shape[2:])} != ({PLAY_HEIGHT}, {PLAY_WIDTH})"
            )
        emb = self._encode_occupants(pitch.permute(0, 2, 3, 1))
        spatial = self.pitch_cnn(emb.permute(0, 3, 1, 2).contiguous())
        self._pitch_map = spatial
        return self.pitch_gap(spatial).flatten(1)

    def _encode_benches(self, benches: th.Tensor) -> th.Tensor:
        """Encode dugout slots (us then them). Not a spatial neighbor of the pitch.

        Input shape ``(batch, 2, 10, channels)``. Same per-slot encoding as a
        pitch square, then flattened into the non-pitch vector.
        """
        return self._encode_occupants(benches).flatten(1)

    def _encode_occupants(self, cell_last: th.Tensor) -> th.Tensor:
        """Encode one packed cell (pitch square or bench slot) into floats.

        ``cell_last`` ends with the channel axis (15 pack ints). Shared by pitch
        and benches so "standing ally with the ball" looks the same in both places.
        """
        terrain = self.terrain_emb(self._enum_index(cell_last[..., CELL_CH_TERRAIN], AI_TERRAIN_VOCAB))
        has_ball = cell_last[..., CELL_CH_HAS_BALL].unsqueeze(-1)
        pitch_x = self._embed_pitch_x(cell_last[..., CELL_CH_PITCH_X])
        pitch_y = self._embed_pitch_y(cell_last[..., CELL_CH_PITCH_Y])
        dist_to_ball = (cell_last[..., CELL_CH_DIST_TO_BALL].clamp(min=0.0).unsqueeze(-1) / _DIST_TO_BALL_NORM).clamp(0.0, 1.0)
        player_index = self.player_index_emb(self._roster_index(cell_last[..., CELL_CH_PLAYER_INDEX]))
        team = self.team_emb(self._enum_index(cell_last[..., CELL_CH_TEAM_REL], AI_TEAM_REL_VOCAB))
        status = self.status_emb(self._enum_index(cell_last[..., CELL_CH_STATUS], PLAYER_STATUS_VOCAB))
        ability = self.ability_emb(self._enum_index(cell_last[..., CELL_CH_ABILITY], PLAYER_ABILITY_VOCAB))
        turn_ended = cell_last[..., CELL_CH_TURN_ENDED].clamp(min=0.0).unsqueeze(-1)
        # Empty-square stats are SENTINEL (-1) on the wire — clamp to 0 then scale.
        move = (cell_last[..., CELL_CH_MOVE].clamp(min=0.0).unsqueeze(-1) / _MOVE_NORM).clamp(0.0, 1.0)
        block_dice = (cell_last[..., CELL_CH_BLOCK_DICE].clamp(min=0.0).unsqueeze(-1) / _BLOCK_DICE_NORM).clamp(0.0, 1.0)
        throw_stat = (cell_last[..., CELL_CH_THROW_STAT].clamp(min=0.0).unsqueeze(-1) / _THROW_ARMOUR_NORM).clamp(0.0, 1.0)
        armour = (cell_last[..., CELL_CH_ARMOUR].clamp(min=0.0).unsqueeze(-1) / _THROW_ARMOUR_NORM).clamp(0.0, 1.0)
        can_throw = cell_last[..., CELL_CH_CAN_THROW_TEAMMATE].clamp(min=0.0).unsqueeze(-1)
        return th.cat(
            [
                terrain,
                has_ball,
                pitch_x,
                pitch_y,
                dist_to_ball,
                player_index,
                team,
                status,
                ability,
                turn_ended,
                move,
                block_dice,
                throw_stat,
                armour,
                can_throw,
            ],
            dim=-1,
        )

    def _embed_pitch_x(self, xs: th.Tensor) -> th.Tensor:
        """Map a perspective column (or SENTINEL) to the shared pitch-x embedding.

        Live values are ``0 .. PLAY_WIDTH-1``. SENTINEL / out-of-range use the
        last embedding row (pad), so empty or "no coordinate" is one learned vector.
        """
        xi = xs.round().long()
        valid = (xi >= 0) & (xi < PLAY_WIDTH)
        idx = th.where(valid, xi, th.full_like(xi, PLAY_WIDTH))
        return self.pitch_x_emb(idx)

    def _embed_pitch_y(self, ys: th.Tensor) -> th.Tensor:
        """Map a perspective row (or SENTINEL) to the shared pitch-y embedding.

        Same pad rule as ``_embed_pitch_x``.
        """
        yi = ys.round().long()
        valid = (yi >= 0) & (yi < PLAY_HEIGHT)
        idx = th.where(valid, yi, th.full_like(yi, PLAY_HEIGHT))
        return self.pitch_y_emb(idx)

    @staticmethod
    def _roster_index(codes: th.Tensor) -> th.Tensor:
        """Wire roster id → embedding row. SENTINEL → row 0 (pad); else 1..MAX."""
        c = codes.round().long()
        return th.where(c < 0, th.zeros_like(c), c.clamp(0, PLAYER_INDEX_VOCAB - 1))

    @staticmethod
    def _enum_index(codes: th.Tensor, vocab: int) -> th.Tensor:
        """Wire SENTINEL (-1) or ordinal 0..n-1 → embedding row (last row = pad)."""
        c = codes.round().long()
        pad = vocab - 1
        live_max = max(vocab - 2, 0)
        return th.where(c < 0, th.full_like(c, pad), c.clamp(0, live_max))
