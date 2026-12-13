#!/usr/bin/env bash
#
# Boot the app in the `prod` Spring profile against Neon, locally, to verify the
# managed-Postgres wiring before deploying anywhere. It reads Neon's connection
# strings from .env.local, converts them to the JDBC URL + user/password Spring
# expects (pooled endpoint for the runtime datasource, direct for Flyway), and
# boots with the Kafka relay and crop-history consumer disabled so this run
# exercises only the Neon datasource and Flyway migrations. No credential is ever
# printed.
#
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
# shellcheck source=scripts/lib/cloud-env.sh
. "$ROOT/scripts/lib/cloud-env.sh"

load_neon_env "$ROOT/.env.local"
echo

export SPRING_PROFILES_ACTIVE=prod
export OUTBOX_RELAY_ENABLED=false
export CROPHISTORY_CONSUMER_ENABLED=false

JAVA_BIN="$(resolve_java)"
[ -n "$JAVA_BIN" ] || { echo "ERROR: no JDK >= 21 found (PATH or ~/.gradle/jdks)"; exit 1; }
echo "Using JDK: $JAVA_BIN ($("$JAVA_BIN" -version 2>&1 | head -1))"
echo

JAR="$(build_boot_jar "$ROOT")"
[ -n "$JAR" ] || { echo "ERROR: bootJar not found under backend/build/libs"; exit 1; }

LOG="$(mktemp -t neon-prod-validate.XXXXXX)"
echo "Booting app (prod profile, relay+consumer OFF). Logs -> $LOG"
echo

"$JAVA_BIN" -jar "$JAR" > "$LOG" 2>&1 &
APP_PID=$!
cleanup() { kill "$APP_PID" 2>/dev/null || true; wait "$APP_PID" 2>/dev/null || true; }
trap cleanup EXIT

OK=0
for _ in $(seq 1 120); do
  kill -0 "$APP_PID" 2>/dev/null || break
  if grep -q "Started FincariaApplication" "$LOG"; then OK=1; break; fi
  if grep -Eq "APPLICATION FAILED TO START|SchemaManagementException|Schema-validation|FlywayException|Migration .* failed|Unable to obtain connection" "$LOG"; then OK=0; break; fi
  sleep 1
done

echo "===== Flyway / schema / startup lines ====="
grep -Ei "flyway|migrat|schema-validation|Started FincariaApplication|FAILED TO START|Hikari" "$LOG" | tail -n 40 || true
echo "==========================================="
echo

if [ "$OK" = "1" ]; then
  echo "VERDICT: PASS — context started; Flyway migrations applied and Hibernate validate OK against Neon."
  exit 0
else
  echo "VERDICT: FAIL — full log at: $LOG"
  echo "(last 30 lines below)"
  tail -n 30 "$LOG" || true
  exit 1
fi
