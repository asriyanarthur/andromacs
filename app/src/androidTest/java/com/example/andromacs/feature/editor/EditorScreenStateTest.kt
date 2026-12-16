package com.example.andromacs.feature.editor

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.material3.MaterialTheme
import kotlin.math.abs
import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.ScrollAxisRange
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.andromacs.R
import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.editor.EditorWindow
import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.save.ConflictResolution
import com.example.andromacs.core.io.save.SaveConflict
import com.example.andromacs.core.io.save.SaveErrorCode
import com.example.andromacs.feature.mx.MxCommands
import com.example.andromacs.ui.theme.AndromacsTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Состояния экрана редактора, диалоги, баннеры сужения, строка статуса,
 * окно поля (windowed), ошибка загрузки; режимы отображения поля —
 * курсор-блок (S-047 FR-5) и truncate-lines (S-048).
 *
 * Выделен из монолитного `EditorScreenTest` (T-337, 2026-12-08): тела
 * тестов перенесены дословно.
 */
@RunWith(AndroidJUnit4::class)
class EditorScreenStateTest : EditorScreenTestBase() {
    @Test
    fun loaded_showsFileNameTextFieldAndDisabledSave() {
        composeRule.setContent {
            AndromacsTheme {
                EditorScreen(
                    relativePath = "todo.org",
                    state = EditorState.Loaded(buffer),
                )
            }
        }

        composeRule.onNodeWithTag("editor-status-text")
            .assertTextContains("todo.org (Org)", substring = true)
        composeRule.onNodeWithTag("editor-text").assertIsDisplayed()
        composeRule.onNodeWithTag("editor-save").assertIsNotEnabled()
    }

    @Test
    fun dirty_showsUnsavedMarker() {
        val dirty = buffer.withEditableText("* TODO Task\nChanged\n")
        composeRule.setContent {
            AndromacsTheme {
                EditorScreen(
                    relativePath = "todo.org",
                    state = EditorState.Loaded(dirty),
                )
            }
        }

        composeRule.onNodeWithTag("editor-status-flags", useUnmergedTree = true)
            .assertTextEquals("*UUU:----F1")
    }

    @Test
    fun dirty_enablesSaveButton() {
        composeRule.setContent {
            AndromacsTheme {
                EditorScreen(
                    relativePath = "todo.org",
                    state = EditorState.Loaded(buffer.withEditableText("changed\n")),
                )
            }
        }

        composeRule.onNodeWithTag("editor-save").assertIsEnabled()
    }

    @Test
    fun saveError_showsBanner() {
        composeRule.setContent {
            AndromacsTheme {
                EditorScreen(
                    relativePath = "todo.org",
                    state = EditorState.Loaded(buffer.withEditableText("changed\n")),
                    saveState = EditorSaveState.Error(SaveErrorCode.PROVIDER_ERROR),
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.editor_save_provider_error))
            .assertIsDisplayed()
    }

    @Test
    fun undoRedo_buttonsReflectAvailability() {
        var undone = 0
        var redone = 0
        composeRule.setContent {
            AndromacsTheme {
                EditorScreen(
                    relativePath = "todo.org",
                    state = EditorState.Loaded(buffer),
                    canUndo = true,
                    canRedo = false,
                    onUndo = { undone++ },
                    onRedo = { redone++ },
                )
            }
        }

        composeRule.onNodeWithTag("editor-undo").assertIsEnabled().performClick()
        composeRule.onNodeWithTag("editor-redo").assertIsNotEnabled()
        composeRule.runOnIdle { assertEquals(1, undone) }
        assertEquals(0, redone)
    }

    @Test
    fun conflictDialog_offersThreeActions() {
        val conflict = SaveConflict(
            relativePath = "todo.org",
            manifestFingerprint = FileFingerprint.of("old\n".toByteArray()),
            externalFingerprint = FileFingerprint.of("external\n".toByteArray()),
        )
        var selected: ConflictResolution? = null
        composeRule.setContent {
            AndromacsTheme {
                EditorScreen(
                    relativePath = "todo.org",
                    state = EditorState.Loaded(buffer.withEditableText("changed\n")),
                    saveState = EditorSaveState.Conflict(conflict),
                    onResolveConflict = { resolution -> selected = resolution },
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.editor_conflict_title))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.editor_conflict_use_mine))
            .performClick()
        composeRule.runOnIdle { assertEquals(ConflictResolution.USE_MINE, selected) }
    }

