# Schema 27 overnight tracker

> **Archived** tick log (run stopped 2026-11-20). Living ledger:
> [`ai/evals/SCHEMA_RUNS.md`](../../ai/evals/SCHEMA_RUNS.md).

**Primary metric:** soft-mask-off eval `opening_expected_p_best_mean` mean on CLAIM_*/DENY_*/CHALLENGE_* (`claim_Ep`).

| Schema | claim_Ep | board_Ep | claim_rank_med | board_US | notes |
|--------|---------:|---------:|---------------:|---------:|-------|
| 26 overnight (frozen) | 0.461271 | 0.766742 | 1.758 | 0.927 | `ai/evals/schema26_overnight_baseline.json` |
| 27 target (1.5× claim) | ≥0.6919 | ≥0.6901 (−10%) | ↓ | ≥0.8345 (−10%) | PPO_STRATEGY § Overnight measurement |

Pass when claim_Ep ≥ 1.5× schema-26 **and** board_Ep / board_US within −10% relative.

Cycle log lines go below as training advances.


- 2026-11-19 20:23 dump ~22216/189351 (~2h ETA), jsonl 232M — healthy; no claim_Ep yet

- 2026-11-19 20:38 dump ~42780/189351 (~1h45m ETA), jsonl 453M — healthy
- 2026-11-19 20:53 dump ~63142/189351 (~1h30m ETA), jsonl 674M — healthy
- 2026-11-19 21:08 dump ~83015/189351 (~1h17m ETA), jsonl 888M — healthy
- 2026-11-19 21:23 dump ~102132/189351, jsonl 1.1G — healthy
- 2026-11-19 21:38 dump ~122233/189351, jsonl 1.3G — healthy
- 2026-11-19 21:53 dump ~142327/189351, jsonl 1.5G — healthy
- 2026-11-19 22:08 dump ~162560/189351, jsonl 1.7G
- 2026-11-19 22:23 dump ~182232/189351 (~5m ETA), jsonl 1.9G — healthy, packing next
- 2026-11-19 22:38 dump DONE (ok=181487 skipped=7864 failed=0, 3.38M steps, jsonl 2.0G); packing ~950k/3.38M
- 2026-11-19 22:53 pack DONE (npz 1.3G, 3.38M steps); clone epoch 1/30 ~5% loss=2.62 (~37m/epoch)
- 2026-11-19 23:08 clone epoch 1/30 ~37% loss=1.92 (~27m left this epoch) — healthy
- 2026-11-19 23:23 clone epoch 1/30 ~70% loss=1.76 (~14m left this epoch) — healthy
- 2026-11-19 23:38 clone epoch 1 DONE mean_loss=1.689; starting later epochs (schema26 finished ~1.28 @ epoch 7)
- 2026-11-19 23:41 clone epoch 1 DONE mean_loss=1.689; epoch 2 underway (~1.49 running); ~47m/epoch, early-stop expected like schema26
- 2026-11-19 23:53 clone epoch 2/30 ~29% running_loss=1.48 (~35m left this epoch) — healthy
- 2026-11-20 00:08 clone epoch 2/30 ~61% running_loss=1.46 (~19m left this epoch) — healthy
- 2026-11-20 00:23 clone epoch 2/30 ~88% running_loss=1.45 (~6m left this epoch) — healthy
- 2026-11-20 00:38 clone epoch 2 DONE mean_loss=1.444 (-0.245); epoch 3/30 ~21% running~1.39 — healthy
- 2026-11-20 00:53 clone epoch 3/30 ~53% running_loss=1.38 (~23m left this epoch) — healthy
- 2026-11-20 01:08 clone epoch 3/30 ~81% running_loss=1.38 (~9m left this epoch) — healthy
- 2026-11-20 01:23 clone epoch 3 DONE mean_loss=1.372 (-0.072); epoch 4/30 ~12% running~1.34 — healthy (deltas shrinking)
- 2026-11-20 01:38 clone epoch 4/30 ~41% running_loss=1.34 (~29m left this epoch) — healthy
- 2026-11-20 01:53 clone epoch 4/30 ~73% running_loss=1.33 (~14m left this epoch) — healthy
- 2026-11-20 02:08 clone epoch 4 DONE mean_loss=1.328 (-0.044); checkpoint saved — continuing
- 2026-11-20 02:23 clone epoch 5/30 ~33% running_loss=1.31 (~32m left this epoch) — healthy
- 2026-11-20 02:38 clone epoch 5/30 ~61% running_loss=1.30 (~19m left this epoch) — healthy
- 2026-11-20 02:53 clone epoch 5/30 ~92% running_loss=1.30 (~4m left this epoch) — healthy
- 2026-11-20 03:08 clone epoch 5 DONE mean_loss=1.297 (-0.032); epoch 6/30 ~21% running~1.28 — healthy (at schema26 finish level)
- 2026-11-20 03:23 clone epoch 6/30 ~53% running_loss=1.28 (~23m left this epoch) — healthy
- 2026-11-20 03:38 clone epoch 6/30 ~81% running_loss=1.28 (~10m left this epoch) — healthy
- 2026-11-20 03:53 clone epoch 6 DONE mean_loss=1.274 (-0.023); epoch 7/30 ~13% running~1.26 — healthy (schema26 early-stopped @7)
- 2026-11-20 04:08 clone epoch 7/30 ~41% running_loss=1.26 (~29m left this epoch) — healthy
- 2026-11-20 04:23 clone epoch 7/30 ~73% running_loss=1.26 (~13m left this epoch) — healthy
- 2026-11-20 04:38 clone EARLY-STOP after epoch 7 mean_loss=1.257 (schema26 was 1.28@7); seed health + scenario_a train LIVE; floor mostly pass (LBR/DENY_LOCK d0 FAIL as expected)

