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
    // Pure JVM git history layer (S-035 FR-A, ADR-0022). JGit is an
    // implementation detail: consumers (T-193) only see the GitHistory API.
    implementation(libs.jgit)
    // JGit carries slf4j-api transitively; nop binding keeps stderr clean.
    runtimeOnly(libs.slf4j.nop)

    testImplementation(libs.kotlin.test.junit)
}

tasks.withType<Test>().configureEach {
    testLogging {
        events("passed", "failed", "skipped")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}
