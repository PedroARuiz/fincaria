# syntax=docker/dockerfile:1

# Multi-stage build for the fincaria Spring Boot app.
#
# Build context is the repository root (not backend/), because the build stage
# needs the Gradle wrapper, settings and version catalog that live there:
#   docker build -f backend/Dockerfile -t fincaria-app .
#
# The runtime image carries only a JRE and the extracted application layers, so
# the Gradle/JDK toolchain never ships to production.

# --- Build stage: compile the bootable jar and split it into cacheable layers ---
FROM eclipse-temurin:21-jdk AS builder
WORKDIR /build

# Copy only what Gradle needs to resolve dependencies first, so this layer (and
# the downloaded dependencies) stays cached while only application code changes.
COPY gradlew settings.gradle.kts gradle.properties ./
COPY gradle ./gradle
COPY backend/build.gradle.kts ./backend/

# Then the sources, which change on every commit.
COPY backend/src ./backend/src

# Build the bootable jar. The BuildKit cache mount keeps the Gradle home (wrapper
# distribution + dependency cache) out of the image but reused across builds.
RUN --mount=type=cache,target=/root/.gradle \
    ./gradlew :backend:bootJar --no-daemon

# Extract the jar into layers by change frequency (Spring Boot 4 "tools" jarmode;
# `layertools` was removed). Produces dependencies/, spring-boot-loader/,
# snapshot-dependencies/ and application/ under extracted/.
RUN java -Djarmode=tools -jar backend/build/libs/backend.jar \
    extract --layers --destination extracted

# --- Runtime stage: slim JRE + extracted layers, run as a non-root user ---
FROM eclipse-temurin:21-jre AS runtime
WORKDIR /app

# Dedicated unprivileged user; nothing here needs root.
RUN useradd --system --no-create-home --uid 10001 fincaria

# Copy the layers least-frequently-changed first so a code-only change reuses the
# dependency layers from Docker's cache.
COPY --from=builder /build/extracted/dependencies/ ./
COPY --from=builder /build/extracted/spring-boot-loader/ ./
COPY --from=builder /build/extracted/snapshot-dependencies/ ./
COPY --from=builder /build/extracted/application/ ./

USER fincaria
EXPOSE 8080

# Spring Boot 4's `extract --layers` emits a plain executable jar whose manifest
# carries Main-Class plus a relative `Class-Path: lib/...`; overlaying the layers
# above puts backend.jar and its lib/ side by side, so a plain `java -jar` runs it
# (no spring-boot-loader launcher involved, unlike the older nested layout).
#
# The JVM 21 is container-aware and sizes the heap from the cgroup limit, so no
# explicit -Xmx is baked in. The active Spring profile is supplied at runtime via
# SPRING_PROFILES_ACTIVE, never hard-coded into the image.
ENTRYPOINT ["java", "-jar", "backend.jar"]
