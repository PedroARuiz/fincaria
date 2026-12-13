#!/usr/bin/env bash
#
# End-to-end smoke test against a running fincaria instance. Exercises the full
# stack: user registration and JWT login, the crop-type catalog (served through
# the Redis cache), farm creation (writes to Postgres, calls the cadastral
# registry, records an outbox event) and listing farms back.
#
# Usage: scripts/e2e-smoke.sh [BASE_URL]   (default: the Fly deployment)
#
set -euo pipefail

BASE_URL="${1:-https://fincaria.fly.dev}"
EMAIL="e2e+$(date +%s)@fincaria.test"
PASSWORD="E2ePassw0rd!"
CADASTRAL_REF="7837301VG8173B0001TT"   # a checksum-valid reference (from tests)

jget() { python3 -I -c "import sys,json; print(json.load(sys.stdin)$1)"; }
pass() { printf '  \033[32mPASS\033[0m %s\n' "$1"; }
fail() { printf '  \033[31mFAIL\033[0m %s\n' "$1"; exit 1; }

echo "Target: $BASE_URL"
echo "User:   $EMAIL"
echo

echo "== 1. Register user (POST /api/v1/users) =="
USER_RESP="$(curl -sS --max-time 90 -X POST "$BASE_URL/api/v1/users" \
  -H 'Content-Type: application/json' \
  -d "{\"name\":\"E2E Smoke\",\"email\":\"$EMAIL\",\"password\":\"$PASSWORD\"}")"
echo "$USER_RESP"
USER_ID="$(printf '%s' "$USER_RESP" | jget "['id']" 2>/dev/null || true)"
[ -n "$USER_ID" ] && pass "user created (id=$USER_ID)" || fail "no user id in response"
echo

echo "== 2. Login (POST /api/v1/auth/login) =="
LOGIN_RESP="$(curl -sS --max-time 60 -X POST "$BASE_URL/api/v1/auth/login" \
  -H 'Content-Type: application/json' \
  -d "{\"email\":\"$EMAIL\",\"password\":\"$PASSWORD\"}")"
TOKEN="$(printf '%s' "$LOGIN_RESP" | jget "['token']" 2>/dev/null || true)"
[ -n "$TOKEN" ] && pass "JWT obtained (${#TOKEN} chars)" || fail "no token: $LOGIN_RESP"
AUTH=(-H "Authorization: Bearer $TOKEN")
echo

echo "== 3. Crop-type catalog x2 (GET /api/v1/crop-types, via Redis cache) =="
C1="$(curl -sS --max-time 60 "${AUTH[@]}" "$BASE_URL/api/v1/crop-types")"
C2="$(curl -sS --max-time 60 "${AUTH[@]}" "$BASE_URL/api/v1/crop-types")"
echo "$C1"
printf '%s' "$C1" | grep -q 'OLIVE' && pass "catalog returned OLIVE (1st call)" || fail "no OLIVE in catalog"
[ "$C1" = "$C2" ] && pass "2nd call identical (served from cache)" || fail "cache responses differ"
echo

echo "== 4. Create farm (POST /api/v1/farms) =="
FARM_RESP="$(curl -sS --max-time 60 "${AUTH[@]}" -X POST "$BASE_URL/api/v1/farms" \
  -H 'Content-Type: application/json' \
  -d "{\"cadastralReference\":\"$CADASTRAL_REF\",\"cropTypes\":[\"OLIVE\"]}")"
echo "$FARM_RESP"
FARM_ID="$(printf '%s' "$FARM_RESP" | jget "['id']" 2>/dev/null || true)"
[ -n "$FARM_ID" ] && pass "farm created (id=$FARM_ID)" || fail "no farm id in response"
echo

echo "== 5. List farms (GET /api/v1/farms) =="
LIST_RESP="$(curl -sS --max-time 60 "${AUTH[@]}" "$BASE_URL/api/v1/farms")"
echo "$LIST_RESP"
printf '%s' "$LIST_RESP" | grep -q "$FARM_ID" && pass "created farm present in list" || fail "farm not in list"
echo

printf '\033[32mE2E SMOKE PASS\033[0m — full stack reachable in cloud (Neon writes/reads + Redis cache + JWT).\n'
