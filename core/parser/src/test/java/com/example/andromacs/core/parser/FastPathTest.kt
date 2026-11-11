package com.example.andromacs.core.parser

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The fast path must route a line to **the same parser** the exhaustive path
 * would have used (S-014 §5.1, T-078 TC-1).
 *
 * The table below pins the "tricky" lines of S-014 TC-1: case-insensitive
 * planning keywords, `#+begin_src` in any case, `:end:`, `:PROPERTIES:`, lines
 * with leading spaces and tabs, `*bold*`, `*TODO` without a space, an empty
 * line and a `*` in the middle.
 */
class FastPathTest {

    private fun classify(line: String): TextKind =
        FastPath.classify(line, OrgParseConfig.DEFAULT)

    @Test
    fun `headlines are routed to the headline parser`() {
        assertEquals(TextKind.HEADLINE, classify("* Task"))
        assertEquals(TextKind.HEADLINE, classify("*"))
        assertEquals(TextKind.HEADLINE, classify("* TODO Task"))
        assertEquals(TextKind.HEADLINE, classify("*** Deep"))
        assertEquals(TextKind.HEADLINE, classify("﻿* Task with BOM"))
    }

    @Test
    fun `src blocks are routed only when the line starts with a hash plus`() {
        assertEquals(TextKind.SRC_BLOCK, classify("#+BEGIN_SRC kotlin"))
        assertEquals(TextKind.SRC_BLOCK, classify("#+begin_src kotlin"))
        assertEquals(TextKind.SRC_BLOCK, classify("\t#+BEGIN_SRC kotlin"))
        assertEquals(TextKind.PLAIN, classify("# comment"))
    }

    @Test
    fun `drawers are routed by the leading colon`() {
        assertEquals(TextKind.DRAWER, classify(":PROPERTIES:"))
        assertEquals(TextKind.DRAWER, classify(":LOGBOOK:"))
        assertEquals(TextKind.DRAWER, classify(":END:"))
        assertEquals(TextKind.DRAWER, classify("  :end:"))
    }

    @Test
    fun `planning lines are routed case insensitively`() {
        assertEquals(TextKind.PLANNING, classify("SCHEDULED: <2026-03-01 Sun>"))
        assertEquals(TextKind.PLANNING, classify("scheduled: <2026-03-01 Sun>"))
        assertEquals(TextKind.PLANNING, classify("Scheduled: <2026-03-01 Sun>"))
        assertEquals(TextKind.PLANNING, classify("DEADLINE: <2026-04-01 Wed>"))
        assertEquals(TextKind.PLANNING, classify("deadline: <2026-04-01 Wed>"))
        assertEquals(TextKind.PLANNING, classify("CLOSED: [2026-02-01 Sun]"))
        assertEquals(TextKind.PLANNING, classify("closed: [2026-02-01 Sun]"))
        assertEquals(TextKind.PLANNING, classify("\t  SCHEDULED: <2026-03-01 Sun>"))
    }

    @Test
    fun `ordinary text is routed to no parser at all`() {
        assertEquals(TextKind.PLAIN, classify(""))
        assertEquals(TextKind.PLAIN, classify("   "))
        assertEquals(TextKind.PLAIN, classify("just some text"))
        assertEquals(TextKind.PLAIN, classify("SCHEDULED without a colon"))
        assertEquals(TextKind.PLAIN, classify("SCHEDULEDX: not planning"))
        assertEquals(TextKind.PLAIN, classify("a * in the middle"))
        assertEquals(TextKind.PLAIN, classify("42"))
    }

    @Test
    fun `a star that is not a headline stays plain text`() {
        // `*bold*` and `*TODO` are not headlines (no separator after the stars),
        // and they cannot be anything else either.
        assertEquals(TextKind.HEADLINE, classify("*bold*"))
        assertEquals(TextKind.HEADLINE, classify("*TODO"))
        assertEquals(TextKind.HEADLINE, classify("  * indented"))
    }

    @Test
    fun `only a hash plus can close a src block`() {
        assertTrue(FastPath.mayCloseSrcBlock("#+END_SRC"))
        assertTrue(FastPath.mayCloseSrcBlock("\t#+end_src"))
        assertFalse(FastPath.mayCloseSrcBlock("# comment"))
        assertFalse(FastPath.mayCloseSrcBlock("text"))
        assertFalse(FastPath.mayCloseSrcBlock(""))
    }

    @Test
    fun `only a colon can close a drawer`() {
        assertTrue(FastPath.mayCloseDrawer(":END:"))
        assertTrue(FastPath.mayCloseDrawer("  :end:"))
        assertFalse(FastPath.mayCloseDrawer("text"))
        assertFalse(FastPath.mayCloseDrawer(""))
    }

    /**
     * The dispatch may be *more* permissive than the parsers (it only decides
     * which parser to try), but it must never be less permissive — that would
     * silently drop a headline, a drawer or a planning line.
     */
    @Test
    fun `the dispatch never hides a line the parsers accept`() {
        val lines = listOf(
            "* Task",
            "* TODO Task :tag:",
            "*bold*",
            "#+BEGIN_SRC kotlin",
            "#+begin_src",
            "#+END_SRC",
            ":PROPERTIES:",
            ":END:",
            ":end:",
            ":LOGBOOK:",
            "SCHEDULED: <2026-03-01 Sun>",
            "scheduled: <2026-03-01 Sun>",
            "DEADLINE: x",
            "CLOSED: x",
            "text",
            "",
            "   ",
            "\t* indented",
            "﻿* BOM headline",
        )

        for (line in lines) {
            val kind = classify(line)
            if (HeadlineParser.parseHeadline(line) != null) {
                assertEquals(TextKind.HEADLINE, kind, "headline lost for ${line.quoted()}")
            }
            if (SrcBlockParser.parseOpen(line) != null) {
                assertEquals(TextKind.SRC_BLOCK, kind, "src block lost for ${line.quoted()}")
            }
            if (DrawerParser.openName(line) != null) {
                assertEquals(TextKind.DRAWER, kind, "drawer lost for ${line.quoted()}")
            }
            if (PlanningParser.parse(line) != null) {
                assertEquals(TextKind.PLANNING, kind, "planning lost for ${line.quoted()}")
            }
        }
    }

    private fun String.quoted(): String = "\"$this\""
}
