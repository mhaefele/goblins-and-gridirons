# Policy heads

Catalog of **head families** for multi-head action sampling. Each head owns one or more live menus (same menu ⇒ same head — see rule below). Inventories map *asks* → heads as we assign them.

| Doc | Role |
|-----|------|
| This file | Head list + contracts + sizes |
| [`action-type-menu.md`](action-type-menu.md) | ActionType / menu definitely doing + later |
| [`atomic-actions.md`](atomic-actions.md) | Atomic application vs wire kind |
| [`inventory-by-pending.md`](inventory-by-pending.md) | Asks by workflow / pending / stage |
| [`inventory-by-shape.md`](inventory-by-shape.md) | Asks by menu shape |
| [`PLAN.md`](PLAN.md) | Product direction · heads / multi-head · delete addendum |

## Rules

1. **Same live menu ⇒ same head family** (optionally a short conditioned chain: primary → follow-up → …). Do not split kinds that co-appear in one legal list across unrelated top-level heads.
2. **Policy board key is always dest**, never full path. Resolve picks a legal row for `(actor, dest[, …])`.
3. **Follow-ups** only when the earlier choice does not uniquely identify the legal action; conditioned on that choice.
4. Disjoint menus (never co-appear with a head’s menu) may use other heads — assign them here as we add them.

## Size scoreboard (running)

**Size** = sum of discrete **axis widths** for that head family (logits the policy emits for the chain). Masking does not shrink the width. Shared axes reused by a later head are **not** double-counted in the running total — note reuse explicitly.

Constants (schema-25 board): roster actors `MAX_PLAYERS_PER_TEAM` = **10**; pitch dests `PITCH_SQUARE_COUNT` = **165** (11×15). Dest axis is **pitch only** — no “no target” / SENTINEL index (open-RPA kinds on this head all carry a real pitch `target`).

