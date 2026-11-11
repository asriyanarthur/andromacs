package com.example.andromacs.perf

import com.example.andromacs.core.parser.DrawerParser
import com.example.andromacs.core.parser.OrgParser
import com.example.andromacs.core.parser.PlanningParser
import com.example.andromacs.core.parser.SrcBlockParser
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Headroom probe for the **fast path** (S-014, T-078).
 *
 * Before T-078 the parser ran four regex-based helpers on every line
 * (`SrcBlockParser.parseOpen`, `DrawerParser.openName`, `DrawerParser.isClose`,
 * `PlanningParser.parse`), although only lines starting with `#`, `:` or a
 * planning keyword can match. This probe measures how much of the parse time
 * those "blind" calls cost — the basis for the expected gain of the fast path
 * (S-014 §4, variant A).
 *
 * It is a measurement, not a regression gate: the numbers depend on the JIT
 * state, so the first round (cold) and the following rounds (warm) differ.
 */
class FastPathHeadroomTest {

    @Test
    fun `regex dispatch headroom`() {
        val fixture = fixtureFile()
        assumeTrue("perf fixture home.org is not available", fixture != null)
        val lines = Files.readAllLines(fixture!!)

        println("=== fast path headroom (${lines.size} строк) ===")
        repeat(3) { round ->
            // Полный разбор — текущий production-парсер (быстрый путь).
            val full = timed { OrgParser.parse(lines, "home.org") }

            // Сколько стоят четыре вызова на КАЖДОЙ строке (как до T-078).
            val blind = timed {
                for (line in lines) {
                    SrcBlockParser.parseOpen(line)
                    DrawerParser.openName(line)
                    DrawerParser.isClose(line)
                    PlanningParser.parse(line)
                }
            }

            // То же, но с дешёвой диспетчеризацией по первому символу —
            // именно так работает парсер после T-078.
            val dispatched = timed {
                for (line in lines) {
                    var i = 0
                    while (i < line.length && (line[i] == ' ' || line[i] == '\t')) i++
                    if (i >= line.length) continue
                    when (line[i]) {
                        '#' -> SrcBlockParser.parseOpen(line)
                        ':' -> {
                            DrawerParser.openName(line)
                            DrawerParser.isClose(line)
                        }
                        in 'A'..'Z' -> PlanningParser.parse(line)
                    }
                }
            }

            println(
                "round $round: полный разбор=$full мс | 4 вызова на каждой строке=$blind мс | " +
                    "с быстрым путём=$dispatched мс | экономия=${blind - dispatched} мс " +
                    "(${100 * (blind - dispatched) / blind.coerceAtLeast(1)}% времени вызовов)",
            )
        }
    }

    private fun timed(block: () -> Unit): Long {
        val startedAt = System.nanoTime()
        block()
        return (System.nanoTime() - startedAt) / 1_000_000
    }

    private fun fixtureFile(): Path? {
        val configured = System.getProperty("andromacs.perf.fixtures.dir")
        val candidates = buildList {
            if (configured != null) add(Paths.get(configured))
            add(Paths.get("test-fixtures/perf/home.org"))
            add(Paths.get("../test-fixtures/perf/home.org"))
        }
        return candidates
            .map { it.toAbsolutePath().normalize() }
            .firstOrNull { Files.isRegularFile(it) }
    }
}
