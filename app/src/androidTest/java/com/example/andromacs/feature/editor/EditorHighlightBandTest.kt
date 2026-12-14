package com.example.andromacs.feature.editor

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.logging.LogRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * T-395 (AC-11): the faces of the windowed editor follow the viewport. The
 * lines the viewport shows carry faces, the lines far from it do not, and a
 * keystroke that creates markup is painted in the layout of the new text —
 * not one debounce later.
 */
@RunWith(AndroidJUnit4::class)
class EditorHighlightBandTest : EditorScreenTestBase() {

    /** Seven lines per entry, a heading every seventh: like the owner's `home.org`. */
    private fun homeLike(entries: Int): String =
        (0 until entries).joinToString("") {
            """
            * TODO Заголовок задачи номер ${"%05d".format(it)} :work:home:
            SCHEDULED: <2026-12-${"%02d".format(it % 28 + 1)} Mon 09:00>
            :PROPERTIES:
            :ID: band-${"%08d".format(it)}
            :END:
            Какой-то текст заметки, достаточно длинный, чтобы быть похожим на реальный.
            Ещё строка с [[id:band-x][ссылкой]] и *жирным* текстом заметки.
            """.trimIndent() + "\n"
        }

    /** Styles the layout paints on the logical [line] of the field text. */
    private fun spansOnLine(line: Int): Int {
        val layout = fieldLayout()
        val start = layout.getLineStart(line)
        val end = layout.getLineEnd(line, visibleEnd = false)
        return layout.layoutInput.text.spanStyles.count { it.start < end && start < it.end }
    }

    /** Logical line of the field text that starts with [prefix], or `-1`. */
    private fun lineStartingWith(prefix: String): Int {
        val layout = fieldLayout()
        val text = layout.layoutInput.text.text
        val offset = text.indexOf(prefix)
        if (offset < 0) return -1
        val line = layout.getLineForOffset(offset)
        return if (layout.getLineStart(line) == offset) line else -1
    }

    private fun lineHeight(): Float = fieldGeometry().let { it.lineBottom - it.lineTop }.toFloat()

    private fun scrollByPx(dy: Float): Boolean {
        var result = false
        composeRule.onNodeWithTag("editor-text").performSemanticsAction(SemanticsActions.ScrollBy) { action ->
            result = action(0f, dy)
        }
        return result
    }

    private fun scrollTop(): Float =
        composeRule.onNodeWithTag("editor-text").fetchSemanticsNode()
            .config[SemanticsProperties.VerticalScrollAxisRange].value()

    private fun viewportHeight(): Float =
        composeRule.onNodeWithTag("editor-text").fetchSemanticsNode().boundsInRoot.height

    /** Logical line of the field text under the top of the viewport. */
    private fun topLogicalLine(): Int {
        val layout = fieldLayout()
        val scroll = scrollTop()
        var visual = 0
        while (visual < layout.lineCount - 1 && layout.getLineBottom(visual) <= scroll) visual++
        val offset = layout.getLineStart(visual)
        val text = layout.layoutInput.text.text
        var lines = 0
        for (index in 0 until offset) {
            if (text[index] == '\n') lines++
        }
        return lines
    }

    /**
     * Headings of the viewport: how many start a visual line of it, and how
     * many of those carry no span.
     */
    private class VisibleHeadings(val count: Int, val plain: Int)

    private fun visibleHeadings(): VisibleHeadings {
        val layout = fieldLayout()
        val text = layout.layoutInput.text.text
        val scroll = scrollTop()
        val bottom = scroll + viewportHeight()
        var count = 0
        var plain = 0
        for (line in 0 until layout.lineCount) {
            if (layout.getLineBottom(line) <= scroll) continue
            if (layout.getLineTop(line) >= bottom) break
            val start = layout.getLineStart(line)
            val heading = text.startsWith("* TODO", start) && (start == 0 || text[start - 1] == '\n')
            if (heading) {
                count++
                if (spansOnLine(line) == 0) plain++
            }
        }
        return VisibleHeadings(count, plain)
    }

