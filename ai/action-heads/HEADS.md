# Menu families (H1–H8)

Catalog of **menu families** — the coach-menu variations we still organize as **H1…H8**
(+ **H1e**). Each family owns one or more live menus (same menu ⇒ same family). Inventories
map *asks* → families.

**Not** multi-head policy architecture (deferred): one gym `Discrete` + mask unions these
families into catalog regions. See [`PLAN.md`](PLAN.md) § Term: menu families.

| Doc | Role |
|-----|------|
| This file | Menu-family list + contracts + sizes (filename `HEADS.md` is historical) |
| [`action-type-menu.md`](action-type-menu.md) | ActionType / menu definitely doing + later |
| [`atomic-actions.md`](atomic-actions.md) | Atomic application vs wire kind |
| [`inventory-by-pending.md`](inventory-by-pending.md) | Asks by workflow / pending / stage |
| [`inventory-by-shape.md`](inventory-by-shape.md) | Asks by menu shape |
| [`PLAN.md`](PLAN.md) | Product direction · progress · delete addendum |
| [`BACKLOG.md`](BACKLOG.md) | **Open queue** — P0 smells, TODOs, overnight inventory |

## Rules

1. **Same live menu ⇒ same menu family** (optionally a short conditioned chain: primary → follow-up → …). Do not split kinds that co-appear in one legal list across unrelated top-level heads.
2. **Policy board key is always dest**, never full path. Resolve picks a legal row for `(actor, dest[, …])`.
3. **Follow-ups** only when the earlier choice does not uniquely identify the legal action; conditioned on that choice.
4. Disjoint menus (never co-appear with a family’s menu) may use other families — assign them here as we add them.
5. **Obs deps** (per family below) = board / hand / held facts the trunk must already expose so the net can decide. They are **inputs**, not extra Discrete axes — do not turn roll kind or current dice into free choices.

## Size scoreboard (running)

**Product** = cross product of that **menu family’s** free axes — ideal width if only that
menu were live (then mask to legal). **Live band Δ** = how many cells that family **adds**
to the shared gym `Discrete(GYM_CATALOG_N)` under partitioned bands (shares → **+0** or a
tiny escape slot). Masking does not shrink either width.

**Why inventory menu families:** so each product stays reasonable (H1 = 10×165 = **1650**,
H7 = **13**, H8 dest **165**) instead of one giant all-factor space. The unit of choice is a
**whole move**, not independent factor samples.

