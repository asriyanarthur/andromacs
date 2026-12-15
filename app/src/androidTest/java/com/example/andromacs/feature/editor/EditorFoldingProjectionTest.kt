package com.example.andromacs.feature.editor

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.TextRange
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/**
 * T-388 AC-1 (S-066 FR-3/FR-14): Tab/Shift+Tab folding on the real field.
 *
 * The fixture (lines 0–5):
 * ```
 * * Alpha        parent: the fold hides lines 1–3
 * body alpha
 * ** Beta        child
 * body beta
 * * Gamma        leaf: the fold hides its body through EOF
 * body gamma
 * ```
 * Folding is a visibility change of the one buffer: the source, the dirty
 * flag and the undo history never move; the caret stays on the visible
 * headline. Before every fold composing is finished and MC is left.
 */
@RunWith(AndroidJUnit4::class)
class EditorFoldingProjectionTest : EditorRouteImeTestBase() {

    private val text = "* Alpha\nbody alpha\n** Beta\nbody beta\n* Gamma\nbody gamma\n"
    private val alphaFolded = "* Alpha\n* Gamma\nbody gamma\n"
    private val allFolded = "* Alpha\n* Gamma\n"
    private val cleanFlags = "-UUU:----F1"
    private val dirtyFlags = "*UUU:----F1"

    /** The route with the caret at the start of the headline line (M-< : the buffer start). */
    private fun caretOnHeadline() {
        setRouteContent(text)
        emacsFocusAndHome()
        assertEquals(TextRange(0, 0), editorSelection())
    }

    /** The route with the focused field and the caret at field offset 2, inside the word "Alpha". */
    private fun caretInsideHeadlineWord() {
        setRouteContent(text)
        composeRule.onNodeWithTag("editor-text").performClick()
        composeRule.waitForIdle()
        val connection = inputConnection()
        composeRule.runOnUiThread { connection.setSelection(2, 2) }
        composeRule.waitForIdle()
        assertEquals(TextRange(2, 2), editorSelection())
    }

    /** The caret on the given visible line start: M-< then C-n per line. */
    private fun caretOnLine(line: Int) {
        emacsFocusAndHome()
        repeat(line) { pressKey(AndroidKeyEvent.KEYCODE_N, AndroidKeyEvent.META_CTRL_ON) }
    }

    @Test
    fun tabOnHeadline_foldsAndUnfolds_theSourceNeverMoves() {
        caretOnHeadline()

        pressKey(AndroidKeyEvent.KEYCODE_TAB)
        waitText(alphaFolded)
        assertFlags(cleanFlags)
        composeRule.onNodeWithTag("editor-undo").assertIsNotEnabled()
        // Point on the visible headline (AC-1).
        assertEquals(TextRange(0, 0), editorSelection())

        pressKey(AndroidKeyEvent.KEYCODE_TAB)
        waitText(text)
        assertFlags(cleanFlags)
        composeRule.onNodeWithTag("editor-undo").assertIsNotEnabled()
    }

    @Test
    fun tabOnLastLeafHeadline_hidesBodyAndKeepsHeadline() {
        setRouteContent(text)
        caretOnLine(4)

        pressKey(AndroidKeyEvent.KEYCODE_TAB)

        waitText("* Alpha\nbody alpha\n** Beta\nbody beta\n* Gamma\n")
        assertFlags(cleanFlags)
        composeRule.onNodeWithTag("editor-undo").assertIsNotEnabled()

        pressKey(AndroidKeyEvent.KEYCODE_TAB)
        waitText(text)
        assertFlags(cleanFlags)
    }

    @Test
    fun tabOnPlainLine_isOrdinaryInput() {
        setRouteContent("plain text\nmore text\n")
        emacsFocusAndHome()

        pressKey(AndroidKeyEvent.KEYCODE_TAB)

        waitText("\tplain text\nmore text\n")
        assertFlags(dirtyFlags)
    }

