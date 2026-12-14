package com.example.andromacs.core.parser

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * T-395 (AC-8): the band scan of [OrgFaceScanner.scanBand] — the faces of a
 * few lines of a fragment, equal to the block scan with the other lines'
 * spans removed, with the block / drawer state carried across the lines
 * above the band.
 */
class OrgFaceScannerBandTest {

    @Test
    fun `band is the block scan without the spans of the other lines`() {
        val lines = listOf(
            "* TODO Задача :work:",
            "SCHEDULED: <2026-12-14 Mon 09:00>",
            ":PROPERTIES:",
            ":ID: band-0001",
            ":END:",
            "#+BEGIN_SRC kotlin",
            "val x = *not bold*",
            "#+END_SRC",
            "| a | b |",
            "# a comment",
            "- item with *bold* and [[id:x][link]]",
            "plain *text* /italic/",
        )

        for (first in 0..lines.size) {
            for (last in first..lines.size) {
                val expected = blockFiltered(lines, first, last)
                val actual = OrgFaceScanner.scanBand(lines, first, last)
                assertEquals(expected, actual, "band [$first, $last)")
                // Spans never leave the band.
                val bandStart = lineStarts(lines).getOrElse(first) { -1 }
                val bandEnd = lineStarts(lines).getOrElse(last) { -1 }
                for (span in actual) {
                    assertTrue(span.start >= bandStart && span.end <= bandEnd, "span $span outside [$bandStart, $bandEnd)")
                }
            }
        }
    }

    @Test
    fun `a drawer opened above the band keeps its state inside the band`() {
        val lines = listOf(":LOGBOOK:", "clock text *not bold*", ":END:", "* heading", "body")
        // Inside the drawer the body is plain, ":END:" closes, then the heading.
        assertEquals(
            listOf(
                OrgFaceSpan(32, 37, OrgFace.DRAWER),
                OrgFaceSpan(38, 39, OrgFace.HEADING, level = 1),
                OrgFaceSpan(40, 47, OrgFace.HEADING, level = 1),
            ),
            OrgFaceScanner.scanBand(lines, 2, 5),
        )
        assertEquals(
            listOf(OrgFaceSpan(38, 39, OrgFace.HEADING, level = 1), OrgFaceSpan(40, 47, OrgFace.HEADING, level = 1)),
            OrgFaceScanner.scanBand(lines, 3, 4),
        )
    }

    @Test
    fun `a properties drawer opened above the band paints the keys inside the band`() {
        val lines = listOf(":PROPERTIES:", ":ID: abc", ":Effort: 1:00", ":END:", ":OTHER:", ":ID: not-a-key-face")
        assertEquals(
            listOf(OrgFaceSpan(13, 17, OrgFace.DRAWER), OrgFaceSpan(22, 30, OrgFace.DRAWER)),
            OrgFaceScanner.scanBand(lines, 1, 3),
        )
        // In a drawer that is not :PROPERTIES: the body stays plain.
        assertTrue(OrgFaceScanner.scanBand(lines, 5, 6).isEmpty())
    }

    @Test
    fun `a block opened above the band keeps its state inside the band`() {
        val lines = listOf("#+begin_src kotlin", "* looks like a heading", "#+BEGIN_QUOTE", "nested", "#+end_quote", "#+END_SRC", "* real heading")
        assertEquals(
            listOf(
                OrgFaceSpan(19, 41, OrgFace.BLOCK_BODY),
                OrgFaceSpan(42, 55, OrgFace.BLOCK_DELIM),
                OrgFaceSpan(56, 62, OrgFace.BLOCK_BODY),
                OrgFaceSpan(63, 74, OrgFace.BLOCK_DELIM),
            ),
            OrgFaceScanner.scanBand(lines, 1, 5),
        )
        assertEquals(
            listOf(OrgFaceSpan(85, 86, OrgFace.HEADING, level = 1), OrgFaceSpan(87, 99, OrgFace.HEADING, level = 1)),
            OrgFaceScanner.scanBand(lines, 6, 7),
        )
    }

