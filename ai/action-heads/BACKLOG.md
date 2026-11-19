# Catalog / schema-26 open work

**Only file left under `action-heads/`.** Live policy narrative →
[`PPO_STRATEGY.md`](../PPO_STRATEGY.md). Catalog bands / sizes → Kotlin
[`AiPolicyHead`](../../backend/src/main/kotlin/com/mhaefele/gridiron/api/ai/dto/AiPolicyHead.kt) +
[`AiPolicyHeadAxes`](../../backend/src/main/kotlin/com/mhaefele/gridiron/api/ai/dto/AiPolicyHeadAxes.kt).
Pending→head draft →
[`AiPolicyHeadPendingMap`](../../backend/src/main/kotlin/com/mhaefele/gridiron/api/ai/mapping/AiPolicyHeadPendingMap.kt)
(not wired). Pick-one →
[`AiCatalogPickOne`](../../backend/src/main/kotlin/com/mhaefele/gridiron/api/ai/mapping/AiCatalogPickOne.kt).

Broader AI tickets → [`ai/BACKLOG.md`](../BACKLOG.md). Model upgrade candidates +
overnight measurement → [`PPO_STRATEGY.md` § Next model upgrades](../PPO_STRATEGY.md#next-model-upgrades).

---

## Must revisit

### Action space / routing

- [ ] Assigner priority / full pending→head map for H1e–H8 (R11). Draft:
      `AiPolicyHeadPendingMap` (not wired; H1 set shared with assigner).
- [ ] H7 leftover list stays Kotlin-only (no Python catalog mirror).
- [ ] `ATOMIC_ACTION_COUNT` / other enum-size mirrors — audit vs no-mirrored-enums rule.
- Multi-head per-family spaces / towers → [Deferred](#deferred).

### Resolve / collisions

- [ ] Optional: re-run actor×dest collision dumps after TT lock (tooling deleted with
      join-era factor dumps — rewrite against schema-26 `ExpertStepRecord` if needed).
- Disambig / widen atom|bonus → only if pick-one ~2.6% floor hurts ([S4](#s4-settled)).

### Policy / features

- Empty `net_arch` → [Deferred D0](#d0-empty-net_arch).
- Gather spatial bind → [Deferred D0b](#d0b-gather-spatial-bind) (landed; revisit).
- [ ] Rename package/docs “multi-head” → “catalog” where it still misleads
      (`MultiHeadActorCriticPolicy`, comments).
- [ ] SB3 pickles entire obs `Dict` into zips — don’t widen Boxes for train knobs.
- [ ] Legal menu not in gym Dict — revisit when catalog-aligned sidecar needs a buffer.

### Sidecars / ONNX / expert / BC

Sidecar track **shelved** until a named design (see PPO § Next model upgrades). Gym
product stays pick-one; atom/bonus off Discrete unless reopen S4.

- [ ] Re-export expert JSONL under live schema (ops — old npz unusable).
- [ ] Schema **26** ONNX export + Kotlin seat — later (not blocking train/BC).
- [ ] Then SCHEMA15_DELETE entire `schema15/` package + factory arms.
- [ ] Rewrite `export_onnx.py` with schema-26 catalog seat.
- [ ] Invalidation: join-era zips / 16–25 ONNX must not silently load as 26.

### Tests / docs

- [ ] Replace deleted join-only tests with catalog mask/resolve + soft-mask-on-moves
      (partially landed — expand).
- [ ] Expand `test_heads.py` for product / band fixtures.
- [ ] Kotlin assigner / key checks for each head + co-list.
- [ ] Root [`ai/BACKLOG.md`](../BACKLOG.md) AI2.11 / AI2.29 / AI2.32 still join-flavored
      (scrub or close). Soft-mask live contract → [`ACTION_SAMPLING.md`](../ACTION_SAMPLING.md).

### Schema

- Stay on schema **26** until ready-to-test cut (R6). Bump only when you say so.

---

## Deferred

### D0. Empty `net_arch` `{pi:[], vf:[]}`

Keep empty pi/vf (512-d trunk → `action_net` / `value_net`). Do **not** restore stock
`[64,64]`. Reopen → wider pi MLP (e.g. `[256,256]` / `[512]`) only with signals:

| Signal | Looks like |
|--------|------------|
| Capacity starve | Entropy stuck high; openings never concentrate; tiny menus learn, 1870-way mush |
| Value OK, policy mush | Critic tracks return; legal probs near-uniform |

Not a reopen alone: one bad LBR run, soft-mask off, or join-era hypers. Explicit ask.

### D0b. Spatial gather (interim)

Landed: gather CNN @ dest (+ actor) for geometry cells; non-geometry thin path. **Disliked**
— revisit with explicit ask: spatial policy plane, named candidate attn (**not**
`Discrete(MAX_LEGAL)` join). Signals: dest-local blind / gather ablation ≈ full model;
H1 OK but H2–H7 franken; plane spike beats gather.

### D0c. Batch defaults (R1–R11) — revisit later

| Id | Locked | Revisit means |
|----|--------|---------------|
| R1 | `share_features_extractor=True` | Split pi/vf extractors |
| R2 | Empty-menu → hard error | Restore RPA fallback |
| R3 | No disambig head | Tie-break Discrete |
| R4 | H1e illegal cells OK under mask | Shrink product |
| R5 | H4≠H5 binary keep | Unify 0=keep vs 0=DoOver |
| R6 | Schema 26 | Bump when ready |
| R7 | Python `GYM_CATALOG_N` literal | Server metadata owns Discrete(n) |
| R8 | Soft-mask obs stash | Obs-aware logit hook |
| R9 | Join-era ent/lr for first overnight | Re-baseline hypers |
| R10 | Atom/bonus off Discrete | S4 widen |
| R11 | Ignore route-vs-pending | Wire PendingMap |

### Multi-head policy (architecture)

**Not** deleting menu families H1–H8. Parked: true per-family `Discrete(n)` swap +
separate neural towers. One `Discrete(1870)` + mask already works. Reopen only if eval
shows Linear+mask isolation fails — explicit ask.

---

## Settled (could reopen)

### S1. Partitioned bands — `Discrete(1870)`

Canonical: `AiPolicyHeadAxes`. Geometry `[0,1650)`, escape `1650`, H2/H3 `+15` each,
H4 `+3`, H5 `+2`, H6 `+6`, H7 `+13`, H8 `+165` → **1870**.

### S4 / S4b. Actor×dest + pick-one; atom/bonus off Discrete

Kotlin `AiCatalogPickOne` collapses twins (~2.6% steps). Widen product sizes if reopened:

| Spec | H1 | H1e | Notes |
|------|---:|----:|-------|
| actor×dest (live) | **1650** | — | pick-one / sidecar |
| actor×dest×escape (live H1e takes share geom) | — | **3300** geom+escape product before share | escape is **+1** shared slot live |
| + atom only | **16 500** | **23 100** | Run vs Mark; not Weave vs Sprint |
| + bonus only | **9 900** | **16 500** | twin spends; not bare Run vs Mark |
| + atom + bonus | **99 000** | **115 500** | all twin classes |

Do **not** free-axis full `AtomicAction`(18) or `BonusPlay`(20) — menu-local subsets only.

### S5. H1 vs H1e separate heads, shared geometry

### S3. H8 Ball Guard = dest linear 165 (not direction)

### Accept / keep

- Soft-mask ≠ reward; `passingLegal` = grade
- One HTTP submit per decision
- Dest = board key; challenge axis = type not slot
- Conv pitch trunk; custom FE vs `CombinedExtractor`
- Decline per menu family; H4≠H5; H4 width-3 co-list OK for now

### Human / GUI (not catalog)

[`ai/BACKLOG.md`](../BACKLOG.md) AI2.33–34: explicit offer cue; cancel-TT after undo.
Parked ideas (Extra Effort collapse, legal-actions envelope, DeclareRun split) stay there
— not on this scoreboard.

---

## Related tickets

| Ticket | Relevance |
|--------|-----------|
| [AI2.32](../BACKLOG.md#ai232--reinvestigate-kotlinpython-legal-row-pack) | Sidecar / typed row meta → PPO next upgrades |
| [AI2.8](../BACKLOG.md#ai28--evaluate-obs-enrichment-vs-encoding-legals) | Board affordances |
| [AI2.10](../BACKLOG.md#ai210--legal-move-inputs--obs-dict-shape) | Feeding menu to net |
| [AI2.6](../BACKLOG.md#ai26--onnx-export--kotlin-compute-opponent) | ONNX seat |
| [AI2.20](../BACKLOG.md#ai220--remove-local-sb3-pickle-aliases) | Pickle alias cleanup |
| AI2.33–35 | ActionType / TT / human-GUI |
