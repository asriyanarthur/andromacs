package com.example.andromacs.feature.editor

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.andromacs.core.parser.OutlineFocus
import com.example.andromacs.feature.outline.NarrowingSession
import com.example.andromacs.ui.theme.AndromacsTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Dogfood владельца (2026-12-10, сборка b4243ee): «открываем суженную задачу,
 * копируем что-нибудь и вставляем в последний символ в задаче → следующая
 * задача попадает в видимую часть». T-373: вставка в point-max сужения
 * сливается со строкой следующей задачи, построчное сужение расширяется на
 * целую слитую строку и показывает её. Канон Emacs: EGV = конец вставленного
 * текста, следующая задача за ним — не видна.
 */
@RunWith(AndroidJUnit4::class)
class EditorNarrowedYankTest : EditorScreenTestBase() {

    private fun narrowedSession(startLine: Int, lastLine: Int, title: String, level: Int) =
        NarrowingSession().apply {
            setFocus(
                "todo.org",
                OutlineFocus(title = title, level = level, startLine = startLine),
                IntRange(startLine, lastLine),
            )
        }

    private fun setNarrowed(text: String, session: NarrowingSession, startLine: Int) {
        composeRule.setContent {
            AndromacsTheme {
                EditorRoute(
                    relativePath = "todo.org",
                    repository = FakeRouteRepository(text),
                    saveRepository = FakeRouteSaveRepository(),
                    onBack = {},
                    narrowingSession = session,
                    initialStartLine = startLine,
                )
            }
        }
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithTag("editor-text").fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun key(code: Int, meta: Int = 0) {
        pressKey(code, meta)
    }

    /** Копирует «body A» (строка 1): C-n, C-a, C-SPC, C-e, M-w. */
    private fun copyBodyA() {
        key(AndroidKeyEvent.KEYCODE_N, AndroidKeyEvent.META_CTRL_ON) // C-n → строка 1
        key(AndroidKeyEvent.KEYCODE_A, AndroidKeyEvent.META_CTRL_ON) // C-a
        key(AndroidKeyEvent.KEYCODE_SPACE, AndroidKeyEvent.META_CTRL_ON) // C-SPC
        key(AndroidKeyEvent.KEYCODE_E, AndroidKeyEvent.META_CTRL_ON) // C-e → конец «body A»
        key(AndroidKeyEvent.KEYCODE_W, AndroidKeyEvent.META_ALT_ON) // M-w
        composeRule.waitForIdle()
    }

    @Test
    fun narrowedTask_copyThenYankAtPointMax_nextTaskStaysHidden() {
        val text = "* TODO Task A\nbody A\n* TODO Task B\nbody B\n"
        setNarrowed(text, narrowedSession(0, 1, "Task A", 1), 0)
        composeRule.onNodeWithTag("editor-text").assertTextContains("Task A", substring = true)
        composeRule.onAllNodesWithText("Task B", substring = true).assertCountEquals(0)

        emacsFocusAndHome()
        copyBodyA()
        // M-> — point-max сужения (конец «body A\n»).
        key(AndroidKeyEvent.KEYCODE_PERIOD, AndroidKeyEvent.META_ALT_ON or AndroidKeyEvent.META_SHIFT_ON)
        composeRule.waitForIdle()
        // C-y — вставка скопированного «body A» в конце задачи.
        key(AndroidKeyEvent.KEYCODE_Y, AndroidKeyEvent.META_CTRL_ON)
        composeRule.waitForIdle()

        // Следующая задача НЕ должна попасть в видимую часть.
        composeRule.onAllNodesWithText("Task B", substring = true).assertCountEquals(0)
    }

    /** T-373 AC-1: вставка С завершающим `\n` — новые строки внутри, задача B скрыта. */
    @Test
    fun narrowedTask_yankWithNewlineAtPointMax_nextTaskStaysHidden() {
        val text = "* TODO Task A\nbody A\n* TODO Task B\nbody B\n"
        setNarrowed(text, narrowedSession(0, 1, "Task A", 1), 0)
        emacsFocusAndHome()
        // Копия «body A\n»: C-n, C-a, C-SPC, C-n (регион через \n), M-w.
        key(AndroidKeyEvent.KEYCODE_N, AndroidKeyEvent.META_CTRL_ON)
        key(AndroidKeyEvent.KEYCODE_A, AndroidKeyEvent.META_CTRL_ON)
        key(AndroidKeyEvent.KEYCODE_SPACE, AndroidKeyEvent.META_CTRL_ON)
        key(AndroidKeyEvent.KEYCODE_N, AndroidKeyEvent.META_CTRL_ON)
        key(AndroidKeyEvent.KEYCODE_W, AndroidKeyEvent.META_ALT_ON)
        key(AndroidKeyEvent.KEYCODE_PERIOD, AndroidKeyEvent.META_ALT_ON or AndroidKeyEvent.META_SHIFT_ON)
        key(AndroidKeyEvent.KEYCODE_Y, AndroidKeyEvent.META_CTRL_ON)
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("Task B", substring = true).assertCountEquals(0)
        assertTrue(fieldGeometry().text.endsWith("body A\n"))
    }

    /**
     * T-373: набор после merge не раскрывает следующую задачу (маркер
     * сдвигается typing-путём); widen показывает слитые байты — буфер не
     * «чинится» разделителем (канон Emacs).
     */
    @Test
    fun narrowedTask_typingAfterMerge_nextTaskStaysHidden_widenShowsMergedBytes() {
        val text = "* TODO Task A\nbody A\n* TODO Task B\nbody B\n"
        setNarrowed(text, narrowedSession(0, 1, "Task A", 1), 0)
        emacsFocusAndHome()
        copyBodyA()
        key(AndroidKeyEvent.KEYCODE_PERIOD, AndroidKeyEvent.META_ALT_ON or AndroidKeyEvent.META_SHIFT_ON)
        key(AndroidKeyEvent.KEYCODE_Y, AndroidKeyEvent.META_CTRL_ON)
        composeRule.waitForIdle()
        // Набор «X» в конце слитой видимой части (IME-коммит, typing-путь).
        composeRule.onNodeWithTag("editor-text").performTextInput("X")
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("Task B", substring = true).assertCountEquals(0)
        assertTrue(fieldGeometry().text.endsWith("body AX"))
        // Widen: тап по сегменту «Сужено» строки статуса (S-017 FR-7).
        composeRule.onNodeWithTag("editor-narrow-banner", useUnmergedTree = true).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("editor-text")
            .assertTextContains("body AX* TODO Task B", substring = true)
    }

    /** T-373: M-y после граничной вставки — замена следует маркеру, задача B скрыта. */
    @Test
    fun narrowedTask_yankPopAfterBoundaryYank_nextTaskStaysHidden() {
        val text = "* TODO Task A\nbody A\n* TODO Task B\nbody B\n"
        setNarrowed(text, narrowedSession(0, 1, "Task A", 1), 0)
        emacsFocusAndHome()
        copyBodyA()
        // Вторая копия — заголовок «* TODO Task A» (голова ring).
        key(AndroidKeyEvent.KEYCODE_P, AndroidKeyEvent.META_CTRL_ON)
        key(AndroidKeyEvent.KEYCODE_A, AndroidKeyEvent.META_CTRL_ON)
        key(AndroidKeyEvent.KEYCODE_SPACE, AndroidKeyEvent.META_CTRL_ON)
        key(AndroidKeyEvent.KEYCODE_E, AndroidKeyEvent.META_CTRL_ON)
        key(AndroidKeyEvent.KEYCODE_W, AndroidKeyEvent.META_ALT_ON)
        key(AndroidKeyEvent.KEYCODE_PERIOD, AndroidKeyEvent.META_ALT_ON or AndroidKeyEvent.META_SHIFT_ON)
        key(AndroidKeyEvent.KEYCODE_Y, AndroidKeyEvent.META_CTRL_ON)
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("Task B", substring = true).assertCountEquals(0)
        // M-y — замена вставки на «body A».
        key(AndroidKeyEvent.KEYCODE_Y, AndroidKeyEvent.META_ALT_ON)
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("Task B", substring = true).assertCountEquals(0)
        assertTrue(fieldGeometry().text.endsWith("body A"))
    }

    /** T-373: undo граничной вставки возвращает исходный срез (маркер из снапшота). */
    @Test
    fun narrowedTask_undoAfterBoundaryYank_restoresOriginalSlice() {
        val text = "* TODO Task A\nbody A\n* TODO Task B\nbody B\n"
        setNarrowed(text, narrowedSession(0, 1, "Task A", 1), 0)
        emacsFocusAndHome()
        copyBodyA()
        key(AndroidKeyEvent.KEYCODE_PERIOD, AndroidKeyEvent.META_ALT_ON or AndroidKeyEvent.META_SHIFT_ON)
        key(AndroidKeyEvent.KEYCODE_Y, AndroidKeyEvent.META_CTRL_ON)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("editor-undo").performClick()
        composeRule.waitForIdle()
        assertEquals("* TODO Task A\nbody A\n", fieldGeometry().text)
        composeRule.onAllNodesWithText("Task B", substring = true).assertCountEquals(0)
    }

    /** T-373: C-e/C-n/C-f на частичной последней строке клампятся EGV. */
    @Test
    fun narrowedTask_partialLastLine_cursorClampsAtEgv() {
        val text = "* TODO Task A\nbody A\n* TODO Task B\nbody B\n"
        setNarrowed(text, narrowedSession(0, 1, "Task A", 1), 0)
        emacsFocusAndHome()
        copyBodyA()
        key(AndroidKeyEvent.KEYCODE_PERIOD, AndroidKeyEvent.META_ALT_ON or AndroidKeyEvent.META_SHIFT_ON)
        key(AndroidKeyEvent.KEYCODE_Y, AndroidKeyEvent.META_CTRL_ON)
        composeRule.waitForIdle()
        // C-e — конец ВИДИМОЙ строки (EGV), не физический конец слитой строки.
        key(AndroidKeyEvent.KEYCODE_E, AndroidKeyEvent.META_CTRL_ON)
        val atEnd = fieldGeometry()
        assertEquals(atEnd.text.length, atEnd.selection.start)
        // C-n/C-f за EGV инертны (кламп доступной областью).
        key(AndroidKeyEvent.KEYCODE_N, AndroidKeyEvent.META_CTRL_ON)
        assertEquals(atEnd.text.length, fieldGeometry().selection.start)
        key(AndroidKeyEvent.KEYCODE_F, AndroidKeyEvent.META_CTRL_ON)
        assertEquals(atEnd.text.length, fieldGeometry().selection.start)
    }

    /**
     * T-373 dogfood п.3: оконный режим (>150 KiB) — вставка на point-max
     * сужения не раскрывает хвост файла; набор после merge тоже.
     */
    @Test
    fun windowedNarrowedTask_yankAtPointMax_nextTaskStaysHidden() {
        val subLine = 6000
        val text = buildString {
            for (i in 0 until subLine) append("* filler $i ${"x".repeat(30)}\n")
            append("** Sub $subLine\n")
            for (j in 1 until 115) append("*** leaf $j ${"y".repeat(20)}\n")
            for (i in 0 until 2000) append("* tail $i ${"x".repeat(30)}\n")
        }
        setNarrowed(text, narrowedSession(subLine, subLine + 114, "Sub $subLine", 2), subLine)
        composeRule.onNodeWithTag("editor-text").assertTextContains("** Sub $subLine", substring = true)
        composeRule.onAllNodesWithText("* tail 0 ", substring = true).assertCountEquals(0)
        emacsFocusAndHome()
        // Копия первой строки листьев: C-n, C-a, C-SPC, C-e, M-w.
        key(AndroidKeyEvent.KEYCODE_N, AndroidKeyEvent.META_CTRL_ON)
        key(AndroidKeyEvent.KEYCODE_A, AndroidKeyEvent.META_CTRL_ON)
        key(AndroidKeyEvent.KEYCODE_SPACE, AndroidKeyEvent.META_CTRL_ON)
        key(AndroidKeyEvent.KEYCODE_E, AndroidKeyEvent.META_CTRL_ON)
        key(AndroidKeyEvent.KEYCODE_W, AndroidKeyEvent.META_ALT_ON)
        key(AndroidKeyEvent.KEYCODE_PERIOD, AndroidKeyEvent.META_ALT_ON or AndroidKeyEvent.META_SHIFT_ON)
        key(AndroidKeyEvent.KEYCODE_Y, AndroidKeyEvent.META_CTRL_ON)
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("* tail 0 ", substring = true).assertCountEquals(0)
        // Набор после merge — оконный typing-путь (onWindowTextChanged).
        composeRule.onNodeWithTag("editor-text").performTextInput("X")
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("* tail 0 ", substring = true).assertCountEquals(0)
    }
}