# Complete-move action sampling — plan

**Doc role:** product direction for schema-26+ action sampling. This is the
**future home of the PPO strategy narrative** — [`PPO_STRATEGY.md`](../PPO_STRATEGY.md)
stays the live policy/learning contract until we merge; keep them aligned. Open
queue / tradeoffs: [`BACKLOG.md`](BACKLOG.md).

## Plan now: one gym Discrete + mask

**Ship one maskable catalog of complete moves** — stock MaskablePPO `Discrete(n)` +
hard mask. Kotlin still stamps which **menu family** is live so mask/resolve know
which rows apply; that stamp is **routing metadata**, not a multi-head policy product.

### Term: menu families (still H1–H8)

We keep organizing the **variations** we carved for multi-head as **menu families**,
IDs **H1…H8** and **H1e** — same scoreboard, same inventories, same `policyHead` names.

| Say | Mean |
|-----|------|
| **Menu family** (H1, H7, …) | Which complete-move *shape* / live coach menu this step is |
| **Catalog region / band** | Slice of the one Discrete those moves occupy |
| **Multi-head (deferred)** | Separate gym spaces or neural towers *per* family — not how we talk about H1–H8 day-to-day |

[`HEADS.md`](HEADS.md) remains the menu-family catalog (filename historical). Keep talking
**H1–H8**; just don’t imply a multi-head *policy* architecture.

