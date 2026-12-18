import java.time.LocalDate

plugins {
  kotlin("jvm") version "2.3.21"
  kotlin("plugin.spring") version "2.3.21"
  id("org.springframework.boot") version "4.1.3"
  id("io.spring.dependency-management") version "1.1.7"
}

group = "rs.raf"
version = "0.0.1-SNAPSHOT"
description = "DSRM platforma backend"

java {
  toolchain {
    languageVersion = JavaLanguageVersion.of(25)
  }
}

repositories {
  mavenCentral()
}

extra["springModulithVersion"] = "2.1.1"

dependencies {
  implementation("org.springframework.boot:spring-boot-starter-actuator")
  implementation("org.springframework.boot:spring-boot-starter-flyway")
  implementation("org.springframework.boot:spring-boot-starter-jdbc")
  implementation("org.springframework.boot:spring-boot-starter-webmvc")
  implementation("org.flywaydb:flyway-database-postgresql")
  implementation("org.jetbrains.kotlin:kotlin-reflect")
  implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core")
  // AWS SDK v2 (T05, odluka 56): S3 klijent i presigner za S3BlobStore.
  // Dopuštena SAMO u file.internal.blob.s3 (§10.1); ograničenje čuva ArchUnit
  // pravilo u DozvoljeneZavisnostiTest („Moduli ne zavise od implementacije
  // skladišta") — ostatak aplikacije ne vidi ni interfejs ni SDK (internal).
  implementation("software.amazon.awssdk:s3:2.29.29")
  implementation("org.springframework.modulith:spring-modulith-starter-core")
  // Registar trajnih događaja (outbox) u tabeli platform.event_publication (MVP_arhitektura §5.2, T04).
  implementation("org.springframework.modulith:spring-modulith-starter-jdbc")
  implementation("tools.jackson.module:jackson-module-kotlin")
  // T06 (D1): Argon2id za heš lozinki (§7.1, odluka 29 — bcrypt odbijen) i JWT HS256 sa kid zaglavljem (§7.1, odluka 27).
  implementation("org.springframework.security:spring-security-crypto")
  implementation("org.bouncycastle:bcprov-jdk18on:1.87")
  implementation("io.jsonwebtoken:jjwt-api:0.13.0")
  runtimeOnly("io.jsonwebtoken:jjwt-impl:0.13.0")
  runtimeOnly("io.jsonwebtoken:jjwt-jackson:0.13.0")
  developmentOnly("org.springframework.boot:spring-boot-docker-compose")
  runtimeOnly("org.postgresql:postgresql")
  testImplementation("org.springframework.boot:spring-boot-starter-actuator-test")
  testImplementation("org.springframework.boot:spring-boot-starter-flyway-test")
  testImplementation("org.springframework.boot:spring-boot-starter-jdbc-test")
  testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
  testImplementation("org.springframework.boot:spring-boot-testcontainers")
  testImplementation("org.jetbrains.kotlin:kotlin-test-junit5")
  testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test")
  testImplementation("org.springframework.modulith:spring-modulith-starter-test")
  // Arhitektonska pravila (T03); ista verzija koju donosi Spring Modulith 2.1.1.
  testImplementation("com.tngtech.archunit:archunit:1.4.2")
  testImplementation("org.testcontainers:testcontainers-junit-jupiter")
  testImplementation("org.testcontainers:testcontainers-postgresql")
  testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

dependencyManagement {
  imports {
    mavenBom("org.springframework.modulith:spring-modulith-bom:${property("springModulithVersion")}")
  }
}

kotlin {
  compilerOptions {
    freeCompilerArgs.addAll("-Xjsr305=strict", "-Xannotation-default-target=param-property")
  }
}

tasks.withType<Test> {
  useJUnitPlatform()
  // Arhitektonske provere čitaju izuzetke i porede njihov rok sa današnjim datumom (MVP_arhitektura §10.1).
  // Zato izmena fajla ili novi dan ponovo pokreću testove umesto da Gradle prijavi stari rezultat.
  inputs.file("arch/allowlist.txt")
  inputs.property("datumZaRokIzuzetaka", LocalDate.now().toString())
}
