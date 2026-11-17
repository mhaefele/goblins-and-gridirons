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
| **throwTeammateSelect** | `throwTeammateSelect` | Pick teammate to throw (open RPA) |
| **throwTeammate** | `throwTeammate` | Landing square after select |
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
| `cancelThrowTeammate` | UI mind-change only (unwind TT select). The model already committed at select — **never** offer cancel in AI legals. Schema 9 omitted it; schema 16 put it back for join-score rows — multi-head should **omit again**. |

Landing (J1) for the policy is therefore **dest-only** `throwTeammate` rows (must land), not geometry-or-decline.

### Prior art (you’ve been here)

[`ACTION_SAMPLING.md`](../ACTION_SAMPLING.md): schema **9** merged these into a coarse AI kind **`declineOffer`**; schema **16** **undid** it (distinct wire kinds again) because join-score rows didn’t need the MultiDiscrete merge. Multi-head is a reason to **revisit the mental model** without necessarily resurrecting one wire kind — atomic **decline** + resolve-by-pending may be enough.

### `continueBlock` (why the name hurts)

During a **Block** that already named attacker + victim, if the **target** has Quick Release and holds the ball, the engine pauses: free short throw/hand-off **or** let the block proceed.

- **`quickReleaseThrow`** → atomic **throw** (QR context).
- **`continueBlock`** → atomic **decline** (QR context): resume deferred Block. Not a new Block; destination on the row is sugar.

---

## Play-bonus windows that are secretly grant-or-don’t

These offers are **Play\* / DeclineBonus** on the wire, but the conceptual ask is closer to **do geometry atom or don’t** (Dance Step already looks like that). Track here so heads/docs don’t lose the duality.

| Card / offer | Pending | Wire today | Target (basic game) | TODO |
|--------------|---------|------------|---------------------|------|
| **Dance Step** | C4 | already `sidestep` + `skip` | exemplar | done |
| **Cut Off** | E3 → E4 | `PlayCutOff` / `DeclineBonus` then `mark` + `skip` | **`mark` + `skip`** (spend Cut Off on take) | [AI2.33](../BACKLOG.md#ai233--grant-bonus-offers-as-actionskip-basic-game) |
| **Slip Away** | F1 → F2 | `PlaySlipAway` / `DeclineBonus` then `sidestep` + `skip` | **`sidestep` + `skip`** | [AI2.33](../BACKLOG.md#ai233--grant-bonus-offers-as-actionskip-basic-game) |
| **Momentum / All-In Tackle** | F4 → F5 | `Play*` / `DeclineBonus` then `block` + `skip` | **`block` + `skip`** (dual-card hand = context on Block row) | [AI2.33](../BACKLOG.md#ai233--grant-bonus-offers-as-actionskip-basic-game) |

**AI2.33 contract:** change the **basic game** legal menu (shared API) — not an AI-only route. GUI may keep “play this card?” as a **client facade**: No → submit `skip`; Yes → show geometry from the same list.

**Not in this bucket** (not “geometry atom or don’t”):

| Offer | Why |
|-------|-----|
| Extra Effort | Play/Decline → full open RPA (many atoms) |
| Stick Close | Play/Decline; engine auto-moves a marker — no dest menu |
| Back on Your Feet / Fresh Legs | Convert already-chosen StandUp/Reserves to free vs keep the slot |
| Sprint, Dead Eye, Hail Mary, Brace, Underdog, Spiked Gauntlets, Gang Up, Hold the Line | Modifiers / turn rules |
| Do-Over | Re-roll spend, not geometry |

**Wire note:** engine still distinguishes coach-level `declineBonus` vs player-scoped `skip` (and the others). Atomic **decline** unifies the *ask*; resolve still emits the live wire kind. Collapsing a Play/Decline offer arm into H1e means picking which wire don’t is legal in that pending.

---

## Open product questions

1. Keep wire `quickReleaseThrow` forever, or eventually submit as `throw` + QR sugar? (Large engine/API churn — not started.)
2. Atomic **decline** only in docs/heads, or resurrect something like schema-9 `declineOffer` on the AI pack?
3. **Tracked:** collapse Cut Off / Slip Away / Momentum·All-In to action/skip in the basic game + GUI facade — [AI2.33](../BACKLOG.md#ai233--grant-bonus-offers-as-actionskip-basic-game).
4. **Decided:** omit `cancelThrowTeammate` from AI legals again (human-only).
5. **Preference (standing):** action-shape changes belong in the normal match/`LegalAction` path everyone uses — not special AI-only pending or legal routes.
