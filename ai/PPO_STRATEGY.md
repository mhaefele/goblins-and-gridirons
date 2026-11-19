# PPO strategy (policy + learning)

**Single home for how MaskablePPO decides and learns.** Terms → [`GLOSSARY.md`](GLOSSARY.md).
Curriculum phases / mix → [`TRAINING_ROADMAP.md`](TRAINING_ROADMAP.md). Soft-mask →
[`ACTION_SAMPLING.md`](ACTION_SAMPLING.md). Open catalog todos →
[`action-heads/BACKLOG.md`](action-heads/BACKLOG.md). Wire locks → [`DESIGN.md`](DESIGN.md).

**Heads / band layout (source of truth):** Kotlin
[`AiPolicyHead`](../backend/src/main/kotlin/com/mhaefele/gridiron/api/ai/dto/AiPolicyHead.kt) +
[`AiPolicyHeadAxes`](../backend/src/main/kotlin/com/mhaefele/gridiron/api/ai/dto/AiPolicyHeadAxes.kt)
(`GYM_CATALOG_N = 1870`). Python keeps the width literal only; rows carry
`catalogIndex`.

**Live contract:** schema **26** — one maskable `Discrete(1870)` of **complete moves**
(partitioned menu-family bands) + hard mask from harness `legalRows`; resolve →
`legalActionId`. Join-score / packed `legalMoves` / factor MultiDiscrete are **deleted**.

---

## Gym space mental model

| Era | What the Discrete meant | Smell |
|-----|-------------------------|-------|
| ≤15 MultiDiscrete | Factor axes — assemble a move | Illegal combos; fuzz |
| 16–25 join-score | Index into padded legal-row list (≤1024) | Anonymous slots; evaluate-every-row |
| **26+ catalogs** | Index into **complete-move** catalog bands | Mask → actually legal |

H1 geometry = actor×dest = **10×165 = 1650**. Dropping free **kind** made catalogs
enumerable. Hard mask = which real moves are legal *this* step.

---

## One-sentence strategy

Sample one index from the live head’s maskable complete-move band, resolve to
`legalActionId`, train MaskablePPO on harness rewards. Soft-mask tilts preferred
catalog cells at sample + PPO update (not a reward).

---

## Stock framework vs our deviations

### Riding the rails (standard SB3 / sb3-contrib)

| Piece | Stock behavior |
|-------|----------------|
| Algo | `MaskablePPO` + `MaskableActorCriticPolicy` |
| Obs | Gym `Dict`; `extract_features(obs)` → one `features_dim` vector |
| Value | `mlp_extractor` + `value_net` on that vector |
| Action | `Discrete(n)` + `MaskableCategoricalDistribution` (hard mask) |
| Train loop | collect rollouts → GAE → `evaluate_actions` → PPO update |

### Deviations from a stock Python / SB3 MaskablePPO impl

Every intentional leave-the-rails choice. Revisit column = see
[`action-heads/BACKLOG.md`](action-heads/BACKLOG.md) deferred / settled ids.

