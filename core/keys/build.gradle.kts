import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Чистый JVM-модуль без Android-зависимостей (ADR-0009, S-060 FR-2):
// нормализатор KeyInput, машина модификаторов, раскладки, Keymap.
// Маппинг Android keyCode/metaState → KeyCode/Mods живёт в :app (T-327).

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
    testLogging {
        events("passed", "failed", "skipped")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}
