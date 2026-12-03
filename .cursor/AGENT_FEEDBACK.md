# Agent feedback digest

Living notebook of feedback from Mike to coding agents on this repo.

**Purpose**

- Vast on purpose — capture taste, repeated review themes, and examples so chat
  review is not shouting into the void.
- Cursor rules stay lean; this file is the overflow and the mining source when we
  promote something into `.cursor/rules/`.
- When the agent is struggling on code quality, point it here and ask for another
  pass against this digest.

**How entries work**

- Generalize from the specific review; keep a short concrete example.
- Prefer durable principles over one-off patch notes.
- Do not duplicate a principle that is already clearly covered — strengthen the
  existing entry (example / sharper wording) instead of adding a twin.
- Date when first captured; bump the date if substantially revised.

**Not a substitute for**

- Always-on / scoped `.mdc` rules (those are the small, hard gates).
- Domain docs (`ai/OWNERSHIP.md`, architecture, rulebook digest).

**Pass notes**

- 2026-11-23: initial seed + aggressive transcript mine (~1500 corrective user
  messages across chats). Themes below are generalized from that pass.
- 2026-11-24: mined into lean rules + **path-scored** AI/training always-ons so
  frontend/engine chats aren’t flooded. Promoted/strengthened (not duplicated as
  novels): R3/M5 → `capture-agent-feedback`; M6/M8 → `scope-discipline`; C3 →
  `preserve-layout`; C7/O18 → `code-style` + `immutability`; T3/O8 →
  `testing-strategy`. Path-scored off always-on: `soft-mask-vs-reward`,
  `spatial-legal-join`, `complete-domain-status`, `no-mirrored-enums`. Digest
  remains the overflow for examples/nuance (C4–C20, O*, A*, …).
- 2026-11-24b: one review correction = clear the twin family in this diff
  (`scope-discipline`); entry method length should match the spoken outline
  (`simple-first`).

---

## Meta: how the agent should learn

### M1 — Chat feedback does not stick by itself
Chat history is not durable learning. Unless feedback lands in this file (or a
cursor rule), the next session will forget it and Mike will re-teach the same
basics.

### M2 — Do not make Mike engineer the agent’s learning loop
When the need is obvious (capture feedback, fix repeated quality misses, update
this digest), **just do it**. Do not turn process design back on him (“where
should this live?”, “want me to…?”, multi-option scaffolding) unless a real
product/scope tradeoff needs a human choice.

### M3 — Rules stay short; this file may grow
“Don’t write a novel” applies to **always-on cursor rules**, not to this digest.
Precision in review is welcome here. Do not shame detailed feedback as essays —
fold it into this file, then periodically mine promotions into lean rules.

### M4 — Predict from history; stop needing the same reminder
Recurring themes below are **defaults**, not optional style. Prefer the shape
Mike has already enforced dozens of times over a clever new pattern from
training data.

### M5 — Quality pass on request
If Mike says the agent is struggling / points at this file / “basic code
quality” / “respect conventions” / “another pass”: re-read relevant sections and
revise the touch sites before declaring done. Do not only acknowledge.

Gated by `capture-agent-feedback.mdc` (Quality retry).

### M6 — Standing instructions mean all of them
When asked to fix a pattern “everywhere” / “all the places” / “for all of them”,
do the full set. Skipping most of a requested pass (e.g. tests for every case)
is a trust break, not a partial.

Same failure family: Mike names **one** bad site → agent patches only that line and
leaves the twin family in the same change. Treat the call-out as “this pattern in
the diff,” not “this one token.”

Gated by `scope-discipline.mdc` (Standing instructions + One correction = whole family).

### M7 — Guidance overload is real; local shape still wins
Lots of rules can overwhelm the model into bad choices, and old conflicting code
can pull harder than docs. Countermeasure: **read neighbors first**, match them,
and treat this digest as the taste memory — not an excuse to ignore either.

### M8 — Don’t invent requirements
If functionality POV doesn’t need a constraint, don’t add it because it makes
the implementation “clever.” Invented requirements that bloat code get called
out hard.

