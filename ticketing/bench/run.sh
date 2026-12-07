#!/usr/bin/env bash
# Runs every strategy x scenario with k6 (docker) and stores k6 summary + /admin/stats in bench/results/.
# Prereqs: docker compose up -d; bench/setup-db.sh (once); app running with: ./mvnw spring-boot:run -Dspring-boot.run.profiles=dev,benchmark
# Usage: bench/run.sh [BASE_URL]
set -euo pipefail
cd "$(dirname "$0")"
BASE="${1:-http://localhost:8080}"
STRATEGIES=(PESSIMISTIC OPTIMISTIC REDIS_HOLD)
SCENARIOS=(high low)
mkdir -p results

# Always leave the benchmark DB clean, even on failure/Ctrl-C.
trap 'echo "cleanup..."; curl -sf -XPOST "$BASE/admin/cleanup" || true; echo' EXIT

k6run() { # scenario strategy outfile
  # Native k6 (install from https://grafana.com/docs/k6/). The grafana/k6 docker image can't reach a
  # WSL-hosted app under Docker Desktop, so docker isn't used here.
  k6 run --quiet -e BASE="$BASE" -e SCENARIO="$1" -e STRATEGY="$2" \
    --summary-export="results/$3.k6.json" booking.js >/dev/null
  curl -sf "$BASE/admin/stats" >"results/$3.stats.json"
}

echo "warmup..."
k6run high PESSIMISTIC warmup
k6run low OPTIMISTIC warmup
rm -f results/warmup.*

for sc in "${SCENARIOS[@]}"; do
  for st in "${STRATEGIES[@]}"; do
    echo "$sc / $st"
    k6run "$sc" "$st" "$sc-$st"
  done
done
python3 summarize.py
