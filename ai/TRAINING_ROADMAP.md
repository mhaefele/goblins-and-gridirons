# Training roadmap

Phased plan for teaching the MaskablePPO policy. **Keep this file current** as gates
move — if a phase starts growing extra incentives, curricula knobs, or special cases,
that is a signal we are adding complexity too early.

**Owners / file map:** [`OWNERSHIP.md`](OWNERSHIP.md). Soft-mask / legal-row sampling:
[`ACTION_SAMPLING.md`](ACTION_SAMPLING.md). Run commands: [`README.md`](README.md).

Related code: `reward.py`, `scenario_curriculum.py`, `training_phases.py`,
`scripts/train_self_play.py`.

Shell chain: `dump → pack → seed → scenario_a → scenario_b → checkpoint` (see `common.sh`).

---

## Reward stack (all phases)

1. **Usual scoring** — Δ score margin + terminal win/loss/draw when the **server**
   match ends
2. **Scenario curriculum** — +0.5 when `trainingOutcome` first becomes `US` (PASS;
   often mid coach-window). −0.5 when the window closes on `THEM`. `DISTRACTED` at
   end is 0. Episode end is still `trainingEpisodeEnded` only.
3. **Scenario passing-move** — +1.0 on d0–d2 / +0.25 from d3 when the submitted row was `passingLegal`
   (mid-episode; stacks with +0.5 if that submit also grades PASS)
4. **Profile shaping** — `general` / `spread` / `td` / `defense` presets (train only; eval off);
   scenario_a / scenario_b use **baseline** (no shaping) — curriculum bonuses still apply

**Difficulty-proxy drills** (e.g. `LOOSE_BALL_BOUNCE`): train via `RewardConfig.score_only()`
— score-margin (+ profile shaping) only; curriculum ± and all terminals off. Soft-mask /
difficulty still track the target.

