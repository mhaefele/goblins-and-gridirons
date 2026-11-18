# Multi-head action sampling — plan

## Goals

### The big goal

**At decision time the model picks from one maskable set of complete moves** — same shape
as a familiar Discrete + hard mask (“which of these legal moves?”), not a multi-step
factor process (sample actor, then dest, then kind, …).

Hope: put the net back in an environment it already handles (one masked catalog → one
index) so we stop paying the fuzziness we saw whenever choosing a move was a *pipeline*
of heads. Schema ≤15 factor MultiDiscrete and overnight’s shared additive `nvec` both
failed that test — they made the model assemble a move instead of select one.

“Heads” in this directory are **which catalog is live for this menu** (H1 vs H7 vs …),
not “run several heads in sequence to build one action.” Within a step: **one set →
mask → pick.**

### Supporting goals (how we get a tractable set)

1. **Shrink what counts as a move** — mostly drop KIND from the primary choice; kill
   **challenge slot** as a model-facing parameter (use challenge **type**).
2. **Size each catalog as a cross product** of that menu’s free axes (H1 = actor × dest =
   **1650**), then mask to legal — inventory exists so those products stay reasonable.
   See [`HEADS.md` scoreboard](HEADS.md#size-scoreboard-running).
3. **Disjoint menus get their own catalogs** (play-or-decline, keep/reroll, face order, …)
   — they never share H1’s move space. Route or swap to the live head; do not concat every
   specialist into one forever-`nvec`.
4. **Board key is always dest**, never full path. Engine owns legality; policy resolves to
   a unique `legalActionId`.
5. **Follow-up / disambig only when needed** — if the picked complete move still collides
   (bonus twin, …), pick-one or a later specialist — not a default multi-step decode.

### Working shape (C)

| Live menu | Catalog (product) | Size |
|-----------|-------------------|-----:|
| Open RPA / placement (H1) | actor × dest | **1650** |
| Geometry or escape (H1e) | actor × dest × escape | **3300** |
| Claim / replace (H2 / H3) | challenge type | **15** |
| Keep/reroll / Do-Over (H4 / H5) | binary | **2** |
| Face order (H6) | 3! perms | **6** |
| Play bonus or decline (H7) | 12 types + decline | **13** |
| Ball Guard (H8) | bounce dests | **~8** |

**Every deviation / leftover / join-era hangover to revisit:** [`BACKLOG.md`](BACKLOG.md)
(master checklist — do not leave smells only in `# DEVIATION` comments).

**Keep through the rewrite:** Conv pitch trunk, schema-25 board obs, soft-mask ≠ reward, train ops, `model` / `debug` / `train` layout.

**Rewrite with the heads (not preserved as-is):** AI legal-row pack, Discrete-1024 join-score, ONNX export shape — see [Addendum](#addendum-branch-salvage--delete-after-this-lands).

## Docs (this directory)

| Doc | Organizes by |
|-----|----------------|
| **[`BACKLOG.md`](BACKLOG.md)** | **Single open queue** for schema-26 / multi-head — P0 smells, TODOs, overnight inventory |
| This file | Product direction + progress + [per-move metadata](#per-move-metadata-without-growing-head-width) + delete addendum |
| [`HEADS.md`](HEADS.md) | Head catalog + natural size scoreboard |
| [`action-type-menu.md`](action-type-menu.md) | **ActionType / menu** landed vs leftover todos |
| [`atomic-actions.md`](atomic-actions.md) | Atomic application vs wire kind |
| [`inventory-by-pending.md`](inventory-by-pending.md) | Asks by workflow / pending / stage |
| [`inventory-by-shape.md`](inventory-by-shape.md) | Asks by menu shape |

Engine / wire checklists: [`ai/BACKLOG.md`](../BACKLOG.md) AI2.33–35; heads vs human/GUI split in [`action-type-menu.md`](action-type-menu.md).

---

## Progress (settled heads)

Settled head families — **schema 26 typed path landed** (Kotlin `AiPolicyHead` +
resolve keys on `legalRows`). Join-score Discrete(1024) / packed `legalMoves` deleted.
**Gym action space is wrong** (shared concat `nvec`) — open queue:
[`BACKLOG.md`](BACKLOG.md).

**Atoms** = distinct [`AtomicAction`](../../backend/src/main/kotlin/com/mhaefele/gridiron/shared/AtomicAction.kt) values that can appear on that head’s live menus (policy-facing verbs — [`atomic-actions.md`](atomic-actions.md)). **Bonus types** = distinct `BonusPlay` that can tag / be played on those menus (sidecar today; candidate free axis if we widen the move spec). **Size** = **cross product** of that head’s free axes ([HEADS scoreboard](HEADS.md#size-scoreboard-running)) — complete-move catalog width before mask. **Not** additive `10+165=175` MultiDiscrete margins (overnight mistake).

| Head | Axes (product) | Size | Atoms | Bonus types | Still open |
|------|----------------|-----:|------:|------------:|------------|
| **H1** | actor **10** × dest **165** | **1650** | **10** — Run, Mark, Sidestep, Throw, ThrowTeammateSelect, ThrowTeammate, Block, Foul, StandUp, Reserves | **5\*** — Sprint, Weave, Press, Ice Cold, Hail Mary | per-head Discrete(1650); **TT actor**; pick-one; disambig later |
| **H1e** | actor **10** × dest **165** × escape **2** | **3300** | **7** — Run, Mark, Sidestep, Block, Throw, StandUp, Decline | **4\*\*** — Cut Off, Slip Away, Momentum, All-In | mask kills escape×geometry nonsense |
| **H2 Claim** | challenge type **15** | **15** | **1** — ClaimChallenge | **0** | type axis; slot at resolve |
| **H3 Replace** | challenge type **15** | **15** | **1** — ReplaceChallenge | **0** | same type width as H2; own menu |
| **H4 Keep/reroll** | keep \| reroll **2** | **2** | **2** — Reroll, Decline | **0** | co-list vs H5 — see BACKLOG P0 |
| **H5 Do-Over/decline** | adjust \| decline **2** | **2** | **2** — DoOver, Decline | **1** — Do-Over | co-list vs H4 |
| **H6 Face order** | perm **6** (3!) | **6** | **1** — FaceOrder | **0** | — |
| **H7 Play bonus/decline** | 12 leftover types + decline | **13** | **2** — PlayBonus, Decline | **12** leftover Play* only | already a flat choice set |
| **H8 Ball Guard** | bounce dests **~8** | **~8** | **1** — PlaceLooseBall | **0** | not 10×165; see BACKLOG P0 |
| **Sum of per-head products** | | **~5011** | | | Informative only — menus never co-load all heads |

Catalog sizes for context: `AtomicAction` enum = **18**; full `BonusPlay` = **20**; leftover H7 subset = **12** (not the full 20).

\* **H1 geometry twins:** open-RPA can offer a plain row and a parallel row for the same actor/dest/verb with `requiredBonusCard` set (Sprint / Weave / Press / Ice Cold / Hail Mary). Same atom; bonus is row annotation (sidecar today) — the collisions that pick-one must cover. Not a separate atom.

\*\* **H1e grant tags:** geometry rows spend that card on take (`requiredBonusCard`); escape is Decline. Same pattern as twins (bonus on the row), different menu (grant/interrupt, not open RPA).

**Nose (not decided):** if per-head atom counts and bonus-type counts stay this small, we could put **atom** and/or **bonus type** on the move spec as free axes (instead of sidecar + pick-one) — especially H1’s 10 atoms / 5\* bonus types. That grows the product (e.g. ×10 atoms); trade off vs today’s “actor×dest + read sidecar.” Revisit when implementing H1.

**H1 / TT actor (decide before implement):** Wire + pack already key one-shot `throwTeammate` on the **thrown** teammate (`playerId` / FACTOR_ACTOR). Action budget still uses **`throwerId`**. H1’s actor axis must pick one story: mask/resolve as **thrown** (aligns with pack; TT rarely shares `(actor, dest)` with the thrower’s run/mark) **or** as **thrower** (matches who spends the action; restores TT↔run/mark collision groups). Prefer thrown unless pick-one / coach UX needs thrower.

**Not settled yet:** route-vs-pending only (optional) — see [`HEADS.md` Not yet assigned](HEADS.md#not-yet-assigned). AI coach menus are otherwise stamped H1–H8 + H1e.

---

## Definitely doing

### Heads (docs landed; implement with multi-head)

| Item | Where | Status |
|------|--------|--------|
| **H1** actor×dest (**1650**), pick-one on collisions; placement B1/B2 on H1 | [`HEADS.md`](HEADS.md) | Sketched — **implement next** with multi-head rewrite |
| **H1e** sibling: actor×dest×escape (**3300**); sibling menu, not open RPA | [`HEADS.md`](HEADS.md) | Sketched — wire prep **landed**; implement with H1 |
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
| Typed Kotlin keys + assigner | **Landed** (schema 26) |
| Delete join-score / Discrete-1024 path | **Landed** — [Addendum](#addendum-branch-salvage--delete-after-this-lands) |
| Per-head complete-move spaces (cross product / Discrete) | **Open** — [`BACKLOG.md`](BACKLOG.md) P0 |
| Soft-mask / pick-one / sidecars / ONNX / BC | **Open** — [`BACKLOG.md`](BACKLOG.md) checklist |

---

## Later / open (not committed)

Menu / ActionType park: [`action-type-menu.md` § Later](action-type-menu.md#later--open-not-committed). Human/GUI (cue, cancel-TT): [`action-type-menu.md` § Human / GUI](action-type-menu.md#human--gui-not-heads).

| Item | Why parked |
|------|------------|
| Route head vs pending/phase | May be redundant — also on [`BACKLOG.md`](BACKLOG.md) |

**All schema-26 open work** (P0 smells, TODOs, overnight inventory): **[`BACKLOG.md`](BACKLOG.md)**.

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

The net can **attend or gather** row meta for the masked complete-move candidates (or for the resolved row at train time). H1 product stays **1650** until we deliberately add a disambig / specialist axis (which multiplies the product).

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
