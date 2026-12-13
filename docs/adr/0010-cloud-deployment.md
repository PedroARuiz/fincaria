# 0010. Cloud deployment and infrastructure

## Status
Accepted

## Context

Milestone 10 takes the containerized app from Milestone 9 and makes it reachable
over the internet, backed by managed data services, with secrets never committed
and a first taste of Infrastructure as Code. The definition of done is narrow —
app reachable, managed database, secrets externalized — but the project's own
goal is broader: the *whole* app (including the cache and the event-driven path)
should work in the cloud, not just farm creation. As a portfolio piece, the
platform choices and the secret-handling discipline are themselves a signal.

## Decision

1. **Managed container platform: Fly.io.** It deploys the existing M9 Dockerfile
   directly (no rework), runs close to the database (region `lhr`, London),
   scales to zero when idle, and keeps cost near nothing — a pragmatic target for
   the learning goal. Kubernetes was deliberately not used here (see
   alternatives). Image deploys use `flyctl deploy` driven from a repo-root
   `fly.toml`.

2. **Managed Postgres: Neon.** The runtime datasource uses Neon's **pooled**
   (PgBouncer) endpoint; **Flyway uses the direct (unpooled)** endpoint, because
   PgBouncer's transaction pooling breaks Flyway's session-level advisory
   migration lock. All connections carry `sslmode=require` (Neon rejects
   non-TLS). The compute scales to zero.

3. **Managed Redis: Upstash**, reached over **TLS with AUTH**. Upstash's
   certificate is issued by a public CA, so the JVM's default trust store
   validates it with no custom SSL bundle. Redis config is env-driven with
   local-safe defaults (empty password / TLS off) so dev and tests stay
   zero-config.

4. **Config and secrets: 12-Factor environment variables.** Non-secret,
   environment-generic settings (active profile, Redis port/TLS, broker flags,
   JVM heap sizing) live in `fly.toml` `[env]`. Real credentials are pushed as
   **Fly secrets** by `scripts/fly-set-secrets.sh`, which derives them from
   gitignored local `.env` files — nothing credential-bearing is committed.
   `.dockerignore` excludes `.env*` so secrets never reach Fly's remote builder.

5. **Neon connection-string transformation, scripted and done once.** Neon hands
   out libpq URIs; Spring needs a JDBC URL plus separate user/password. A shared
   helper (`scripts/lib/cloud-env.sh`) performs that conversion and the
   pooled-vs-direct endpoint split in one place, reused by both the local
   validation and the secret-push scripts.

6. **Broker (Redpanda) deferred, not dropped.** Redpanda Serverless signup was
   unavailable, so the app deploys with the outbox relay and the crop-history
   consumer disabled (`OUTBOX_RELAY_ENABLED` / `CROPHISTORY_CONSUMER_ENABLED` =
   `false`). Farm creation still records its `FarmRegistered` event in the
   `outbox` table with no loss; events publish once a broker exists and the relay
   is re-enabled. This keeps the user-facing app and the Redis cache fully working
   in the cloud today, while the event path waits only on the broker.

7. **IaC with Terraform (minimal), split from deploys.** A small `terraform/`
   module declares the Fly **application** resource with the `fly-apps/fly`
   provider. Image deploys stay with `flyctl`/`fly.toml`; Terraform owns only the
   durable app resource. Letting Terraform also manage the running machine image
   would fight `flyctl` and cause constant drift.

8. **Validate against managed services before deploying.** `scripts/`
   boot the app in the `prod` profile locally against Neon and Upstash
   (`validate-neon-prod.sh`, `validate-redis.sh`), and an end-to-end smoke test
   (`e2e-smoke.sh`) exercises the full stack against the public URL
   (registration → login → cached catalog → farm creation → listing).

## Alternatives considered

- **Kubernetes (managed GKE/EKS, or a local cluster):** richer, but far more
  moving parts than the definition of done needs, with real cost. Fly delivers
  an internet-reachable managed deploy with a fraction of the overhead;
  Kubernetes remains a distinct future learning target.
- **Render / Railway instead of Fly:** comparable managed platforms; Fly chosen
  for deploying the Dockerfile as-is, scale-to-zero, and region control.
- **Supabase / AWS RDS instead of Neon:** RDS's free tier is time-limited and
  heavier to operate; Neon's branching, generous free tier and scale-to-zero fit
  a portfolio better.
- **Self-hosting Postgres/Redis on Fly volumes:** more operational burden and
  defeats the "managed services" concept of the milestone.
- **Deploying Postgres-only with messaging off permanently:** rejected — the
  goal is the whole app in the cloud. The broker is *deferred*, with events
  safely queued, not designed out.
- **Terraform managing machines and deploys too:** rejected to avoid drift with
  `flyctl`, which owns image deploys.

## Consequences

- The app is reachable at `https://fincaria.fly.dev`, backed by Neon and Upstash,
  with secrets externalized — the definition of done is met, and verified
  end-to-end against the public URL.
- **Scale-to-zero means cold starts:** the first request after idle waits a few
  seconds for the JVM to boot and Neon to wake. Acceptable for a demo; flip
  `min_machines_running` to keep a machine warm if needed.
- The **broker is the one deferred piece**: events accumulate in the `outbox`
  table until it is provisioned. Re-enabling is a config change — the two flags
  plus the SASL_SSL/SCRAM Kafka settings and broker secrets.
- Terraform currently owns only the app resource and must `terraform import` the
  already-created app; state and the Fly token are handled out of band (state
  gitignored, token from `FLY_API_TOKEN`).
- The 512 MB VM runs the JVM with `-XX:MaxRAMPercentage=70.0`; raise the VM
  memory if the app is ever OOM-killed.
- The validation and secret-push scripts double as runnable documentation of the
  libpq→JDBC transformation and the pooled/direct endpoint split.
