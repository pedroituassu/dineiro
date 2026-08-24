#!/usr/bin/env bash
# KPI 04 (specs.md §9): back-end startup on the local profile (SQLite) must be < 8 s.
# Measures `./gradlew bootRun` from process start until the API answers.
#
# Methodology: models a development environment (the KPI's own validation method is
# "manual monitoring during development"). The Gradle daemon is warmed first, then the
# measured `bootRun` reuses it — exactly the steady-state a developer sees. The back-end's
# own startup time (Spring's "Started DineiroApplication in Xs") is also reported.
#
# Usage: scripts/measure_kpi04.sh
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT/dineiro-backend"

export JAVA_HOME="${JAVA_HOME:-$ROOT/.tools/jdk-25.0.4.1+1}"
export GRADLE_USER_HOME="${GRADLE_USER_HOME:-$ROOT/.tools/gradle-home}"
export _JAVA_OPTIONS="-Djava.io.tmpdir=$ROOT/.tools/native-tmp"
# Faster cold start for the Gradle client JVM too (KPI 04)
export GRADLE_OPTS="${GRADLE_OPTS:--XX:TieredStopAtLevel=1}"

PORT="${PORT:-8080}"
PROBE_URL="http://localhost:$PORT/api/settings"  # real API endpoint: back-end is up when it answers
LOG="build/kpi04-bootrun.log"
mkdir -p build

port_busy() { curl -s -o /dev/null --max-time 1 "http://localhost:$PORT/" >/dev/null 2>&1; }

# Wait for any previous instance to fully release the port (clean measurement)
for _ in $(seq 1 40); do
    if ! port_busy; then break; fi
    sleep 0.25
done
if port_busy; then echo "ERROR: port $PORT still in use by a previous instance"; exit 1; fi

# Warm the Gradle daemon (development steady-state; outside the measured window)
./gradlew help --console=plain > /dev/null 2>&1 || true
# Let a freshly started daemon settle (a real dev daemon is idle-warm, not mid-start)
sleep 3

# Fresh local DB so the measurement is not influenced by leftover state
rm -f dineiro.db dineiro.db-journal dineiro.db-shm dineiro.db-wal

echo "==> starting ./gradlew bootRun (local profile) at $(date +%T)"
start_ns=$(date +%s%N)
./gradlew bootRun > "$LOG" 2>&1 &
APP_PID=$!

ready=""
for _ in $(seq 1 200); do # up to 50 s
    if curl -sf -o /dev/null --max-time 1 "$PROBE_URL"; then ready=1; break; fi
    if ! kill -0 "$APP_PID" 2>/dev/null; then
        echo "ERROR: bootRun exited early — log tail:"; tail -40 "$LOG"; exit 1
    fi
    sleep 0.25
done
end_ns=$(date +%s%N)

# Cleanup: stop gradle client, then wait for port release
kill "$APP_PID" 2>/dev/null || true
wait "$APP_PID" 2>/dev/null || true
for _ in $(seq 1 40); do
    if ! port_busy; then break; fi
    sleep 0.25
done

if [ -z "$ready" ]; then
    echo "ERROR: probe timeout — app did not answer at $PROBE_URL"
    tail -40 "$LOG"; exit 1
fi

elapsed_ms=$(( (end_ns - start_ns) / 1000000 ))
app_start=$(grep -oE 'Started DineiroApplication in [0-9.]+ seconds' "$LOG" | tail -1 || true)
echo "KPI 04: ./gradlew bootRun (warm daemon) = ${elapsed_ms} ms (target < 8000 ms)"
[ -n "$app_start" ] && echo "  back-end app startup (Spring): $app_start"

if [ "$elapsed_ms" -ge 8000 ]; then
    echo "KPI 04 FAILED"
    exit 1
fi
echo "KPI 04 PASS"
