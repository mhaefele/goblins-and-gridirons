# Atomic applications vs wire kinds

Vocabulary for multi-head work. **Does not change** Kotlin `ActionType` / `LegalAction` subtypes yet — this is the catalog we want the policy to think in. Wire stays the submit contract.

| Layer | What it is | Example |
|-------|------------|---------|
| **Atomic application** | The real verb / don’t being applied on the pitch (or the unary decline) | **throw**, **mark**, **skip** |
| **Wire kind** | `AiLegalKind` / `LegalAction` subtype the engine emits | `throw`, `quickReleaseThrow`, `skip`, `continueBlock` |
| **Legal action** | Wire kind **+ context** (actor, dest/path, attached bonus, …) | `throw` by #3 to (5,8) |

Heads sample among legal actions; inventories group by pending/shape; **this file** maps wire → atomic application and tracks places where the wire splits one conceptual ask into two.

---

## Geometry atoms (player actions on the board)

| Atomic application | Wire kinds that apply it | Notes |
|--------------------|--------------------------|-------|
| **run** | `run` | Open RPA, continue-path, Catch and Go, Strike and Fade, … |
| **mark** | `mark` | Open RPA, Cut Off free Mark, shove follow-up, … |
| **sidestep** | `sidestep` | Open RPA, Slip Away free Sidestep, Dance Step, … |
| **block** | `block` | Open RPA, Relentless/Charge/Momentum free Block, … |
| **throw** | `throw`, **`quickReleaseThrow`** | Same application: throw/hand-off to a receiver. QR is only a **context** (interrupt mid-block, short/hand-off ranges, actor often sugar). Wire keeps a separate kind today — policy vocabulary should still say **throw**. |
| **standUp** | `standUp` | Open RPA, Rally, Undying, … |
| **reserves** | `reserves` | Open RPA, initial placement, ER, … |
| **declareRun** | `declareRun` | Open Random-D6 declare (path later) |
| **throwTeammateSelect** | `throwTeammateSelect` | Pick teammate (human two-step). **Target:** own `ActionType.THROW_TEAMMATE_SELECT` — [AI2.35](../BACKLOG.md#ai235--throw-teammate-actiontypes--consumer-menus). |
| **throwTeammate** | `throwTeammate` | Landing (human) or **one-shot** thrower+teammate+dest on open RPA (**non-human**). Today shares `THROW_TEAMMATE` with select. |
| **foul** | `foul` | Open RPA |
| **placeLooseBall** | `placeLooseBall` | Ball Guard bounce square (not a player action) |

---

## Don’t-atom: one atomic application

**Working model:** `skip`, `declineBonus`, `continueBlock`, and (for held checks) `keepOffer` are **one atomic application** — **decline** (“don’t take the offered alternative; leave the current line alone”).

Wire kinds stay distinct for submit / nesting / coach-vs-player scope; that difference is **context**, same as `quickReleaseThrow` vs `throw`. Policy vocabulary should not invent separate verbs for each escape.

| Wire kind | Context on the same **decline** atom | What leaving the line alone means here |
|-----------|--------------------------------------|----------------------------------------|
| `skip` | Player-scoped free-grant / continue-path | End the grant / path beat; no geometry taken |
| `declineBonus` | Coach-level card / Do-Over offer | Don’t spend the card |
| `continueBlock` | Quick Release interrupt | Don’t take the free throw; resume the **already-declared** block |
| `keepOffer` | Held reroll window | Don’t spend the reroll; keep the held result |

### Human-only — not offered to the policy

| Wire kind | Why excluded |
|-----------|----------------|
| `cancelThrowTeammate` | Human mind-change until **undo** exists — then delete ([AI2.34](../BACKLOG.md#ai234--actiontype-structure-decline-reroll-cancel-tt)). Non-human: never offer; prefer one-shot TT on open RPA ([AI2.35](../BACKLOG.md#ai235--throw-teammate-actiontypes--consumer-menus)). |

**Policy / non-human:** prefer one-shot `throwTeammate` on open RPA (no select, no cancel). **Human J1** until then: landing dests (+ cancel until undo).

### Prior art (you’ve been here)

[`ACTION_SAMPLING.md`](../ACTION_SAMPLING.md): schema **9** merged these into a coarse AI kind **`declineOffer`**; schema **16** **undid** it (distinct wire kinds again) because join-score rows didn’t need the MultiDiscrete merge. Multi-head is a reason to **revisit the mental model** without necessarily resurrecting one wire kind — atomic **decline** + resolve-by-pending may be enough.

### `continueBlock` (wrong name — shoe-in for Decline)

During a **Block**, if the **target** has Quick Release and holds the ball, **that player** (not the active blocker) may take a free short throw/hand-off **or decline**.

- **`quickReleaseThrow`** → atomic **throw** (QR context).
- **`continueBlock`** → should just be **decline** — “I decline the free throw.” The deferred block resumes because the interrupt ended; the target is not “continuing” anything. Today’s wire even puts the **blocker** on `ContinueBlock.playerId`, which makes the lie worse.

Tracked under [AI2.34](../BACKLOG.md#ai234--actiontype-structure-decline-reroll-cancel-tt): delete `CONTINUE_BLOCK`; QR don’t = shared Decline.

---

## Play-bonus windows that are secretly grant-or-don’t

These offers are **Play\* / DeclineBonus** on the wire, but the conceptual ask is closer to **do geometry atom or don’t** (Dance Step already looks like that). Track here so heads/docs don’t lose the duality.

| Card / offer | Pending | Wire today | Target (basic game) | TODO |
|--------------|---------|------------|---------------------|------|
| **Dance Step** | C4 | already `sidestep` + `skip` | exemplar | done |
| **Cut Off** | E3 → E4 | Play/Decline then `mark` + `skip` | **`mark` + `skip`** | [AI2.33](../BACKLOG.md#ai233--grant-bonus-offers-as-actionskip-basic-game) per-case |
| **Slip Away** | F1 → F2 | Play/Decline then `sidestep` + `skip` | **`sidestep` + `skip`** | AI2.33 per-case |
| **Momentum** alone | F4 → F5 | Play/Decline then `block` + `skip` | **`block` + `skip`** | AI2.33 per-case |
| **All-In Tackle** alone | F4 → F5 | Play/Decline then `block` + `skip` | **`block` + `skip`** | AI2.33 per-case |
| **Momentum + All-In both** | F4 → F5 | multi Play* / Decline then `block` + `skip` | **`block` + `skip`** + card context | AI2.33 per-case (harder) |

**AI2.33 contract:** basic game legal menu — not an AI-only route. GUI keeps “play this card?” **facade**: No → `skip`; Yes → show geometry from the **same** list.

**TODO:** Explicit offer cue for the GUI (e.g. fill `playerActionRequired.bonusPlay`, multi-card when needed) — not “infer from the legal list.” No legal-actions response wrap for now. See [AI2.33](../BACKLOG.md#ai233--grant-bonus-offers-as-actionskip-basic-game).

### Action structure TODOs (basic game)

**[AI2.34](../BACKLOG.md#ai234--actiontype-structure-decline-reroll-cancel-tt)**

- [ ] Reroll — no boolean; keep → shared don’t-atom
- [ ] One ActionType for all don’ts (skip / decline / continueBlock / …)
- [ ] Remove `cancelThrowTeammate` **once undo exists**

**[AI2.35](../BACKLOG.md#ai235--throw-teammate-actiontypes--consumer-menus)**

- [ ] ActionTypes: `THROW_TEAMMATE_SELECT` + `THROW_TEAMMATE` (+ shared Decline/Skip)
- [ ] Non-human: one-shot TT on open RPA (teammate + dest on the row); human keeps select→land for now
- [ ] Dedupe `(actor, dest)` when one-shot TT shares a square with other RPA verbs

See AI2.34 / AI2.35 for caveats.

**Not in this bucket** (not “geometry atom or don’t”):

| Offer | Why |
|-------|-----|
| Extra Effort | **Shelved** — Play/Decline → full open RPA; tagging whole menu with required Extra Effort is awkward (see AI2.33) |
| Stick Close | Play/Decline; engine auto-moves a marker — no dest menu |
| Back on Your Feet / Fresh Legs | Convert already-chosen StandUp/Reserves to free vs keep the slot |
| Sprint, Dead Eye, Hail Mary, Brace, Underdog, Spiked Gauntlets, Gang Up, Hold the Line | Modifiers / turn rules |
| Do-Over | Re-roll spend, not geometry |

**Wire note:** engine still distinguishes coach-level `declineBonus` vs player-scoped `skip` (and the others). Atomic **decline** unifies the *ask*; resolve still emits the live wire kind. Collapsing a Play/Decline offer arm into H1e means picking which wire don’t is legal in that pending.

---

## Open product questions

1. Keep wire `quickReleaseThrow` forever, or eventually submit as `throw` + QR sugar? (Large engine/API churn — not started.)
2. Atomic **decline** only in docs/heads, or resurrect something like schema-9 `declineOffer` on the AI pack?
3. **Tracked:** grant→action/skip per case — [AI2.33](../BACKLOG.md#ai233--grant-bonus-offers-as-actionskip-basic-game); ActionType structure — [AI2.34](../BACKLOG.md#ai234--actiontype-structure-decline-reroll-cancel-tt).
4. **Decided (direction):** split TT ActionTypes; non-human one-shot on open RPA (AI2.35); remove cancel **after undo** (AI2.34).
5. **Preference (standing):** action-shape changes belong in the normal match/`LegalAction` path everyone uses — not special AI-only pending or legal routes.
