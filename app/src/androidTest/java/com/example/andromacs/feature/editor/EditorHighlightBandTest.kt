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
    fun aLineHeightIsKnownAfterTheFirstLayout() {
        setRouteContent(homeLike(1_543))
        emacsFocusAndHome()
        composeRule.waitForIdle()
        assertTrue(lineHeight() > 0f)
    }
}
