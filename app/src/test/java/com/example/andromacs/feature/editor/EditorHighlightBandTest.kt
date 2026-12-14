package com.example.andromacs.feature.editor

import com.example.andromacs.core.logging.EventLog
import com.example.andromacs.core.logging.LogRecord
import com.example.andromacs.core.parser.OrgFace
import com.example.andromacs.core.parser.OrgFaceScanner
import com.example.andromacs.core.parser.TodoKeywordSet
import androidx.compose.runtime.mutableStateOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * T-395 (AC-9, AC-6): the band of styled lines — what the viewport shows,
 * carried through an edit, with a margin, with hysteresis — and the scanner
 * that paints only that band of the text the field holds.
 */
class EditorHighlightBandTest {

    private val margin = EditorHighlightBand.MARGIN_LINES

    private val keep = EditorHighlightBand.KEEP_LINES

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

    /** The band the [state] uses once the viewport [visible] of a text is known. */
    private fun HighlightBandState.bandFor(visible: IntRange, lineCount: Int = 400): IntRange =
        bandFor(EditorHighlightBand.Viewport(visible, lineCount))

    @Test
    fun `a new band is the viewport plus the margin, clipped at the first line of the text`() {
        assertEquals(60, margin)
        val state = HighlightBandState()
        assertEquals(0..60, state.bandFor(0..0))
        assertEquals(40..160, state.bandFor(100..100))
        // At the end of the text the band runs past its last line: the lines
        // typed there find room in it.
        assertEquals(339..459, state.bandFor(399..399))
        assertEquals(0..67, state.bandFor(3..7, lineCount = 10))
        // No viewport, no text: no band.
        assertEquals(IntRange.EMPTY, state.bandFor(IntRange.EMPTY))
        assertEquals(IntRange.EMPTY, state.bandFor(3..7, lineCount = 0))
        // An empty band is never kept.
        assertEquals(0..60, state.bandFor(0..0, lineCount = 4))
    }

    @Test
    fun `a keystroke inside the band does not rebuild it, the viewport leaving it does`() {
        val state = HighlightBandState()
        val first = state.bandFor(100..144)
        assertEquals(40..204, first)
        // The estimate of the frame before the layout (a line wider), then the exact viewport.
        assertSame(first, state.bandFor(100..145))
        assertSame(first, state.bandFor(100..144))
        // Enter at the bottom of the viewport scrolls it by a line: still inside.
        assertSame(first, state.bandFor(101..145))
        // A jump out of the band: rebuilt around the new viewport.
        val jumped = state.bandFor(390..399)
        assertEquals(330..459, jumped)
        assertSame(jumped, state.bandFor(391..399))
    }

    @Test
    fun `a one-line scroll keeps the band`() {
        // Review of circle 2, M-1: the band used to be the viewport plus its
        // margin, so every line of a scroll moved it — a new transformation
        // and a new layout of the window on every frame of a fling.
        val state = HighlightBandState()
        val before = state.bandFor(100..144)
        val after = state.bandFor(101..145)
        assertSame(before, after)
    }

    @Test
    fun `scrolling rebuilds the band every MARGIN - KEEP lines, never wider than the guard`() {
        assertEquals(15, keep)
        val state = HighlightBandState()
        state.bandFor(100..144)
        var previous = state.band!!
        val rebuiltAt = ArrayList<Int>()
        for (top in 101..300) {
            val band = state.bandFor(top..(top + 44))
            if (band != previous) rebuiltAt += top
            // Always the whole viewport, with KEEP lines to spare ahead of it.
            assertTrue("top $top outside $band", band.first <= top && top + 44 <= band.last)
            assertTrue("top $top comes too close to the end of $band", band.last - (top + 44) >= keep)
            // The guard of AC-6: never further than the margin twice over on either side.
            assertTrue("top $top: $band reaches too far up", band.first >= top - 2 * margin)
            assertTrue("top $top: $band reaches too far down", band.last <= top + 44 + 2 * margin)
            previous = band
        }
        // 200 lines down the text: four rebuilds, one per MARGIN - KEEP + 1 lines.
        assertEquals(listOf(146, 192, 238, 284), rebuiltAt)

        // And back up, from the band that ends the walk: the other edge, the same step.
        val upwards = ArrayList<Int>()
        for (top in 299 downTo 101) {
            val band = state.bandFor(top..(top + 44))
            if (band != previous) upwards += top
            assertTrue("top $top outside $band", band.first <= top && top + 44 <= band.last)
            assertTrue("top $top: $band reaches too far up", band.first >= top - 2 * margin)
            assertTrue("top $top: $band reaches too far down", band.last <= top + 44 + 2 * margin)
            previous = band
        }
        assertEquals(listOf(238, 192, 146), upwards)
    }

