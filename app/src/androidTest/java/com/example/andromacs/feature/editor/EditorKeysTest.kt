package com.example.andromacs.feature.editor

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.andromacs.feature.buffer.BufferRegistry
import com.example.andromacs.core.keys.KeyCode
import com.example.andromacs.feature.occur.OccurController
import com.example.andromacs.ui.keys.performKeyInput
import com.example.andromacs.ui.theme.AndromacsTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Emacs-клавиши редактора (S-047, S-057, S-058 FR-6, S-060 FR-11):
 * движения по визуальным строкам, C-l recenter, M-s o (occur), хук KeyHost.
 *
 * Выделен из монолитного `EditorScreenTest` (T-337, 2026-12-08): тела
 * тестов перенесены дословно.
 */
@RunWith(AndroidJUnit4::class)
class EditorKeysTest : EditorScreenTestBase() {
    // ------------------------------------------------------------------
    // Emacs-клавиши (S-047, T-268): аппаратный путь (FR-3). Поведенческие
    // ассерты: после перемещения курсора ввод символа показывает, ГДЕ он
    // landed (текст — источник правды, без selection-semantics). Реальный VM
    // через setRouteContent. KeyBar-путь (FR-2) удалён вместе с панелью
    // (T-274, 2026-12-02).
    // ------------------------------------------------------------------

    @Test
    fun emacsHardware_ctrlE_ctrlA_moveCursorToLineBounds() {
        setRouteContent("ab\ncd\n")
        emacsFocusAndHome()
        pressKey(AndroidKeyEvent.KEYCODE_E, AndroidKeyEvent.META_CTRL_ON)
        composeRule.onNodeWithTag("editor-text").performTextInput("X")
        composeRule.onNodeWithTag("editor-text").assertTextContains("abX\ncd", substring = true)
        pressKey(AndroidKeyEvent.KEYCODE_A, AndroidKeyEvent.META_CTRL_ON)
        composeRule.onNodeWithTag("editor-text").performTextInput("Y")
        composeRule.onNodeWithTag("editor-text").assertTextContains("YabX\ncd", substring = true)
    }

    @Test
    fun emacsHardware_ctrlF_ctrlB_moveByChar() {
        setRouteContent("ab\ncd\n")
        emacsFocusAndHome()
        pressKey(AndroidKeyEvent.KEYCODE_F, AndroidKeyEvent.META_CTRL_ON)
        pressKey(AndroidKeyEvent.KEYCODE_F, AndroidKeyEvent.META_CTRL_ON)
        composeRule.onNodeWithTag("editor-text").performTextInput("X")
        composeRule.onNodeWithTag("editor-text").assertTextContains("abX\ncd", substring = true)
        pressKey(AndroidKeyEvent.KEYCODE_B, AndroidKeyEvent.META_CTRL_ON)
        composeRule.onNodeWithTag("editor-text").performTextInput("Y")
        composeRule.onNodeWithTag("editor-text").assertTextContains("abYX\ncd", substring = true)
    }

    @Test
    fun emacsHardware_altF_movesByWord() {
        setRouteContent("hello world\n")
        emacsFocusAndHome()
        pressKey(AndroidKeyEvent.KEYCODE_F, AndroidKeyEvent.META_ALT_ON)
        composeRule.onNodeWithTag("editor-text").performTextInput("X")
        composeRule.onNodeWithTag("editor-text").assertTextContains("helloX world", substring = true)
    }

    @Test
    fun emacsHardware_ctrlN_movesToNextLine() {
        setRouteContent("ab\ncd\n")
        emacsFocusAndHome()
        pressKey(AndroidKeyEvent.KEYCODE_N, AndroidKeyEvent.META_CTRL_ON)
        composeRule.onNodeWithTag("editor-text").performTextInput("X")
        composeRule.onNodeWithTag("editor-text").assertTextContains("ab\nXcd", substring = true)
    }

