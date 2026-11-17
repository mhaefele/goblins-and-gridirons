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
| [`HEADS.md`](HEADS.md) | Head catalog + **running size scoreboard** + per-head TODOs |
| [`atomic-actions.md`](atomic-actions.md) | Atomic application vs wire kind; collapsible bonus grants; `continueBlock` |
| [`inventory-by-pending.md`](inventory-by-pending.md) | Workflow / pending / stage — every independent coach ask, wide, no merges |
| [`inventory-by-shape.md`](inventory-by-shape.md) | Shared **choice shape** (play-or-decline, geometry-or-skip, change-roll-or-decline, …) |

Pending inventory = what exists. Shape inventory = grouping candidates. Heads = assigned contracts + sizes.

## Design implications (still open)

1. **Route vs phase:** pending/stage already partitions menus. A learned route head may be redundant if obs/phase (or richer pending cue) tells which family is live — decide after grouping.
2. **Primary coverage:** open RPA is the main actor→dest win. Dest-only menus may reuse a dest head with actor sugar, or stay separate.
3. **Challenge:** specialist outputs condition/type; resolve to `slotIndex` via `activeSlots`.
4. **Soft-mask:** still exposure ≠ grade; map preferred legals into whichever heads are active after the rewrite.

## Work sequence

1. **Accept inventories** — flag missing menus / wrong splits / wrong shape buckets.
2. **Measure** — on open RPA: rates of `(actor,dest)` → multiple kinds / bonus twins (dest is the key; path is resolve detail).
3. **Group** — which wide subgroups share a head vs stay specialists (apply provisional C).
4. **Implement** — masks, resolve, conditioned heads, gym/ONNX/schema as needed.
5. **Delete** — join-score / row-score path per addendum (same change set once the new path works).

## Critical identity caveats

- **Dest is always the board key** — never full path. Engine `LegalAction` may carry a path; heads choose dest and resolve to a legal row.
- Card windows use **card type**, never hand slot; challenge wire slot is not the natural decision.
- `Skip` (player-scoped) ≠ `DeclineBonus` (coach-level).
- Shape inventories describe the **whole menu** (e.g. landing dests + cancel together).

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
