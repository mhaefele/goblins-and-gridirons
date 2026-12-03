# Shared paths + ensure helpers for train.sh / start_over.sh.
# Source from ai/:  source "$(dirname "${BASH_SOURCE[0]}")/common.sh"
#
# Artifact chain (each phase owns everything listed; start_over --phase X wipes X onward):
#   dump       expert/lookahead.jsonl.gz, expert/export-*.log
#   pack       expert/lookahead.npz
#   seed       expert/maskable_ppo_seed.zip (+ optional .scenario_difficulty.json floor probe)
#   scenario_a checkpoints/scenario_a/, runs/scenario_a/ (incl. that tree’s difficulty sidecar)
#              + expert seed .scenario_difficulty.json (only extra — otherwise fork reuses floors)
#              (first train: climb-until-fail floors if difficulty sidecar missing;
#               --from-scratch skips that probe and starts all drills at d0)
#   scenario_b checkpoints/scenario_b/, runs/scenario_b/
#              + shared scenario artifacts: scenario_catalog.json,
#                runs/train_eval_cycles.tsv, runs/train_eval_cycle_times.tsv,
#                runs/scenario_draws.log,
#                runs/eval_phase/ (ephemeral --phase eval TB stem),
#                evals/baseline/ (pre-split + post-split baseline evals)
#   checkpoint checkpoints/{baseline,general,spread,td,defense}/, runs/{…}/,
#              evals/{general,spread,td,defense}/ (+ evals/baseline stays shared),
#              legacy root checkpoints/maskable_ppo_selfplay_final.zip
# Wipes park into output/.start_over_last (one slot); ./start_over.sh --undo restores.
#
# After profiles split, scenario_a/scenario_b trees freeze; baseline is a real profile
# forked from scenario_b (same as general/…). Do not treat checkpoints/baseline as a
# disposable legacy alias for scenario_b.

: "${ROOT:=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)}"
AI_ROOT="$ROOT/ai"
BACKEND_DIR="$ROOT/backend"
OUTPUT_DIR="$AI_ROOT/output"
EXPERT_DIR="$OUTPUT_DIR/expert"
JSONL="$EXPERT_DIR/lookahead.jsonl.gz"
NPZ="$EXPERT_DIR/lookahead.npz"
SEED_ZIP="$EXPERT_DIR/maskable_ppo_seed.zip"
# Floor-probe sidecar written next to the seed stem (same basename as SEED_ZIP without .zip).
SEED_SCENARIO_DIFFICULTY="${SEED_ZIP%.zip}.scenario_difficulty.json"
CHECKPOINT_DIR="$OUTPUT_DIR/checkpoints"
RUNS_DIR="$OUTPUT_DIR/runs"
EVAL_DIR="$OUTPUT_DIR/evals"
# Single-slot trash for the last ``start_over`` wipe (``./start_over.sh --undo``).
START_OVER_TRASH="$OUTPUT_DIR/.start_over_last"
SCENARIO_CATALOG="$OUTPUT_DIR/scenario_catalog.json"
CYCLE_LOG="$RUNS_DIR/train_eval_cycles.tsv"
# Fixed-schema time mix (summary.sh); wiped with CYCLE_LOG.
CYCLE_TIME_LOG="$RUNS_DIR/train_eval_cycle_times.tsv"
# Append-only per-episode scenario diary (train+eval); not gated on --verbose.
SCENARIO_DRAWS_LOG="$RUNS_DIR/scenario_draws.log"
# Ephemeral TensorBoard stem for ``train_self_play --phase … --eval-only`` (not a train phase).
EVAL_PHASE_RUNS_DIR="$RUNS_DIR/eval_phase"
LEGACY_ROOT_CHECKPOINT_ZIP="maskable_ppo_selfplay_final.zip"
SCENARIO_TRAINING_EVAL_PROFILE="baseline"
# Post-split unshaped profile tree (forked from scenario_b) — wiped with checkpoint phase.
BASELINE_CHECKPOINT_KEY="baseline"
BACKEND_PORT="${BACKEND_PORT:-18080}"
BASE_URL="${BASE_URL:-http://localhost:${BACKEND_PORT}}"
MVN="${MVN:-$(command -v mvnd 2>/dev/null || command -v mvn)}"
PYTHON="${PYTHON:-$AI_ROOT/.venv/bin/python}"
_LONG_RUNNING_STEM="maskable_ppo_selfplay_final"
# Pre-claim dump: 31000 games × 370/block (legacy regulars=10). Current block = scenarioSlots + 160
# regulars. Scale with frozen legacy regulars so drill passes stay on the pre-claim curve:
# 31000 × 2260 / 370 = 189351 (35 scenarios × 6 diff × 10 passes + 160).
DUMP_GAMES="${DUMP_GAMES:-189351}"
DUMP_THREADS="${DUMP_THREADS:-$(getconf _NPROCESSORS_ONLN 2>/dev/null || sysctl -n hw.ncpu 2>/dev/null || echo 4)}"

