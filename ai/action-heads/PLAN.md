# Multi-head action sampling — plan

## Goal

Shrink the policy move space by **mostly removing KIND from the primary choice**, and kill **challenge slot** as a model-facing parameter.

**Working product direction (C — provisional until inventory grouping is accepted):**

1. **Primary** = actor → destination (dest conditioned on actor).
2. **Follow-up head** only when that pair does not uniquely identify the legal action (kind / attached bonus / …), conditioned on the first decision. Policy key is always **dest**, never full path.
3. **Further param heads** only when remaining free params still have many values; same conditioning.
4. **Challenge claim/replace** = separate specialist head that outputs **challenge card type** (mask unavailable), not slot. Slot only at resolve.
5. **Other disjoint menus** (play-or-decline, keep/reroll, face order, …) = their own specialists — they never share the primary move space.

Engine still owns legality; policy outputs resolve to a unique `legalActionId` from the live legal set.

**Keep through the rewrite:** Conv pitch trunk, schema-25 board obs, soft-mask ≠ reward, train ops, `model` / `debug` / `train` layout.

**Rewrite with the heads (not preserved as-is):** AI legal-row pack, Discrete-1024 join-score, ONNX export shape — see [Addendum](#addendum-branch-salvage--delete-after-this-lands).

## Docs (this directory)

| Doc | Organizes by |
|-----|----------------|
| This file | Product direction + heads / multi-head **committed vs later** + progress + [per-move metadata](#per-move-metadata-without-growing-head-width) |
| [`action-type-menu.md`](action-type-menu.md) | **ActionType / menu** landed vs leftover todos |
| [`HEADS.md`](HEADS.md) | Head catalog + size scoreboard |
| [`atomic-actions.md`](atomic-actions.md) | Atomic application vs wire kind |
| [`inventory-by-pending.md`](inventory-by-pending.md) | Asks by workflow / pending / stage |
| [`inventory-by-shape.md`](inventory-by-shape.md) | Asks by menu shape |

Engine / wire checklists: [`ai/BACKLOG.md`](../BACKLOG.md) AI2.33–35; heads vs human/GUI split in [`action-type-menu.md`](action-type-menu.md).

---

## Progress (settled heads)

Settled head families (docs only — none implemented in the policy yet). ActionType/menu engine prep for H1/H1e is largely landed.

**Atoms** = distinct [`AtomicAction`](../../backend/src/main/kotlin/com/mhaefele/gridiron/shared/AtomicAction.kt) values that can appear on that head’s live menus (policy-facing verbs — [`atomic-actions.md`](atomic-actions.md)). **Bonus types** = distinct `BonusPlay` that can tag / be played on those menus (sidecar today; candidate free axis if we widen the move spec). **Size** = scoreboard head size (unique tower width charged once; reuse → 0).

| Head | Size | Axes | Atoms | Bonus types | Still open |
|------|-----:|------|------:|------------:|------------|
| **H1** | **175** | actor 10 + dest 165 | **10** — Run, Mark, Sidestep, Throw, ThrowTeammateSelect, ThrowTeammate, Block, Foul, StandUp, Reserves | **5\*** — Sprint, Weave, Press, Ice Cold, Hail Mary | masks/resolve; **TT actor** (thrown vs thrower); pick-one; disambig later |
| **H1e** | **2** | escape 2 *(reuses H1 actor+dest)* | **7** — Run, Mark, Sidestep, Block, Throw, StandUp, Decline | **4\*\*** — Cut Off, Slip Away, Momentum, All-In | masks + escape |
| **H2 Claim** | **15** | challenge type 15 | **1** — ClaimChallenge | **0** | type axis; slot at resolve |
| **H3 Replace** | **0** | *(reuses H2 type)* | **1** — ReplaceChallenge | **0** | same tower as H2 |
| **H4 Keep/reroll** | **2** | keep \| reroll | **2** — Reroll, Decline | **0** | — |
| **H5 Do-Over/decline** | **2** | adjust \| decline | **2** — DoOver, Decline | **1** — Do-Over | — |
| **H6 Face order** | **6** | 3! perms | **1** — FaceOrder | **0** | — |
| **H7 Play bonus/decline** | **13** | 12 leftover types + decline | **2** — PlayBonus, Decline | **12** leftover Play* only | — |
| **H8 Ball Guard** | **0** | *(reuses H1 actor+dest)* | **1** — PlaceLooseBall | **0** | — |
| **Assigned total** | **215** | | | | vs live `Discrete(1024)` |

Catalog sizes for context: `AtomicAction` enum = **18**; full `BonusPlay` = **20**; leftover H7 subset = **12** (not the full 20).

\* **H1 geometry twins:** open-RPA can offer a plain row and a parallel row for the same actor/dest/verb with `requiredBonusCard` set (Sprint / Weave / Press / Ice Cold / Hail Mary). Same atom; bonus is row annotation (sidecar today) — the collisions that pick-one must cover. Not a separate atom.

\*\* **H1e grant tags:** geometry rows spend that card on take (`requiredBonusCard`); escape is Decline. Same pattern as twins (bonus on the row), different menu (grant/interrupt, not open RPA).

**Nose (not decided):** if per-head atom counts and bonus-type counts stay this small, we could put **atom** and/or **bonus type** on the move spec as free axes (instead of sidecar + pick-one) — especially H1’s 10 atoms / 5\* bonus types. That grows head size; trade off vs today’s “dest only + read sidecar.” Revisit when implementing H1.

**H1 / TT actor (decide before implement):** Wire + pack already key one-shot `throwTeammate` on the **thrown** teammate (`playerId` / FACTOR_ACTOR). Action budget still uses **`throwerId`**. H1’s actor axis must pick one story: mask/resolve as **thrown** (aligns with pack; TT rarely shares `(actor, dest)` with the thrower’s run/mark) **or** as **thrower** (matches who spends the action; restores TT↔run/mark collision groups). Prefer thrown unless pick-one / coach UX needs thrower.

**Not settled yet:** route-vs-pending only (optional) — see [`HEADS.md` Not yet assigned](HEADS.md#not-yet-assigned). AI coach menus are otherwise stamped H1–H8 + H1e.

---

## Definitely doing

### Heads (docs landed; implement with multi-head)

| Item | Where | Status |
|------|--------|--------|
| **H1** actor→dest (175), pick-one on collisions; placement B1/B2 on H1 | [`HEADS.md`](HEADS.md) | Sketched — **implement next** with multi-head rewrite |
| **H1e** sibling: geometry + escape; reuses H1 towers; size +2 | [`HEADS.md`](HEADS.md) | Sketched — wire prep **landed**; implement with H1 |
| **H2–H8** specialists incl. leftover Play* + Ball Guard | [`HEADS.md`](HEADS.md) | Sketched — implement with rewrite |

### ActionType / menu

| Status | Work |
|--------|------|
| **Landed (engine / wire)** | `AtomicAction`; Decline unify; reroll no boolean; TT ActionTypes + one-shot; `ThrowTeammate.playerId` = thrown / `throwerId` tally; QR→`throw`; grant→Dance-Step menus — [`action-type-menu.md`](action-type-menu.md) |
| **Heads leftover** | H1 TT-actor + pick-one → Progress table / [`HEADS.md`](HEADS.md) |
| **Human / GUI leftover** | Offer cue + stop kind-sniff; cancel-TT once undo — [`action-type-menu.md` § Human / GUI](action-type-menu.md#human--gui-not-heads) (not head work) |

### Multi-head rewrite (after / with the above)

| Item | Notes |
|------|--------|
| Implement H1 / H1e masks + resolve | Primary remaining product work for settled heads |
| Delete join-score / Discrete-1024 path | [Addendum](#addendum-branch-salvage--delete-after-this-lands) |

---

## Later / open (not committed)

Menu / ActionType park: [`action-type-menu.md` § Later](action-type-menu.md#later--open-not-committed). Human/GUI (cue, cancel-TT): [`action-type-menu.md` § Human / GUI](action-type-menu.md#human--gui-not-heads).

| Item | Why parked |
|------|------------|
| Route head vs pending/phase | May be redundant |

---

## Critical identity caveats

- **Dest is always the board key** — never full path. Engine `LegalAction` may carry a path; heads choose dest and resolve to a legal row.
- Card windows use **card type**, never hand slot; challenge wire slot is not the natural decision.
- Atomic **decline** unifies skip / declineBonus / former continueBlock+keep — live wire is `skip` / `declineBonus` with `ActionType.DECLINE` ([`action-type-menu.md`](action-type-menu.md)).
- Shape inventories describe the **whole menu** (e.g. geometry dests + don’t together).

---

## Per-move metadata (without growing head width)

H1 / H1e choose **where / whether** (`actor` → `dest` [→ escape]). A lot of what the coach “sees” on a legal row is not another free choice axis — it’s **annotation** on that row: spends Sprint, picks up the ball, may claim a challenge, throw check band, block dice count, …

**Do not** turn those into extra Discrete heads by default (e.g. a “bonus play” head of width ~20). That multiplies logits and invites the policy to *emit* card identity instead of *reading* it. Prefer **reference tables on the obs** that stay aligned with the live legal set.

### Preferred shape

| Piece | Role |
|-------|------|
| **Head axes** | Only free decisions: actor, dest, escape, later disambig / specialists |
| **Legal-row (or legal-id) sidecar** | Dense / small categorical features **per live legal row**, same order (or keyed by `legalActionId`) as resolve uses |
| **Board / hand / tableau / heldCheck obs** | Facts already true of the world — don’t duplicate blindly; row meta carries what the **choice** implies. Each head lists **Obs deps** in [`HEADS.md`](HEADS.md) (e.g. H4/H5 need held dice kind + values; not a free “roll type” axis) |

Examples that belong on the **sidecar**, not as new head width:

- `requiredBonusCard` / attached bonus (geometry twin or grant spend)
- `ballEncounter` / pickup vs bounce (beyond “dest has ball”)
- Potential challenge claims / certainty
- Throw check needed / success chance; block dice count

**Not sidecar / not policy input:** `softMaskLegal` — **train-only** sampling tilt (look-at exposure). Remap onto whatever samples the active head; never a feature the net reads to decide, and still ≠ reward.

The net can **attend or gather** row meta for the masked `(actor, dest[, …])` candidates (or for the resolved row at train time). Head size stays ~177 until we deliberately add a disambig / specialist.

### When metadata is not enough

If two live rows share `(actor, dest)` but differ only by annotation (Weave vs Sprint Run; bare Mark vs Mark+Press), pick-one / a later **disambig** head is the product fix — the sidecar still feeds that head so it isn’t guessing from board alone. See [`HEADS.md`](HEADS.md) H1 collisions.

### Relation to older packs / backlog

Today’s join-score **legal-row int matrix** already packs several of these columns ([`ACTION_SAMPLING.md`](../ACTION_SAMPLING.md)). Multi-head rewrite should **keep the idea** (per-move facts next to the menu) while dropping row-index-as-action. Prefer typed / named fields at the harness boundary ([AI2.32](../BACKLOG.md#ai232--reinvestigate-kotlinpython-legal-row-pack)); board-only affordance stuffing stays an [AI2.8](../BACKLOG.md#ai28--evaluate-obs-enrichment-vs-truncated-legals) evaluation, not a substitute for row meta.

**Open design knobs (not decided):** pad-N table vs sparse id→feature map; whether value sees all rows or only the chosen one; how ONNX seats bind the same sidecar without reintroducing join-score.

---

## Addendum: Branch salvage — delete after this lands

Purpose of `ai/legal-row-policy` (and join-score work on it) once multi-head is live: **remove the legal-row join-score experiment**, not preserve it. Keep only reusable trunk/ops that still serve the new contract.

### Delete (product path)

- `LegalRowActorCriticPolicy` join-score forward / evaluate / predict (`Discrete(1024)` row index scoring) in `gridiron_ai/model/legal_row_policy.py`.
- `MoveBoardCrossAttention` and any stash of full pitch map **solely** for row×board join (value GAP trunk may stay if still used).
- Flatten-join remnants if any still referenced.
- Gym / env wiring that treats the action as a **legal-row index** into a padded menu.
- ONNX export of per-row logits (`model/export_onnx.py` join-score graph).
- Tests / debug tools that exist only to assert join-score / cross-attn / row-rank behavior.
- Docs that present join-score / cross-attn as the live sampling contract — rewrite `ACTION_SAMPLING.md` / `PPO_STRATEGY.md` / `.cursor/rules/spatial-legal-join.mdc` (or retire the spatial-join rule if the join is gone).

### Likely delete or heavily rewrite

- 15-int packed **row** as the policy’s unit of choice. Replace with per-head masks / resolve from harness `LegalAction` (or a thinner pack). Exact cut line after head grouping.
- `challengeSlot` as a model-facing factor (replace with challenge **type** on the specialist head).

### Keep

- Conv pitch feature trunk and schema-25 board / non-pitch obs.
- Soft-mask ≠ reward semantics and server `softMaskLegal` flags (remap onto **train sampling** for the active head — not onto policy features).
- Train ops: wipe paths, `--from-scratch` skip-probe, curriculum / phases, scenario metadata ownership.
- `model` / `debug` / `train` package split; Kotlin legality generators and `LegalAction` wire.
- Non-join-score landings (roster actor index, soft-mask strength as a **train** sampling attr, …) — re-home rather than delete blindly.

### Do not salvage into the new design

- Independent MultiDiscrete remask / sequential factor heads from schema ≤15.
- Treating fail soft-masks as rewards.