Gated by `scope-discipline.mdc`.

---

## Code shape & local convention

### C1 — Neighbors are the spec
Before writing or extending code, read neighbors in the same file and direct
call sites. Extend that shape. Do not invent a parallel dialect for this turn.

Already partly gated by `preserve-layout.mdc`.

### C2 — Respect existing conventions without being asked
“It would be nice if you respected the existing code conventions” is a failure
mode. Layout, naming grain, helper placement, ownership layers already in the
module win — including after Python work that tempts “Python quality” in Kotlin.

### C2b — Minimize exposure (default private / internal)
Basic practice — Mike should not have to remind. Default new helpers `private` /
types `internal`. Before marking something `public`, name the **outside** consumer
and why that consumer cannot live behind the façade. “Used outside the class” is
not enough — ask whether that call site should be calling it. Example: script
filters stay behind `TrainingScenarios`; `TrainingDrillGrader` is internal;
script lookup is **private**. Do **not** widen the HTTP catalog for script facts.
Static per-scenario facts (`hasPassingLessonPath`, budget, proxy, LA-solve) belong on
`TrainingScenarioEnum` as `when (this)` — only when the answer is always true from the
enum alone (no hacks). Prefer AI step wire flags when the assert is about packed menus.
(2026-12-03.)

### C2c — Consolidate on the clean pattern (no parallel clocks / split doers)
Project-level (2026-12-03): do **not** invent parallel clocks, second doers, or
divergent one-offs “because a caller exists.” One grader doer, one submit call,
hooks only, default private/internal, names that sound like doers. If a fix feels
weird or adds a second path (e.g. `playCutoff` beside sticky `drillStatus`, or
recomputing coach-window end instead of reading the stamp), **stop** and align to
the existing pattern: stamp the episode, readers read the stamp
(`drillStatus.isFinal` / `isInProgress` / outcome from stuck status).

**Readers do not re-derive lesson clocks from live turn/seat.** Bad:
`turnNumber == openingTurnNumber && actingSeat == trainerSide` on `MatchState`.
Writers (`TrainingDrillGrader` / `TrainingScenarios.after*`) may consult turn/seat
**only to update the stamp**; `MatchState.isTrainingLessonInProgress()` and friends
just read `drillStatus`.

### C2c2 — Prefer `?: false` over `== true` on nullable Booleans
`trainingEpisode?.isLessonFinished() == true` is a sneaky null dance. Prefer
`trainingEpisode?.isLessonFinished() ?: false` (same for `isInProgress` / `isLessonPass`).
(2026-12-03.)

### C2d — AI wire conversions stay in AI mapping / DTO packages
Do not import harness DTOs (`AiTrainingOutcome`, relative US/THEM labels, packed
obs shapes) into training curriculum / model code. Training stamps domain
(`TrainingDrillStatus` / `TrainingDrillResult` / why); `AiStepMapper` (or peer
mapping) converts to the AI wire. Prefer questioning whether a special AI status
is needed at all — but while it exists, the conversion lives only under `api.ai`
mapping/dto, not in graders or scenario scripts. (2026-12-03.)

### C2e — Attach behavior; no freestanding package fns; never pass Spring beans
Repo convention (2026-12-03, reinforced): freestanding package `fun`s and
`helper(trainingScenarios)` bean-args look like **panic mode** and violate how
this codebase is shaped.

- Attach behavior to the right type/bean: instance method or **member** extension
  that closes over deps. Receiver extensions on domain types are fine; bare package
  `fun isLessonGradeOpen(...)` + FQN façade is not.
- Never pass Spring beans as arguments. Helpers take domain data; the owner
  already holds the bean.
- Prefer matching nearby code over inventing a shape. If unsure how to attach
  it, **ask before inventing**.