    @Test
    fun `at the first line of the text no room is asked for above the viewport`() {
        val state = HighlightBandState()
        val top = state.bandFor(0..44)
        assertEquals(0..104, top)
        // Scrolling inside the top margin, and a text that grows below the viewport.
        assertSame(top, state.bandFor(3..47))
        assertSame(top, state.bandFor(0..44, lineCount = 401))
        // Once the viewport comes too close to the end of the band, it follows.
        assertEquals(0..163, state.bandFor(59..103))
        assertEquals(60..224, state.bandFor(120..164))
    }

    @Test
    fun `typing at the very end of the text does not rebuild the band on every Enter`() {
        val state = HighlightBandState()
        val band = state.bandFor(355..399)
        assertEquals(295..459, band)
        // Sixty Enters at the end of the text: the viewport follows the caret, a line at a time.
        for (line in 1..60) {
            assertSame("Enter $line", band, state.bandFor((354 + line)..(399 + line), lineCount = 400 + line))
        }
        // The band is used up: rebuilt around the viewport.
        assertEquals(355..519, state.bandFor(415..459, lineCount = 461))
    }

    @Test
    fun `a multi-line edit inside the viewport leaves no oversized band once the layout arrives`() {
        // Review of circle 2, m-4: the band used to hold the generous estimate
        // of the paste — 264 lines — until the viewport left it.
        val state = HighlightBandState()
        state.bandFor(100..144)
        // A hundred lines pasted inside the viewport: the frame before the layout takes them all for visible.
        assertEquals(40..303, state.bandFor(100..243, lineCount = 500))
        // The layout of the new text: the viewport still shows its 45 lines.
        val rest = state.bandFor(100..144, lineCount = 500)
        assertEquals(40..204, rest)
        assertTrue(rest.last - rest.first + 1 <= 45 + 2 * margin)
        assertSame(rest, state.bandFor(100..144, lineCount = 500))
        // A single Enter inside the viewport is absorbed: no second layout.
        val state2 = HighlightBandState()
        val band = state2.bandFor(100..144)
        assertSame(band, state2.bandFor(100..145, lineCount = 401))
        assertSame(band, state2.bandFor(100..144, lineCount = 401))
    }

    @Test
    fun `a band built before the first layout is replaced by the exact one once`() {
        val state = HighlightBandState()
        // No layout and no line height yet: the viewport is taken for 45 lines.
        assertEquals(0..105, state.bandFor(EditorHighlightBand.Viewport(0..45, 400, assumed = true)))
        // The line height is known: the estimate of twenty rows replaces the guess,
        // and a smaller exact viewport does not rebuild it again.
        val estimated = state.bandFor(EditorHighlightBand.Viewport(0..19, 400))
        assertEquals(0..79, estimated)
        assertSame(estimated, state.bandFor(0..12))
        // A guessed viewport never replaces a band that was built on a real one.
        assertSame(estimated, state.bandFor(EditorHighlightBand.Viewport(0..45, 400, assumed = true)))

        // Straight from the guess to the exact viewport.
        val direct = HighlightBandState()
        direct.bandFor(EditorHighlightBand.Viewport(0..45, 400, assumed = true))
        assertEquals(0..72, direct.bandFor(0..12))
    }

