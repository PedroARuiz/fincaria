# Fincaria

[![CI](https://github.com/PedroARuiz/fincaria/actions/workflows/ci.yml/badge.svg)](https://github.com/PedroARuiz/fincaria/actions/workflows/ci.yml)

Fincaria helps individual landowners register their agricultural plots by official cadastral reference and manage their crops with AI-powered agronomic guidance.

## Motivation

Families who own multiple agricultural farms often lack a centralized, reliable record of what they actually own — where each farm is located, its exact boundaries, and its official cadastral data. As a result, even basic questions such as which farms the family owns or how to get to them can be hard to answer.

Fincaria addresses this by letting families register each farm under its official cadastral reference, along with its exact geometry and location, giving them a single, reliable source of truth for their land. Beyond registration, the long-term vision is to keep a history of crops grown on each farm over time and use it — together with an AI-powered agronomist — to help forecast future harvests. **This part of the product is not implemented yet.**

## Vision

Beyond registering and locating farms, Fincaria is envisioned to grow along the following lines:

- **Crop history** — keeping a record of what has been grown on each farm over time.
- **Shared farms** — allowing several members of the same family to access and manage the same farms together, instead of each farm belonging to a single user.
- **AI-powered agronomist** — using that history, together with other data sources, to help plan and forecast future harvests.
- **Marketplace** — enabling farms to be listed for sale or lease within the platform.

None of these have been implemented yet; they describe the long-term direction of the project.

## Project status

Fincaria is in early development, built incrementally as a self-directed path into backend development. Milestones 0–10 are complete: a hexagonal Spring Boot service with `users`, `farms`, and `auth` bounded contexts, PostgreSQL persistence via Flyway, a full test suite (unit + integration, with an enforced coverage threshold), a versioned, documented REST API, JWT-based authentication protecting every endpoint except registration and login, an observability & resilience layer (structured JSON logging, OpenTelemetry trace propagation, Prometheus metrics with Grafana dashboards, and a Resilience4j retry + circuit breaker around a simulated external dependency that degrades gracefully), a caching & performance pass (the crop-type catalog cached in Redis via Spring Cache with hit/miss metrics, the farms-listing N+1 fixed with DB-side pagination and batch fetching, and a k6 load test documenting an ~88× throughput improvement), an event-driven messaging layer (Kafka with the transactional outbox pattern — creating a farm emits a `FarmRegistered` event that a `crophistory` context consumes to initialize a production log), and a containerization & CI/CD setup (a multi-stage Docker image, the full stack via `docker compose`, a GitHub Actions pipeline with ktlint/detekt/test/coverage gates and Trivy image scanning, Dependabot with auto-merge for routine updates, and SemVer-tagged images published to GHCR), and a cloud deployment on Fly.io backed by managed Postgres (Neon) and Redis (Upstash) — secrets externalized as Fly secrets and never committed, a minimal Terraform module for the Fly app, and the event-driven path deferred (events queue safely in the outbox) until a managed broker is provisioned. See [ROADMAP.md](./ROADMAP.md) for the current milestone and what's planned next.

## Running locally

1. Bring up the **full stack** — the app plus Postgres, Redis, Kafka,
   Prometheus and Grafana — with one command: `docker compose up -d`.
2. To develop from source instead, start only the infrastructure
   (`docker compose up -d db redis kafka prometheus grafana`) and run the app
   with `./gradlew bootRun`.
3. The API is served at `http://localhost:8080/api/v1/...`; interactive
   docs are at `http://localhost:8080/swagger-ui/index.html` (raw OpenAPI
   spec at `/v3/api-docs`).

Run the test suite with `./gradlew check` (unit tests, Testcontainers-backed
integration tests, and a JaCoCo coverage check).

### Container image & releases

The backend is packaged as a multi-stage Docker image and published to GitHub
Container Registry (`ghcr.io/pedroaruiz/fincaria`). Pushing a SemVer git tag
runs the pipeline and publishes the image under `X.Y.Z`, `X.Y` and `latest`
tags:

```bash
git tag v0.1.0 && git push origin v0.1.0
docker pull ghcr.io/pedroaruiz/fincaria:0.1.0   # authenticate if the package is private
```

Pushes to `main` build and scan the image but do **not** publish it — releases
are deliberate and tag-driven. See
[ADR-0009](./docs/adr/0009-containerization-and-ci-cd.md) for the full
containerization and CI/CD rationale.

## Deployment

The app runs on [Fly.io](https://fly.io) at **https://fincaria.fly.dev**
(region `lhr`, a scale-to-zero 512 MB machine), backed by managed
[Neon](https://neon.tech) Postgres and [Upstash](https://upstash.com) Redis,
both over TLS. Non-secret configuration lives in `fly.toml`; real credentials are
pushed as Fly secrets and never committed.

```bash
# One-time: create the app and push secrets (derived from gitignored .env files)
fly apps create fincaria
./scripts/fly-set-secrets.sh
# Deploy (builds backend/Dockerfile on Fly's remote builder)
fly deploy --ha=false
```

Supporting scripts (`scripts/`):

- `validate-neon-prod.sh` / `validate-redis.sh` — boot the app in the `prod`
  profile locally against Neon / Upstash to verify the managed-service wiring
  before deploying.
- `fly-set-secrets.sh` — derive and push the prod secrets to Fly.
- `e2e-smoke.sh` — end-to-end smoke test against the public URL.

A minimal Terraform module under [`terraform/`](./terraform) declares the Fly app
as code (image deploys stay with `flyctl`). The event-driven path (outbox relay +
crop-history consumer) is deployed **disabled** until a managed broker is
provisioned; farm events queue in the `outbox` table with no loss meanwhile. See
[ADR-0010](./docs/adr/0010-cloud-deployment.md) for the full rationale.

## Tech stack

### Implemented

- **Language & framework:** Kotlin, Spring Boot
- **Persistence:** PostgreSQL, Spring Data JPA / Hibernate, Flyway
- **Testing:** JUnit 5, MockK, Testcontainers, JaCoCo
- **API:** springdoc-openapi (OpenAPI/Swagger), URI versioning
- **Security:** Spring Security, JWT (jjwt), BCrypt password hashing
- **Observability & resilience:** Micrometer, Prometheus, Grafana, OpenTelemetry, Resilience4j
- **Caching & performance:** Redis (Spring Cache), JPA batch fetching, k6 load testing
- **Messaging:** Apache Kafka (Spring Kafka), transactional outbox pattern
- **Containerization & CI/CD:** Docker (multi-stage), docker-compose, GitHub Actions, GHCR, ktlint, detekt, Trivy, Dependabot
- **Cloud & infrastructure:** Fly.io, Neon (managed Postgres), Upstash (managed Redis), Terraform

### Planned

Each item maps to a milestone in [ROADMAP.md](./ROADMAP.md):

- **Geospatial data:** PostGIS, once a migration actually needs geometry (follow-up to Milestone 2)
- **Managed broker:** Redpanda (or equivalent) to enable the event-driven path in the cloud — deferred from Milestone 10
- **Microservices & advanced architecture:** service boundaries, sagas, Kubernetes — Milestone 11