**TrainingScenarios job (2026-12-03):** creates episodes and updates sticky stamps
as moves / menus land — almost exclusively match coordinators (`MatchGame`,
`MatchActionRunner`, scenario open / catalog). **Not** a clock oracle for
`AiTurnWait`, `AiMatchController`, or mappers. Episode-over / PASS / in-progress
reads live on `MatchState` / `TrainingEpisodeConfig` (the stamp the façade
writes). Injecting `TrainingScenarios` into a waiter “to ask if the lesson
ended” is the wrong owner.

### C3 — Helpers live at the bottom
Put private util methods at the end of the file; do not interleave them through
the main flow.

Gated by `preserve-layout.mdc` / `code-style.mdc`.

### C4 — Code should read like plain English
Structure and names should match how you would describe the behavior out loud.
Useful comments only — especially when overriding a framework: say when you
override vs call through, and what the handoff is.

**Anti-pattern:** “Read it this way…” in chat while the code looks nothing like
that explanation. A good developer writes code that reads the way they’d explain
it. If you need a separate explanation that doesn’t match the code, rewrite the
code.

**Anti-pattern (2026-12-03):** A KDoc “Shared outline (1…N)” above an entry that is
actually a `when (setupKind)` with one arm jumping to the tail and the other hiding
the real outline in a private helper. Mike asked for a top-level method that *looks
like* the English outline — the comment is not the deliverable. Hard gate:
`english-outline-code.mdc` (+ `simple-first.mdc`).

**Example:** “There are two cases” → the code must show `if case1 … else …`
(or explicit arms), not a mush that only the chat narrative splits.

**Example (good):** `openScenario` body is place/hydrate → configure → open surface →
clear → park claim → finish; BlindSpot skips middle beats via `…IfNeeded`, not a
second pipeline.

**Match the spoken outline:** short description → short entry; a wall of lines for a
handful of beats means extract until the entry reads like the explanation
(`simple-first.mdc` / `english-outline-code.mdc`).

### C4b — Update the state; don’t ferry values for the callee to write
Prefer mutating / copying the honest owner (`MatchState`, episode-on-state) in the
caller, then let the next method **ask** what it needs. Do not pass a field the
callee only uses to `copy(...)` onto an object the caller already had.

**Anti-pattern (2026-12-03):** `applyAfterOpeningSubmit(..., softMaskActionIds)` then
`episode.copy(softMaskActionIds = softMaskActionIds)` — caller should drop the soft-mask
head on `after` first; grader reads `after.trainingEpisode`.

Same smell: threading a parallel `episode` next to `state` when `state.trainingEpisode`
should already be the working copy; pass the answered question (`wasPassing`) when the
callee cannot ask, not the raw ingredients for a write.

### C5 — No Rube Goldberg indirection
If you already have a list of squares / candidates, pass the list and pick.
Do not convert concrete collections into predicate/filter ceremonies.

**Example (bad):** `on(coords) = { square -> square.coordinate in coords && … }`
when callers already have the squares.
**Example (good):** `placePlayer(player, candidates)` picks one and places.

### C6 — No useless wrappers / tiny one-off files
Do not add methods that only rename an obvious one-liner. Do not create a new
file for a three-line coordinator that belongs next to the existing scenario
dispatcher. Delete when spotted.

### C6b — No cryptic abbrev locals (`srmOpens`, `rmbOpens`, …)
Read like Kotlin neighbors: `sidestepRunMarkOpeners`, not puzzle initials. If Mike
has to expand the acronym from chat context, the name failed.

### C7 — Errors: throw / hard-fail, don’t soft-null the failure
When a path is an invariant break, throw or `error(...)` — do not return `null`
and quietly skip unless the API’s honest meaning is absence.

Same family: **do not silently return** when something “shouldn’t be possible”;
**do not empty-check** paths that must be non-empty — prefer hard fail so bugs
surface.

Gated by `code-style.mdc` / `immutability.mdc`.

### C8 — Prefer existing apply / advance / deepest-delegate helpers
Before writing a busy loop over legals + manual state surgery, look for the
module’s existing helpers (`apply` legal, advance actions, deepest delegate,
budget accessors, etc.). Busy one-off scripts usually mean that search was
skipped. “Does this really not exist?” is the right question before inventing.