# Phases in dependency order (wipe phase N also wipes everything after).
PHASES=(dump pack seed scenario_a scenario_b checkpoint)

die() {
  echo "error: $*" >&2
  exit 1
}

log() {
  echo ""
  echo "==> $*"
}

ensure_python() {
  [[ -x "$PYTHON" ]] || die "missing $PYTHON — create the venv: cd ai && python3 -m venv .venv && .venv/bin/pip install -r requirements.txt"
}

ensure_mvn() {
  [[ -n "$MVN" ]] || die "mvn/mvnd not found on PATH"
}

require_dev_backend() {
  curl -sf "${BASE_URL}/health" >/dev/null 2>&1 \
    || die "backend not reachable at ${BASE_URL}/health — start ./dev.sh from repo root"
}

profile_names() {
  # Checkpoint wipe / CLI validate. Train/eval ``--profile all`` membership lives in
  # Python ``gridiron_ai.model.reward.profiles_for_all`` (baseline + general + spread + defense today).
  local profile="${1:-all}"
  case "$profile" in
    all) printf '%s\n' baseline general spread td defense ;;
    baseline|general|spread|td|defense) printf '%s\n' "$profile" ;;
    *) die "unknown profile: $profile (baseline, general, spread, td, defense, or all)" ;;
  esac
}

# Bare ``--scenario`` (no NAME): refresh catalog from the live backend, then print pins.
# Same formatter as unknown-pin errors in Python — no hard-coded enum names here.
list_training_scenarios() {
  ensure_python
  BASE_URL="$BASE_URL" "$PYTHON" -c '
import os
import sys
from gridiron_ai.train.api.client import GridironClient
from gridiron_ai.train.api.scenarios import format_scenario_pin_options, refresh_catalog

base = os.environ.get("BASE_URL", "http://localhost:18080")
client = GridironClient(base)
try:
    catalog = refresh_catalog(client)
except Exception as exc:
    print(f"failed to refresh scenario catalog from {base}: {exc}", file=sys.stderr)
    print("start the backend (./dev.sh) and retry bare --scenario", file=sys.stderr)
    raise SystemExit(1) from None
finally:
    client.close()
print(f"Available scenarios (number or name; refreshed {len(catalog.entries)} from {base}):")
print(format_scenario_pin_options(catalog))
'
}

# Shared CLI for ./train.sh, ./eval.sh, and train flags forwarded by ./start_over.sh.
# Conceptual + phase-based only (phase / profile / scenario). Ship just what we need now —
# never a free-form model path (asks are always “this phase’s artifact”); edit source for
# one-offs instead of stacking escape-hatch flags.
# Help is kind-specific (train vs eval) — same flag parser, different usage text.
train_cli_usage() {
  local kind="${1:?train_cli_usage needs train|eval}"
  local rc="${2:-0}"
  case "$kind" in
    train)
      cat <<'EOF'
Usage (from ai/; backend must be up — ./dev.sh from repo root):

  ./train.sh
  ./train.sh --profile td
  ./train.sh --scenario MARKED_RUN
  ./train.sh --scenario 14,23 --cycles 1
  ./train.sh --scenario                   # refresh catalog + list drills

