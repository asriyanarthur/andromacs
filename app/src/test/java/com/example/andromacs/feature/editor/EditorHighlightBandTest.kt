package com.example.andromacs.feature.editor

import com.example.andromacs.core.logging.EventLog
import com.example.andromacs.core.logging.LogRecord
import com.example.andromacs.core.parser.OrgFaceScanner
import com.example.andromacs.core.parser.TodoKeywordSet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * T-395 (AC-9, AC-6): the band of styled lines — what the viewport shows,
 * carried through an edit, with a margin, with hysteresis — and the scanner
 * that paints only that band of the text the field holds.
 */
class EditorHighlightBandTest {

    // --- the viewport -----------------------------------------------------

    @Test
    fun `the viewport shows the lines whose box meets it, edges included`() {
        // Ten lines of 20 px, a few wrapped (taller).
        fun top(line: Int): Float = (0 until line).sumOf { if (it == 3 || it == 7) 40 else 20 }.toFloat()
        fun bottom(line: Int): Float = top(line) + if (line == 3 || line == 7) 40f else 20f
        val lines = 10

        assertEquals(0..2, EditorHighlightBand.visibleLines(lines, 0, 60, ::top, ::bottom))
        // Scrolled to 60: the wrapped line 3 (60..100) is the first; line 6 starts at 140 and is out.
        assertEquals(3..5, EditorHighlightBand.visibleLines(lines, 60, 80, ::top, ::bottom))
        // A scroll exactly on an edge: the line ending there is not visible anymore;
        // a viewport ending exactly on an edge does not include the next line.
        assertEquals(2..5, EditorHighlightBand.visibleLines(lines, 40, 81, ::top, ::bottom))
        assertEquals(2..4, EditorHighlightBand.visibleLines(lines, 40, 80, ::top, ::bottom))
    }

    @Test
    fun `a viewport past the text shows its last line, an empty text no line`() {
        assertEquals(4..4, EditorHighlightBand.visibleLines(5, 1000, 50, { it * 10f }, { it * 10f + 10f }))
        assertEquals(0..0, EditorHighlightBand.visibleLines(1, 0, 50, { 0f }, { 10f }))
        assertEquals(IntRange.EMPTY, EditorHighlightBand.visibleLines(0, 0, 50, { 0f }, { 0f }))
        // A zero viewport is one pixel: whatever is under the scroll position.
        assertEquals(3..3, EditorHighlightBand.visibleLines(5, 30, 0, { it * 10f }, { it * 10f + 10f }))
    }

    @Test
    fun `the first visible line follows from the scroll and the line height when there is no layout`() {
        assertEquals(0, EditorHighlightBand.estimatedFirstLine(0, 24f))
        assertEquals(3, EditorHighlightBand.estimatedFirstLine(75, 24f))
        assertEquals(0, EditorHighlightBand.estimatedFirstLine(500, 0f))
        assertEquals(0, EditorHighlightBand.estimatedFirstLine(-20, 24f))
    }

    // --- the margin and the hysteresis --------------------------------------

    @Test
    fun `the band is the viewport plus the margin, inside the text`() {
        assertEquals(0..60, EditorHighlightBand.withMargin(0..0, 400, margin = 60))
        assertEquals(40..160, EditorHighlightBand.withMargin(100..100, 400, margin = 60))
        assertEquals(339..399, EditorHighlightBand.withMargin(399..399, 400, margin = 60))
        assertEquals(0..9, EditorHighlightBand.withMargin(3..7, 10, margin = 60))
        assertEquals(IntRange.EMPTY, EditorHighlightBand.withMargin(3..7, 0))
        assertEquals(IntRange.EMPTY, EditorHighlightBand.withMargin(IntRange.EMPTY, 400))
        assertEquals(60, EditorHighlightBand.MARGIN_LINES)
    }

    @Test
    fun `the band is kept while it covers the need and replaced when it does not`() {
        val state = HighlightBandState()

        val first = state.bandFor(40..160)
        assertEquals(40..160, first)
        // Keystrokes inside, and the exact viewport once the layout arrives.
        assertEquals(first, state.bandFor(100..100))
        assertEquals(first, state.bandFor(45..150))
        assertTrue(state.bandFor(45..150) === first)
        // The viewport with its margin left the band.
        assertEquals(90..210, state.bandFor(90..210))
        assertEquals(90..210, state.bandFor(150..150))
        // A shrinking need does not shrink the band.
        assertEquals(90..210, state.bandFor(200..200))
        // An empty need replaces the band and is never "covered".
        assertEquals(IntRange.EMPTY, state.bandFor(IntRange.EMPTY))
        assertEquals(5..9, state.bandFor(5..9))
    }

    // --- from the layout to the lines of the text --------------------------

