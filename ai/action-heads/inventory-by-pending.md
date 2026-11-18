# Coach-decision inventory — by pending / stage

Wide inventory: **one subgroup per distinct ask**. Do not merge Play* offers, skip-vs-decline, claim-vs-replace, free-grant geometry with open RPA, or different ability grants — even if they might share a head later. Menus that **co-occur** in one legal list (e.g. Pinpoint + Do-Over) stay listed as separate asks.

**Out of scope here:** AI pack columns, join-score, Discrete-1024. See [`inventory-by-shape.md`](inventory-by-shape.md) for choice shapes, [`HEADS.md`](HEADS.md) for assigned heads + sizes, [`PLAN.md`](PLAN.md) for product direction, [`action-type-menu.md`](action-type-menu.md) for ActionType / menu work.

Sources: [`LegalAction`](../../backend/src/main/kotlin/com/mhaefele/gridiron/api/dto/response/LegalAction.kt), [`TurnPhase`](../../backend/src/main/kotlin/com/mhaefele/gridiron/shared/TurnPhase.kt), [`PlayerDecisionType`](../../backend/src/main/kotlin/com/mhaefele/gridiron/model/pending/PlayerDecisionType.kt), `*LegalMovesGenerator`, [`FreeAbilityGrantMoves`](../../backend/src/main/kotlin/com/mhaefele/gridiron/game/legalmoves/FreeAbilityGrantMoves.kt).

```mermaid
flowchart TD
  matchStart[GAME_START_PIECE_PLACEMENT]
  turnStart[TURN_START_offers]
  preTurn[PRE_TURN_beats]
  select[PLAYER_ACTION_SELECT_open_RPA]
  inAction[PLAYER_ACTION_IN_ACTION_continuations]
  claim[CLAIM_after_action]
  afterThird[AFTER_THIRD_Dance_ExtraEffort]
  matchStart --> turnStart --> preTurn --> select
  select --> inAction --> claim
  claim --> select
  select --> afterThird
```

---

## A. Open turn-slot menu (bare RegularPlayerAction)

Phase: `PLAYER_ACTION / SELECT`, and Extra Effort **after Accept** (bare RPA on delegate — same menu as SELECT).

### A1. Path / board geometry (multi-verb)

