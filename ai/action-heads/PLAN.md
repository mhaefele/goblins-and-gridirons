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
| This file | Product direction + heads / multi-head **committed vs later** |
| [`action-type-menu.md`](action-type-menu.md) | **ActionType / menu** definitely doing + later (AtomicAction, Decline, TT, grants) |
| [`HEADS.md`](HEADS.md) | Head catalog + size scoreboard |
| [`atomic-actions.md`](atomic-actions.md) | Atomic application vs wire kind |
| [`inventory-by-pending.md`](inventory-by-pending.md) | Asks by workflow / pending / stage |
| [`inventory-by-shape.md`](inventory-by-shape.md) | Asks by menu shape |

Engine checklists: [`ai/BACKLOG.md`](../BACKLOG.md) AI2.33–35 (same work as [`action-type-menu.md`](action-type-menu.md)).

---

## Definitely doing

### Heads (docs landed; implement with multi-head)

| Item | Where |
|------|--------|
| **H1** actor→dest (175), pick-one on collisions; placement B1/B2 on H1; Ball Guard out | [`HEADS.md`](HEADS.md) |
| **H1e** sibling: geometry + escape; reuses H1 towers; size +2 | [`HEADS.md`](HEADS.md) |

### ActionType / menu

Full list: [`action-type-menu.md`](action-type-menu.md) — `AtomicAction`, Decline unify, reroll split, TT ActionTypes, QR wire→`throw`, grant→Dance-Step + GUI facade. Todos only: cancel TT (AI2.34), GUI offer cue (AI2.33), consumer menus (AI2.35). TT `(actor, dest)` collisions → [`HEADS.md`](HEADS.md).

### Multi-head rewrite (after / with the above)

| Item | Notes |
|------|--------|
| Implement H1 / H1e masks + resolve | |
| Delete join-score / Discrete-1024 path | [Addendum](#addendum-branch-salvage--delete-after-this-lands) |

---

## Later / open (not committed)

Menu / ActionType park: [`action-type-menu.md` § Later](action-type-menu.md#later--open-not-committed).

| Item | Why parked |
|------|------------|
| **Ball Guard** head | Intentionally not H1 |
| Challenge / keep-reroll / Do-Over / face-order heads | Assign when we get there |
| Route head vs pending/phase | May be redundant |

---

## Critical identity caveats

- **Dest is always the board key** — never full path. Engine `LegalAction` may carry a path; heads choose dest and resolve to a legal row.
- Card windows use **card type**, never hand slot; challenge wire slot is not the natural decision.
- Atomic **decline** unifies skip / declineBonus / continueBlock ([`action-type-menu.md`](action-type-menu.md)); wire may still differ until that lands.
- Shape inventories describe the **whole menu** (e.g. geometry dests + don’t together).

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
