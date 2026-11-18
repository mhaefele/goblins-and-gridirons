# ActionType / menu plan

Basic-game `ActionType` + legal menus before (and feeding) multi-head sampling. Not AI-only routes — propagate the AI pack only as needed.

Sibling docs: [`PLAN.md`](PLAN.md) (heads + product direction), [`atomic-actions.md`](atomic-actions.md) (vocabulary), [`HEADS.md`](HEADS.md). Checklist detail: [`ai/BACKLOG.md`](../BACKLOG.md) **AI2.33–35** (same work, not a second queue).

---

## Landed (feeds H1 / H1e)

| Item | Notes |
|------|--------|
| **`AtomicAction`** | Shared Kotlin many→1 from `ActionType`. Docs: [`atomic-actions.md`](atomic-actions.md) |
| **One don’t ActionType** | `skip` / `declineBonus` / former continueBlock+keep → **`DECLINE`** |
| **QR → Decline + `throw`** | Target declines free throw with Decline; wire kind is `throw` (no `quickReleaseThrow` / `continueBlock`) |
| **Reroll — no boolean** | Spend = `choose*Reroll`; keep = Decline row |
| **TT ActionTypes** | `THROW_TEAMMATE_SELECT` + `THROW_TEAMMATE` (landing / future one-shot) |
| **Grant → Dance-Step menus** | Cut Off / Slip Away / Momentum / All-In → geometry + Decline; GUI still sniffs for facade copy |
| **GUI copy restore** | Menu-aware “Take the block” / “Keep …” until [AI2.33](../BACKLOG.md#ai233--grant-bonus-offers-as-actionskip-basic-game) cue lands |

## Leftover todos (same track — not head implementation)

| Todo | BACKLOG |
|------|---------|
| Explicit menu / offer cue; stop kind-sniff / prefer ActionType | [AI2.33](../BACKLOG.md#ai233--grant-bonus-offers-as-actionskip-basic-game) |
| Remove `cancelThrowTeammate` once undo exists | [AI2.34](../BACKLOG.md#ai234--actiontype-structure-decline-reroll-cancel-tt) |
| Non-human one-shot TT on open RPA | [AI2.35](../BACKLOG.md#ai235--throw-teammate-actiontypes--consumer-menus) |

One-shot TT `(actor, dest)` collisions → [`HEADS.md`](HEADS.md) H1 pick-one. Head **masks/resolve** → [`PLAN.md`](PLAN.md) / [`HEADS.md`](HEADS.md).

---

## Later / open (not committed)

These are real ideas from the same thread — **not** scheduled. Short “what / why parked.”

### Extra Effort → action/skip (like AI2.33)

**Today:** Play Extra Effort or Decline. Accept then opens a **fourth** bare open-RPA menu (same shape as normal SELECT) — any legal Run/Mark/Throw/… for that player.

**What “action/skip” would mean:** Collapse the play/decline beat so taking a fourth action *is* spending Extra Effort (Dance-Step style). Hard because Accept does not open one geometry family — it opens the **whole** open RPA. Tagging every row with “requires Extra Effort” (or inventing a fake single dest) is awkward.

**Parked:** Keep Play/Decline for Extra Effort; after Accept, H1 sees normal open RPA.

### Wrap `GET …/legal-actions` with menu metadata

**Today:** Endpoint returns a bare `List` of legal actions. GUI/AI infer “what kind of menu is this?” from pending / event fields.

**Idea:** Envelope the list (`menuKind`, offer card ids, …) so consumers don’t sniff.

**Parked:** Breaking API for little gain right now. Prefer the smaller **explicit GUI offer cue** on `playerActionRequired` ([AI2.33](../BACKLOG.md#ai233--grant-bonus-offers-as-actionskip-basic-game)). That cue should also let the GUI drop Jackson-`kind` casing / legal-list sniffers in favor of **`ActionType`** (or menu entirely from the indicator). Revisit wrap if cue isn’t enough.

### Separate `ActionType` for DeclareRun vs path Run

**Today:** Both use `ActionType.RUN`. `DeclareRun` = “I’m starting a random-move Run” (dest usually current square); path `Run` = pick a path/dest after Move roll.

**Idea:** Distinct ActionTypes so catalogs / AtomicAction / heads don’t overload one RUN.

**Parked:** Dest meaning already differs in inventories (`declareRun` vs `run`). Splitting types is nice hygiene, not required for H1/H1e or Decline/TT/grants. Not scheduled.

### Stick Close / Fresh Legs / Back on Your Feet / modifier cards (not AI2.33)

**AI2.33 only covers** grant cards that become a **geometry + skip** menu (Cut Off, Slip Away, Momentum, All-In; Dance Step already done).

**These are different shapes — leave Play/Decline (or their own pause) for now:**

| Card / class | Why not Dance-Step collapse |
|--------------|-----------------------------|
| **Stick Close** | Play/Decline; on Accept the move is **automatic** — no geometry picker |
| **Back on Your Feet** / **Fresh Legs** | Play/Decline that **converts** stand-up / reserves slot — not “pick a dest among grant rows” |
| **Modifier cards** (Sprint, Weave, Press, Dead Eye, Hail Mary, …) | Attach to / twin an action already on the menu (`requiredBonusCard`), or pause before throw — not a free-grant geometry offer |
| **Do-Over** | Adjust held roll vs decline — keep/reroll / adjust window, not grant geometry |