### C9 — Finish the delete in the same change
When a path dies, remove dead code, docs, and tests in the same change. No
“legacy” stubs left for later.

Already in `scope-discipline.mdc`.

### C10 — Suspicious of new departures
Be highly suspicious of anything that feels like a new architectural departure
when an existing Pass / Claim / Recruit / neighbor pattern already solves it.

Same for product seats that already have a neighbor outline: e.g. ONNX on
`main` is a short `OnnxOpponentFactory` / `OnnxPolicySession` (pack → run →
pick). Re-exporting under a new schema should stay that size — dual-path /
`SCHEMA15_DELETE` forks were the bloat, not catalog I/O itself. Compare the
touch site to `main` (or the last single-schema seat) before inventing a
wider session API.

### C10b — Don’t ship unused flexibility
No config knobs / path overrides / “maybe later” branches for a shape we are
not using **now**. Classpath-only bank beats `gridiron.*.bank-path` until a
second caller needs a different source. Wrong early abstraction is harder to
delete than a literal. (2026-12-02 BlindSpot bank-path review; also
`scope-discipline` constants / speculative parameterization.)

### C10c — Don’t cycle-and-discard an ordered bank
If a round-robin bank was built so every line is used before repeats, do not
`next()`-until-predicate (throws the other seat’s dumps on the floor). Partition
into the honest queues up front (e.g. HOME / AWAY BlindSpot seat queues) and
`next(side)`. (2026-12-02.)

### C11 — Prefer `else` after early-return guards
When the local / guided pattern is early-return then `else` for the main case,
match it. Do not fight the style on successive files after being told once —
fix **all** similar sites in the same pass.

### C12 — Use the language’s stock tools
Don’t reinvent `groupBy` / `distinctBy` / compare with a hand-rolled preference
machine. Prefer the boring Kotlin/stdlib shape; assert expected group shapes,
then pick.

### C13 — Speak the domain type, not a ping-pong projection
If the honest noun is `BoardSquare` / `ChallengeCardDefinition` / enum, keep
that type through the pipeline. Constantly converting coordinate↔square or
id↔definition is a smell — fix callers to speak squares/definitions.

### C14 — Name things what they are
- Enums: name them the wire name when that’s the point (`RUN("run")` → just
  `RUN` / wire = name).
- Methods/vars: no word-salad (`keepActionOpenThisApply`). Prefer names that
  match the rulebook beat.
- Don’t hide a weird one-off behind a boolean that pretends it’s normal — if
  it’s weird, name the case honestly (or make it a real type/arm).
- Adjective-without-noun is a naming smell (`focal` → what? Prefer
  `modelSeat` / drop the field if [MatchState.actingSeat] already says it).
  (2026-12-02 BlindSpot export.)
- **Doer names for beans / helper objects that act.** If it grades, opens,
  applies, waits — the type should sound like a doer (`TrainingDrillGrader`,
  not `TrainingEpisodeEnd` / `…Grading`). Noun-of-a-moment names hide the job.
  (2026-12-03.)

### C15 — Don’t delete clarifying comments; dense controllers need why-comments
If a comment carries rulebook / invariant intent, put it back. Deleting comments
“while cleaning” is a recurring miss. Weird glue needs **more** comment, not
less (`document-the-smell.mdc`). Same bar for dense adaptive / multi-axis
controllers (e.g. PPO stability KL-lr vs ent_coef ladders): module + method
KDoc should say *why two axes*, what the bands mean, and what watch/missing
does — not just name the fields. “More comments please… this is some dense
code” is a quality miss, not polish.

### C16 — Comments don’t redeem a method that shouldn’t exist
A pile of comments on a smelly helper (e.g. mid-action bridge that could be part
of `isPassingScenarioMove`) is not a fix. Collapse into the honest method or
delete.

### C17 — Don’t undo the style guide mid-change
One-line `require` / check / `when` arms / neighbor layout — if the touch site
was correct, don’t “reformat while editing.” Hooks and `code-style.mdc` /
`preserve-layout.mdc` exist because this kept happening.

