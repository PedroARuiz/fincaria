import org.gradle.testing.jacoco.tasks.JacocoReportBase

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.plugin.spring)
    alias(libs.plugins.kotlin.plugin.jpa)
    alias(libs.plugins.spring.boot)
    alias(libs.plugins.ktlint)
    alias(libs.plugins.detekt)
    jacoco
}

repositories {
    mavenCentral()
}

dependencies {
    constraints {
        // Force patched versions of Kafka's compression codecs. kafka-clients
        // (via the Spring Boot BOM) still pulls these transitively at versions
        // with known HIGH vulnerabilities:
        //   lz4-java    1.11.2  (CVE-2026-106451)
        //   snappy-java 1.1.10.7 (CVE-2026-108106, CVE-2026-93451)
        // These constraints raise them to the patched catalog versions below,
        // which Dependabot keeps current. A constraint only raises an
        // already-present dependency; it never adds it as a direct one.
        // Removing this block lets Gradle fall back to the vulnerable transitive
        // versions, so the Trivy image scan would fail again.
        implementation(libs.lz4.java)
        implementation(libs.snappy.java)
    }

    implementation(platform(libs.spring.boot.dependencies))
    implementation("org.springframework.boot:spring-boot-starter-web")
    implementation("org.springframework.boot:spring-boot-starter-validation")
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    implementation(libs.spring.boot.micrometer.tracing.opentelemetry)
    implementation(libs.micrometer.tracing.bridge.otel)
    runtimeOnly(libs.micrometer.registry.prometheus)
    implementation(libs.resilience4j.circuitbreaker)
    implementation(libs.resilience4j.retry)
    implementation(libs.resilience4j.micrometer)
    implementation("org.springframework.boot:spring-boot-starter-security")
    implementation("org.springframework.boot:spring-boot-starter-jdbc")
    implementation("org.springframework.boot:spring-boot-starter-data-jpa")
    implementation("org.springframework.boot:spring-boot-starter-data-redis")
    implementation("org.springframework.boot:spring-boot-starter-cache")
    implementation("org.springframework.boot:spring-boot-kafka")
    implementation("com.fasterxml.jackson.module:jackson-module-kotlin")
    implementation(libs.spring.security.crypto)
    implementation(libs.jjwt.api)
    runtimeOnly(libs.jjwt.impl)
    runtimeOnly(libs.jjwt.jackson)
    implementation(libs.spring.boot.flyway)
    implementation(libs.flyway.core)
    implementation(libs.flyway.database.postgresql)
    implementation(libs.springdoc.openapi.starter.webmvc.ui)
    runtimeOnly(libs.postgresql)

    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.springframework.security:spring-security-test")
    testImplementation(libs.mockk)
    testImplementation(libs.spring.boot.testcontainers)
    testImplementation(libs.testcontainers)
    testImplementation(libs.testcontainers.junit.jupiter)
    testImplementation(libs.testcontainers.postgresql)
    testImplementation(libs.testcontainers.kafka)
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(21)
    }
}

springBoot {
    mainClass.set("com.fincaria.FincariaApplicationKt")
}

detekt {
    // Start from detekt's recommended ruleset and layer our overrides on top,
    // so config/detekt/detekt.yml only needs to list deviations.
    buildUponDefaultConfig = true
    config.setFrom(files("$rootDir/config/detekt/detekt.yml"))
    // Freeze pre-existing findings so the rules only gate newly written code;
    // the baseline is regenerated deliberately, never on every run.
    baseline = file("$rootDir/config/detekt/baseline.xml")
}

tasks.named<Test>("test") {
    useJUnitPlatform()
    finalizedBy(tasks.jacocoTestReport)
}

val jacocoCoverageExclusions = listOf("**/FincariaApplication*")

tasks.withType<JacocoReportBase>().configureEach {
    classDirectories.setFrom(
        classDirectories.files.map { fileTree(it) { exclude(jacocoCoverageExclusions) } },
    )
}

tasks.jacocoTestCoverageVerification {
    violationRules {
        rule {
            limit {
                minimum = "0.85".toBigDecimal()
            }
        }
    }
}

tasks.check {
    dependsOn(tasks.jacocoTestCoverageVerification)
}
