# Action-catalog backlog (single home)

**This file is the open queue for schema-26 / complete-move catalog work** — every
deviation, leftover, overnight smell, and join-era hangover. If it only lives in a
`# DEVIATION` / `TODO` comment, it was sneaky — **mirror it here**.

Three buckets (do not mix them):

| Bucket | Meaning |
|--------|---------|
| **Must revisit** | We intend to change or finish this — open work, not optional forever. |
| **Settled for now** | Good enough to ship against; tradeoffs written so reopen is cheap. |
| **Deferred / won’t do for now** | Explicitly parked — esp. **multi-head policy**. Keep the write-up. |

**Organizing term:** **menu families** **H1…H8** (+ H1e) — still how we carve coach menus
and catalog regions. That is **not** multi-head architecture. [`HEADS.md`](HEADS.md) ·
[`PLAN` § Term](PLAN.md#term-menu-families-still-h1h8).

| Not this file | Goes here instead |
|---------------|-------------------|
| Product goals / shape | [`PLAN.md`](PLAN.md) |
| Menu-family catalog + sizes | [`HEADS.md`](HEADS.md) |
| ActionType / human-GUI | [`action-type-menu.md`](action-type-menu.md) + [`ai/BACKLOG.md`](../BACKLOG.md) AI2.33–35 |
| Live policy narrative | [`PPO_STRATEGY.md`](../PPO_STRATEGY.md) |
| Broader AI tickets | [`ai/BACKLOG.md`](../BACKLOG.md) |

---

## Correct target (do not lose this)

At decision time the model selects from **one maskable Discrete of complete moves** —
familiar hard mask — **not** a multi-step factor pipeline and **not** (for now) a
multi-head policy.

Each **menu family’s** set = **cross product** of free axes (H1 = 10×165 = **1650**),
unioned into one gym via partitioned bands, masked to legal. H1–H8 stay the inventory
IDs. [`PLAN.md`](PLAN.md) · [`HEADS.md` scoreboard](HEADS.md#size-scoreboard-running).

**Failed before — do not revive:** independent factor MultiDiscrete (actor space + dest
space without a joint move set) → illegal combos + assemble-a-move fuzziness (≤15).
Overnight 26 revived that **and** concatenated every specialist into one additive `nvec`.

**Why catalogs got small:** dropping free **kind** (and challenge **slot**) from the
primary encoding is what made per-menu products enumerable (~1650 geometry, tiny
specialists). Old “hundreds of thousands / millions” figures were MultiDiscrete
factor-products or dump archaeology — not live legal-row counts. See
[`ACTION_SAMPLING.md`](../ACTION_SAMPLING.md) § Move space.

---

## Must revisit

Work we still expect to do (or deliberately reject with a written note). Check off when
fixed **or** accepted with one line here.

### Action space / routing

- [x] **Land H2/H3 split** — separate Claim vs Replace bands; `GYM_CATALOG_N` **1870**.
  [PLAN #2](PLAN.md#decisions--single-discrete--mask).
- H4≠H5 kept; H4 width-3 co-list hack **accepted for now** — [PLAN #6](PLAN.md#decisions--single-discrete--mask). Reopen only with explicit ask.
- **Decline per menu family** (not one global Decline index) — [PLAN #7](PLAN.md#decisions--single-discrete--mask).
- [x] Route vs assigner-only — `policyHead` is a peer of `legalRows` on the harness step.
- [ ] Empty-menu assigner → `REGULAR_PLAYER_ACTION` fallback — make hard error if it fires.
- [ ] Assigner priority order documented + tested for new co-lists.
- Multi-head spaces / towers → [Deferred](#deferred--wont-do-for-now--multi-head).

### Resolve / collisions / TT

- [x] **Pick-one in Kotlin AI API** — [`AiCatalogPickOne`](../../backend/src/main/kotlin/com/mhaefele/gridiron/api/ai/mapping/AiCatalogPickOne.kt)
  (no bonus → Mark over Run → lower `BonusPlay.ordinal`). [S4b](#s4b-pick-one--model-sees-no-collisions).
- [ ] **Disambig / tie-break head** (optional, **low priority**) — only if pick-one’s
  ~2.6% silent loses hurt eval. Explicit ask. PLAN sidecar #9.
- [ ] H1 TT actor: thrown vs thrower (`AiLegalChoiceDto` TODO).
- [ ] Re-run actor×dest collision dumps after TT decision.
- [ ] H1e escape×geometry illegal cells — only OK under a real product mask.
- [ ] Binary encoding H4 vs H5 differs (0=keep vs 0=DoOver) — document in HEADS when implementing.

### Soft-mask / curriculum (join-era carry)

- [x] Remap `softMaskLegal` → catalog **move** logit bias (`build_catalog_soft_mask` → obs → policy).
- [x] `policy.soft_mask_strength` + env `soft_mask_bias` wire the bias path (EVAL zeros channel).
- [ ] **Spidey-sense:** soft-mask is “add bias to flagged catalog logits,” but SB3’s
      `_get_action_dist_from_latent` never gets `obs`, so we stash Dict obs across
      `extract_features` / `get_distribution` (`multi_head_policy.py`). Revisit if we
      grow a custom distribution path, drop the obs channel, or SB3 gains an obs-aware
      logit hook — today’s glue is correct but smells like the framework fighting a
      one-line job.
- [ ] Opening soft-mask exposure design (LBR empty-EZ distractors) — still valid under move catalogs?
- Soft-mask ≠ reward / `passingLegal` grades — **keep** unless changing curriculum (listed under Accept).

### Policy / features cleanup

- [ ] Empty `net_arch` `{pi:[], vf:[]}` — restore stock MLPs or keep with reason.
- [ ] Pitch CNN + GAP without join — lighter trunk? or keep with reason.
- [ ] `share_features_extractor=True` required — keep or split with reason.
- [ ] Board×move attention — **only** as new named design (not silent join revival).
- [ ] Delete `LegalRowActorCriticPolicy` alias.
- [ ] Delete `legal_row_policy.py` shim module (re-export only).
- [ ] Rename package/docs “multi-head” → “per-menu catalog” where it misleads (assemble-a-move).
- [ ] Hyperparams tuned for large Discrete / join (`ent_coef=0.005`, `lr=1e-3`) — re-baseline after catalog lands.
- [ ] `gridiron_ai/__init__.py` still says “schema 16 legal-row join scores” + `resolve_legal_row_index` — scrub.
- [ ] SB3 pickles entire obs `Dict` into zips (`obs.py` DEVIATION) — still true; don’t widen Boxes for train knobs (accept knobs-off-Box unless redesigning).

### Obs / actions stubs (carcass)

- [ ] Delete retired `MAX_LEGAL_MOVES=0`, `FACTORS_PER_LEGAL_MOVE=0`, `ACTION_FACTOR_WIDTHS=[]`, `LEGAL_ROW_SCORE_WIDTH=0`.
- [ ] Delete retired obs key string stubs when imports gone.
- [x] Drop `slice_packed_step(..., legal_moves=, soft_mask_legal=)` ignored kwargs.
- [ ] Legal menu not in gym Dict — intentional for now; revisit when sidecar needs a buffer.
- [ ] `LEGAL_ACTION_KIND_COUNT = ATOMIC_ACTION_COUNT` alias leftover — delete or justify.
- [ ] Delete `legal_row_action_mask` / `resolve_legal_row_index` raise-stubs.
- [ ] Rename `legal_row_action_n` (mask width) or delete.

### Sidecars / ONNX / expert / BC

Full decision table (coverage, pad N, interesting-only, vs atom/bonus in gym):
[`PLAN` § Open decisions](PLAN.md#open-decisions-answer-before-implementing).
Related Discrete width choice: [Settled S4](#s4-h1--h1e--actordest--escape-atom--bonus-on-sidecar--pick-one).

- [ ] Answer PLAN sidecar decisions **1–10** (or accept defaults with a one-line note).
- [ ] **Coverage:** every legal vs interesting-only vs hybrid skinny+rich (PLAN #4–5) — lean hybrid if unsure.
- [ ] **Pad N** from measured max legal rows (not `GYM_CATALOG_N`); length/mask channel.
- [ ] **Indexing:** `legalRows` order vs `legalActionId` / catalog index (PLAN #3).
- [ ] Move sidecar columns (bonus, throw%, block dice, ball encounter, TD bit, claim certainty, …) — skinny vs rich set (PLAN #6).
- [ ] Value/policy: attend all candidates vs chosen-only (PLAN #7).
- [ ] Confirm interaction with **atom/bonus in gym** (S4) **or** low-priority disambig head:
  choice identity in Discrete **or** sidecar/pick-one/disambig — not a silent third path.
  PLAN sidecar decisions #8–9.
- [ ] ONNX binds same sidecar without reintroducing join-score (PLAN #9).
- [ ] Multi-head / per-catalog ONNX export + seat (schema 26).
- [ ] SCHEMA15_DELETE entire `schema15/` package + factory arms.
- [ ] Update `Schema15Delete` text (still says “re-export at schema 16+” — wrong post-26).
- [ ] Expert dump: move-index / catalog labels for BC (`ExpertStepRecord` TODO).
- [ ] Rewrite `expert_clone/expert.py` (still pads to `MAX_LEGAL_MOVES` / packed factors).
- [ ] Rewrite `expert_clone/clone.py` (Discrete + join policy class).
- [ ] Rewrite `export_onnx.py` (still calls `encode_legal_rows` — **broken** vs live features).
- [ ] Invalidation: old join zips / ONNX must not silently load.
- [ ] AI2.32 / AI2.8 pointers when promoting row bits.

### Debug / eval / tests / docs scrub

- [ ] Opening-mispick snapshot without packed `legal_moves` matrix (`env.py` TODO).
- [ ] `eval_opening_diag.py` — still join-score logit / soft-mask Discrete math.
- [ ] `eval_ball_swap_probe.py` — join-score ball flags on packed rows.
- [ ] `ppo_update_evidence.py` — soft_mask from join-shaped snapshots.
- [ ] Keep `actor_dest_collisions.py` (still useful for pick-one) or rehome.
- [ ] Replace deleted join-only tests with catalog mask/resolve + soft-mask-on-moves.
- [ ] Expand `test_heads.py` for product spaces when they land.
- [ ] Kotlin assigner / key checks for each head + co-list.
- [ ] [`ACTION_SAMPLING.md`](../ACTION_SAMPLING.md) — still join-score live contract.
- [ ] [`PPO_STRATEGY.md`](../PPO_STRATEGY.md) / [`OWNERSHIP.md`](../OWNERSHIP.md) — keep aligned.
- [ ] Root [`ai/BACKLOG.md`](../BACKLOG.md) AI2.11 / AI2.29 / AI2.32 text still join-flavored.
- [ ] HEADS / inventories — any remaining “reuses towers / size +2 / 175”.

### Catalog / mirrors

- [x] **Kotlin stamps `catalogIndex` (gym Discrete index) on each `legalRows` entry** —
  Python mask/resolve read the index; stop re-encoding bands in `heads.py`. Still need
  `GYM_CATALOG_N` (or server metadata) for `Discrete(n)`. Aligns with no-mirrored-enums;
  band layout stays server-owned (`AiPolicyHeadAxes.catalogIndex`).
- [x] Dropped Python `AiPolicyHead` IntEnum + band-ladder / `encode_*` from `heads.py`
  (live path reads `catalogIndex` only; fixture band math lives in `test_heads.py`).
  Keep literal `GYM_CATALOG_N = 1870` until server metadata owns Discrete(n).
- [ ] H7 leftover list: Kotlin-only (no Python catalog mirror).
- [ ] `ATOMIC_ACTION_COUNT` / other enum-size mirrors — audit vs no-mirrored-enums rule.

### Schema versioning

- [ ] **No `schemaVersion` bump** until the complete-move catalog impl is **ready to test**
  (see [`PLAN.md` § Schema versioning](PLAN.md#schema-versioning)). Stay on **26** through
  iteration; one bump when the train/eval path is the cut you want to lock.

---


## Deferred / won’t do for now — multi-head

**Not deleting menu families.** We still say **H1–H8** / H1e and keep [`HEADS.md`](HEADS.md).
What is parked is **multi-head as policy architecture**.

| Parked idea | Why it looked good | Why not now |
|-------------|-------------------|-------------|
| True per-family `Discrete(n)` swap (H7=`13`, H1=`1650`, …) | Pure index meaning; no idle bands | Vec-env wants one fixed space; **one Discrete(1870)+mask already works** |
| Separate neural towers / `ModuleDict` | No shared Linear cross-talk across families | Wiring, ONNX seats, checkpoint versioning; hard mask already blocks sampling pollution |
| Treating “heads” as the product | Matched H1–H8 inventory | Conflates **menu families** with ≤15 assemble-a-move “heads” |
| Bundling catalog + multi-head as one initiative | Bands fell out of the inventory | Catalog alone was the win; specialization is optional |

**Reopen only if** eval shows one Linear + hard mask is not enough isolation, or space-swap
becomes cheap. Explicit ask — do not quietly revive.

PLAN twin: [`PLAN` Deferred](PLAN.md#deferred--wont-do-for-now--multi-head) · suggestions for
the single Discrete: [`PLAN` suggestions](PLAN.md#suggestions--single-discrete--mask).

---

## Settled for now (could reopen)

Current decisions. **Not** “must change.” Each block keeps tradeoffs so reopening is cheap.
Move an item into **Must revisit** only when we decide the compromise failed.

### S0. Complete-move catalog yes; multi-head policy deferred

**Decision today:** ship **(1)** one maskable complete-move Discrete (jettison free kind;
partitioned bands). **(2)** Multi-head *policy* (per-family gym spaces / towers) is
**deferred** — see [Deferred](#deferred--wont-do-for-now--multi-head).

Keep **menu families H1–H8** as the organizing inventory (`policyHead`, [`HEADS.md`](HEADS.md));
that stamp is mask/resolve metadata, not a multi-head net.

Accepted single-Discrete knobs: [PLAN decisions #1–5](PLAN.md#decisions--single-discrete--mask).

| Initiative | Status |
|------------|--------|
| Complete-move catalog | **Live** — the win |
| Menu families H1–H8 | **Live** — how we name regions / menus |
| Multi-head policy (spaces / towers) | **Deferred** |
| Split H2/H3 catalog bands | **Done** — live **1870** |

### S1. Partitioned bands — one gym `Discrete(1870)`

**Decision today:** non-overlapping bands in one fixed gym width (`GYM_CATALOG_N` =
**1870**). Index meaning is stable **per band**. Multi-head per-family spaces deferred.

| Band | Gym range | Width | Menu family |
|------|-----------|------:|-------------|
| Geometry actor×dest | **`[0, 1650)`** | **1650** | H1 + H1e takes (**shared**) |
| Escape slot | **`[1650, 1651)`** | **1** | H1e escape (**shared** slot) |
| Claim challenge type | **`[1651, 1666)`** | **15** | H2 |
| Replace challenge type | **`[1666, 1681)`** | **15** | H3 |
| H4 binary | **`[1681, 1684)`** | **3** | H4 (co-list — PLAN #6) |
| H5 binary | **`[1684, 1686)`** | **2** | H5 |
| H6 faces | **`[1686, 1692)`** | **6** | H6 |
| H7 play/decline | **`[1692, 1705)`** | **13** | H7 |
| H8 dest-linear | **`[1705, 1870)`** | **165** | H8 |

Canonical copy: [`HEADS.md` scoreboard](HEADS.md#size-scoreboard-running) **Gym range** column.

**History:** overlapped pad-to-max (`Discrete(3300)`, index `k` meaning depends on head)
**retired**. Schema ≤15 = MultiDiscrete factor bundle. Join-score = `Discrete(1024)`.

#### Tradeoffs — one gym space vs true per-head spaces

**One gym space (live A1 bands):**

| Pro | Con |
|-----|-----|
| Stock MaskablePPO + SubprocVecEnv: one fixed `action_space` forever | Idle bands unused most steps; still better than overlapped 3300 |
| Simple env wiring; no space swap / policy branch | Replay / BC / ONNX / debug must carry `policyHead` or labels are lies |
| One `action_net` Linear → 1870 | Shared trunk→logit map can still cross-talk across bands |
| Stable index **within** a band (unlike overlapped pad) | Not the product goal’s ideal “when H7 live, space is Discrete(13)” |

**True per-family spaces (deferred — was preferred long-term):**

| Pro | Con |
|-----|-----|
| Index meaning stable for that head — no union-typed forever-int | SB3 vec-env wants homogeneous spaces — need swap, dict-of-envs, or custom wrapper |
| Train/consult only the live catalog width | More wiring: route head → space → mask → resolve; ONNX seats per head |
| Matches product goal + SE instinct | Resume/checkpoints must version per-head towers if towers land |
| Natural fit for separate neural towers | Slightly more code paths to test |

True per-family spaces / towers are **deferred** (not a Must). Reopen only with an
explicit ask — [Deferred](#deferred--wont-do-for-now--multi-head).

### S2. Band shares — geometry/escape kept; H2/H3 split decided

**Still shared:** H1 and H1e **geometry** (+1650); one **escape** slot (+1).

**Decided — land next:** H2 Claim and H3 Replace get **separate** +15 bands (no shared
type band). Target gym **1870**. Must: [Action space](#action-space--routing).

| Keep (geometry / escape) | H2/H3 split (decided) |
|--------------------------|------------------------|
| Same board-key meaning for actor×dest | Claim type-4 ≠ Replace type-4 in the Discrete |
| Smaller than duplicating 1650 for H1e | +15 idle when the other window is live |

Also: [merge H1+H1e?](#s5-h1-vs-h1e--separate-heads-shared-geometry) still soft.

### S3. H8 Ball Guard = **coordinate (dest)**, not direction

**Decision today:** encode place-ball as **pitch dest** (linear **165**), same board-key
family as H1. **Not** compass/direction indices. Live band width **165**; mask leaves the
few legal bounce squares (~≤8 this step).

| Keep dest **165** (settled) | Rejected / do not reopen lightly |
|-----------------------------|----------------------------------|
| Coordinate = board key; matches “dest is always the key” | Direction / facing axis |
| Mask handles “only a few legal squares” | Discrete(~8) pad of anonymous bounce slots (unstable order) |
| Same linearization as geometry | Shrinking catalog for density alone |

### S4. H1 / H1e = actor×dest (± escape); atom / bonus on sidecar + pick-one

**Decision today:** primary catalog does **not** free-axis kind or bonus. Engine may
still emit multiple rows for one catalog cell; **resolve collapses to one**
([S4b](#s4b-pick-one--model-sees-no-collisions)). Widen product or add a disambig
head only if pick-one proves too lossy (nose below — low urgency given ~2.6%).

**Coupled sidecar questions** (do not answer in isolation): under pick-one, the model
never *chooses* among twins — sidecar is for outcome affordances (throw%, TD, ball),
not a substitute Discrete for “which twin.” If we later **widen** the gym product
with atom and/or bonus, choice identity moves into the Discrete cell. Either way
sidecar ≠ `GYM_CATALOG_N`. See [PLAN sidecar #4–9](PLAN.md#open-decisions-answer-before-implementing).

### S4b. Pick-one — model sees no collisions

**Decision today:** from the **model’s** perspective there are **no collisions**.
Each masked catalog index maps to **one** `legalActionId`. When the engine offered
several rows for the same cell (Run vs Mark, bonus twins, … — ~**2.6%** of steps),
the **Kotlin AI API** collapses to one row ([`AiCatalogPickOne`](../../backend/src/main/kotlin/com/mhaefele/gridiron/api/ai/mapping/AiCatalogPickOne.kt))
before `legalRows` leave the server. GUI `/legal-actions` stays full.

**Named rule (stable):**

1. Prefer **no** `requiredBonusCard`
2. Prefer **Mark** over **Run** only when both are Mark/Run (do not demote TT / others under Run)
3. Prefer lower `BonusPlay.ordinal` (“first” bonus index)
4. Else keep earlier generator order

Happy with that default: rare enough that silent pick-one is fine.

| Keep pick-one (default) | Reopen later |
|-------------------------|--------------|
| Model API stays “one cell → one move”; catalog stays 1650 | Widen atom/bonus into Discrete ([S4](#s4-h1--h1e--actordest--escape-atom--bonus-on-sidecar--pick-one)) |
| No second head / no multi-step decode on collision steps | Low-priority **disambig** head (Must · resolve) |
| ~2.6% steps may get a suboptimal twin | Only if eval shows that floor matters |

**Not** “collisions don’t exist in the engine” — they do; we hide them on the AI harness path.

**Axis widths (from PLAN progress):**

| Axis | H1 | H1e | Notes |
|------|---:|----:|-------|
| actor | **10** | **10** | roster; often singleton on H1e |
| dest | **165** | **165** | pitch squares |
| escape | — | **2** | take \| decline |
| atom (kind) | **10** | **7** | menu-local — **not** free today |
| bonus type | **6** | **5** | **none** + geometry twins / grants — **not** free today |

**Product sizes if we widen** (complete-move width before mask):

| Spec | H1 | H1e | What collisions it can express |
|------|---:|----:|--------------------------------|
| actor×dest (default) | **1 650** | — | none — pick-one / sidecar |
| actor×dest×escape (default) | — | **3 300** | none beyond escape |
| + atom only | **16 500** | **23 100** | Run vs Mark (bare); not Weave vs Sprint |
| + bonus only | **9 900** | **16 500** | Weave vs Sprint / twin spends; **not** bare Run vs Mark |
| + atom + bonus | **99 000** | **115 500** | all four H1 signatures in [`HEADS.md`](HEADS.md#collisions-under-pick-one) |
| Later: small disambig head | 1650×*k* | 3300×*k* | *k* ≈ collision classes (~4) |

Do **not** use full `BonusPlay` (**20**) or full `AtomicAction` (**18**) as H1 axes —
menu-local subsets only. Full-vocab ≈ 10×165×18×21 ≈ **623 700** (nonsense).

#### Tradeoffs

| Keep actor×dest + sidecar / pick-one | Widen product with atom and/or bonus |
|--------------------------------------|--------------------------------------|
| Small logits (**1650** / **3300**); fast mask + sample | Logits ×6–×70; more RAM / slower Discrete head; sparser masks |
| Matches “shrink what counts as a move” (kind jettison) | Policy can **choose** Run vs Mark / Weave vs Sprint — no silent pick-one |
| Risk: pick-one wrong → floor on ~2.6% colliding steps | Risk: credit dilute across mostly-illegal cells; harder exploration |
| Sidecar must be readable or twins are invisible | Sidecar still useful for throw% / ball / claims — just not for *choice* identity |
| Still one-shot Discrete (good vs ≤15 factor fuzz) | Also one-shot if axes stay in the **joint** product. **Bad** if atom/bonus become a *second* sequential head |

**Pitfalls if reopened badly**

- Sequential “pick dest, then kind, then bonus” = ≤15 assemble-a-move again.
- Bonus as free axis when card isn’t in hand → mask must be airtight.
- H1e often has a **fixed** grant atom — ×7 atom there is mostly dead; prefer H1 first.
- Compact alternative: keep 1650 primary + **disambig only on colliding keys** (small *k*) —
  listed under Must · resolve as **low priority** (behind soft-mask / pick-one / spaces / ONNX).

### S5. H1 vs H1e — separate heads, shared geometry

**Decision today:** separate Kotlin heads; **shared** geometry band + shared escape (see S2).

| Keep separate | Merge into one head |
|---------------|---------------------|
| Escape is a real extra axis on H1e | One less assigner branch / mirror |
| Clearer menus in dumps | Shared band already couples logits |
| Matches PLAN working shape | Merge without escape axis would lie about H1e |

### S6. Dest linear uses `constants.PLAY_WIDTH`

**Decision today:** board linearization pinned to play-width constant (done). Reopen only
if pitch encoding changes.

---

## Accept / keep (not smells)

Listed so they are not “fixed” by accident.

- [x] **Pick-one on catalog collisions** — model sees no collisions (~2.6% hide a twin);
  disambig / widen only if eval hurts ([S4b](#s4b-pick-one--model-sees-no-collisions))
- [x] **H8 Ball Guard by coordinate (dest 165)**, not direction ([S3](#s3-h8-ball-guard--coordinate-dest-not-direction))
- [x] **Decline per menu family** — not one shared Decline cell across H5/H7/H1e/… ([PLAN #7](PLAN.md#decisions--single-discrete--mask))
- [x] H4≠H5 as separate families; H4 width-3 co-list hack OK for now ([PLAN #6](PLAN.md#decisions--single-discrete--mask))
- [x] Soft-mask ≠ reward; `passingLegal` curriculum grade
- [x] One HTTP submit per decision (reward frame) — `env.py` DEVIATION
- [x] Dest = board key; challenge axis = type not slot
- [x] Typed Kotlin resolve keys + `AiPolicyHeadAssigner` (atom-set, not pending-only)
- [x] Conv pitch trunk + schema-25-shaped board obs
- [x] Custom `GridironFeaturesExtractor` vs stock `CombinedExtractor`
- [x] Pin simple roster for v1 (`client.py` DEVIATION / AI2.5)
- [x] Human/GUI leftovers stay in action-type-menu / AI2.33–34 (not this catalog work)
- [x] Kill shared concat MultiDiscrete `nvec` / factor margins
- [x] Partitioned bands (`Discrete(1870)`) — non-overlapping index meanings (settled S1; true per-head still Must)
- [x] H1/H1e share geometry; shared escape; H2/H3 share challenge (settled S2)
- [x] Dest linear uses `constants.PLAY_WIDTH`
- [x] PLAN Goals (one maskable set) + cross-product scoreboard

### Human / GUI (pointer only)

[`action-type-menu.md` § Human / GUI](action-type-menu.md#human--gui-not-heads) · AI2.33–34.

---

## Leftover inventory (code → bucket)

Every weird/join/overnight thing found in a pass. **Bucket** = Must section or Settled id.

| Leftover | Where | Bucket |
|----------|-------|--------|
| Pick-first on collisions | `resolve_head_action`, mapper | Must · resolve |
| H4+H5 binary width 3 | `AiPolicyHeadAxes.BINARY` | Must · spaces |
| H8 shares dest 165 | Kotlin H8 band | Settled S3 |
| Empty `net_arch` pi/vf | `multi_head_policy.py` | Must · policy |
| Soft-mask catalog bias | `heads.py` / `obs.py` / `multi_head_policy.py` | **Done** |
| `LegalRowActorCriticPolicy` alias | `multi_head_policy.py` | Must · policy |
| `legal_row_policy.py` shim | `model/legal_row_policy.py` | Must · policy |
| Retired constants `= 0` / empty | `constants.py` | Must · stubs |
| Retired obs key strings | `constants.py` | Must · stubs |
| Sidecar TODO | `AiLegalActorDest`, PLAN | Must · sidecars |
| TT actor TODO | `AiLegalChoiceDto` | Must · resolve |
| Expert BC TODO | `ExpertStepRecord`, recorder | Must · ONNX/BC |
| `export_onnx.py` join + `encode_legal_rows` | **broken** vs live `features.py` | Must · ONNX/BC |
| Expert pad `MAX_LEGAL_MOVES` | `expert.py` | Must · ONNX/BC |
| Clone Discrete + old policy | `clone.py` | Must · ONNX/BC |
| ONNX 15 only; 16–25 refuse; 26 missing | `OnnxPolicySession` | Must · ONNX/BC |
| Entire `schema15/` package | `game/opponent/onnx/schema15/` | Must · ONNX/BC |
| Opening snapshot empty `legal_moves` | `env.py` | Must · debug |
| `eval_opening_diag` join math | `debug/eval_opening_diag.py` | Must · debug |
| `eval_ball_swap_probe` join | `debug/eval_ball_swap_probe.py` | Must · debug |
| Package docstring join-score | `gridiron_ai/__init__.py` | Must · docs |
| `ACTION_SAMPLING.md` join live | docs | Must · docs |
| AiPolicyHeadAxes “shared towers” KDoc | Kotlin | Must · docs / Settled S1 |
| Empty menu → RPA fallback | `AiPolicyHeadAssigner` | Must · spaces |
| CNN without join / spatial TODO | `multi_head_policy.py`, features | Must · policy |
| SB3 pickles obs Dict | `obs.py` DEVIATION | Must · policy (knobs-off-Box) |
| One submit / decision | `env.py` DEVIATION | Accept |
| Pin roster | `client.py` DEVIATION | Accept (AI2.5) |
| Hyperparams join-era | `train_self_play.py` | Must · policy |
| Pickle alias shim | `checkpoints.py` / AI2.20 | broader backlog |
| `passingLegal` / `softMaskLegal` on rows | DTO | Must · soft-mask / Accept |
| No row meta in obs (sidecar hole) | mapper | Must · sidecars |
| Progress/HEADS “reuse” language stragglers | docs | Must · docs |
| Atom / bonus as free axes on H1/H1e | PLAN nose | Settled S4 |
| Multi-head routing vs catalog-only | this file S0 | Settled S0 |
| H1/H1e merge | PLAN / S5 | Settled S5 |
| Split shared escape / H2+H3 | S2 | Settled S2 |

---

## Related engine tickets

| Ticket | Relevance |
|--------|-----------|
| [AI2.32](../BACKLOG.md#ai232--reinvestigate-kotlinpython-legal-row-pack) | Sidecar / typed row meta |
| [AI2.8](../BACKLOG.md#ai28--evaluate-obs-enrichment-vs-encoding-legals) | Board affordances ≠ sidecar |
| [AI2.20](../BACKLOG.md#ai220--remove-local-sb3-pickle-aliases) | Pickle alias cleanup |
| [AI2.5](../BACKLOG.md) (roster rotate) | Pin-roster DEVIATION |
| AI2.33–35 | ActionType / TT / human-GUI |
| AI2.11 / AI2.29 | Still join-flavored text — scrub under Must · docs |