| Head | Axes (widths) | Head size | Notes |
|------|---------------|----------:|-------|
| [H1 Regular player action](#h1--regular-player-action) | actor **10** + dest **165** | **175** | Collisions → fixed pick-one resolve (no disambig head yet) |
| [H1e Geometry or escape](#h1e--geometry-or-escape) | actor **10** + dest **165** + escape **2** | **2** | Reuses H1 actor + dest towers; only escape is new |
| **Running total (assigned)** | | **177** | vs live join-score `Discrete(1024)` |

When adding a head: append a row, update **Running total**. If it reuses H1’s dest (or actor) tower, put width in the Axes column but add **0** (or only the new axes) to Head size / total and say “reuses H1 dest.”

---

## Heads

### H1 — Regular player action

**Status:** sketched · **not implemented** (engine menus already actor→dest; ActionType/TT split landed)  
**Size:** **175** (actor 10 + dest 165) — **final for now** (no learned disambig head)

**Owns menus:**

- bare `RegularPlayerAction` open menu — `PLAYER_ACTION / SELECT`, and Extra Effort **after Accept** (fourth-action bare RPA)
- **Initial placement** (`PIECE_PLACEMENT`) and **Emergency Reserves** — `reserves` only; same actor→dest axes

**Pending / shape refs:** [A1](inventory-by-pending.md#a1-path--board-geometry-multi-verb), [A2](inventory-by-pending.md#a2-declarerun-random-d6-open), [A3](inventory-by-pending.md#a3-throwteammateselect), [B1](inventory-by-pending.md#b1-initialplayerplacement-piece_placement), [B2](inventory-by-pending.md#b2-emergencyreserves-pre_turn--emergency_reserves); [shape §1](inventory-by-shape.md#1-open-regular-action-multi-verb-actor--geometry), [shape §2](inventory-by-shape.md#2-dest-only--fixed-actor-geometry-no-escape-row) (placement rows only), [shape §3](inventory-by-shape.md#3-actor-only-declare) (declare is in the open menu).

**Kinds in menu (wire):** open RPA — `run`, `declareRun`, `mark`, `sidestep`, `throw`, `block`, `foul`, `standUp`, `reserves`, plus geometry twins with `requiredBonusCard` (Sprint / Weave / Press / Ice Cold / Hail Mary). **TT:** human also `throwTeammateSelect` (playerId = thrower; then J1 land); non-human one-shot `throwTeammate` on this menu (`playerId` = **thrown**, `throwerId` = thrower). Placement windows — `reserves` only.

**Policy chain:**

1. **Actor** — width **10** (roster `1..10`); mask to players with ≥1 legal row (B1 usually a singleton — queued digout player).
2. **Destination** — width **165** (pitch squares only); **conditioned on actor**; mask to legal dests for that actor. **No** “no target” / SENTINEL slot — every kind on this head packs a real pitch `target` (`declareRun` → declared square, `standUp` → stand square, …). True no-target rows (play-bonus, decline, …) are out of H1.

**Not on this head:** Ball Guard (`placeLooseBall`) — different ask (bounce square, not a player action); stays unassigned for now.

**Resolve:** `(actor, dest)` → live legal rows for that pair → unique `legalActionId`. When more than one row matches, **pick one by a fixed rule** (not a learned follow-up). Path stays engine detail.

#### Collisions under pick-one

**Pack note (schema 23 dump):** attached-bonus column `0` = **none**; `1..N` = `BonusPlay.ordinal + 1`.

The full open-RPA dump’s `(actor, dest)` collision set is **exactly** these four signatures (nothing else):

| Case | Why it’s a real choice | Groups |
|------|------------------------|-------:|
| **Run** vs **Mark** (no attached bonus) | Dest ends adjacent to Underfoot (~63%) or Beneath Notice (~37%) — Run and Mark both legal | 392 098 |
| **Run** (none) vs **Mark + Press** | Same adjacency pattern; Press is the Mark twin (+ Mark may move 4) | 30 449 |
| **Run + Weave** vs **Run + Sprint** | Same verb; Weave vs Sprint geometry modifiers | 17 320 |
| **Run + Sprint** vs **Mark + Press** | Sprint-tagged Run vs Press-tagged Mark on same dest | 10 |

A fixed resolve rule must cover **only** these four today. Policy cannot choose among them until a disambig head is added later. Row **sidecar metadata** (attached bonus, …) should still be on obs so pick-one / a future disambig can see the difference without growing H1’s 175 — [`PLAN.md` § per-move metadata](PLAN.md#per-move-metadata-without-growing-head-width).

**One-shot TT ([AI2.35](../BACKLOG.md#ai235--throw-teammate-actiontypes--consumer-menus) + playerId=thrown landed):** pack actor/source = thrown teammate. Whether H1’s **actor** axis is that same id or `throwerId` is still open — see [`PLAN.md` Progress](PLAN.md#progress-settled-heads). Re-check collision dumps after that choice; the four Run/Mark/bonus signatures above are unchanged either way.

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

**Deferred:** learned disambig follow-up for the four cases above (would add axis width to the [scoreboard](#size-scoreboard-running)).

**Analyzer:** from `ai/` (script still untracked until you review):

```bash
.venv/bin/python -m scripts.analyze_actor_dest_collisions \
  --out output/expert/actor_dest_collisions.txt \
  --json-out output/expert/actor_dest_collisions.json
```

Default = open-RPA kinds only (H1). Reports under `output/expert/` (gitignored). Schema-23 dump + schema-25 packs supported.

**Full dump totals:** 3 454 336 steps; **2.61%** with ≥1 collision; 439 877 groups. `--all-kinds` matched the same board-keyed tallies.

**Out of this head:** Ball Guard; geometry+escape menus → [H1e](#h1e--geometry-or-escape); play-or-decline, challenges, keep/reroll, Do-Over, face order, etc. — separate heads when assigned.

---

### H1e — Geometry or escape

**Status:** sketched · **not implemented** — wire prep **landed** (Decline, Dance-Step grants, QR→`throw`; see [`PLAN.md`](PLAN.md) progress)  
**Size:** **2** (escape only) · **reuses H1** actor **10** + dest **165** (add **0** to scoreboard)  
**Relation:** **Sibling of H1** — same actor/dest towers; **not** the open-RPA menu. H1 is off in these windows.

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

**Policy chain** (how we sample the string — still resolves to those atoms):

1. **Actor** — width **10**; **reuses H1 actor tower**. Mask to players with ≥1 geometry row. Almost always singleton (pending-fixed).
2. **Destination** — width **165**; **reuses H1 dest tower**; conditioned on actor; mask to geometry dests only.
3. **Escape** — width **2** (`take` | `escape`); `take` → `(actor, dest)` → geometry `legalActionId`; `escape` → the live don’t-atom’s `legalActionId`.

**Resolve:** never folds don’t-atoms into H1’s open-RPA kinds. Path still engine detail.

**Out of this head:** open RPA / placement (H1); Ball Guard; play-or-decline; challenges; keep/reroll; Do-Over; face order.

---

## Not yet assigned

Everything else in the inventories (play-or-decline, keep/reroll, Do-Over, challenge type, Ball Guard, face order, …). Add a `### Hn — …` section here when we pick the next head; link pending IDs + shape §§; update the [size scoreboard](#size-scoreboard-running).
