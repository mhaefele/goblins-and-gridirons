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

We have settled on **two** head families so far: **H1** (open RPA / placement) and **H1e** (geometry + escape). Neither is implemented in the policy yet — the ActionType/menu work below is **engine + wire prep** so those heads can mask/resolve against an honest live menu.

| Settled head | Handled (engine/wire) | Still open for that head |
|--------------|----------------------|---------------------------|
| **H1** | Live open-RPA kinds already actor→dest; TT ActionTypes + consumer menus (human select→land; non-human one-shot on open RPA); **`ThrowTeammate.playerId` = thrown**, `throwerId` spends / ActionComplete; collision inventory for the four Run/Mark/bonus signatures | Implement H1 masks + resolve; **decide H1 actor for one-shot TT** (thrown vs thrower — see below); pick-one for the four signatures (+ any TT groups after that); learned disambig later |
| **H1e** | `AtomicAction`; shared **Decline**; QR wire = `throw` + Decline (no `quickReleaseThrow` / `continueBlock`); grants Dance-Step (`mark`/`sidestep`/`block` + Decline); reroll spend vs Decline keep | Implement H1e masks + escape axis |

**H1 / TT actor (decide before implement):** Wire + pack already key one-shot `throwTeammate` on the **thrown** teammate (`playerId` / FACTOR_ACTOR). Action budget still uses **`throwerId`**. H1’s actor axis must pick one story: mask/resolve as **thrown** (aligns with pack; TT rarely shares `(actor, dest)` with the thrower’s run/mark) **or** as **thrower** (matches who spends the action; restores TT↔run/mark collision groups). Prefer thrown unless pick-one / coach UX needs thrower.

**Not settled yet** (still “later / open”): Ball Guard, challenge type, keep-reroll / Do-Over / face-order specialists, route-vs-pending.

---

## Definitely doing

### Heads (docs landed; implement with multi-head)

| Item | Where | Status |
|------|--------|--------|
| **H1** actor→dest (175), pick-one on collisions; placement B1/B2 on H1; Ball Guard out | [`HEADS.md`](HEADS.md) | Sketched — **implement next** with multi-head rewrite |
| **H1e** sibling: geometry + escape; reuses H1 towers; size +2 | [`HEADS.md`](HEADS.md) | Sketched — wire prep **landed**; implement with H1 |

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
| **Ball Guard** head | Intentionally not H1 |
| Challenge / keep-reroll / Do-Over / face-order heads | Assign when we get there |
| Route head vs pending/phase | May be redundant |

---

## Critical identity caveats

- **Dest is always the board key** — never full path. Engine `LegalAction` may carry a path; heads choose dest and resolve to a legal row.
- Card windows use **card type**, never hand slot; challenge wire slot is not the natural decision.
- Atomic **decline** unifies skip / declineBonus / former continueBlock+keep — live wire is `skip` / `declineBonus` with `ActionType.DECLINE` ([`action-type-menu.md`](action-type-menu.md)).
- Shape inventories describe the **whole menu** (e.g. geometry dests + don’t together).

---

## Per-move metadata (without growing head width)

H1 / H1e choose **where / whether** (`actor` → `dest` [→ escape]). A lot of what the coach “sees” on a legal row is not another free choice axis — it’s **annotation** on that row: spends Sprint, picks up the ball, may claim a challenge, throw check band, block dice count, soft-mask, …

**Do not** turn those into extra Discrete heads by default (e.g. a “bonus play” head of width ~20). That multiplies logits and invites the policy to *emit* card identity instead of *reading* it. Prefer **reference tables on the obs** that stay aligned with the live legal set.

### Preferred shape

| Piece | Role |
|-------|------|
| **Head axes** | Only free decisions: actor, dest, escape, later disambig / specialists |
| **Legal-row (or legal-id) sidecar** | Dense / small categorical features **per live legal row**, same order (or keyed by `legalActionId`) as resolve uses |
| **Board / hand / tableau obs** | Facts already true of the world (ball cells, hand emb) — don’t duplicate blindly; row meta carries what the **choice** implies |

Examples that belong on the **sidecar**, not as new head width:

- `requiredBonusCard` / attached bonus (geometry twin or grant spend)
- `ballEncounter` / pickup vs bounce (beyond “dest has ball”)
- Potential challenge claims / certainty
- Throw check needed / success chance; block dice count
- Soft-mask bit (exposure — still ≠ reward)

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
- Soft-mask ≠ reward semantics and server `softMaskLegal` flags (remap onto heads).
- Train ops: wipe paths, `--from-scratch` skip-probe, curriculum / phases, scenario metadata ownership.
- `model` / `debug` / `train` package split; Kotlin legality generators and `LegalAction` wire.
- Non-join-score landings (roster actor index, soft-mask strength as a policy attr, …) — re-home rather than delete blindly.

### Do not salvage into the new design

- Independent MultiDiscrete remask / sequential factor heads from schema ≤15.
- Treating fail soft-masks as rewards.