    @Test
    fun emacsHardware_ctrlN_ctrlP_stepThroughEmptyLines() {
        // Ретест владельца (T-334, ee02cd1): курсор на ПУСТОЙ строке — C-n
        // обязан идти вниз (прежде визуальный шаг считал пустую строку
        // предыдущей и целился в неё же — no-op), C-p — на предыдущую, не
        // через одну.
        setRouteContent("first\n\n\nlast\n")
        emacsFocusAndHome()

        // C-n ×3: строка 0 → пустая 1 → пустая 2 → «last».
        repeat(3) { pressKey(AndroidKeyEvent.KEYCODE_N, AndroidKeyEvent.META_CTRL_ON) }
        composeRule.onNodeWithTag("editor-text").performTextInput("X")
        // При залипании на пустой строке X вставился бы в неё («first\n\nX…»).
        composeRule.onNodeWithTag("editor-text").assertTextContains("first\n\n\nXlast", substring = true)

        // C-p с «last» на пустую 2, затем с пустой 2 — на пустую 1 (не
        // через одну на строку 0).
        repeat(2) { pressKey(AndroidKeyEvent.KEYCODE_P, AndroidKeyEvent.META_CTRL_ON) }
        composeRule.onNodeWithTag("editor-text").performTextInput("Y")
        // Скачок через строку дал бы Y на строке 0 с goal-столбцом 1 («fYirst…»).
        composeRule.onNodeWithTag("editor-text").assertTextContains("first\nY\n\nXlast", substring = true)
    }

    @Test
    fun emacsHardware_ctrlL_onAnEmptyLine_centersTheEmptyLineItself() {
        // D4-1 ревью круга 4: C-l на пустой строке строит позицию по САМОЙ
        // пустой строке (прежде probe относил курсор к предыдущей — центр
        // строился по чужой строке). Фикстура — равные строки по 10 символов:
        // строка 90 (пустая) начинается ровно на offset 900.
        val text = buildString {
            repeat(90) { append("%09d\n".format(it)) }
            append("\n")
            repeat(90) { append("%09d\n".format(100 + it)) }
        }
        setRouteContent(text)
        emacsFocusAndHome()
        repeat(90) { pressKey(AndroidKeyEvent.KEYCODE_N, AndroidKeyEvent.META_CTRL_ON) }
        composeRule.waitForIdle()
        assertEquals("курсор на пустой строке 90", 900, fieldGeometry().selection.start)

        // C-l (центр): середина ПУСТОЙ строки — в середине видимой области;
        // центрирование предыдущей строки даёт сдвиг ровно на lineHeight.
        pressKey(AndroidKeyEvent.KEYCODE_L, AndroidKeyEvent.META_CTRL_ON)
        composeRule.waitForIdle()
        val g = fieldGeometry()
        val pad = 16f * composeRule.density.density
        val lineHeight = (g.lineBottom - g.lineTop).toFloat()
        val mid = (g.lineTop + g.lineBottom) / 2f + pad
        assertTrue(
            "центр по пустой строке: mid=$mid, viewport=${g.viewport}",
            kotlin.math.abs(mid - g.viewport / 2f) <= lineHeight * 0.75f,
        )
    }

    @Test
    fun emacsHardware_unboundCtrlJ_doesNotMovePoint() {
        setRouteContent("ab\ncd\n")
        emacsFocusAndHome()
        pressKey(AndroidKeyEvent.KEYCODE_J, AndroidKeyEvent.META_CTRL_ON)
        composeRule.onNodeWithTag("editor-text").performTextInput("Z")
        // Point остался в 0: Z встал в начало, текст не искажён.
        composeRule.onNodeWithTag("editor-text").assertTextContains("Zab\ncd", substring = true)
    }

    @Test
    fun emacsHardware_altX_opensPalette_withoutInsertingTheLetter() {
        // S-058 FR-4 (T-310): Alt+x — палитра; буква `x` НЕ попадает в текст.
        setRouteContent("ab\ncd\n")
        emacsFocusAndHome()
        pressKey(AndroidKeyEvent.KEYCODE_X, AndroidKeyEvent.META_ALT_ON)
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithTag("mx-sheet").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("mx-sheet").assertIsDisplayed()
        // Буфер не тронут: Alt+x — команда, а не ввод.
        composeRule.onNodeWithTag("editor-text").assertTextContains("ab\ncd", substring = true)
        composeRule.onNodeWithTag("editor-text").assertTextContains("ab", substring = true)
        composeRule.onNodeWithTag("editor-text").assertTextContains("cd", substring = true)
    }

