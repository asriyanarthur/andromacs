package com.example.andromacs.feature.editor

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.andromacs.R
import com.example.andromacs.feature.buffer.BufferRegistry
import com.example.andromacs.feature.occur.OccurController
import com.example.andromacs.ui.theme.AndromacsTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Поиск и замена в буфере: occur-хук (S-041 FR-O2), панель isearch
 * (S-043 FR-5), query-replace и вход из outline (S-044).
 *
 * Выделен из монолитного `EditorScreenTest` (T-337, 2026-12-08): тела
 * тестов перенесены дословно.
 */
@RunWith(AndroidJUnit4::class)
class EditorFindReplaceTest : EditorScreenTestBase() {
    // ------------------------------------------------------------------
    // Occur launch hook (S-041 FR-O2, T-239)
    // ------------------------------------------------------------------

    @Test
    fun occurScan_includesUnsavedEdits() {
        // Occur ищет в БУФЕРЕ VM, не в файле: несохранённая правка попадает
        // в корпус (FR-O2, AC-2); dirty-скан хранит null-ревизию (FR-O6).
        val registry = BufferRegistry()
        val controller = OccurController()
        composeRule.setContent {
            AndromacsTheme {
                EditorRoute(
                    relativePath = "todo.org",
                    repository = FakeRouteRepository("* TODO Task\nBody\n"),
                    saveRepository = FakeRouteSaveRepository(),
                    bufferRegistry = registry,
                    onBack = {},
                    occurController = controller,
                )
            }
        }
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithTag("editor-text").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.runOnUiThread {
            registry.editor("todo.org")?.onTextChanged("* TODO Task\nzzfresh unsaved\n")
        }
        composeRule.waitForIdle()
        assertTrue(registry.editor("todo.org")?.isDirty == true)

        composeRule.runOnUiThread { controller.open() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("occur-input").performTextInput("zzfresh")
        composeRule.onNodeWithTag("occur-run").performClick()
        composeRule.waitUntil(5000) { registry.occur.value != null }

        assertEquals(listOf(1), registry.occur.value?.matches?.map { it.line })
        assertNull(registry.occur.value?.sourceRevision)
    }

    // ------------------------------------------------------------------
    // Inplace-поиск буфера (S-043 FR-5, T-254)
    // ------------------------------------------------------------------

    private fun openEditorFindViaMx() {
        openPalette()
        composeRule.onNodeWithTag("mx-input").performTextInput("isearch")
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithTag("mx-item-isearch-forward", useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("mx-item-isearch-forward", useUnmergedTree = true).performClick()
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithTag("editor-find-bar").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun editorFind_mxIsearchOpensPanel_counterAndCyclicNavigation() {
        // «door» встречается дважды (регистронезависимо): заголовок и тело.
        setFindRouteContent("* TODO Door handle\nthe door falls\n")
        openEditorFindViaMx()
        composeRule.onNodeWithTag("editor-find-count").assertTextEquals("0/0")

        composeRule.onNodeWithTag("editor-find-input").performClick()
        composeRule.onNodeWithTag("editor-find-input").performTextInput("door")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("editor-find-count").assertTextEquals("1/2")

        composeRule.onNodeWithTag("editor-find-next").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("editor-find-count").assertTextEquals("2/2")
        // Циклически: 2/2 → 1/2.
        composeRule.onNodeWithTag("editor-find-next").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("editor-find-count").assertTextEquals("1/2")
    }

    @Test
    fun editorFind_regexToggleAndError() {
        setFindRouteContent("* TODO Door handle\nthe door falls\n")
        openEditorFindViaMx()
        composeRule.onNodeWithTag("editor-find-input").performClick()
        composeRule.onNodeWithTag("editor-find-input").performTextInput("do+r")
        composeRule.waitForIdle()
        // Подстрока «do+r» буквально не встречается → 0/0.
        composeRule.onNodeWithTag("editor-find-count").assertTextEquals("0/0")
        // Regex-режим: «do+r» матчит «door» тела (регистрозависимо, Java) → 1/1.
        composeRule.onNodeWithTag("editor-find-mode").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("editor-find-count").assertTextEquals("1/1")
        // Некорректный regex — ошибка в панель, счётчик 0/0, текст цел.
        composeRule.onNodeWithTag("editor-find-input").performTextClearance()
        composeRule.onNodeWithTag("editor-find-input").performTextInput("[unclosed")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("editor-find-error").assertIsDisplayed()
        composeRule.onNodeWithTag("editor-find-count").assertTextEquals("0/0")
        composeRule.onNodeWithTag("editor-text").assertTextContains("Door handle", substring = true)
    }

    @Test
    fun editorFind_backClosesPanelFirst() {
        setFindRouteContent("* TODO Door handle\nthe door falls\n")
        openEditorFindViaMx()
        composeRule.onNodeWithTag("editor-find-input").performClick()
        composeRule.onNodeWithTag("editor-find-input").performTextInput("door")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("editor-find-count").assertTextEquals("1/2")

        // «Назад» закрывает панель (CloseFindPanel), редактор остаётся. IME
        // потребляет первый «Назад» — гасим клавиатуру, затем закрываем панель.
        Espresso.closeSoftKeyboard()
        Espresso.pressBack()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("editor-find-bar").assertDoesNotExist()
        composeRule.onNodeWithTag("editor-text").assertIsDisplayed()
    }

    @Test
    fun editorFind_dirtyBufferTextIsSearched() {
        // Корпус — живой буфер (editableText), dirty-правки входят в поиск.
        val dirty = buffer.withEditableText("* TODO Task\nzzfresh unsaved\n")
        composeRule.setContent {
            val findOpen = remember { mutableStateOf(true) }
            AndromacsTheme {
                EditorScreen(
                    relativePath = "todo.org",
                    state = EditorState.Loaded(dirty),
                    findPanelOpen = findOpen.value,
                    onOpenFindPanel = { findOpen.value = true },
                    onCloseFindPanel = { findOpen.value = false },
                )
            }
        }
        composeRule.onNodeWithTag("editor-find-input").performClick()
        composeRule.onNodeWithTag("editor-find-input").performTextInput("zzfresh")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("editor-find-count").assertTextEquals("1/1")
    }

    @Test
    fun editorFind_matchOutsideWindow_shiftsWindowToMatch() {
        // S-029: буфер > 150 KiB → окно в начале файла; матч «marker» далеко
        // за окном — поиск сдвигает окно к строке матча (VM.jumpToLine).
        val text = buildString {
            for (i in 0 until 12000) append("filler line $i with extra padding text\n")
            append("* marker target\n")
        }
        setFindRouteContent(text)
        openEditorFindViaMx()
        composeRule.onNodeWithTag("editor-find-input").performClick()
        composeRule.onNodeWithTag("editor-find-input").performTextInput("marker")
        composeRule.waitForIdle()
        // Матч найден по всему буферу (счётчик 1/1) — до сдвига окна.
        composeRule.onNodeWithTag("editor-find-count").assertTextEquals("1/1")
        // Окно S-029 сдвинулось к строке матча — marker появился в поле.
        composeRule.waitUntil(15000) {
            composeRule.onAllNodesWithText("marker", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("editor-text").assertTextContains("marker", substring = true)
    }

    @Test
    fun editorFind_lastMatchInTheDocument_isVisible_atTheEnd() {
        // T-262 круг 2 (dogfood): матч у КОНЦА документа. До T-387 поле имело
        // прокручиваемый нижний отступ под панелью поиска, и матч вставал на
        // ~10% верха. С внутренним `ScrollState` поля отступ `decorator`
        // статичен — после последней строки места нет, и матч клампится краем:
        // дефолт B [OQ-S066-3] (временная регрессия S-043 FR-5 до решения
        // владельца). Здесь проверяется то, что дефолт обязана держать:
        // матч ПОСЛЕДНЕЙ строки виден — доводка прокрутила к концу текста, а
        // не оставила его под клампингом в середине.
        val lines = (0 until 120).map { if (it == 119) "last marker" else "* line $it" }
        setFindRouteContent(lines.joinToString("\n") + "\n")
        openEditorFindViaMx()
        composeRule.onNodeWithTag("editor-find-input").performClick()
        composeRule.onNodeWithTag("editor-find-input").performTextInput("marker")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("editor-find-count").assertTextEquals("1/1")
        composeRule.waitForIdle()

        val node = composeRule.onNodeWithTag("editor-text").fetchSemanticsNode()
        // Геометрия поля в тесте непостоянна (IME панорамирует/меняет окно,
        // boundsInRoot обрезан видимой частью) — поэтому проверяем инварианты,
        // не зависящие от абсолютной высоты viewport: скролл стоит на конце
        // текста (клампинг дефолта B), и последняя строка с матчем видима.
        val visibleHeight = node.boundsInRoot.height
        val scrollRange = node.config[SemanticsProperties.VerticalScrollAxisRange]
        val scroll = scrollRange.value()
        val maxScroll = scrollRange.maxValue()
        val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        node.config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult]
            .action?.invoke(layouts)
        val layout = layouts.first()
        val text = layout.layoutInput.text
        val matchLine = layout.getLineForOffset(text.lastIndexOf("marker").coerceAtLeast(0))
        assertEquals("дефолт B: матч у конца документа клампится краем текста", maxScroll, scroll, 1f)
        // За финальным `\n` layout держит ещё одну, пустую строку.
        val lastTextLine = layout.lineCount - if (text.lastOrNull() == '\n') 2 else 1
        assertEquals("последняя строка документа", lastTextLine, matchLine)
        // Отступы `decorator` входят в высоту узла, но не в вьюпорт (T-387).
        val padding = with(composeRule.density) { EditorContentPadding.toPx() }
        val viewportHeight = visibleHeight - 2 * padding
        val matchBottom = layout.getLineBottom(matchLine) - scroll
        assertTrue(
            "матч виден: низ строки $matchBottom в вьюпорте высотой $viewportHeight " +
                "(над ним — только пустая строка за финальным переносом)",
            matchBottom in 0f..viewportHeight && viewportHeight - matchBottom <= lineHeight(layout),
        )
    }

    /** Высота строки с матчем (за финальным `\n` layout держит пустую строку). */
    private fun lineHeight(layout: androidx.compose.ui.text.TextLayoutResult): Float =
        layout.getLineBottom(0) - layout.getLineTop(0)

    // ------------------------------------------------------------------
    // Query-replace буфера (S-044 FR-R1, T-256)
    // ------------------------------------------------------------------

    @Test
    fun queryReplace_literalConfirm_replacesEachMatch_undoRestoresOneByOne() {
        // Курсор whole-file режима в конце текста → wrap к первому матчу.
        setRouteContent("* TODO door handle\nthe door falls\n")
        openReplaceViaMx("query-replace", "mx-item-query-replace")
        fillReplaceDialog("door", "window")
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithTag("replace-confirm").fetchSemanticsNodes().isNotEmpty()
        }
        // Wrap-пометка и подсветка текущего матча; текст ещё не менялся.
        composeRule.onNodeWithTag("replace-info").assertTextContains("с начала буфера", substring = true)
        composeRule.onNodeWithTag("editor-text").assertTextContains("door handle", substring = true)

        composeRule.onNodeWithTag("replace-confirm").performClick()
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithText("window handle", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("editor-text").assertTextContains("the door falls", substring = true)

        composeRule.onNodeWithTag("replace-confirm").performClick()
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithText("the window falls", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        // Обход исчерпан: панель ушла, отчёт «Заменено: 2».
        composeRule.onNodeWithTag("replace-confirm").assertDoesNotExist()
        composeRule.onNodeWithTag("replace-done").assertTextEquals("Заменено: 2")

        // Undo откатывает ПО ОДНОЙ замене (AC-2).
        composeRule.onNodeWithTag("editor-undo").performClick()
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithText("the door falls", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("editor-text").assertTextContains("window handle", substring = true)
        composeRule.onNodeWithTag("editor-undo").performClick()
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithText("door handle", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("editor-save").assertIsNotEnabled()
    }

    @Test
    fun queryReplace_regexpError_shownBeforeStart_textUntouched() {
        setRouteContent("* TODO Door handle\nthe door falls\n")
        openReplaceViaMx("query-replace-regexp", "mx-item-query-replace-regexp")
        fillReplaceDialog("[unclosed", "x")
        // Ошибка компиляции — В ДИАЛОГЕ до начала обхода (FR-R1.4): диалог
        // остаётся, панели подтверждения нет, текст не изменился.
        composeRule.onNodeWithTag("replace-error").assertIsDisplayed()
        composeRule.onNodeWithTag("replace-input").assertIsDisplayed()
        composeRule.onNodeWithTag("replace-confirm").assertDoesNotExist()
        composeRule.onNodeWithTag("editor-text").assertTextContains("Door handle", substring = true)
        composeRule.onNodeWithTag("editor-save").assertIsNotEnabled()
    }

    @Test
    fun queryReplace_skipAndStop_keepAppliedAndReportCount() {
        setRouteContent("cat cat cat\n")
        openReplaceViaMx("query-replace", "mx-item-query-replace")
        fillReplaceDialog("cat", "dog")
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithTag("replace-confirm").fetchSemanticsNodes().isNotEmpty()
        }
        // Пропуск (n): первый матч (wrap от курсора в конце) не заменён.
        composeRule.onNodeWithTag("replace-skip").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("replace-info").assertTextContains("Заменено: 0", substring = true)
        composeRule.onNodeWithTag("editor-text").assertTextContains("cat cat cat", substring = true)

        composeRule.onNodeWithTag("replace-confirm").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("replace-info").assertTextContains("Заменено: 1", substring = true)
        // Стоп (q): применённое остаётся, сессия закрыта с отчётом.
        composeRule.onNodeWithTag("replace-stop").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("replace-confirm").assertDoesNotExist()
        composeRule.onNodeWithTag("replace-done").assertTextEquals("Заменено: 1")
        composeRule.onNodeWithTag("editor-text").assertTextContains("cat dog cat", substring = true)
    }

    @Test
    fun queryReplace_all_replacesRemainingWithoutConfirmations() {
        setRouteContent("cat cat\n")
        openReplaceViaMx("query-replace", "mx-item-query-replace")
        fillReplaceDialog("cat", "dog")
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithTag("replace-all").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("replace-all").performClick()
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithText("dog dog", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("replace-confirm").assertDoesNotExist()
        composeRule.onNodeWithTag("replace-done").assertTextEquals("Заменено: 2")
        // «Все» — серия undo-шагов: один undo возвращает один матч
        // (wrap-порядок: заменены 0, затем 4; undo откатывает последний).
        composeRule.onNodeWithTag("editor-undo").performClick()
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithText("dog cat", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun queryReplace_matchOutsideWindow_shiftsWindowToMatch() {
        // S-029: буфер > 150 KiB; матч «marker» далеко за окном — сессия
        // сдвигает окно к строке матча (инфраструктура T-254).
        val text = buildString {
            for (i in 0 until 12000) append("filler line $i with extra padding text\n")
            append("* marker target\n")
        }
        setRouteContent(text)
        openReplaceViaMx("query-replace", "mx-item-query-replace")
        fillReplaceDialog("marker", "found")
        composeRule.waitUntil(15000) {
            composeRule.onAllNodesWithTag("replace-confirm").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitUntil(15000) {
            composeRule.onAllNodesWithText("marker", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("editor-text").assertTextContains("marker", substring = true)
        composeRule.onNodeWithTag("replace-confirm").performClick()
        composeRule.waitUntil(15000) {
            composeRule.onAllNodesWithText("found target", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("editor-text").assertTextContains("found target", substring = true)
    }

    // ------------------------------------------------------------------
    // Вход из outline: автодиалог замены (S-044 FR-R4, T-265)
    // ------------------------------------------------------------------

    @Test
    fun initialReplaceRegex_literal_opensDialogOnce_cancelKeepsText() {
        setRouteContent("door handle\nthe door falls\n", initialReplaceRegex = false)
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithTag("replace-input").fetchSemanticsNodes().isNotEmpty()
        }
        // Литеральный режим — заголовок диалога без «(regex)».
        composeRule.onNodeWithText(context.getString(R.string.replace_input_title))
            .assertIsDisplayed()

        // Отмена: редактор открыт, текст не изменён, буфер чист (без автосейва).
        composeRule.onNodeWithText(context.getString(R.string.editor_date_picker_cancel))
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("replace-input").assertDoesNotExist()
        composeRule.onNodeWithTag("editor-text").assertTextContains("the door falls", substring = true)
        composeRule.onNodeWithTag("editor-save").assertIsNotEnabled()

        // Одноразовый флаг: рекомпозиция не открывает диалог заново.
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("replace-input").assertDoesNotExist()
    }

    @Test
    fun initialReplaceRegex_regexp_opensRegexpDialog() {
        setRouteContent("door handle\n", initialReplaceRegex = true)
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithTag("replace-input").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(context.getString(R.string.replace_input_title_regex))
            .assertIsDisplayed()
    }

    @Test
    fun editorEntryWithoutInitialReplaceRegex_doesNotOpenDialog() {
        setRouteContent("door handle\n")
        composeRule.onNodeWithTag("editor-text").assertIsDisplayed()
        composeRule.onNodeWithTag("replace-input").assertDoesNotExist()
    }

    @Test
    fun initialStartLine_positionsCursorForTheReplaceTraversal() {
        // Курсор на строке 1 («bbb»): матч впереди — обход без wrap-пометки.
        // Если бы позиционирование не применилось (курсор в конце текста),
        // сессия нашла бы «bbb» только через wrap.
        setRouteContent("aaa\nbbb\nccc\n", initialStartLine = 1, initialReplaceRegex = false)
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithTag("replace-input").fetchSemanticsNodes().isNotEmpty()
        }
        fillReplaceDialog("bbb", "zzz")
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithTag("replace-confirm").fetchSemanticsNodes().isNotEmpty()
        }
        val info = composeRule.onNodeWithTag("replace-info")
            .fetchSemanticsNode()
            .config[SemanticsProperties.Text]
            .joinToString("\n") { text -> text.text }
        assertTrue("нет wrap-пометки: $info", !info.contains("с начала буфера"))
        composeRule.onNodeWithTag("replace-confirm").performClick()
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithText("aaa\nzzz\nccc", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
    }
}