    @Test
    fun ordinaryTabAcrossAFoldJointRevealsAndRejectsWithoutDeletingHiddenBytes() {
        val source = "* Alpha\nbody alpha\n* Beta\nplain\n"
        setRouteContent(source)
        emacsFocusAndHome()
        pressKey(AndroidKeyEvent.KEYCODE_TAB)
        waitText("* Alpha\n* Beta\nplain\n")

        // Visible [2,18) maps to canonical [2,29), crossing the hidden body.
        ime { setSelection(2, 18) }
        assertEquals(TextRange(2, 18), editorSelection())
        pressKey(AndroidKeyEvent.KEYCODE_TAB)

        // First command only reveals the fold; no hidden source is deleted.
        waitText(source)
        assertFlags(cleanFlags)
        composeRule.onNodeWithTag("editor-undo").assertIsNotEnabled()
    }

    @Test
    fun tabInOrgTable_keepsTheTableBinding() {
        val table = "| a | b |\n|---+---|\n| 1 | 2 |\n"
        setRouteContent(table)
        caretOnLine(2) // the last table row
        val before = editorSelection()

        pressKey(AndroidKeyEvent.KEYCODE_TAB)

        // An aligned table consumes the key: only the caret moves to the next cell.
        waitText(table)
        assertTrue(
            "the caret moved to the next cell: $before -> ${editorSelection()}",
            editorSelection().start != before.start,
        )
        assertFlags(cleanFlags)
    }

    @Test
    fun shiftTab_globalCycleFoldsThenUnfoldsEverything() {
        caretOnHeadline()

        pressKey(AndroidKeyEvent.KEYCODE_TAB, AndroidKeyEvent.META_SHIFT_ON)
        waitText(allFolded)
        assertFlags(cleanFlags)

        pressKey(AndroidKeyEvent.KEYCODE_TAB, AndroidKeyEvent.META_SHIFT_ON)
        waitText(text)
        assertFlags(cleanFlags)
    }

    @Test
    fun foldWhileComposing_observerInsideComposition_finishesComposingThenFolds() {
        caretInsideHeadlineWord()

        // The composition is observed by the owner while it is still open …
        ime { setComposingText("X", 1) }
        composeRule.waitForIdle()

        // … and the fold comes after it ended: the composing text is committed
        // as the ONE edit of the session, the fold is the visibility change.
        pressKey(AndroidKeyEvent.KEYCODE_TAB)
        val committed = "* XAlpha\n* Gamma\nbody gamma\n"
        waitText(committed)
        assertFlags(dirtyFlags)

        // The next live key after the fold is ONE visible edit.
        ime { commitText("Y", 1) }
        waitText("* XYAlpha\n* Gamma\nbody gamma\n")
        composeRule.onNodeWithTag("editor-undo").performClick()
        waitText(committed)
    }

    @Test
    fun foldWhileComposing_sameFrame_isIndependentOfTheObserver() {
        caretInsideHeadlineWord()

        // The composing command and the fold in one frame: whether the
        // owner's observer has seen the composition yet or not, the result is
        // the one of the observer-inside-composition case.
        composeRule.runOnUiThread { inputConnection().setComposingText("X", 1) }
        pressKey(AndroidKeyEvent.KEYCODE_TAB)

        waitText("* XAlpha\n* Gamma\nbody gamma\n")
        assertFlags(dirtyFlags)
        ime { commitText("Y", 1) }
        waitText("* XYAlpha\n* Gamma\nbody gamma\n")
    }

    @Test
    fun tabWithActiveMc_staysOrdinaryFanOutInput() {
        setRouteContent(text)
        composeRule.onNodeWithTag("editor-text").performClick()
        composeRule.waitForIdle()
        caretOnLine(1)
        enterMcOnCurrentAndNextLine()
        composeRule.onNodeWithTag("editor-mc-modeline").assertTextEquals("mc:2")

        pressKey(AndroidKeyEvent.KEYCODE_TAB)

        // Exactly the pre-binding behaviour: a tab at every cursor, MC stays.
        waitText("* Alpha\n\tbody alpha\n\t** Beta\nbody beta\n* Gamma\nbody gamma\n")
        composeRule.onNodeWithTag("editor-mc-modeline").assertTextEquals("mc:2")
    }

