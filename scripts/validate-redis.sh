#!/usr/bin/env bash
#
# Boot the app in the `prod` Spring profile against Neon + the managed Redis
# (Upstash), locally, to verify the Redis TLS + password wiring before deploying.
# It reads Neon's connection strings from .env.local and the Upstash credentials
# from .env.redis.local (both gitignored), boots with the Kafka relay and
# crop-history consumer disabled, then hits /actuator/health and checks that the
# `redis` health component is UP — its PING only succeeds if the TLS handshake
# and AUTH both work. No credential is ever printed.
#
# Create .env.redis.local (gitignored) from your Upstash database's details:
#   REDIS_HOST=<your-db>.upstash.io
#   REDIS_PORT=6379
#   REDIS_PASSWORD=<password>
#   REDIS_SSL_ENABLED=true
#
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
# shellcheck source=scripts/lib/cloud-env.sh
. "$ROOT/scripts/lib/cloud-env.sh"

REDIS_ENV="$ROOT/.env.redis.local"
[ -f "$REDIS_ENV" ] || { echo "ERROR: $REDIS_ENV not found (see header for the format)"; exit 1; }

load_neon_env "$ROOT/.env.local"

# Load Upstash vars. Their names already match Spring's env bindings
# (REDIS_HOST/REDIS_PORT/REDIS_PASSWORD/REDIS_SSL_ENABLED), so no transform.
set -a
# shellcheck disable=SC1090
. "$REDIS_ENV"
set +a
: "${REDIS_HOST:?REDIS_HOST missing from .env.redis.local}"
: "${REDIS_SSL_ENABLED:?REDIS_SSL_ENABLED missing from .env.redis.local}"
echo "Redis host          : $REDIS_HOST:${REDIS_PORT:-6379} (ssl=$REDIS_SSL_ENABLED)"
echo

export SPRING_PROFILES_ACTIVE=prod
export OUTBOX_RELAY_ENABLED=false
export CROPHISTORY_CONSUMER_ENABLED=false
# Surface per-component health so we can read the `redis` status specifically.
# Only set for this local run, not in the committed config.
export MANAGEMENT_ENDPOINT_HEALTH_SHOW_DETAILS=always

JAVA_BIN="$(resolve_java)"
[ -n "$JAVA_BIN" ] || { echo "ERROR: no JDK >= 21 found (PATH or ~/.gradle/jdks)"; exit 1; }
echo "Using JDK: $JAVA_BIN ($("$JAVA_BIN" -version 2>&1 | head -1))"
echo

JAR="$(build_boot_jar "$ROOT")"
[ -n "$JAR" ] || { echo "ERROR: bootJar not found under backend/build/libs"; exit 1; }

LOG="$(mktemp -t redis-validate.XXXXXX)"
echo "Booting app (prod profile, relay+consumer OFF, Redis ON). Logs -> $LOG"
echo

"$JAVA_BIN" -jar "$JAR" > "$LOG" 2>&1 &
APP_PID=$!
cleanup() { kill "$APP_PID" 2>/dev/null || true; wait "$APP_PID" 2>/dev/null || true; }
trap cleanup EXIT

STARTED=0
for _ in $(seq 1 120); do
  kill -0 "$APP_PID" 2>/dev/null || break
  if grep -q "Started FincariaApplication" "$LOG"; then STARTED=1; break; fi
  if grep -Eq "APPLICATION FAILED TO START|Unable to obtain connection" "$LOG"; then break; fi
  sleep 1
done

if [ "$STARTED" != "1" ]; then
  echo "VERDICT: FAIL — app did not start. Last 30 log lines:"
  tail -n 30 "$LOG" || true
  exit 1
fi

HEALTH="$(curl -fsS http://localhost:8080/actuator/health 2>/dev/null || true)"
REDIS_STATUS="$(printf '%s' "$HEALTH" | python3 -I -c \
  'import sys,json; print(json.load(sys.stdin).get("components",{}).get("redis",{}).get("status","MISSING"))' \
  2>/dev/null || echo PARSE_ERROR)"

echo "===== /actuator/health ====="
printf '%s\n' "$HEALTH"
echo "============================"
echo "Redis component status: $REDIS_STATUS"
echo

if [ "$REDIS_STATUS" = "UP" ]; then
  echo "VERDICT: PASS — the app reached Upstash Redis over TLS with AUTH (health PING succeeded)."
  exit 0
else
  echo "VERDICT: FAIL — Redis health is '$REDIS_STATUS'. Redis-related log lines:"
  grep -Ei "redis|lettuce|ssl|auth" "$LOG" | tail -n 30 || true
  exit 1
fi
