# Multi-head action sampling — plan

**Doc role:** product direction for schema-26+ action sampling. This is the
**future home of the PPO strategy narrative** — [`PPO_STRATEGY.md`](../PPO_STRATEGY.md)
stays the live policy/learning contract until we merge; keep them aligned. Open
queue / tradeoffs to reopen: [`BACKLOG.md`](BACKLOG.md).

## Gym space in one breath

The gym `Discrete` is a **catalog of real complete moves** for the live menu —
e.g. “player 3 → square 41”, “play Hail Mary”, “keep this roll” — not a factor
soup, not a pad of anonymous legal-row slots, not “kind × everything.”

Dropping free **kind** (and challenge **slot**) from the primary encoding is what
made those catalogs enumerable (H1 geometry **1650**; specialists tiny). The hard
**mask** leaves the cells that are actually legal this step (usually tens–hundreds).
Old “hundreds of thousands / millions” figures were MultiDiscrete factor-products or
dump archaeology — not “how many real moves the gym encodes.”

Policy job = stock MaskablePPO: look at that set, pick one index, resolve → submit id.

## Glossary

| Term | Meaning |
|------|---------|
| **Gym / Gymnasium** | The Python RL env wrapper (`GridironEnv`). Speaks the Stable-Baselines3 API: each step has an observation and an **action**. |
| **Gym action** | The number (or vector) the **policy outputs** and the env consumes on `step(action)`. Not a Blood Bowl rules “action” by itself — it is an index (or indices) we **resolve** into a submit id. |
| **Action space** | The Gym declaration of what actions are allowed in principle — e.g. `Discrete(1650)` means “integer 0..1649.” MaskablePPO needs this fixed for the env (and usually identical across parallel envs). |
| **`Discrete(n)`** | One integer action in `0 .. n-1`. Familiar MaskablePPO shape: one softmax over `n` logits + a hard mask. |
| **`MultiDiscrete(nvec)`** | Several integers at once (one per axis). Easy to misuse as “assemble a move from factors.” We are **not** aiming at that for the live path. |
| **`nvec`** | The axis widths of a `MultiDiscrete` (e.g. `(10,165,2,…)`). **Sum** of widths ≠ a complete-move catalog size; **product** of a head’s free axes does. |
| **Head (H1…H8, H1e)** | Which **menu family** is live this step (Kotlin `policyHead`). Chooses **which catalog** applies — not “run several nets in sequence to build one move.” |
| **Catalog** | That head’s set of **complete moves**, sized as a **cross product** of free axes (H1 = actor×dest = **1650**). Ideal gym space for that step: `Discrete(catalog size)`. Think “enumerate the real moves,” not “bucket of junk factors.” |
| **Complete move** | One selectable cell in the catalog (e.g. “player 3 → square 41”), not a partial factor. |
| **Mask** | Per-step bool vector over the action space: legal catalog cells `True`, rest `False`. Policy may only sample `True` indices. |
| **Resolve** | Map the gym action (catalog index) + live `legalRows` → engine `legalActionId` to POST submit. |
| **`legalRows` / `legalActionId`** | Harness rows from Kotlin (typed action + head keys). Submit uses the row’s id. |
| **Partitioned bands** | Compromise: one gym `Discrete(1855)` with **non-overlapping** bands (H1/H1e share geometry; H2/H3 share challenge type; one escape slot). Index meaning is stable per band. Still not true per-head `Discrete(n)`. See [`BACKLOG` S1](BACKLOG.md#s1-partitioned-bands--one-gym-discrete1855). |
| **True per-head spaces** | Long-term preferred: when H7 is live, action space is `Discrete(13)`; when H1 is live, `Discrete(1650)`. |
| **Join-score (retired)** | Old path: `Discrete(1024)` = index into a padded legal-row menu + score every row. Deleted in schema 26. |

## Goals

### The big goal

**At decision time the model picks from one maskable set of complete moves** — same shape
as a familiar Discrete + hard mask (“which of these legal moves?”), not a multi-step
factor process (sample actor, then dest, then kind, …).

The gym space should read as **enumerating the real possible moves** for that menu
(catalog cells), then masking to what the engine says is legal — not a bucket of
factor junk, not a pad of anonymous row slots.

Hope: put the net back in an environment it already handles (one masked catalog → one
index) so we stop paying the fuzziness we saw whenever choosing a move was a *pipeline*
of heads. Schema ≤15 factor MultiDiscrete and overnight’s shared additive `nvec` both
failed that test — they made the model assemble a move instead of select one.

“Heads” in this directory are **which catalog is live for this menu** (H1 vs H7 vs …),
not “run several heads in sequence to build one action.” Within a step: **one set →
mask → pick.** Catalog work and multi-head routing are **two initiatives combined** —
separable; see [`BACKLOG` S0](BACKLOG.md#s0-complete-move-catalogs-vs-multi-head-routing--two-initiatives-combined).

### Supporting goals (how we get a tractable set)

1. **Shrink what counts as a move** — mostly drop KIND from the primary choice; kill
   **challenge slot** as a model-facing parameter (use challenge **type**). That is what
   made catalogs small enough to enumerate in one Discrete.
2. **Size each catalog as a cross product** of that menu’s free axes (H1 = actor × dest =
   **1650**), then mask to legal — inventory exists so those products stay reasonable.
   See [`HEADS.md` scoreboard](HEADS.md#size-scoreboard-running).
3. **Disjoint menus get their own catalogs** (play-or-decline, keep/reroll, face order, …)
   — they never share H1’s move space. Route or swap to the live head; do not concat every
   specialist into one forever-`nvec`.
4. **Board key is always dest**, never full path. Engine owns legality; policy resolves to
   a unique `legalActionId`.
5. **Collisions are resolve-side, not model-visible** — default **pick-one**: each catalog
   cell → one submit id (~2.6% of steps hide a twin). Disambig head / widen atom·bonus
   only if that floor hurts — **low priority**. Not a default multi-step decode.

### Working shape (C)

| Live menu | Catalog (product) | Size |
|-----------|-------------------|-----:|
| Open RPA / placement (H1) | actor × dest | **1650** |
| Geometry or escape (H1e) | actor × dest × escape | **3300** |
| Claim / replace (H2 / H3) | challenge type | **15** |
| Keep/reroll / Do-Over (H4 / H5) | binary | **2** |
| Face order (H6) | 3! perms | **6** |
| Play bonus or decline (H7) | 12 types + decline | **13** |
| Ball Guard (H8) | dest (coordinate) | **165** |

**Every deviation / leftover / join-era hangover to revisit:** [`BACKLOG.md`](BACKLOG.md)
(master checklist — do not leave smells only in `# DEVIATION` comments).

### Schema versioning

**Do not bump `schemaVersion` again until this implementation is ready to test** — per-menu
complete-move catalogs (partitioned bands / true per-head spaces), not concat-`nvec`.
Schema **26** already landed typed `legalRows` / join-score delete; treat further contract
churn as **same-line iteration** until a train/eval path you trust, then bump once.

**Keep through the rewrite:** Conv pitch trunk, schema-25 board obs, soft-mask ≠ reward, train ops, `model` / `debug` / `train` layout.

**Rewrite with the heads (not preserved as-is):** AI legal-row pack, Discrete-1024 join-score, ONNX export shape — see [Addendum](#addendum-branch-salvage--delete-after-this-lands).

## Docs (this directory)

| Doc | Organizes by |
|-----|----------------|
| **[`BACKLOG.md`](BACKLOG.md)** | **Must revisit** vs **settled for now** (tradeoffs to reopen) + leftover inventory |
| This file | Product direction (future PPO strategy home) + progress + [per-move metadata](#per-move-metadata-without-growing-head-width) + [evaluation](#plan-evaluation--tradeoffs--pitfalls) + delete addendum |
| [`../PPO_STRATEGY.md`](../PPO_STRATEGY.md) | Live policy + learning contract — merge into this plan when ready |
| [`HEADS.md`](HEADS.md) | Head catalog + natural size scoreboard |
| [`action-type-menu.md`](action-type-menu.md) | **ActionType / menu** landed vs leftover todos |
| [`atomic-actions.md`](atomic-actions.md) | Atomic application vs wire kind |
| [`inventory-by-pending.md`](inventory-by-pending.md) | Asks by workflow / pending / stage |
| [`inventory-by-shape.md`](inventory-by-shape.md) | Asks by menu shape |

Engine / wire checklists: [`ai/BACKLOG.md`](../BACKLOG.md) AI2.33–35; heads vs human/GUI split in [`action-type-menu.md`](action-type-menu.md).

---

## Progress (settled heads)

Settled head families — **schema 26 typed path landed** (Kotlin `AiPolicyHead` +
resolve keys on `legalRows`). Join-score Discrete(1024) / packed `legalMoves` deleted.
**Gym:** `Discrete(1855)` with **partitioned bands** — Kotlin picks the live head; mask
exposes that head’s band only. H1/H1e share geometry; H2/H3 share challenge type; one
shared escape slot. Open leftovers: [`BACKLOG.md`](BACKLOG.md).

**H1e:** sibling head; **shares** H1’s geometry band for takes + shared escape slot.
Revisit full merge/split — [`BACKLOG.md`](BACKLOG.md).

**Atoms** = distinct [`AtomicAction`](../../backend/src/main/kotlin/com/mhaefele/gridiron/shared/AtomicAction.kt) values that can appear on that head’s live menus (policy-facing verbs — [`atomic-actions.md`](atomic-actions.md)). **Bonus types** = distinct `BonusPlay` that can tag / be played on those menus (sidecar today; candidate free axis if we widen the move spec). **Size** = **cross product** of that head’s free axes ([HEADS scoreboard](HEADS.md#size-scoreboard-running)) — complete-move catalog width before mask. **Not** additive `10+165=175` MultiDiscrete margins (overnight mistake).

| Head | Axes (product) | Size | Atoms | Bonus types | Still open |
|------|----------------|-----:|------:|------------:|------------|
| **H1** | actor **10** × dest **165** | **1650** | **10** — Run, Mark, Sidestep, Throw, ThrowTeammateSelect, ThrowTeammate, Block, Foul, StandUp, Reserves | **5\*** — Sprint, Weave, Press, Ice Cold, Hail Mary | per-head Discrete(1650); **TT actor**; **pick-one default** (model sees no collisions); disambig/widen low-pri |
| **H1e** | actor **10** × dest **165** × escape **2** | **3300** | **7** — Run, Mark, Sidestep, Block, Throw, StandUp, Decline | **4\*\*** — Cut Off, Slip Away, Momentum, All-In | mask kills escape×geometry nonsense |
| **H2 Claim** | challenge type **15** | **15** | **1** — ClaimChallenge | **0** | type axis; slot at resolve |
| **H3 Replace** | challenge type **15** | **15** | **1** — ReplaceChallenge | **0** | same type width as H2; own menu |
| **H4 Keep/reroll** | keep \| reroll **2** | **2** | **2** — Reroll, Decline | **0** | co-list vs H5 — see BACKLOG P0 |
| **H5 Do-Over/decline** | adjust \| decline **2** | **2** | **2** — DoOver, Decline | **1** — Do-Over | co-list vs H4 |
| **H6 Face order** | perm **6** (3!) | **6** | **1** — FaceOrder | **0** | — |
| **H7 Play bonus/decline** | 12 leftover types + decline | **13** | **2** — PlayBonus, Decline | **12** leftover Play* only | already a flat choice set |
| **H8 Ball Guard** | dest **165** | **165** | **1** — PlaceLooseBall | **0** | by **coordinate**, not direction — [BACKLOG S3](BACKLOG.md#s3-h8-ball-guard--coordinate-dest-not-direction) |
| **Sum of per-head products** | | **~5011** | | | Informative only — menus never co-load all heads |

Catalog sizes for context: `AtomicAction` enum = **18**; full `BonusPlay` = **20**; leftover H7 subset = **12** (not the full 20).

\* **H1 geometry twins:** open-RPA can offer a plain row and a parallel row for the same actor/dest/verb with `requiredBonusCard` set (Sprint / Weave / Press / Ice Cold / Hail Mary). Same atom; bonus is row annotation (sidecar today) — the collisions that pick-one must cover. Not a separate atom.

\*\* **H1e grant tags:** geometry rows spend that card on take (`requiredBonusCard`); escape is Decline. Same pattern as twins (bonus on the row), different menu (grant/interrupt, not open RPA).

**Nose (not decided — revisit explicitly):** put **atom (kind)** and/or **bonus type** on
the move spec as free axes (joint product), instead of sidecar + pick-one — especially
H1’s **10** atoms / **5\*** bonus types (+ **none** ⇒ bonus width **6**). Sized options and
tradeoffs live in [`BACKLOG.md` S4](BACKLOG.md#s4-h1--h1e--actordest--escape-atom--bonus-on-sidecar--pick-one)
(H1: **1 650** → **9 900** / **16 500** / **99 000**; H1e similarly). Prefer widening the
**joint** catalog over a sequential kind/bonus head. Revisit when H1 lands or if pick-one
collisions prove too lossy.

**H1 / TT actor (decide before implement):** Wire + pack already key one-shot `throwTeammate` on the **thrown** teammate (`playerId` / FACTOR_ACTOR). Action budget still uses **`throwerId`**. H1’s actor axis must pick one story: mask/resolve as **thrown** (aligns with pack; TT rarely shares `(actor, dest)` with the thrower’s run/mark) **or** as **thrower** (matches who spends the action; restores TT↔run/mark collision groups). Prefer thrown unless pick-one / coach UX needs thrower.

**Not settled yet:** route-vs-pending only (optional) — see [`HEADS.md` Not yet assigned](HEADS.md#not-yet-assigned). AI coach menus are otherwise stamped H1–H8 + H1e.

---

## Plan evaluation — tradeoffs / pitfalls

Honest read of the complete-move / per-menu catalog direction vs speed and
accuracy/fuzziness. Not a go/no-go — flags to watch when implementing.

### What this plan optimizes for

| Bet | Why |
|-----|-----|
| **One maskable set of complete moves** | Same shape as stock Discrete+mask; avoids assemble-a-move pipelines that failed at ≤15 and overnight shared `nvec` |
| **Shrink the move** (drop KIND from default H1; challenge **type** not slot) | Keeps H1 at **1650** instead of kind×bonus blow-ups |
| **Per-menu catalogs** (not one franken-`nvec`) | Only live menu’s product is active; specialists stay tiny (2–15) |
| **Sidecar for row facts** | Bonus / throw% / ball / claims readable without multiplying logits |

### Speed

| Risk | Why it bites | Mitigation already in plan? |
|------|--------------|------------------------------|
| **H1 Discrete(1650)** / H1e **3300** | Action-head matmul + mask over thousands of logits every step (vs join’s 1024 or overnight’s 214) | Still cheaper than **99k** atom×bonus; specialist heads are tiny when live |
| **Head swap / fixed-shape vec-env** | Subproc rollouts want a fixed action space; naive per-head Discrete widths fight that | BACKLOG A — need an explicit fixed-shape story before train scale-up |
| **Sidecar attend over live rows** | If every step gathers meta for all legal rows (or pad-N), feature cost can dominate the Discrete head | Prefer small dense row table; value-on-chosen-only is cheaper (open knob) |
| **Empty `net_arch` `{pi:[], vf:[]}`** | Logits straight from trunk — fine for small heads, weak capacity for 1650-way choice | BACKLOG D — restore stock MLPs or justify |
| **Widening atom/bonus later** | ×6–×60 logits; mask sparsity ↑; sample/entropy noisier | Stay at 1650 until pick-one is proven insufficient ([BACKLOG S4](BACKLOG.md#s4-h1--h1e--actordest--escape-atom--bonus-on-sidecar--pick-one)) |

**Speed upside vs join-score:** no evaluate-every-row board×move cross-attn; CNN+GAP once per obs. That was the expensive path.

### Accuracy / fuzziness

| Failure mode | How this plan can still hit it | How it avoids old failures |
|--------------|--------------------------------|----------------------------|
| **Assemble-a-move fuzz** (illegal actor×dest, kind after dest, …) | Returns if we sample **independent** factor margins or chain dest→kind→bonus heads | Joint product + hard mask; one index = one complete move |
| **Pick-one silence** | ~**2.6%** steps hide a twin; model never sees the collision ([S4b](BACKLOG.md#s4b-pick-one--model-sees-no-collisions)) | **Accepted default**; reopen disambig / widen only if eval shows the floor ([S4](BACKLOG.md#s4-h1--h1e--actordest--escape-atom--bonus-on-sidecar--pick-one)) |
| **Dest under-specified without join** | Policy must pick dest from trunk features alone (GAP is not a dest substitute) | Dest is *in* the product (H1/H1e/H8); soft-mask can force look-ats; watch opening mispicks |
| **Bonus as emit vs read** | Turning full `BonusPlay` into an axis invites inventing spends | Sidecar-first; menu-local bonus width only if revisited |
| **Soft-mask dead / confused with reward** | Bias unused today; fail soft-masks look like “preferred” if misread | Remap onto **move** logits; keep ≠ reward (BACKLOG C) |
| **Wrong / empty menu assigner** | RPA fallback hides bugs; model trains on the wrong catalog | Hard error on empty menu (BACKLOG A) |
| **Hyperparams from join era** | `ent_coef` / lr tuned for large Discrete or join may over/under-explore 1650 | Re-baseline after catalogs land (BACKLOG D) |
| **Sparse huge catalogs** | If atom×bonus lands too early, most cells always masked → slow learning, noisy grads | Inventory + scoreboard exist to keep products tractable |

### Structural pitfalls (not just train metrics)

1. **Route vs assigner** — Python trusting `legalRows[0]` while Kotlin stamps `policyHead` can drift; one source of truth.
2. **ONNX / BC still join-shaped** — silent load of old zips or broken export will look like “catalogs don’t work.”
3. **Mirrors** (`AiPolicyHead`, `HEAD_ACTION_NVEC`) — closed catalogs in Python fight server ownership; freeze or delete deliberately.
4. ~~**H8 still on 165**~~ — settled: Ball Guard **is** dest/coordinate **165** (not direction / not ~8 slots).
5. **Disambig-as-pipeline** — a *conditioned* follow-up only on colliding keys is OK; a default multi-step decode for every RPA move is the ≤15 smell again.

### Verdict (for implementers)

Ship **per-head joint products at actor×dest (+ escape)** first. That buys the anti-fuzz win without the 99k blow-up. Treat atom/bonus-on-the-move and learned disambig as **measured revisits** when pick-one or twin-blindness shows up in eval — not as part of the first catalog cut. Keep speed wins by not reviving join-score attention and by resolving the vec-env fixed-shape story before overnight runs.

---

## Definitely doing

### Heads (docs landed; implement with multi-head)

| Item | Where | Status |
|------|--------|--------|
| **H1** actor×dest (**1650**), pick-one on collisions; placement B1/B2 on H1 | [`HEADS.md`](HEADS.md) | Sketched — **implement next** with multi-head rewrite |
| **H1e** sibling: actor×dest×escape (**3300**); sibling menu, not open RPA | [`HEADS.md`](HEADS.md) | Sketched — wire prep **landed**; implement with H1 |
| **H2–H8** specialists incl. leftover Play* + Ball Guard | [`HEADS.md`](HEADS.md) | Sketched — implement with rewrite |

### ActionType / menu

| Status | Work |
|--------|------|
| **Landed (engine / wire)** | `AtomicAction`; Decline unify; reroll no boolean; TT ActionTypes + one-shot; `ThrowTeammate.playerId` = thrown / `throwerId` tally; QR→`throw`; grant→Dance-Step menus — [`action-type-menu.md`](action-type-menu.md) |
| **Heads leftover** | H1 TT-actor + pick-one → Progress table / [`HEADS.md`](HEADS.md) |
| **Human / GUI leftover** | Offer cue + stop kind-sniff; cancel-TT once undo — [`action-type-menu.md` § Human / GUI](action-type-menu.md#human--gui-not-heads) (not head work) |

### Multi-head rewrite (after / with the above)

| Item | Notes |
|------|--------|
| Typed Kotlin keys + assigner | **Landed** (schema 26) |
| Delete join-score / Discrete-1024 path | **Landed** — [Addendum](#addendum-branch-salvage--delete-after-this-lands) |
| Per-head complete-move catalogs (Discrete + Kotlin route) | **Landed** (gym pads to max=H1e 3300) — neural per-head towers still open |
| Soft-mask / pick-one / sidecars / ONNX / BC | **Open** — [`BACKLOG.md`](BACKLOG.md) checklist |

---

## Later / open (not committed)

Menu / ActionType park: [`action-type-menu.md` § Later](action-type-menu.md#later--open-not-committed). Human/GUI (cue, cancel-TT): [`action-type-menu.md` § Human / GUI](action-type-menu.md#human--gui-not-heads).

| Item | Why parked |
|------|------------|
| Route head vs pending/phase | May be redundant — also on [`BACKLOG.md`](BACKLOG.md) |

**All schema-26 open work** (P0 smells, TODOs, overnight inventory): **[`BACKLOG.md`](BACKLOG.md)**.

---

## Critical identity caveats

- **Dest is always the board key** — never full path. Engine `LegalAction` may carry a path; heads choose dest and resolve to a legal row.
- Card windows use **card type**, never hand slot; challenge wire slot is not the natural decision.
- Atomic **decline** unifies skip / declineBonus / former continueBlock+keep — live wire is `skip` / `declineBonus` with `ActionType.DECLINE` ([`action-type-menu.md`](action-type-menu.md)).
- Shape inventories describe the **whole menu** (e.g. geometry dests + don’t together).

---

## Per-move metadata (without growing head width)

H1 / H1e choose **where / whether** (`actor` → `dest` [→ escape]). A lot of what the coach “sees” on a legal row is not another free choice axis — it’s **annotation** on that row: spends Sprint, picks up the ball, may claim a challenge, throw check band, block dice count, …

**Do not** turn those into extra Discrete heads by default (e.g. a “bonus play” head of width ~20). That multiplies logits and invites the policy to *emit* card identity instead of *reading* it. Prefer **reference tables on the obs** that stay aligned with the live legal set.

### Preferred shape

| Piece | Role |
|-------|------|
| **Head axes** | Only free decisions: actor, dest, escape, later disambig / specialists |
| **Legal-row (or legal-id) sidecar** | Dense / small categorical features **per live legal row**, same order (or keyed by `legalActionId`) as resolve uses |
| **Board / hand / tableau / heldCheck obs** | Facts already true of the world — don’t duplicate blindly; row meta carries what the **choice** implies. Each head lists **Obs deps** in [`HEADS.md`](HEADS.md) (e.g. H4/H5 need held dice kind + values; not a free “roll type” axis) |

Examples that belong on the **sidecar**, not as new head width:

- `requiredBonusCard` / attached bonus (geometry twin or grant spend)
- `ballEncounter` / pickup vs bounce (beyond “dest has ball”)
- Potential challenge claims / certainty
- Throw check needed / success chance; block dice count

**Not sidecar / not policy input:** `softMaskLegal` — **train-only** sampling tilt (look-at exposure). Remap onto whatever samples the active head; never a feature the net reads to decide, and still ≠ reward.

The net can **attend or gather** row meta for the masked complete-move candidates (or for the resolved row at train time). H1 product stays **1650** until we deliberately add a disambig / specialist axis (which multiplies the product).

### When metadata is not enough

If two live rows share `(actor, dest)` but differ only by annotation (Weave vs Sprint Run; bare Mark vs Mark+Press):

**Default (settled):** Kotlin [`AiCatalogPickOne`](../../backend/src/main/kotlin/com/mhaefele/gridiron/api/ai/mapping/AiCatalogPickOne.kt)
collapses twins on harness `legalRows` — from the model’s perspective there are **no
collisions**; each catalog index maps to one `legalActionId`. Rule: no bonus → Mark over
Run (Mark/Run pair only) → lower `BonusPlay.ordinal`. ~**2.6%** of steps hide a twin
([`BACKLOG` S4b](BACKLOG.md#s4b-pick-one--model-sees-no-collisions)).

**Revisit only if that floor hurts (low priority):**

1. **Widen** the gym product with atom and/or bonus ([`BACKLOG` S4](BACKLOG.md#s4-h1--h1e--actordest--escape-atom--bonus-on-sidecar--pick-one)).
2. **Disambig / tie-break head** — small follow-up Discrete on colliding keys only.

Sidecar still useful for outcome bits (throw%, TD, ball) under pick-one — not required for
the model to *choose* among twins (it cannot). See [`HEADS.md`](HEADS.md) H1 collisions.

**Related gym-space choice (S4):** keep atom/bonus **off** the Discrete (pick-one default),
**or** widen so the policy *chooses* the twin. Do not solve “twins invisible” by stuffing
kind into obs while the Discrete still cannot express it.

### Relation to older packs / backlog

Today’s join-score **legal-row int matrix** already packs several of these columns ([`ACTION_SAMPLING.md`](../ACTION_SAMPLING.md)). Multi-head rewrite should **keep the idea** (per-move facts next to the menu) while dropping row-index-as-action. Prefer typed / named fields at the harness boundary ([AI2.32](../BACKLOG.md#ai232--reinvestigate-kotlinpython-legal-row-pack)); board-only affordance stuffing stays an [AI2.8](../BACKLOG.md#ai28--evaluate-obs-enrichment-vs-encoding-legals) evaluation, not a substitute for row meta.

Open checklist + tradeoffs: [`BACKLOG` Must · sidecars](BACKLOG.md#sidecars--onnx--expert--bc). Decided answers land there and here.

### Open decisions (answer before implementing)

Gym `Dict` Boxes are **fixed shape** → if the sidecar is in obs, pick a pad. That pad is **not** `GYM_CATALOG_N` (1855). Catalog = choice space; sidecar = annotation budget.

| # | Decision | Options / lean | Notes |
|---|----------|----------------|-------|
| 1 | **Where does sidecar live?** | Gym Dict Box vs train-only / debug vs value-after-chosen only | Dict ⇒ fixed pad (row 2). Off-Dict can stay ragged but ONNX/product seat still needs a shape. |
| 2 | **Pad N** | Measure max legal rows/step; candidate 64 / 128 / 256 (join ceiling was 1024) | Size by “how fat are menus?”, not catalog width. Unused slots zero + length/mask. |
| 3 | **Indexing** | Same order as `legalRows` vs key by `legalActionId` / catalog index | Must stay alignable with resolve. Sparse id→features still needs a fixed Box if in obs. |
| 4 | **Coverage: every legal vs interesting-only** | **A** all live legal · **B** interesting only (bonus attached, collision key, …) · **C** hybrid: skinny always-on per legal + short rich pad | **Lean C** if cost matters. Interesting-only alone under-serves bare Run-to-ball if throw%/TD/ball live only on the rich pad. |
| 5 | **What counts as interesting?** | Kotlin rule: bonus attached, multi-row same `(actor,dest)`, claim certainty, … | Define in one place; omitted ⇒ invisible. |
| 6 | **Feature width F / channels** | bonus id, ball encounter, TD bit, throw%, block dice, claim certainty, … | Skinny F on all-legal; optional extra on interesting pad. Soft-mask ≠ a channel. |
| 7 | **Who reads it?** | Policy+value before sample · value on chosen only · both | “Attend all options” needs pad over candidates (4A/C). Chosen-only cannot break ties *before* pick. |
| 8 | **Atom / bonus in gym vs sidecar** | Keep Discrete = actor×dest (+escape); twins via pick-one / disambig + sidecar **or** widen product ([S4](BACKLOG.md#s4-h1--h1e--actordest--escape-atom--bonus-on-sidecar--pick-one)) | Widening moves choice identity into the catalog; sidecar still carries outcome affordances. |
| 9 | **Disambig / tie-break head** | After primary catalog pick, small Discrete only on colliding keys | **Default = no** (pick-one / S4b). Revisit **low priority** if ~2.6% silent loses hurt. Alternative to widening S4. |
| 10 | **ONNX / BC seat** | Same pad + columns as train; no join-score revival | Export must not reintroduce `Discrete(1024)` row scoring to “carry” meta. |
| 11 | **Schema bump** | Bundle sidecar Boxes with the ready-to-test catalog cut | Stay on 26 until that cut — [`PLAN` schema versioning](#schema-versioning). |

---

## Addendum: Branch salvage — delete after this lands

Purpose of `ai/legal-row-policy` (and join-score work on it) once multi-head is live: **remove the legal-row join-score experiment**, not preserve it. Keep only reusable trunk/ops that still serve the new contract.

### Delete (product path)

- `LegalRowActorCriticPolicy` join-score forward / evaluate / predict (`Discrete(1024)` row index scoring) in `gridiron_ai/model/legal_row_policy.py`.
- `MoveBoardCrossAttention` and any stash of full pitch map **solely** for row×board join (value GAP trunk may stay if still used).
- Flatten-join remnants if any still referenced.
- Gym / env wiring that treats the action as a **legal-row index** into a padded menu.
- ONNX export of per-row logits (`model/export_onnx.py` join-score graph).
- Tests / debug tools that exist only to assert join-score / cross-attn / row-rank behavior.
- Docs that present join-score / cross-attn as the live sampling contract — rewrite `ACTION_SAMPLING.md` / `PPO_STRATEGY.md` / `.cursor/rules/spatial-legal-join.mdc` (or retire the spatial-join rule if the join is gone).

### Likely delete or heavily rewrite

- 15-int packed **row** as the policy’s unit of choice. Replace with per-head masks / resolve from harness `LegalAction` (or a thinner pack). Exact cut line after head grouping.
- `challengeSlot` as a model-facing factor (replace with challenge **type** on the specialist head).

### Keep

- Conv pitch feature trunk and schema-25 board / non-pitch obs.
- Soft-mask ≠ reward semantics and server `softMaskLegal` flags (remap onto **train sampling** for the active head — not onto policy features).
- Train ops: wipe paths, `--from-scratch` skip-probe, curriculum / phases, scenario metadata ownership.
- `model` / `debug` / `train` package split; Kotlin legality generators and `LegalAction` wire.
- Non-join-score landings (roster actor index, soft-mask strength as a **train** sampling attr, …) — re-home rather than delete blindly.

### Do not salvage into the new design

- Independent MultiDiscrete remask / sequential factor heads from schema ≤15.
- Treating fail soft-masks as rewards.