    @Test
    fun globalCycleWithActiveMc_leavesMcBeforeTheFold_noHiddenTargetSurvives() {
        setRouteContent(text)
        composeRule.onNodeWithTag("editor-text").performClick()
        composeRule.waitForIdle()
        caretOnLine(1) // inside the soon-hidden body
        enterMcOnCurrentAndNextLine()
        composeRule.onNodeWithTag("editor-mc-modeline").assertTextEquals("mc:2")

        pressKey(AndroidKeyEvent.KEYCODE_TAB, AndroidKeyEvent.META_SHIFT_ON)

        waitText(allFolded)
        // MC ended before the visibility changed: no cursor stays inside the hidden body.
        assertTrue(
            "mc mode must be left before folding",
            composeRule.onAllNodesWithTag("editor-mc-modeline").fetchSemanticsNodes().isEmpty(),
        )
        assertFlags(cleanFlags)
        // The next live key after the fold is ONE visible edit.
        ime { commitText("Y", 1) }
        waitTextContains("Y")
        assertEquals(1, editorText().count { it == 'Y' })
        assertFlags(dirtyFlags)
    }

    @Test
    fun foldEllipsis_touchScroll_staysWithItsHeadline() {
        verifyFoldEllipsisScroll {
            composeRule.onNodeWithTag("editor-text").performTouchInput { swipeUp() }
        }
    }

    @Test
    fun foldEllipsis_cvScroll_staysWithItsHeadline() {
        verifyFoldEllipsisScroll {
            repeat(2) { pressKey(AndroidKeyEvent.KEYCODE_V, AndroidKeyEvent.META_CTRL_ON) }
        }
    }

    /**
     * Once the first headline has scrolled out, no decoration may remain at
     * its old viewport position. The short following lines keep that area
     * blank, so this is a direct pixel oracle of the draw layer.
     */
    private fun verifyFoldEllipsisScroll(scroll: () -> Unit) {
        val tail = (1..120).joinToString(separator = "\n") { "x" } + "\n"
        setRouteContent("* Folded\nbody\n* Next\n$tail")
        emacsFocusAndHome()
        pressKey(AndroidKeyEvent.KEYCODE_TAB)
        waitText("* Folded\n* Next\n$tail")

        val layout = fieldLayout()
        val lineHeight = layout.getLineBottom(0) - layout.getLineTop(0)
        val radius = (lineHeight / 6f).coerceAtLeast(1.5f)
        val padding = with(composeRule.density) { EditorContentPadding.toPx() }
        val x = (padding + layout.getHorizontalPosition("* Folded".length, true) + radius).toInt()
        val y = (padding + (layout.getLineTop(0) + layout.getLineBottom(0)) / 2f).toInt()
        val backgroundX = (x + radius * 8).toInt()
        val before = composeRule.onNodeWithTag("editor-text").captureToImage().toPixelMap()
        val dot = before[x, y]
        val background = before[backgroundX, y]
        assertTrue(
            "the probe must start on a visible fold dot: dot=$dot background=$background",
            !sameColor(dot, background),
        )

        scroll()

        composeRule.waitUntil(5_000) { fieldGeometry().scroll > lineHeight }
        val after = composeRule.onNodeWithTag("editor-text").captureToImage().toPixelMap()
        assertTrue(
            "the dot must leave with its headline; scroll=${fieldGeometry().scroll}, " +
                "old dot=${after[x, y]}, background=$background",
            sameColor(after[x, y], background),
        )
    }

    private fun sameColor(a: Color, b: Color): Boolean =
        abs(a.red - b.red) < 0.03f && abs(a.green - b.green) < 0.03f &&
            abs(a.blue - b.blue) < 0.03f && abs(a.alpha - b.alpha) < 0.03f

    /** M-x `mc/mark-next-lines` on the caret line: cursors on it and on the next one. */
    private fun enterMcOnCurrentAndNextLine() {
        composeRule.onNodeWithTag("editor-mx-fab").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("mx-sheet").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("mx-input").performTextInput("mark-next-lines")
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("mx-item-mc/mark-next-lines", useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("mx-item-mc/mark-next-lines", useUnmergedTree = true).performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("mx-sheet").fetchSemanticsNodes().isEmpty()
        }
    }
}
