# Policy heads

Catalog of **head families** for multi-head action sampling. Each head owns one or more live menus (same menu ⇒ same head — see rule below). Inventories map *asks* → heads as we assign them.

| Doc | Role |
|-----|------|
| This file | Head list + contracts + sizes + open TODOs |
| [`inventory-by-pending.md`](inventory-by-pending.md) | Asks by workflow / pending / stage |
| [`inventory-by-shape.md`](inventory-by-shape.md) | Asks by menu shape |
| [`PLAN.md`](PLAN.md) | Product direction + delete addendum |

## Rules

1. **Same live menu ⇒ same head family** (optionally a short conditioned chain: primary → follow-up → …). Do not split kinds that co-appear in one legal list across unrelated top-level heads.
2. **Policy board key is always dest**, never full path. Resolve picks a legal row for `(actor, dest[, …])`.
3. **Follow-ups** only when the earlier choice does not uniquely identify the legal action; conditioned on that choice.
4. Disjoint menus (never co-appear with a head’s menu) may use other heads — assign them here as we add them.

## Size scoreboard (running)

**Size** = sum of discrete **axis widths** for that head family (logits the policy emits for the chain). Masking does not shrink the width. Shared axes reused by a later head are **not** double-counted in the running total — note reuse explicitly.

Constants (schema-25 board): roster actors `MAX_PLAYERS_PER_TEAM` = **10**; pitch dests `PITCH_SQUARE_COUNT` = **165** (11×15).

| Head | Axes (widths) | Head size | Notes |
|------|---------------|----------:|-------|
| [H1 Regular player action](#h1--regular-player-action) | actor **10** + dest **165** | **175** | Disambig follow-up TBD — not in size yet |
| **Running total (assigned)** | | **175** | vs live join-score `Discrete(1024)` |

When adding a head: append a row, update **Running total**. If it reuses H1’s dest (or actor) tower, put width in the Axes column but add **0** (or only the new axes) to Head size / total and say “reuses H1 dest.”

---

## Heads

### H1 — Regular player action

**Status:** sketched · not implemented  
**Size:** **175** (actor 10 + dest 165) · disambig **TBD** (excluded from scoreboard until defined)

**Owns menus:** bare `RegularPlayerAction` open menu — `PLAYER_ACTION / SELECT`, and Extra Effort **after Accept** (fourth-action bare RPA). Same shape, same head.

**Pending / shape refs:** [A1](inventory-by-pending.md#a1-path--board-geometry-multi-verb), [A2](inventory-by-pending.md#a2-declarerun-random-d6-open), [A3](inventory-by-pending.md#a3-throwteammateselect); [shape §1](inventory-by-shape.md#1-open-regular-action-multi-verb-actor--geometry), [shape §3](inventory-by-shape.md#3-actor-only-declare) (declare is in this menu).

**Kinds in menu (wire):** `run`, `declareRun`, `mark`, `sidestep`, `throw`, `throwTeammateSelect`, `block`, `foul`, `standUp`, `reserves`, plus geometry twins with `requiredBonusCard` (Sprint / Weave / Press / Ice Cold / Hail Mary).

**Primary chain (intended):**

1. **Actor** — width **10** (roster `1..10`); mask to players with ≥1 legal row.
2. **Destination** — width **165** (pitch squares); **conditioned on actor**; mask to legal dests for that actor.

**Resolve:** map `(actor, dest[, disambig…])` → unique `legalActionId` from the live legal set.

#### TODO — disambiguation beyond actor / destination

When `(actor, dest)` matches more than one legal row in this menu, what does the follow-up head need?

Candidates to measure / decide (not locked):

- **Kind / verb** — e.g. `block` vs `foul` same square; `throw` vs something else (rare).
- **Attached bonus** — geometry twin with `requiredBonusCard` vs plain.
- **Declare vs path run** — `declareRun` vs `run` (usually different dest semantics; confirm).
- **Throw-teammate select** — dest is teammate square; any collision with other kinds on that square?
- **StandUp** — dest is often the actor’s current square; collisions with other “here” actions?

**Work:** measure collision rate and collision *reasons* on open-RPA legal sets; then define the minimal follow-up vocab (one head vs small chain). **When defined, add its width to this head’s size and the [scoreboard](#size-scoreboard-running).** Until then, do not invent a kind axis “just in case.”

**Out of this head:** mid-action free grants, play-or-decline, challenges, QR, TT landing, etc. — separate heads when assigned.

---

## Not yet assigned

Everything else in the inventories (play-or-decline, geometry-or-skip, keep/reroll, Do-Over, challenge type, dest+escape, placement-only, …). Add a `### Hn — …` section here when we pick the next head; link pending IDs + shape §§; update the [size scoreboard](#size-scoreboard-running).
