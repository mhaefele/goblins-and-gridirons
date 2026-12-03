# Soft-mask preference (sampling tilt)

**Live action contract** (schema 26): complete-move `Discrete(1870)` + hard mask —
[`PPO_STRATEGY.md`](PPO_STRATEGY.md). Catalog bands —
[`AiPolicyHeadAxes`](../backend/src/main/kotlin/com/mhaefele/gridiron/api/ai/dto/AiPolicyHeadAxes.kt).
Open work — [`action-heads/BACKLOG.md`](action-heads/BACKLOG.md).

This file owns **soft-mask only** (train sampling exposure). Historical factor /
join-score packing inventories are deleted; model upgrade candidates live in
[`PPO_STRATEGY.md` § Next model upgrades](PPO_STRATEGY.md#next-model-upgrades).

Backlog stub: [AI2.11](BACKLOG.md#ai211--action-sampling--factor-space-inventory)
(close when soft-mask docs are enough).

---

## Soft-mask ≠ reward

Soft-mask only means **look at / sample these catalog cells** (logit bias). Good/bad
is entirely the reward (curriculum slap/bonus, terminal, …). Fail distractors on the
soft-mask set are intentional exposure — then reward grades the look.

| Mechanism | Job |
|-----------|-----|
| Hard legality mask | Only legal complete-move cells |
| Soft-mask bias | Preferred cells get `+SOFT_MASK_LOGIT_BIAS × strength` |
| Reward / curriculum ± | Grades what happened after the look |

## Wire

- Server flags `softMaskLegal` on harness `legalRows`.
- Env builds `soft_mask_legal` int8 × `GYM_CATALOG_N` (1 at flagged `catalogIndex`).
- Policy adds bias on logits; feature extractor **ignores** the channel.
- Strength is a live `policy.soft_mask_strength` attr (default `1.0`) — **not** packed
  into the Box (SB3 pickles `observation_space` into every zip).

**Train** packs flags when `soft_mask_bias=True`. **Eval** `EVAL` mode zeros the
channel (unaided ranking); `TRAIN` eval keeps bias on.

## Do not

- Treat soft-mask as “preferred = correct / pays.”
- Hard-remove distractors from the legal set (broke eval transfer).
- Encode train juice into the soft-mask Box.
- Equal-bias LBR pickup and empty-EZ (relative softmax unchanged — dropped).
