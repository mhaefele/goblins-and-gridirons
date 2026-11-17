# Coach-decision inventory — by choice shape

Same domain surface as [`inventory-by-pending.md`](inventory-by-pending.md), reorganized by **what the coach is choosing among**. Pending IDs (A1, E2, …) cross-link to that file. This view is for later head grouping — buckets are still **wide** (similar shape ≠ must share a head yet).

Product direction: [`PLAN.md`](PLAN.md). Assigned heads + sizes: [`HEADS.md`](HEADS.md).

---

## 1. Open regular action (multi-verb actor + geometry)

**Head:** [H1 Regular player action](HEADS.md#h1--regular-player-action) · size **175** (actor 10 + dest 165 pitch-only; pick-one resolve on collisions)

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

**Head:** [H1e Geometry or escape](HEADS.md#h1e--geometry-or-escape) · size **2** (reuses H1 actor + dest)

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

**Track:** some of these are secretly grant-or-don’t (Cut Off, Slip Away, …) — see [`atomic-actions.md`](atomic-actions.md#play-bonus-windows-that-are-secretly-grant-or-dont).

**Ask:** spend this specific card from hand, or decline the offer.

**Offers:** one `Play*` + `DeclineBonus`.

| Card | Pending |
|------|---------|
| Gang Up | C1 |
| Hold the Line | C2 |
| Extra Effort | C3 |
| Sprint | E2 |
| Cut Off | E3 |
| Slip Away | F1 |
| Stick Close | G1 |
| Brace | I2 |
| Underdog | I3 |
| Spiked Gauntlets | L1 |
| Back on Your Feet | M1 |
| Fresh Legs | M2 |

**Natural params:** card type (binary play vs decline). Disjoint from pitch primary.

---

## 6. Play among bonus cards or DeclineBonus

**Ask:** which offered card to play, or decline all.

**Offers:** two+ `Play*` + `DeclineBonus` (subset depends on hand / eligibility).

| Menu | Cards | Pending |
|------|-------|---------|
| Mark bonus pause | Momentum, All-In Tackle | F4 |
| Pre-throw bonus pause | Dead Eye, Hail Mary | H1 |

**Natural params:** card type among a small masked set, or decline.

---

## 7. Keep vs reroll held check

**Ask:** keep the held dice result, or spend the reroll ability.

**Offers:** `Choose*Reroll(false)` / `Choose*Reroll(true)` (wire boolean today; prefer two labels).

| Check | Pending |
|-------|---------|
| Throw (Pinpoint Passer) | H2 |
| Block faces (Second Swing) | I4 |

**Natural params:** keep | reroll. May **co-occur** in the same legal list with a Do-Over row (§8) — still a separate ask.

---

## 8. Change a roll (Do-Over) or DeclineBonus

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

**Ask:** in which order to resolve the rolled faces (Enforcer).

**Offers:** `ChooseBlockFaceOrder` permutations (≤ 3!).

**Pending:** I6.

**Natural params:** ordered face list. Disjoint specialist.

---

## 10. Challenge pick by card type

**Ask:** which active challenge card (by condition / title), not which slot index.

| Window | Offers | Pending |
|--------|--------|---------|
| Replace (pre-turn) | `ReplaceChallenge` × occupied | D1 |
| Claim (post-action) | `ClaimChallenge` × eligible | D2 |

**Natural params:** challenge condition / card type (mask to what’s on the tableau). Slot is resolve-only. Cardinality ≤ 3.

---

## 11. Quick Release: short throw / hand-off dests or continue block

**Head:** [H1e](HEADS.md#h1e--geometry-or-escape) (escape → `continueBlock`)

**Ask:** as the block target, take a free Quick Release pass, or resume the deferred block. **Whole menu** shape.

**Kinds in the menu:**

| Wire kind | Atomic application | What it is |
|-----------|-------------------|------------|
| `quickReleaseThrow` | **throw** | Free Short Throw **or** Hand-off in range (QR context; not long bomb). |
| `continueBlock` | **decline Quick Release** | Unary don’t — pass on the free throw; resume the **already-declared** block (not a new Block). See [`atomic-actions.md`](atomic-actions.md#continueblock-why-the-name-hurts). |

**Pending:** I1.

**Natural params:** receiver dest among `quickReleaseThrow` rows, **or** `continueBlock`.

---

## 12. Throw-teammate landing (AI: dest-only)

**Head (AI):** reuse H1/H1e **dest** tower (actor sugar); **take-only** — no escape axis.  
**Human UI:** may still show `cancelThrowTeammate` (mind-change); **omit from AI legals** ([atomic-actions.md](atomic-actions.md#human-only--not-offered-to-the-policy)).

**Ask (policy):** land the selected teammate (must pick a dest).

**Kinds for policy:**

| Kind | What it is |
|------|------------|
| `throwTeammate` | Landing square for the already-selected teammate |

**Pending:** J1.

**Natural params:** landing dest only.

---

## Shape → provisional head affinity (not merges)

| Shape § | Likely affinity under provisional C |
|---------|-------------------------------------|
| 1 Open regular | **Primary** actor → dest (+ follow-ups for kind/bonus when needed) |
| 2 Dest-only fixed actor | **Placement (B1/B2) → H1**; Ball Guard (K1) unassigned (not H1) |
| 3 Declare | Tiny specialist or actor-only |
| 4 Geometry or Skip | **H1e** (sibling; reuses H1 actor+dest; escape **2**) |
| 5–6 Play bonus / decline | **Specialist** card-type (± multi-card mask) |
| 7 Keep vs reroll | **Specialist** binary |
| 8 Do-Over or decline | **Specialist** binary (or share “spend card / decline” with §5 if grouped later) |
| 9 Face order | **Specialist** permutation |
| 10 Challenge | **Specialist** challenge type |
| 11 Dest + unary escape (QR) | **H1e** (`continueBlock` = **decline**) |
| 12 TT landing | Dest-only for AI (no cancel); human may still cancel |