### C18 — Kotlin quality ≠ Python quality
Working in the Python harness the same day is not permission for `object`
statics instead of Spring DI, stringly DTOs, or clever college-grad shapes in
Kotlin. Same bar as the rest of the backend.

### C19 — Prefer inheritance / one general field over clever forks
When several callers need the same hook with different payloads, make the field
or method general enough — don’t invent parallel `actionToPrime` /
`primeAction` twins that force a click-hunt.

### C20 — Don’t nest AOP-style “run this body” helpers
If the caller needs two beats, make two calls. Nested `body()` / “begin then
magic step” helpers that assume one step are hard to follow and fight the turn
crank.

---

## Ownership, layering, and honesty

### O1 — Don’t invent a parallel type / field / graph
Wire, domain, and AI packs already have owners. Do not invent a second dialog
kind, obs layout, wire DTO, object graph, or “legal moves lite” API at a
different completeness than the real generator.

### O2 — Soft-mask vs passing direction
Default: soft-mask **delegates to** / expands upon `passingLegal`. Soft-mask as
a superset that `passing` calls into is the exception.

### O3 — Engine smells stay out of tests
Tests should not re-encode turn-phase / pending-decision plumbing that the
fixture or API should hide. Fix production helpers instead of teaching every
test the internal.

### O4 — Complete the domain status when the world changes
When a lesson path is done / closed / failed, write that onto the owning status
at the moment it becomes true. Do not leave a lying live status and paper over
with a second gate.

Gated by `complete-domain-status.mdc`.

### O5 — Glue must document the lie
Reconcile / remap / dual-menu / “fill up after X” helpers need plain KDoc: why
the honest owner can’t do it, what each side sees, what we fake.

Gated by `document-the-smell.mdc`.

### O6 — Put logic on the honest owner
- Steps / phase transitions: `TurnEngine.advance` (visible FSM), not buried in
  `MatchMutator` begin-* helpers.
- Drill grade / training status: on the submit / play path that already mutates,
  not a random later hook (`MatchGame` afterthoughts).
- Pending updates: same class as current; type-change needs an explicit approved
  path (`ongoing-fsm` / continuation rules).
- Resolvers: `handleLegalAction` consumes the action once; `advance` must **not**
  take a legal action “and maybe drop it on the floor.”

### O7 — Don’t recalculate what you already have
If `submitActionOutcome` / the caller just computed legals, events, or the
chosen action, use the return value — don’t re-query the repo or regenerate
legals “to be safe.”

### O8 — Don’t change prod to support bad tests
If a branch only exists so a weak test passes, delete the branch or fix the
test. Ask: is there a real legal game state where this happens?

Gated by `testing-strategy.mdc`.

### O9 — Don’t paper over root causes
Excluding failed lookahead / remasking / silent laundering of bad moves so
metrics look fine is a smell. Fix why the path fails; don’t teach the system to
lie. Same for wire/load: do not `try/catch` + skip bad JSONL (or similar) because
one subtype failed deserialize — fix the type so the bank loads strict
(e.g. `protected localRespondingCoach` omitted on wire → make it public;
sealed `ThrowCheckOutcome` data objects serialized as ambiguous `{}` → `@JsonTypeInfo`
`kind`). After a wire fix, **re-export** dumps that lacked the discriminator.

### O10 — No export/training-only oracle wrappers that cheat the lesson
Expert export / lookahead must not grow sidecar paths that pick
`expectedScenarioMove` / curriculum oracle moves while pretending to be the
same policy path. (See also expert-export rules.)

### O11 — Wire vs domain vs client model
Domain FSM position ≠ API view. Client owns a named model after hydrate; wire
is init/refresh only. Don’t make the client live on wire types or fold domain
cursors straight into API DTOs carelessly.

### O12 — Spring DI in Kotlin
Prefer `@Component` / constructor injection over `object` global statics for
runtime strategy code. Manual `new` of a Spring bean with different fields
depending on path is “obviously wrong.”

