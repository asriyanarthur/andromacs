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
    // Occur-edit core reuses OccurMatch/ContentSearch for the span rescan
    // (S-065 FR-5, T-366); same pure-JVM edge as :core:emacs / :core:io.
    implementation(project(":core:parser"))
}

tasks.withType<Test>().configureEach {
    // The refile/properties tests build documents with the Rust core (ADR-0017:
    // it is the only parser). The host library is built by :core:parser.
    dependsOn(":core:parser:prepareRustParserHost")
    val hostLibrary = if (System.getProperty("os.name").startsWith("Mac")) {
        "liborg_parser.dylib"
    } else {
        "liborg_parser.so"
    }
    systemProperty(
        "andromacs.native.lib",
        rootProject.file("rust/target/release/$hostLibrary").absolutePath,
    )
    // JVM tests read golden fixtures straight from the repo (no copies, ADR-0009).
    systemProperty("andromacs.fixtures.dir", rootProject.file("test-fixtures/org").absolutePath)

    testLogging {
        events("passed", "failed", "skipped")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}
