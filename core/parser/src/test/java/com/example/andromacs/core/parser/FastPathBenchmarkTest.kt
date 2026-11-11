package com.example.andromacs.core.parser

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Before/after measurement of the fast path on the **real** `.org` file
 * (S-014 §13 T-078, T-080).
 *
 * The fixture is the user's personal file (412 KiB, ~10 800 lines, ~1 000
 * headlines) and is not committed — the probe skips itself when it is missing.
 *
 * Two parses are compared:
 * - the **exhaustive** path (pre-T-078): every parser is tried on every line;
 * - the **fast** path (production): only the parser that can match is called.
 *
 * On ART (ART/ICU) the difference is much larger than on the JVM, because the
 * regex calls dominate there (S-014 §1.2).
 */
class FastPathBenchmarkTest {

    @Test
    fun `fast path parses the real file faster than the exhaustive path`() {
        val fixture = fixtureFile()
        if (fixture == null) {
            println("PROBE: perf fixture home.org is not available — skipped")
            return
        }
        val lines = Files.readAllLines(fixture)

        // Warm up both paths so the JIT is not part of the measurement.
        repeat(3) {
            exhaustive(lines)
            fast(lines)
        }

        val exhaustiveMillis = bestOf(5) { exhaustive(lines) }
        val fastMillis = bestOf(5) { fast(lines) }

        println(
            "PROBE: ${lines.size} строк | полный путь=$exhaustiveMillis мс | " +
                "быстрый путь=$fastMillis мс | " +
                "экономия=${exhaustiveMillis - fastMillis} мс " +
                "(${100 * (exhaustiveMillis - fastMillis) / exhaustiveMillis.coerceAtLeast(1)}%)",
        )

        assertTrue(
            fastMillis <= exhaustiveMillis,
            "fast path took ${fastMillis}ms, exhaustive took ${exhaustiveMillis}ms",
        )
    }

    private fun exhaustive(lines: List<String>): Long {
        val startedAt = System.nanoTime()
        OrgParser.parseWithDispatch(lines.asSequence(), "home.org", OrgParseConfig.DEFAULT, ExhaustiveDispatch)
        return (System.nanoTime() - startedAt) / 1_000_000
    }

    private fun fast(lines: List<String>): Long {
        val startedAt = System.nanoTime()
        OrgParser.parse(lines, "home.org")
        return (System.nanoTime() - startedAt) / 1_000_000
    }

    /** The best (lowest) of [rounds] runs — the least noisy estimate. */
    private fun bestOf(rounds: Int, block: () -> Long): Long {
        var best = Long.MAX_VALUE
        repeat(rounds) {
            val elapsed = block()
            if (elapsed < best) best = elapsed
        }
        return best
    }

    private fun fixtureFile(): Path? {
        val configured = System.getProperty("andromacs.perf.fixtures.dir")
        val candidates = buildList {
            // The property points at the *directory* holding the fixture.
            if (configured != null) add(Paths.get(configured).resolve(FIXTURE_NAME))
            add(Paths.get("test-fixtures/perf/$FIXTURE_NAME"))
            add(Paths.get("../test-fixtures/perf/$FIXTURE_NAME"))
            add(Paths.get("../../test-fixtures/perf/$FIXTURE_NAME"))
        }
        return candidates
            .map { it.toAbsolutePath().normalize() }
            .firstOrNull { Files.isRegularFile(it) }
    }

    private companion object {
        const val FIXTURE_NAME = "home.org"
    }
}
