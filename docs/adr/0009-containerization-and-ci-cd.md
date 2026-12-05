# 0009. Containerization and CI/CD

## Status
Accepted

## Context

Milestone 9 packages fincaria as a portable artifact and automates its quality
bar. Three needs: (1) a reproducible, production-like image of the app; (2) the
whole stack runnable locally with one command; (3) every change gated by
automated checks, with versioned images published for release. As a portfolio
piece, the pipeline shape and tooling are themselves a signal to reviewers,
which is a deliberate input.

## Decision

1. **Multi-stage, layered Dockerfile.** The build stage (Temurin JDK 21)
   compiles the boot jar; the runtime stage ships only a slim Temurin JRE as a
   non-root user. The jar is split with Spring Boot 4's `tools` jarmode
   (`extract --layers`) so dependency layers cache independently of application
   code. Boot 4's extraction yields a plain `Class-Path` jar, so the entrypoint
   is `java -jar backend.jar` (not the legacy `JarLauncher`).

2. **Full stack in docker-compose.** An `app` service (always-on) joins
   Postgres, Redis, Kafka, Prometheus and Grafana, so `docker compose up` brings
   up everything. Connections are injected by environment (service names, not
   localhost); Kafka exposes a **dual listener** (`kafka:29092` in-network,
   `localhost:9092` on the host) so both the containerized app and host-run
   `bootRun` work. `depends_on: service_healthy` plus healthchecks ensure Flyway
   never runs before Postgres is ready.

3. **Quality gates on GitHub Actions.** A `quality` job runs ktlint, detekt,
   tests (JUnit + Testcontainers) and JaCoCo coverage verification (≥85%) as
   **separate steps** for per-gate visibility; cheap thanks to Gradle's
   configuration/build cache. An `image` job builds the Docker image and scans
   it on every run. The pipeline triggers on pull requests and on pushes to
   `main` (plus tags), **not** on every branch push: branch work is validated
   through its PR, which avoids running the pipeline twice for the same commit
   and the upstream rate-limit (HTTP 429) bursts that duplicate concurrent
   builds caused.

4. **Supply-chain security.** **Dependabot** opens weekly update PRs (Gradle
   catalog + Actions); **Trivy** scans the built image and **fails on
   HIGH/CRITICAL** vulnerabilities, with `ignore-unfixed` so unactionable
   base-image CVEs don't block.

5. **Release strategy: SemVer tags → GHCR.** Pushing a `vX.Y.Z` git tag
   publishes a versioned image to GHCR (`{{version}}`, `{{major}}.{{minor}}` and
   `latest`). `main` does **not** publish an image — releases are deliberate,
   tag-driven.

6. **`main` is protected.** The `Quality gates` and `Build & scan image` checks
   are required status checks on `main`, so changes merge only once CI is green.
   Administrators are exempt (`enforce_admins` off) so maintenance can land
   directly, while routine changes — including every Dependabot PR — go through
   a pull request.

7. **Dependabot auto-merge for routine updates.** A dedicated workflow enables
   GitHub auto-merge on Dependabot PRs for **patch and minor** updates (including
   the grouped `minor-and-patch` PR), so they merge themselves once the required
   checks pass. **Major** updates still open a PR but wait for manual review,
   since they may be breaking. Auto-merge is a workflow concern, not a
   `dependabot.yml` setting, and only waits for CI because of the branch
   protection in (6).

## Alternatives considered

- **Cloud Native Buildpacks (`bootBuildImage`)** instead of a Dockerfile: less
  control and skips the Docker learning goal; rejected for this milestone.
- **OWASP Dependency-Check** for scanning: powerful but slow and now needs an
  NVD API key; Trivy (image + dependencies) plus Dependabot covers the same
  ground with less friction.
- **Publishing `latest` on every `main` merge**: rejected in favor of tag-only
  publishing to keep releases explicit.
- **A single `./gradlew check` CI step**: simpler, but loses per-gate red/green
  in the Actions UI.

## Consequences

- Seeing a code change inside the container requires rebuilding the image
  (expected; local dev still uses `bootRun`).
- CI depends on Docker for Testcontainers and the image build — fine on
  GitHub-hosted runners.
- The detekt gate runs without type resolution (its default on `check`), so a
  class of type-aware findings isn't enforced in CI; enabling it is a tracked
  future improvement, alongside image signing/SBOM (e.g. cosign) if the
  portfolio warrants it.