Live width today: **`Discrete(1855)`** partitioned into non-overlapping **regions**
(geometry, escape, challenge type, binaries, faces, play/decline, ball-guard dest).
See [`HEADS.md` scoreboard](HEADS.md#size-scoreboard-running) (Product vs Live band Δ)
and [`BACKLOG` S1](BACKLOG.md#s1-partitioned-bands--one-gym-discrete1855).

**Multi-head** (true per-menu `Discrete(n)` swap, separate neural towers, “heads” as
the architecture) is **deferred / won’t do for now** — parked with tradeoffs in
[Deferred](#deferred--wont-do-for-now--multi-head) and [`BACKLOG`](BACKLOG.md#deferred--wont-do-for-now--multi-head).

## Gym space in one breath

The gym `Discrete` is a **catalog of real complete moves** —
e.g. “player 3 → square 41”, “play Hail Mary”, “keep this roll”, “claim type 4” —
not a factor soup, not a pad of anonymous legal-row slots, not “kind × everything.”

Dropping free **kind** (and challenge **slot**) made the union enumerable (~1855 with
shares). The hard **mask** leaves cells that are legal **this** step (usually
tens–hundreds); off-menu regions stay False. Old “hundreds of thousands / millions”
figures were MultiDiscrete factor-products or dump archaeology — not this gym width.

Policy job = stock MaskablePPO: look at the masked set, pick one index, resolve → id.

## Glossary

| Term | Meaning |
|------|---------|
| **Gym / Gymnasium** | The Python RL env wrapper (`GridironEnv`). Speaks the Stable-Baselines3 API: each step has an observation and an **action**. |
| **Gym action** | The integer the **policy outputs** on `step(action)` — a catalog index we **resolve** into a submit id. |
| **Action space** | Gym declaration of allowed actions — here fixed `Discrete(GYM_CATALOG_N)` for the vec-env. |
| **`Discrete(n)`** | One integer in `0 .. n-1`. Familiar MaskablePPO: softmax over `n` logits + hard mask. |
| **`MultiDiscrete(nvec)`** | Several integers at once. Easy to misuse as assemble-a-move. **Not** the live path. |
| **Menu family (H1…H8, H1e)** | **Organizing term** for the coach-menu variations (open RPA, claim, play/decline, …). IDs stay H1–H8. Kotlin `policyHead` stamps the live family. Not multi-head policy; not sequential decode. Catalog: [`HEADS.md`](HEADS.md). |
| **Catalog / region** | Complete-move cells for a menu shape (H1 geometry = actor×dest = **1650**). Live gym **unions** regions into one Discrete (shared bands where noted). |
| **Complete move** | One selectable catalog cell (e.g. “player 3 → square 41”), not a partial factor. |
| **Mask** | Per-step bool over the full Discrete: legal cells `True`, rest `False` (zeros off-menu regions for sampling). |
| **Resolve** | Catalog index + live `legalRows` → `legalActionId`. |
| **`legalRows` / `legalActionId`** | Harness rows from Kotlin (typed action + resolve keys). |
| **Partitioned bands** | Live layout of the one Discrete: non-overlapping regions; some intentional shares (H1/H1e geometry, H2/H3 type, escape). |
| **Multi-head (deferred)** | True per-menu action spaces and/or separate policy towers — see [Deferred](#deferred--wont-do-for-now--multi-head). |
| **Join-score (retired)** | Old `Discrete(1024)` padded legal-row index + score every row. Deleted in schema 26. |

## Goals

### The big goal

**At decision time the model picks from one maskable Discrete of complete moves** —
“which of these legal moves?” — not a multi-step factor pipeline and **not** a
multi-head policy architecture (for now).

Hope: stay on the rails MaskablePPO already handles (one masked catalog → one index).
Schema ≤15 factor MultiDiscrete and overnight’s shared additive `nvec` failed that —
they made the model *assemble* a move instead of *select* one.

### Supporting goals

1. **Shrink what counts as a move** — drop free KIND; challenge **type** not slot.
2. **Enumerate complete moves** as cross products of free axes; inventory keeps sizes
   honest — [`HEADS.md` scoreboard](HEADS.md#size-scoreboard-running).
3. **One fixed gym width** — union menu regions into partitioned bands; hard mask
   selects the live set. Do not concat factor `nvec`s.
4. **Board key is always dest**, never full path.
5. **Collisions are resolve-side** — Kotlin pick-one (S4b); model sees one cell → one id.

### Working shape — one Discrete

| Menu family | Complete-move encoding | Ideal product | Live band Δ |
|-------------|------------------------|--------------:|------------:|
| Open RPA / placement (H1) | actor × dest | **1650** | **+1650** (shared w/ H1e takes) |
| Geometry or escape (H1e) | actor × dest × escape | **3300** | **+1** escape only |
| Claim (H2) | challenge type | **15** | **+15** (own band — decided; land split) |
| Replace (H3) | challenge type | **15** | **+15** (own band — decided; land split) |
| Keep/reroll (H4) | binary | **2** | **+3** (live co-list width — see #6 open) |
| Do-Over/decline (H5) | binary | **2** | **+2** |
| Face order (H6) | 3! perms | **6** | **+6** |
| Play bonus/decline (H7) | 12 types + decline | **13** | **+13** |
| Ball Guard (H8) | dest (coordinate) | **165** | **+165** |
| **Live gym (today)** | shared H2/H3 | | **`Discrete(1855)`** |
| **Target gym (after H2/H3 split)** | | | **`Discrete(1870)`** |

**Open queue:** [`BACKLOG.md`](BACKLOG.md).

### Decisions — single Discrete + mask

Accepted (**yes**). Backlog mirrors under Settled / Must as noted.

| # | Decision | Status |
|---|----------|--------|
| 1 | Keep partitioned one Discrete + catalog **regions** (menu families H1–H8); not multi-head architecture | **Settled** — live `1855` until #2 lands |
| 2 | **Split Claim vs Replace** into separate catalog bands (+15 each → gym **1870**) | **Decided** — Must implement ([BACKLOG](BACKLOG.md#action-space--routing)) |
| 3 | `policyHead` / menu family = harness **metadata** for mask/resolve/debug — not a second policy | **Settled** |
| 4 | Hard **mask** zeros off-region logits (anti-pollution for sampling) | **Settled** |
| 5 | Do **not** chase per-family `Discrete(n)` swap / `ModuleDict` towers in this cut | **Settled** → [Deferred](#deferred--wont-do-for-now--multi-head) |
| 6 | H4 live band width **3** vs ideal **2** (co-list hack); keep separate H4 vs H5 families | **Settled enough** — keep H4≠H5; width-3 stays until a co-list redesign asks |
| 7 | **Decline is per menu family**, not one shared “Decline” cell reused across regions | **Settled** — H5 decline, H7 decline, H1e escape, … each own catalog slot |

#### #6 — why H4 is width 3 (plain English; accepted for now)

Ideal H4 = **keep | reroll** (2 choices). Ideal H5 = **Do-Over | decline** (2 choices).

Sometimes the engine puts **both** asks on one legal list (e.g. Pinpoint keep/reroll
**and** a Do-Over row together). Live gym gave H4 a band of **3** slots
(`0=keep, 1=reroll, 2=Do-Over`) so that co-listed menu could be encoded in one
family’s band without swapping to H5 mid-mask. H5 still has its own **+2** band for
Do-Over-only windows.

So: not “H4 has three meanings forever” as product design — it’s a **co-list encoding
compromise**. **Accepted for now** (keep H4≠H5 families + width-3 hack). Revisit 2+2
only with an explicit ask.

#### #7 — Decline per space

Do **not** unify every Decline/skip/escape into one Discrete cell. Each menu family that
needs a “don’t” keeps its own slot (H5 decline, H7 decline index 12, H1e escape, …).
Same wire atom is fine; catalog identity stays family-local.


### Deferred / won’t do for now — multi-head

Parked on purpose. Full tradeoffs also in [`BACKLOG`](BACKLOG.md#deferred--wont-do-for-now--multi-head).

| Idea | Why it was attractive | Why deferred |
|------|----------------------|--------------|
| True per-menu `Discrete(n)` (H7=`13`, H1=`1650`, …) | Index meaning = only that menu; no idle bands | SB3 vec-env wants one fixed space; swap/wrapper cost; **one Discrete+mask already works** |
| Separate neural towers / `ModuleDict` | No shared Linear cross-talk across menus | More wiring, ONNX seats, checkpoint versioning; mask already blocks sampling pollution |
| “Multi-head” as the product name | Matched inventory carving (H1…H8) | Conflates **catalog regions** with **assemble-a-move heads** (≤15 failure mode) |
| Combining catalog + multi-head as one initiative | Bands fell out of the inventory | Catalog alone was the win; routing specialization is optional packaging ([old S0](BACKLOG.md#s0-complete-move-catalogs-vs-multi-head-routing--deferred)) |

**Reopen multi-head only if** eval shows hard-mask + one Linear is not enough isolation
(e.g. systematic cross-band logit interference) **or** vec-env/ONNX story for space
swap becomes cheap. Explicit ask — do not quietly revive.

### Schema versioning

**Do not bump `schemaVersion` again until this implementation is ready to test** — one
complete-move Discrete + mask (partitioned bands), not concat-`nvec` / multi-head swap.
Schema **26** already landed typed `legalRows` / join-score delete; treat further contract
churn as **same-line iteration** until a train/eval path you trust, then bump once.

**Keep through the rewrite:** Conv pitch trunk, schema-25 board obs, soft-mask ≠ reward, train ops, `model` / `debug` / `train` layout.

**Rewrite with the heads (not preserved as-is):** AI legal-row pack, Discrete-1024 join-score, ONNX export shape — see [Addendum](#addendum-branch-salvage--delete-after-this-lands).

## Docs (this directory)

| Doc | Organizes by |
|-----|----------------|
| **[`BACKLOG.md`](BACKLOG.md)** | Must / settled / **deferred multi-head** + leftover inventory |
| This file | Product direction (**one Discrete + mask**; future PPO strategy home) + progress + metadata + evaluation |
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
**Gym:** one `Discrete(1855)` with **partitioned regions** — Kotlin stamps menu family; mask
exposes that region only. Multi-head architecture deferred. H1/H1e share geometry; H2/H3 share challenge type; one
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