Options:
  --profile baseline|general|spread|td|defense|all   profile (default: all)
  --scenario [NAME[,NAME…]]        one or more drills (comma-separated pins/names;
                                   skips full-game train/eval);
                                   bare --scenario refreshes catalog then lists drills
  --cycles N                       stop after N train/eval cycles (default: forever)
  --train-heuristic N              PPO timesteps vs HEURISTIC per cycle (0 = skip)
  --train-lookahead N              PPO timesteps vs LOOKAHEAD per cycle (0 = skip)
  --train-onnx N                   PPO timesteps per ONNX profile seat (general,defense; 0 = skip)
  --eval-heuristic N               eval games vs HEURISTIC (every 4 visits/profile; 0 = skip)
  --eval-lookahead N               eval games vs LOOKAHEAD (every 4 visits/profile; 0 = skip)
  --eval-onnx N                    eval games per ONNX profile (general,defense; same cadence; 0 = skip)
  --eval-episode-mode EVAL|TRAIN   eval episodeMode (default EVAL=unaided; TRAIN=soft-mask logit bias on + claim soft-mask search)
  --verbose                        scenario eval opening-mispick policy_diag; also drill PASS + PPO update evidence
  --super-verbose                  implies --verbose; also dumps full ranked legal menu (idx/probs) on THEM mispicks
  --skip-scenarios                 skip scenario train
  --train-scenario-learning N      PPO timesteps per drill below max difficulty
  --train-scenario-mastered N      PPO timesteps per drill at max while pack climbs
  --force-promote                  persist next phase gate without live curriculum
                                   (already at profiles: sticky full-game unlock)
  --from-scratch                   scenario_a only: random-init PPO — no expert
                                   clone weights. Opposite of the default fork from
                                   maskable_ppo_seed.zip. Skips dump/pack/clone even
                                   when the seed zip is missing; does not delete it.
                                   Skips the climb-until-fail floor probe (all drills
                                   start at d0). ./start_over.sh --phase scenario_a
                                   --from-scratch … (want expert prior after a shape
                                   change? wipe --phase seed)

Mix defaults live in scripts/train_self_play.py / TRAINING_ROADMAP.md.
EOF
      ;;
    eval)
      cat <<'EOF'
Usage (from ai/; backend must be up — ./dev.sh from repo root):

  ./eval.sh
  ./eval.sh --profile td
  ./eval.sh --scenario MARKED_RUN
  ./eval.sh --scenario 14,23 --difficulty 5
  ./eval.sh --scenario                    # refresh catalog + list drills
  ./eval.sh --phase scenario_a

Options:
  --profile baseline|general|spread|td|defense|all   profile (default: all)
  --scenario [NAME[,NAME…]]        one or more drills (comma-separated pins/names;
                                   skips full-game eval);
                                   bare --scenario refreshes catalog then lists drills
  --difficulty N                   pin drill difficulty 0–5 (requires --scenario; ignores curriculum JSON)
  --cycles N                       how many eval passes (default: once per profile target)
  --eval-heuristic N               eval games vs HEURISTIC (each pass; 0 = skip)
  --eval-lookahead N               eval games vs LOOKAHEAD (each pass; 0 = skip)
  --eval-onnx N                    eval games per ONNX profile (general,defense; each pass; 0 = skip)
  --eval-episode-mode EVAL|TRAIN   eval episodeMode (default EVAL=unaided; TRAIN=soft-mask logit bias on + claim soft-mask search)
  --verbose                        scenario eval opening-mispick policy_diag; also drill PASS evidence
  --super-verbose                  implies --verbose; also dumps full ranked legal menu (idx/probs) on THEM mispicks
  --phase seed|scenario_a|scenario_b  load the zip that phase produced (seed end =
                                   scenario_a start; scenario_a end = scenario_b start); read-only; one pass
  --skip-scenarios                 skip scenario eval

Eval defaults live in scripts/train_self_play.py / TRAINING_ROADMAP.md.
EOF
      ;;
    *) die "train_cli_usage: unknown kind $kind (train|eval)" ;;
  esac
  exit "$rc"
}

# Set by train_cli_parse; read in train.sh / eval.sh / start_over.sh.
TRAIN_CLI_PROFILE="all"
TRAIN_CLI_FORWARD=()

