# Known backend test failures

Living list of suite failures we are **not** fixing in the current change (or that are accepted flakes). Clear an entry when the suite is green for that case, or when a real fix lands.

Last updated: 2026-11-24 (scrubbed fixed rows; living “Still watch” only).

## Still watch (flaky / env)

| Case | Notes |
|------|--------|
| `CLAIM_STAR_TURN` / other claim path walks | Random placement + walk dice; if PASS is required again, harden path predicates or placement isolation — do not re-assert exact dice outcomes. `CLAIM_STAR_TURN` path → `DISTRACTED` under AWESOME/TERRIBLE is an **accepted draw** (`DRAW_OK_ON_PATH_WALK`). |
| `MARKED_RUN` + `TERRIBLE` (seen once) | Sidestep→long Run→Pass-on-the-Run then `DISTRACTED`. Not reproduced on re-run; if it returns, check PotR settle / `passingLegal` on continue. |
| `OnnxOpponentPlaythroughTest` solvability | Skips when no classpath ONNX artifacts (`ai/export_opponent.sh`). Failures with artifacts present are **policy quality**, not harness — e.g. `onnx/general` TD_RUN d1 used 2/1 budgeted actions. Re-export / retrain; do not weaken the budget assert. |
| Challenge deck order in product | Live random on create is intentional post–`ScriptedDiceRoller` retirement. Do not reintroduce process-wide identity shuffle for “deterministic create” unless product asks for a seedable deck. |

## How to update

When a full `mvn test` fails: either fix in the same change, or add a row here with root cause + why deferred. Do not leave silent reds.

Fixed/mitigated history (catalog deal order, held-check `OFF_PATH`, NewBall queue fallthrough, lookahead throw leftovers, ONNX `MatchNotFound` reset) lived here briefly — cleared 2026-11-24 once green.
