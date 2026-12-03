# Model blind spots (vs advisor)

Diagnostic harness: Kotlin [`BlindSpotArena`](../backend/src/test/kotlin/com/mhaefele/gridiron/integration/playthrough/arena/blindspot/BlindSpotArena.kt) under `integration/playthrough/arena/blindspot/` (surefire-excluded with playthrough).

**How to run**

```bash
# Both advisor modes (fat lookahead + heuristic)
cd backend && mvn test -Dtest=BlindSpotArenaTest -Dsurefire.useFile=false

# Fat lookahead advisor/opponent only
mvn test -Dtest='BlindSpotArenaTest#scan general vs fat lookahead for scoring blind spots' -Dsurefire.useFile=false

# Heuristic advisor/opponent only
mvn test -Dtest='BlindSpotArenaTest#scan general vs heuristic for scoring blind spots' -Dsurefire.useFile=false
```

ONNX `general` plays one seat; an **advisor** policy advises on every model decision and plays the opponent. Default advisor is fat lookahead (~1s think). With `useHeuristicAdvisorOpponent`, both advisor and opponent are [`ScriptedOpponentStrategy`](../backend/src/main/kotlin/com/mhaefele/gridiron/game/opponent/scripted/ScriptedOpponentStrategy.kt) (greedy ball-chase / mark — **not** an oracle). On disagreement, both continuations finish the turn (+ opponent turn) under **identical scripted dice**, then we keep findings where the advisor path is better on own-turn points/diff and/or after-opp differential.

Log lines include `tags=…`. **Family tags** separate *we failed to score* from *we failed to stop them*:

| Family | Meaning | Leaf tags |
|--------|---------|-----------|
| `offense-miss` | Advisor fork earned more **us** TD / claims / Clean Sweep | `missed-td`, `missed-claim`, `missed-clean-sweep` |
| `defense-leak` | Model fork allowed more **them** TD / claims | `left-td-open`, `left-claim-open` |

Structural tags (`tableau-replace`, `bonus-choice`) are orthogonal — not “scoring type,” but decision-class at the split.

Stdout also prints **per-challenge title aggregates** (advisor-us excess on `missed-claim`, model-them excess on `left-claim-open`, plus titles on the active tableau at those splits). Paste those tables under the sample run when refreshing.

**Reading heuristic results:** high interesting/disagreement rate ⇒ the model often loses shared-dice turn forks to the scripted bot (decision-quality gaps). Low interesting rate but weak full-game `eval_vs-heuristic` ⇒ style / long-horizon / opponent-induced positions, not single-step “heuristic pick scored better.” Slightly worse full-game winrate vs heuristic than vs lookahead is plausible (expert/LA training style-matches the model; heuristic creates different trees).