    @Test
    fun `nothing is computed while the highlight is off`() {
        // Review of circle 2, m-1: the switch of the A/B changes the faces and nothing else.
        var asked = 0
        val state = HighlightBandState()
        val enabled = mutableStateOf(false)
        val viewport = {
            asked++
            EditorHighlightBand.Viewport(10..14, 400)
        }
        assertEquals(IntRange.EMPTY, EditorHighlightBand.bandFor(state, enabled, viewport))
        assertEquals(IntRange.EMPTY, EditorHighlightBand.bandFor(state, enabled, viewport))
        assertEquals("the viewport is not even asked for", 0, asked)
        // The same switch, turned on: the band appears; off again: it is gone, and stays so.
        enabled.value = true
        assertEquals(0..74, EditorHighlightBand.bandFor(state, enabled, viewport))
        assertEquals(1, asked)
        enabled.value = false
        assertEquals(IntRange.EMPTY, EditorHighlightBand.bandFor(state, enabled, viewport))
        assertEquals(1, asked)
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
        // A range that ends on a line break names the line the break ends.
        assertEquals(0..0, EditorHighlightBand.logicalLines(text, 0, 3))
        assertEquals(1..1, EditorHighlightBand.logicalLines(text, 3, 8))
        assertEquals(0..0, EditorHighlightBand.logicalLines(text, 2, 3))
    }

    @Test
    fun `the count of the lines is the line breaks plus one`() {
        assertEquals(3, EditorHighlightBand.lineCount("ab\ncdef\nghi"))
        // The empty line after a final line break is a line.
        assertEquals(4, EditorHighlightBand.lineCount("a\nb\nc\n"))
        assertEquals(1, EditorHighlightBand.lineCount(""))
        assertEquals(1, EditorHighlightBand.lineCount("abc"))
    }

    // --- what the viewport shows ---------------------------------------------

    /** [EditorHighlightBand.shown] with the layout speaking for the window the field shows. */
    private fun shown(text: CharSequence, scrollPx: Int, viewportPx: Int, layout: EditorHighlightBand.FieldLayout?): EditorHighlightBand.Viewport =
        EditorHighlightBand.shown(text, scrollPx, viewportPx, 20f, layout, layoutOrigin = 7, windowOrigin = 7, lineCount = EditorHighlightBand.lineCount(text))

    /** A layout of four visual lines for "ab\ncdef\nghi", `cdef` wrapped into two. */
    private val wrapped = object : EditorHighlightBand.FieldLayout {
        override val lineCount = 4
        override val text: CharSequence = "ab\ncdef\nghi"
        override fun lineTop(line: Int) = line * 20f
        override fun lineBottom(line: Int) = (line + 1) * 20f
        override fun lineStart(line: Int) = listOf(0, 3, 5, 8)[line]
        override fun lineEnd(line: Int) = listOf(3, 5, 7, 11)[line]
    }

    @Test
    fun `with the layout of the current text the viewport is read exactly`() {
        // Two visual lines ("ab", "cd"): the lines of the text 0 and 1.
        assertEquals(EditorHighlightBand.Viewport(0..1, 3), shown(wrapped.text, 0, 40, wrapped))
        // The second visual line of the wrapped line: the line of the text 1.
        assertEquals(EditorHighlightBand.Viewport(1..1, 3), shown(wrapped.text, 20, 20, wrapped))
        // A viewport past the end of the text shows its last line.
        assertEquals(EditorHighlightBand.Viewport(2..2, 3), shown(wrapped.text, 100, 20, wrapped))
    }

    @Test
    fun `with a layout of an older text the lines are moved by the edit`() {
        // Review of circle 2, m-5: this branch used to live in the screen, untested.
        val old = wrapped.text.toString()
        // A character typed in the visible line.
        assertEquals(EditorHighlightBand.Viewport(1..1, 3), shown("ab\nXcdef\nghi", 20, 20, wrapped))
        // Enter above the viewport: the visible line of the text is one further down.
        assertEquals(EditorHighlightBand.Viewport(2..2, 4), shown("\n$old", 20, 20, wrapped))
        // A line appended at the end of the text, on the last visible line: it counts
        // as visible; the count follows the text.
        assertEquals(EditorHighlightBand.Viewport(2..3, 4), shown("$old\njkl", 60, 20, wrapped))
        // A text of the same length is taken as the same lines.
        assertEquals(EditorHighlightBand.Viewport(1..1, 3), shown("ab\nxdef\nghi", 20, 20, wrapped))
    }