| Deviation | Why | Revisit? |
|-----------|-----|:--------:|
| Custom `GridironFeaturesExtractor` instead of `CombinedExtractor` | Stock Flatten on each Box; we embed cells + Conv2d pitch | keep |
| Empty `net_arch` `{pi: [], vf: []}` | Keep 512-d extractor features (stock `[64,64]` crushes) | D0 |
| `Discrete(1870)` partitioned bands (not `Discrete(live_menu)` / not MultiDiscrete) | Fixed vec-env width; index stable per band | multi-head spaces deferred |
| Kotlin stamps `catalogIndex` + `menuFamily`; Python does not re-encode bands | Server owns layout; no mirrored enum catalog | R7 width→metadata |
| Legal menu **not** in gym Dict | Typed harness rows only; soft-mask / gather pads are train glue | sidecar design |
| Soft-mask as **obs int8 channel** + logit bias (not FE feature, not reward) | SB3 pickles obs spaces; strength is a live policy attr | R8 |
| Obs stash in `extract_features` / `get_distribution` for soft-mask + gather | Stock `_get_action_dist_from_latent` never sees obs | R8 / D0b |
| Spatial **gather** replaces `action_net` logits for geometry cells | Finish-B: score at named squares; GAP is value-only | D0b |
| `share_features_extractor=True` required | One CNN map for value GAP + policy gather | R1 |
| Pick-one collisions in Kotlin (`AiCatalogPickOne`) before `legalRows` leave | Model sees one cell → one id (~2.6% hide a twin) | S4 widen |
| HTTP harness (not in-process env) | Engine is Kotlin; one submit per decision | keep |
| VecNormalize `norm_reward` on scenario + full-game train | Calm scale; raw-scenario trial reverted | keep |
| LR `1e-3`, `ent_coef` `0.005` (not stock `3e-4` / `0`) | Large Discrete; openings flat at stock | R9 |
| Create+resume re-apply hypers | Old zips cannot keep factor/join schedules | keep |
| Schema 15 ONNX fork only; 16–25 refused; 26 export TODO | Product opponent lag | ONNX Must |
| Pin single roster for v1 | AI2.5 multi-team later | AI2.5 |

### Value trunk vs action path

| Path | Pitch after CNN `(N,128,15,11)` | Role |
|------|--------------------------------|------|
| **Value** | **GAP** → 128-d ‖ non-pitch → Linear → **512** | Critic (GAP OK) |
| **Action (live)** | Gather @ dest (+ actor) → MLP → replace geometry logits; non-geometry `action_net` | Mask `legalRows` |

**Do not** revive join-score `Discrete(MAX_LEGAL)` row scoring. Gather is interim (D0b).

---

## Stack

| Layer | Choice |
|-------|--------|
| Loop | HTTP against Kotlin `/api/ai/...` (`scripts/train_self_play.py`) |
| Algo | SB3-Contrib **MaskablePPO** |
| Obs | Gym `Dict` board/hand (+ soft-mask / gather pads) — schema **26** |
| Legal menu | Typed harness `legalRows` + step `menuFamily` — **not** in the Dict as a menu |
| Action | `Discrete(1870)` → resolve → `legalActionId` |
| Policy class | `MultiHeadActorCriticPolicy` (name misleading — single Discrete; rename TODO) |
| Features | `GridironFeaturesExtractor` (CNN + GAP; gather on policy path) |
| Product play | ONNX: schema **15** seatable; **16–25 refused**; **26 export TODO** |

Python does **not** invent eligibility.

---

## Forward pass

```text
Dict obs (board / hand + soft_mask / gather pads)
  pitch (15,15,11) → emb → Conv2d×3 → map (128,15,11)
  benches / scalars / challenges / deck / hand / held → non_pitch
  GAP(map) ‖ non_pitch → Linear → 512          # SB3 features_dim

POLICY:
  action_net(512) → logits[1870]
  geometry cells: replace with gather(map @ dest ‖ actor) MLP
  + soft_mask_legal[i] × SOFT_MASK_LOGIT_BIAS × strength
  hard mask from build_head_action_mask(legalRows)
  sample catalog index → resolve_head_action → legalActionId
```

### Board encoding

- Pitch gym shape: `(C,H,W) = (15, 15, 11)`.
- Per-cell emb → `_OCCUPANT_WIDTH` (**64**) → Conv2d `64→64→128` → map
  **(N, 128, 15, 11)**.
- **Value / features:** GAP map → 128 ‖ non-pitch → Linear → **512**.
- Wire / pack: `gridiron_ai/model/constants.py` (`CELL_CH_*`; packed obs length **2812**).

#### Per-cell / bench channels (15)

