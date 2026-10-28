package com.example.orgdroid.core.io

import java.nio.file.Files
import java.nio.file.Path

/**
 * Test helper: locates golden org fixtures in `test-fixtures/org/`.
 *
 * The directory is injected via the `orgdroid.fixtures.dir` system property,
 * set by `core/io/build.gradle.kts` (ADR-0009 — fixtures are never copied
 * into module resources).
 */
object FixturePaths {

    fun org(name: String): Path {
        val base = System.getProperty("orgdroid.fixtures.dir")
            ?: error("System property 'orgdroid.fixtures.dir' is not set; it is configured in core/io/build.gradle.kts")
        val path = Path.of(base, name)
        require(Files.exists(path)) { "Org fixture not found: $path" }
        return path
    }
}
