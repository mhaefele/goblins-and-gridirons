# Atomic applications vs wire kinds

Policy-facing catalog: many wire kinds → one **atomic application**. Kotlin source of truth: [`AtomicAction`](../../backend/src/main/kotlin/com/mhaefele/gridiron/shared/AtomicAction.kt) (`ActionType.atomicAction`). Engine task lists: [`action-type-menu.md`](action-type-menu.md); checklists in [`ai/BACKLOG.md`](../BACKLOG.md) AI2.33–35.

| Layer | What it is | Example |
|-------|------------|---------|
| **Atomic application** | Real verb / don’t | **throw**, **mark**, **decline** |
| **Wire kind** | `AiLegalKind` / `LegalAction` subtype | `throw`, `skip`, `declineBonus` |
| **Legal action** | Wire kind **+ context** | `throw` by #3 to (5,8) |

---

## Geometry atoms

| Atomic application | Wire kinds | Notes |
|--------------------|------------|-------|
| **run** | `run` | Open RPA, continue-path, free Runs, … |
| **mark** | `mark` | Open RPA, Cut Off free Mark, shove, … |
| **sidestep** | `sidestep` | Open RPA, Slip Away, Dance Step, … |
| **block** | `block` | Open RPA, Relentless/Charge/Momentum free Block, … |
| **throw** | `throw` | Open RPA, Pass on the Run, Quick Release (QR = pending/context only) |
| **standUp** | `standUp` | Open RPA, Rally, Undying, … |
| **reserves** | `reserves` | Open RPA, placement, ER |
| **declareRun** | `declareRun` | Same `ActionType.RUN` today; dest meaning ≠ path run |
| **throwTeammateSelect** | `throwTeammateSelect` | Human select — target `THROW_TEAMMATE_SELECT` ([AI2.35](../BACKLOG.md#ai235--throw-teammate-actiontypes--consumer-menus)) |
| **throwTeammate** | `throwTeammate` | Landing or non-human one-shot on open RPA ([AI2.35](../BACKLOG.md#ai235--throw-teammate-actiontypes--consumer-menus)) |
| **foul** | `foul` | Open RPA |
| **placeLooseBall** | `placeLooseBall` | Ball Guard (not a player action) |

---

## Don’t-atom: **decline**

| Wire kind (live) | Context |
|------------------|---------|
| `skip` | Free-grant / continue-path / QR take-the-block / ability keep |
| `declineBonus` | Card / Do-Over decline |

Both use `ActionType.DECLINE` → `AtomicAction.DECLINE`. Former `continueBlock` / keep-boolean / `keepOffer` are gone from the live wire ([AI2.34](../BACKLOG.md#ai234--actiontype-structure-decline-reroll-cancel-tt)).

`cancelThrowTeammate`: human until undo, then delete ([AI2.34](../BACKLOG.md#ai234--actiontype-structure-decline-reroll-cancel-tt)). Non-human: never ([AI2.35](../BACKLOG.md#ai235--throw-teammate-actiontypes--consumer-menus)).

Schema 9 had coarse `declineOffer`; undone in 16. Mental model stays one **decline** atom.
