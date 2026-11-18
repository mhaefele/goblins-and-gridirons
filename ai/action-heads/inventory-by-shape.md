# Coach-decision inventory — by choice shape

Same domain surface as [`inventory-by-pending.md`](inventory-by-pending.md), reorganized by **what the coach is choosing among**. Pending IDs (A1, E2, …) cross-link to that file. This view is for later head grouping — buckets are still **wide** (similar shape ≠ must share a head yet).

Product direction: [`PLAN.md`](PLAN.md). ActionType / menu: [`action-type-menu.md`](action-type-menu.md). Assigned heads + sizes: [`HEADS.md`](HEADS.md).

---

## 1. Open regular action (multi-verb actor + geometry)

**Head:** [H1 Regular player action](HEADS.md#h1--regular-player-action) · size **1650** (actor 10 × dest 165; pick-one resolve on collisions)

**Ask:** pick a full turn-slot (or Extra Effort fourth) action from the team menu.

**Typical offers:** `Run` / `Mark` / `Sidestep` / `Throw` / `Block` / `Foul` / `StandUp` / `Reserves` / `ThrowTeammateSelect`, plus geometry twins with `requiredBonusCard`.

**Natural params:** actor + **dest** + verb + optional attached bonus. (Policy key is always dest — never full path.)

**Pending:** A1, A3; Extra Effort post-Accept reuses A1.

**Notes:** Main candidate for primary actor→dest. `DeclareRun` is **not** this shape — see §3.

---

## 2. Dest-only / fixed-actor geometry (no escape row)

**Ask:** pick a board target; actor (and often more context) already fixed by pending. Menu is **only** those dest rows.

| Context | Kinds | Pending | Head |
|---------|-------|---------|------|
| Initial / ER placement | `reserves` | B1, B2 | [H1](HEADS.md#h1--regular-player-action) (actor→dest; B1 actor usually singleton-masked) |
| Ball Guard | `placeLooseBall` | K1 | **unassigned** — not combined with H1 (bounce ask ≠ player action) |

**Natural params:** destination (± placement actor when ER allows any reserve).

Menus that add cancel / continue / skip are **not** this shape — see §4, §11, §12.

---

## 3. Actor-only declare

**Head:** [H1](HEADS.md#h1--regular-player-action) (co-appears in open RPA menu — not a separate head)

**Ask:** start a Random-D6 Run (path comes later).

**Offers:** `declareRun` (one per eligible actor).

**Pending:** A2.

---

## 4. Geometry or Skip (free grant / interrupt / continue-path)

**Head:** [H1e Geometry or escape](HEADS.md#h1e--geometry-or-escape) · size **3300** (actor 10 × dest 165 × escape 2)

**Ask:** take the offered free (or mid-run) geometry, or skip / end. **Whole menu** = geometry rows + `skip`.

**Offers:** fixed-actor geometry kinds + `skip`.

| Flavor | Geometry kind(s) | Pending examples |
|--------|------------------|------------------|
| Continue Run | `run` | E1 |
| Interrupt / free Mark | `mark` | E4, I7 |
| Interrupt / free Sidestep | `sidestep` | F2, C4 (Dance Step) |
| Free Block | `block` | F5, F3a/b, I8a |
| Free Throw (Pass on the Run) | `throw` (short / hand-off ranges) | E5a |
| Free short Run | `run` | E5b, I8b |
| Stand ally | `standUp` | E5c, F3c, I8c, B3 (Undying; Skip when optional) |

**Natural params:** actor (almost always singleton-masked) + dest **or** skip.

**Distinct from §5:** escape here is player-scoped `skip`, not `declineBonus`.

---

## 5. Play one bonus card or DeclineBonus

**Ask:** spend this specific card from hand, or decline the offer.

**Offers:** one `Play*` + `DeclineBonus`.

**Still this shape** (**10** menus / card types):

| Card | Pending |
|------|---------|
| Gang Up | C1 |
| Hold the Line | C2 |
| Extra Effort | C3 |
| Sprint | E2 (`HANDLE_SPRINT` — not an open-RPA twin) |
| Stick Close | G1 |
| Brace | I2 |
| Underdog | I3 |
| Spiked Gauntlets | L1 |
| Back on Your Feet | M1 |
| Fresh Legs | M2 |

**Moved out of this shape** (Dance-Step / H1e — geometry + Decline, spend on take):

| Card | Where now |
|------|-----------|
| Cut Off | [§4](#4-geometry-or-skip-free-grant--interrupt--continue-path) / E3 |
| Slip Away | §4 / F1 |
| Momentum, All-In Tackle | §4 / F3 (was also listed under §6) |

**Natural params:** card type (binary play vs decline). Disjoint from pitch primary.

---

## 6. Play among bonus cards or DeclineBonus

**Ask:** which offered card to play, or decline all.

**Offers:** two+ `Play*` + `DeclineBonus` (subset depends on hand / eligibility).

**Still this shape** (**1** menu, **2** card types):

| Menu | Cards | Pending |
|------|-------|---------|
| Pre-throw bonus pause | Dead Eye, Hail Mary | H1 (throw continuation) |

**Moved out:** Mark bonus Momentum / All-In → [§4](#4-geometry-or-skip-free-grant--interrupt--continue-path) / F3 (H1e).

**Natural params:** card type among a small masked set, or decline.

**Leftover Play* total (§5+§6):** **11** menus · **12** distinct card types (10 singles + Dead Eye + Hail Mary). **Head:** [H7 Play bonus or decline](HEADS.md#h7--play-bonus-or-decline).

---

## 7. Keep vs reroll held check

**Head:** [H4 Keep or reroll](HEADS.md#h4--keep-or-reroll)

**Ask:** keep the held dice result, or spend the reroll ability.

**Offers:** `Choose*Reroll(false)` / `Choose*Reroll(true)` (wire boolean today; prefer two labels).

| Check | Pending |
|-------|---------|
| Throw (Pinpoint Passer) | H2 |
| Block faces (Second Swing) | I4 |

**Natural params:** keep | reroll. May **co-occur** in the same legal list with a Do-Over row (§8) — still a separate ask.

---

## 8. Change a roll (Do-Over) or DeclineBonus

**Head:** [H5 Do-Over or decline](HEADS.md#h5--do-over-or-decline)

**Ask:** spend Do-Over to re-roll the held check, or decline.

**Offers:** `Adjust*ByDoOver` + `DeclineBonus`.

| Check | Pending |
|-------|---------|
| Throw | H3 |
| Block | I5 |
| Armour | L2 |

**Natural params:** adjust | decline (check type is pending context, not a free axis).

---

## 9. Order block faces

**Head:** [H6 Block face order](HEADS.md#h6--block-face-order)

**Ask:** in which order to resolve the rolled faces (Enforcer).

**Offers:** `ChooseBlockFaceOrder` permutations (≤ 3!).

**Pending:** I6.

**Natural params:** ordered face list. Disjoint specialist.

---

## 10. Challenge pick by card type

**Heads:** [H2 Claim](HEADS.md#h2--claim-challenge) · [H3 Replace](HEADS.md#h3--replace-challenge) (shared type tower)

**Ask:** which active challenge card (by condition / title), not which slot index.

| Window | Offers | Pending | Head |
|--------|--------|---------|------|
| Replace (pre-turn) | `ReplaceChallenge` × occupied | D1 | H3 |
| Claim (post-action) | `ClaimChallenge` × eligible | D2 | H2 |

**Natural params:** challenge condition / card type (mask to what’s on the tableau). Slot is resolve-only. Cardinality ≤ 3.

---

## 11. Quick Release: short throw / hand-off dests or decline

**Head:** [H1e](HEADS.md#h1e--geometry-or-escape) (escape → don’t-atom **decline**)

**Ask:** as the **block target**, take a free Quick Release pass, or **decline** (block resumes). Not the blocker “continuing” anything.

**Kinds in the menu** (landed wire):

| Wire kind | Atomic application | What it is |
|-----------|-------------------|------------|
| `throw` | **throw** | Free Short Throw **or** Hand-off in range (QR = pending/context). |
| `skip` | **decline** | Take the block — `ActionType.DECLINE` |

**Pending:** I1.

**Natural params:** receiver dest among QR `throw` rows, **or** decline.

---

## 12. Throw-teammate landing (human only)

**Human:** select then land (+ cancel until undo). **Non-human:** no J1 — one-shot on open RPA ([AI2.35](../BACKLOG.md#ai235--throw-teammate-actiontypes--consumer-menus)).

**Pending:** J1 (human).

**Natural params (human land):** landing dest only (`playerId` = thrown, `throwerId` fixed).

---

## Shape → provisional head affinity (not merges)

| Shape § | Likely affinity under provisional C |
|---------|-------------------------------------|
| 1 Open regular | **Primary** actor → dest (+ follow-ups for kind/bonus when needed) |
| 2 Dest-only fixed actor | **Placement (B1/B2) → H1**; Ball Guard (K1) → **H8** (reuses dest; own head) |
| 3 Declare | Tiny specialist or actor-only |
| 4 Geometry or Skip | **H1e** (sibling; reuses H1 actor+dest; escape **2**) |
| 5–6 Play bonus / decline | **H7** leftover card types (12) + decline |
| 7 Keep vs reroll | **H4** binary |
| 8 Do-Over or decline | **H5** binary |
| 9 Face order | **H6** permutation (3!) |
| 10 Challenge | **H2** claim / **H3** replace (shared type tower) |
| 11 Dest + unary escape (QR) | **H1e** (don’t = **decline**; live `throw` + `skip`) |
| 12 TT landing | Human J1 only; AI one-shot on **H1** |