| Ch | Field | Player? | Encode | Vocab | Feat |
|---:|-------|:-------:|--------|------:|-----:|
| 0 | terrain | no | emb | 7 | 8 |
| 1 | hasBall | no | 0/1 | — | 1 |
| 2 | pitchX | no | emb | 12 | 8 |
| 3 | pitchY | no | emb | 16 | 8 |
| 4 | distToBall | no | `/max(W,H)` | — | 1 |
| 5 | playerIndex | **yes** | emb | 11 | 8 |
| 6 | teamRel | **yes** | emb | 3 | 8 |
| 7 | status | **yes** | emb | 4 | 8 |
| 8 | turnEnded | **yes** | 0/1 | — | 1 |
| 9 | move | **yes** | `/10` | — | 1 |
| 10 | blockDice | **yes** | `/3` | — | 1 |
| 11 | throwStat | **yes** | `/10` | — | 1 |
| 12 | armour | **yes** | `/10` | — | 1 |
| 13 | ability | **yes** | emb | 32 | 8 |
| 14 | canThrowTeammate | **yes** | 0/1 | — | 1 |

Pitch map: `165 × 64` → Conv → **(128, 15, 11)** — value GAPs to **128**.
Benches: `2 × 10 × 64` → flatten **1280**-d (into non-pitch).

