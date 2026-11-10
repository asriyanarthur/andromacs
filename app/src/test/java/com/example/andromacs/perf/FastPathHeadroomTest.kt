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
 * Headroom probe for the **fast path** proposal (S-014, T-078).
 *
 * The parser runs four regex-based helpers on every line of the document
 * (`SrcBlockParser.parseOpen`, `DrawerParser.openName`, `DrawerParser.isClose`,
 * `PlanningParser.parse`), although only lines starting with `#`, `:` or an
 * uppercase letter can ever match. This probe measures how much of the parse
 * time those "blind" calls cost — it is the basis for the expected gain of the
 * fast path (S-014 §4, вариант A).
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
            // Полный разбор — baseline.
            val full = timed { OrgParser.parse(lines, "home.org") }

            // Сколько стоят четыре вызова на КАЖДОЙ строке (как сейчас).
            val blind = timed {
                for (line in lines) {
                    SrcBlockParser.parseOpen(line)
                    DrawerParser.openName(line)
                    DrawerParser.isClose(line)
                    PlanningParser.parse(line)
                }
            }

            // То же, но с дешёвой диспетчеризацией по первому символу.
            val dispatched = timed {
                for (line in lines) {
                    var index = 0
                    while (index < line.length && (line[index] == ' ' || line[index] == '\t')) {
                        index++
                    }
                    if (index >= line.length) continue
                    when (line[index]) {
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
                "round $round: полный разбор=${full} мс | 4 вызова на каждой строке=$blind мс | " +
                    "с быстрым путём=$dispatched мс | экономия=${blind - dispatched} мс " +
                    "(${(100 * (blind - dispatched) / blind.coerceAtLeast(1))}% времени вызовов)",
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