    private fun noScannerError() {
        assertTrue(
            "a scan of the band failed",
            AppLog.log.recentRecords().none { it.name == HighlightDiagnostics.SCANNER_ERROR },
        )
    }

    /**
     * Scrolls the viewport down line by line until the field is laid out
     * again, and returns how many lines of the text the top of the viewport
     * travelled by then (`-1` when it did not happen within [limit] lines).
     * On every step the headings of the viewport are painted.
     */
    private fun scrollUntilRelayout(limit: Int): Int {
        val before = fieldLayout()
        val start = topLogicalLine()
        var top = start
        while (top - start < limit) {
            assertTrue(scrollByPx(lineHeight()))
            composeRule.waitForIdle()
            val headings = visibleHeadings()
            assertEquals("${headings.plain} headings of the viewport are plain at line $top", 0, headings.plain)
            assertTrue("no heading to look at: the check is empty", headings.count > 0)
            noScannerError()
            top = topLogicalLine()
            if (fieldLayout() !== before) {
                assertNotSame("laid out again", before, fieldLayout())
                return top - start
            }
            assertSame("a scroll of one line keeps the layout of the field", before, fieldLayout())
        }
        return -1
    }

    @Test
    fun facesFollowTheViewport() {
        setRouteContent(homeLike(1_543))
        emacsFocusAndHome()
        composeRule.waitForIdle()

        // The top of the window: the first heading is on screen and painted.
        val first = lineStartingWith("* TODO Заголовок задачи номер 00000")
        composeRule.waitUntil(15_000) { spansOnLine(first) > 0 }
        assertEquals(0, first)

        // A heading 150 lines down is in the window text, far below the viewport: plain.
        // Lines of the layout are visual ones: a wrapped heading is two.
        val far = lineStartingWith("* TODO Заголовок задачи номер 00021")
        assertTrue("line $far is below the band", far - first > EditorHighlightBand.MARGIN_LINES + 45)
        assertEquals("a line far below the viewport gets no faces", 0, spansOnLine(far))

        // The viewport goes down to it: it is painted, the top of the window is not anymore.
        val target = fieldLayout().getLineTop(far) - scrollTop()
        assertTrue(scrollByPx(target))
        composeRule.waitForIdle()
        composeRule.waitUntil(15_000) { spansOnLine(far) > 0 }
        composeRule.waitForIdle()
        if (lineStartingWith("* TODO Заголовок задачи номер 00000") == first) {
            assertEquals("the top of the window, far above the viewport, is plain again", 0, spansOnLine(first))
        }

        // And back up.
        assertTrue(scrollByPx(-scrollTop()))
        composeRule.waitUntil(15_000) { spansOnLine(first) > 0 }
        composeRule.waitForIdle()
        if (lineStartingWith("* TODO Заголовок задачи номер 00021") == far) {
            assertEquals("far below the viewport again: plain", 0, spansOnLine(far))
        }
    }