# Parse train/eval CLI flags into TRAIN_CLI_PROFILE and TRAIN_CLI_FORWARD for train_self_play.py.
# First arg is help kind: train | eval (selects ./train.sh vs ./eval.sh usage text).
train_cli_parse() {
  local kind="${1:?train_cli_parse needs train|eval}"
  shift
  local help_script
  case "$kind" in
    train) help_script="./train.sh" ;;
    eval) help_script="./eval.sh" ;;
    *) die "train_cli_parse: unknown kind $kind (train|eval)" ;;
  esac
  TRAIN_CLI_PROFILE="all"
  # bash 3.2 + set -u: TRAIN_CLI_FORWARD=() here unsets the global array.
  unset TRAIN_CLI_FORWARD
  while [[ $# -gt 0 ]]; do
    case "$1" in
      -h|--help) train_cli_usage "$kind" 0 ;;
      --profile)
        TRAIN_CLI_PROFILE="${2:?missing value for --profile}"
        profile_names "$TRAIN_CLI_PROFILE" >/dev/null
        shift 2
        ;;
      --force-promote|--skip-scenarios|--verbose|--super-verbose|--from-scratch)
        TRAIN_CLI_FORWARD+=("$1")
        shift
        ;;
      --scenario)
        if [[ $# -lt 2 || -z "${2:-}" ]]; then
          list_training_scenarios
          exit 0
        fi
        TRAIN_CLI_FORWARD+=("$1" "$2")
        shift 2
        ;;
      --difficulty|--cycles|--train-heuristic|--train-lookahead|--train-onnx|--eval-heuristic|--eval-lookahead|--eval-onnx|--eval-episode-mode|--train-scenario-learning|--train-scenario-mastered|--phase)
        TRAIN_CLI_FORWARD+=("$1" "${2:?missing value for $1}")
        shift 2
        ;;
      --)
        die "'--' is not used — pass flags directly (see ${help_script} --help)"
        ;;
      *) die "unknown arg: $1 (see ${help_script} --help)" ;;
    esac
  done
}

validate_phase() {
  local phase="$1"
  local p
  for p in "${PHASES[@]}"; do
    [[ "$p" == "$phase" ]] && return 0
  done
  die "unknown phase: $phase (one of: ${PHASES[*]})"
}

phase_index() {
  local phase="$1" i
  for i in "${!PHASES[@]}"; do
    if [[ "${PHASES[$i]}" == "$phase" ]]; then
      echo "$i"
      return 0
    fi
  done
  die "unknown phase: $phase"
}

step_dump() {
  log "Dump expert games (games=$DUMP_GAMES threads=$DUMP_THREADS → $JSONL)"
  echo "  note: full dump is long-running; override with DUMP_GAMES=… if you need a smaller run"
  ensure_mvn
  mkdir -p "$EXPERT_DIR"
  # Relative --out from backend/ so it lands in ai/output/expert/.
  local out_rel="../ai/output/expert/lookahead.jsonl.gz"
  local mvn_args=()
  [[ "${MVN##*/}" == mvnd ]] && mvn_args+=(--raw-streams)
  # Port 0 = ephemeral bind so dump does not fight ./dev.sh (:18080).
  (
    cd "$BACKEND_DIR"
    "$MVN" ${mvn_args[@]+"${mvn_args[@]}"} -Dmaven.test.skip=true spring-boot:run \
      -Dspring-boot.run.arguments="--export-expert --server.port=0 --games=${DUMP_GAMES} --threads=${DUMP_THREADS} --out=${out_rel}"
  )
  [[ -f "$JSONL" ]] || die "expected dump missing: $JSONL"
}

step_pack() {
  log "Pack expert dump → $NPZ (also writes chosen-move kind stats)"
  ensure_python
  [[ -f "$JSONL" ]] || die "expert dump not found: $JSONL"
  (
    cd "$AI_ROOT"
    "$PYTHON" -m scripts.import_expert --in "$JSONL" --out "$NPZ"
  )
}

