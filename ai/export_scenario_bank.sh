#!/usr/bin/env bash
# Headless scenario-bank JSONL dump (seeded-dice reachability vs passingLegal).
#
# Runs until you Ctrl-C (default). Each finished opening is appended + fsynced — prior lines stay.
# The opening in flight when you interrupt is dropped.
#
# Usage (from ai/):
#   ./export_scenario_bank.sh
#   OPENINGS=100 ./export_scenario_bank.sh          # finite
#   DIFFICULTY=3 SCENARIO=CLAIM_STAR_TURN ./export_scenario_bank.sh
#   OUT=../ai/output/scenario-bank/live ./export_scenario_bank.sh   # resume into same dir
#
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
# shellcheck source=common.sh
source "$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)/common.sh"

# 0 = forever (round-robin scenarios × difficulties until Ctrl-C).
OPENINGS="${OPENINGS:-0}"
DIFFICULTY="${DIFFICULTY:-0-5}"
# Empty → Kotlin DEFAULT_SCENARIOS (Star Turn, Clean Sweep, Keep Running, All Hands).
SCENARIO="${SCENARIO:-}"
# Stable default so restart/Ctrl-C resume appends the same files.
OUT="${OUT:-$OUTPUT_DIR/scenario-bank/live}"

case "${1:-}" in
  -h|--help)
    cat <<'EOF'
Usage: ./export_scenario_bank.sh

  Default: run forever (OPENINGS=0). Ctrl-C stops; finished JSONL lines are already on disk.

Env:
  OPENINGS     0 = forever (default); N = that many rounds per (scenario, difficulty)
  DIFFICULTY   single N or N-M (default: 0-5)
  SCENARIO     comma list, or empty for all four
  OUT          output directory (default: ai/output/scenario-bank/live)

Examples:
  ./export_scenario_bank.sh
  OPENINGS=100 ./export_scenario_bank.sh
  SCENARIO=CLAIM_STAR_TURN ./export_scenario_bank.sh
EOF
    exit 0
    ;;
esac

ensure_mvn
mkdir -p "$OUT"

out_rel="$(python3 - <<PY
from pathlib import Path
print(Path("$OUT").resolve().relative_to(Path("$BACKEND_DIR").resolve()))
PY
)"

args="--export-scenario-bank --server.port=0 --openings=${OPENINGS} --difficulty=${DIFFICULTY} --out=${out_rel}"
if [[ -n "$SCENARIO" ]]; then
  args+=" --scenario=${SCENARIO}"
fi

if [[ "$OPENINGS" == "0" ]]; then
  log "Scenario bank FOREVER difficulty=${DIFFICULTY} scenario=${SCENARIO:-ALL_FOUR} → $OUT (Ctrl-C to stop)"
else
  log "Scenario bank openings=${OPENINGS} difficulty=${DIFFICULTY} scenario=${SCENARIO:-ALL_FOUR} → $OUT"
fi

(
  cd "$BACKEND_DIR"
  if xattr -l target 2>/dev/null | grep -q com.apple.quarantine; then
    xattr -cr target || true
  fi
  mvn_args=()
  [[ "${MVN##*/}" == mvnd ]] && mvn_args+=(--raw-streams)
  "$MVN" ${mvn_args[@]+"${mvn_args[@]}"} -Dmaven.test.skip=true spring-boot:run \
    -Dspring-boot.run.arguments="${args}"
) && status=0 || status=$?

# Ctrl-C / SIGINT often exits 130 — still a successful "stop", not a script failure.
if [[ "$status" -eq 130 ]] || [[ "$status" -eq 143 ]]; then
  log "Stopped (signal). Finished openings are under $OUT"
  exit 0
fi
if [[ "$status" -ne 0 ]]; then
  exit "$status"
fi
log "Done. JSONL under $OUT"