    @Test
    fun `the characters of the lines of a layout are found, and the lines of the text holding them`() {
        // "ab\ncdef\nghi": lines of the text 0, 1, 2; a layout that wraps "cdef" into two.
        val text = "ab\ncdef\nghi"
        fun lineStart(line: Int): Int = listOf(0, 3, 5, 8)[line]
        fun lineEnd(line: Int): Int = listOf(3, 5, 8, 11)[line]

        // Visual lines 1..2 ("cd", "ef\n") are the characters 3 until 8: the line of the text 1.
        val characters = EditorHighlightBand.characters(1..2, ::lineStart, ::lineEnd)
        assertEquals(3 until 8, characters)
        assertEquals(1..1, EditorHighlightBand.logicalLines(text, characters.first, characters.last + 1))
        // The whole viewport plus one line each side.
        assertEquals(0..2, EditorHighlightBand.logicalLines(text, 0, 11))
        // A band that begins in the middle of a wrapped line holds that line.
        assertEquals(1..1, EditorHighlightBand.logicalLines(text, 4, 6))
        assertEquals(1..2, EditorHighlightBand.logicalLines(text, 4, 9))
        // A band that ends on a line break includes the line it ends.
        assertEquals(0..1, EditorHighlightBand.logicalLines(text, 0, 8))
        // Nothing, or past the text.
        assertEquals(IntRange.EMPTY, EditorHighlightBand.logicalLines(text, 5, 5))
        assertEquals(IntRange.EMPTY, EditorHighlightBand.logicalLines(text, 6, 2))
        assertEquals(2..2, EditorHighlightBand.logicalLines(text, 8, 500))
        assertEquals(IntRange.EMPTY, EditorHighlightBand.characters(IntRange.EMPTY, ::lineStart, ::lineEnd))
        // The empty line after a final line break has no character: it is nobody's.
        assertEquals(IntRange.EMPTY, EditorHighlightBand.logicalLines("a\nb\n", 4, 4))
        assertEquals(0..0, EditorHighlightBand.logicalLines("a\nb\n", 0, 2))
    }

    // --- through an edit ---------------------------------------------------

    @Test
    fun `a same-length text keeps its visible lines`() {
        assertEquals(10..40, EditorHighlightBand.throughEdit(10..40, "* TODO a\nbody", "* TODO b\nbody"))
    }

    @Test
    fun `typing inside the viewport keeps its lines, a line break widens them`() {
        val old = (0 until 100).joinToString("") { "line $it\n" }
        val visible = 10..40
        assertEquals(visible, EditorHighlightBand.throughEdit(visible, old, old.replace("line 20\n", "line 20x\n")))
        // Enter inside line 20: lines 21.. shift down by one.
        assertEquals(10..41, EditorHighlightBand.throughEdit(visible, old, old.replace("line 20\n", "line \n20\n")))
        // Enter above the viewport: everything moves down by one.
        assertEquals(11..41, EditorHighlightBand.throughEdit(visible, old, old.replace("line 2\n", "line \n2\n")))
        // A line deleted above: everything moves up.
        assertEquals(9..39, EditorHighlightBand.throughEdit(visible, old, old.replace("line 5\n", "")))
        // Three lines pasted above the viewport: down by three.
        assertEquals(13..43, EditorHighlightBand.throughEdit(visible, old, old.replace("line 2\n", "line 2\na\nb\nc\n")))
        // A line deleted inside the viewport: the next line is pulled in, the viewport ends one line later.
        assertEquals(10..41, EditorHighlightBand.throughEdit(visible, old, old.replace("line 30\n", "")))
    }

    @Test
    fun `a replacement inside the viewport keeps its start and covers its end, with room to spare`() {
        val old = (0 until 100).joinToString("") { "line $it\n" }
        val visible = 10..40
        // Lines pasted inside push the end out by as many: exact.
        val pasted = old.replace("line 12\n", "x\ny\nz\nw\nv\nline 12\n")
        assertEquals(10..45, EditorHighlightBand.throughEdit(visible, old, pasted))
        // Lines removed inside pull the next ones in: the end moves down by the
        // number of removed rows, or further — the answer is never short.
        val fiveToOne = old.replaceRange(old.indexOf("line 38\n"), old.indexOf("line 43\n"), "one\n")
        assertCovers(shown = 10..40, answer = EditorHighlightBand.throughEdit(visible, old, fiveToOne), overshoot = 8)
        val tenToTwo = old.replaceRange(old.indexOf("line 15\n"), old.indexOf("line 25\n"), "a\nb\n")
        assertCovers(shown = 10..40, answer = EditorHighlightBand.throughEdit(visible, old, tenToTwo), overshoot = 16)
    }

    @Test
    fun `an edit meeting an edge of the viewport starts or ends at the replaced lines`() {
        val old = (0 until 100).joinToString("") { "line $it\n" }
        val visible = 10..40
        // Meets the top edge: the answer starts at the first replaced line.
        val top = EditorHighlightBand.throughEdit(visible, old, old.replace("line 8\nline 9\nline 10\n", "one\n"))
        assertEquals(8, top.first)
        assertTrue(top.last >= 40)
        // Meets the bottom edge: the answer ends at the last replaced line, moved.
        val bottom = EditorHighlightBand.throughEdit(visible, old, old.replace("line 40\nline 41\n", "x\n"))
        assertEquals(10, bottom.first)
        assertTrue(bottom.last >= 40)
    }

