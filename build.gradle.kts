// Root build file. Plugins are declared here and applied per-module.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
}

// ---------------------------------------------------------------------------
// JVM test parallelism (T-338, P-007 §2)
//
// ~2556 unit tests ran sequentially in one fork per module. Four forks per
// Test task on the 10-core build machine; total concurrent test processes are
// still bounded by org.gradle.workers.max (default = CPU count). The app
// module gets a bigger test heap because of Robolectric.
//
// Golden-snapshot update mode (-DupdateSnapshots=true / UPDATE_SNAPSHOTS)
// writes into the source tree — a single fork keeps the writer unique.
// ---------------------------------------------------------------------------
subprojects {
    tasks.withType<Test>().configureEach {
        maxParallelForks = 4
        maxHeapSize = if (project.path == ":app") "2g" else "1g"
        if (System.getProperty("updateSnapshots") == "true" ||
            System.getenv("UPDATE_SNAPSHOTS") != null
        ) {
            maxParallelForks = 1
        }
    }
}