    @Test
    fun typedMarkupIsPaintedInTheLayoutOfTheNewText() {
        setRouteContent(homeLike(1_543))
        emacsFocusAndHome()
        val heading = lineStartingWith("* TODO Заголовок задачи номер 00000")
        composeRule.waitUntil(15_000) { spansOnLine(heading) > 0 }

        // Enter opens a line above the first one (Emacs `open-line` at the start
        // of a line: the newline goes in, the caret stays before the text): the
        // first heading now starts at offset 1, its star is the span 1 until 2.
        composeRule.onNodeWithTag("editor-text").performTextInput("\n")
        val before = fieldLayout()
        assertTrue("text is '${before.layoutInput.text.text.take(30)}'", before.layoutInput.text.text.startsWith("\n* TODO"))
        assertEquals("the star of the heading", 1, before.layoutInput.text.spanStyles.count { it.start == 1 && it.end == 2 })

        // One more star: a heading of the second level. `performTextInput` returns
        // with the field idle — the layout is the one of the new text, and it
        // already carries the faces of that text: two stars, one span, 1 until 3.
        composeRule.onNodeWithTag("editor-text").performTextInput("*")
        val after = fieldLayout()
        assertEquals(before.layoutInput.text.length + 1, after.layoutInput.text.length)
        assertTrue(after.layoutInput.text.text.startsWith("\n** TODO"))
        assertEquals("the two stars in the layout of the new text", 1, after.layoutInput.text.spanStyles.count { it.start == 1 && it.end == 3 })
        assertEquals("no span of the previous text is left", 0, after.layoutInput.text.spanStyles.count { it.start == 1 && it.end == 2 })
        assertTrue("the faces of the rest of the heading moved with the text", after.layoutInput.text.spanStyles.count { it.start == 3 } >= before.layoutInput.text.spanStyles.count { it.start == 2 })

        // The journal times the band scan: lines of the band, no debounce.
        val records = AppLog.log.recentRecords().filter { it.name == HighlightDiagnostics.PERF_HIGHLIGHT }
        assertTrue("at least the first scan is recorded", records.isNotEmpty())
        val record = records.first() as LogRecord.Timing
        assertTrue(record.attributes.getValue(HighlightDiagnostics.ATTR_LINES).toInt() <= 45 + 2 * EditorHighlightBand.MARGIN_LINES + 10)
        assertTrue(record.attributes.getValue(HighlightDiagnostics.ATTR_SPANS).toInt() > 0)
        assertEquals(null, record.attributes["debounce_ms"])
    }

    @Test
    fun aScrollOfALineDoesNotLayTheFieldOutAgain() {
        setRouteContent(homeLike(1_543))
        emacsFocusAndHome()
        composeRule.waitForIdle()
        composeRule.waitUntil(15_000) { spansOnLine(0) > 0 }

        // Review of circle 2, M-1: a scroll of one line used to replace the band —
        // a new transformation and a new layout of the whole window on every
        // frame of a fling. Now the band is rebuilt once the viewport has
        // travelled MARGIN - KEEP + 1 lines.
        val step = EditorHighlightBand.MARGIN_LINES - EditorHighlightBand.KEEP_LINES + 1
        // The first band was built while the soft keyboard was still opening (a
        // taller viewport): it may last longer, never shorter.
        val first = scrollUntilRelayout(limit = 3 * EditorHighlightBand.MARGIN_LINES)
        assertTrue("laid out again after only $first lines", first >= step - 6)

        // From there exactly the step, and the faces never left the viewport.
        val second = scrollUntilRelayout(limit = 3 * EditorHighlightBand.MARGIN_LINES)
        assertTrue("laid out again after $second lines", second in (step - 6)..(step + 4))
    }

    @Test
    fun theBandSurvivesAShiftOfTheWindow() {
        // Review of circle 2, m-5: the lines the layout names belong to one
        // window; after a shift (S-029/T-162) the band is first estimated and
        // then read from the layout of the new window.
        setRouteContent(homeLike(1_543))
        emacsFocusAndHome()
        composeRule.waitForIdle()
        composeRule.waitUntil(15_000) { spansOnLine(0) > 0 }
        assertTrue(scrollByPx(-scrollTop()))

        var shifts = 0
        var text = fieldGeometry().text
        var steps = 0
        while (shifts < 3 && steps < 300) {
            assertTrue(scrollByPx(1_500f))
            composeRule.waitForIdle()
            val shifted = fieldGeometry().text != text
            if (shifted) shifts++
            text = fieldGeometry().text
            // At rest after every step the headings of the viewport are painted,
            // whether the window shifted or not.
            val headings = visibleHeadings()
            assertEquals("after step $steps: ${headings.plain} headings are plain", 0, headings.plain)
            assertTrue(headings.count > 0)
            noScannerError()
            steps++
        }
        assertTrue("the window shifted $shifts times in $steps steps", shifts >= 3)
    }

    @Test
    fun aLineHeightIsKnownAfterTheFirstLayout() {
        setRouteContent(homeLike(1_543))
        emacsFocusAndHome()
        composeRule.waitForIdle()
        assertTrue(lineHeight() > 0f)
    }
}