    @Test
    fun `texts of other lengths and an empty viewport are handled`() {
        assertEquals(IntRange.EMPTY, EditorHighlightBand.throughEdit(IntRange.EMPTY, "a", "ab"))
        // An edit below the viewport does not move it.
        assertEquals(1..3, EditorHighlightBand.throughEdit(1..3, "a\nb\nc\nd\ne", "a\nb\nc\nd\nx\ne"))
        // Typed at the end of the last visible line, new lines count as visible.
        assertEquals(1..5, EditorHighlightBand.throughEdit(1..3, "a\nb\nc\nd", "a\nb\nc\nd\ne\nf"))
        // An empty text that got two lines: both are visible.
        assertEquals(0..1, EditorHighlightBand.throughEdit(0..0, "", "x\ny"))
    }

    // --- the scanner -------------------------------------------------------

    @Test
    fun `the scanner paints the band of the text it is given`() {
        val text = (0 until 30).joinToString("\n") { if (it % 5 == 0) "* TODO Задача $it" else "body $it with *bold*" }
        val keywords = TodoKeywordSet.DEFAULT
        for (band in listOf(0..0, 0..9, 5..14, 10..10, 25..29, 29..60, 40..50)) {
            val lines = text.lines()
            val starts = lineStarts(lines)
            val expected = OrgFaceScanner.scanBlock(lines, keywords)
                .filter { it.start >= starts[band.first.coerceAtMost(lines.size)] && it.end <= starts[(band.last + 1).coerceAtMost(lines.size)] }
            assertEquals("band $band", expected, BandFaceScanner(band, keywords).spans(text))
        }
        assertTrue(BandFaceScanner(IntRange.EMPTY, keywords).spans(text).isEmpty())
    }

    @Test
    fun `the scanner reads a text that ends with a line break like the block scan`() {
        val text = "* TODO a\nbody\n"
        assertEquals(OrgFaceScanner.scanBlock(listOf("* TODO a")), BandFaceScanner(0..0, TodoKeywordSet.DEFAULT).spans(text))
        // The empty line after the final line break is a line too, and it is plain.
        assertTrue(BandFaceScanner(2..2, TodoKeywordSet.DEFAULT).spans(text).isEmpty())
        assertEquals(OrgFaceScanner.scanBlock(text.lines()), BandFaceScanner(0..5, TodoKeywordSet.DEFAULT).spans(text))
        assertTrue(BandFaceScanner(0..2, TodoKeywordSet.DEFAULT).spans("").isEmpty())
    }

    // --- the journal -------------------------------------------------------

    @Test
    fun `one record in twenty carries the lines and the spans of the band scan`() {
        val log = EventLog(clock = { 1_000L })
        val diagnostics = HighlightDiagnostics(log, every = 20, now = { 0L })
        val text = "* TODO a\nbody"

        // Star, keyword and title of the heading: three spans.
        repeat(19) { assertEquals(3, diagnostics.scan(2) { OrgFaceScanner.scanBlock(text.lines()) }.size) }
        val records = log.recentRecords().filter { it.name == HighlightDiagnostics.PERF_HIGHLIGHT }
        assertEquals(1, records.size)
        val record = records.single() as LogRecord.Timing
        assertEquals(mapOf("lines" to "2", "spans" to "3"), record.attributes)
        assertEquals(1L, log.stat(HighlightDiagnostics.PERF_HIGHLIGHT)?.count)

        repeat(20) { diagnostics.scan(2) { OrgFaceScanner.scanBlock(text.lines()) } }
        assertEquals(2L, log.stat(HighlightDiagnostics.PERF_HIGHLIGHT)?.count)
        assertEquals(HighlightDiagnostics.MEASURE_EVERY, 20)
    }

    @Test
    fun `a failing scan paints nothing and is journalled once per window`() {
        var now = 0L
        val log = EventLog(clock = { now })
        val diagnostics = HighlightDiagnostics(log, every = 20, errorWindowMillis = 5_000L, now = { now })

        assertTrue(diagnostics.scan(10) { throw IllegalStateException("boom") }.isEmpty())
        now = 1_000L
        assertTrue(diagnostics.scan(10) { throw IllegalStateException("boom") }.isEmpty())
        now = 5_000L
        assertTrue(diagnostics.scan(10) { error("late") }.isEmpty())

        val errors = log.recentRecords().filter { it.name == HighlightDiagnostics.SCANNER_ERROR }
        assertEquals(listOf("boom", "late"), errors.map { it.attributes[HighlightDiagnostics.ATTR_ERROR] })
    }

    /** The answer names the true lines of the viewport and at most [overshoot] more at its end. */
    private fun assertCovers(shown: IntRange, answer: IntRange, overshoot: Int) {
        assertTrue("answer $answer does not start with $shown", answer.first <= shown.first)
        assertTrue("answer $answer is short of $shown", answer.last >= shown.last)
        assertTrue("answer $answer is too wide for $shown", answer.last <= shown.last + overshoot)
    }

    private fun lineStarts(lines: List<String>): List<Int> {
        val starts = ArrayList<Int>(lines.size + 1)
        starts += 0
        var offset = 0
        for (line in lines) {
            offset += line.length + 1
            starts += offset
        }
        return starts
    }
}
