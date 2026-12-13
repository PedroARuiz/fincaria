#!/usr/bin/env bash
#
# Push the app's prod secrets to Fly, derived from the gitignored .env files, in
# a single `fly secrets set` call (one machine restart). No secret value is ever
# printed. Run from the repo root (so Fly reads app name from ./fly.toml) after
# `fly auth login` and `fly apps create`.
#
# Sources:
#   .env.local        Neon  -> SPRING_DATASOURCE_* and SPRING_FLYWAY_*
#   .env.redis.local  Upstash -> REDIS_HOST, REDIS_PASSWORD
#   .env.app.local    JWT_SECRET (generated here on first run if absent)
#
# Non-secret config (profile, Redis port/ssl, broker flags) lives in fly.toml.
#
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
# shellcheck source=scripts/lib/cloud-env.sh
. "$ROOT/scripts/lib/cloud-env.sh"

FLY="$(command -v fly || command -v flyctl || true)"
[ -n "$FLY" ] || { echo "ERROR: fly CLI not found (install flyctl and run 'fly auth login')"; exit 1; }

# Neon -> exports SPRING_DATASOURCE_* / SPRING_FLYWAY_* (prints only non-secret URLs).
load_neon_env "$ROOT/.env.local"

# Upstash.
REDIS_ENV="$ROOT/.env.redis.local"
[ -f "$REDIS_ENV" ] || { echo "ERROR: $REDIS_ENV not found"; exit 1; }
set -a; . "$REDIS_ENV"; set +a
: "${REDIS_HOST:?REDIS_HOST missing from .env.redis.local}"
: "${REDIS_PASSWORD:?REDIS_PASSWORD missing from .env.redis.local}"

# JWT secret: stable across runs, generated once into .env.app.local (gitignored)
# so redeploys don't rotate it and invalidate issued tokens.
APP_ENV="$ROOT/.env.app.local"
if [ ! -f "$APP_ENV" ]; then
  echo "JWT_SECRET=$(openssl rand -base64 48)" > "$APP_ENV"
  echo "Generated a new JWT secret -> $APP_ENV (kept out of git)"
fi
set -a; . "$APP_ENV"; set +a
: "${JWT_SECRET:?JWT_SECRET missing from .env.app.local}"

echo "Pushing secrets to Fly app '$(grep -E '^app ' "$ROOT/fly.toml" | head -1 | cut -d'"' -f2)'..."
"$FLY" secrets set \
  SPRING_DATASOURCE_URL="$SPRING_DATASOURCE_URL" \
  SPRING_DATASOURCE_USERNAME="$SPRING_DATASOURCE_USERNAME" \
  SPRING_DATASOURCE_PASSWORD="$SPRING_DATASOURCE_PASSWORD" \
  SPRING_FLYWAY_URL="$SPRING_FLYWAY_URL" \
  SPRING_FLYWAY_USER="$SPRING_FLYWAY_USER" \
  SPRING_FLYWAY_PASSWORD="$SPRING_FLYWAY_PASSWORD" \
  REDIS_HOST="$REDIS_HOST" \
  REDIS_PASSWORD="$REDIS_PASSWORD" \
  JWT_SECRET="$JWT_SECRET"

echo "Done. Secrets set (values not shown). Now: fly deploy"