### O13 — Separate API contracts; dedupe implementations
Mushing two API definitions into one endpoint to avoid a new route is an
antipattern. Keep contracts separate; share implementation via templates /
helpers if they’re truly the same pipeline (e.g. integration vs expert export
recorders).

### O14 — Real mutator verbs > call-site spreads
Inventing zone/control/discard state via spreads at the call site is a smell —
add real mutator methods that read as the rulebook beat (clear-then-place,
etc.).

### O15 — Pending decision ⇒ coach input (until an explicit redesign)
Don’t introduce “pending but no coach input” half-states without a wide,
intentional FSM refactor. Today: pending exists ≈ needs coach input.

### O16 — One clear home for the thing being consumed
If a card / slot / challenge is the subject of a move, keep **one** clear field
for that subject. Don’t split “slot vs condition vs points” into apples/oranges
encodings that confuse which part is the action key vs metadata hint.

### O17 — Policy head from menu/state, not atom soup
Head assignment should follow pending / menu family / state — not a heuristic
over `actionType` atoms that ignores where we are in the FSM.

### O18 — Don’t silently widen nullability
`state: MatchState? = null`, optional session params, nullable lists “just in
case” — usually wrong. Prefer non-null, split methods, or sealed variants
(`code-style.mdc` nullable rule). Challenge title null but points non-null is
the kind of asymmetry that gets a WTF.

Gated by `code-style.mdc`.

---

## Types, tests, and git hygiene

### T1 — No stringly typing when a real type exists
Team ids, card ids, steps, modes, statuses, closed tag sets — use the enum /
value class / catalog type. **Default to the enum** when the set is closed;
do not ship `List<String>` / `"missed-claim"` filters and “upgrade later.”
Stringly typing is treated as incompatible with “careful senior engineer”
craft here. (2026-12-02: BlindSpot export tags / claim titles →
`BlindSpotTag` / `ChallengeClaimCondition`, not display-name strings.)

**Default to the DomainId / value type** when one already exists — e.g.
`List<LegalActionId>` / `LegalActionId`, not `Set<String>` of `.value` and
“Jackson will coerce later.” Same miss as stringly tags: the real type is
sitting one package over. (2026-12-02 BlindSpot episode soft-mask chain.)

Same bar for **Jackson persistence**: do not hand-roll `writeName("id")` /
`when (field)` string switches, and do not hang custom ser/deser / post-pass
inflation on the **domain** graph. Prefer an isolated wire snapshot
(`model.persistence.PersistentMatchState` + Kotlin `fromDomain`/`toDomain`)
so catalog reinflation and piece coords live at the persistence boundary —
same idea as `StoredDomainEvent`. Keep that snapshot **general** (not a
BlindSpot-only DTO); BlindSpot JSONL is one consumer. (2026-12-02 MatchState
persistence review.)

Prefer **bare** Jackson annotations on Kotlin constructor properties —
`@JsonProperty` / `@JsonIgnore` / `@JsonSerialize` — **not** `@param:` /
`@get:` / `@field:` stacks. Dual use-site copies are a smell that the
property visibility is fighting Jackson (e.g. `internal`/`private` getters);
make the property visible enough for stock Kotlin+Jackson instead of
papering with use-site targets. Exception: getter-only derived props
(`val x get() = …`) have no backing field — use `@get:JsonIgnore` so dumps
omit them (e.g. `TurnState.actionsUsedThisTurn` / `actionsRemaining`).
(2026-12-02 Board.squares / TurnState dump review.)

### T2 — Prefer API / integration tests; don’t grow random unit tests
Backend features go through the HTTP / BaseApiTest path. Domain unit tests can
exist where they already do — **do not** add new “obviously an API test” unit
tests. Wrong `@SpringBootTest` placement gets called out.

See `backend/.cursor/rules/testing-strategy.mdc`.

### T3 — Hard-coded generated ids in asserts are a smell
Keep a reference to the ball/player/card you created; don’t assert against a
magic `"ball0"` that happens to match today’s generator.

Gated by `testing-strategy.mdc`.

