# PPO strategy (policy + learning)

**Single detailed home for how MaskablePPO decides and learns.** Curriculum phase
gates, drill mix amounts, and per-cycle cadence live in
[`TRAINING_ROADMAP.md`](TRAINING_ROADMAP.md) — this file owns the *policy
architecture* and the *learning-signal contract*, not the scenario ladder.

**Merge path:** [`action-heads/PLAN.md`](action-heads/PLAN.md) is the product
direction (**one Discrete + mask**; **menu families H1–H8**) and is intended to
**become** this doc’s narrative home. Multi-head *policy* is deferred. Until merge:
PLAN = where we are going; this file = live contract;
[`action-heads/BACKLOG.md`](action-heads/BACKLOG.md) = must / settled / deferred.
Keep the three aligned.

Related: [`DESIGN.md`](DESIGN.md) (wire locks) ·
[`ACTION_SAMPLING.md`](ACTION_SAMPLING.md) (soft-mask + older sampling inventory —
scrub still join-flavored) · [`OWNERSHIP.md`](OWNERSHIP.md) ·
[`PPO_LEARNING_DEBUG.md`](PPO_LEARNING_DEBUG.md) (incident notes, not the strategy).

**Live contract:** schema **26** — Kotlin `policyHead` selects a **band** in
`Discrete(1855)` (partitioned **complete-move** catalogs) + hard mask; resolve → id.
Join-score / packed `legalMoves` / franken MultiDiscrete `nvec` are **deleted**.

---

## Gym space mental model

The gym `Discrete` **enumerates real complete moves** for the live menu — board
keys like actor×dest, challenge type, play-or-decline, keep/reroll — not a factor
soup and not a pad of anonymous legal-row slots.

| Era | What the Discrete meant | Smell |
|-----|-------------------------|-------|
| ≤15 MultiDiscrete | Factor axes (actor × kind × …) — assemble a move | Illegal combos; fuzz |
| 16–25 join-score | Index into a padded **legal-row list** (≤1024) + score rows | Anonymous slots; join |
| **26+ catalogs** | Index into a **catalog of complete moves** (bands / per-head) | Mask → actually legal |

Dropping free **kind** made catalogs enumerable (geometry **1650**, specialists tiny).
Hard mask = “which of those real moves are legal *this* step.” Old million-scale
numbers were factor-products / dump stats — not this gym width.

---

## One-sentence strategy

**Sample one index from the live head’s maskable complete-move band** (H1/H1e
geometry **1650**, shared escape, H2/H3 type **15**, … — total gym **1855**),
resolve to `legalActionId`, train MaskablePPO on harness rewards. Soft-mask not
remapped onto catalog logits yet.
[`PLAN`](action-heads/PLAN.md) · [`HEADS`](action-heads/HEADS.md) ·
[`BACKLOG`](action-heads/BACKLOG.md).

---

## Stock framework vs our deviations

### Riding the rails (standard SB3 / sb3-contrib)

| Piece | Stock behavior |
|-------|----------------|
| Algo | `MaskablePPO` + `MaskableActorCriticPolicy` |
| Obs | Gym `Dict`; `extract_features(obs)` → one `features_dim` vector |
| Value | `mlp_extractor` + `value_net` on that vector |
| Action space | `Discrete(n)` + `MaskableCategoricalDistribution` (hard mask) over a **catalog of complete moves** |
| Train loop | collect rollouts → GAE → `evaluate_actions` → PPO update |

### Deviations (why we left the rails)