Backlog follow-ups: [AI2.17](BACKLOG.md#ai217--blind-spot-remediation-from-arena-diagnostics) (and children).

---

## Sample run — fat lookahead (snapshot)

Captured 2026-12-03 (America/New_York) from `BlindSpotArenaTest#scan general vs fat lookahead` (`games=30`, `seed=42`, ONNX `general` schema 27, advisor think 1s, model seat HOME). Re-run to refresh — live-match dice still vary; fork compares stay dice-fair.

| Metric | Value |
|--------|------:|
| Games | 30 |
| Action disagreements (model ≠ advisor) | 1052 |
| Interesting findings | 356 |
| Interesting / disagreements | 34% |

### Offense vs defense (mutually exclusive family split)

Among the 356 interesting findings:

| Bucket | Count | Share |
|--------|------:|------:|
| **Offense only** (`offense-miss`, no `defense-leak`) | 129 | 36% |
| **Defense only** (`defense-leak`, no `offense-miss`) | 115 | 32% |
| **Both** (missed our score *and* leaked theirs) | 112 | 32% |
| Neither family (structural / catch-all only) | 0 | 0% |

So roughly **2 in 3** interesting splits involve us under-scoring vs the advisor; **~64%** involve letting them score more; **about 32%** are both at once. Vs the 2026-12-01 snapshot, interesting rate fell (39% → 34%) and the family mix is more balanced (offense-only no longer ~43%).

### Leaf + family tag rates

Shares are of the 356 interesting findings. Tags stack (147 findings / 41% had ≥2 leaf tags). Family rows count any leaf in that family.

| Tag | Count | Share | Role |
|-----|------:|------:|------|
| `offense-miss` | 241 | 68% | family |
| `defense-leak` | 227 | 64% | family |
| `missed-claim` | 233 | 65% | offense — we missed a claim |
| `left-claim-open` | 204 | 57% | defense — they claimed more on our fork |
| `left-td-open` | 39 | 11% | defense — they TD’d on our fork |
| `bonus-choice` | 18 | 5% | structural — Play vs Decline / adjust |
| `tableau-replace` | 13 | 4% | structural — wrong challenge discard |
| `missed-td` | 11 | 3% | offense — we missed a TD |
| `missed-clean-sweep` | 8 | 2% | offense — we missed the +2 sweep |

**Read:** Claim economy still dominates both sides (`missed-claim` + `left-claim-open`). TD finishing stays far better than schema-15 (~13% `missed-td`), though this run is a bit noisier than 2026-12-01 (3% vs 0.5%). The shy-of-lookahead story remains almost entirely claim fights.

### Challenge titles (claim economy)

Multiset excess from scoring notes (`+"Title"`). Counts can exceed finding counts when one fork banks several claims.

**Missed-claim** — advisor banked these; we did not (n=264 title hits):

| Challenge | Count |
|-----------|------:|
| All Hands! | 78 |
| Send Them Off! | 28 |
| Keep Running! | 26 |
| Lock Them Down! | 26 |
| Hold the Pit! | 23 |
| Star Turn! | 19 |
| Fan Out! | 16 |
| Huddle Up! | 13 |
| Strip It! | 10 |
| Grab It! | 7 |
| Drop Them! | 7 |
| Connect! | 5 |
| Push Forward! | 4 |
| Thread the Needle! | 1 |
| Play to the Stands! | 1 |

**Left-claim-open** — they banked these more on our fork (n=227 title hits):

| Challenge | Count |
|-----------|------:|
| Send Them Off! | 42 |
| All Hands! | 34 |
| Keep Running! | 31 |
| Star Turn! | 22 |
| Lock Them Down! | 20 |
| Hold the Pit! | 14 |
| Grab It! | 13 |
| Drop Them! | 12 |
| Connect! | 10 |
| Strip It! | 9 |
| Huddle Up! | 7 |
| Play to the Stands! | 6 |
| Push Forward! | 4 |
| Fan Out! | 2 |
| Thread the Needle! | 1 |

**Active tableau** at claim-related splits (context only; n=979 slot titles) — top: All Hands! (158), Send Them Off! (104), Strip It! (91), Lock Them Down! (82), Keep Running! (80), Connect! (79).

### Remediation

Tickets + difficulty SWAG live under [AI2.17](BACKLOG.md#ai217--blind-spot-remediation-from-arena-diagnostics) (and children). This file owns **taxonomy + sample rates**; do not keep a second remediation table here. Prefer the cheapest lever that moves the BlindSpotArena tag rate (scenario/curriculum → reward/shaping → obs).

---

## Reward-profile separation (full-game evals)

Latest Dec-2 morning batch under `ai/output/evals/{profile}/` (~200 games each; eval is **shaping-off**). Files: `eval_vs-lookahead_20261202_11*.json` / matching `eval_vs-heuristic_*`.

| Profile | WR vs LA | score_diff | TD us / them | claim us / them | WR vs heuristic |
|---------|---------:|-----------:|-------------:|----------------:|----------------:|
| baseline | 0.335 | −2.52 | 3.02 / 2.20 | 4.58 / 7.67 | 0.510 |
| general | 0.275 | −3.46 | 2.73 / 2.00 | 4.75 / 8.01 | 0.415 |
| spread | 0.290 | −2.66 | 3.05 / 2.13 | 4.95 / 8.18 | 0.520 |
| defense | 0.345 | −2.14 | 2.39 / 1.55 | 4.86 / 7.92 | 0.530 |

**Where profiles actually move the needle**

- **Defense still hits its axis:** fewest TDs conceded (1.55 vs LA; 0.63 vs HEU) and fewest scored — best LA WR this batch (0.345) despite quieter offense.
- **Shaped ≠ better than baseline this batch:** general (0.275) and spread (0.290) trail baseline (0.335) vs LA; vs HEU, general also lags (0.415 vs 0.510) while spread/defense ≈ baseline+.
- **Spread ≈ general** by construction: the only extra term is `covering_radius_delta_bonus` at approach-ball scale. Too quiet to pull WR apart; claim/TD counts stay within noise of general.
- **Why they feel close overall:** shared `scenario_b` fork, shared train opponent mix, shared light ball base across shaped presets, and eval with shaping off — so only train-time policy drift remains. Prior schema-27 snapshot had shaped > baseline; this Dec-2 batch flips that for general — treat headline WR as noisy across batches, trust the defense TD axis more.

---

## Sample run — heuristic (placeholder)

Run `BlindSpotArenaTest#scan general vs heuristic for scoring blind spots` (`games=30`, `seed=42`, `useHeuristicAdvisorOpponent=true`) and paste the family/tag tables here. Same taxonomy as fat lookahead; advisor is the scripted bot, so “interesting” means the heuristic fork scored better under shared dice — not that fat LA would agree.

---

## Failure taxonomy

### A. Offense — we missed scoring (`offense-miss`)

#### A1. Missed touchdown (`missed-td`) — [AI2.17a](BACKLOG.md#ai217a--missed-touchdown)

Advisor fork banks `+4us Touchdown`; model path does not on the same shared-dice window. Often early-game carrier path / endzone finish.

- **Fix type:** Scenario/curriculum (primary), shaping audit (secondary)
- **Difficulty:** **S**

#### A2. Missed challenge claim (`missed-claim`) — [AI2.17b](BACKLOG.md#ai217b--missed-challenge-claims)

Advisor earns named claims the model never banks (many **auto-claims** on the completing action). Highest-volume leaf in the 30-game sample (~72%). Per-title ranking lives in the sample run’s **Challenge titles** table (refresh with BlindSpotArena).

- **Fix type:** Scenario/curriculum by claim title → expert/soft-mask
- **Difficulty:** **M**

#### A3. Missed Clean Sweep (`missed-clean-sweep`) — [AI2.17c](BACKLOG.md#ai217c--missed-clean-sweep)

Advisor banks three claims + `+2us Clean Sweep` in the window; model stops short. Rare but high leverage (~2%).

- **Fix type:** Reward/shaping → one multi-claim scenario
- **Difficulty:** **S**

---

### B. Defense — we failed to stop them scoring (`defense-leak`)

#### B1. Left touchdown open (`left-td-open`) — [AI2.17d](BACKLOG.md#ai217d--defense-leaks-td--claims)

**They** score `+4them Touchdown` on the model fork more than on the advisor fork (~10%). Soft marks / wrong tempo after our action.

- **Fix type:** Reward/shaping (defense profile) → deny-TD scenarios
- **Difficulty:** **M**
- **Landed drill:** `DENY_TD` — Block opponent carrier near their scoring end ([`DenyTdTrainingScenario`](../backend/src/main/kotlin/com/mhaefele/gridiron/api/ai/training/DenyTdTrainingScenario.kt))

#### B2. Left claim open (`left-claim-open`) — [AI2.17d](BACKLOG.md#ai217d--defense-leaks-td--claims)

**They** bank more / different challenge claims on the model fork (~50%). Often paired with offense misses (same soft turn shape). Per-title ranking in the sample run’s **Challenge titles** table.

- **Fix type:** Scenario/curriculum (deny their claim facts) → defense shaping
- **Difficulty:** **M–L**
- **Landed drills (gated):** `DENY_STRIP_IT`, `DENY_DROP_THEM` — soft-mask disrupt while the focus claim is active; included in lookahead-solve + curriculum gates.
- **Exposure-only:** `DENY_PICKUP` (LA usually Blocks but not d0–d5 reliable), `DENY_LOCK_THEM_DOWN` (LA Marks to claim the focus). Still run under `TrainingScenarioLookaheadTest` without a PASS assert.

---

### C. Structural (not “missed a TD” — different decision class)

#### C1. Tableau replace (`tableau-replace`) — [AI2.17e](BACKLOG.md#ai217e--challenge-tableau-replace)

Split on `Replace("…")` — which active challenge to discard. ~16% of interesting findings. Orthogonal to TD/claim leaves: wrong keep-set changes *future* claim eligibility. Treat separately from `missed-td` / `missed-claim`.

- **Fix type:** Scenario/curriculum (forced Replace) → expert keep-set prior
- **Difficulty:** **S–M**
- **Landed:** Replace is searchable (not fixed slot 0). Claim drills open on forced replace with a keep-set soft-mask (focus / Clean Sweep trio vs bait). Standalone `CHALLENGE_REPLACE` remains exposure-only. Lookahead deepens claim lines after replace; tableau leaf weight is small vs banked points.

#### C2. Bonus / interrupt choice (`bonus-choice`)

Play* vs Decline / Adjust*. Small share (~3%); mostly mid-check / bonus heads — prefer finishing [AI2.12](BACKLOG.md#ai212--held-dice--mid-check-obs--scenarios).

- **Fix type:** Mid-check/obs + bonus scenarios (after AI2.12)
- **Difficulty:** **M** (blocked)

---

### D. Catch-alls (`turn-shape`, `after-opp-only`)

Advisor better without a clear offense/defense leaf. Almost empty once families are tagged; inspect before promoting.

- **Fix type:** n/a until promoted
- **Difficulty:** —

---

## Reading a finding

```text
g=1 turn=1 disagree=5 tags=missed-td,offense-miss model=RUN_h5_… advisor=RUN_h4_…
  active: "Keep Running!"(+2), "Fan Out!"(+1), "Play to the Stands!"(+1)
  ownPts m=0 a=4 ownDiff m=0 a=4 oppDiff m=0 a=4
  model scored through opp: (none)
  advisor scored through opp: +4us Touchdown
```

- `active:` = challenge tableau at the split (slot order; `—` = empty) — useful for “did we Foul / Block because Send Them Off was up?”
- Step paren notes include `pickup h4` / `them pickup a2` when a loose ball is claimed on that apply (throw catches omitted — prior carrier).
- `m=` / `a=` = model fork vs advisor fork (not time).
- Prefer reading **family** first (`offense-miss` vs `defense-leak`), then the leaf.
- Shared dice ⇒ gaps are from decisions (different trees still consume the roll stream at different events).

---

## Harness notes

| Piece | Role |
|-------|------|
| `BlindSpotArena` | Live match loop + fork compare; `Config.useHeuristicAdvisorOpponent` swaps advisor/opponent to heuristic |
| `TurnForkPlayer` | In-process apply under `DiceRollerContext` |
| `SharedDiceFactory` | Identical D6/D8/block queues per split |
| `LookaheadSearch.apply` | Only production hook (single-action dry-run; unused in heuristic mode) |

Do not treat lookahead’s search-time optimistic dice as live outcomes — forks use the shared scripted stream above.
