// Dineiro back-end build — S0 (specs.md §8.1, §8.3, §8.4, §8.5; ADR-008; KPI 04)
plugins {
    java
    id("org.springframework.boot") version "4.1.1"
    id("io.spring.dependency-management") version "1.1.7"
}

group = "com.dineiro"
version = "0.1.0-SNAPSHOT"
description = "Dineiro MVP back-end (Spring Boot 4.1.x, Java 25, SQLite/PostgreSQL)"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25) // §8.1 — Java 25 (LTS)
    }
}

repositories {
    mavenCentral()
}

dependencies {
    // Web + JSON REST API (NFR01)
    implementation("org.springframework.boot:spring-boot-starter-web")
    // Persistence: JPA + Hibernate 7 + Flyway (§8.1) — Boot 4 ships Flyway via its own starter module
    implementation("org.springframework.boot:spring-boot-starter-data-jpa")
    implementation("org.hibernate.orm:hibernate-community-dialects:7.4.5.Final") // SQLite dialect (§8.1)
    implementation("org.springframework.boot:spring-boot-starter-flyway")
    runtimeOnly("org.flywaydb:flyway-core") // version managed by Boot 4.1.1 (12.4.0)
    runtimeOnly("org.flywaydb:flyway-database-nc-sqlite:12.4.0") // Flyway SQLite module (matches managed flyway-core)
    // Validation (Jakarta Validation 3.1)
    implementation("org.springframework.boot:spring-boot-starter-validation")
    // API documentation — springdoc 3.1.x per ADR-008 (Swagger UI at /swagger-ui.html, ex-NFR04)
    implementation("org.springdoc:springdoc-openapi-starter-webmvc-ui:3.1.0")
    // Drivers (§8.1): SQLite local (NFR02/ADR-001), PostgreSQL production
    runtimeOnly("org.xerial:sqlite-jdbc:3.53.2.1")
    runtimeOnly("org.postgresql:postgresql")

    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.springframework.boot:spring-boot-webmvc-test") // Boot 4: MockMvc autoconfigure module
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.withType<Test> {
    useJUnitPlatform()
    // Config cache is incompatible with the per-run DB cleanup; tests always execute anyway
    notCompatibleWithConfigurationCache("per-run SQLite test database cleanup")
    doFirst {
        // Fresh SQLite test databases per run (integration tests assume empty state)
        delete(fileTree("build") { include("*.db", "*.db-journal", "*.db-shm", "*.db-wal") })
    }
    testLogging {
        events("passed", "skipped", "failed")
        showStandardStreams = false
    }
}