step_clone_seed() {
  log "Behavioral-clone expert into seed zip → $SEED_ZIP"
  ensure_python
  [[ -f "$NPZ" ]] || die "expert npz not found: $NPZ"
  mkdir -p "$EXPERT_DIR"
  (
    cd "$AI_ROOT"
    "$PYTHON" -m scripts.clone_expert --in "$NPZ" --to "$SEED_ZIP"
  )
  # Fresh clone only (ensure_train_prereqs skips this when the zip already exists).
  require_dev_backend
  log "Seed health eval (--phase seed)"
  (
    cd "$AI_ROOT"
    "$PYTHON" -m scripts.train_self_play \
      --base-url "$BASE_URL" \
      --profile baseline \
      --eval-only \
      --phase seed \
      --cycles 1
  )
}

# Build any missing shared artifacts (dump → pack → seed). Profile zips are forked in Python
# from scenario_b — do not copy the expert seed onto shaped checkpoints here.
# Seed is only for forking scenario_a. Skip the expert chain when:
#   - ``--from-scratch`` random-inits scenario_a
#   - pipeline stage is past scenario_a (``scenario_b`` / ``profiles``)
#   - pipeline stage is scenario_a and that long-running zip already exists
ensure_train_prereqs() {
  ensure_python

  local from_scratch=false
  local arg
  for arg in ${TRAIN_CLI_FORWARD[@]+"${TRAIN_CLI_FORWARD[@]}"}; do
    if [[ "$arg" == "--from-scratch" ]]; then
      from_scratch=true
      break
    fi
  done
  if [[ "$from_scratch" == true ]]; then
    log "Skipping expert dump/pack/clone (--from-scratch; random scenario_a init)"
    return 0
  fi

  local stage
  stage="$(pipeline_stage)"
  case "$stage" in
    scenario_b|profiles)
      log "Skipping expert dump/pack/clone (pipeline stage=$stage; seed not needed)"
      return 0
      ;;
    scenario_a)
      if [[ -f "$CHECKPOINT_DIR/scenario_a/${_LONG_RUNNING_STEM}.zip" ]]; then
        log "Skipping expert dump/pack/clone (pipeline stage=scenario_a zip present)"
        return 0
      fi
      ;;
    *)
      die "unexpected pipeline stage: $stage"
      ;;
  esac

  if [[ ! -f "$SEED_ZIP" ]]; then
    if [[ -f "$NPZ" ]]; then
      require_expert_npz_schema_current "$NPZ"
      log "Reusing packed expert $NPZ"
    else
      if [[ ! -f "$JSONL" ]]; then
        step_dump
      else
        log "Reusing expert dump $JSONL"
      fi
      step_pack
    fi
    step_clone_seed
  else
    log "Reusing seed zip $SEED_ZIP"
  fi
}

# Join-era schema-23 npz still sits on disk after the catalog cut; refuse reuse so
# ``./train.sh`` does not spend a clone epoch then die mid-import.
require_expert_npz_schema_current() {
  local npz="$1"
  ensure_python
  local schema=""
  if ! schema="$(
    cd "$AI_ROOT"
    "$PYTHON" -c "import numpy as np,sys; from gridiron_ai.model.constants import SCHEMA_VERSION; d=np.load(sys.argv[1], allow_pickle=False); s=int(d['schema_version']); print(s); raise SystemExit(0 if s==SCHEMA_VERSION else 1)" "$npz"
  )"; then
    die "stale expert npz schema=${schema:-?} at $npz (harness wants current SCHEMA_VERSION) — delete/park $NPZ and $JSONL then re-dump, or pass --from-scratch"
  fi
}

# ``checkpoints/pipeline.json`` stage (default scenario_a when the file is missing).
pipeline_stage() {
  ensure_python
  (
    cd "$AI_ROOT"
    "$PYTHON" -c "from gridiron_ai.train.persistence.pipeline import load_pipeline; print(load_pipeline().stage)"
  )
}

# When true, wipe helpers park under ``START_OVER_TRASH`` instead of deleting.
_START_OVER_TRASH_ACTIVE=false

_begin_start_over_trash() {
  local phase="$1"
  local profile="$2"
  # Keep only the latest wipe.
  rm -rf "$START_OVER_TRASH"
  mkdir -p "$START_OVER_TRASH/tree"
  : >"$START_OVER_TRASH/manifest"
  printf '%s\n' "$phase" >"$START_OVER_TRASH/phase"
  printf '%s\n' "$profile" >"$START_OVER_TRASH/profile"
  date -u +%Y-%m-%dT%H:%M:%SZ >"$START_OVER_TRASH/wiped_at"
  if [[ -f "$CHECKPOINT_DIR/pipeline.json" ]]; then
    cp "$CHECKPOINT_DIR/pipeline.json" "$START_OVER_TRASH/pipeline.json"
  fi
  _START_OVER_TRASH_ACTIVE=true
}

