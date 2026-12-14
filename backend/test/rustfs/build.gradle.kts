// T05a — izvršiva provera sposobnosti RustFS skladišta (issue #19).
// Samostalan mini-projekat: NE ulazi u zajednički backend build (build.gradle.kts
// backend-a se ne menja), AWS SDK postoji samo ovde do T05.
// Pokretanje: videti README.md u ovom direktorijumu.

plugins {
  kotlin("jvm") version "2.3.21"          // ista verzija Kotlina kao backend
}

group = "rs.raf.dsrm.t05a"
version = "0.0.1-SNAPSHOT"
description = "T05a: provera sposobnosti RustFS-a prema ugovoru U1-U9 (MVP arhitektura, §3.4)"

repositories {
  mavenCentral()
}

dependencies {
  // AWS SDK v2 — ista verzija kao u s3-prokol-primer (reference za T05a)
  implementation("software.amazon.awssdk:s3:2.29.29")

  testImplementation(kotlin("test-junit5"))
  testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

kotlin {
  // JDK 21 (lokalno dostupan: ~/.jdks/corretto-21.0.9); backend koristi 25,
  // ali ova provera ne zahteva noviji jezik ni API.
  jvmToolchain(21)
}

tasks.withType<Test> {
  useJUnitPlatform()
  testLogging {
    events("passed", "failed", "skipped")
    showExceptions = true
  }
}

// Alat za pracenje U6 isteka (nalazi T05a nezavisnih pregleda 09.12.): izlistava
// probni bucket (kljuc, velicina, poslednja izmena, tagovi) bez aws-cli — S3
// ekvivalent `aws s3 ls --recursive`. NIJE test: ne asertuje nista, pa ne ulazi
// u regresiju. Pokretanje: ./gradlew -q listaBucketa  (iz ovog direktorijuma)
tasks.register<JavaExec>("listaBucketa") {
  group = "verification"
  description = "Izlistava objekte probnog bucket-a (alat za pracenje U6 isteka)."
  classpath = sourceSets["test"].runtimeClasspath
  mainClass = "rs.raf.dsrm.t05a.ListaBucketaKt"   // top-level main iz ListaBucketa.kt
}