    @Test
    fun `an unterminated block or drawer above the band holds to the end`() {
        // An open block: every later line is block body, a heading included.
        val block = listOf("#+BEGIN_EXAMPLE", "still in", "* not a heading")
        assertEquals(
            listOf(OrgFaceSpan(16, 24, OrgFace.BLOCK_BODY), OrgFaceSpan(25, 40, OrgFace.BLOCK_BODY)),
            OrgFaceScanner.scanBand(block, 1, 3),
        )
        // An open custom drawer: its body is plain, ":KEY: value" included.
        val drawer = listOf(":CUSTOM:", "body", ":KEY: value")
        assertTrue(OrgFaceScanner.scanBand(drawer, 1, 3).isEmpty())
    }

    @Test
    fun `band bounds are clamped and an empty band is empty`() {
        val lines = listOf("* one", "two", "* three")
        assertEquals(OrgFaceScanner.scanBlock(lines), OrgFaceScanner.scanBand(lines, -5, 100))
        assertEquals(OrgFaceScanner.scanBlock(lines), OrgFaceScanner.scanBand(lines, 0, 3))
        assertTrue(OrgFaceScanner.scanBand(lines, 2, 2).isEmpty())
        assertTrue(OrgFaceScanner.scanBand(lines, 5, 9).isEmpty())
        assertTrue(OrgFaceScanner.scanBand(emptyList(), 0, 3).isEmpty())
        assertEquals(
            listOf(OrgFaceSpan(10, 11, OrgFace.HEADING, level = 1), OrgFaceSpan(12, 17, OrgFace.HEADING, level = 1)),
            OrgFaceScanner.scanBand(lines, 2, 99),
        )
    }

    @Test
    fun `band equals the filtered block scan on random fragments`() {
        val pool = listOf(
            "", "   ", "\t", "* TODO Задача :work:home:", "** DONE Готово", "*** plain heading",
            "SCHEDULED: <2026-12-14 Mon 09:00>", "DEADLINE: <2026-12-20 Sun>", "CLOSED: [2026-12-01 Tue]",
            ":PROPERTIES:", ":ID: random-1", ":Effort: 0:15", ":END:", ":LOGBOOK:", ":CUSTOM:", "  :INDENTED:",
            "#+BEGIN_SRC kotlin", "#+begin_quote", "#+END_SRC", "#+end_quote", "code *not emphasis*",
            "| a | b |", "|---|", "# comment line", "#+TITLE: Title", "#+TODO: TODO | NEXT | DONE",
            "- bullet *bold*", "+ plus /ital/", "1. numbered =verb=", "text with _under_ and ~code~",
            "https://example.com/x and [[id:a][label]] and <https://b.co>", "*not bold at start", "plain words here",
            "** spaced stars", ":END: trailing", "#+begin_undefined", "x", "* heading with TODO inside? no",
        )
        val random = Random(2026_12_14)
        repeat(400) { iteration ->
            val count = random.nextInt(0, 40)
            val lines = List(count) { pool[random.nextInt(pool.size)] }
            val first = random.nextInt(-2, count + 3)
            val last = random.nextInt(first.coerceAtMost(count), count + 3)
            val keywords = if (iteration % 2 == 0) TodoKeywordSet.DEFAULT else TodoKeywordSet(listOf("NEXT"), listOf("FINISHED"))
            val expected = blockFiltered(lines, first.coerceIn(0, count), last.coerceIn(first.coerceIn(0, count), count), keywords)
            val actual = OrgFaceScanner.scanBand(lines, first, last, keywords)
            assertEquals(expected, actual, "lines=$lines band=[$first, $last)")
        }
    }

    /** `scanBlock` with the spans of the lines outside `[first, last)` removed. */
    private fun blockFiltered(
        lines: List<String>,
        first: Int,
        last: Int,
        keywords: TodoKeywordSet = TodoKeywordSet.DEFAULT,
    ): List<OrgFaceSpan> {
        val starts = lineStarts(lines)
        return OrgFaceScanner.scanBlock(lines, keywords)
            .filter { span -> span.start >= starts[first] && span.end <= starts[last] }
    }

    /** Offset of every line start plus the end of the text (`size + 1` entries). */
    private fun lineStarts(lines: List<String>): List<Int> {
        val starts = ArrayList<Int>(lines.size + 1)
        var offset = 0
        starts += 0
        for (line in lines) {
            offset += line.length + 1
            starts += offset
        }
        return starts
    }
}
