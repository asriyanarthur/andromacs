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
    // Fixture refile tests locate headline ranges with the real parser (T-050).
    testImplementation(project(":core:parser"))
}

tasks.withType<Test>().configureEach {
    // JVM tests read golden fixtures straight from the repo (no copies, ADR-0009).
    systemProperty("andromacs.fixtures.dir", rootProject.file("test-fixtures/org").absolutePath)

    testLogging {
        events("passed", "failed", "skipped")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}