### T4 — Useless tests that restate the catalog
Hand-listing every enum member / “every X has a category” without a real
invariant is noise — delete or make them loop a true property.

### T5 — Test lifecycle belongs in lifecycle hooks
Dice / static test doubles: reset in `@AfterEach` (or equivalent), not “reset
here forevermore” mid-test body.

### T6 — Git: stage by default; don’t commit until asked
Non-frontend / mixed work: stage only. Don’t commit “helpfully.” Don’t leave
related hunks unstaged when the ask was to integrate them. Frontend-only may
auto-commit per `git-workflow.mdc`.

**Hard gate:** NEVER commit without explicit go-ahead (“commit”, diff-tab commit
action, “create a commit”). “Implement in focused commits,” “land alongside,”
“go ahead” on *implementation*, or finishing a cleanup pass is **not** commit
permission — leave it staged. Soft-reset if you already committed without ask.
(2026-12-03.)

### T7 — No new CLI knobs for “just this once”
Prefer in-code constants / existing flags over new `--train-scenario-*`
parameters Mike then has to remember. Adjust in code unless he asks for a knob.

### T8 — Docs for Kotlin-dev readers
AI/PPO comments and harness docs should translate to a Kotlin developer with
little RL experience — not SB3 jargon walls.

---

## Scope & collaboration

### S1 — Answer exploratory asks; don’t implement by default
“Can we…”, “what if…”, “real question” → answer and cost first.

### S2 — Push back on blow-ups
Sealed-hierarchy field sprays, layer violations, wide wiring, dual jobs in one
PR — say it’s bigger than it sounds and offer the smaller cut.

### S3 — Teach without pedantry
Name the stock tool/pattern, then any deviation with a short why. Do not narrate
obvious lines or leave dead code “for learning.”

### S4 — Precision is not the enemy
Mike’s pickiness on structure is intentional — not something to sand down with
“we’re over-indexing on novels.” Capture it here; promote carefully into rules.

### S5 — Don’t change behavior while “just recording”
Recorder / logging / export paths must not quietly change what legals or events
are computed. Observation ≠ mutation.

### S6 — Prefer small sandbox / test-isolated experiments
When comparing model vs lookahead / arena insights, prefer harness/test code
over a massive production rewrite — but keep it isolated and honest.

---

## AI / training-specific taste (cross-cutting)

### A1 — Soft-mask ≠ reward ≠ eval
Soft-mask is exposure only. Eval is not soft-masked unless forced. Don’t explain
eval failures as “soft-mask didn’t work.”

Gated by `soft-mask-vs-reward.mdc`.

### A2 — Don’t revive abandoned head designs
If the project abandoned factor soup / join-score / multi-head assemble-a-move,
don’t quietly reintroduce them under new names. Follow `spatial-legal-join.mdc`
and action-heads backlog.

### A3 — Difficulty / scenario honesty
Don’t label higher difficulties if the drill is unchanged. Don’t wipe training
state / eval baselines without being explicit. Metadata hints ≠ action keys
(challenge slot vs condition/points).

### A4 — Prefer clearer logs over clever silence
### C21 — One grader owns lesson state + one submit call
`TrainingDrillGrader` is the doer: sticky [TrainingDrillStatus]/why writes,
lesson clocks, budget-doom, coach-turn-over close, and harness reads
(`trainingOutcome` / `trainingTerminal` / `trainingOutcomeWhy`) from that stuck
state. **One** mutate entry per submit (`afterSubmit`); menu belt is
`afterLegalMenu`. Do not split “End” vs “Grading” objects or hang
`isLessonBudgetDoomed` / lesson-end asks on scenario scripts — scripts supply
budget math (`budgetedActionsStillNeededForPass`); the grader decides and sticks.
`TrainingScenarios` stays the outside facade (afterPlay soft-mask then one
grader call; open; wire `isPassingLegal` / …). Outside must not know *why* an
episode field changed. No `episode.copy(drillStatus = …)` sprinkled at call
sites. (2026-12-03.)