Dropped schema 25: player-level **menu summaries**. Choice-level facts belong on a
**move sidecar** (see [Next model upgrades](#next-model-upgrades)).

#### Non-pitch obs tensors

| Tensor | Pack shape | Feat after encode | Contents |
|--------|------------|------------------:|----------|
| scalars | 17 | **24** | turn, phase, actionsLeft, scores, TDs, challenges, … |
| challenges | 3×2 | **27** | condition + points per slot |
| deck | 3 | **10** | top condition + sizes |
| hand | 6 | **48** | own bonus-play codes |
| held_check | 5 | **33** | OS / EP / Do-Over window |

### Resolve

- Kotlin stamps `menuFamily` + per-row `catalogIndex`.
- Python matches sampled index → row → `legalActionId`.
- H1 collisions → `AiCatalogPickOne` (no bonus → Mark over Run → lower `BonusPlay.ordinal`).
- Dest = board key; challenge axis = **type** ordinal.

### Three “mask” ideas (do not merge)

| Mechanism | Job |
|-----------|-----|
| **Hard legality mask** | Only legal complete-move cells this step |
| **Soft-mask bias** | Preferred cells get logit tilt — **not** a reward |
| **Reward / curriculum ±** | Grades what happened after the look |

---

## Learning signal

| Signal | Role |
|--------|------|
| Δ score margin | Dense step reward |
| Terminal W/L/D | Primary match outcome |
| Scenario PASS / THEM window ± | Curriculum coach-window edges |
| Profile shaping | `general` / `spread` / `td` / `defense` — train only |
| Soft-mask | Sampling tilt only |

### VecNormalize

- **Scenario + full-game train:** reward normalize **on** (`norm_reward`; obs not normalized).
- **Eval / non-train wraps:** `norm_reward` off.
- A raw-scenario trial (`norm_reward=False`) did not unstick openings and was **reverted** —
  [`PPO_LEARNING_DEBUG.md`](PPO_LEARNING_DEBUG.md).

---

## Hyperparameters (MaskablePPO)

Standing table: [`TRAINING_ROADMAP.md` § PPO vs SB3 stock](TRAINING_ROADMAP.md#ppo-vs-sb3-stock).

| Knob | Ours | Why |
|------|------|-----|
| `learning_rate` | `1e-3` | Opening mass flat at stock `3e-4` |
| `ent_coef` | `0.005` | Large Discrete peaks at 0 |
| `net_arch` | empty pi/vf | Keep 512-d features |
| `n_steps` × `n_envs` | `128` × `30` | Parallel HTTP envs |
| `batch_size` | `256` | Multi-env chunks |
| `device` | `cpu` | Harness default |

Schema 26 **invalidates** join-score zips.

---

## Bootstrap and artifacts

1. Expert dump → NPZ → clone → `maskable_ppo_seed.zip` (catalog Discrete).
2. Scenario / profile phases fork from prior stage (never copy expert seed onto shaped profiles).
3. Architecture or gym-space changes invalidate SB3 zips and ONNX — re-clone / retrain.

| Schema | ONNX status |
|-------:|-------------|
| 15 | Factor-logit fork still seatable (`SCHEMA15_DELETE` when gone) |
| 16–25 | Join-score — **refused** |
| 26 | Catalog export / seat — **TODO** |

---

## What has not worked (and why)

### Action / sampling shape

| Attempt | Why dropped |
|---------|-------------|
| Independent MultiDiscrete factor heads | Samples factors, not whole moves; ≤15 + overnight-26 franken `nvec` |
| Join-score `Discrete(1024)` + cross-attn | Anonymous rows; deleted in 26 |
| Additive “head size” (`10+165=175`) | Confused sum with product `10×165=1650` |
| Hard-removing distractors from legal set | Broke eval transfer; soft-mask instead |
| Soft-mask as a grade | Soft-mask only raises try rate |
| Equal soft-mask on LBR pickup and empty-EZ | Relative order unchanged; dropped with LBR hedges |
| Naive flat MultiDiscrete of all factor combos | Softmax over millions |

### Board ↔ move representation

| Attempt | Why dropped |
|---------|-------------|
| GAP-only as policy’s only dest binding | Dest is a free axis; GAP is value |
| Evaluate-every-row board×move join | Expensive; deleted with 26 |
| Cell menu-summary affordances | Choice facts on player squares; dropped schema 25 |
| Padded legal menu in gym Dict | Join-era fixed shape; dropped in 26 |
| Stock `net_arch = [64,64]` | Crushed 512-d trunk |

### Learning signal / PPO knobs

| Attempt | Why dropped |
|---------|-------------|
| Stock LR `3e-4` / `ent_coef=0` | Flat openings / instant peak |
| VecNormalize on sparse drills | Compressed TD ± into mush |
| “Normalize off alone unsticks openings” | Raw overnight still stuck — representation/prior |
| Assuming GAE auto-credits two-step openings | Loud adv often on scoring step |
| Cloning Lookahead as RL reward | Out for v1 — BC seed + harness rewards |

### Still true

- Soft-mask = exposure; reward = grade.
- Full legal menus at train and eval.
- Dest is the board key; challenge axis is type.
- Do not revive join-score or independent factor MultiDiscrete.

---

## Next model upgrades

Candidates for a **schema bump + re-clone / overnight** after the catalog Discrete is
stable. Numbers assume current packed obs length **2812**, gym action **1870**, H1 band
**1650**. “Δ pack” = added floats on the wire/obs vector unless noted as Discrete width.

### No longer applicable (do not reopen as written)

| Old idea | Why dead |
|----------|----------|
| Packed `legalMoves` join-row feature columns as the action unit | Action is catalog index; join deleted |
| Cell menu-summaries (`canScoreTouchdown`, claim highlights on every player cell) | Dropped schema 25; duplicates move-level facts badly |
| Feeding padded anonymous legal-row matrix into an MLP | Reintroduces join-era pad smell |
| Independent atom/bonus **sequential** heads after dest | ≤15 assemble-a-move again |
| Full-vocab atom×bonus axes (`18×21` on H1) | ~623k product; use menu-local subsets if widen |
| Reach bbox on cells | Aggregate noise; not choice-level |

### A. Atom and/or bonus on the move (widen Discrete)

Today the gym is one `Discrete(1870)` = H1 geometry band (**1650**) + everything else
(escape + H2–H8 = **220**). Widening atom/bonus only expands the **H1 band**; the other
menus stay the same width. Obs pack is unchanged (+0).

| Spec | H1 band | Rest (unchanged) | Total gym `GYM_CATALOG_N` |
|------|--------:|-----------------:|-------------------------:|
| Live actor×dest | 1650 | 220 | **1870** |
| + menu-local atom (~10) | **16 500** | 220 | **16 720** |
| + menu-local bonus (~6) | **9 900** | 220 | **10 120** |
| + atom + bonus | **99 000** | 220 | **99 220** |

**Pros:** Model can *choose* Run vs Mark / Weave vs Sprint — no silent pick-one.
**Cons:** Sparse masks; bigger `action_net`; credit dilute. Prefer only if pick-one floor
shows up in eval.

### B. Fixed catalog-aligned sidecar (`GYM_CATALOG_N × F`)

**Today:** packed obs **2812**; gym Discrete **1870**; no per-move feature table (only
soft-mask int8×1870 + gather pads as train glue).

Not a dynamic `legalRows` pad — one row of features **per catalog cell**, sparse
(only legal cells filled; rest SENTINEL/0). Shape fixed for SB3. Discrete width stays
**1870**.

| F (example) | Columns | Δ pack | Pack after (2812+Δ) |
|------------:|---------|-------:|--------------------:|
| 2–3 | H3 “discards claimable/sweep keepable”; optional has_required_bonus / throw% | **+3 740…5 610** | **~6.5–8.4k** |
| 4+ | + atom/bonus identity under pick-one, block dice, … | **+7 480+** | **10 292+** |

**Deprioritize:** per-move TD / pickup bits — board drills already read `hasBall` /
endzone / dest well enough; don’t spend sidecar width there first.

Policy: gather/attend sidecar at masked indices. Soft-mask stays a separate bias
channel (never a feature).

**Avoid:** full path geometry; stuffing reward grades; anonymous legal-row pads.

### C. Actor (roster) table — peel player channels off every square

**Today (schema 26 pack):**

| Piece | Size |
|-------|-----:|
| Packed obs total | **2812** |
| Board slots | **185** (165 pitch + 2×10 bench) |
| Channels / slot | **15** (5 square + 10 player) |
| Board pack `185×15` | **2775** |
| Of that: player channels `10×185` | **1850** |
| Of that: square-only `5×185` | **925** |
| Non-board (scalars+challenges+deck+hand+held) | **37** |
| Player history on board | `turnEnded` 0/1 only |

Player facts (index…canTT) are duplicated on whichever square the body occupies —
awkward for “actions this player already took this round.”

**Locks (do not peel these away):**

- **Square always keeps `playerIndex`** (actor id) — CNN / gather must still see *who*
  occupies the square. Empty = SENTINEL.
- **Roster always carries a coord dupe** (pitch x/y or linear, + bench sentinel) so
  actor→square is a table lookup, not a board scan. Square still has its own pitchX/Y.

| Change | Δ pack | Pack after | Notes |
|--------|-------:|-----------:|-------|
| Add roster `2×10×P` — P=10 = 8 stats + **coord dupe** | **+200** | **3012** | Stats+where once per player |
| Thin square: keep **playerIndex** (+ teamRel/status); drop stats/`turnEnded` onto roster | **−1110…** | see below | Never drop playerIndex |
| **Turn action log** (preferred history — see below) | **+12…70** | — | Who did what this turn |
| Thin keep-3 + roster P=10 + ordered log (6×2) | **~−898** | **~1914** | Reco-shaped C |

**Do not:** strip all player channels off the square (anonymous occupancy). Feat trunk:
roster MLP ‖ pitch CNN (id-bearing cells). **Action width stays 1870.**

#### Turn log: actions × player (not move flags)

Prefer a **turn action log** over “this Run completes claim X” sidecar bits — same
honest owner as `TurnState.actionsThisTurn` / claim aggregates (`ClaimEligibility`).

**Verb vocabulary (claim-interesting + Other)** — do **not** mirror full `AtomicAction`(18).
Claim code cares about Run / Mark / Sidestep / Throw(+TT) / Block(+Foul) / Reserves:

| Class | Merges | Why keep distinct |
|-------|--------|-------------------|
| Run | — | Keep Running!, Fan Out, Huddle, … |
| Mark | — | Lock Them Down, Huddle |
| Sidestep | — | Fan Out / Huddle — **don’t** fold into Other |
| Throw | Throw + ThrowTeammate | Connect / Thread / Push Forward |
| Block | Block + Foul | Drop Them / Send Off / Strip |
| Reserves | — | Grab It / Play to the Stands paths |
| Other | StandUp, Decline, … | Bucket |

= **7** classes (+ SENTINEL = none).

**Min space options** (own coach turn; add ×2 only if we need their log for deny):

| Encoding | Pack Δ | Faithful for |
|----------|-------:|--------------|
| **Ordered log pad (reco min)** — ≤6 slots × `(actorIndex 1..10, verbClass 0..6)`; unused = SENTINEL | **+12** | Keep Running count, All Hands diversity, Star Turn per-player set, order |
| Multi-hot `10 players × 7` bits (us) | **+70** | Per-player “has Run/Mark/…”; **loses** Run *count* unless +1 scalar |
| Multi-hot + `runActionCount` scalar | **+71** | Fixes Keep Running; still loses order (rarely needed) |
| Full `AtomicAction` multi-hot `10×18` | **+180** | Overkill — Decline/DoOver noise |

Budgeted player actions per turn are ≤3 (+ a few free grants) → **6 slots is plenty**.
Engine already has the list; pack is a thin projection.

**Drop** coarse `turnEnded` / 4 boolean history bits if the log is present — spent players
are those with log rows (plus tackle-ended can be Other or a single ended bit on roster).

### D. Challenge-card performance (what’s missing)

**Design lock — Markov fairness for multi-move claims:** Clean Sweep / other
“do three things this turn” cards must be **finishable from the current obs alone**.
The policy is not recurrent; asking it to remember “I already claimed Fan Out on
action 1” is unfair vs Lookahead. Prefer engine-derived packed facts. Curriculum
teaches *when* to care; obs must make the remaining plan *readable*.

**Today:** challenges **3×2** (condition + points) → **6** pack / **27** feat;
`claimsThisTurn` = **count only**; H2/H3 type-**15**. No satisfied / banked flags.

#### Claim progress fields (preferred shape)

Each **live tableau card** gets **3 progress fields** (fixed width — max events a
card needs this turn is 3: Keep Running, Star Turn, All Hands, Clean Sweep *line*
pressure via sibling cards, …).

Each field ∈ {**have-solved**, **can-solve**, **can’t-solve**, **N/A**}:

| Example | Field 0 | Field 1 | Field 2 |
|---------|---------|---------|---------|
| One-shot (Grab It) ready now | can-solve | N/A | N/A |
| One-shot already claimed → card gone | (slot empty / replaced) | — | — |
| Keep Running after 1 Run | have-solved | can-solve* | can’t / N/A |
| Keep Running after 2 Runs | have | have | can-solve* |
| Star Turn: Run+Mark done, need 3rd type | have | have | can-solve (other type) |

\*can-solve = “the next action *could* fill this field now” (engine-derived).  
N/A = this card doesn’t use that field (one-shot) or unused progress slot — **not**
the same as have-solved.

So you **do** want have-solved on the card while it’s still on the tableau for
multi-event conditions — that’s in-progress credit, not “left the board.”

**Today → after:** challenges **3×2** (cond+pts) → **3×5** (cond+pts+3 progress)  
Δ pack **+9** (3 cards × 3 fields). Feat: +3 emb/card (vocab 4) if embedded.

Optional later: same 3×3 from **their** seat for deny. Still no per-move “this Run
completes X” flags — progress fields + §C turn log cover the Markov story.

#### Actor / square claim flags vs move sidecar

| Idea | Pack Δ (approx) | What it says | Smell |
|------|----------------:|--------------|-------|
| **Own roster × 3** can/can’t/N/A per tableau card | **+30** | “This player is still useful for card *k*” | Cheap; fuzzy unless = ∃ legal action that advances *k* |
| **Pitch × 3** can/can’t/N/A | **+495** | “This square relates to card *k*” | Big; underspecified (stand here vs dest?); cell-menu-summary cousin (dropped schema 25) |
| **H1 catalog sidecar × 3** progress/advance bits per move | **+4 950** (1650×3) or sparse gather-only | “**This** actor×dest advances/satisfies card *k*” | Accurate; only pay when geometry choice is the blind spot |

**Roster×3** is the only board-side claim flag worth a first try after card progress +
turn log. **Square×3** — skip; if dest binding is still wrong, jump to a **thin H1
move sidecar** (3 fields aligned with card progress), not 165×3 heuristics.

#### How / who (stacked)

| Layer | Answers |
|-------|---------|
| Card 3× progress | How far is **this card**? |
| Turn log | Who already did Run/Mark/…? |
| Optional roster×3 | Which **bodies** still matter for which open card? |
| Optional H1 move sidecar | Which **complete move** advances card *k*? (only if above fails) |

### Recommendation — try first (schema bump OK; re-clone OK)

**Bias:** prefer **Markov facts** the feedforward net cannot recover from one board
frame; be meh about **derived eligibility** it could eventually learn from
(card type + board + log + claim-menu / reward). Don’t bake `ClaimEligibility` into
obs until overnight evidence says rules-learning is the bottleneck (AI2.8 spirit).

| Signal | Kind | Phase |
|--------|------|------:|
| Ordered turn log (+12) | **Markov** — Runs/Marks left the pitch; not inferable from squares alone | **1** |
| Keep squares as-is | — | **1** |
| Card 3× progress / can-solve | **Derived** — precomputes what log+board+type imply | **2** if still blind |
| Roster×3 / H1 claim sidecar | **Derived** hints | **2+** |
| H3 discard-keepable | Light derived | **2** if replace blind |

**Phase 1 — only the amnesia fix:** turn log (7-class verb + Other, pad 6) — **+12**.
Card titles/points stay as today. No peel, no can-solve, no square×3, no TD/pickup
sidecar, no atom widen.

**Phase 2 — only if claim bar still fails with a readable log:** add card progress
and/or can-solve (+9…), then roster×3 / thin H1 sidecar only if joint choice is mush.

Expected schema: **27** (phase 1 = log). Invalidates zips / expert npz / ONNX.

---

## Overnight measurement (did the upgrade help?)

One primary metric + a small guardrail set. Compare **new schema overnight** vs the
**catalog-26 overnight you just ran**, same curriculum phase mix and eval protocol
(soft-mask **off** at EVAL).

### Primary: Claim decision quality under soft-mask-off eval

**`claim_opening_mass`** — mean over CLAIM_* (and REPLACE where graded) eval episodes:

\[
\text{mean}\big(\mathbb{E}[p(\text{passing catalog cell})],\; \mathbf{1}[\mathrm{rank}\le 3]\big)
\]

Report separately:

| Slice | Why |
|-------|-----|
| Board drills (TD_RUN / LBR / block / throw) | Guardrail — must not regress |
| Claim drills (CLAIM_*, DENY_*) | Target of sidecar certainty bits |
| Replace / tableau steps | `tableau-replace` blind spot |

**Pass bar (first overnight):** claim-slice `E[p]` **≥ 1.5×** the schema-26 overnight
baseline on the same drill set, **and** board-slice `E[p]` / US rate within **−10%
relative** of baseline (no silent board regression).

### Secondary guardrails (same run)

| Signal | Better if |
|--------|-----------|
| Eval US rate / THEM rate per drill family | US ↑, THEM ↓ on claims; boards hold |
| Opening rank of expected move (soft-mask off) | Median rank ↓ on claims |
| BlindSpotArena `missed-claim` + `left-claim-open` share (30-game scan) | ↓ vs last ONNX/general snapshot when you re-export |
| PPO `approx_kl` / `clip_fraction` stability sidecar | Not exploding vs 26 overnight |
| Entropy on H2/H3 steps only (if logged) | Falling while boards stay stable |

### Do not use as the sole verdict

- Soft-mask-**on** train sample rates (exposure ≠ skill).
- Single-drill anecdotes.
- Full-game winrate alone (too noisy for one night; use as tertiary).

### How to log it

Reuse existing opening-diag / last-eval JSON paths (`scenario_last_eval`, opening
mispick lines). Add a one-line summary per cycle:

`upgrade_eval claim_Ep=… board_Ep=… claim_rank_med=… board_US=…`

Park the schema-26 overnight numbers as the frozen baseline next to the run.