| Deviation | Why | Revisit? |
|-----------|-----|:--------:|
| Custom `GridironFeaturesExtractor` instead of `CombinedExtractor` | Stock would Flatten each Box; we embed cells + Conv2d pitch | keep |
| Empty `net_arch` `{pi: [], vf: []}` | Keep 512-d extractor features for the action net / critic (stock `[64,64]` would crush) | maybe restore MLPs |
| `Discrete(1855)` partitioned bands | One fixed vec-env width; menu-family regions (H1–H8); not factor junk | multi-head spaces/towers **deferred** — [BACKLOG](action-heads/BACKLOG.md#deferred--wont-do-for-now--multi-head) |
| Soft-mask strength retained; **bias not applied** | Flags on `legalRows` | **yes** |
| Python `AiPolicyHead` enum mirror | Mask/resolve by name | **yes** — [no-mirrored-enums](../.cursor/rules/no-mirrored-enums.mdc) |
| H1e separate from H1 | Escape sibling menu | revisit merge — [BACKLOG S5](action-heads/BACKLOG.md#s5-h1-vs-h1e--separate-heads-shared-geometry) |

Full overnight inventory: [`action-heads/BACKLOG.md`](action-heads/BACKLOG.md).

### Value trunk vs action heads (do not confuse)

| Path | Pitch after CNN `(N,128,15,11)` | Role |
|------|--------------------------------|------|
| **Value / shared features** | **GAP** → 128-d ‖ non-pitch → Linear → **512** | SB3 critic + MultiDiscrete action net input |
| **Action** | *(no per-row join)* — stock MultiCategorical towers on the 512-d features | Mask from `legalRows`; resolve → id |

There is **no** live board×move cross-attn. Reintroducing evaluate-every-row join or
dest-conditioned attention is a **new named design**, not a silent default — see
[`.cursor/rules/spatial-legal-join.mdc`](../.cursor/rules/spatial-legal-join.mdc).

---

## Stack

| Layer | Choice |
|-------|--------|
| Loop | HTTP against Kotlin `/api/ai/...` (`scripts/train_self_play.py`) |
| Algo | SB3-Contrib **MaskablePPO** |
| Obs | Gym `Dict` board/hand only — sliced from Kotlin packed float vector (`schemaVersion` **26**; board layout still schema-25-shaped) |
| Legal menu | Typed harness `legalRows` (`AiPolicyHead` + resolve keys) — **not** in the Dict |
| Action | `Discrete(1855)` = catalog index of a **complete move** in the live band → resolve |
| Policy class | `MultiHeadActorCriticPolicy` (`LegalRowActorCriticPolicy` = alias) |
| Features | `GridironFeaturesExtractor` (CNN + GAP; no `encode_legal_rows`) |
| Head catalog | [`action-heads/HEADS.md`](action-heads/HEADS.md) · mental model [`PLAN`](action-heads/PLAN.md#gym-space-in-one-breath) |
| Product play | ONNX: schema **15** still seatable; join-score **16–25 refused**; multi-head **26 export TODO** |

Python does **not** invent eligibility. Kotlin assigns the head and packs resolve keys;
Python masks, samples, and matches.

---

## Forward pass (what the net does)

```text
Dict obs (board / hand only — no legal_moves tensor)
  pitch (15,15,11) → emb → Conv2d×3 → map (128,15,11)
  benches / scalars / challenges / deck / hand / held → non_pitch
  GAP(map) ‖ non_pitch → Linear → 512          # SB3 features_dim

POLICY (stock Maskable Discrete on 512-d):
  logits over Discrete(GYM_CATALOG_N=1855)
    # each index = one complete move in some head's catalog band
  hard mask from build_head_action_mask(legalRows)
    # True = that complete move is legal this step (live band only)
  sample catalog index
  resolve_head_action → legalActionId
    # pick-one on H1 collisions: model sees one cell → one id (S4b)
  # TODO: soft-mask logit bias on catalog indices (flags on rows today)
```

Bands: `gridiron_ai/model/heads.py` + Kotlin `AiPolicyHeadAxes`.
Board encode: `features.py`. Assigner / keys: `AiPolicyHeadAssigner`,
`AiLegalChoiceMapper`. Layout: [`BACKLOG` S1](action-heads/BACKLOG.md#s1-partitioned-bands--one-gym-discrete1855).

### Board encoding

- Pitch gym shape: `(C,H,W) = (15, 15, 11)`.
- Per-cell emb → `_OCCUPANT_WIDTH` (**64**) → Conv2d `64→64→128` → map
  **(N, 128, 15, 11)**.
- **Value / features:** GAP map → 128 ‖ non-pitch → Linear → **512**.
- Benches are a table (not convolved).
- Wire / pack channel widths: `gridiron_ai/model/constants.py` (`CELL_CH_*`,
  schema 26 bumps the **action** contract; board cell layout unchanged from 25).

#### Per-cell / bench channels (15)

Same layout for every pitch square and every bench slot. Shared `EMBED_DIM = 8`.
Pack = 1 float/int per channel; **Feat** = size after encode (**64** total).
**Player?** = occupant-only (`SENTINEL` when empty). Square geometry + ball first;
occupant fields last.

| Ch | Field | Player? | Definition | Encode | Vocab | Feat |
|---:|-------|:-------:|------------|--------|------:|-----:|
| 0 | terrain | no | Square type (pitch / EZ / bench / …) | emb | 7 | 8 |
| 1 | hasBall | no | Ball on this square — loose **or** held by occupant (always false on bench) | 0/1 | — | 1 |
| 2 | pitchX | no | This square’s perspective column `0..W-1` (`SENTINEL` on bench) | pitch-x emb | 12 | 8 |
| 3 | pitchY | no | This square’s perspective row `0..H-1` (`SENTINEL` on bench) | pitch-y emb | 16 | 8 |
| 4 | distToBall | no | Chebyshev steps to the on-pitch ball (`SENTINEL` if none / on bench) | `/max(W,H)` | — | 1 |
| 5 | playerIndex | **yes** | Roster id `1..10`; same id as head `actorIndex` when this player acts | emb | 11 | 8 |
| 6 | teamRel | **yes** | Us vs them relative to perspective seat | emb | 3 | 8 |
| 7 | status | **yes** | Standing / prone / reserves (dugout usually reserves) | emb | 4 | 8 |
| 8 | turnEnded | **yes** | This player already finished their action this team-turn | 0/1 | — | 1 |
| 9 | move | **yes** | Move allowance (1..6 or random-d6 code) | `/10` | — | 1 |
| 10 | blockDice | **yes** | Printed block-dice **stat** (not declare-time pool on a Block legal) | `/3` | — | 1 |
| 11 | throwStat | **yes** | Printed throw threshold / unthrowable code (not P(success) on a throw legal) | `/10` | — | 1 |
| 12 | armour | **yes** | Printed armour threshold / none code | `/10` | — | 1 |
| 13 | ability | **yes** | Catalog ability enum (or absent) | emb | 32 | 8 |
| 14 | canThrowTeammate | **yes** | Profile flag: allowed to declare Throw Team-mate | 0/1 | — | 1 |

Pitch map: `165 × 64` → Conv → **(128, 15, 11)** — value GAPs to **128**.
Benches: `2 × 10 × 64` → flatten **1280**-d (into non-pitch / value trunk).

Dropped from the cell pack (schema 25, still true): player-level **menu summaries**.
Nested JSON may still expose `AiPlayerAffordance` for tests. Choice-level facts belong
on a **legal-row sidecar** (not new Discrete heads) — see
[`PLAN.md` per-move metadata](action-heads/PLAN.md#per-move-metadata-without-growing-head-width).

| Was (cell summary) | Sidecar candidate? |
|--------------------|:------------------:|
| `canScoreTouchdown` | **Yes** — per-row “this legal scores a TD” |
| `mightClaimChallenge` / `certainClaimChallenge` | **Yes** — claim certainty on claim rows |
| `canReachBallSquare` | **No** — row already has dest / ball bits when needed |
| `canPickupBall` | **Yes** — `ballEncounter` / PICK_UP on the row |
| reach Min/Max X/Y | **No** — player aggregate bbox |

#### Non-pitch obs tensors

| Tensor | Pack shape | Feat after encode | Contents |
|--------|------------|------------------:|----------|
| scalars | 17 | **24** (phase emb 8 + 16 scaled) | turn, **phase**, actionsLeft, scores, TDs, challenge cards, pointsVictoryTurns, reserves, claimsThisTurn, oppHandSize, HoldTheLine / GangUp / AllInTackle mods |
| challenges | 3×2 | **27** (3 × (cond emb 8 + pts 1)) | condition + points `/5` per slot |
| deck | 3 | **10** (cond emb 8 + 2 counts) | top condition + deckSize / discardSize `/30` |
| hand | 6 | **48** (6 × emb 8) | own bonus-play codes |
| held_check | 5 | **33** (kind 8 + d6 1 + 3× face 8) | OS / EP / Do-Over window |

### Resolve (not a neural join)

- Kotlin stamps one `policyHead` per menu + per-row keys (`actorIndex`, `dest`,
  `escape`, `challengeType`, `binaryChoice`, `faceOrderIndex`, `playBonusIndex`).
- Python `resolve_head_action` matches the sampled axes to rows.
- H1 `(actor, dest)` collisions → Kotlin **`AiCatalogPickOne`** on harness `legalRows`
  (no bonus → Mark over Run → lower `BonusPlay.ordinal`). Model sees no collision;
  ~2.6% hide a twin. Disambig / widen = low-priority reopen —
  [`BACKLOG` S4b](action-heads/BACKLOG.md#s4b-pick-one--model-sees-no-collisions).
- Dest is always the board key (perspective pitch); path stays engine detail.
- Challenge axis = condition **type** ordinal; slot only at resolve.

### Three separate “mask” ideas (do not merge)

| Mechanism | Job | Schema 26 status |
|-----------|-----|------------------|
| **Hard legality mask** | Only legal **complete-move** catalog cells for the live head’s band | Live (`build_head_action_mask`) |
| **Soft-mask bias** | Preferred rows get a logit tilt (`look at / sample these`) — **not** a reward | Flags on `legalRows`; **not remapped** onto catalog logits yet |
| **Reward / curriculum ±** | Grades what happened after the look | Unchanged (`passingLegal`, coach window, …) |

Full soft-mask contract: [`ACTION_SAMPLING.md`](ACTION_SAMPLING.md#soft-mask-preference)
(still describes join-era obs Boxes in places — treat the *semantics* as live, the
*obs shape* as stale until scrubbed).

### Per-move metadata (sidecar — not head width)

Join-score used a **15-int packed row** as both the action unit and the feature
bag. Multi-head **deleted** that as the action; the *idea* of per-row annotation
(bonus twin, throw%, block dice, ball encounter, …) remains as a **sidecar** —
prefer obs tables aligned with `legalRows`, not new Discrete axes.

Open decisions (pad N ≠ catalog width; every legal vs interesting-only; vs putting
atom/bonus in the gym product): [`PLAN` § Open decisions](action-heads/PLAN.md#open-decisions-answer-before-implementing)
· [`BACKLOG` Must · sidecars](action-heads/BACKLOG.md#sidecars--onnx--expert--bc)
· Discrete width nose [`BACKLOG` S4](action-heads/BACKLOG.md#s4-h1--h1e--actordest--escape-atom--bonus-on-sidecar--pick-one).

| Signal | Today | Candidate? |
|--------|-------|:----------:|
| Soft-mask preferred row | Flag on harness row; bias TODO | sampling lever (never a pack/feature column) |
| Passing / PASS-grade flag | Eval / reward sidecar (`passingLegal`) | keep as grade, not soft-mask |
| This legal scores a TD | Missing | **yes** (sidecar) |
| Claim certainty | Missing | **yes** (sidecar) |
| `BallEncounter.PICK_UP` | Missing | **yes** (sidecar) |
| Attached / required bonus | On `LegalAction`; not in gym Dict | **yes** (sidecar) |
| Full path / intervening lane | Missing | later / separate |
| Reach bbox | Dropped from cells | **no** |

---

## Learning signal

| Signal | Role |
|--------|------|
| Δ score margin | Dense step reward from consecutive game-state scores |
| Terminal W/L/D | Primary match outcome |
| Scenario PASS / THEM window ± | Curriculum coach-window edges (`reward.py`) |
| Profile shaping | `general` / `spread` / `td` / `defense` — train only; eval off |
| Soft-mask | Sampling tilt only (when remapped) |

Reward ownership and formulas: `gridiron_ai/model/reward.py` +
[`TRAINING_ROADMAP.md`](TRAINING_ROADMAP.md). Packed ints / head axes are **never**
business logic for reward — harness snapshots carry scores / players / ball.

### VecNormalize

- **Scenario train:** reward normalize **off** — sparse drill ± must stay loud.
- **Full-game train:** reward normalize **on** — long episodes need calm scale.
- Obs are not normalized either way.

Rationale / failure modes when normalize crushed drills:
[`PPO_LEARNING_DEBUG.md`](PPO_LEARNING_DEBUG.md).

---

## Hyperparameters (MaskablePPO)

Standing table vs SB3 stock: [`TRAINING_ROADMAP.md` § PPO vs SB3 stock](TRAINING_ROADMAP.md#ppo-vs-sb3-stock).

Summary of intentional deviations:

| Knob | Ours | Why |
|------|------|-----|
| `learning_rate` | `1e-3` | Opening mass stayed flat at stock `3e-4` |
| `ent_coef` | `0.005` | Large discrete action spaces peak fast at 0 |
| `net_arch` | empty pi/vf | Keep 512-d features (stock `[64,64]` would crush) |
| value trunk hidden | `512` | `features_dim` after GAP‖non-pitch Linear |
| `n_steps` × `n_envs` | `128` × `30` | Parallel HTTP envs |
| `batch_size` | `256` | Matches multi-env chunks |
| `device` | `cpu` | Harness default |

Create **and** resume paths re-apply LR / ent / vf / stability knobs so old zips
cannot silently keep factor-head / join-score-era schedules. Schema 26 **invalidates**
join-score zips (action space + obs Dict changed).

---

## Bootstrap and artifacts

1. **Expert dump** (Kotlin Lookahead labels) → pack NPZ → **clone** into
   `maskable_ppo_seed.zip`. **BC path still join-shaped** — head-axis labels TODO
   ([action-heads/BACKLOG.md](action-heads/BACKLOG.md)).
2. Scenario / profile phases **fork** weights from the prior stage (never copy the
   expert seed onto shaped profiles).
3. Architecture or gym-space changes **invalidate** SB3 zips and ONNX exports —
   re-clone / retrain / re-export. A pitch-CNN trunk change does **not** by itself
   bump `schemaVersion` (wire + Dict shapes unchanged); weights are still incompatible.
   Schema **26** *did* bump: dropped packed `legalMoves` / Discrete-1024.

ONNX today:

| Schema | Status |
|-------:|--------|
| 15 | Factor-logit fork still seatable (`SCHEMA15_DELETE` when gone) |
| 16–25 | Join-score — **refused** |
| 26 | Multi-head export / seat — **TODO** |

---

## What has not worked (and why)

Architecture and learning bets we tried or briefly believed — kept here so we do
not re-litigate them. Incident detail for stuck openings:
[`PPO_LEARNING_DEBUG.md`](PPO_LEARNING_DEBUG.md). Soft-mask contract:
[`ACTION_SAMPLING.md`](ACTION_SAMPLING.md#soft-mask-preference).

### Action / sampling shape

| Attempt | Why it failed / was dropped |
|---------|-----------------------------|
| **Independent MultiDiscrete factor heads** (actor as one space, dest as another, …) + remask | **Failed:** samples factors, not whole moves — illegal / meaningless actor×dest combos. Schema 16 → join-score. Schema 15 ONNX only. **Schema 26 overnight revived this** (shared additive `nvec`) — replace with per-head **cross-product** move spaces (inventory kept those products reasonable: H1=1650, …). |
| **Join-score `Discrete(1024)` + evaluate-every-row cross-attn** | Shipped schema 16–25; deleted in 26. Typed heads + resolve keys replace row-index-as-action. Do not revive without an explicit ask. |
| **Additive “head size” (`10+165=175`)** | Confused gym `nvec` sum with complete-move **product** (`10×165=1650`). Doc bug; corrected in HEADS. |
| **Hard-removing distractors** from the legal set (train on preferred-only menus) | Broke transfer: eval / live still see the full menu; the net never practiced ranking among junk. Soft-mask tilts sampling instead. |
| **Soft-mask as a grade** (“preferred = correct / pays”) | Soft-mask only raises try rate. Same bias on pickup *and* empty-EZ leaves their relative softmax order unchanged; only reward separates them. |
| **Equal soft-mask on LBR pickup and every empty-EZ** | Same +2.5 on both → TD_RUN endzone prior stays hot; train US rate stayed ~6%. Empty-EZ soft-mask is probabilistic exposure now, not a second “correct” flag. |
| **Naive flat MultiDiscrete catalog** of all factor combos | Softmax over ~millions of pad products; never the live action space. |

### Board ↔ move representation

| Attempt | Why it failed / was dropped |
|---------|-----------------------------|
| **GAP-only as the policy’s *only* board binding for dest** | Dest is a **free axis** (H1 / H1e / H8), not “gathered from a vibe.” GAP is the **value** trunk / shared features — fine. Do not pretend GAP replaces dest. |
| **Flatten join’s fat first Linear (~11.6M)** then **cross-attn join** | Join path deleted with schema 26. Cautionary: evaluate-every-row board×move is expensive; revive only as a named redesign (sidecar / candidate attn). |
| **Stock SB3 `action_net` over a fixed Discrete catalog index** | Wrong unit of choice for “this step’s legal menu.” Multi-head resolves axes → live row instead. |
| **Stock `net_arch = [64, 64]` on pi/vf** | Crushed the 512-d value trunk into a tiny MLP. Empty `pi`/`vf` lists keep features intact. |
| **Cell menu-summary affordances** (TD / claim / pickup / reach bbox on every player cell) | Choice-level facts jammed onto *player* squares. Dropped schema 25 — prefer per-row **sidecar** bits when measured necessary. |
| **Padded legal menu in gym Dict** (`MAX_LEGAL_MOVES` × factors) | Join-era fixed-shape for SB3 replay + Discrete index. Dropped in 26; action is MultiDiscrete directly. Revisit fixed-shape needs when redesigning action space. |

### Learning signal / PPO knobs

| Attempt | Why it failed / was dropped |
|---------|-----------------------------|
| **Stock LR `3e-4`** | Opening policy mass stayed flat on drills. Raised to `1e-3` (create + resume re-apply). |
| **`ent_coef = 0`** | Large discrete spaces peaked immediately; keep a small entropy bonus (`0.005`). |
| **VecNormalize reward on sparse drills** | Compressed TD `+4.75` / THEM `−0.5` into mush; openings stayed advantage-neutral. Scenario path keeps rewards hearable; full-game still normalizes for long episodes. |
| **“Just turn normalize off and openings will learn”** | Raw-scenario overnight (~27 cycles): LBR stayed d0, eval `E[p]` ~0.015, ranks stuck. Scale was not the missing representation/bind fix. See debug doc. |
| **Assuming GAE automatically credits the opening** after a two-step pickup→TD | Loud advantage landed on the *scoring* step; openings often ~neutral even when env paid correctly. Credit assignment ≠ “big terminal exists.” |
| **Assuming fail-window `−0.5` punishes the empty-EZ click** | Terminal loss is on window close, not on the bad opening submit. Soft-mask empty-EZ + delayed −0.5 ≠ “this opening is labeled bad.” |
| **“Ball isn’t in the obs” as the LBR root cause** | `hasBall` / `distToBall` (and earlier affordances) were packed and tested. Stuck openings tracked learning signal / endzone prior, not a missing ball channel. |
| **Cloning Lookahead as the RL reward** | Out for v1 — BC seed is imitation; PPO grades harness rewards (`DESIGN.md`). |
| **Flatten pitch `(C,H,W)` hygiene (AI2.23) while keeping this Conv trunk** | Parked — conflicts with the spatial CNN design. |

### Still true (do not “fix” by undoing)

- Soft-mask = exposure; reward = grade.
- Full legal menus at train and eval; prefer soft tilt over hard curation.
- Dest is the board key; challenge axis is **type**, not slot.
- Openings stuck on drills are still primarily a **learning-signal / prior** story
  ([`PPO_LEARNING_DEBUG.md`](PPO_LEARNING_DEBUG.md)), not proof that the pitch CNN
  must return as a join-score scorer.
- Shared MultiDiscrete remask is **temporary** — do not double down on “tower reuse”
  as if it were the product head design.

---

## Next

1. Soft-mask onto catalog logits; stabilize named pick-one (S4b default); sidecars; TT actor.
2. True per-head spaces / neural towers (bands are interim); H8 stays dest/coordinate 165.
3. ONNX + expert/BC labels; scrub `ACTION_SAMPLING.md`.

Living checklist: [`action-heads/BACKLOG.md`](action-heads/BACKLOG.md).
