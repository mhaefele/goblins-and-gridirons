# Known backend test failures

Living list of suite failures we are **not** fixing in the current change (or that are accepted flakes). Clear an entry when the suite is green for that case, or when a real fix lands.

Last updated: 2026-11-23 (lookahead leftovers + clear placement dice).

## Accepted / mitigated here

| Case | Status |
|------|--------|
| `MatchApiTest` / `ChallengeCardSetupApiTest` exact catalog deal order | **Fixed in tests** — create-time shuffle is live `RandomDiceRoller` (scripts do not own deck entropy). Assert tableau shape, not catalog order. |
| `TrainingScenarioPassingPathTest` HELD_* `OFF_PATH` on open | **Fixed** — held-check placement primes went through the grader and stamped `OFF_PATH`; reset to `ON_PATH` after primes. |
| Live `NewBall` / computer `D8 queue exhausted` after held scenarios | **Fixed** — (1) clear placement `dice` after primes; (2) `ContextualDiceRoller` falls through to live random when a QUEUED channel is empty. |
| Lookahead throw-fail bounce (exhaust / AWESOME ping-pong) | **Fixed** — dry-run queues primary face then `fromSeed` leftovers (not bare QUEUED, not AWESOME forever-1). |
| `OnnxOpponentPlaythroughTest` `MatchNotFound` on `MatchTestDice.reset` | **Fixed** — Before/AfterEach clear is a no-op when the match was already deleted (arena / `deleteMatch`). |
| `CLAIM_STAR_TURN` path walk → `DISTRACTED` under AWESOME/TERRIBLE | **Accepted draw** — added to `DRAW_OK_ON_PATH_WALK` (scenario KDoc: dice can still DISTRACTED mid chain). |

## Still watch (flaky / env)

| Case | Notes |
|------|--------|
| `CLAIM_STAR_TURN` / other claim path walks | Random placement + walk dice; if PASS is required again, harden path predicates or placement isolation — do not re-assert exact dice outcomes. |
| `MARKED_RUN` + `TERRIBLE` (seen once) | Sidestep→long Run→Pass-on-the-Run then `DISTRACTED`. Not reproduced on re-run; if it returns, check PotR settle / `passingLegal` on continue. |
| `OnnxOpponentPlaythroughTest` solvability | Skips when no classpath ONNX artifacts (`ai/export_opponent.sh`). Failures with artifacts present are **policy quality**, not harness — e.g. `onnx/general` TD_RUN d1 used 2/1 budgeted actions (model missed the one-shot). Re-export / retrain; do not weaken the budget assert. |
| Challenge deck order in product | Live random on create is intentional post–`ScriptedDiceRoller` retirement. Do not reintroduce process-wide identity shuffle for “deterministic create” unless product asks for a seedable deck. |

## How to update

When a full `mvn test` fails: either fix in the same change, or add a row here with root cause + why deferred. Do not leave silent reds.
