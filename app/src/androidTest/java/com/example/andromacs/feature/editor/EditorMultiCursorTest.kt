package com.example.andromacs.feature.editor

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.andromacs.core.keys.KeyCode
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.logging.LogRecord
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.performKeyInput as composeKeyInput
import com.example.andromacs.ui.keys.performKeyInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * TC-6 (S-064 §14, T-364): сценарии §4 на эмуляторе через инъекцию KeyInput
 * (FR-10 — единственный способ подачи клавиш): набор/Backspace/C-j/движения
 * на всех курсорах, C-SPC multi-mark, двухступенчатый C-g, RET-выход без
 * newline, журнал command=mc/… source=hardware, modeline mc:N.
 * IME-набор — performTextInput (коммит в поле, адаптер FR-4).
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class EditorMultiCursorTest : EditorScreenTestBase() {

    private fun mcModelineExists(): Boolean =
        composeRule.onAllNodesWithTag("editor-mc-modeline").fetchSemanticsNodes().isNotEmpty()

    private fun typeIntoField(text: String) {
        composeRule.onNodeWithTag("editor-text").performTextInput(text)
        composeRule.waitForIdle()
    }

    @Test
    fun editLines_typesOnEveryLine_andTwoStepQuitExits() {
        // Сценарий §4.1: регион C-SPC+движение → C-S-c C-S-c → набор на всех
        // строках → C-g C-g (с mark'ами — двухступенчатый).
        setRouteContent("aaa\nbbb\nccc\n")
        emacsFocusAndHome()
        performKeyInput(KeyCode.SPACE, ctrl = true) // C-SPC mark 0
        performKeyInput(KeyCode.N, ctrl = true)
        performKeyInput(KeyCode.N, ctrl = true) // point 8, регион [0,8]
        composeRule.waitForIdle()
        performKeyInput(KeyCode.C, ctrl = true, shift = true) // префикс C-S-c
        performKeyInput(KeyCode.C, ctrl = true, shift = true) // mc/edit-lines
        composeRule.waitForIdle()
        assertTrue("modeline mc:3 (master в счёте)", mcModelineExists())
        composeRule.onNodeWithTag("editor-mc-modeline").assertTextContains("mc:3")

        typeIntoField("x")
        composeRule.onNodeWithTag("editor-text")
            .assertTextContains("xaaa\nxbbb\nxccc", substring = true)

        // C-SPC в mc — mark независимо на каждом курсоре (FR-7).
        performKeyInput(KeyCode.SPACE, ctrl = true)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("editor-mark-modeline").assertIsDisplayed()
        // Ступень 1: mark'и сняты, режим жив.
        performKeyInput(KeyCode.G, ctrl = true)
        composeRule.waitForIdle()
        assertTrue(mcModelineExists())
        composeRule.onNodeWithTag("editor-mark-modeline").assertDoesNotExist()
        // Ступень 2: выход.
        performKeyInput(KeyCode.G, ctrl = true)
        composeRule.waitForIdle()
        assertTrue(!mcModelineExists())
    }

    @Test
    fun markNext_replacesAllOccurrences_andRetExitsWithoutNewline() {
        // Сценарий §4.2: слово → C-> → набор заменяет все → RET без newline.
        setRouteContent("foo bar\nfoo baz\n")
        emacsFocusAndHome()
        performKeyInput(KeyCode.SPACE, ctrl = true) // mark 0
        performKeyInput(KeyCode.F, alt = true) // M-f → point 3, регион "foo"
        composeRule.waitForIdle()
        performKeyInput(KeyCode.PERIOD, ctrl = true, shift = true) // C->
        composeRule.waitForIdle()
        assertTrue(mcModelineExists())
        composeRule.onNodeWithTag("editor-mc-modeline").assertTextContains("mc:2")

        typeIntoField("X")
        composeRule.onNodeWithTag("editor-text")
            .assertTextContains("X bar\nX baz", substring = true)

        // RET — выход БЕЗ вставки newline (FR-3).
        performKeyInput(KeyCode.ENTER)
        composeRule.waitForIdle()
        assertTrue(!mcModelineExists())
        composeRule.onNodeWithTag("editor-text")
            .assertTextContains("X bar\nX baz\n", substring = true)
    }

    @Test
    fun markAll_newlineFansOut_andSaveKeepsMode() {
        // Сценарий §4.3: C-c C-< → все вхождения → правка → C-j на всех →
        // save (режим жив). Правка снимает mark'и (transient-mark): C-j после
        // неё ВСТАВЛЯЕТ newline, а не заменяет регион.
        setRouteContent("foo x\nfoo y\nfoo z\n")
        emacsFocusAndHome()
        performKeyInput(KeyCode.SPACE, ctrl = true)
        performKeyInput(KeyCode.F, alt = true)
        composeRule.waitForIdle()
        performKeyInput(KeyCode.C, ctrl = true) // префикс C-c
        performKeyInput(KeyCode.COMMA, ctrl = true, shift = true) // C-< mark-all
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("editor-mc-modeline").assertTextContains("mc:3")

        typeIntoField("bar")
        composeRule.onNodeWithTag("editor-text")
            .assertTextContains("bar x\nbar y\nbar z", substring = true)

        performKeyInput(KeyCode.J, ctrl = true) // C-j newline fan-out
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("editor-text")
            .assertTextContains("bar\n x\nbar\n y\nbar\n z", substring = true)

        // save — run-once, режим переживает (FR-6).
        composeRule.onNodeWithTag("editor-save").performClick()
        composeRule.waitForIdle()
        assertTrue("режим жив после сохранения", mcModelineExists())
    }

    @Test
    fun markNextWithoutRegion_addsNextLineColumn_andBackspaceFansOut() {
        // Сценарий §4.4: без региона C-> → курсор на следующей строке в той же
        // колонке; набор и Backspace на обеих строках.
        setRouteContent("aa\nbb\n")
        emacsFocusAndHome()
        performKeyInput(KeyCode.PERIOD, ctrl = true, shift = true) // C-> без региона
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("editor-mc-modeline").assertTextContains("mc:2")

        typeIntoField("x")
        composeRule.onNodeWithTag("editor-text")
            .assertTextContains("xaa\nxbb", substring = true)

        // Backspace через инъекцию (DEL режима MC — fan-out).
        performKeyInput(KeyCode.BACKSPACE)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("editor-text")
            .assertTextContains("aa\nbb", substring = true)
    }

    @Test
    fun fanOutMotion_movesEveryCursor() {
        setRouteContent("aa\nbb\n")
        emacsFocusAndHome()
        performKeyInput(KeyCode.PERIOD, ctrl = true, shift = true) // mc:2 (0 и 3)
        composeRule.waitForIdle()
        performKeyInput(KeyCode.E, ctrl = true) // C-e fan-out: 2 и 5
        composeRule.waitForIdle()
        typeIntoField("Z")
        composeRule.onNodeWithTag("editor-text")
            .assertTextContains("aaZ\nbbZ", substring = true)
    }

    @Test
    fun journalRecordsMcCommandNamesWithSource() {
        setRouteContent("aa\nbb\n")
        emacsFocusAndHome()
        AppLog.reset()
        performKeyInput(KeyCode.PERIOD, ctrl = true, shift = true)
        composeRule.waitForIdle()
        performKeyInput(KeyCode.G, ctrl = true)
        composeRule.waitForIdle()
        val events = AppLog.log.recentRecords().filterIsInstance<LogRecord.Event>()
            .filter { it.name == "ui.editor.emacs_key" }
        assertTrue(
            "журнал command=mc/mark-next-like-this source=hardware (FR-8)",
            events.any {
                it.attributes["command"] == "mc/mark-next-like-this" &&
                    it.attributes["source"] == "hardware"
            },
        )
        assertTrue(
            events.any { it.attributes["command"] == "mc/keyboard-quit" },
        )
    }

    @Test
    fun mxToggleOutsideMcIsNoOpWithHint() {
        // FR-6 (m-7): multiple-cursors-mode вне mc — no-op + подсказка.
        setRouteContent("aa\nbb\n")
        emacsFocusAndHome()
        openPalette()
        composeRule.onNodeWithTag("mx-input").performTextInput("multiple-cursors")
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithTag("mx-item-multiple-cursors-mode", useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("mx-item-multiple-cursors-mode", useUnmergedTree = true)
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("editor-mc-hint").assertIsDisplayed()
        assertTrue(!mcModelineExists())
    }

    @Test
    fun mxMarkingCommandsEnterMcFromPalette() {
        // FR-8: маркирующие команды доступны через M-x (паритет реестра).
        setRouteContent("aa\nbb\n")
        emacsFocusAndHome()
        openPalette()
        composeRule.onNodeWithTag("mx-input").performTextInput("mark-next-like-this")
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithTag("mx-item-mc/mark-next-like-this", useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("mx-item-mc/mark-next-like-this", useUnmergedTree = true)
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("editor-mc-modeline").assertTextContains("mc:2")
    }

    @Test
    fun ctrlCommitWithActiveRegionMarksNextNotReplaces() {
        // M-4 (ревью M85, T-365): ЙЦУКЕН-коммит хорды с АКТИВНЫМ регионом
        // (commitText заменяет регион символом) — команда, не порча текста.
        setRouteContent("foo bar\nfoo baz\n")
        emacsFocusAndHome()
        performKeyInput(KeyCode.SPACE, ctrl = true) // mark 0
        performKeyInput(KeyCode.F, alt = true) // M-f → point 3, регион "foo"
        composeRule.waitForIdle()
        // Окно Ctrl (DOWN/UP кормят ModifierMachine) + коммит 'Ю' = C->
        // ЙЦУКЕН: commitText заменяет регион одним символом (M-4).
        composeRule.onNodeWithTag("editor-text").composeKeyInput { keyDown(Key.CtrlLeft) }
        composeRule.onNodeWithTag("editor-text").performTextInput("Ю")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("editor-text").composeKeyInput { keyUp(Key.CtrlLeft) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("editor-mc-modeline").assertTextContains("mc:2")
        composeRule.onNodeWithTag("editor-text")
            .assertTextContains("foo bar\nfoo baz\n", substring = true)
    }

    @Test
    fun ctrlCommitPrefixEntersEditLinesOutsideMc() {
        // M-5 (ревью M85, T-365): префикс C-S-c взводится коммитом ВНЕ mc;
        // второй коммит с регионом — mc/edit-lines, символы не вставляются.
        setRouteContent("aaa\nbbb\n")
        emacsFocusAndHome()
        performKeyInput(KeyCode.SPACE, ctrl = true) // mark 0
        performKeyInput(KeyCode.N, ctrl = true) // point 4, регион [0,4)
        composeRule.waitForIdle()
        // Префикс C-S-c коммитом 'С' в окне Ctrl (M-5), затем второй коммит.
        composeRule.onNodeWithTag("editor-text").composeKeyInput { keyDown(Key.CtrlLeft) }
        composeRule.onNodeWithTag("editor-text").performTextInput("С")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("editor-text").composeKeyInput { keyUp(Key.CtrlLeft) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("editor-text").composeKeyInput { keyDown(Key.CtrlLeft) }
        composeRule.onNodeWithTag("editor-text").performTextInput("С")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("editor-text").composeKeyInput { keyUp(Key.CtrlLeft) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("editor-mc-modeline").assertTextContains("mc:2")
        composeRule.onNodeWithTag("editor-text")
            .assertTextContains("aaa\nbbb\n", substring = true)
    }

    @Test
    fun ctrlCommitPrefixMarkAllWithRegion() {
        // Dogfood M85 п.3 (T-365): C-c C-< КОММИТАМИ ЙЦУКЕН (окно Ctrl) с
        // активным регионом — mark-all, символы не вставляются/не заменяют
        // регион. Путь: коммит 'с' в окне Ctrl → префикс C-c; коммит 'Б'
        // (shift-вариант 'б'→COMMA) в окне Ctrl → mc/mark-all-like-this.
        setRouteContent("foo x\nfoo y\nfoo z\n")
        emacsFocusAndHome()
        performKeyInput(KeyCode.SPACE, ctrl = true) // mark 0
        performKeyInput(KeyCode.F, alt = true) // M-f → point 3, регион "foo"
        composeRule.waitForIdle()
        // C-c коммитом 'с' в окне Ctrl.
        composeRule.onNodeWithTag("editor-text").composeKeyInput { keyDown(Key.CtrlLeft) }
        composeRule.onNodeWithTag("editor-text").performTextInput("с")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("editor-text").composeKeyInput { keyUp(Key.CtrlLeft) }
        composeRule.waitForIdle()
        // C-< коммитом 'Б' в окне Ctrl (заглавный = shift-вариант chordFor).
        composeRule.onNodeWithTag("editor-text").composeKeyInput { keyDown(Key.CtrlLeft) }
        composeRule.onNodeWithTag("editor-text").performTextInput("Б")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("editor-text").composeKeyInput { keyUp(Key.CtrlLeft) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("editor-mc-modeline").assertTextContains("mc:3")
        composeRule.onNodeWithTag("editor-text")
            .assertTextContains("foo x\nfoo y\nfoo z\n", substring = true)
    }

    @Test
    fun ctrlXCtrlS_savesInMcMode_andKeepsMode() {
        // T-370 (dogfood M85 п.7): C-x C-s в mc — save (run-once, S-064 FR-7),
        // режим переживает; путь тот же, что кнопка (счётчик репозитория).
        val save = FakeRouteSaveRepository()
        setRouteContent("foo x\nfoo y\n", saveRepository = save)
        emacsFocusAndHome()
        performKeyInput(KeyCode.SPACE, ctrl = true)
        performKeyInput(KeyCode.N, ctrl = true)
        performKeyInput(KeyCode.C, ctrl = true, shift = true)
        performKeyInput(KeyCode.C, ctrl = true, shift = true)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("editor-mc-modeline").assertTextContains("mc:2")
        typeIntoField("Z")
        performKeyInput(KeyCode.X, ctrl = true)
        performKeyInput(KeyCode.S, ctrl = true)
        composeRule.waitForIdle()
        composeRule.runOnIdle { assertEquals(1, save.calls) }
        assertTrue("mc переживает C-x C-s", mcModelineExists())
    }
}