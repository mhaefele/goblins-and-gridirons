#!/usr/bin/env bash
# Wipe training artifacts from a phase onward, then hand off to ./train.sh
# (which regenerates anything still missing and starts training).
#
# No args → help. Requires --phase (or --undo). Optional --profile scopes the
# checkpoint wipe (and train) once the chain has branched; earlier phases always
# wipe the shared dump/pack/seed artifacts.
#
# Each wipe parks the previous artifacts in output/.start_over_last (one slot).
# Restore with: ./start_over.sh --undo
#
# Phases (each wipe also clears everything after it — see common.sh for full artifact list):
#   dump         expert jsonl + export logs
#   pack         packed lookahead.npz
#   seed         shared maskable_ppo_seed.zip
#   scenario_a   scenario_a checkpoints/runs + shared scenario evals/catalog/cycle+draws logs/eval_phase
#   scenario_b   scenario_b checkpoints/runs (+ shared scenario artifacts when reached)
#   checkpoint   shaped profile checkpoints/runs/evals (general/spread/td/defense); --profile scopes
#
# Usage (from ai/):
#   ./start_over.sh --phase dump
#   ./start_over.sh --phase seed --profile general
#   ./start_over.sh --phase scenario_a
#   ./start_over.sh --phase scenario_a --from-scratch
#   ./start_over.sh --phase scenario_b
#   ./start_over.sh --phase checkpoint --profile td
#   ./start_over.sh --phase pack --cycles 3
#   ./start_over.sh --phase dump --yes          # skip [y/N] confirm (agents / CI)
#   ./start_over.sh --undo
#
# Expert prior vs random init (scenario_a):
#   Default fork (NO --from-scratch): scenario_a starts by copying maskable_ppo_seed.zip
#   (behavioral clone of expert moves). That is the normal “keep the expert prior” path.
#   --from-scratch: wipe scenario_a onward, then train a brand-new random MaskablePPO —
#   expert moves are NOT in the weights. Keeps any seed zip on disk; never deletes it;
#   train.sh skips dump/pack/clone and the climb-until-fail floor probe (all drills d0).
#   Use only when you want a clean random baseline.
#
# After a policy/obs shape change (need a new seed zip that matches current code):
#   ./start_over.sh --phase seed          # re-clone expert → new seed, then scenario_a from that
#   NOT seed then --from-scratch (that would throw the new clone away and random-init).
#   NOT --phase scenario_a alone if the old seed zip has the wrong net shape.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
# shellcheck source=common.sh
source "$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)/common.sh"

PHASE=""
UNDO=false
YES=false

usage() {
  sed -n '2,29p' "$0" | sed 's/^# \{0,1\}//'
  echo ""
  echo "  -y / --yes / --no-confirm   skip the wipe [y/N] prompt"
  echo ""
  echo "Train flags after wipe (same as ./train.sh — see ./train.sh --help):"
  exit 0
}

if [[ $# -eq 0 ]]; then
  usage
fi

while [[ $# -gt 0 ]]; do
  case "$1" in
    -h|--help) usage ;;
    --undo) UNDO=true; shift ;;
    --phase) PHASE="${2:?}"; shift 2 ;;
    -y|--yes|--no-confirm) YES=true; shift ;;
    --profile|--scenario|--cycles|--train-heuristic|--train-lookahead|--eval-heuristic|--eval-lookahead|--train-scenario-learning|--train-scenario-mastered|--force-promote|--skip-scenarios|--from-scratch|--verbose|--super-verbose)
      break
      ;;
    --)
      die "'--' is not used — pass flags directly (see ./start_over.sh --help)"
      ;;
    *) die "unknown arg: $1 (see --help)" ;;
  esac
done

if [[ "$UNDO" == true ]]; then
  [[ -z "$PHASE" ]] || die "--undo does not take --phase"
  [[ $# -eq 0 ]] || die "--undo does not take train flags"
  undo_start_over
  exit 0
fi

[[ -n "$PHASE" ]] || die "missing --phase (or pass --undo; see --help)"
validate_phase "$PHASE"

train_cli_parse train "$@"
TRAIN_PROFILE="$TRAIN_CLI_PROFILE"

profile_names "$TRAIN_PROFILE" >/dev/null

_from_scratch=false
for _arg in ${TRAIN_CLI_FORWARD[@]+"${TRAIN_CLI_FORWARD[@]}"}; do
  if [[ "$_arg" == "--from-scratch" ]]; then
    _from_scratch=true
    break
  fi
done
if [[ "$_from_scratch" == true && "$PHASE" != "scenario_a" ]]; then
  die "--from-scratch requires --phase scenario_a (keeps expert seed; only skips copying it into scenario_a)"
fi

echo "start_over: root=$ROOT phase=$PHASE profile=$TRAIN_PROFILE"
if [[ "$_from_scratch" == true ]]; then
  echo "start_over: --from-scratch → fresh MaskablePPO for scenario_a (skip expert dump/pack/clone)"
fi
if [[ "$YES" != true ]]; then
  printf 'Wipe from phase=%s (profile=%s) and retrain? [y/N] ' "$PHASE" "$TRAIN_PROFILE"
  read -r _confirm
  case "$_confirm" in
    y|Y|yes|YES) ;;
    *) die "aborted" ;;
  esac
fi

wipe_from_phase "$PHASE" "$TRAIN_PROFILE"

train_args=(--profile "$TRAIN_PROFILE" ${TRAIN_CLI_FORWARD[@]+"${TRAIN_CLI_FORWARD[@]}"})

log "Hand off to train.sh"
exec "$AI_ROOT/train.sh" "${train_args[@]}"