**Do not:**
- Add axis widths (`10+165=175`) — that was overnight MultiDiscrete-margin accounting, wrong
- Concat every specialist into one shared `nvec` — [BACKLOG Correct target](BACKLOG.md#correct-target-do-not-lose-this)
- Sample actor and dest as separate spaces without the joint product — ≤15 failure (bad combos)

Constants (schema-25 board): roster actors `MAX_PLAYERS_PER_TEAM` = **10**; pitch dests
`PITCH_SQUARE_COUNT` = **165** (11×15). Challenge types: `ChallengeClaimCondition` = **15**.

| Family | Free axes | Product | Live band Δ | Gym range | Notes |
|--------|-----------|-------:|------------:|-----------|-------|
| [H1 Regular player action](#h1--regular-player-action) | actor **10** × dest **165** | **1650** | **+1650** | **`[0, 1650)`** | Geometry; shared with H1e takes. Pick-one on collisions. |
| [H1e Geometry or escape](#h1e--geometry-or-escape) | actor **10** × dest **165** × escape **2** | **3300** | **+1** | takes → H1 range; escape **`[1650, 1651)`** | Escape slot only; takes reuse H1’s **1650**. |
| [H2 Claim challenge](#h2--claim-challenge) | challenge type **15** | **15** | **+15** | **`[1651, 1666)`** | Own band. |
| [H3 Replace challenge](#h3--replace-challenge) | challenge type **15** | **15** | **+15** | **`[1666, 1681)`** | Own band (not shared with H2). |
| [H4 Keep or reroll](#h4--keep-or-reroll) | binary **2** (ideal) | **2** | **+3** | **`[1681, 1684)`** | Co-list width **3** — [PLAN #6](PLAN.md#decisions--single-discrete--mask). |
| [H5 Do-Over or decline](#h5--do-over-or-decline) | binary **2** | **2** | **+2** | **`[1684, 1686)`** | Own band. |
| [H6 Block face order](#h6--block-face-order) | perm **6** (3!) | **6** | **+6** | **`[1686, 1692)`** | |
| [H7 Play bonus or decline](#h7--play-bonus-or-decline) | 12 leftover + decline | **13** | **+13** | **`[1692, 1705)`** | Decline = local index 12. |
| [H8 Ball Guard](#h8--ball-guard) | dest **165** | **165** | **+165** | **`[1705, 1870)`** | By **coordinate**, not direction ([S3](BACKLOG.md#s3-h8-ball-guard--coordinate-dest-not-direction)). |
| **Sum of products** (if every family had a full private Discrete) | | **~5011** | — | — | Informative only — menus never co-load all families. |
| **Live gym `GYM_CATALOG_N`** | partitioned bands | — | **1870** | **`[0, 1870)`** | 1650+1+15+15+3+2+6+13+165. [BACKLOG S1](BACKLOG.md#s1-partitioned-bands--one-gym-discrete1870). |

Gym width is `GYM_CATALOG_N=1870` in Python; band layout lives in Kotlin
`AiPolicyHeadAxes`. Each harness `legalRows` entry carries server-stamped
`catalogIndex` (Python mask/resolve reads it — no client re-encode).
`policyHead` is a peer of `legalRows` on the step (not per row). Sharing vs
full private products is mostly H1e’s second 1650; hard mask selects the live band.

---

## Menu families

### H1 — Regular player action

**Status:** sketched · **not implemented** (engine menus already actor→dest; ActionType/TT split landed)  
**Size:** **1650** (actor **10** × dest **165**) — **final for now** (no learned disambig /
tie-break head; that revisit is **low priority** — [`BACKLOG` resolve](BACKLOG.md#resolve--collisions--tt))

**Owns menus:**

- bare `RegularPlayerAction` open menu — `PLAYER_ACTION / SELECT`, and Extra Effort **after Accept** (fourth-action bare RPA)
- **Initial placement** (`PIECE_PLACEMENT`) and **Emergency Reserves** — `reserves` only; same actor→dest axes

**Pending / shape refs:** [A1](inventory-by-pending.md#a1-path--board-geometry-multi-verb), [A2](inventory-by-pending.md#a2-declarerun-random-d6-open), [A3](inventory-by-pending.md#a3-throwteammateselect), [B1](inventory-by-pending.md#b1-initialplayerplacement-piece_placement), [B2](inventory-by-pending.md#b2-emergencyreserves-pre_turn--emergency_reserves); [shape §1](inventory-by-shape.md#1-open-regular-action-multi-verb-actor--geometry), [shape §2](inventory-by-shape.md#2-dest-only--fixed-actor-geometry-no-escape-row) (placement rows only), [shape §3](inventory-by-shape.md#3-actor-only-declare) (declare is in the open menu).

**Kinds in menu (wire):** open RPA — `run`, `declareRun`, `mark`, `sidestep`, `throw`, `block`, `foul`, `standUp`, `reserves`, plus geometry twins with `requiredBonusCard` (Sprint / Weave / Press / Ice Cold / Hail Mary). **TT:** human also `throwTeammateSelect` (playerId = thrower; then J1 land); non-human one-shot `throwTeammate` on this menu (`playerId` = **thrown**, `throwerId` = thrower). Placement windows — `reserves` only.

**Obs deps:** pitch / benches / scalars; own hand; **per-row spend identity** for geometry twins (`requiredBonusCard` / attached bonus on the legal-row sidecar — not an H1 axis). Challenge claims only as row sidecar. Masks from the live legal set.

**Move space:** complete moves = **actor × dest** (**1650**). Sample a joint `(actor, dest)`
(mask illegal pairs) — **not** independent factor axes. Inventory kept this product
tractable vs an all-kind catalog.

**No** “no target” / SENTINEL dest — every kind on this head packs a real pitch `target`
(`declareRun` → declared square, `standUp` → stand square, …). True no-target rows
(play-bonus, decline, …) are out of H1. B1 usually a singleton actor (queued digout).

**Not on this head:** Ball Guard (`placeLooseBall`) — different ask → [H8](#h8--ball-guard).

**Resolve:** joint `(actor, dest)` → live legal rows for that pair → unique `legalActionId`.
When more than one row matches, **pick one by a fixed rule** (not a learned follow-up).
Path stays engine detail.

#### Collisions under pick-one

**Pack note (schema 23 dump):** attached-bonus column `0` = **none**; `1..N` = `BonusPlay.ordinal + 1`.

The full open-RPA dump’s `(actor, dest)` collision set is **exactly** these four signatures (nothing else):

| Case | Why it’s a real choice | Groups |
|------|------------------------|-------:|
| **Run** vs **Mark** (no attached bonus) | Dest ends adjacent to Underfoot (~63%) or Beneath Notice (~37%) — Run and Mark both legal | 392 098 |
| **Run** (none) vs **Mark + Press** | Same adjacency pattern; Press is the Mark twin (+ Mark may move 4) | 30 449 |
| **Run + Weave** vs **Run + Sprint** | Same verb; Weave vs Sprint geometry modifiers | 17 320 |
| **Run + Sprint** vs **Mark + Press** | Sprint-tagged Run vs Press-tagged Mark on same dest | 10 |

**Default:** Kotlin [`AiCatalogPickOne`](../../backend/src/main/kotlin/com/mhaefele/gridiron/api/ai/mapping/AiCatalogPickOne.kt)
collapses twins on harness `legalRows` — from the model’s perspective there are no
collisions (one catalog cell → one id). Rule: no bonus → Mark over Run → lower
`BonusPlay.ordinal`. ~2.6% of steps hide a twin; accepted as rare enough
([`BACKLOG` S4b](BACKLOG.md#s4b-pick-one--model-sees-no-collisions)). Covers these four
signatures today. Disambig / widen atom·bonus = low-priority reopen if that floor hurts.

**One-shot TT ([AI2.35](../BACKLOG.md#ai235--throw-teammate-actiontypes--consumer-menus)):** H1 actor =
**thrown** (`playerId`); `throwerId` spends the action. Settled in [`PLAN.md` Progress](PLAN.md#progress-settled-heads).
Beyond the four dump signatures above: TT can also twin with that player’s **Block**/**Foul** when
landing on an occupied foe square (same `(actor, dest)`), or with **Throw** when the thrown player
also has a ball-throw to that square. Pick-one prefers Block > Foul > Mark > Throw > ThrowTeammate >
Run > Sidestep — dump table above is still the empty-dest Mark/Run/bonus set.

**Wording (abilities vs bonus cards):**

*Player abilities* (on a roster player — here, usually the **opponent** next to dest):

- **Beneath Notice** (ability): “Opponents may Run next to this player without restriction. When this player Blocks, Tackle results count as Miss.”
- **Underfoot** (ability): “Opponents may Run into a square next to this player, but that ends their Run. When this player Blocks, Tackle results count as Miss.”

*Bonus cards* (`requiredBonusCard` / hand — geometry twins on the legal row):

- **Weave** (bonus card): “Before one of your Run Actions: during that Run the player may pass next to opponents, but must still finish Open.”
- **Sprint** (bonus card): “Before one of your Run Actions: the player gets +2 Move for that Run.”
- **Press** (bonus card): “Before one of your Mark Actions: for that Action the player may move up to 4 squares rather than 2.”

###### Example — step 296 (scenario), actor 3 → dest (9,4) — Beneath Notice

From dump obs (perspective 0-based):

- **Actor:** us #3 at (8,2), ability **Charge**, Move 6, no ball.
- **Ball:** (0,13) — far away; irrelevant to this pair.
- **Dest (9,4):** empty.
- **Adjacent to dest:** them #5 at (8,5), standing, **Beneath Notice**.
- **Run** into (9,4) legal via Beneath Notice; **Mark** into (9,4) legal because it finishes Marking that opponent.

**Deferred / revisit:** learned disambig follow-up **or** widening H1 with atom and/or
bonus as free axes (products **9 900** / **16 500** / **99 000**) — sized tradeoffs in
[`BACKLOG.md` S4](BACKLOG.md#s4-h1--h1e--actordest--escape-atom--bonus-on-sidecar--pick-one); plan pitfalls in
[`PLAN.md` evaluation](PLAN.md#plan-evaluation--tradeoffs--pitfalls).

**Analyzer:** from `ai/` (script still untracked until you review):

```bash
.venv/bin/python -m scripts.analyze_actor_dest_collisions \
  --out output/expert/actor_dest_collisions.txt \
  --json-out output/expert/actor_dest_collisions.json
```

Default = open-RPA kinds only (H1). Reports under `output/expert/` (gitignored). Schema-23 dump + schema-25 packs supported.

**Full dump totals:** 3 454 336 steps; **2.61%** with ≥1 collision; 439 877 groups. `--all-kinds` matched the same board-keyed tallies.

**Out of this head:** Ball Guard → [H8](#h8--ball-guard); geometry+escape → [H1e](#h1e--geometry-or-escape); challenges → [H2](#h2--claim-challenge) / [H3](#h3--replace-challenge); keep/reroll → [H4](#h4--keep-or-reroll); Do-Over → [H5](#h5--do-over-or-decline); face order → [H6](#h6--block-face-order); leftover Play* → [H7](#h7--play-bonus-or-decline).

---

### H1e — Geometry or escape

**Status:** sketched · **not implemented** — wire prep **landed** (Decline, Dance-Step grants, QR→`throw`; see [`PLAN.md`](PLAN.md) progress)  
**Size:** **3300** (actor **10** × dest **165** × escape **2**)  
**Relation:** **Sibling of H1** — same board axes + escape; **not** the open-RPA menu. H1 is off in these windows. Mask removes (escape=decline)×geometry cells that are not real moves.

**Framing:** see [`atomic-actions.md`](atomic-actions.md).

- **Atomic application** — real verb / don’t (**throw**, **mark**, **decline**, …). Several wire kinds can share one application (`skip`+`declineBonus` → **decline**; QR throw is plain **`throw`**).
- **Wire kind** — engine subtype (`throw`, `skip`, …) = application + context for submit.
- **Legal action** — wire kind **+** richer context (actor, dest/path, bonus, …).
- A live menu strings applications as contextualized rows. H1e samples that string; policy `take` | `escape` is resolve glue for geometry vs **decline**, not an application of its own.

**Owns menus:** free-grant / interrupt / continue-path geometry+Decline (`skip` / `declineBonus`); Quick Release (`throw` + Decline); optional Undying. **Not** TT landing cancel — see below.

**Pending / shape refs:** [B3](inventory-by-pending.md#b3-offerundying-pre_turn--player_abilities), [C4](inventory-by-pending.md#c-turn-start--pre-turn--after-third-card-offers), [E1](inventory-by-pending.md#e-runcontinuation-input-stages) / E4 / E5*, [F2](inventory-by-pending.md#f-markcontinuation-input-stages) / F3* / F5, [I1](inventory-by-pending.md#i-blockcontinuation-input-stages) / I7 / I8*; [shape §4](inventory-by-shape.md#4-geometry-or-skip-free-grant--interrupt--continue-path), [§11](inventory-by-shape.md#11-quick-release-short-throw--hand-off-dests-or-continue-block). TT landing [J1](inventory-by-pending.md#j1-awaiting_landing) / [§12](inventory-by-shape.md#12-throw-teammate-landing-ai-dest-only) reuses dest towers but is **take-only** for AI (no cancel).

**Geometry on the wire** (atomic application ← wire kind):

| Application | Wire kind(s) | Where it shows up |
|-------------|--------------|-------------------|
| **run** | `run` | Continue Run (E1); Catch and Go (E5b); Strike and Fade (I8b) |
| **mark** | `mark` | Cut Off free Mark (E4); shove follow-up (I7) |
| **sidestep** | `sidestep` | Slip Away (F2); Dance Step (C4) |
| **block** | `block` | Relentless / Charge (F3a/b, I8a); mark-bonus free Block (F5) |
| **throw** | `throw` | Pass on the Run (E5a); Quick Release (I1) — same wire kind; QR = pending/context only |
| **standUp** | `standUp` | Rally (E5c, F3c, I8c); Undying (B3) |
| **throwTeammate** | `throwTeammate` | Non-human: open RPA one-shot (H1). Human: J1 landing after select (not on H1e escape) |

**Don’t on the wire** — atomic **decline** (`ActionType.DECLINE`; see [atomic-actions.md](atomic-actions.md#dont-atom-decline)):

| Wire kind | Pending flavor |
|-----------|----------------|
| `skip` | §4-style grants / continue + optional Undying; QR take-the-block; ability keep |
| `declineBonus` | Card / Do-Over decline (same atom) |

**`cancelThrowTeammate`:** omit for non-human. Human cancel until undo is [GUI / human leftover](action-type-menu.md#human--gui-not-heads) — not an H1e axis.

Grant geometry+Decline menus: [atomic-actions.md](atomic-actions.md#grant-or-dont-bonus-windows--actionskip) (engine landed).

A given H1e live list strings **one geometry application** (many dests) **+** its matching **decline** wire kind — not open multi-verb RPA.

**Obs deps:** same board trunk as H1; **which bonus is spent on take** (`requiredBonusCard` / grant id on geometry rows — sidecar, not an escape axis) plus own hand (or pending cue) so decline vs spend is readable. Masks from the live geometry+decline list.

**Move space:** complete moves = **actor × dest × escape** (**3300**), masked. `take` cells
resolve `(actor, dest)` → geometry `legalActionId`; `escape` → the live don’t-atom’s id.
Almost always singleton actor (pending-fixed). **Not** independent factor sampling.

**Resolve:** never folds don’t-atoms into H1’s open-RPA kinds. Path still engine detail.

**Out of this head:** open RPA / placement (H1); Ball Guard → [H8](#h8--ball-guard); challenges / keep / Do-Over / faces / leftover Play* → H2–H7.

---

### H2 — Claim challenge

**Status:** sketched · **not implemented**  
**Size:** **15** (challenge condition type; mask to eligible active cards)  
**Owns menus:** [D2](inventory-by-pending.md#d2-claimchallenge-player_action--claim) / [shape §10](inventory-by-shape.md#10-challenge-pick-by-card-type) claim window only.  
**Obs deps:** active challenge tableau (`challenges` — condition / points per slot); eligibility mask from live `ClaimChallenge` rows (which conditions are claimable now). Board context for “why claimable” is already in the trunk; do not emit slot.  
**Policy:** one discrete **challenge type** → resolve to the live `ClaimChallenge` row (slot at resolve). Disjoint from pitch / H1e. ≤3 eligible.
Duplicate titles on the tableau (deck has multiple cards per condition) share one catalog cell —
[`AiCatalogPickOne`](../../backend/src/main/kotlin/com/mhaefele/gridiron/api/ai/mapping/AiCatalogPickOne.kt) keeps the lower slotIndex (obs packs condition/points only).

---

### H3 — Replace challenge

**Status:** sketched · **not implemented**  
**Size:** **0** new — **reuses H2** challenge-type tower  
**Owns menus:** [D1](inventory-by-pending.md#d1-replacechallenge-pre_turn-replace-beat) / [shape §10](inventory-by-shape.md#10-challenge-pick-by-card-type) replace window only.  
**Obs deps:** same tableau as H2 (occupied slots / conditions); optional deck-top cue if we expose it for “what I’m fishing for.” Mask to occupied cards.  
**Policy:** same type axis, mask to occupied tableau cards → `ReplaceChallenge`. Never co-appears with Claim.
Same duplicate-title pick-one as H2 (lower slotIndex).

---

### H4 — Keep or reroll

**Status:** sketched · **not implemented**  
**Size:** ideal **2** (`keep` | `reroll`); live band width **3** when co-listed with Do-Over ([PLAN #6](PLAN.md#decisions--single-discrete--mask) / R5).  
**Owns menus:** [shape §7](inventory-by-shape.md#7-keep-vs-reroll-held-check) — Pinpoint Passer ([pending H2](inventory-by-pending.md#h-throwcontinuation-input-stages)) / Second Swing ([I4](inventory-by-pending.md#i-blockcontinuation-input-stages)).  
**Obs deps:** non-empty `heldCheck` — `kind` (throw D6 / block faces) + current `d6` or `blockFaces`. Ability availability is pending/legal-list (mask). May co-list with Do-Over ([H5](#h5--do-over-or-decline)).  
**Policy:** binary axis; roll type and values are **read** from heldCheck, not sampled.  
**Binary encode (R5 — keep; revisit unify in D0c):** catalog slot **0 = keep (Decline)**, **1 = reroll**, **2 = Do-Over** when co-listed. Alone, only 0/1 appear.

---

### H5 — Do-Over or decline

**Status:** sketched · **not implemented**  
**Size:** **2** (`adjust` | `decline`)  
**Owns menus:** [shape §8](inventory-by-shape.md#8-change-a-roll-do-over-or-declinebonus) — throw / block / armour Do-Over.  
**Obs deps:** non-empty `heldCheck` (`kind` = throw / block faces / armour + current `d6` or faces); Do-Over in own hand (hand emb). Which check is pending — do not add a “roll type” head axis.  
**Policy:** binary (`adjust` | `decline`); decide from held dice + hand, then resolve to the live row.  
**Binary encode (R5 — differs from H4 on purpose):** catalog slot **0 = Do-Over (adjust)**, **1 = decline**. Do **not** assume H4’s 0=keep.

---

### H6 — Block face order

**Status:** live (catalog band)  
**Size:** **6** (3! permutations of three faces)  
**Owns menus:** [shape §9](inventory-by-shape.md#9-order-block-faces) — Enforcer `ChooseBlockFaceOrder`.  
**Obs deps:** `heldCheck.kind` = block faces with the three rolled `blockFaces` filled (order before coach pick). Mask to legal permutations on the wire.  
**Policy:** pick permutation among those faces. Disjoint specialist.  
**Index stability:** `distinctFaceOrders` canonicalizes by `BlockDieFace.ordinal` before permuting so every live order of the same multiset shares one index list (H6 `indexOf`); otherwise each row was “index 0 of a list that starts with itself.”

---

### H7 — Play bonus or decline

**Status:** sketched · **not implemented**  
**Size:** **13** (12 leftover card types + decline)  
**Owns menus:** [shape §5–6](inventory-by-shape.md#5-play-one-bonus-card-or-declinebonus) leftover Play* only — **11** menus / **12** types (Gang Up, Hold the Line, Extra Effort, Sprint pause, Stick Close, Brace, Underdog, Spiked Gauntlets, Back on Your Feet, Fresh Legs, Dead Eye, Hail Mary).  
**Obs deps:** own hand; which card(s) are offered this window (live `Play*` rows).  
**Policy:** discrete among those **12** types (mask to offered) **or** decline → resolve to the live `Play*` / `DeclineBonus` row. **Not** full `BonusPlay` vocab.

**Out of this head by construction:** Cut Off / Slip Away / Momentum / All-In (H1e); open-RPA geometry twins (Sprint/Weave/Press/… on H1 when tagged); Do-Over (H5).

---

### H8 — Ball Guard

**Status:** own head family; **not** open-RPA  
**Size:** dest-linear **165** — **by coordinate**, not direction ([BACKLOG S3](BACKLOG.md#s3-h8-ball-guard--coordinate-dest-not-direction))

**Owns menus:** [K1](inventory-by-pending.md#k1-handle_place) / [shape §2](inventory-by-shape.md#2-dest-only--fixed-actor-geometry-no-escape-row) Ball Guard rows only (`placeLooseBall`).  
**Obs deps:** pitch (loose ball / knock context); live `PlaceLooseBall` rows (`from` fixed → `to`).  
**Policy:** choose **dest square** (board key). This step usually has ≤8 legal bounce squares — hard mask over the 165 catalog. **No** escape / decline (forced place). Not a player-action budget ask — do not fold into H1.

---

## Not yet assigned

| Ask | Why not stamped yet |
|-----|---------------------|
| Human TT landing ([J1](inventory-by-pending.md#j1-awaiting_landing) / [§12](inventory-by-shape.md#12-throw-teammate-landing-human-only)) | AI uses one-shot on H1; human cancel → [GUI leftover](action-type-menu.md#human--gui-not-heads) |
| Route head vs pending/phase | May be redundant |

**Coverage:** H1–H8 + H1e stamp every **non-human** coach menu in the shape inventory. Remaining rows are human-only or non-menu.