    @Test
    fun `a layout that speaks for another window is not trusted`() {
        // The frame of a shift (S-029/T-162): the field already holds the text of the
        // new window, the layout still names the lines of the old one.
        val shifted = EditorHighlightBand.shown(wrapped.text, 20, 20, 20f, wrapped, layoutOrigin = 3, windowOrigin = 7, lineCount = 3)
        // The estimate of the scroll: one row of twenty pixels, and one more.
        assertEquals(EditorHighlightBand.Viewport(1..2, 3), shifted)
        assertEquals(EditorHighlightBand.Viewport(1..1, 3), EditorHighlightBand.shown(wrapped.text, 20, 20, 20f, wrapped, layoutOrigin = 7, windowOrigin = 7, lineCount = 3))
    }

    @Test
    fun `with no layout the viewport follows from the scroll and the line height`() {
        val text = (0 until 100).joinToString("\n")
        assertEquals(EditorHighlightBand.Viewport(2..4, 100), shown(text, 50, 45, null))
        assertEquals(EditorHighlightBand.Viewport(0..45, 100, assumed = true), EditorHighlightBand.shown(text, 50, 45, 0f, layout = null, layoutOrigin = 0, windowOrigin = 0, lineCount = 100))
        // Past the end of the text: the lines may not exist, the count is the text's.
        assertEquals(EditorHighlightBand.Viewport(100..105, 100), shown(text, 2_000, 100, null))
        assertEquals(EditorHighlightBand.Viewport(0..45, 1, assumed = true), EditorHighlightBand.shown("", 0, 100, 0f, layout = null, layoutOrigin = 0, windowOrigin = 0, lineCount = 1))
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
            assertEquals("band $band", blockFiltered(text.lines(), band, keywords), BandFaceScanner(band, keywords).spans(text))
        }
        assertTrue(BandFaceScanner(IntRange.EMPTY, keywords).spans(text).isEmpty())
    }

    /** An entry of nine lines, every class of a line that cuts a part of it off (planning, bullet, drawer). */
    private fun entry(index: Int): List<String> = listOf(
        "* TODO Задача %04d :tag: [[id:x][ссылка]]".format(index),
        "SCHEDULED: <2026-12-01 Mon 09:00>",
        ":PROPERTIES:",
        ":ID: band-%04d".format(index),
        ":END:",
        "- пункт списка с *жирным* и /курсивом/",
        "1) нумерованный пункт =verbatim= и ~код~",
        "Строка текста со ссылкой https://a.co/x и <2026-12-02 Tue>, за которой идёт ещё текст — " +
            "до длины, на которой копия каждой строки над полосой видна по числу чтений буфера.",
        "",
    )

    @Test
    fun `the scanner reads the field text as it is, without strings`() {
        // The field buffer gives a `CharSequence`, not a string (review m-3: no
        // copy of the window): the lines above the band are views of it, and
        // the buffer is never asked for a copy of a part of itself.
        val lines = (0 until 15).flatMap(::entry) + "the end"
        val text = lines.joinToString("\n")
        val buffer = object : CharSequence {
            private val chars = text.toCharArray()
            override val length: Int get() = chars.size
            override fun get(index: Int): Char = chars[index]
            override fun subSequence(startIndex: Int, endIndex: Int): CharSequence = throw UnsupportedOperationException("a copy")
        }
        val keywords = TodoKeywordSet.DEFAULT
        // Inside the band every class of a line is cut and scanned: the parts cut off
        // go through the view of the line (`subSequence`), and the result is the
        // block scan's.
        for (band in listOf(0..2, 5..61, 8..30, 100..120, 119..200, 6..14, 13..27)) {
            assertEquals("band $band", blockFiltered(lines, band, keywords), BandFaceScanner(band, keywords).spans(buffer))
        }
        assertTrue(blockFiltered(lines, 6..14, keywords).let { spans -> spans.any { it.face == OrgFace.BOLD } && spans.any { it.face == OrgFace.LINK } && spans.any { it.face == OrgFace.TIMESTAMP } })
    }

    @Test
    fun `the lines above the band are looked at, not read`() {
        // Review round 2, n-2: the counter of copied characters was always zero
        // (a view reads the buffer character by character). What is guarded is
        // how much of a line above the band is read at all: a few characters
        // for its state — never the whole line, as a copy or a scan would.
        val lines = (0 until 15).flatMap(::entry) + "the end"
        val text = lines.joinToString("\n")
        var reads = 0
        val buffer = object : CharSequence {
            private val chars = text.toCharArray()
            override val length: Int get() = chars.size
            override fun get(index: Int): Char {
                reads++
                return chars[index]
            }

            override fun subSequence(startIndex: Int, endIndex: Int): CharSequence = throw UnsupportedOperationException("a copy")
        }
        val keywords = TodoKeywordSet.DEFAULT
        val band = (lines.size - 2)..(lines.size + 40)
        assertEquals(blockFiltered(lines, band, keywords), BandFaceScanner(band, keywords).spans(buffer))
        val above = band.first
        val bandStart = lines.take(above).sumOf { it.length + 1 }
        // Cutting the text into lines reads every character once (3,800 reads here);
        // the state of a line above costs about a dozen characters (some 1,700 for
        // 134 lines): 1.4 reads per character above the band. A copy of every line
        // above reads them all once more and spares the state pass the buffer:
        // twice per character. A scan inside them: several times more.
        assertTrue("$reads reads for $bandStart characters above the band ($above lines)", reads <= bandStart * 165 / 100)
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

    private fun seconds(count: Long): Long = count * 1_000_000_000L

    private fun errorsIn(log: EventLog): List<String?> =
        log.recentRecords().filter { it.name == HighlightDiagnostics.SCANNER_ERROR }.map { it.attributes[HighlightDiagnostics.ATTR_ERROR] }

    @Test
    fun `a failing scan paints nothing and is journalled once per window`() {
        var now = 0L
        val log = EventLog(clock = { 1_000L })
        val diagnostics = HighlightDiagnostics(log, every = 20, errorWindowNanos = seconds(5), now = { now })

        assertTrue(diagnostics.scan(10) { throw IllegalStateException("boom") }.isEmpty())
        now = seconds(1)
        assertTrue(diagnostics.scan(10) { throw IllegalStateException("boom") }.isEmpty())
        now = seconds(5)
        assertTrue(diagnostics.scan(10) { error("late") }.isEmpty())

        assertEquals(listOf("boom", "late"), errorsIn(log))
    }

    @Test
    fun `a wall clock that jumps back does not silence the errors`() {
        // Review of circle 2, m-2: the window used to be measured on the wall clock.
        var nanos = seconds(10)
        var wall = 10_000L
        val log = EventLog(clock = { wall })
        val diagnostics = HighlightDiagnostics(log, every = 20, errorWindowNanos = seconds(5), now = { nanos })
        assertTrue(diagnostics.scan(10) { error("first") }.isEmpty())
        // Five seconds later by the monotonic clock; the wall clock went back.
        nanos = seconds(15)
        wall = 4_000L
        assertTrue(diagnostics.scan(10) { error("second") }.isEmpty())
        assertEquals(listOf("first", "second"), errorsIn(log))
    }

    /** `scanBlock` with the spans of the lines outside [band] removed. */
    private fun blockFiltered(lines: List<String>, band: IntRange, keywords: TodoKeywordSet): List<com.example.andromacs.core.parser.OrgFaceSpan> {
        val starts = lineStarts(lines)
        val first = starts[band.first.coerceIn(0, lines.size)]
        val end = starts[(band.last + 1).coerceIn(0, lines.size)]
        return OrgFaceScanner.scanBlock(lines, keywords).filter { it.start >= first && it.end <= end }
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