- 2026-11-20 04:53 scenario_a cycle~5; upgrade_eval claim_Ep=0.5566 board_Ep=0.7732 claim_rank_med=1.02 board_US=0.959 vs26=1.21x n_claim=22 n_board=11

- 2026-11-20 05:08 PROMOTION scenario_a→scenario_b; upgrade_eval claim_Ep=0.0798 board_Ep=nan claim_rank_med=6.65 board_US=nan vs26=0.17x n_claim=1

- 2026-11-20 05:23 scenario_b early; upgrade_eval claim_Ep=0.3081 board_Ep=nan claim_rank_med=1.05 board_US=nan vs26=0.67x n_claim=9 n_board=0; claim KL spikes 0.11–0.38

- 2026-11-20 05:38 scenario_b cycle8; stability 0→1 after KL=0.23; upgrade_eval claim_Ep=0.2751 board_Ep=0.4434 claim_rank_med=6.88 board_US=0.714 vs26=0.60x n_claim=20 n_board=11

- 2026-11-20 05:53 scenario_b; upgrade_eval claim_Ep=0.2751 board_Ep=0.4434 claim_rank_med=6.88 board_US=0.714 vs26=0.60x n_claim=20 n_board=11

- 2026-11-20 05:54 scenario_b cycle8; KL calmed (~0.01–0.02); HUDDLE_UP 45→98%; upgrade_eval claim_Ep=0.2787 board_Ep=0.4434 claim_rank_med=6.88 board_US=0.714 vs26=0.60x
- 2026-11-20 05:54 scenario_b cycle8; KL calmed (~0.01-0.02); HUDDLE_UP 45→98%; claim_Ep~0.28 (0.60x) still early

- 2026-11-20 06:09 scenario_b; upgrade_eval claim_Ep=0.2787 board_Ep=0.4434 claim_rank_med=6.88 board_US=0.714 vs26=0.60x; d5=11/34

- 2026-11-20 06:09 scenario_b cycle8; upgrade_eval claim_Ep=0.2253 board_Ep=0.4698 claim_rank_med=7.60 board_US=0.709 vs26=0.49x; d5=11/34

- 2026-11-20 06:23 scenario_b cycle9; cycle8 done KL=0.017; upgrade_eval claim_Ep=0.3048 board_Ep=0.4836 claim_rank_med=1.92 board_US=0.709 vs26=0.66x; d5=14/34


- 2026-11-20 06:40 scenario_b cycle9 mid; CLAIM_ALL_HANDS d0 train; stability=1 KL~0.017–0.019; upgrade_eval claim_Ep=0.3048 board_Ep=0.4836 claim_rank_med=1.92 board_US=0.709 vs26=0.66x n_claim=20 n_board=11; d5=18/34

- 2026-11-20 06:53 scenario_b cycle9; ALL_HANDS 4→17% still d0 fail; STAR/CLEAN_SWEEP/HUDDLE/PIT/CONNECT gate fails; KL early-stops on claims; KEEP_RUNNING d2 train; upgrade_eval claim_Ep=0.2958 board_Ep=0.4836 claim_rank_med=2.08 board_US=0.709 vs26=0.64x n_claim=20 n_board=11; d5=18/34

- 2026-11-20 07:08 scenario_b cycle9 late; LBR passed d4→d5; many claim gate fails (KEEP/FAN/LOCK/DENY_LOCK/PUSH); PLAY_TO_STANDS d4 after-eval; KL early-stops ongoing; upgrade_eval claim_Ep=0.3067 board_Ep=0.4881 claim_rank_med=2.08 board_US=0.727 vs26=0.66x n_claim=20 n_board=11; d5=19/34

- 2026-11-20 07:23 scenario_b cycle9 done (59m) → cycle10; d5 demotes DENY_DROP/ASSISTED_BLOCK/SEND_THEM_OFF; LBR held d5; stability=1 KL~0.018; ALL_HANDS d0 train; upgrade_eval claim_Ep=0.3964 board_Ep=0.7051 claim_rank_med=1.80 board_US=0.891 vs26=0.86x n_claim=20 n_board=11; d5=16/34

- 2026-11-20 07:38 scenario_b cycle10; HOLD_THE_PIT passed d1→d2; ALL_HANDS/STAR/CLEAN_SWEEP/HUDDLE still d0–d1 fail; CONNECT d2 train; upgrade_eval claim_Ep=0.3813 board_Ep=0.7051 claim_rank_med=2.70 board_US=0.891 vs26=0.83x n_claim=20 n_board=11; d5=16/34

- 2026-11-20 07:53 **STOPPED** by user — train already dead after Spring drop; overnight monitor loop killed. No resume.
