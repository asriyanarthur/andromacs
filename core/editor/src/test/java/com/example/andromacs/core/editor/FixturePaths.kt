package com.example.andromacs.core.editor

import java.nio.file.Files
import java.nio.file.Path

/**
 * Test helper: locates golden org fixtures in `test-fixtures/org/`.
 *
 * The directory is injected via the `andromacs.fixtures.dir` system property,
 * set by `core/editor/build.gradle.kts` (ADR-0009 — fixtures are never copied
 * into module resources).
 */
object FixturePaths {

    fun org(name: String): Path {
        val base = System.getProperty("andromacs.fixtures.dir")
            ?: error(
                "System property 'andromacs.fixtures.dir' is not set; " +
                    "it is configured in core/editor/build.gradle.kts",
            )
        val path = Path.of(base, name)
        require(Files.exists(path)) { "Org fixture not found: $path" }
        return path
    }
}