- **Head:** [H1 Regular player action](HEADS.md#h1--regular-player-action)
- **Ask:** which player action to take this slot.
- **Offers:** `Run`, `Mark`, `Sidestep`, `Throw`, `Block`, `Foul`, `StandUp`, `Reserves`, plus geometry **twins** with `requiredBonusCard` (Sprint / Weave / Press / Ice Cold / Hail Mary).
- **Identity (policy key):** actor + **dest** + verb + optional attached bonus. Dest is always the board key — never full path (engine may still store a path on the `LegalAction`; resolve picks a legal row for that dest).
  - Point verbs: dest/placement; `blockDiceCount` is metadata, not a free axis.
- **Pitch-shaped:** yes — main actor→dest fan-out.

### A2. DeclareRun (Random-D6 open)

- **Head:** [H1](HEADS.md#h1--regular-player-action) (same open menu)
- **Ask:** start a random-move Run (path chosen later after Move roll / Sprint offer).
- **Offers:** `DeclareRun` per eligible actor (dest usually current square).
- **Identity:** actor (declaration).
- **Keep separate** from A1 path `Run`.

### A3. ThrowTeammateSelect

- **Head:** [H1](HEADS.md#h1--regular-player-action) (same open menu)
- **Ask:** which adjacent teammate to throw (opens landing continuation).
- **Identity:** `playerId` = thrower + `teammateId` (dest = teammate square). Human only; AI uses one-shot `throwTeammate` on A1.
- Same open menu as A1; follow-up is J1.

---

## B. Placement / digout windows

### B1. InitialPlayerPlacement (`PIECE_PLACEMENT`)

- **Head:** [H1](HEADS.md#h1--regular-player-action) (same actor→dest axes as open RPA)
- **Ask:** place the queued dugout player onto a legal own-end-zone square.
- **Offers:** `Reserves` only (mandatory — no Skip).
- **Identity:** actor fixed by queue + placement square.

### B2. EmergencyReserves (`PRE_TURN / EMERGENCY_RESERVES`)

- **Head:** [H1](HEADS.md#h1--regular-player-action) (same actor→dest axes as open RPA)
- **Ask:** free Reserves when ER triggers.
- **Offers:** `Reserves` (any eligible reserve × legal placement); no Skip.
- **Identity:** actor + placement.

### B3. OfferUndying (`PRE_TURN / PLAYER_ABILITIES`)

- **Head:** [H1e](HEADS.md#h1e--geometry-or-escape) (`standUp` + `skip` when optional; escape masked if Skip absent)
- **Ask:** stand the offered player up, or Skip when optional.
- **Offers:** `StandUp` (+ `Skip` if optional).
- **Identity:** actor fixed; further eligible players queued and offered separately.

---

## C. Turn-start / pre-turn / after-third card offers

| ID | Pending / step | Ask | Offers |
|----|----------------|-----|--------|
| C1 | OfferGangUp / TURN_START | Play Gang Up or decline | `PlayGangUp` / `DeclineBonus` |
| C2 | OfferHoldTheLine / PRE_TURN BONUS_CARDS | Play Hold the Line or decline | `PlayHoldTheLine` / `DeclineBonus` |
| C3 | OfferExtraEffort **offer arm** | Play Extra Effort or decline | `PlayExtraEffort` / `DeclineBonus` |
| C4 | OfferDanceStep **offer arm** | Free Sidestep paths or Skip | `Sidestep` + `Skip` |

**C3 vs A1:** Extra Effort Accept then parks bare RPA → that fourth-action menu is **A1**, not C3.

---

## D. Challenge tableau

### D1. ReplaceChallenge (`PRE_TURN` replace beat)

- **Head:** [H3 Replace challenge](HEADS.md#h3--replace-challenge)
- **Ask:** which occupied tableau card to discard before draw.
- **Offers:** one `ReplaceChallenge` per occupied slot (`slotIndex`, `claimCondition`, title).
- **Natural identity:** **challenge condition / card type** (slot = resolve convenience). ≤3. Disjoint from pitch.

### D2. ClaimChallenge (`PLAYER_ACTION / CLAIM`)

- **Head:** [H2 Claim challenge](HEADS.md#h2--claim-challenge)
- **Ask:** which eligible active challenge to claim.
- **Offers:** one `ClaimChallenge` per eligible slot (slot, condition, title, points). Pending only when ≥2 eligible.
- **Natural identity:** **challenge condition / card type**. ≤3. Disjoint from pitch.

---

## E. RunContinuation input stages

| ID | Stage | Ask | Offers |
|----|-------|-----|--------|
| E1 | AWAITING_PATH | Path with remaining Move, or Skip | `Run` + `Skip` (actor fixed) |
| E2 | HANDLE_SPRINT | Play Sprint or decline | `PlaySprint` / `DeclineBonus` |
| E3 | HANDLE_CUT_OFF | Dance-Step free Mark (tagged Cut Off) or decline (responding coach) | `Mark`(`requiredBonusCard=Cut Off`) + `DeclineBonus` |
| E4a | HANDLE_ABILITY_FOLLOW_UP — Pass on the Run | Free short throws or Skip | `Throw` + `Skip` |
| E4b | HANDLE_ABILITY_FOLLOW_UP — Catch and Go | Free Run path or Skip | `Run` + `Skip` |
| E4c | HANDLE_ABILITY_FOLLOW_UP — Rally | Stand offered prone ally or Skip | `StandUp` + `Skip` |
| E4* | other abilities via helper | ability geometry + Skip | see N |

---

## F. MarkContinuation input stages

| ID | Stage | Ask | Offers |
|----|-------|-----|--------|
| F1 | HANDLE_SLIP_AWAY | Dance-Step free Sidestep (tagged Slip Away) or decline | `Sidestep`(`requiredBonusCard=Slip Away`) + `DeclineBonus` |
| F2a | HANDLE_ABILITY_FOLLOW_UP — Relentless After Mark | Free Block or Skip | `Block` + `Skip` |
| F2b | HANDLE_ABILITY_FOLLOW_UP — Charge | Free Block or Skip (same shape, separate ask) | `Block` + `Skip` |
| F2c | HANDLE_ABILITY_FOLLOW_UP — Rally | Stand offered ally or Skip | `StandUp` + `Skip` |
| F3 | HANDLE_MARK_BONUS_CARDS | Dance-Step free Block tagged Momentum and/or All-In, or decline | `Block`(`requiredBonusCard=…`) + `DeclineBonus` |

---

## G. SidestepContinuation

| ID | Stage | Ask | Offers |
|----|-------|-----|--------|
| G1 | HANDLE_STICK_CLOSE | Play Stick Close or decline | `PlayStickClose` / `DeclineBonus` |

---

## H. ThrowContinuation input stages

| ID | Stage | Ask | Offers |
|----|-------|-----|--------|
| H1 | HANDLE_BONUS_CARD_OFFER | Dead Eye and/or Hail Mary or decline | `PlayDeadEye` / `PlayHailMary` / `DeclineBonus` |
| H2 | APPLY_POST_ROLL — Pinpoint Passer | Keep vs reroll held throw | `ChooseThrowReroll(false\|true)` |
| H3 | APPLY_POST_ROLL — Do-Over | Spend Do-Over on throw or decline | `AdjustThrowByDoOver` / `DeclineBonus` |
| H4* | HANDLE_ABILITY_FOLLOW_UP | Per ability + Skip | see N |

H2 and H3 can **co-occur** in one legal list; still two conceptual asks.

---

## I. BlockContinuation input stages

| ID | Stage | Ask | Offers |
|----|-------|-----|--------|
| I1 | HANDLE_QUICK_RELEASE | Short throw/hand-off **or decline** (target; wire still `ContinueBlock`) | `QuickReleaseThrow` + `ContinueBlock` |
| I2 | HANDLE_BRACE | Play Brace or decline (defender) | `PlayBrace` / `DeclineBonus` |
| I3 | HANDLE_UNDERDOG | Play Underdog or decline | `PlayUnderdog` / `DeclineBonus` |
| I4 | HANDLE_POST_POOL — Second Swing | Keep vs reroll block faces | `ChooseBlockReroll(false\|true)` |
| I5 | HANDLE_POST_POOL — Do-Over | Spend Do-Over on block or decline | `AdjustBlockByDoOver` / `DeclineBonus` |
| I6 | HANDLE_ENFORCER_ORDER | Order rolled faces | `ChooseBlockFaceOrder` (≤3! perms) |
| I7 | HANDLE_SHOVE_FOLLOWUP | Mark into vacated square or Skip | `Mark` + `Skip` |
| I8a | ability — Relentless After Block / Charge | Free Block or Skip | `Block` + `Skip` |
| I8b | ability — Strike and Fade | Free short Run or Skip | `Run` + `Skip` |
| I8c | ability — Rally | StandUp or Skip | `StandUp` + `Skip` |
| I8* | other abilities | see N | |

I4 and I5 may co-occur like H2/H3.

---

## J. Throw teammate continuation

### J1. AWAITING_LANDING

- **Human only** ([AI2.35](../BACKLOG.md#ai235--throw-teammate-actiontypes--consumer-menus)): select→land (+ cancel until undo — [AI2.34](../BACKLOG.md#ai234--actiontype-structure-decline-reroll-cancel-tt)). Non-human: no J1 — one-shot on open RPA.
- **Ask (human):** landing square (must land) or cancel.
- **Offers (wire / human):** `ThrowTeammate` + `CancelThrowTeammate`.
- **Identity:** landing dest; `ThrowTeammate.playerId` = thrown, `throwerId` fixed; cancel still thrower.

Nested knockdown → Ball Guard / Armour (K, L). FoulContinuation: no post-declare menu.

---

## K. Ball Guard

### K1. HANDLE_PLACE

- **Head:** [H8 Ball Guard](HEADS.md#h8--ball-guard)
- **Ask:** adjacent square for the loose ball.
- **Offers:** `PlaceLooseBall` (`from` fixed → `to`).
- **Identity:** dest only (actor singleton). ≤8 neighbors. Not player movement.

---

## L. ArmourCheckContinuation

| ID | Stage | Ask | Offers |
|----|-------|-----|--------|
| L1 | HANDLE_BLADED | Play Spiked Gauntlets or decline | `PlaySpikedGauntlets` / `DeclineBonus` |
| L2 | HANDLE_ARMOUR_DO_OVER | Adjust armour by Do-Over or decline | `AdjustArmourByDoOver` / `DeclineBonus` |

---

## M. One-shot conversion offers

| ID | Stage | Ask | Offers |
|----|-------|-----|--------|
| M1 | StandUp HANDLE_BACK_ON_YOUR_FEET | Play Back on Your Feet or decline | `PlayBackOnYourFeet` / `DeclineBonus` |
| M2 | Reserves HANDLE_FRESH_LEGS_BONUS | Play Fresh Legs or decline | `PlayFreshLegs` / `DeclineBonus` |

---

## N. Ability free-grant catalog

From [`FreeAbilityGrantMoves`](../../backend/src/main/kotlin/com/mhaefele/gridiron/game/legalmoves/FreeAbilityGrantMoves.kt) — each is its own subgroup when offered (+ `Skip` on HANDLE_ABILITY_FOLLOW_UP):

| Ability | Geometry offered |
|---------|------------------|
| Relentless After Mark / After Block, Charge | free `Block` |
| Strike and Fade | free short `Run` (≤2, may end adjacent) |
| Pass on the Run | free short `Throw` |
| Catch and Go | free `Run` |
| Rally, Undying (follow-up path) | `StandUp` |

Interrupt free grants (Cut Off Mark, Slip Away Sidestep, shove Mark, mark-bonus free Block, Dance Step) are listed under their parent stages — same “geometry or Skip” shape, different controlling stage / responding coach.

---

## Nesting (for orientation)

- `RegularPlayerAction` → any `*Continuation`
- `OfferExtraEffort` → bare RPA → continuation
- `OfferDanceStep` → `SidestepContinuation`
- Run → Mark (Cut Off) or Throw (Pass on the Run)
- Mark → Sidestep (Slip Away) or Block (ability / mark bonus)
- Throw → Run (Catch and Go)
- Block → KnockDown / Armour / free Run or Block
- ThrowTeammate → KnockDown / Armour
- KnockDown → BallGuard / Armour

Auto stages that never `awaitsInput` are not inventoried.
