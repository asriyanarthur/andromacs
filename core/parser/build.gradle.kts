import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(17))
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    testImplementation(libs.kotlin.test.junit)
}

tasks.withType<Test>().configureEach {
    // JVM tests read golden fixtures straight from the repo (no copies, ADR-0009).
    systemProperty("andromacs.fixtures.dir", rootProject.file("test-fixtures/org").absolutePath)
    // The Rust parser core (ADR-0016): the JVM tests load the library that
    // cargo builds. The parity test skips itself when the library is missing.
    val nativeLibrary = rootProject
        .file("rust/target/release")
        .resolve(
            if (System.getProperty("os.name").startsWith("Mac")) {
                "liborg_parser.dylib"
            } else {
                "liborg_parser.so"
            },
        )
    if (nativeLibrary.exists()) {
        systemProperty("andromacs.native.lib", nativeLibrary.absolutePath)
    }
    // Perf probe (T-078): the real .org file for the before/after measurement.
    // The fixture is personal data and is not committed; the probe skips itself
    // when the file is missing.
    systemProperty(
        "andromacs.perf.fixtures.dir",
        rootProject.file("test-fixtures/perf").absolutePath,
    )
    // Golden outline snapshots live as test resources; the helper reads/writes the
    // source tree directly so `-DupdateSnapshots=true` updates committed files.
    systemProperty("andromacs.snapshots.dir", file("src/test/resources/snapshots").absolutePath)
    systemProperty(
        "updateSnapshots",
        System.getProperty("updateSnapshots") ?: System.getenv("UPDATE_SNAPSHOTS") ?: "false",
    )

    testLogging {
        events("passed", "failed", "skipped")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}