_end_start_over_trash() {
  _START_OVER_TRASH_ACTIVE=false
  if [[ -s "$START_OVER_TRASH/manifest" ]]; then
    log "Last wipe parked at $START_OVER_TRASH — restore with: ./start_over.sh --undo"
  else
    # Nothing existed to park (already clean).
    rm -rf "$START_OVER_TRASH"
  fi
}

_park_path() {
  local path="$1"
  local rel dest
  [[ -e "$path" ]] || return 0
  if [[ "$_START_OVER_TRASH_ACTIVE" != true ]]; then
    if [[ -d "$path" && ! -L "$path" ]]; then
      rm -rf "$path"
    else
      rm -f "$path"
    fi
    echo "  removed $path"
    return 0
  fi
  case "$path" in
    "$OUTPUT_DIR"/*) rel="${path#"$OUTPUT_DIR"/}" ;;
    *)
      die "start_over trash: path not under output/: $path"
      ;;
  esac
  dest="$START_OVER_TRASH/tree/$rel"
  mkdir -p "$(dirname "$dest")"
  if [[ -e "$dest" ]]; then
    rm -rf "$dest"
  fi
  mv "$path" "$dest"
  printf '%s\n' "$rel" >>"$START_OVER_TRASH/manifest"
  echo "  parked $path"
}

undo_start_over() {
  local rel parked dest phase profile wiped_at
  [[ -f "$START_OVER_TRASH/manifest" ]] || die "no start_over trash to undo ($START_OVER_TRASH)"
  phase="$(cat "$START_OVER_TRASH/phase" 2>/dev/null || echo "?")"
  profile="$(cat "$START_OVER_TRASH/profile" 2>/dev/null || echo "?")"
  wiped_at="$(cat "$START_OVER_TRASH/wiped_at" 2>/dev/null || echo "?")"
  log "Undo start_over (phase=$phase profile=$profile wiped_at=$wiped_at)"
  while IFS= read -r rel || [[ -n "$rel" ]]; do
    [[ -n "$rel" ]] || continue
    parked="$START_OVER_TRASH/tree/$rel"
    dest="$OUTPUT_DIR/$rel"
    [[ -e "$parked" ]] || die "trash missing parked path: $parked"
    mkdir -p "$(dirname "$dest")"
    if [[ -e "$dest" ]]; then
      rm -rf "$dest"
      echo "  replaced $dest"
    fi
    mv "$parked" "$dest"
    echo "  restored $dest"
  done <"$START_OVER_TRASH/manifest"
  if [[ -f "$START_OVER_TRASH/pipeline.json" ]]; then
    mkdir -p "$CHECKPOINT_DIR"
    cp "$START_OVER_TRASH/pipeline.json" "$CHECKPOINT_DIR/pipeline.json"
    echo "  restored $CHECKPOINT_DIR/pipeline.json"
  fi
  rm -rf "$START_OVER_TRASH"
  log "Undo complete (trash cleared)"
}

wipe_dump() {
  local log
  _park_path "$JSONL"
  shopt -s nullglob
  for log in "$EXPERT_DIR"/export-*.log; do
    _park_path "$log"
  done
  shopt -u nullglob
}

wipe_pack() {
  _park_path "$NPZ"
}

wipe_seed() {
  _park_path "$SEED_ZIP"
  _rm_file "$SEED_SCENARIO_DIFFICULTY"
}

_rm_tree() {
  _park_path "$1"
}

_rm_file() {
  local path="$1"
  # Only park real files (match prior wipe behavior).
  if [[ -f "$path" ]] || [[ "$_START_OVER_TRASH_ACTIVE" == true && -e "$path" ]]; then
    _park_path "$path"
  fi
}

wipe_phase_dir() {
  _rm_tree "$CHECKPOINT_DIR/$1"
  _rm_tree "$RUNS_DIR/$1"
}

# Scenario training shared artifacts (catalog + cycle/draws logs + eval_phase + baseline evals).
# Wiping evals/baseline is intentional on scenario start_over — that also drops the synthetic
# summary scenario_b row. Checkpoint migration must never call this.
wipe_scenario_training_shared() {
  _rm_tree "$EVAL_DIR/$SCENARIO_TRAINING_EVAL_PROFILE"
  _rm_tree "$EVAL_PHASE_RUNS_DIR"
  _rm_file "$SCENARIO_CATALOG"
  _rm_file "$CYCLE_LOG"
  _rm_file "$CYCLE_TIME_LOG"
  _rm_file "$RUNS_DIR/train_eval_cycle_walls.tsv" # pre-rename sidecar
  _rm_file "$SCENARIO_DRAWS_LOG"
}

wipe_scenario_a() {
  wipe_phase_dir scenario_a
  # Seed zip stays; park floors so fork does not copy stale levels and skip the probe.
  _rm_file "$SEED_SCENARIO_DIFFICULTY"
}

wipe_scenario_b() {
  wipe_phase_dir scenario_b
}

wipe_profile_checkpoints() {
  local profile="${1:-all}"
  local name
  while IFS= read -r name; do
    wipe_phase_dir "$name"
    # baseline evals are shared with the synthetic pre-split summary row — never wipe
    # evals/baseline here; only wipe shaped profile eval dirs.
    if [[ "$name" != "$BASELINE_CHECKPOINT_KEY" ]]; then
      _rm_tree "$EVAL_DIR/$name"
    fi
  done < <(profile_names "$profile")
  _rm_file "$CHECKPOINT_DIR/$LEGACY_ROOT_CHECKPOINT_ZIP"
}

wipe_checkpoint() {
  local profile="${1:-all}"
  log "Wipe profile artifacts (profile=$profile)"
  wipe_profile_checkpoints "$profile"
}

# Wipe starting at $1 through checkpoint. Profile only scopes the checkpoint phase.
# Artifacts are parked in ``START_OVER_TRASH`` (replacing any prior slot) for ``--undo``.
wipe_from_phase() {
  local phase="$1"
  local profile="${2:-all}"
  local start idx
  local wipe_scenario_shared=false
  local wipe_cycle_log=false
  validate_phase "$phase"
  start="$(phase_index "$phase")"
  log "Wipe from phase=$phase through checkpoint (profile scope for checkpoint=$profile)"
  _begin_start_over_trash "$phase" "$profile"
  for idx in "${!PHASES[@]}"; do
    if (( idx < start )); then
      continue
    fi
    case "${PHASES[$idx]}" in
      dump) wipe_dump ;;
      pack) wipe_pack ;;
      seed) wipe_seed ;;
      scenario_a)
        wipe_scenario_a
        wipe_scenario_shared=true
        wipe_cycle_log=true
        ;;
      scenario_b)
        wipe_scenario_b
        wipe_scenario_shared=true
        wipe_cycle_log=true
        ;;
      checkpoint)
        wipe_checkpoint "$profile"
        wipe_cycle_log=true
        ;;
    esac
  done
  if [[ "$wipe_scenario_shared" == true ]]; then
    log "Wipe scenario-training shared artifacts"
    wipe_scenario_training_shared
  elif [[ "$wipe_cycle_log" == true ]]; then
    _rm_file "$CYCLE_LOG"
    _rm_file "$CYCLE_TIME_LOG"
    _rm_file "$RUNS_DIR/train_eval_cycle_walls.tsv" # pre-rename sidecar
  fi
  rewind_pipeline "$phase" "$profile"
  _end_start_over_trash
}

# Saved pipeline position (checkpoints/pipeline.json) must forget the stages just wiped.
rewind_pipeline() {
  local phase="$1"
  local profile="$2"
  local stage
  case "$phase" in
    dump|pack|seed|scenario_a) stage=scenario_a ;;
    scenario_b) stage=scenario_b ;;
    checkpoint) stage=profiles ;;
  esac
  ensure_python
  (
    cd "$AI_ROOT"
    "$PYTHON" -m gridiron_ai.train.pipeline_state rewind "$stage" --profile "$profile"
  )
}