    @Test
    fun discardDialog_offersStayAndDiscard() {
        var stayed = false
        var discarded = false
        composeRule.setContent {
            AndromacsTheme {
                EditorScreen(
                    relativePath = "todo.org",
                    state = EditorState.Loaded(buffer.withEditableText("changed")),
                    confirmDiscard = true,
                    onStay = { stayed = true },
                    onDiscard = { discarded = true },
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.editor_discard_title))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.editor_stay)).performClick()
        composeRule.runOnIdle { assertTrue(stayed) }

        composeRule.onNodeWithText(context.getString(R.string.editor_discard_confirm)).performClick()
        composeRule.runOnIdle { assertTrue(discarded) }
    }

    /**
     * T-373 (мутация m4): ключ remember среза ОБЯЗАН включать endOffset —
     * смена маркера при ТОМ ЖЕ буфере/окне (синтетический сценарий: все
     * продуктовые пути меняют буфер вместе с маркером) пере-клипает поле.
     */
    @Test
    fun partialEndOffset_changeWithSameBuffer_reclipsSlice() {
        val merged = EditorBuffer.fromText("* TODO Task A\nbody A\nbody A* TODO Task B\n")
        var endOffset by mutableStateOf<Int?>(27)
        composeRule.setContent {
            AndromacsTheme {
                EditorScreen(
                    relativePath = "todo.org",
                    state = EditorState.Loaded(merged),
                    narrowing = EditorNarrowingState(
                        window = EditorWindow(0, 3),
                        title = "Task A",
                        endOffset = endOffset,
                    ),
                )
            }
        }
        assertEquals("* TODO Task A\nbody A\nbody A", fieldGeometry().text)
        // Маркер отступил (backspace) — буфер и окно те же.
        endOffset = 26
        composeRule.waitForIdle()
        assertEquals("* TODO Task A\nbody A\nbody ", fieldGeometry().text)
    }

    @Test
    fun narrowed_showsTheSegmentInTheStatusLine_andTapWidens() {
        var shownAll = false
        composeRule.setContent {
            AndromacsTheme {
                EditorScreen(
                    relativePath = "todo.org",
                    state = EditorState.Loaded(buffer),
                    narrowing = EditorNarrowingState(
                        window = EditorWindow(startLine = 0, endExclusive = 1),
                        title = "Task",
                    ),
                    onShowWholeFile = { shownAll = true },
                )
            }
        }

        composeRule.onNodeWithTag("editor-narrow-banner", useUnmergedTree = true)
            .assertTextEquals(context.getString(R.string.editor_narrow_banner, "Task"))
        // Кнопка верхнего баннера ушла: тап по строке статуса показывает файл.
        composeRule.onNodeWithTag("editor-status").performClick()
        composeRule.runOnIdle { assertTrue(shownAll) }
    }

    @Test
    fun notNarrowed_hasNoBannerAndNoWidenAction() {
        var widened = false
        composeRule.setContent {
            AndromacsTheme {
                EditorScreen(
                    relativePath = "todo.org",
                    state = EditorState.Loaded(buffer),
                    onShowWholeFile = { widened = true },
                )
            }
        }

        composeRule.onNodeWithTag("editor-status-text")
            .assertTextContains("todo.org (Org)", substring = true)
        // D-4 ревью: тест должен проверять ОТСУТСТВИЕ баннера и действия, а не
        // повторять loaded-проверку строки статуса.
        composeRule.onAllNodesWithTag("editor-narrow-banner", useUnmergedTree = true)
            .assertCountEquals(0)
        composeRule.onNodeWithTag("editor-status").performClick()
        composeRule.runOnIdle { assertFalse(widened) }
    }

    @Test
    fun focusLost_showsExplanationAndTapClearsIt() {
        // D-2/D-4 ревью: «фокус потерян» — единственное состояние, где window
        // уже null, но тап по строке обязан снимать объяснение и сужение.
        var shownAll = false
        composeRule.setContent {
            AndromacsTheme {
                EditorScreen(
                    relativePath = "todo.org",
                    state = EditorState.Loaded(buffer),
                    narrowing = EditorNarrowingState(title = "Task", focusLost = true),
                    onShowWholeFile = { shownAll = true },
                )
            }
        }

        composeRule.onNodeWithTag("editor-narrow-focus-lost", useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onAllNodesWithTag("editor-narrow-banner", useUnmergedTree = true)
            .assertCountEquals(0)
        composeRule.onNodeWithTag("editor-status").performClick()
        composeRule.runOnIdle { assertTrue(shownAll) }
    }

    @Test
    fun statusLine_showsPercentThenBotAtTheEndOfTheBuffer() {
        // D-4 ревью: вывод `N%`/`Bot` строки статуса не был покрыт.
        setRouteContent("one\ntwo\nthree\nfour\n")
        emacsFocusAndHome()
        composeRule.onNodeWithTag("editor-status-text", useUnmergedTree = true)
            .assertTextContains("0%", substring = true)

        // M-> — конец буфера: последняя строка, значит Bot.
        pressKey(
            AndroidKeyEvent.KEYCODE_PERIOD,
            AndroidKeyEvent.META_ALT_ON or AndroidKeyEvent.META_SHIFT_ON,
        )
        composeRule.onNodeWithTag("editor-status-text", useUnmergedTree = true)
            .assertTextContains("Bot", substring = true)
    }

    @Test
    fun windowedFieldShowsOnlyTheWindowText() {
        // T-158/S-029: above the threshold the field holds the window range.
        val lines = (0 until 8000).map { "* line $it ${"x".repeat(20)}" }
        val large = EditorBuffer.fromText(lines.joinToString("\n", postfix = "\n"))
        val window = EditorWindow(startLine = 0, endExclusive = 400)
        composeRule.setContent {
            AndromacsTheme {
                EditorScreen(
                    relativePath = "large.org",
                    state = EditorState.Loaded(large),
                    windowState = EditorWindowState(window = window, startOffset = 0),
                )
            }
        }

        composeRule.onNodeWithTag("editor-text").assertTextContains("* line 0 ", substring = true)
        composeRule.onNodeWithTag("editor-text").assertTextContains("* line 399 ", substring = true)
        // A line after the window is not part of the field text.
        composeRule.onAllNodesWithText("* line 500 ", substring = true).assertCountEquals(0)
    }

    @Test
    fun belowThresholdDocumentKeepsTheWholeFileField() {
        composeRule.setContent {
            AndromacsTheme {
                EditorScreen(
                    relativePath = "todo.org",
                    state = EditorState.Loaded(buffer),
                    windowState = EditorWindowState(),
                )
            }
        }

        composeRule.onNodeWithTag("editor-text").assertTextContains("* TODO Task", substring = true)
    }

    @Test
    fun error_showsRetryAction() {
        var retried = false
        composeRule.setContent {
            AndromacsTheme {
                EditorScreen(
                    relativePath = "missing.org",
                    state = EditorState.Error(EditorErrorReason.NOT_IN_MIRROR),
                    onRetry = { retried = true },
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.editor_error_title))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.editor_retry)).performClick()
        composeRule.runOnIdle { assertTrue(retried) }
    }

    // ------------------------------------------------------------------
    // Курсор-блок (S-047 FR-5, T-269)
    // ------------------------------------------------------------------

    @Test
    fun blockCursor_toggle_changesRender() {
        var block by mutableStateOf(true)
        composeRule.setContent {
            AndromacsTheme {
                EditorScreen(
                    relativePath = "todo.org",
                    state = EditorState.Loaded(EditorBuffer.fromText("XXXX\n")),
                    blockCursorEnabled = block,
                )
            }
        }
        composeRule.waitForIdle()
        val on = composeRule.onNodeWithTag("editor-text").captureToImage().toPixelMap()
        block = false
        composeRule.waitForIdle()
        val off = composeRule.onNodeWithTag("editor-text").captureToImage().toPixelMap()
        assertEquals(on.width, off.width)
        assertEquals(on.height, off.height)
        var diff = 0
        for (x in 0 until on.width) {
            for (y in 0 until on.height) {
                if (on[x, y] != off[x, y]) diff++
            }
        }
        // Единственное отличие рендера — слой курсора (блок vs палочка).
        assertTrue("block cursor must change the render (diff=$diff)", diff > 0)
    }

    @Test
    fun blockCursor_emptyText_doesNotCrash() {
        composeRule.setContent {
            AndromacsTheme {
                EditorScreen(
                    relativePath = "todo.org",
                    state = EditorState.Loaded(EditorBuffer.fromText("")),
                    blockCursorEnabled = true,
                )
            }
        }
        composeRule.onNodeWithTag("editor-text").assertIsDisplayed()
    }

    @Test
    fun blockCursor_cursorAtTextEnd_doesNotCrash() {
        // Курсор в конце текста (whole-file initial selection = length):
        // блок рисуется справа от последнего символа (прецедент T-235).
        composeRule.setContent {
            AndromacsTheme {
                EditorScreen(
                    relativePath = "todo.org",
                    state = EditorState.Loaded(EditorBuffer.fromText("ab")),
                    blockCursorEnabled = true,
                )
            }
        }
        composeRule.onNodeWithTag("editor-text").assertIsDisplayed()
    }

    @Test
    fun blockCursor_atNewlinePosition_hasFullCellWidth() {
        // Курсор whole-file initial = length (за финальным \n): блок обязан
        // иметь ширину ячейки, а не 2 dp (иначе неотличим от палочки).
        var block by mutableStateOf(true)
        var expectedBlock by mutableStateOf(Color.Unspecified)
        composeRule.setContent {
            AndromacsTheme {
                expectedBlock = MaterialTheme.colorScheme.primary
                    .copy(alpha = 0.35f)
                    .compositeOver(MaterialTheme.colorScheme.surface)
                EditorScreen(
                    relativePath = "todo.org",
                    state = EditorState.Loaded(EditorBuffer.fromText("XXXX\nYYYY\n")),
                    blockCursorEnabled = block,
                )
            }
        }
        composeRule.waitForIdle()
        val on = composeRule.onNodeWithTag("editor-text").captureToImage().toPixelMap()
        block = false
        composeRule.waitForIdle()
        val off = composeRule.onNodeWithTag("editor-text").captureToImage().toPixelMap()

        fun matches(c: Color): Boolean =
            abs(c.red - expectedBlock.red) < 0.03f &&
                abs(c.green - expectedBlock.green) < 0.03f &&
                abs(c.blue - expectedBlock.blue) < 0.03f

        fun maxRun(map: androidx.compose.ui.graphics.PixelMap): Int {
            var best = 0
            for (y in 0 until map.height) {
                var run = 0
                for (x in 0 until map.width) {
                    run = if (matches(map[x, y])) run + 1 else 0
                    if (run > best) best = run
                }
            }
            return best
        }

        val onRun = maxRun(on)
        val offRun = maxRun(off)
        assertTrue("block must span a full cell: on=$onRun off=$offRun", onRun >= 15)
        assertTrue("bar must stay thin: on=$onRun off=$offRun", onRun > offRun + 8)
    }

    // ------------------------------------------------------------------
    // truncate-lines (S-048 FR-2/FR-4/FR-7, T-280)
    // ------------------------------------------------------------------

    /** Semantics-ось horizontalScroll узла поля; `null` — скролла нет. */
    private fun horizontalScrollAxis(): ScrollAxisRange? {
        val config = composeRule.onNodeWithTag("editor-text").fetchSemanticsNode().config
        return if (config.contains(SemanticsProperties.HorizontalScrollAxisRange)) {
            config[SemanticsProperties.HorizontalScrollAxisRange]
        } else {
            null
        }
    }

    @Test
    fun truncateLines_on_longLine_hasHorizontalScroll() {
        val long = "A".repeat(300)
        composeRule.setContent {
            AndromacsTheme {
                EditorScreen(
                    relativePath = "todo.org",
                    state = EditorState.Loaded(EditorBuffer.fromText(long + "\nshort\n")),
                    truncateLinesEnabled = true,
                )
            }
        }
        composeRule.waitForIdle()

        val axis = horizontalScrollAxis()
        assertNotNull("truncate ON must expose horizontal scroll", axis)
        assertTrue(
            "long line must be wider than the viewport (max=${axis!!.maxValue()})",
            axis.maxValue() > 0f,
        )
    }

    @Test
    fun truncateLines_off_keepsWrapWithoutHorizontalScroll() {
        val long = "A".repeat(300)
        composeRule.setContent {
            AndromacsTheme {
                EditorScreen(
                    relativePath = "todo.org",
                    state = EditorState.Loaded(EditorBuffer.fromText(long + "\nshort\n")),
                    truncateLinesEnabled = false,
                )
            }
        }
        composeRule.waitForIdle()

        assertNull("wrap mode must not expose horizontal scroll", horizontalScrollAxis())
    }

    @Test
    fun truncateLines_cursorAtEnd_scrollsHorizontally() {
        // Whole-file: начальный курсор = text.length; строка без финального \n,
        // поэтому горизонтальная позиция у конца строки > viewport (FR-4).
        val long = "A".repeat(300)
        composeRule.setContent {
            AndromacsTheme {
                EditorScreen(
                    relativePath = "todo.org",
                    state = EditorState.Loaded(EditorBuffer.fromText(long)),
                    truncateLinesEnabled = true,
                )
            }
        }
        composeRule.waitUntil(5000) {
            (horizontalScrollAxis()?.value() ?: 0f) > 0f
        }
        val axis = horizontalScrollAxis()
        assertNotNull(axis)
        assertTrue("cursor must be scrolled into view", axis!!.value() > 0f)
    }

    @Test
    fun truncateLines_cnCp_stepLogicalLines() {
        // С truncate ON переносов нет: C-n с конца длинной строки обязан
        // перейти на СЛЕДУЮЩУЮ ЛОГИЧЕСКУЮ строку (регресс T-273 наоборот).
        val long = "A".repeat(300)
        setRouteContent(long + "\nsecond\n", truncateLinesEnabled = true)
        emacsFocusAndHome()
        pressKey(AndroidKeyEvent.KEYCODE_E, AndroidKeyEvent.META_CTRL_ON)
        pressKey(AndroidKeyEvent.KEYCODE_N, AndroidKeyEvent.META_CTRL_ON)
        composeRule.onNodeWithTag("editor-text").performTextInput("z")
        composeRule.onNodeWithTag("editor-text")
            .assertTextContains("\nsecondz\n", substring = true)
    }

    @Test
    fun mxToggleTruncateLines_dispatches() {
        var toggles = 0
        setRouteContent("text\n", onToggleTruncateLines = { toggles++ })
        openPalette()
        composeRule.onNodeWithTag("mx-input").performTextInput("truncate")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(
            "mx-item-${MxCommands.TOGGLE_TRUNCATE_LINES}",
            useUnmergedTree = true,
        ).performClick()

        composeRule.onNodeWithTag("mx-sheet").assertDoesNotExist()
        composeRule.runOnIdle { assertEquals(1, toggles) }
    }

    /** Semantics-ось verticalScroll узла поля; `null` — скролла нет. */
    private fun verticalScrollAxis(): ScrollAxisRange? {
        val config = composeRule.onNodeWithTag("editor-text").fetchSemanticsNode().config
        return if (config.contains(SemanticsProperties.VerticalScrollAxisRange)) {
            config[SemanticsProperties.VerticalScrollAxisRange]
        } else {
            null
        }
    }

    @Test
    fun wholeFileSelectionRequest_scrollsTheViewportToTheTargetLine() {
        // T-389 (Maestro flow 104, parallel gate): the whole-file branch of the
        // selection sync disarmed the app's caret net (T-376) and relied on the
        // FOCUSED field's own bring-into-view — nondeterministic even in this
        // harness (two runs: the follow fired once, not once). After a
        // traversal bar tap owns the focus, the third file opened with the
        // caret at the match while the viewport rested elsewhere — the target
        // line was off-screen for the whole assert budget. The net must cover
        // whole-file requests as it covers windowed ones.
        //
        // The initial request (token 1) parks the viewport at the top through
        // the net itself — on the fixed code the rest is deterministic, and a
        // focused follow agrees with it. The second request (token 2) then
        // must scroll DOWN to the caret: only the net guarantees it.
        val tall = buildString {
            repeat(60) { append("filler line $it above the target\n") }
            append("FAR TARGET LINE X7\n")
            repeat(60) { append("filler line $it below the target\n") }
        }
        val farOffset = tall.indexOf("FAR TARGET LINE X7")
        var request by mutableStateOf<EditorSelectionRequest?>(null)
        composeRule.setContent {
            AndromacsTheme {
                EditorScreen(
                    relativePath = "tall.org",
                    state = EditorState.Loaded(EditorBuffer.fromText(tall)),
                    selectionRequest = request,
                )
            }
        }
        composeRule.waitForIdle()

        // Park the viewport at the top THROUGH the net: a post-settle request
        // (the open-time adapter is ready now, unlike a request baked into the
        // first composition). On the fixed code this is deterministic from
        // either initial rest (the focused follow agrees with the net here).
        composeRule.runOnIdle { request = EditorSelectionRequest(0, 0, 1) }
        composeRule.waitForIdle()
        val before = verticalScrollAxis()
        assertNotNull("the whole-file field must expose vertical scroll", before)
        val beforeAxis = before!!
        assertTrue(
            "the target line must start below the fold (max=${beforeAxis.maxValue()})",
            beforeAxis.maxValue() > 0f,
        )
        // ScrollAxisRange.value is a LIVE getter — snapshot it for comparisons.
        val parkedPx = beforeAxis.value()
        assertEquals("the top request must park the viewport at the top", 0f, parkedPx)

        composeRule.runOnIdle { request = EditorSelectionRequest(farOffset, farOffset, 2) }
        composeRule.waitForIdle()

        val after = verticalScrollAxis()!!
        assertTrue(
            "the selection request must scroll the caret line into view " +
                "(parked $parkedPx, now ${after.value()})",
            after.value() > parkedPx,
        )
    }
}
