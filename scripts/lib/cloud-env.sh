#!/usr/bin/env bash
#
# Shared helpers for the local cloud-validation scripts. Source this file, do not
# execute it. No credential is ever printed by these helpers (only non-secret
# JDBC host/db URLs are echoed).

# libpq URI -> JDBC URL / user / password.
#   in : postgresql://user:pass@host/db?sslmode=require&channel_binding=require
#   out: jdbc:postgresql://host/db?sslmode=require   (+ user, + pass separately)
# The query string is dropped and a canonical ?sslmode=require re-appended: Neon
# rejects non-TLS, and pgjdbc does not understand libpq's snake_case params.
to_jdbc_url() { local u="${1#postgres*://}"; local hp="${u#*@}"; echo "jdbc:postgresql://${hp%%\?*}?sslmode=require"; }
to_user()     { local u="${1#postgres*://}"; local ui="${u%%@*}"; echo "${ui%%:*}"; }
to_pass()     { local u="${1#postgres*://}"; local ui="${u%%@*}"; echo "${ui#*:}"; }

# Read Neon's connection strings from .env.local and export the Spring datasource
# and Flyway env vars: the POOLED endpoint for the runtime datasource, the DIRECT
# (unpooled) endpoint for Flyway (PgBouncer transaction pooling would break
# Flyway's session-level advisory migration lock).
# Arg 1: path to .env.local
load_neon_env() {
  local env_file="$1"
  [ -f "$env_file" ] || { echo "ERROR: $env_file not found (run 'neon init' first)"; exit 1; }
  set -a
  # shellcheck disable=SC1090
  . "$env_file"
  set +a
  : "${DATABASE_URL:?DATABASE_URL missing from .env.local}"
  : "${DATABASE_URL_UNPOOLED:?DATABASE_URL_UNPOOLED missing from .env.local}"

  export SPRING_DATASOURCE_URL="$(to_jdbc_url "$DATABASE_URL")"
  export SPRING_DATASOURCE_USERNAME="$(to_user "$DATABASE_URL")"
  export SPRING_DATASOURCE_PASSWORD="$(to_pass "$DATABASE_URL")"
  export SPRING_FLYWAY_URL="$(to_jdbc_url "$DATABASE_URL_UNPOOLED")"
  export SPRING_FLYWAY_USER="$(to_user "$DATABASE_URL_UNPOOLED")"
  export SPRING_FLYWAY_PASSWORD="$(to_pass "$DATABASE_URL_UNPOOLED")"

  echo "Datasource (pooled) : $SPRING_DATASOURCE_URL"
  echo "Flyway     (direct) : $SPRING_FLYWAY_URL"
}

major_of() { "$1" -version 2>&1 | head -1 | sed -E 's/.*version "([0-9]+).*/\1/'; }

# Echo the path to a `java` binary of version >= 21 (the build targets Java 21,
# so the bootJar's bytecode needs it). Prefer PATH, then fall back to the JDK
# Gradle's toolchain downloaded under ~/.gradle/jdks. The reported major version
# is checked, not trusted from java_home (which can report an unrelated JVM).
resolve_java() {
  local c major
  { command -v java 2>/dev/null; find "$HOME/.gradle/jdks" -type f -path '*/bin/java' 2>/dev/null; } | while IFS= read -r c; do
    [ -x "$c" ] || continue
    major="$(major_of "$c")"
    case "$major" in ''|*[!0-9]*) continue;; esac
    if [ "$major" -ge 21 ]; then echo "$c"; break; fi
  done
}

# Build the Spring Boot fat jar and echo its path (build output goes to stderr so
# only the path reaches stdout). Arg 1: repo root.
build_boot_jar() {
  local root="$1"
  echo "Building bootJar..." >&2
  "$root/gradlew" -q :backend:bootJar >&2
  ls "$root"/backend/build/libs/*.jar | grep -v -- '-plain' | head -1
}
