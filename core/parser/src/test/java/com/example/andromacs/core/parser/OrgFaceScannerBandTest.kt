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

    // --- cost on the UI thread (T-395, review M-2: the band scan runs in the layout) ---

    /** A line of [links] angle links and [tail] other characters. */
    private fun linkLine(links: Int, tail: Int, head: String = ""): String =
        head + "<https://a.co> ".repeat(links) + "x".repeat(tail)

    @Test
    fun `a line above the inline limit keeps its face as a whole and is not scanned inside`() {
        val limit = OrgFaceScanner.MAX_INLINE_LINE
        assertEquals(10_000, limit)

        // A link-dense heading just above the limit: the stars and the title are one HEADING
        // face, the links and the bold inside are not looked for.
        val long = "* " + linkLine(660, 92) + " *bold*"
        assertEquals(limit + 1, long.length)
        assertEquals(
            listOf(OrgFaceSpan(0, 1, OrgFace.HEADING, level = 1), OrgFaceSpan(2, long.length, OrgFace.HEADING, level = 1)),
            OrgFaceScanner.scanBlock(listOf(long)),
        )

        // The same line one character shorter is scanned inside: the links and the bold are faces.
        val short = "* " + linkLine(660, 91) + " *bold*"
        assertEquals(limit, short.length)
        val inside = OrgFaceScanner.scanBlock(listOf(short))
        assertTrue(inside.count { it.face == OrgFace.LINK } == 660)
        assertTrue(inside.any { it.face == OrgFace.BOLD })

        // A bullet keeps its face on a long line; the body of the line gets none (the
        // short one gets its links).
        val bullet = "- " + linkLine(700, 0)
        assertEquals(
            listOf(OrgFaceSpan(0, 1, OrgFace.LIST_BULLET)),
            OrgFaceScanner.scanBlock(listOf(bullet), TodoKeywordSet.DEFAULT),
        )
        val shortBullet = "- " + linkLine(660, 98)
        assertEquals(limit, shortBullet.length)
        assertEquals(
            660,
            OrgFaceScanner.scanBlock(listOf(shortBullet)).count { it.face == OrgFace.LINK },
        )
        // A long line inside a block is the block's face, as every line of the block.
        val body = "x".repeat(10_500)
        assertEquals(
            listOf(OrgFaceSpan(12, 12 + body.length, OrgFace.BLOCK_BODY)),
            OrgFaceScanner.scanBand(listOf("#+BEGIN_SRC", body), 1, 2),
        )
        // A long plain line: nothing at all (the paragraph face is the absence of a span).
        assertEquals(emptyList<OrgFaceSpan>(), OrgFaceScanner.scanBlock(listOf(linkLine(700, 0))))
    }

    @Test
    fun `the band scan of pathological lines stays linear`() {
        // The thresholds are an order of magnitude over the expected time
        // (a quadratic pass is 50-100x): the test guards the complexity, not
        // a frame, and must hold under a loaded parallel run of the suite.
        fun millis(block: () -> Unit): Double {
            // Warm up, then the mean of 20 runs.
            repeat(5) { block() }
            val started = System.nanoTime()
            repeat(20) { block() }
            return (System.nanoTime() - started) / 20 / 1_000_000.0
        }

        // A link-dense line far above the inline limit: the inline pass is skipped.
        val huge = linkLine(4_000, 10_000)
        val hugeMs = millis { OrgFaceScanner.scanBand(listOf(huge), 0, 1) }
        assertTrue(hugeMs < 20, "FR-C4: $hugeMs ms")

        // A link-dense line right under the limit: linear in its length.
        val dense = linkLine(660, 100)
        assertEquals(OrgFaceScanner.MAX_INLINE_LINE, dense.length)
        val denseMs = millis { OrgFaceScanner.scanBlock(listOf(dense)) }
        assertTrue(denseMs < 20, "link-dense line: $denseMs ms")

        // Unclosed brackets: linear too (the rest of the line was searched once per `[[`).
        val open = "[[".repeat(OrgFaceScanner.MAX_INLINE_LINE / 2)
        assertEquals(OrgFaceScanner.MAX_INLINE_LINE, open.length)
        val openMs = millis { OrgFaceScanner.scanBlock(listOf(open)) }
        assertTrue(openMs < 20, "unclosed brackets: $openMs ms")

        // A band of 160 such lines (the viewport and its margins).
        val bandMs = millis { OrgFaceScanner.scanBand(List(160) { dense }, 20, 180) }
        assertTrue(bandMs < 80, "band of dense lines: $bandMs ms")
    }

    @Test
    fun `a line without a single marker character is not scanned inside`() {
        // T-395 (review M-2): the scan runs on the UI thread; a plain line must
        // cost one look at its characters, not three passes with link lookups.
        val plain = listOf(
            "line 0001 filler xxxx",
            "Просто текст, 123 — без разметки. (скобки) «кавычки» ;:!? etc.",
            "SCHEDULED 2026-12-14 Mon",
            "a b\tc",
            "http x", "HTTP", "ttp", "h", "H",
            "x".repeat(10_000),
        )
        for (line in plain) assertEquals(emptyList<OrgFaceSpan>(), OrgFaceScanner.scanInline(line), line.take(40))

        // Every inline face starts with a character the quick look knows.
        for (link in listOf("<https://a.co>", "[[x]]", "[[x][y]]", "https://a.co", "HTTPS://a.co")) {
            assertEquals(listOf(OrgFaceSpan(0, link.length, OrgFace.LINK)), OrgFaceScanner.scanInline(link), link)
        }
        for (stamp in listOf("<2026-12-14 Mon>", "[2026-12-14]")) {
            assertEquals(listOf(OrgFaceSpan(0, stamp.length, OrgFace.TIMESTAMP)), OrgFaceScanner.scanInline(stamp), stamp)
        }
        for ((text, face) in listOf("*b*" to OrgFace.BOLD, "/i/" to OrgFace.ITALIC, "_u_" to OrgFace.UNDERLINE, "+s+" to OrgFace.STRIKE, "~c~" to OrgFace.CODE, "=v=" to OrgFace.VERBATIM)) {
            assertEquals(listOf(OrgFaceSpan(1, 2, face)), OrgFaceScanner.scanInline(text), text)
        }

        fun millis(block: () -> Unit): Double {
            repeat(5) { block() }
            val started = System.nanoTime()
            repeat(20) { block() }
            return (System.nanoTime() - started) / 20 / 1_000_000.0
        }
        // The plain lines of a band the size of the dense one: a fraction of its price —
        // and several times cheaper than the same lines once each holds a marker (the
        // marker sends the line through all three passes). Measured against each other,
        // so that a loaded machine does not decide the outcome (review round 2, n-4).
        val plainBand = List(160) { "line %04d filler %s".format(it, "x".repeat(9_970)) }
        val plainMs = millis { OrgFaceScanner.scanBand(plainBand, 20, 180) }
        assertTrue(plainMs < 40, "band of plain long lines: $plainMs ms")
        val markedBand = List(160) { "line %04d filler %s h".format(it, "x".repeat(9_968)) }
        val markedMs = millis { OrgFaceScanner.scanBand(markedBand, 20, 180) }
        assertTrue(plainMs * 2.5 < markedMs, "plain $plainMs ms against marked $markedMs ms")
    }

    @Test
    fun `a line of unclosed emphasis markers stays linear`() {
        // Review round 2, n-1: every marker left open used to look up to 2,000
        // characters ahead — markers × 2,000 steps per line, on the UI thread.
        val line = "*a ".repeat(OrgFaceScanner.MAX_INLINE_LINE / 3) + "*"
        assertEquals(OrgFaceScanner.MAX_INLINE_LINE, line.length)
        assertEquals(emptyList<OrgFaceSpan>(), OrgFaceScanner.scanBlock(listOf(line)))
        // The same with every marker.
        for (marker in "*/_+~=") {
            val unclosed = "$marker a ".repeat(OrgFaceScanner.MAX_INLINE_LINE / 4)
            assertEquals(emptyList<OrgFaceSpan>(), OrgFaceScanner.scanInline(unclosed.trim()), "$marker")
        }

        fun millis(block: () -> Unit): Double {
            repeat(5) { block() }
            val started = System.nanoTime()
            repeat(20) { block() }
            return (System.nanoTime() - started) / 20 / 1_000_000.0
        }
        val oneLine = millis { OrgFaceScanner.scanBlock(listOf(line)) }
        assertTrue(oneLine < 20, "one line of unclosed markers: $oneLine ms")
        val band = millis { OrgFaceScanner.scanBand(List(160) { line }, 20, 180) }
        assertTrue(band < 80, "band of unclosed markers: $band ms")
    }

    @Test
    fun `emphasis closes on the first candidate that crosses nothing`() {
        // The candidates of a line are collected once (n-1); the rules did not change.
        fun bold(text: String) = OrgFaceScanner.scanInline(text).filter { it.face == OrgFace.BOLD }
        fun italic(text: String) = OrgFaceScanner.scanInline(text).filter { it.face == OrgFace.ITALIC }

        // The first star is closed by the last one: the star after a space is no close.
        assertEquals(listOf(OrgFaceSpan(1, 5, OrgFace.BOLD)), bold("*a *b*"))
        // A star left open does not stop the emphasis after it.
        assertEquals(listOf(OrgFaceSpan(7, 13, OrgFace.ITALIC)), italic("*open /italic/ still"))
        // A marker on a line of its own kind: `**` is not a close of `*`...
        assertTrue(bold("**").isEmpty())
        // ...and closes only on a boundary.
        assertTrue(bold("*a*b").isEmpty())
        assertEquals(listOf(OrgFaceSpan(1, 2, OrgFace.BOLD)), bold("*a*, b"))
        // A link wins over an emphasis that would cross it.
        assertTrue(bold("*a <https://x.co> b*").isEmpty())
        assertEquals(listOf(OrgFaceSpan(1, 3, OrgFace.BOLD)), bold("*ab* <https://x.co>"))
        // Beyond the body limit there is no close; right inside it there is.
        val limit = OrgFaceScanner.MAX_EMPHASIS_BODY
        assertTrue(bold("*a" + "b".repeat(limit) + "*").isEmpty())
        assertTrue(bold("*a" + "b".repeat(limit - 2) + "*").isEmpty())
        val near = "*a" + "b".repeat(limit - 3) + "*"
        assertEquals(listOf(OrgFaceSpan(1, near.length - 1, OrgFace.BOLD)), bold(near))
        // Nothing after a line break is a candidate.
        assertTrue(bold("*a\nb*").isEmpty())
    }

    @Test
    fun `the lines above the band may be cheap views`() {
        val text = "#+BEGIN_EXAMPLE\n* in the block\n#+END_EXAMPLE\n:PROPERTIES:\n:ID: x\n:END:\n* TODO real :tag:\nbody *bold*"
        val lines = text.split('\n')
        // A slice of the whole text per line: no string is made for the lines above the band.
        val slices = mutableListOf<CharSequence>()
        var start = 0
        for (line in lines) {
            slices += text.subSequence(start, start + line.length)
            start += line.length + 1
        }
        val bandStart = lines.take(6).sumOf { it.length + 1 }
        val expected = OrgFaceScanner.scanBlock(lines).filter { it.start >= bandStart }
        assertTrue(expected.isNotEmpty())
        assertEquals(expected, OrgFaceScanner.scanBand(slices, 6, 8))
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
