# Goblins & Gridirons Engine — Implementation Backlog

Open work only. Completed phases, polish, and closed items live in [archive/BACKLOG-done.md](archive/BACKLOG-done.md) (Phases 0–15, UX/GFX, RF.1–RF.6, BG.1, PA.* / PA.C / PA.F / D2, PM.0–PM.6, D1.A–H / D1.C-fix, D3, AI1 incl. AI1.6, FF.*, Task 7.12, TD.1–8 / TD.10, SP.1–SP.6 single-pending FSM, 2026-08 pending-queue / bonus / shake-loose). [FF.8](archive/BACKLOG-done.md#ff8--pitch--join-chrome-punch-up-wont-do) / [F.5](archive/BACKLOG-done.md#f5--openmarked-on-piece-snapshot-and-events-wont-do) / [F.8](archive/BACKLOG-done.md#f8--gui-openmarked-rings-wont-do) / [TD.9](archive/BACKLOG-done.md#td9--event-driven-turn-and-progress-updates-wont-do) won't do. D1 decision log: [archive/D1-open-questions.md](archive/D1-open-questions.md).

**Architecture:** [System](ARCHITECTURE.md) · [Backend](backend/ARCHITECTURE.md) · [Frontend](frontend/ARCHITECTURE.md)

**Rules:** [`reference/rulebook-digest.md`](reference/rulebook-digest.md) (agent-readable). Cards: [`reference/cards.md`](reference/cards.md).

**Engine module:** Kotlin/Spring sources and `pom.xml` live under [`backend/`](backend/). Run `mvn` from `backend/`.

---

## How to use this backlog

- Check off tasks as completed: `- [x]` — then move them to [archive/BACKLOG-done.md](archive/BACKLOG-done.md).
- **Status:** Open work below: [Quick TODO](#quick-todo), remnant [Task 7.0](#task-70--test-fixture-builders) / [7.13](#task-713--better-api--domain-test-style), [Future items](#future-items-base-game-later) (F.6 / F.9), [parking lot](#parking-lot-unlikely-soon), deferred [D4](#deferred--phase-d4-optional-rules) / [AI2](#deferred--phase-ai2-trainable-model) ([`ai/BACKLOG.md`](ai/BACKLOG.md)).
- **Frontend** consumes the done backend contract; never re-implements rules. See [frontend architecture](frontend/ARCHITECTURE.md).
- Tasks marked **DEFERRED** are out of scope for the base playable game.
- **Future items** are still base-game rules/UX, but blocked on wire or product decisions we do not have yet.
- **Rules source of truth for fidelity:** [`reference/rulebook-digest.md`](reference/rulebook-digest.md). Card text still wins when encoded. Card and team text lives in the Kotlin catalogs ([`reference/cards.md`](reference/cards.md) mirrors them).
- **When the user asks what's next:** prefer the [Quick TODO](#quick-todo), a [Future item](#future-items-base-game-later), [Task 7.13](#task-713--better-api--domain-test-style), or [D4](#deferred--phase-d4-optional-rules) / [AI2](#deferred--phase-ai2-trainable-model) ([`ai/BACKLOG.md`](ai/BACKLOG.md)) — not re-litigate archived phases.

### Task template

| Field | Meaning |
|-------|---------|
| **Goal** | What to implement |
| **Depends on** | Prerequisite task IDs |
| **Files** | Primary files to create/modify |
| **Acceptance** | Testable done criteria |
| **Rulebook** | PDF page/section |

---

## Quick TODO

Scratch list — not phased work. Prefer these when picking up engine cleanup.
Checked Quick TODO rows and SP.1–SP.6 (single nullable pending) shipped — see [archive/BACKLOG-done.md](archive/BACKLOG-done.md#sp--single-nullable-pending-decision-fsm-2026-11). MatchBuilder step-inference remnant stays under [7.13](#task-713--better-api--domain-test-style).

- [ ] **First-class player identity (team + roster index), not a string `PlayerId`.** Setup already encodes `h3`/`a0` as roster order ([`MatchSetup`](backend/src/main/kotlin/com/mhaefele/gridiron/game/MatchSetup.kt)); MatchState JSON reinflates profiles via that convention ([`BoardPlayersPersistence`](backend/src/main/kotlin/com/mhaefele/gridiron/model/jackson/BoardPlayersPersistence.kt)). Lock it in the type: e.g. `PlayerId(team, rosterIndex)` (wire still printable) so catalog lookup / persistence cannot drift from opaque strings. Wide churn (maps, legal ids, events, GUI).
- [ ] **LegalAction Jackson `kind` from the object (`EXISTING_PROPERTY` / `@JsonTypeId`).** Today [`LegalAction`](backend/src/main/kotlin/com/mhaefele/gridiron/api/dto/response/LegalAction.kt) uses `@JsonTypeInfo(As.PROPERTY)` + `@JsonSubTypes` names — Jackson invents `"kind"` from annotations; the Kotlin type only exposes `actionType` (which collapses some wire kinds). Prefer each variant owning its kind (e.g. `val kind` / getter) with `As.EXISTING_PROPERTY` or `@JsonTypeId` so the object is the source of truth and stays aligned with [`AiLegalKind`](backend/src/main/kotlin/com/mhaefele/gridiron/api/ai/dto/AiLegalKind.kt) wire names. Keep GUI JSON compatible.
- [ ] **Split `AiObsLayout` board vs legal-row.** One file owns board/obs scalars *and* legal-row factor widths/indexes. Prefer two files (board/obs layout + legal-row pack layout) with shared pitch/roster constants in a small common place; mirror in `ai/gridiron_ai/constants.py` if needed. See [AI2.32](ai/BACKLOG.md#ai232--reinvestigate-kotlinpython-legal-row-pack).
- [ ] **Foul outcome odds on the legal action.** One Block die → Foul result map (Got Them / Spotted / Slipped / Take That). Encode face or grouped-result probabilities on `Foul` legal actions for GUI + AI + model; no client-side face-table reimplementation once present.
- [ ] **Submit-by-id: targeted legal-move resolve (no full regen).** When applying a `LegalActionId` (GUI or AI harness reusing `POST .../legal-actions/submit`), avoid regenerating the entire legal set just to find the match. Use id tokens / action kind + coordinates (and current world/pending) to generate or validate **only the candidate** (or a narrow filter). Same fidelity as today’s “must be in the legal set”; cheaper when the client already holds the key from the last legal listing. Relevant to AI trainer flat-factor / id sidecar — see [`ai/BACKLOG.md`](ai/BACKLOG.md) (legal moves / submit).
- [ ] **Review `ChallengeClaimDrillStatusTest` — suspicious unit-test stopgap.** Replaced a fixed-dice integration test for claim `succeedsOnAttempt` grading when scenario tests moved to live dice. Decide: restore an API-level assertion without queuing dice, or delete if `drillStatus` is trivial. [`ChallengeClaimDrillStatusTest.kt`](backend/src/test/kotlin/com/mhaefele/gridiron/api/ai/training/claim/ChallengeClaimDrillStatusTest.kt)
- [ ] **Frontend `npm run typecheck` is red (~376 errors).** Mostly TS2345 / TS18048 (possibly-undefined) because springdoc emits no `required`, so every generated field is optional. Fix at the source (mark required in OpenAPI) rather than `!` at call sites; worst files `state/presentEvents.ts`, `state/store.ts`, `state/applyEvent.ts`.

---

## Remaining rules coverage (gap map)

> Rules still not done vs what’s already shipped. Prefer linking existing IDs. Source: [`reference/rulebook-digest.md`](reference/rulebook-digest.md).

### Base game — still open

| Gap | Tracked as | Notes |
|-----|------------|--------|
| Dim inactive / action reasons | [F.6](#f6--per-player-action-constraints-on-the-wire-open)–[F.9](#f9--gui-dim-inactive-players-with-reasons) | Presentation / affordance |

### Deferred product rules

| Rules area | Tracked as | Rulebook |
|------------|------------|----------|
| Random Events, rookie setup card | [D4.1](#deferred--phase-d4-optional-rules)–[D4.3](#deferred--phase-d4-optional-rules) | [`cards.md`](reference/cards.md) (events); rest not yet in digest |
| Special balls | [D4.4](#deferred--phase-d4-optional-rules) | not yet in digest |
| Arena D8 regional rules | [D4.5](#deferred--phase-d4-optional-rules) | not yet in digest |

### Intentionally out of engine scope (presentation / physical)

- Printed score-track coins at +10/+20/+30 — optional UI; integer score is enough ([D1.C.2](archive/BACKLOG-done.md#d1c--scoring--points-victory-2026-07)).
- Component construction / dugout cardboard placement — n/a.
- Exact Bounce Chart art — D8 + clockwise skip is implemented; chart face is pitch art.
- Devoted coach choice / opponent hand-count UI — parked under [Parking lot](#parking-lot-unlikely-soon); decision log [archive/D1-open-questions.md](archive/D1-open-questions.md).

### Already covered

Core play, challenge cards, player abilities, Foul, Throw Team-mate, vs-computer (incl. lookahead), frontend polish/graphics — see [archive](archive/BACKLOG-done.md) and the [coverage matrix](#base-game-rulebook-coverage-matrix) below.

---

## Open remnant — Phase 7

> Most of [Phase 7](archive/BACKLOG-done.md#phase-7-testing) is done (including [7.12](archive/BACKLOG-done.md#task-712--action-unit-test-coverage-gaps)). Remnants: fixture-builder fluency ([7.0](#task-70--test-fixture-builders)) and better API/domain test style ([7.13](#task-713--better-api--domain-test-style)).

### Task 7.0 — Test fixture builders

- [ ] **Goal:** Extend **[GameScenario](backend/src/test/kotlin/com/mhaefele/gridiron/support/GameScenario.kt)** (seed in place) with fluent convention-over-configuration builders — e.g. `.withHomePlayer()`, `.withActionsRemaining(n)`, `.homeRunsToMark()`, optional API-backed `matchViaApi()`. Every test eventually starts from the harness, requesting only as much game as it needs. Builders may call real HTTP when setup is naturally API-reachable. Sensible hardcoded defaults for coordinates and ids when tests do not depend on them.
- [ ] **Depends on:** 5.3
- [ ] **Files:** `backend/src/test/kotlin/.../support/GameScenario.kt` (extend), `MatchFixtures.kt`, `MatchScenario.kt` (API-backed fluent wrapper)
- [ ] **Acceptance:** Domain test can build a marked-player scenario in ≤3 meaningful overrides; API test can read like English via fluent scenario helper; mid-game state via repository or API as appropriate; no production setup endpoints added.
- [ ] **Rulebook:** n/a
- [ ] **Note:** **Partial** — `GameScenario`, `BoardScenario`, `TurnContextScenario`, and `matchState()` / [MatchFixtures.kt](backend/src/test/kotlin/com/mhaefele/gridiron/support/MatchFixtures.kt) are in place; fluent mid-game chains and `matchViaApi()` still open. Pairs with [7.13](#task-713--better-api--domain-test-style).

### Task 7.13 — Better API / domain test style

> Incremental quality bar — helpers, negative controls, tiny pitches, and the first migrated suites are [archived](archive/BACKLOG-done.md#task-713--better-api--domain-test-style-partial-ship-2026-08). Remnants only:

- [ ] **Lookup profile by ability / capability:** [TeamCatalogTestHelper](backend/src/test/kotlin/com/mhaefele/gridiron/support/TeamCatalogTestHelper.kt) (`profileWith`, `throwTeammateProfile`, `throwableTeammateOf`) — migrate all tests that hardcode roster names when next touched. See TODO on [TestProfiles](backend/src/test/kotlin/com/mhaefele/gridiron/support/TestProfiles.kt).
- [ ] **Avoid prestaging pending + inferring FSM step:** [MatchBuilder](backend/src/test/kotlin/com/mhaefele/gridiron/support/MatchBuilder.kt) still guesses `step` from seeded `pendingDecision`. Prefer playing into that beat (or an explicit step setter).
- [ ] **Gradual migration:** remaining movement / block / acceptance bodies still use some `filterIsInstance` — convert when next touched.

---

## Future items (base game, later)

> Split-action prompts, ability provenance, Open/Marked rings, and related future items that shipped or won't do are in the [archive](archive/BACKLOG-done.md#completed-future-items-archived).
>
> **GUI that needs new wire** ([F.9](#f9--gui-dim-inactive-players-with-reasons)) stays here with its backend enabler ([F.6](#f6--per-player-action-constraints-on-the-wire-open)).

### F.6 — Per-player action constraints on the wire (open)

- [ ] **Open:** Does the GUI need to know *why* a player has no run (or block, etc.) — e.g. already used that action type this activation (`actionsUsedThisTurn`), turn ended after a tackle (`turnEndedPlayers`), wrong phase/coach — or is “absent from `legal-actions`” enough?
- [ ] **Today:** `GET .../legal-actions` returns only legal choices; `MatchSnapshotDto.gameState` exposes team-level `actionsRemaining`, not per-player action history. Clients cannot distinguish “illegal geometry” from “already ran” without inferring or re-deriving rules locally.
- [ ] **Options (pick when wiring [F.9](#f9--gui-dim-inactive-players-with-reasons)):** per-player flags on `gameState` or `pieces`; a grouped legal-moves payload with exclusion reasons; rely on events (`PlayerTurnEnded`, action bracket) plus local state — only if that stays consistent with snapshot refresh without encoding rules in the client.
- [ ] **Note:** Integration tests should assert observable behavior (legal list, 400 on illegal POST), not `TurnState` internals — see [TurnRulesApiTest](backend/src/test/kotlin/com/mhaefele/gridiron/integration/TurnRulesApiTest.kt).
- [ ] **GUI follow-up:** [F.9](#f9--gui-dim-inactive-players-with-reasons).

### F.9 — GUI: dim inactive players with reasons

- [ ] **Module:** frontend (blocked on backend wire / decision in F.6)
- [ ] **Goal:** Soft-dim or badge players who cannot usefully act this turn and show a **one-line reason on hover** (already used that action type, turn ended after tackle/miss, not active coach, etc.) so absence from `legal-actions` feels fair instead of mysterious.
- [ ] **Depends on:** [F.6](#f6--per-player-action-constraints-on-the-wire-open) (chosen wire shape); pairs with [UX.1](archive/BACKLOG-done.md#ux1--selection-first-action-targeting) eligible-token highlighting.
- [ ] **Files:** `frontend/src/render/Token.tsx`, Play / card hover; store fields folded from snapshot or events per F.6
- [ ] **Acceptance:** During the active coach’s turn, players with no remaining legal actions are visually distinct; hover (or card) explains why when the server exposes a reason; no client-side rule re-implementation beyond displaying server fields / events.
- [ ] **Rulebook:** n/a (affordance for turn restrictions already enforced server-side)

---

## Parking lot (unlikely soon)

> Not on the current path. Revisit only if a real need appears. Engine leftovers from the 2026-08 pending-queue / bonus / shake-loose pass: [archive](archive/BACKLOG-done.md#quick-todo--pending-queue--bonus--shake-loose-2026-08). D1 decision log: [archive/D1-open-questions.md](archive/D1-open-questions.md).

### Engine (parked)

- Interrupt timing vs challenge claims — should interrupts fire **before** challenge card claims? *Product decision; engine currently offers mid-action interrupts before claim, after-own bonuses before claim.*
- **Consolidate turn tracking** between `MatchMutator` and `TurnState` (or pick one home). Feels like arbitrary overlap (`lastCompletedPlayerAction`, claim subject, open action, pending, bracket indexes, etc.). *Do not start until a real pain appears.*
- **Devoted coach choice** — auto-redirect remains; offer a coach pick among adjacent Devoted teammates.
- **Opponent hand-count UI** — show opponent bonus-hand size (not cards) on the GUI.

### P.1 — Backend CORS (if UI and API are different origins)

- [ ] **Module:** backend
- [ ] **Goal:** Allow true cross-origin browser calls when the Vite proxy is not in play — GET/POST on `/api/**`, `text/event-stream` on `/api/matches/*/events`, and the `Last-Event-ID` request header.
- [ ] **Depends on:** a topology that serves the frontend from a different origin than the API (not the local Vite proxy setup).
- [ ] **Files:** `spring/` `WebMvcConfigurer` (or `@CrossOrigin`) with a configurable allowed-origins property (not `*`)
- [ ] **Acceptance:** Preflight returns the expected headers; an API test asserts them; SSE still works with `Last-Event-ID`.
- [ ] **Note:** Skipped for this hobby project — [10.7](archive/BACKLOG-done.md#task-107--vite-dev-proxy) keeps the browser same-origin via the Vite proxy.
- [ ] **Rulebook:** n/a

### P.2 — Sound cues

- [ ] **Module:** frontend
- [ ] **Goal:** Optional short SFX for big beats — e.g. block/tackle thud, whistle or sting on touchdown, light dice tick — muted by default or behind a simple toggle; respect system / reduced-motion preferences where appropriate.
- [ ] **Depends on:** playable UX clarity; not needed for vs-computer.
- [ ] **Acceptance:** Sounds never gate input; toggle persists locally; no sound required to understand the rules or outcomes.
- [ ] **Note:** Parking lot until click-to-click play feels clear — visual feedback already shipped ([UX.6](archive/BACKLOG-done.md#ux6--dice-theatre-overlay), [UX.8](archive/BACKLOG-done.md#ux8--outcome-flash), [UX.10](archive/BACKLOG-done.md#ux10--touchdown-and-match-end-beat)).
- [ ] **Rulebook:** n/a

---

## DEFERRED — Phase D4: Optional Rules

- [ ] **D4.1** — Shuffle 6 Random Event Cards into challenge deck; draw on reveal
- [ ] **D4.2** — Event effects per [`cards.md`](reference/cards.md#random-events-optional-rule--not-implemented) (e.g. Fresh Bodies, Blind Ref)
- [ ] **D4.3** — Rookie setup card
- [ ] **D4.4** — Special balls (three variants)
- [ ] **D4.5** — Arena D8 regional rules (8 arenas)

**Rules:** advanced and optional rules — paraphrase into `rulebook-digest.md` when D4 starts.

---

## DEFERRED — Phase AI2: Trainable Model

Full phased backlog (HTTP trainer API, SB3 harness, eval vs computer, ONNX): **[`ai/BACKLOG.md`](ai/BACKLOG.md)**. Harness root: [`ai/`](ai/). Headless binary/UDS transport [won't do 2026-11](archive/BACKLOG-done.md#ai2--headless-binary-harness-transport-wont-do-2026-11).

---

## Base-game rulebook coverage matrix

| Mechanic | Backlog phase | Rulebook | Status |
|----------|---------------|----------|--------|
| Core pitch / actions / turn / TD / Sudden Death / API / SSE / frontend | 0–15 | digest | Done — [archive](archive/BACKLOG-done.md) |
| Challenge cards / bonus / Points Victory | D1 | [`cards.md`](reference/cards.md) | Done |
| Player abilities (enforcement + catalog) | PA.* / D2 | team cards | Done |
| Foul / Throw teammate | D3 | digest § Foul / Throw Team-mate | Done |
| Vs computer (heuristic + lookahead) | AI1 / [AI1.6](archive/BACKLOG-done.md#ai16--lookahead-over-the-legal-move-graph-2026-08) | n/a | Done |
| Dim inactive with reasons (GUI; wire first) | F.6→F.9 | n/a | Future |
| Domain + API test fluency | 7.0 / 7.13 | n/a | Partial |
| Random events / optional rules | D4 | not yet in digest | Deferred |
| Trainable model | [AI2 → ai/BACKLOG.md](ai/BACKLOG.md) | n/a | Deferred |
| Parking: CORS / sound | P.1 / P.2 | n/a | Unlikely |

---

## Cross-reference index

| Topic | Architecture section | Backlog |
|-------|---------------------|---------|
| Testing / fixtures / test style | [§ Testing strategy](backend/ARCHITECTURE.md#testing-strategy) | [7.0](#task-70--test-fixture-builders), [7.13](#task-713--better-api--domain-test-style) |
| Inactive reasons (wire → GUI) | [Future items](#future-items-base-game-later) | F.6, F.9 |
| Optional rules | [§ Extension points](backend/ARCHITECTURE.md#extension-points-deferred) | [D4](#deferred--phase-d4-optional-rules) |
| Vs computer / lookahead | [§ Long-term product goals](backend/ARCHITECTURE.md#long-term-product-goals) | [AI1 archive](archive/BACKLOG-done.md#ai1--basic-computer-opponent), [AI1.6](archive/BACKLOG-done.md#ai16--lookahead-over-the-legal-move-graph-2026-08) |
| Trainable model | [§ Long-term product goals](backend/ARCHITECTURE.md#long-term-product-goals) | [AI2](#deferred--phase-ai2-trainable-model) → [`ai/BACKLOG.md`](ai/BACKLOG.md) |
| Sound / CORS | — | [Parking lot](#parking-lot-unlikely-soon) |
| Challenge cards / abilities / polish / tech debt | see [archive/BACKLOG-done.md](archive/BACKLOG-done.md) | archived |
