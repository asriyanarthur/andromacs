package com.example.andromacs.core.parser

import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.fail

/**
 * Reads/updates committed golden snapshots (T-023).
 *
 * Files live in `core/parser/src/test/resources/snapshots/<fixture>.snap` and
 * are read from the source tree, not the build output, so the update mode
 * rewrites the exact files that get committed.
 *
 * Update deliberately:
 * ```
 * ./gradlew :core:parser:test --rerun-tasks -DupdateSnapshots=true
 * # or: UPDATE_SNAPSHOTS=1 ./gradlew :core:parser:test --rerun-tasks
 * ```
 * Then review `git diff` and commit the snapshot together with the parser or
 * fixture change. See docs/13-testing-strategy.md.
 */
internal object SnapshotFiles {

    private const val DIR_PROPERTY = "andromacs.snapshots.dir"

    val isUpdateMode: Boolean
        get() = listOf(System.getProperty("updateSnapshots"), System.getenv("UPDATE_SNAPSHOTS"))
            .any { value -> value?.trim()?.lowercase()?.let { it in UPDATE_VALUES } == true }

    fun path(name: String): Path {
        val directory = System.getProperty(DIR_PROPERTY)
            ?: error(
                "System property '$DIR_PROPERTY' is not set; " +
                    "it is configured in core/parser/build.gradle.kts",
            )
        return Path.of(directory, "$name.snap")
    }

    /**
     * Compares [actual] with the committed snapshot, or rewrites the snapshot
     * when update mode is enabled. Line endings are normalized to `\n`.
     */
    fun assertMatches(name: String, actual: String) {
        val file = path(name)
        val normalizedActual = normalize(actual)

        if (isUpdateMode) {
            Files.createDirectories(file.parent)
            Files.writeString(file, normalizedActual, StandardCharsets.UTF_8)
            println("Snapshot updated: $file")
            return
        }

        if (!Files.exists(file)) {
            fail(
                "Missing snapshot '$name' ($file). " +
                    "Generate it with: ./gradlew :core:parser:test --rerun-tasks -DupdateSnapshots=true",
            )
        }
        val expected = normalize(Files.readString(file, StandardCharsets.UTF_8))
        if (expected != normalizedActual) {
            fail(diffMessage(name, expected, normalizedActual))
        }
    }

    private fun normalize(text: String): String = text.replace("\r\n", "\n")

    private fun diffMessage(name: String, expected: String, actual: String): String {
        val expectedLines = expected.lines()
        val actualLines = actual.lines()
        val total = maxOf(expectedLines.size, actualLines.size)
        val firstDiff = (0 until total).firstOrNull { index ->
            expectedLines.getOrNull(index) != actualLines.getOrNull(index)
        } ?: 0

        val from = (firstDiff - 3).coerceAtLeast(0)
        val to = (firstDiff + 4).coerceAtMost(total)

        return buildString {
            appendLine("Snapshot '$name' differs at line ${firstDiff + 1}.")
            appendLine(
                "Review the change and update deliberately with: " +
                    "./gradlew :core:parser:test --rerun-tasks -DupdateSnapshots=true",
            )
            appendLine("--- expected")
            for (index in from until to) {
                appendLine("${(index + 1).toString().padStart(4)} | ${expectedLines.getOrElse(index) { "" }}")
            }
            appendLine("+++ actual")
            for (index in from until to) {
                appendLine("${(index + 1).toString().padStart(4)} | ${actualLines.getOrElse(index) { "" }}")
            }
        }
    }

    private val UPDATE_VALUES = setOf("true", "1", "yes", "on")
}
