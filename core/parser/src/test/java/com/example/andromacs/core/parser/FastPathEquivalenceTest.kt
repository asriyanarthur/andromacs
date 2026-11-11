package com.example.andromacs.core.parser

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The invariant of S-014 AC-1: **the fast path yields the same document as the
 * full path** (T-078).
 *
 * Every document is parsed twice: once with [FastPath] (the production dispatch
 * — only one parser per line) and once with [ExhaustiveDispatch] (the
 * pre-T-078 behaviour — every parser on every line). The two documents must be
 * equal, otherwise the optimisation changed the parse semantics.
 */
class FastPathEquivalenceTest {

    private val fixtures = listOf(
        "empty.org",
        "no-final-newline.org",
        "crlf.org",
        "simple.org",
        "todo.org",
        "unicode.org",
        "links-and-blocks.org",
        "nested.org",
        "planning.org",
        "properties.org",
        "large.org",
    )

    @Test
    fun `every fixture parses the same with the fast and the full path`() {
        for (name in fixtures) {
            val lines = Files.readAllLines(FixturePaths.org(name))
            assertEquals(
                expected = exhaustive(lines, name),
                actual = fast(lines, name),
                message = "fixture $name",
            )
        }
    }

    @Test
    fun `the real perf file parses the same with the fast and the full path`() {
        val path = perfFixtureFile()
        if (path == null) {
            println("PROBE: perf fixture home.org is not available — skipped")
            return
        }
        val lines = Files.readAllLines(path)

        assertEquals(
            expected = exhaustive(lines, "home.org"),
            actual = fast(lines, "home.org"),
            message = "real file home.org (${lines.size} lines)",
        )
    }

    @Test
    fun `random documents parse the same with the fast and the full path`() {
        val random = Random(seed = 20261111)

        repeat(2_000) { iteration ->
            val lines = List(random.nextInt(0, 40)) { randomLine(random) }
            assertEquals(
                expected = exhaustive(lines, "fuzz-$iteration"),
                actual = fast(lines, "fuzz-$iteration"),
                message = "fuzz document $iteration: ${lines.joinToString(" / ")}",
            )
        }
    }

    @Test
    fun `the fast path is not slower than the full path on a real document`() {
        // A smoke check that the dispatch actually skips work: on the large
        // fixture the fast path must be at least as fast as the exhaustive one.
        val lines = Files.readAllLines(FixturePaths.org("large.org"))

        val exhaustive = measure { exhaustive(lines, "large.org") }
        val fast = measure { fast(lines, "large.org") }

        assertTrue(
            fast <= exhaustive,
            "fast path took ${fast}ms, exhaustive took ${exhaustive}ms",
        )
    }

    private fun fast(lines: List<String>, path: String): OrgDocument =
        OrgParser.parseWithDispatch(lines.asSequence(), path, OrgParseConfig.DEFAULT, FastPath)

    private fun exhaustive(lines: List<String>, path: String): OrgDocument =
        OrgParser.parseWithDispatch(lines.asSequence(), path, OrgParseConfig.DEFAULT, ExhaustiveDispatch)

    private fun measure(block: () -> Unit): Long {
        val startedAt = System.nanoTime()
        block()
        return (System.nanoTime() - startedAt) / 1_000_000
    }

    private fun randomLine(random: Random): String {
        val number = random.nextInt(1, 20)
        val prefix = when (random.nextInt(0, 8)) {
            0 -> " "
            1 -> "\t"
            2 -> "   "
            else -> ""
        }
        val body = when (random.nextInt(0, 22)) {
            0 -> "* H$number"
            1 -> "** H$number"
            2 -> "*** H$number"
            3 -> "* TODO T$number"
            4 -> "* [#A] Important $number"
            5 -> "SCHEDULED: <2026-03-0${random.nextInt(1, 9)} Mon>"
            6 -> "scheduled: <2026-03-0${random.nextInt(1, 9)} Mon>"
            7 -> "DEADLINE: <2026-04-0${random.nextInt(1, 9)} Thu>"
            8 -> "closed: [2026-02-0${random.nextInt(1, 9)} Sun]"
            9 -> ":PROPERTIES:"
            10 -> ":ID: id-$number"
            11 -> ":END:"
            12 -> ":end:"
            13 -> "#+BEGIN_SRC kotlin"
            14 -> "#+begin_src kotlin"
            15 -> "#+END_SRC"
            16 -> ":LOGBOOK:"
            17 -> ""
            18 -> "plain text $number"
            19 -> "*bold*"
            20 -> "*TODO"
            else -> "* Task $number :tag:"
        }
        return prefix + body
    }

    private fun perfFixtureFile(): Path? {
        val configured = System.getProperty("andromacs.perf.fixtures.dir")
        val candidates = buildList {
            if (configured != null) add(Paths.get(configured).resolve("home.org"))
            add(Paths.get("test-fixtures/perf/home.org"))
            add(Paths.get("../test-fixtures/perf/home.org"))
            add(Paths.get("../../test-fixtures/perf/home.org"))
        }
        return candidates
            .map { it.toAbsolutePath().normalize() }
            .firstOrNull { Files.isRegularFile(it) }
    }
}