    @Test
    fun emacsHardware_ctrlG_stopsReplaceTraversal() {
        setRouteContent("cat cat\n")
        openReplaceViaMx("query-replace", "mx-item-query-replace")
        fillReplaceDialog("cat", "dog")
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithTag("replace-confirm").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("editor-text").performClick()
        pressKey(AndroidKeyEvent.KEYCODE_G, AndroidKeyEvent.META_CTRL_ON)
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithTag("replace-confirm").fetchSemanticsNodes().isEmpty()
        }
        // Обход остановлен ДО замен: буфер не тронут.
        composeRule.onNodeWithTag("editor-text").assertTextContains("cat cat", substring = true)
    }

    @Test
    fun emacsHardware_ctrlS_opensFindPanel_ctrlG_closesIt() {
        // Панель hoisted (паттерн AppRoot): C-s открывает, C-g закрывает.
        composeRule.setContent {
            AndromacsTheme {
                var findOpen by remember { mutableStateOf(false) }
                EditorRoute(
                    relativePath = "todo.org",
                    repository = FakeRouteRepository("ab\ncd\n"),
                    saveRepository = FakeRouteSaveRepository(),
                    onBack = {},
                    findPanelOpen = findOpen,
                    onOpenFindPanel = { findOpen = true },
                    onCloseFindPanel = { findOpen = false },
                )
            }
        }
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithTag("editor-text").fetchSemanticsNodes().isNotEmpty()
        }
        emacsFocusAndHome()
        pressKey(AndroidKeyEvent.KEYCODE_S, AndroidKeyEvent.META_CTRL_ON)
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithTag("editor-find-bar").fetchSemanticsNodes().isNotEmpty()
        }
        pressKey(AndroidKeyEvent.KEYCODE_G, AndroidKeyEvent.META_CTRL_ON)
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithTag("editor-find-bar").fetchSemanticsNodes().isEmpty()
        }
        // Буфер не тронут клавишами.
        composeRule.onNodeWithTag("editor-text").assertTextContains("ab\ncd", substring = true)
    }

    @Test
    fun emacsCtrlN_atLineEndAndEmptyLine_stepsExactlyOneLine() {
        // Регресс T-273: курсор в конце строки (offset `\n`) и на пустой
        // строке — C-n обязан шагать РОВНО на одну строку (Compose относит
        // offset `\n` к следующей строке; getLineEnd(false) включает `\n`).
        setRouteContent("ab\n\ncd\n")
        emacsFocusAndHome()
        pressKey(AndroidKeyEvent.KEYCODE_E, AndroidKeyEvent.META_CTRL_ON)
        pressKey(AndroidKeyEvent.KEYCODE_N, AndroidKeyEvent.META_CTRL_ON)
        composeRule.onNodeWithTag("editor-text").performTextInput("z")
        composeRule.onNodeWithTag("editor-text").assertTextContains("ab\nz\ncd", substring = true)
        pressKey(AndroidKeyEvent.KEYCODE_A, AndroidKeyEvent.META_CTRL_ON)
        pressKey(AndroidKeyEvent.KEYCODE_N, AndroidKeyEvent.META_CTRL_ON)
        composeRule.onNodeWithTag("editor-text").performTextInput("w")
        composeRule.onNodeWithTag("editor-text").assertTextContains("ab\nz\nwcd", substring = true)
    }

    @Test
    fun emacsCtrlN_stepsVisualLineInsideWrappedLogicalLine() {
        // T-273: длинная строка wrap-ится в несколько экранных; C-n обязан
        // шагнуть на следующую ЭКРАННУЮ строку той же логической строки
        // (паритет Emacs visual-line-mode), а не перепрыгнуть логическую.
        val long = "A".repeat(300)
        setRouteContent(long + "\nshort\n")
        emacsFocusAndHome()
        repeat(5) { pressKey(AndroidKeyEvent.KEYCODE_F, AndroidKeyEvent.META_CTRL_ON) }
        pressKey(AndroidKeyEvent.KEYCODE_N, AndroidKeyEvent.META_CTRL_ON)
        composeRule.onNodeWithTag("editor-text").performTextInput("z")
        val text = composeRule.onNodeWithTag("editor-text")
            .fetchSemanticsNode().config[SemanticsProperties.EditableText].text
        val zi = text.indexOf('z')
        assertTrue("visual step must stay inside wrapped line 0: zi=$zi", zi in 21..299)
        assertTrue(text.contains("\nshort\n"))
        // Правка сбрасывает goal column (паритет Emacs): курсор после z = 6;
        // C-n/C-p без правок обязаны сохранить эту колонку (goal-пара).
        pressKey(AndroidKeyEvent.KEYCODE_N, AndroidKeyEvent.META_CTRL_ON)
        pressKey(AndroidKeyEvent.KEYCODE_P, AndroidKeyEvent.META_CTRL_ON)
        composeRule.onNodeWithTag("editor-text").performTextInput("w")
        val text2 = composeRule.onNodeWithTag("editor-text")
            .fetchSemanticsNode().config[SemanticsProperties.EditableText].text
        assertEquals("goal column must survive the C-n/C-p pair", zi + 1, text2.indexOf('w'))
    }

    // ------------------------------------------------------------------
    // C-l recenter-top-bottom (S-057, T-309)
    // ------------------------------------------------------------------

    @Test
    fun emacsHardware_ctrlL_cyclesCenterTopBottomWithoutMovingPoint() {
        // S-057: C-l ставит визуальную строку под point в центр → верх → низ;
        // point/selection/текст не меняются. 200 строк: после трёх C-v точка
        // в середине буфера, и все три стойки достижимы без клампинга.
        val text = buildString { for (i in 0 until 200) append("* line $i\n") }
        setRouteContent(text)
        emacsFocusAndHome()
        repeat(3) { pressKey(AndroidKeyEvent.KEYCODE_V, AndroidKeyEvent.META_CTRL_ON) }
        composeRule.waitForIdle()

        val before = fieldGeometry()
        // Текст поля начинается с верхнего padding 16 dp (см. обработчик).
        val pad = 16f * composeRule.density.density

        fun pressCtrlL() {
            pressKey(AndroidKeyEvent.KEYCODE_L, AndroidKeyEvent.META_CTRL_ON)
            composeRule.waitForIdle()
        }

        fun lineHeight(g: FieldGeometry) = (g.lineBottom - g.lineTop).toFloat()

        // 1) Центр: середина строки — на середине видимой области.
        pressCtrlL()
        val centered = fieldGeometry()
        assertTrue(
            "центр: строка ${centered.lineTop}..${centered.lineBottom}, " +
                "viewport=${centered.viewport}",
            kotlin.math.abs(
                (centered.lineTop + centered.lineBottom) / 2f + pad - centered.viewport / 2f,
            ) <= lineHeight(centered),
        )

        // 2) Верх: строка у верхнего края.
        pressCtrlL()
        val top = fieldGeometry()
        assertTrue(
            "верх: top=${top.lineTop}, viewport=${top.viewport}",
            kotlin.math.abs(top.lineTop + pad) <= lineHeight(top),
        )

        // 3) Низ: строка у нижнего края.
        pressCtrlL()
        val bottom = fieldGeometry()
        assertTrue(
            "низ: bottom=${bottom.lineBottom}, viewport=${bottom.viewport}",
            kotlin.math.abs(bottom.lineBottom + pad - bottom.viewport) <= lineHeight(bottom),
        )

        // Позиция не двигалась и текст не изменился.
        val after = fieldGeometry()
        assertEquals(before.selection, after.selection)
        assertEquals(before.text, after.text)
    }

    @Test
    fun emacsHardware_ctrlL_isInertWhileFindPanelIsOpen() {
        // S-057 FR-6 / §8: при открытой панели поиска C-l не перехватывается
        // (D-2 ревью S-057): фокус в поле запроса, поле редактора не едет.
        val text = buildString { for (i in 0 until 200) append("* line $i\n") }
        setFindRouteContent(text)
        emacsFocusAndHome()
        repeat(2) { pressKey(AndroidKeyEvent.KEYCODE_V, AndroidKeyEvent.META_CTRL_ON) }
        composeRule.waitForIdle()

        // C-s открывает панель поиска и уводит фокус в поле запроса.
        pressKey(AndroidKeyEvent.KEYCODE_S, AndroidKeyEvent.META_CTRL_ON)
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithTag("editor-find-bar").fetchSemanticsNodes().isNotEmpty()
        }

        val before = fieldGeometry().scroll
        pressKey(AndroidKeyEvent.KEYCODE_L, AndroidKeyEvent.META_CTRL_ON)
        composeRule.waitForIdle()
        assertEquals(
            "C-l при открытой панели поиска не должен прокручивать поле",
            before,
            fieldGeometry().scroll,
            0.5f,
        )
    }

    // ------------------------------------------------------------------
    // S-058 FR-6 (T-313): M-s o — occur из Emacs
    // ------------------------------------------------------------------

    private fun editorFieldText(): String =
        composeRule.onNodeWithTag("editor-text").fetchSemanticsNode()
            .config[SemanticsProperties.EditableText].text

    @Test
    fun metaS_o_opensOccur_hardwarePath_nothingIsInserted() {
        // Аппаратная клавиатура: Alt+s, затем `o` — оба key-события; диалог
        // occur открыт, буфер без `s`/`o`.
        val controller = OccurController()
        composeRule.setContent {
            AndromacsTheme {
                EditorRoute(
                    relativePath = "todo.org",
                    repository = FakeRouteRepository("ab\ncd\n"),
                    saveRepository = FakeRouteSaveRepository(),
                    bufferRegistry = BufferRegistry(),
                    onBack = {},
                    occurController = controller,
                )
            }
        }
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithTag("editor-text").fetchSemanticsNodes().isNotEmpty()
        }
        emacsFocusAndHome()

        pressKey(AndroidKeyEvent.KEYCODE_S, AndroidKeyEvent.META_ALT_ON)
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag("occur-input").fetchSemanticsNodes().apply {
            assertTrue("один M-s диалог не открывает", isEmpty())
        }
        assertEquals("ab\ncd\n", editorFieldText())

        pressKey(AndroidKeyEvent.KEYCODE_O)
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithTag("occur-input").fetchSemanticsNodes().isNotEmpty()
        }
        // Диалог закрываем контроллером (как «Назад»).
        composeRule.runOnUiThread { controller.close() }
        composeRule.waitForIdle()
        assertEquals("буквы префикса в буфер не попали", "ab\ncd\n", editorFieldText())
    }

    @Test
    fun metaS_otherKey_isAbsorbed_nothingIsInserted() {
        // M-s x — «undefined key»: символ поглощён, occur не открывается,
        // следующая буква — обычный ввод.
        composeRule.setContent {
            AndromacsTheme {
                EditorRoute(
                    relativePath = "todo.org",
                    repository = FakeRouteRepository("ab\ncd\n"),
                    saveRepository = FakeRouteSaveRepository(),
                    bufferRegistry = BufferRegistry(),
                    onBack = {},
                    occurController = OccurController(),
                )
            }
        }
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithTag("editor-text").fetchSemanticsNodes().isNotEmpty()
        }
        emacsFocusAndHome()
        pressKey(AndroidKeyEvent.KEYCODE_S, AndroidKeyEvent.META_ALT_ON)
        pressKey(AndroidKeyEvent.KEYCODE_X)
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag("occur-input").fetchSemanticsNodes().apply {
            assertTrue("после M-s x occur не открывается", isEmpty())
        }
        assertEquals("ab\ncd\n", editorFieldText())
        pressKey(AndroidKeyEvent.KEYCODE_X)
        composeRule.waitForIdle()
        assertEquals("ввод снова обычный", "xab\ncd\n", editorFieldText())
    }

    @Test
    fun metaS_o_opensOccur_imePath_absorbedLetterDoesNotLinger() {
        // Unexpected Keyboard: Alt+s — key-событие, `o` — IME-коммит. Вторая
        // буква не вставляется и не «зависает» во внутреннем состоянии поля:
        // следующий ввод не приносит её с собой.
        val controller = OccurController()
        composeRule.setContent {
            AndromacsTheme {
                EditorRoute(
                    relativePath = "todo.org",
                    repository = FakeRouteRepository("ab\ncd\n"),
                    saveRepository = FakeRouteSaveRepository(),
                    bufferRegistry = BufferRegistry(),
                    onBack = {},
                    occurController = controller,
                )
            }
        }
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithTag("editor-text").fetchSemanticsNodes().isNotEmpty()
        }
        emacsFocusAndHome()

        pressKey(AndroidKeyEvent.KEYCODE_S, AndroidKeyEvent.META_ALT_ON)
        composeRule.onNodeWithTag("editor-text").performTextInput("o")
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithTag("occur-input").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.runOnUiThread { controller.close() }
        composeRule.waitForIdle()
        assertEquals("ab\ncd\n", editorFieldText())

        // Поглощённый символ не «всплывает» со следующим вводом.
        pressKey(AndroidKeyEvent.KEYCODE_S, AndroidKeyEvent.META_ALT_ON)
        composeRule.onNodeWithTag("editor-text").performTextInput("x")
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag("occur-input").fetchSemanticsNodes().apply {
            assertTrue(isEmpty())
        }
        assertEquals("ab\ncd\n", editorFieldText())
        composeRule.onNodeWithTag("editor-text").performTextInput("z")
        composeRule.waitForIdle()
        assertEquals("zab\ncd\n", editorFieldText())
    }

    @Test
    fun keyHostHook_performKeyInput_runsEditorCommand() {
        // S-060 FR-11 (T-330): редактор регистрирует контроллер в
        // KeyHostRegistry без KeyHostView (BasicTextField остаётся
        // владельцем ввода, FR-7); инъекция KeyInput — команда EDITOR-режима.
        setRouteContent("ab\ncd\n")
        emacsFocusAndHome()
        performKeyInput(KeyCode.F, ctrl = true)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("editor-text").performTextInput("X")
        composeRule.onNodeWithTag("editor-text").assertTextContains("aXb\ncd", substring = true)
    }

    @Test
    fun metaS_ctrlG_runsKeyboardQuit_nextKeyIsNormalInput() {
        // T-330: C-g глобален — префикс M-s его обходит (прежде MetaPrefix
        // глотал её как «undefined key», паритет Emacs): после C-g
        // повторный `o` — обычный ввод, occur не открывается.
        composeRule.setContent {
            AndromacsTheme {
                EditorRoute(
                    relativePath = "todo.org",
                    repository = FakeRouteRepository("ab\ncd\n"),
                    saveRepository = FakeRouteSaveRepository(),
                    bufferRegistry = BufferRegistry(),
                    onBack = {},
                    occurController = OccurController(),
                )
            }
        }
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithTag("editor-text").fetchSemanticsNodes().isNotEmpty()
        }
        emacsFocusAndHome()
        pressKey(AndroidKeyEvent.KEYCODE_S, AndroidKeyEvent.META_ALT_ON)
        pressKey(AndroidKeyEvent.KEYCODE_G, AndroidKeyEvent.META_CTRL_ON)
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag("occur-input").fetchSemanticsNodes().apply {
            assertTrue("C-g во время префикса не открывает occur", isEmpty())
        }
        pressKey(AndroidKeyEvent.KEYCODE_O)
        composeRule.waitForIdle()
        assertEquals("префикс умер — обычный ввод", "oab\ncd\n", editorFieldText())
    }

    @Test
    fun ctrlXCtrlS_dispatchesSaveLikeTheButton() {
        // T-370 (dogfood M85 п.7): C-x C-s вызывает тот же save-pipeline,
        // что кнопка top bar и M-x save-buffer (счётчик репозитория = 1).
        val save = FakeRouteSaveRepository()
        setRouteContent("* TODO Task\nBody\n", saveRepository = save)
        emacsFocusAndHome()
        pressKey(AndroidKeyEvent.KEYCODE_X, AndroidKeyEvent.META_CTRL_ON)
        pressKey(AndroidKeyEvent.KEYCODE_S, AndroidKeyEvent.META_CTRL_ON)
        composeRule.waitForIdle()
        composeRule.runOnIdle { assertEquals(1, save.calls) }
    }
}
