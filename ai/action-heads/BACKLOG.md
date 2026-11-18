# Multi-head backlog (single home)

**This file is the open queue for schema-26 / action-catalog work** — every deviation,
leftover, overnight smell, and join-era hangover that must be revisited. If it only
lives in a `# DEVIATION` / `TODO` comment, it was sneaky — **mirror it here**.

| Not this file | Goes here instead |
|---------------|-------------------|
| Product goals / shape | [`PLAN.md`](PLAN.md) |
| Head catalog + cross-product sizes | [`HEADS.md`](HEADS.md) |
| ActionType / human-GUI | [`action-type-menu.md`](action-type-menu.md) + [`ai/BACKLOG.md`](../BACKLOG.md) AI2.33–35 |
| Live policy narrative | [`PPO_STRATEGY.md`](../PPO_STRATEGY.md) |
| Broader AI tickets | [`ai/BACKLOG.md`](../BACKLOG.md) |

---

## Correct target (do not lose this)

At decision time the model selects from **one maskable set of complete moves** — familiar
Discrete + hard mask — **not** a multi-step factor / head pipeline.

Each menu’s set = **cross product** of that head’s free axes (H1 = 10×165 = **1650**),
masked to legal. Inventory kept products tractable. “Heads” = **which catalog is live**,
not sequential decode. [`PLAN.md` Goals](PLAN.md#goals) · [`HEADS.md` scoreboard](HEADS.md#size-scoreboard-running).

**Failed before — do not revive:** independent factor MultiDiscrete (actor space + dest
space without a joint move set) → illegal combos + assemble-a-move fuzziness (≤15).
Overnight 26 revived that **and** concatenated every specialist into one additive `nvec`.

---

## P0 — wrong vs product goals (fix first)

| # | Smell | Shipped | Target |
|---|-------|---------|--------|
| 1 | Shared **concat** `nvec` | `MultiDiscrete(10,165,2,15,3,6,13)` sum=214; idle→0 | One live catalog = that head’s **product** only |
| 2 | **Factor margins**, no joint product | Independent actor∪dest masks | `Discrete(product)` (or equiv.) over complete moves |
| 3 | Additive “size” docs (`175`) | `10+165` | Products in HEADS (**1650**, …) — docs fixed; kill stragglers |
| 4 | H8 on 165 dests | Shared dest axis | H8 product **~8** |
| 5 | H4+H5 → binary width 3 | Co-list under H4 | HEADS 2+2 or accept width-3 explicitly |
| 6 | Pick-first collisions | Generator order | Real pick-one rule |
| 7 | Soft-mask bias dead | Flags on rows; strength unused | Remap onto **move** logits; ≠ reward |
| 8 | Python mirrors head/`nvec` | `AiPolicyHead` + `HEAD_ACTION_NVEC` | Server-owned / no closed mirror |
| 9 | No obs menu buffer | Action = MultiDiscrete vector | Need *some* fixed-shape story for vec-env |
| 10 | ONNX / expert / BC join-shaped | 16–25 refused; 26 missing; clone Discrete+pack | Export + move-index BC |

### Stamp

Do **not** polish the 214-logit franken-space. Replace with per-head complete-move catalogs.

---

## Master checklist — revisit every leftover

Check off when fixed **or** explicitly accepted with a one-line note in this file.

### A. Action space / sampling (P0 + related)

- [ ] Per-head complete-move catalogs (kill shared concat `nvec`)
- [ ] Joint product sampling (kill independent factor margins)
- [ ] H8 own product ~8
- [ ] H4+H5: keep width-3 **or** restore 2+2; update HEADS + `AiPolicyHeadAxes`
- [ ] Inactive-axis→0 remask (goes away with per-head catalogs)
- [ ] Kotlin `AiPolicyHeadAxes.NVEC` / “shared towers” KDoc — stop describing reuse as design
- [ ] Kotlin `AiPolicyHead` comments (“reuses H1/H2 towers”) — same
- [ ] Fixed-shape story for SubprocVecEnv / rollouts after per-head swap
- [ ] Route vs assigner-only (Kotlin stamps `policyHead` today; Python trusts `legalRows[0]`)
- [ ] Empty-menu assigner → `REGULAR_PLAYER_ACTION` fallback — make hard error if it fires
- [ ] Assigner priority order documented + tested for new co-lists
- [ ] `PLAY_WIDTH` / dest linear duplicated in `heads.py` vs `constants.py` — one owner

### B. Resolve / collisions / TT

- [ ] Pick-one rule (not generator-first)
- [ ] Optional disambig head later (grows product — explicit ask)
- [ ] H1 TT actor: thrown vs thrower (`AiLegalChoiceDto` TODO)
- [ ] Re-run actor×dest collision dumps after TT decision
- [ ] H1e escape×geometry illegal cells — only OK under a real product mask
- [ ] Binary encoding H4 vs H5 differs (0=keep vs 0=DoOver) — document in HEADS when implementing

### C. Soft-mask / curriculum (join-era carry)

- [ ] Remap `softMaskLegal` → active catalog **move** logit bias
- [ ] Wire or delete `policy.soft_mask_strength` (attr retained, unused)
- [ ] Wire or delete env `soft_mask_bias` / `_soft_mask_legal` (builds flags; no logit path)
- [ ] `SOFT_MASK_LOGIT_BIAS` in constants — only used by join-era debug today
- [ ] Keep contract: soft-mask ≠ reward; `passingLegal` grades — **accept** unless changing curriculum
- [ ] Opening soft-mask exposure design (LBR empty-EZ distractors) — still valid under move catalogs?

### D. Policy / features (join-era carry)

- [ ] Empty `net_arch` `{pi:[], vf:[]}` — restore stock MLPs or keep with reason
- [ ] Pitch CNN + GAP without join — lighter trunk? or keep
- [ ] `share_features_extractor=True` required — keep or split
- [ ] Board×move attention — **only** as new named design (not silent join revival)
- [ ] Delete `LegalRowActorCriticPolicy` alias
- [ ] Delete `legal_row_policy.py` shim module (re-export only)
- [ ] Rename package/docs “multi-head” → “per-menu catalog” where it misleads (assemble-a-move)
- [ ] SB3 pickles entire obs `Dict` into zips (`obs.py` DEVIATION) — still true; don’t widen Boxes for train knobs
- [ ] Hyperparams tuned for large Discrete / join (`ent_coef=0.005`, `lr=1e-3`) — re-baseline after catalog lands
- [ ] `gridiron_ai/__init__.py` still says “schema 16 legal-row join scores” + `resolve_legal_row_index` — scrub

### E. Obs / constants stubs (join-era carcass)

- [ ] Delete retired `MAX_LEGAL_MOVES=0`, `FACTORS_PER_LEGAL_MOVE=0`, `ACTION_FACTOR_WIDTHS=[]`, `LEGAL_ROW_SCORE_WIDTH=0`
- [ ] Delete retired obs key string stubs (`OBS_KEY_LEGAL_MOVES`, …) when imports gone
- [ ] Drop `slice_packed_step(..., legal_moves=, soft_mask_legal=)` ignored kwargs
- [ ] Legal menu not in gym Dict — intentional for now; revisit when sidecar needs a buffer
- [ ] `LEGAL_ACTION_KIND_COUNT = ATOMIC_ACTION_COUNT` alias leftover — delete or justify

### F. Actions API stubs

- [ ] Delete `legal_row_action_mask` / `resolve_legal_row_index` raise-stubs
- [ ] Rename `legal_row_action_n` (mask width) or delete

### G. Sidecars / row meta

- [ ] Move sidecars (bonus, throw%, block dice, ball encounter, TD bit, claim certainty, …)
- [ ] Sidecar shape: pad-N vs id→features; value sees all vs chosen
- [ ] ONNX binds same sidecar without reintroducing join-score
- [ ] AI2.32 / AI2.8 pointers when promoting row bits

### H. Catalog / mirrors

- [ ] Drop or **explicitly accept** Python `AiPolicyHead` IntEnum mirror
- [ ] Drop or accept `HEAD_ACTION_NVEC` ↔ Kotlin `NVEC` duplicate
- [ ] H7 leftover list: Kotlin-only (no Python catalog mirror)
- [ ] `ATOMIC_ACTION_COUNT` / other enum-size mirrors — audit vs no-mirrored-enums rule

### I. ONNX / expert / BC

- [ ] Multi-head / per-catalog ONNX export + seat (schema 26)
- [ ] SCHEMA15_DELETE entire `schema15/` package + factory arms
- [ ] Update `Schema15Delete` text (still says “re-export at schema 16+” — wrong post-26)
- [ ] Expert dump: move-index / catalog labels for BC (`ExpertStepRecord` TODO)
- [ ] Rewrite `expert_clone/expert.py` (still pads to `MAX_LEGAL_MOVES` / packed factors)
- [ ] Rewrite `expert_clone/clone.py` (Discrete + join policy class)
- [ ] Rewrite `export_onnx.py` (still calls `encode_legal_rows` — **broken** vs live features)
- [ ] Invalidation: old join zips / ONNX must not silently load

### J. Debug / eval probes (join-era)

- [ ] Opening-mispick snapshot without packed `legal_moves` matrix (`env.py` TODO)
- [ ] `eval_opening_diag.py` — still join-score logit / soft-mask Discrete math
- [ ] `eval_ball_swap_probe.py` — join-score ball flags on packed rows
- [ ] `ppo_update_evidence.py` — soft_mask from join-shaped snapshots
- [ ] Keep `actor_dest_collisions.py` (still useful for pick-one) or rehome

### K. Tests

- [ ] Replace deleted join-only tests with catalog mask/resolve + soft-mask-on-moves
- [ ] Expand `test_heads.py` for product spaces when they land
- [ ] Kotlin assigner / key checks for each head + co-list

### L. Docs scrub

- [ ] [`ACTION_SAMPLING.md`](../ACTION_SAMPLING.md) — still join-score live contract
- [ ] [`PPO_STRATEGY.md`](../PPO_STRATEGY.md) — keep aligned when catalogs land
- [ ] [`OWNERSHIP.md`](../OWNERSHIP.md) — keep aligned
- [ ] Root [`ai/BACKLOG.md`](../BACKLOG.md) AI2.11 / AI2.29 / AI2.32 text still join-flavored
- [ ] HEADS / inventories — any remaining “reuses towers / size +2 / 175”
- [x] PLAN Goals (one maskable set)
- [x] Cross-product scoreboard

### M. Design / product (not blocking train redesign)

- [ ] Atom / bonus as free axes on H1? (multiplies product — nose)
- [ ] Route Discrete vs pending/phase vs assigner-only
- [ ] Nose: disambig head vs richer sidecar + pick-one

### N. Keep / accept (not smells — list so they aren’t “fixed” by accident)

- [x] Soft-mask ≠ reward; `passingLegal` curriculum grade
- [x] One HTTP submit per decision (reward frame) — `env.py` DEVIATION
- [x] Dest = board key; challenge axis = type not slot
- [x] Typed Kotlin resolve keys + `AiPolicyHeadAssigner` (atom-set, not pending-only)
- [x] Conv pitch trunk + schema-25-shaped board obs
- [x] Custom `GridironFeaturesExtractor` vs stock `CombinedExtractor`
- [x] Pin simple roster for v1 (`client.py` DEVIATION / AI2.5)
- [x] Human/GUI leftovers stay in action-type-menu / AI2.33–34 (not this catalog work)

### O. Human / GUI (pointer only)

[`action-type-menu.md` § Human / GUI](action-type-menu.md#human--gui-not-heads) · AI2.33–34.

---

## Leftover inventory (code → checklist)

Every weird/join/overnight thing found in a pass. **Revisit** column = checklist id.

| Leftover | Where | Revisit |
|----------|-------|---------|
| Shared additive `HEAD_ACTION_NVEC` / Kotlin `NVEC` | `heads.py`, `AiPolicyHeadAxes` | A |
| Inactive axes masked to 0 | `heads.py` | A |
| Independent actor/dest margin masks | `build_head_action_mask` | A/B |
| Pick-first on collisions | `resolve_head_action`, mapper | B |
| H4+H5 binary width 3 | `AiPolicyHeadAxes.BINARY` | A |
| H8 shares dest 165 | mask/resolve H1 path | A |
| Python `AiPolicyHead` IntEnum | `heads.py` | H |
| Empty `net_arch` pi/vf | `multi_head_policy.py` | D |
| `soft_mask_strength` unused | `multi_head_policy.py` | C |
| Soft-mask TODO / no logit bias | `heads.py`, `constants.py` | C |
| `soft_mask_bias` env flag without logit path | `env.py`, `train_self_play.py` | C |
| `LegalRowActorCriticPolicy` alias | `multi_head_policy.py` | D |
| `legal_row_policy.py` shim | `model/legal_row_policy.py` | D |
| Retired constants `= 0` / empty | `constants.py` | E |
| Retired obs key strings | `constants.py` | E |
| `slice_packed_step` ignored kwargs | `obs.py` | E |
| Deprecated action raise-stubs | `actions.py` | F |
| Sidecar TODO | `AiLegalActorDest`, PLAN | G |
| TT actor TODO | `AiLegalChoiceDto` | B |
| Expert BC TODO | `ExpertStepRecord`, recorder | I |
| `export_onnx.py` join + `encode_legal_rows` | **broken** vs live `features.py` | I |
| Expert pad `MAX_LEGAL_MOVES` | `expert.py` | I |
| Clone Discrete + old policy | `clone.py` | I |
| ONNX 15 only; 16–25 refuse; 26 missing | `OnnxPolicySession` | I |
| Entire `schema15/` package | `game/opponent/onnx/schema15/` | I |
| Opening snapshot empty `legal_moves` | `env.py` | J |
| `eval_opening_diag` join math | `debug/eval_opening_diag.py` | J |
| `eval_ball_swap_probe` join | `debug/eval_ball_swap_probe.py` | J |
| Package docstring join-score | `gridiron_ai/__init__.py` | D/L |
| `ACTION_SAMPLING.md` join live | docs | L |
| AiPolicyHeadAxes “shared towers” KDoc | Kotlin | A |
| Empty menu → RPA fallback | `AiPolicyHeadAssigner` | A |
| CNN without join / spatial TODO | `multi_head_policy.py`, features | D |
| SB3 pickles obs Dict | `obs.py` DEVIATION | D (accept knobs-off-Box) |
| One submit / decision | `env.py` DEVIATION | N (keep) |
| Pin roster | `client.py` DEVIATION | N (AI2.5) |
| Hyperparams join-era | `train_self_play.py` | D |
| Pickle alias shim | `checkpoints.py` / AI2.20 | broader backlog |
| `passingLegal` / `softMaskLegal` on rows | DTO | C/N |
| No row meta in obs (sidecar hole) | mapper | G |
| Progress/HEADS “reuse” language stragglers | docs | L |

---

## Related engine tickets

| Ticket | Relevance |
|--------|-----------|
| [AI2.32](../BACKLOG.md#ai232--reinvestigate-kotlinpython-legal-row-pack) | Sidecar / typed row meta |
| [AI2.8](../BACKLOG.md#ai28--evaluate-obs-enrichment-vs-encoding-legals) | Board affordances ≠ sidecar |
| [AI2.20](../BACKLOG.md#ai220--remove-local-sb3-pickle-aliases) | Pickle alias cleanup |
| [AI2.5](../BACKLOG.md) (roster rotate) | Pin-roster DEVIATION |
| AI2.33–35 | ActionType / TT / human-GUI |
| AI2.11 / AI2.29 | Still join-flavored text — scrub under L |