Drill US/THEM still grades curriculum/winrate (counted at window close). Soft-mask still
owns **sampling** tilt ([`ACTION_SAMPLING.md`](ACTION_SAMPLING.md#soft-mask-preference)).

Train also: **VecNormalize** reward normalization (obs not normalized) on scenario and
full-game segments. A trial of raw scenario rewards did not unstick hard openings and
regressed easier drills — see [`archive/PPO_LEARNING_DEBUG-loose-ball-run.md`](../archive/PPO_LEARNING_DEBUG-loose-ball-run.md).

PPO knobs: see [PPO vs SB3 stock](#ppo-vs-sb3-stock) below — catalog Discrete uses intentional
`lr` / `n_epochs` / `clip_range` / `target_kl`; only `ent_coef` is intentionally raised.
Policy architecture + learning-signal contract (detail): [`PPO_STRATEGY.md`](PPO_STRATEGY.md).

---

## How to read a phase

Each phase has:

- **Do** — what we train / evaluate
- **Gate** — measurable exit criteria before the next phase
- **Do not** — complexity we are deliberately deferring

If a gate is not met after a large step budget, **fix the signal or exploration**, do
not unlock the next phase or stack new incentives.

Requesting a shaped profile before `scenario_b` is ready trains the incomplete baseline
phase first (`resolve_targets` deferral).

**No auto rollback:** gates only decide *where to train next*. They never delete later
phase trees. Going backwards is explicit (`./start_over.sh --phase …`).

---

## Phase 0 — Bootstrap (`dump` / `pack` / `seed`)

**Do**

- Expert clone into a seed checkpoint (behavioral prior)
- Confirm obs/action contract + train/eval loop end-to-end

**Gate**

- Clone finishes; `maskable_ppo_seed.zip` exists; seed health eval ran (stdout `Eval [baseline] vs-…`)

**Do not**

- Copy the seed onto shaped profile zips (Python forks from `scenario_b`)

**What the seed is**

Lookahead dumps (obs → chosen action) are **supervised** into MaskablePPO weights
(`expert_clone/clone.py`: raise log-prob of the recorded move). That is a **prior**, not a finished
player: the net already puts mass on expert-like choices in similar states, but it has
not been **reinforced** on our drill openings, soft-mask tilt, or win/score reward.
Scenario / PPO phases are where those preferences get practiced and locked under our
gates — not a second “believe the expert” clone.

---

## scenario_a — Board / endzone drills (baseline)

**Checkpoint:** `output/checkpoints/scenario_a/`

**Goal:** teach unambiguous board openings before claim-card dialects contaminate shared
heads.

**Why board before claims**

Action heads are shared across every drill ([`ACTION_SAMPLING.md`](ACTION_SAMPLING.md)).
Claim openings pull on different kinds (claim/replace/slot) and different menus; if they
train in the same mix while TD_RUN / throw / block openings are still soft, gradients from
claims rewrite the shared priors before the core openings have stable values. Board-first
lets us **establish** those core opening habits (and a recoverable `scenario_a` zip), then
add claims in scenario_b without drowning the signal. Same idea as “don’t break core
mechanics before they’ve settled” — the breakage path is **shared-head interference**, not
deleting board drills from the catalog.

**Do**

- **First train only:** if `.scenario_difficulty.json` is missing, probe the loaded
  zip (expert clone or `--from-scratch` random init) — eval each catalog drill at
  d0→d5 until the batch fails; leave the level at that frontier, then start training.
  Expert-clone runs also write the sidecar beside the seed zip; `--from-scratch` writes
  only the scenario_a sidecar. `./start_over.sh --phase scenario_a` parks that seed
  sidecar (and the scenario_a tree) so the next train re-probes floors.
- Train/eval **board scenarios only** (catalog `family=BOARD`)
- Defer all `CLAIM_*` drills until every board drill reaches
  `CLAIM_UNLOCK_BOARD_DIFFICULTY` (**4**)
- Short horizon (trainer turn) while difficulties are low; promote on perfect after-eval
- Soft-mask on flagged openings (sampling bias only)
- Every active drill below d5 trains → after-eval each cycle (no lead-pack skip);
  healthy d5 drift-eval every `HEALTHY_D5_EVAL_EVERY_CYCLES` (2) while climbers train

**Gate**

- Every board drill at **d4+**
- Deterministic `drill_rate` rising on flagged openings (esp. TD_RUN)

**Do not**

- Claim scenarios
- Full games
- Hard-mask openings

---

## scenario_b — Combined scenarios (baseline)

**Checkpoint:** `output/checkpoints/scenario_b/`

**Goal:** add challenge-claim drills once board openings are solid at high difficulty.
Full games stay **off**.

**Do**

- Unlock claim catalog when scenario_a gate holds (see **Why board before claims** above)
- Soft-mask still applies wherever the server flags `expectedScenarioMove`
- Healthy d5 keep the same every-2-cycle drift-eval as scenario_a (soft-d5 still
  train → after-eval each cycle)

**Gate**

- Every catalog drill (board + claim) at **MAX_DIFFICULTY (d5)**
- Board drills hold success at d4+ while claims climb

**Do not**

- Open full-game train early “to mix things up”
- Fork shaped profiles before this gate

---

## profiles — Full games + shaped specialists

**Checkpoints:** `output/checkpoints/{baseline,general,spread,td,defense}/` (forked from frozen `scenario_b`)

**Goal:** transfer drill habits into real matches; rotate / pin shaped reward presets.

**Do**

- Unlock full-game train **only after** scenario_b gate — vs HEURISTIC / LOOKAHEAD /
  ONNX seats from `FULL_GAME_ONNX_OPPONENT_PROFILES` (today: general, defense); defaults
  tilt toward LOOKAHEAD (30k) vs heuristic (10k), ONNX 20k each
- Scenario drills: **stragglers** (< d5) keep learning budget; **soft d5** (imperfect
  after-eval at MAX) get maintenance budget; healthy d5 stay train-skipped (game phase
  evals them every cycle; climbing used every-2-cycle drift-eval on scenario_a/b)
- Judge transfer with shaping-off eval (winrate / score_diff / TD rates)
- Rotate `baseline` + `profiles_for_all("train")` shaped names with `--profile all`
  (today: `general`, `spread`, `defense`; pin `td` explicitly). Summary `--profile all` still
  lists every reward profile via `profiles_for_all("summary")`.

**Why baseline stays in the rotation post-split:** shaped profiles add training-time
reward shaping; **eval always runs with shaping off** for every profile. Baseline is a
real profile zip (own tree under `checkpoints/baseline/`) forked once from frozen
`scenario_b`, then trained with margin + terminal only — the unshaped control. Without
it in the rotation you cannot tell whether a shaped profile beats plain PPO or only
beats itself. `active_targets()` lists baseline first, then shaped names from
`profiles_for_all(purpose)`; do not drop baseline from that set. After split, do not
keep writing the `scenario_b` tree.

**Gate**

- Full-game metrics trend up without drill_rate collapsing
- Clear story per profile without new secret rewards

**Do not**

- Drop soft-d5 maintenance (healthy d5 stay train-skipped; soft/stragglers train)
- Parallel experimental reward stacks beyond the named presets

---

## Complexity checklist (use when tempted to add something)

Ask before merging:

1. Does this change the **reward stack** (new term, slap, amplify)? Prefer no until a
   scenario_a / scenario_b gate fails for a clear reason. Allowed curriculum terms:
   PASS-edge +0.5 / window-loss −0.5 and passing-move (+1.0 d0–d2 / +0.25 d3+) — do not add further
   per-move slap/bonus without revisiting this checklist.
2. Does this **unlock games or claims** earlier than the gate? Prefer no.
3. Does this add a **Python re-implementation** of something the server already flags
   (`expectedScenarioMove`)? Prefer delete the duplicate.
4. Is this an **entropy/schedule** tweak? Fine as a knob; document the value here if it
   becomes the new default.
5. Soft-mask only — **never** hard-remove distractors from the legal set (transfer broke).

---

## PPO vs SB3 stock

Standing record of MaskablePPO hyperparameters vs Stable-Baselines3 defaults.
**Update this section whenever a knob moves.** Profile rows share these PPO base
values (reward shaping differs; no static per-profile `ent_coef` / `vf_coef`
overrides — `ent_coef` may still adapt per stem from observed entropy).

| Knob | SB3 stock | Ours | Why |
|------|-----------|------|-----|
| `learning_rate` | `3e-4` | `1e-3` (base) | Raised while LBR opening mass stayed flat at stock (`Δ≈0`, tiny KL). **Adaptive:** cycle controller may cut toward `3e-4` / `1e-4` when `approx_kl`/`clip_fraction` go bad (`ppo_stability.py`). |
| `n_epochs` | `10` | `10` (base) | Stock. Was `4` to stop factor-head thrash. **Adaptive:** may drop to `6`/`4` under violent updates. |
| `clip_range` | `0.2` | `0.2` | Stock. Was `0.1`. (Not adapted.) |
| `target_kl` | `None` | `None` (base) | Stock (no KL early-stop). Was `0.02`. **Adaptive:** enables `0.02`/`0.015` when updates thrash; clears after calm streak. |
| `ent_coef` | `0.0` | `0.005` (base) | **Intentional** — large catalog Discrete peaks fast at 0; keep exploration. **Adaptive:** bump to `0.01`/`0.02` when median cycle `policy_entropy` is in summarize `bad` (&lt;0.5 nats); relax after 2 ok cycles (≥0.8). Independent of the KL/lr ladder. |
| `vf_coef` | `0.5` | `0.5` | Stock. Removed former `td=0.8` profile override. |
| `net_arch` (pi/vf) | `[64, 64]` | `[]` / `[]` | **Intentional** — stock crushed the board trunk to 64 before legal-row join; empty MLPs keep `latent_pi ==` board features (**512**). |
| board features / join hidden | (custom) | `512` / `512` | Trunk + join MLP track each other (was 256 / 256 after an earlier widen from 128). Pitch trunk = emb→Conv2d→GAP (see [`PPO_STRATEGY.md`](PPO_STRATEGY.md)). |
| `n_steps` × `n_envs` | `2048` × 1 | `128` × `30` (=3840) | **Intentional** — parallel HTTP envs; same order of rollout size. |
| `batch_size` | `64` | `256` | **Intentional** — matches multi-env rollout chunks. |
| `gamma` / `gae_lambda` | `0.99` / `0.95` | stock | Unchanged. |
| VecNormalize rewards | off | **on** scenario + full-game train | **Intentional** — calm scale both; raw-scenario trial reverted ([`archive/PPO_LEARNING_DEBUG-loose-ball-run.md`](../archive/PPO_LEARNING_DEBUG-loose-ball-run.md)). |
| `device` | cuda if present | `cpu` | **Intentional** for this harness (see README). |

Apply on create **and** resume via `_set_learning_rate` / `_set_ent_coef` / `_set_vf_coef` /
`_set_ppo_stability` / `_apply_ppo_knobs` so old zips cannot silently keep factor-era schedules.
Per-cycle adaptation: `gridiron_ai.train.ppo_stability` — two independent axes in
`{stem}.ppo_stability.json`. **KL/lr:** escalate on median `approx_kl>0.05` or
`clip_fraction>0.2`, **or** when ≥50% of PPO updates in the cycle KL-early-stop at
epoch 0/1 (≥3 updates; escapes the watch-band hold where `n_epochs` is effectively
1). Relax one level after 2 calm cycles (`approx_kl≤0.02` and `clip_fraction≤0.05`).
**Entropy:** escalate `ent_coef` when median `policy_entropy` (&lt;0.5 nats, summarize
`bad`); watch (0.5–0.8) holds; relax after 2 ok cycles (≥0.8).

---

## Current defaults (implementation pointers)

| Knob | Where | Notes |
|------|--------|--------|
| Scenario learning (below d5) | `scenario_curriculum` — 3840 ts/drill/cycle (1×3840 rollout) | Contiguous train → after-eval |
| Scenario mastered (d=5) | `scenario_curriculum` — 0 ts | Healthy d5 never rehearse; soft-d5 uses maintenance |
| Scenario soft-d5 maintenance | `scenario_curriculum` — 3840 ts/drill/cycle | Imperfect after-eval at MAX (15–17/20); pass (≥18) clears soft → healthy 0× |
| Healthy d5 drift-eval | `train_mix.HEALTHY_D5_EVAL_EVERY_CYCLES` (2) | scenario_a / scenario_b climbing only; demote/gate-fail still apply; game phase evals all each cycle |
| vs HEURISTIC / LOOKAHEAD / ONNX train | `train_mix.TrainMix` — heuristic 10k / lookahead 30k / onnx 20k×`FULL_GAME_ONNX_OPPONENT_PROFILES` (general, defense) per cycle | 0 until full-game unlock (all drills d5) |
| vs HEURISTIC / LOOKAHEAD / ONNX eval | `train_mix.TrainMix` — 200 games each seat, every 4 visits per profile (`FULL_GAME_EVAL_EVERY_CYCLES`; eval-only each pass) | Shaping off, `deterministic=True`; ONNX seats use reward-profile ids as `onnxProfile`; multi-wave up to `n_envs` |
| `n_envs` / `n_steps` / `batch_size` | `train_self_play` — 30 / 128 / 256 | See [PPO vs SB3 stock](#ppo-vs-sb3-stock) |
| `learning_rate` / `n_epochs` / `clip_range` / `target_kl` | stock SB3 | See table above |
| `ent_coef` `0.005` / `vf_coef` `0.5` | shared base; `ent_coef` adaptive per stem | Create **and** resume; no static profile overrides |
| VecNormalize `norm_reward` | scenario + full-game train; `{stem}_vecnormalize.pkl` | Obs not normalized; raw-scenario trial reverted |
| Soft-mask bias `2.5` | `SOFT_MASK_LOGIT_BIAS` × `policy.soft_mask_strength` | Obs flags stay int8 0/1; strength defaults to `1.0` (not the gym Box / zip schema) — [`ACTION_SAMPLING.md`](ACTION_SAMPLING.md#soft-mask-preference) |
| Scenario PASS +0.5 / window loss −0.5 | `reward.SCENARIO_TERMINAL_*` | +0.5 on `trainingOutcome` → US edge; −0.5 on ended+THEM |
| Scenario passing-move +1.0 (d0–d2) / +0.25 (d3+) | `reward.SCENARIO_PASSING_MOVE_BONUS_D0_D2` / `SCENARIO_PASSING_MOVE_BONUS` | `passingLegal` submit; **not** on `skip`; **not** on THEM/DISTRACTED close |
| Scenario opening non-passing −2.5 (d0–d2) / −1.0 (d3+) | `reward.SCENARIO_OPENING_NON_PASSING_PENALTY_D0_D2` / `SCENARIO_OPENING_NON_PASSING_PENALTY` | First TRAIN scenario submit when a passing row was available and they took something else |
| Scenario follow-up non-passing −1.0 / −2.5 (8×) | `reward.SCENARIO_FOLLOWUP_NON_PASSING_PENALTY` / `_BOTTLENECK` | Later TRAIN submits, same gate as opening; −2.5 when `scenario_train_units` ≥ 8 |
| Failed-drill return floor ≤0 | `env._scenario_episode_return` clawback | On THEM/DISTRACTED end, subtract remainder if episode return still >0 |
| Claim unlock board d4 | `scenario_curriculum.CLAIM_UNLOCK_BOARD_DIFFICULTY` | scenario_a → scenario_b |
| Full-game unlock d5 | `scenario_curriculum.FULL_GAME_UNLOCK_DIFFICULTY` | After all drills mastered |
| Gate-fail double run | `scenario_curriculum.SCENARIO_TRAIN_GATE_FAIL_MULTIPLIER` | 2× when gating drill has current-difficulty `gate_fails` > 0 below d5; optional drills never multiply; d5 fails excluded |
| Behind-pack / bottleneck / demote run | `SCENARIO_TRAIN_BELOW_PACK_MAX_MULTIPLIER` / `SCENARIO_TRAIN_HIGH_DEMOTE_THRESHOLD` | 2× below pack max (no claim-unlock door) or current-level fail; 8× current fail at pack **min**, or below-d4 while boards are not yet d4+, or waived claims with current fails, or + `d5_demotes` ≥ 5 once boards are d4+; 8× multiplies timesteps (+ 100-game after-eval) and loudens follow-up mispick slap — same LR / soft-mask as 1× |
| Catch-up / peer-impact / scenario STUCK! | `SCENARIO_CATCHUP_TRAIN_UNITS` (= 2×) | One scale with train multipliers — peer-eval + summarize STUCK! only for ≥2×; soft d5 (1×) / healthy d5 (0×) are not catch-up |
| Progress waive / recover | `scenario_curriculum.GATE_PROGRESS_WAIVE_FAILURES` (40) | Gating **claims** only — stop blocking gates; boards never waive; waived claims still get 8× train; pass at level clears current fails + restores gating |
| Scenario eval games | `scenario_curriculum.SCENARIO_EVAL_GAMES` | 20 games per drill after-eval (8× still 100); `n_envs` = game count |
| Scenario pass / demote | `SCENARIO_EVAL_PASS_MIN_WINS` (18) / `DEMOTE_FROM_MAX_MAX_WINS` (14) | Pass 18–20/20 to bump (or clear soft at d5); ≤14/20 at d5 demotes; 15–17/20 is gate-fail / soft-d5 only |
| d5 demotion / gate failures | `DEMOTE_FROM_MAX_MAX_WINS` + `.scenario_gate_failures.json` / `.scenario_drill_stats.json` | ≤14 wins/20 at d5 demotes; 15–17 soft; ≥18 clears current d5 fails → healthy 0×; historical lower-level fails kept; per-phase `cycles`; summary sums scenario_a→current; `--eval-only` does not mutate curriculum |
| Phase routing | `training_phases.resolve_targets` / `active_targets` | Defers shaped profiles until scenario_b; never auto-wipes |
| Destructive rollback | `./start_over.sh --phase …` | Explicit only |
| Profile presets | `reward.PROFILE_SHAPING` / `SHAPED_PROFILES` | Eval uses empty shaping |

Update this table when defaults change. Cycle mix flags: `./train.sh --help`.
