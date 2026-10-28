package com.example.andromacs.core.parser

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Tests for [PlanningParser] (S-004 FR-2, T-022).
 */
class PlanningParserTest {

    private data class Case(
        val line: String,
        val kind: PlanningKind,
        val value: String,
    )

    private val cases = listOf(
        Case("SCHEDULED: <2026-03-01 Sun>", PlanningKind.SCHEDULED, "<2026-03-01 Sun>"),
        Case("DEADLINE: <2026-04-30 Thu>", PlanningKind.DEADLINE, "<2026-04-30 Thu>"),
        Case("CLOSED: [2026-02-15 Sun]", PlanningKind.CLOSED, "[2026-02-15 Sun]"),
        Case("  SCHEDULED:   <2026-03-02 Mon +1w>  ", PlanningKind.SCHEDULED, "<2026-03-02 Mon +1w>"),
        Case("\tDEADLINE:\t<2026-03-20 Fri>", PlanningKind.DEADLINE, "<2026-03-20 Fri>"),
        Case("scheduled: <2026-03-03 Tue 10:00>", PlanningKind.SCHEDULED, "<2026-03-03 Tue 10:00>"),
        Case("Deadline: <2026-12-31 Thu>", PlanningKind.DEADLINE, "<2026-12-31 Thu>"),
        Case("closed: [2026-01-01 Thu]", PlanningKind.CLOSED, "[2026-01-01 Thu]"),
        Case("SCHEDULED:", PlanningKind.SCHEDULED, ""),
        Case("SCHEDULED: <2026-03-01 Sun>\r", PlanningKind.SCHEDULED, "<2026-03-01 Sun>"),
        Case(
            "SCHEDULED: <2026-03-01 Sun> DEADLINE: <2026-04-30 Thu>",
            PlanningKind.SCHEDULED,
            "<2026-03-01 Sun> DEADLINE: <2026-04-30 Thu>",
        ),
        Case("DEADLINE: <2026-03-01 Вс>", PlanningKind.DEADLINE, "<2026-03-01 Вс>"),
    )

    @Test
    fun `parses planning lines`() {
        for (case in cases) {
            val parsed = PlanningParser.parse(case.line)
            assertEquals(PlanningLine(case.kind, case.value), parsed, "line: \"${case.line}\"")
        }
    }

    @Test
    fun `ignores lines that are not planning`() {
        val notPlanning = listOf(
            "",
            "TODO Task",
            "SCHEDULED",
            "SCHEDULED <2026-03-01 Sun>",
            "NOT SCHEDULED: <2026-03-01 Sun>",
            "* SCHEDULED: <2026-03-01 Sun>",
            "body text with SCHEDULED: inside",
        )

        for (line in notPlanning) {
            assertNull(PlanningParser.parse(line), "must not be planning: \"$line\"")
        }
    }
}