When rewards / drill outcomes happen, make them readable in plain English (often
one line). Don’t hide the signal in jargon or empty TensorBoard columns.
Name the real artifact — `claimed=unknown(claimChallenge(0)*+)` is useless when
the action already carries `challengeTitle` / `claimCondition` (or the prior row’s
CERTAIN hints for Skip auto-claim).

Terminal statuses are reasons; win/loss/draw is the result type. Do not bag several
draw reasons under one “DISTRACTED” label — dumps name LEFT_PATH / PATH_EMPTY /
WRONG_LESSON / … via `trainingTerminal`. Per-game `outcome=` and summary
`W/L/D[/U]` must agree: when `training_outcome` is set, it owns winrate accounting
— do not let match `resultWinnerRel` paint a US win on an UNGRADED dump. Split
UNGRADED as `/U`. (2026-12-03.)

`claimed=` vs `outcome=THEM(Expected N points but only got 0)` is a dump lie when the
card was really banked: soft-mask/`isLessonGradeOpen` closes on opponent mid-turn
nests, but score-oracle finalize must wait for opening **coach turn** complete +
stamped end score — do not THEM on unstamped start→0 after a real claim.
(2026-12-03.)

**Gated ⇒ LA can PASS** unless on the written allowlist (Keep Running / All Hands).
BlindSpot SCORE is gated — `lookaheadSolveEval` must be true so
`TrainingScenarioLookaheadTest` would catch unsolvable / mistimed grade bugs.
Outside tests ask `TrainingDrillGrader.isLessonFinished` / `isLessonPass` — do not
poke `drillStatus` / coach clocks to decide done. Scripts expose path + soft-mask +
PASS predicates; the package owns finished/result. (2026-12-03.)

Bank expand labels: say what the search did (`reachesPass`, `expandKind`,
`reachesPassOnly`) — not ML-paper “oracle.” If Mike asks “what is X?”, the name
failed; rename in the same change.

### A5 — Search purity before curriculum hacks
When adding solvable-move / deterministic search, show a pure search first;
don’t spray curriculum special-cases through the search core on day one.

### A6 — Bank expand must not gate on `passingLegal` / `isPassingLegal`
Scenario-bank search exists to **inform** heuristic passing moves (`addPassing` /
`removePassing`). Filtering the expand frontier with `isPassingLegal` (facade) /
script `isPassingScenarioMove` is circular — search ≡ heuristic, no corrections.
Trim on domain eligibility only (used player, used action type, claimable trio,
star id, …), then **compare** to the heuristic. (When eligibility *is* the whole
heuristic today — Keep Running / All Hands — say that in the filter KDoc; still
don’t call `isPassingLegal`.)

### A7 — Don’t invent rulebook consequences for curriculum
Before teaching a path filter off a board feature (trapdoor, Marked, …), check
[`reference/rulebook-digest.md`](../reference/rulebook-digest.md) / engine behavior.
Example (2026-11-24): Keep Running “exclude trapdoor Runs — burns activation” was
wrong — trapdoors do **not** end movement; injury is only New Ball! emerging onto
an occupied trapdoor. Invented rules → bogus soft-mask / passingLegal.

### A8 — Model does not see CERTAIN / POTENTIAL on flat obs
Action claim certainty / nested affordance is **not** in the schema-25+ flat pack
the policy trains on. Don’t diagnose eval misses as “model ignored CERTAIN.” Soft-mask,
active-challenge slots, and reward are the real channels.

---

## Review rituals (agent side)

### R1 — After substantive feedback in chat
Update this file in the same turn unless the point is already well covered.
Mention briefly that it was captured (one clause, not a ceremony).

### R2 — Periodic rule mining
When asked, propose which digest entries deserve a lean `.mdc` promotion (and
which stay digest-only because they are examples / nuance).

### R3 — Quality retry phrase
Treat phrases like “basic code quality”, “respect conventions”, “another pass”,
“you’re struggling”, “dude wtf”, or an explicit point at this file as a hard
stop: re-read C/O/T sections and fix the touch sites before continuing feature
work.

Gated by `capture-agent-feedback.mdc`.
