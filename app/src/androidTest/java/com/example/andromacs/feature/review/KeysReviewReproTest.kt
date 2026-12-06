@file:OptIn(ExperimentalTestApi::class)

package com.example.andromacs.feature.review

import android.content.ClipData
import android.content.ClipboardManager
import android.os.ParcelFileDescriptor
import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performKeyPress
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.io.save.SaveErrorCode
import com.example.andromacs.core.io.save.SaveOutcome
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.logging.EventLog
import com.example.andromacs.core.logging.LogRecord
import com.example.andromacs.core.parser.AgendaDateKind
import com.example.andromacs.core.parser.AgendaEntry
import com.example.andromacs.core.parser.AgendaGroups
import com.example.andromacs.core.parser.OrgDocument
import com.example.andromacs.core.parser.OrgParseConfig
import com.example.andromacs.core.parser.OutlineTree
import com.example.andromacs.core.parser.RustOrgParserEngine
import com.example.andromacs.core.parser.SearchMatchKind
import com.example.andromacs.core.parser.SearchResult
import com.example.andromacs.feature.agenda.AgendaCursor
import com.example.andromacs.feature.agenda.AgendaLayout
import com.example.andromacs.feature.agenda.AgendaLayoutItem
import com.example.andromacs.feature.agenda.AgendaScreen
import com.example.andromacs.feature.agenda.AgendaUiState
import com.example.andromacs.feature.buffer.BufferRegistry
import com.example.andromacs.feature.buffer.ClocktableSnapshot
import com.example.andromacs.feature.clocktable.ClocktableScreen
import com.example.andromacs.feature.editor.EditorDocumentRepository
import com.example.andromacs.feature.editor.EditorLoadResult
import com.example.andromacs.feature.editor.EditorRoute
import com.example.andromacs.feature.editor.EditorSaveRepository
import com.example.andromacs.feature.occur.OccurController
import com.example.andromacs.feature.outline.OutlineScreen
import com.example.andromacs.feature.outline.OutlineState
import com.example.andromacs.feature.search.SearchScreen
import com.example.andromacs.feature.search.SearchUiState
import com.example.andromacs.feature.versions.VersionContentState
import com.example.andromacs.feature.versions.VersionItem
import com.example.andromacs.feature.versions.VersionViewScreen
import com.example.andromacs.ui.keys.focusScreenKeys
import com.example.andromacs.ui.keys.pressScreenKey
import com.example.andromacs.ui.keys.verticalScrollValue
import com.example.andromacs.ui.list.ListCursor
import com.example.andromacs.ui.theme.AndromacsTheme
import java.time.LocalDate
import kotlin.math.abs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Репродюсеры независимого ревью M79–M80 — клавиатурный слой S-058/S-059,
 * диапазон `7bde79b..7adec54` (T-311, T-316, T-312, T-313). Отчёт:
 * `docs/reviews/M79-M80-keys-isearch-review.md`.
 *
 * Каждый тест `dN_*` утверждает поведение **по спеке/контракту**, а не текущий
 * код: красный прогон = дефект D-N воспроизведён, зелёный после правки = закрыт.
 * Тесты `control_*` — зелёные опорные точки (проверка самого метода измерения);
 * они остаются в наборе как регрессионные guard'ы.
 */
@RunWith(AndroidJUnit4::class)
class KeysReviewReproTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private val today = LocalDate.of(2026, 3, 10)

    @Before
    fun resetLog() {
        AppLog.install(EventLog())
    }

    /** Тестовый хост не присылает IME-инсеты: гасим клавиатуру после каждого теста. */
    @After
    fun closeSoftKeyboard() {
        composeRule.mainClock.autoAdvance = true
        runCatching { Espresso.closeSoftKeyboard() }
        runCatching { composeRule.waitForIdle() }
    }

    private fun exists(tag: String, unmerged: Boolean = false): Boolean =
        composeRule.onAllNodesWithTag(tag, useUnmergedTree = unmerged)
            .fetchSemanticsNodes().isNotEmpty()

    private fun waitTag(tag: String, timeout: Long = 5_000): Boolean = try {
        composeRule.waitUntil(timeout) { exists(tag) }
        true
    } catch (_: ComposeTimeoutException) {
        false
    }

    private fun textOf(tag: String): String =
        composeRule.onNodeWithTag(tag).fetchSemanticsNode()
            .config[SemanticsProperties.Text].joinToString("") { it.text }

    private fun typedText(tag: String): String =
        composeRule.onNodeWithTag(tag).fetchSemanticsNode()
            .config[SemanticsProperties.EditableText].text

    /** `Ctrl`/`Alt` + [key] на узле [tag] — как нажатие при фокусе в этом поле. */
    private fun pressOn(tag: String, key: Key, ctrl: Boolean = false, alt: Boolean = false) {
        composeRule.onNodeWithTag(tag).performKeyInput {
            if (ctrl) keyDown(Key.CtrlLeft)
            if (alt) keyDown(Key.AltLeft)
            keyDown(key)
            keyUp(key)
            if (alt) keyUp(Key.AltLeft)
            if (ctrl) keyUp(Key.CtrlLeft)
        }
        composeRule.waitForIdle()
    }

    /** `Ctrl`/`Alt` + [key] через корень — путь фокуса, как у реальной клавиатуры. */
    private fun pressRoot(key: Key, ctrl: Boolean = false, alt: Boolean = false, settle: Boolean = true) {
        composeRule.onRoot().performKeyInput {
            if (ctrl) keyDown(Key.CtrlLeft)
            if (alt) keyDown(Key.AltLeft)
            keyDown(key)
            keyUp(key)
            if (alt) keyUp(Key.AltLeft)
            if (ctrl) keyUp(Key.CtrlLeft)
        }
        if (settle) composeRule.waitForIdle()
    }

    /** Системная клавиатура сейчас показана? (`dumpsys input_method`, `mInputShown`). */
    private fun imeShown(): String {
        val descriptor = InstrumentationRegistry.getInstrumentation().uiAutomation
            .executeShellCommand("dumpsys input_method")
        val text = ParcelFileDescriptor.AutoCloseInputStream(descriptor).bufferedReader().readText()
        return text.lineSequence().firstOrNull { it.trim().startsWith("mInputShown=") }
            ?.trim() ?: "mInputShown=<no line>"
    }

    private fun agendaKeyCommands(): List<String> =
        AppLog.log.recentRecords()
            .filterIsInstance<LogRecord.Event>()
            .filter { it.name == "ui.agenda.key" }
            .mapNotNull { it.attributes["command"] }

    private fun setClipboard(text: String) {
        context.getSystemService(ClipboardManager::class.java)
            .setPrimaryClip(ClipData.newPlainText("", text))
    }

    private fun focused(tag: String): Boolean {
        val node = composeRule.onAllNodesWithTag(tag, useUnmergedTree = true)
            .fetchSemanticsNodes().firstOrNull() ?: return false
        return node.config.contains(SemanticsProperties.Focused) &&
            node.config[SemanticsProperties.Focused]
    }

    // ======================================================================
    // Просмотр версии: harness
    // ======================================================================

    private val versionItem = VersionItem(
        hash = "0123456789abcdef",
        shortHash = "0123456",
        timeMillis = 0L,
        message = "commit",
        dateText = "06.12.2026 12:00",
    )

    private fun setVersion(text: String, focusHiddenField: Boolean = true) {
        var findOpen by mutableStateOf(false)
        composeRule.setContent {
            AndromacsTheme {
                VersionViewScreen(
                    relativePath = "notes.org",
                    content = VersionContentState.Loaded(versionItem, text),
                    findPanelOpen = findOpen,
                    onOpenFindPanel = { findOpen = true },
                    onCloseFindPanel = { findOpen = false },
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("version-view").assertIsDisplayed()
        if (focusHiddenField) composeRule.focusScreenKeys()
    }

    // ---- D-1. M-x isearch-forward в палитре версии — мёртвая команда --------

    @Test
    fun d1_version_mxIsearchForward_opensTheFindPanel() {
        // Контракт T-316 п.6: палитра версии = isearch + буферные команды;
        // S-058 FR-8: в палитре только применимые команды. Выбор isearch в M-x
        // открывает мини-панель поиска (то же, что C-s).
        setVersion("* Headline one\nbody alpha\n")
        composeRule.pressScreenKey(Key.X, alt = true)
        assertTrue("палитра версии открылась", waitTag("mx-sheet"))
        composeRule.onNodeWithTag("mx-item-isearch-forward", useUnmergedTree = true).performClick()
        composeRule.waitForIdle()
        val opened = waitTag("version-find-panel", 2_000)
        assertTrue(
            "D-1: M-x isearch-forward на снимке версии обязан открыть панель поиска; " +
                "панель не открылась (mx-sheet закрыт=${!exists("mx-sheet")})",
            opened,
        )
        composeRule.onNodeWithTag("version-find-panel").assertIsDisplayed()
    }

    // ---- D-8. Тап по снимку не поднимает экранную клавиатуру -----------------

    /** Опорная точка: скрытое IME-поле слоя клавиатуру поднимает (метод верен). */
    @Test
    fun control_version_hiddenImeField_raisesTheOnScreenKeyboard() {
        setVersion("* Headline one\nbody alpha\n", focusHiddenField = false)
        assertTrue("до тапа клавиатуры нет: ${imeShown()}", !imeShown().endsWith("true"))
        composeRule.focusScreenKeys()
        composeRule.mainClock.advanceTimeBy(1_500)
        Thread.sleep(1_200)
        assertTrue(
            "контроль: фокус скрытого IME-поля показывает клавиатуру; ${imeShown()}",
            imeShown().endsWith("true"),
        )
    }

    @Test
    fun d8_version_tapOnTheSnapshot_raisesTheOnScreenKeyboard() {
        // S-058 FR-2: «Клавиатура в read-only показывается по тапу по контенту»;
        // §7: тап ставит point. На телефоне без физической клавиатуры это
        // единственный вход в клавиши снимка (C-SPC/M-w/C-v/Alt+x).
        setVersion("* Headline one\nbody alpha\n", focusHiddenField = false)
        composeRule.onNodeWithTag("version-view").performClick()
        composeRule.mainClock.advanceTimeBy(1_500)
        Thread.sleep(1_200)
        assertTrue(
            "D-8: тап по снимку версии поднимает экранную клавиатуру (FR-2); ${imeShown()}",
            imeShown().endsWith("true"),
        )
    }

    /** Опорная точка: страницы снимка начинаются с целой строки (ScrollState-путь). */
    @Test
    fun control_version_afterPage_theTopLineIsWhole() {
        val text = (0 until 120).joinToString("") { "line %03d\n".format(it) }
        setVersion(text)
        val padTopPx = 8f * composeRule.density.density
        val cuts = mutableListOf<Int>()
        repeat(5) {
            composeRule.pressScreenKey(Key.V, ctrl = true)
            composeRule.waitForIdle()
            val node = composeRule.onNodeWithTag("version-view").fetchSemanticsNode()
            val layouts = mutableListOf<TextLayoutResult>()
            node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
            val layout = layouts.first()
            val scroll = node.config[SemanticsProperties.VerticalScrollAxisRange].value()
            var first = 0
            while (first < layout.lineCount && padTopPx + layout.getLineBottom(first) <= scroll) first++
            cuts += (scroll - (padTopPx + layout.getLineTop(first))).toInt()
        }
        assertTrue(
            "контроль: страницы снимка начинаются с целой строки (срез: $cuts)",
            cuts.all { it <= 1 },
        )
    }

    // ======================================================================
    // Outline: harness
    // ======================================================================

    private val outlineLines = listOf(
        "* TODO Fix the door handle [#A] :home:chore:",
        "SCHEDULED: <2026-03-01 Sun>",
        "The handle keeps falling off.",
        "** DONE Measure the screw size :home:",
        "M4 x 30 mm.",
        "* Проект :работа:",
    )

    private fun parseOutline(lines: List<String>): OrgDocument =
        RustOrgParserEngine.parseText(
            text = lines.joinToString("\n"),
            path = "todo.org",
            config = OrgParseConfig.DEFAULT,
        )

    @Composable
    private fun OutlineHarness(document: OrgDocument, rawText: String, listState: LazyListState) {
        AndromacsTheme {
            val rows = remember(document) { OutlineTree.flatten(document.roots, emptySet()) }
            var findOpen by remember { mutableStateOf(false) }
            OutlineScreen(
                relativePath = "todo.org",
                state = OutlineState.Loaded(document, rawText),
                onBack = {},
                rows = rows,
                findPanelOpen = findOpen,
                onOpenFindPanel = { findOpen = true },
                onCloseFindPanel = { findOpen = false },
                listState = listState,
            )
        }
    }

    private fun setOutline(
        lines: List<String> = outlineLines,
        listState: LazyListState = LazyListState(),
    ): LazyListState {
        composeRule.setContent { OutlineHarness(parseOutline(lines), lines.joinToString("\n"), listState) }
        composeRule.waitForIdle()
        return listState
    }

    private val longOutline: List<String> = (0 until 60).flatMap { listOf("* Headline $it", "body $it") }

    // ---- D-2. C-s/C-r при открытой панели «Найти» не листают матчи -----------

    @Test
    fun d2_outline_ctrlS_withOpenFindPanel_stepsToTheNextMatch_ctrlR_back() {
        // S-058 FR-5 + §8 («C-s при открытой панели — следующий/предыдущий
        // матч»), T-312 п.1/AC-2/dogfood 6: повторный C-s при вводе — следующий
        // матч, C-r — предыдущий. «home» в документе два раза.
        setOutline()
        composeRule.focusScreenKeys()
        composeRule.pressScreenKey(Key.S, ctrl = true)
        assertTrue("C-s открыл панель", waitTag("outline-find-bar"))
        composeRule.onNodeWithTag("outline-find-input").performTextInput("home")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("outline-find-count").assertTextEquals("1/2")

        // Фокус в поле панели (как после набора запроса): повторный C-s.
        pressOn("outline-find-input", Key.S, ctrl = true)
        val afterCtrlS = textOf("outline-find-count")
        assertTrue(
            "D-2: повторный C-s при открытой панели «Найти» — следующий матч " +
                "(S-058 §8, T-312 п.1); счётчик остался '$afterCtrlS'",
            afterCtrlS == "2/2",
        )
        pressOn("outline-find-input", Key.S, ctrl = true)
        // assertTextEquals(vararg) принимает только ожидаемые тексты: сообщение
        // первым аргументом делало ожидание «два текста» (правка формы теста).
        composeRule.onNodeWithTag("outline-find-count").assertTextEquals("1/2") // заворот на первый матч
        pressOn("outline-find-input", Key.R, ctrl = true)
        composeRule.onNodeWithTag("outline-find-count").assertTextEquals("2/2") // C-r — предыдущий матч
    }

    // ---- D-9. Страница списка: верхний край не доводится до целой строки -----

    @Test
    fun d9_outline_afterPage_theTopRowIsNotCut() {
        // T-311 п.3: «после пиксельной прокрутки верхний край доводится до
        // границы первой видимой строки»; dogfood 3: «верхняя строка всегда целая».
        val listState = setOutline(longOutline)
        composeRule.focusScreenKeys()
        val report = StringBuilder()
        repeat(6) {
            composeRule.pressScreenKey(Key.V, ctrl = true)
            settleScroll()
            composeRule.runOnIdle {
                val first = listState.layoutInfo.visibleItemsInfo.first()
                report.append("C-v: first=#${first.index} offset=${first.offset}px; ")
            }
        }
        composeRule.runOnIdle {
            val first = listState.layoutInfo.visibleItemsInfo.first()
            // Верхний видимый край — viewportStartOffset (−contentPadding.top:
            // контент в зоне отступа виден), а не offset 0. Строка целая, когда
            // её верх не выше края. (Правка по разбору D-9: исходное условие
            // `first.offset >= 0` считало краем offset 0.)
            assertTrue(
                "D-9: верхний край окна после страницы — с ЦЕЛОЙ строки; первая строка срезана " +
                    "на ${listState.layoutInfo.viewportStartOffset - first.offset}px сверху " +
                    "(viewportStartOffset=${listState.layoutInfo.viewportStartOffset}px, " +
                    "firstVisibleItemScrollOffset=${listState.firstVisibleItemScrollOffset}px). $report",
                first.offset >= listState.layoutInfo.viewportStartOffset,
            )
        }
    }

    // ---- D-10. Аппаратные клавиши: до тапа и после C-g слой мёртв ------------

    // Ждёт решения владельца (OQ-055, docs/OPEN-QUESTIONS.md): FR-2 требует
    // «focusable-корень», урок T-310 его запрещает (корень с `focusable()`
    // перехватывает системный «Назад»). Безопасная половина сделана: с
    // подключённой аппаратной клавиатурой держатель ввода получает фокус на
    // входе, после C-g и закрытия панели фокус возвращается ему. До решения
    // тест на «клавиши до первого тапа» на устройстве без аппаратной
    // клавиатуры выключен.
    @org.junit.Ignore("OQ-055: клавиши read-only экрана до первого тапа — ждёт решения владельца")
    @Test
    fun d10_outline_hardwareCtrlV_beforeAnyTap_scrollsTheList() {
        // S-058 FR-2: «Каждая из семи поверхностей имеет focusable-корень» —
        // аппаратные клавиши работают с входа на экран, без предварительного
        // тапа (тап нужен только для ЭКРАННОЙ клавиатуры).
        val listState = setOutline(longOutline)
        pressRoot(Key.V, ctrl = true)
        assertTrue(
            "D-10: аппаратный C-v работает до первого тапа (FR-2: focusable-корень); " +
                "firstVisibleItemIndex=${listState.firstVisibleItemIndex}",
            listState.firstVisibleItemIndex > 0,
        )
    }

    @Test
    fun d10_outline_hardwareCtrlS_afterCtrlG_reopensThePanel() {
        // T-312 п.1: «C-s при закрытой панели — открыть»; цель §2 — аппаратная
        // клавиатура с той же семантикой. После C-g (панель закрыта) следующий
        // аппаратный C-s обязан открыть панель снова — без лишнего тапа.
        setOutline()
        composeRule.focusScreenKeys()
        composeRule.pressScreenKey(Key.S, ctrl = true)
        assertTrue(waitTag("outline-find-bar"))
        composeRule.onNodeWithTag("outline-find-input").performTextInput("home")
        pressOn("outline-find-input", Key.G, ctrl = true)
        assertTrue("C-g закрыл панель", !exists("outline-find-bar"))

        pressRoot(Key.S, ctrl = true)
        assertTrue(
            "D-10: аппаратный C-s при закрытой панели снова её открывает (T-312 п.1); " +
                "после C-g фокус не вернулся держателю слоя (emacs-ime-field focused=" +
                "${focused("emacs-ime-field")})",
            waitTag("outline-find-bar", 2_000),
        )
    }

    /** Опорная точка: системная вставка C-v в поле панели работает в тестовом хосте. */
    @Test
    fun control_outline_ctrlV_inFindInput_pastes() {
        setOutline()
        composeRule.focusScreenKeys()
        composeRule.pressScreenKey(Key.S, ctrl = true)
        assertTrue(waitTag("outline-find-bar"))
        composeRule.onNodeWithTag("outline-find-input").performClick()
        setClipboard("zzq")
        pressOn("outline-find-input", Key.V, ctrl = true)
        composeRule.onNodeWithTag("outline-find-input").assertTextContains("zzq", substring = true)
    }

    // ======================================================================
    // D-3. Результаты поиска: C-v в поле запроса перехватывается слоем
    // ======================================================================

    private fun searchResults(count: Int = 80): List<SearchResult> =
        (0 until count).map { index ->
            SearchResult(
                filePath = "f$index.org",
                startLine = index + 1,
                headline = "Result $index",
                todoKeyword = "TODO",
                context = "",
                matchKind = SearchMatchKind.SUBSTRING,
            )
        }

    @Test
    fun d3_search_ctrlV_inTheQueryField_isPaste_notPage() {
        // S-058 FR-7 + §8: «C-v в поле запроса — системная вставка, не страница»;
        // T-311 п.5/dogfood 6.
        var state by mutableStateOf(SearchUiState(query = "result", results = searchResults()))
        setClipboard("zzq")
        composeRule.setContent {
            AndromacsTheme {
                SearchScreen(
                    state = state,
                    onQueryChanged = { state = state.copy(query = it) },
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.focusScreenKeys()
        composeRule.pressScreenKey(Key.V, ctrl = true)
        val paged = composeRule.verticalScrollValue("search-results")
        assertTrue("C-v у контента листает результаты: $paged", paged > 0.5f)

        // Фокус в поле запроса (как после C-s или тапа).
        composeRule.onNodeWithTag("search-input").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("search-input").assertIsFocused()
        val before = composeRule.verticalScrollValue("search-results")
        pressOn("search-input", Key.V, ctrl = true)
        val after = composeRule.verticalScrollValue("search-results")
        val pasted = state.query.contains("zzq")
        assertTrue(
            "D-3: C-v в поле запроса — системная вставка, а не страница (S-058 FR-7/§8, " +
                "T-311 п.5): список результатов проехал $before → $after, вставка=$pasted",
            abs(before - after) < 0.01f && pasted,
        )
    }

    // ======================================================================
    // Повестка: harness
    // ======================================================================

    private fun agendaEntry(title: String, line: Int, due: LocalDate?, file: String = "a.org") =
        AgendaEntry(
            headline = title,
            filePath = file,
            startLine = line,
            dueDate = due,
            todoKeyword = "TODO",
            isOverdue = due != null && due.isBefore(today),
            isToday = due == today,
            isThisWeek = due == today,
            startTime = null,
            dateKind = AgendaDateKind.SCHEDULED,
        )

    /** Доступ теста к состоянию harness: чтение и «перезагрузка VM». */
    private class AgendaHarness {
        var nextWeek = 0
        var prevWeek = 0
        var state: () -> AgendaUiState = { error("harness is not attached") }
        var update: ((AgendaUiState) -> AgendaUiState) -> AgendaUiState = { error("harness is not attached") }
    }

    /** Экранный код `AgendaViewModel.setMark/clearMark/regionRowsOf` (T-315) для harness. */
    private fun applyMark(state: AgendaUiState, on: Boolean): AgendaUiState {
        val rows = AgendaCursor.rowKeys(AgendaLayout.items(state))
        if (rows.isEmpty()) return state
        val anchor = state.cursorKey?.takeIf { it in rows } ?: rows.first()
        return if (on) state.copy(cursorKey = anchor, markKey = anchor) else state.copy(markKey = null)
    }

    private fun regionRowsOf(state: AgendaUiState): IntRange? {
        val mark = state.markKey ?: return null
        return ListCursor.regionRows(AgendaCursor.rowKeys(AgendaLayout.items(state)), mark, state.cursorKey)
    }

    /**
     * Повестка из четырёх строк (Overdue / Today / Week / No date) с hoisted-
     * панелью isearch. Фокус — корень экрана (как при входе); [settleEntry]
     * проматывает стартовый цикл подъёма клавиатуры (6 × 120 мс, S-053 FR-9).
     */
    private fun setAgendaSearch(
        settleEntry: Boolean = true,
        state: AgendaUiState = AgendaUiState(
            groups = AgendaGroups(
                overdue = listOf(agendaEntry("Overdue", line = 0, due = today.minusDays(2))),
                today = listOf(agendaEntry("Today", line = 1, due = today)),
                thisWeek = listOf(agendaEntry("Week", line = 2, due = today.plusDays(1))),
                noDate = listOf(agendaEntry("No date", line = 3, due = null)),
            ),
            loading = false,
            today = today,
        ),
    ): AgendaHarness {
        val harness = AgendaHarness()
        var uiState by mutableStateOf(state)
        var search by mutableStateOf(false)
        harness.state = { uiState }
        harness.update = { transform -> uiState = transform(uiState); uiState }
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = uiState,
                    onNextWeek = { harness.nextWeek++ },
                    onPrevWeek = { harness.prevWeek++ },
                    onCursorMove = { delta, _ ->
                        uiState = uiState.copy(
                            cursorKey = AgendaCursor.move(AgendaLayout.items(uiState), uiState.cursorKey, delta).key,
                        )
                    },
                    onCursorTo = { key -> uiState = uiState.copy(cursorKey = key) },
                    onSetMark = { uiState = applyMark(uiState, on = true); true },
                    onClearMark = { uiState = applyMark(uiState, on = false) },
                    regionRows = { regionRowsOf(it) },
                    rowTexts = { _ -> rowTextsOf(uiState) },
                    findPanelOpen = search,
                    onOpenFindPanel = { search = true },
                    onCloseFindPanel = { search = false },
                )
            }
        }
        composeRule.onNodeWithTag("agenda-keyboard-root")
            .performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.waitForIdle()
        if (settleEntry) settleAgendaEntry()
        return harness
    }

    /** Отображаемый текст строк — как `AgendaViewModel.rowTexts`: заголовок entry. */
    private fun rowTextsOf(state: AgendaUiState): List<String> =
        AgendaLayout.items(state).filterIsInstance<AgendaLayoutItem.Row>().map { it.entry.headline }

    private fun settleAgendaEntry() {
        composeRule.mainClock.advanceTimeBy(2_000)
        composeRule.waitForIdle()
    }

    private fun openAgendaSearch(key: Key = Key.S) {
        pressRoot(key, ctrl = true)
        assertTrue("$key открыл панель isearch", waitTag("agenda-search-panel"))
    }

    private fun focusSearchField() {
        composeRule.onNodeWithTag("agenda-search-input").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("agenda-search-input").assertIsFocused()
    }

    // ---- D-4. Аппаратные `f`/`b` в поле isearch листают неделю ---------------

    @Test
    fun d4_agenda_isearch_hardwareLetter_inTheSearchField_typesInsteadOfSwitchingWeeks() {
        // S-058 FR-7: панель владеет клавиатурой; цель §2 — аппаратная и экранная
        // клавиатура с одинаковой семантикой. В поле запроса повестки буква `f` —
        // буква запроса, а не org-agenda-later.
        val harness = setAgendaSearch()
        openAgendaSearch()
        focusSearchField()

        composeRule.onNodeWithTag("agenda-search-input").performKeyInput { pressKey(Key.F) }
        composeRule.waitForIdle()
        val typedF = typedText("agenda-search-input")
        composeRule.onNodeWithTag("agenda-search-input").performKeyInput { pressKey(Key.B) }
        composeRule.waitForIdle()
        val typedB = typedText("agenda-search-input")
        assertTrue(
            "D-4: на аппаратной клавиатуре `f`/`b` в поле isearch попадают в запрос, " +
                "а не листают неделю (FR-7); в поле '$typedB', nextWeek=${harness.nextWeek}, " +
                "prevWeek=${harness.prevWeek}",
            typedF == "f" && typedB == "fb" && harness.nextWeek == 0 && harness.prevWeek == 0,
        )
    }

    // ---- D-5. Alt+x при открытой панели isearch не инертен -------------------

    @Test
    fun d5_agenda_isearch_altX_isInert_andTheSearchFieldKeepsFocus() {
        // S-058 FR-4: Alt+x «при открытой панели инертен»; FR-7 — панель владеет
        // клавиатурой: после любого поверхностного диалога фокус возвращается
        // полю панели, а не скрытому держателю команд повестки.
        setAgendaSearch()
        openAgendaSearch()
        focusSearchField()

        composeRule.onNodeWithTag("agenda-search-input").performKeyInput {
            keyDown(Key.AltLeft)
            keyDown(Key.X)
            keyUp(Key.X)
            keyUp(Key.AltLeft)
        }
        composeRule.waitForIdle()
        val sheetOpened = exists("mx-sheet")
        if (sheetOpened) {
            Espresso.pressBack()
            composeRule.waitUntil(5_000) { !exists("mx-sheet") }
        }
        settleAgendaEntry()
        val inputFocused = focused("agenda-search-input")
        val imeFieldFocused = focused("agenda-ime-field")
        assertTrue(
            "D-5: Alt+x при открытой панели isearch инертен (FR-4): mx-sheet открыт=$sheetOpened; " +
                "после закрытия палитры фокус у поля поиска=$inputFocused " +
                "(у скрытого IME-поля=$imeFieldFocused)",
            !sheetOpened && inputFocused,
        )
    }

    // ---- D-11. C-s в первые ~0.7 с после входа: фокус поля поиска теряется --

    @Test
    fun d11_agenda_isearch_ctrlSRightAfterEntry_keepsFocusInTheSearchField() {
        // T-312 п.1: панель открывается по C-s и принимает запрос (фокус — её
        // полю). Цикл подъёма клавиатуры при входе (S-053 FR-9, 6 × 120 мс) не
        // должен отбирать фокус у открытой панели.
        setAgendaSearch(settleEntry = false)
        openAgendaSearch()
        settleAgendaEntry()
        val inputFocused = focused("agenda-search-input")
        val imeFieldFocused = focused("agenda-ime-field")
        assertTrue(
            "D-11: после C-s, нажатого сразу после входа на повестку, фокус остаётся " +
                "в поле поиска: searchInput=$inputFocused, hiddenImeField=$imeFieldFocused",
            inputFocused,
        )
    }

    // ---- D-7. Журнал: C-r, открывший панель, записан как isearch-forward -----

    @Test
    fun d7_agenda_isearch_ctrlR_atClosedPanel_isJournalledAsBackward() {
        // S-058 NFR: журнал `ui.<screen>.key command=<emacs-имя>` — имя нажатой
        // команды; T-312 п.4: `isearch-forward|isearch-backward`.
        setAgendaSearch()
        openAgendaSearch(key = Key.R)
        val commands = agendaKeyCommands()
        assertTrue("журнал записал команду открытия панели: $commands", commands.isNotEmpty())
        assertEquals(
            "D-7: C-r, открывший панель, журналируется как isearch-backward",
            "isearch-backward",
            commands.last(),
        )
    }

    // ---- D-13. Принятый isearch оставляет активный регион --------------------

    @Test
    fun d13_agenda_isearch_deactivatesTheMarkWhenAccepted() {
        // S-059 FR-2: набор/тап снимают mark; Emacs по завершении isearch
        // деактивирует регион. Прыжок поиска не должен превращать старый mark
        // в растянутый на пол-списка активный регион.
        val harness = setAgendaSearch()
        pressRoot(Key.N)
        pressRoot(Key.Spacebar, ctrl = true)
        assertTrue("C-SPC поставил mark (modeline региона)", exists("agenda-mark-modeline"))

        openAgendaSearch()
        composeRule.onNodeWithTag("agenda-search-input").performTextInput("week")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("agenda-search-count").assertTextEquals("1/1")
        composeRule.onNodeWithTag("agenda-search-input").performImeAction()
        composeRule.waitForIdle()
        assertTrue("Enter принял поиск: панель закрыта", !exists("agenda-search-panel"))
        assertTrue(
            "D-13: после принятого isearch регион снят; markKey=${harness.state().markKey} " +
                "(курсор на ${harness.state().cursorKey})",
            !exists("agenda-mark-modeline") && harness.state().markKey == null,
        )
    }

    /** Дождаться конца обеих фаз страницы (прокрутка + доводка края). */
    private fun settleScroll() {
        repeat(3) {
            composeRule.waitForIdle()
            composeRule.mainClock.advanceTimeBy(500L)
        }
        composeRule.waitForIdle()
    }

    private fun rowTagLines(listTag: String, prefix: String): List<Int> {
        val list = composeRule.onNodeWithTag(listTag).fetchSemanticsNode().boundsInRoot
        val matcher = SemanticsMatcher("row") { node ->
            node.config.getOrNull(SemanticsProperties.TestTag)?.startsWith(prefix) == true
        }
        return composeRule.onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes()
            .filter { it.boundsInRoot.bottom > list.top + 0.5f }
            .sortedBy { it.boundsInRoot.top }
            .mapNotNull { node ->
                node.config.getOrNull(SemanticsProperties.TestTag)?.substringAfterLast('-')?.toInt()
            }
    }

    private fun firstVisibleAgendaRowLine(): Int = rowTagLines("agenda-list", "agenda-row-").firstOrNull() ?: -1

    private fun lineOf(cursorKey: String?): Int = cursorKey?.substringAfterLast(':')?.toInt() ?: -1

    // ---- D-12. pageCursor: список перезагрузился во время анимации страницы --

    @Test
    fun d12_agenda_page_listReloadedDuringThePageAnimation_clampsAgainstTheNewList() {
        // R-DISCIPLINE (комментарий в `pageCursor`: «список/курсор читаются на
        // момент конца анимации: за неё список мог перезагрузить(ся)»). Если
        // перезагрузка вставила строки выше окна, курсор прижат к первой видимой
        // строке НОВОГО списка, а не к строке со старым индексом.
        val rows = (0 until 80).map { index -> agendaEntry("Row $index", line = index, due = today) }
        val harness = setAgendaSearch(
            state = AgendaUiState(groups = AgendaGroups(today = rows), loading = false, today = today),
        )
        composeRule.waitUntil(5_000) { exists("agenda-row-a.org-0") }
        repeat(11) { pressRoot(Key.N) }
        assertEquals("курсор на Row 10", 10, lineOf(harness.state().cursorKey))

        // Страница идёт animation'ом: на середине список перезагружается —
        // выше появляются 30 новых просроченных строк.
        composeRule.mainClock.autoAdvance = false
        pressRoot(Key.V, ctrl = true, settle = false)
        composeRule.mainClock.advanceTimeBy(120)
        val overdue = (100 until 130).map { index ->
            agendaEntry("Fresh $index", line = index, due = today.minusDays(1))
        }
        composeRule.runOnUiThread {
            harness.update { it.copy(groups = AgendaGroups(overdue = overdue, today = rows)) }
        }
        composeRule.mainClock.advanceTimeBy(2_500)
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()

        val expected = firstVisibleAgendaRowLine()
        assertTrue(
            "D-12: после страницы с перезагрузкой курсор на первой видимой строке нового " +
                "списка (line=$expected), фактически line=${lineOf(harness.state().cursorKey)}",
            lineOf(harness.state().cursorKey) == expected,
        )
    }

    // ======================================================================
    // D-14. Outline / *Clocktable*: после C-s набор не попадает в поле панели
    // ======================================================================

    /**
     * Ввод «как у клавиатуры»: коммит в то поле, которое держит фокус после
     * открытия панели. Возвращает счётчик матча (пустая строка — счётчика нет).
     */
    private fun typeIntoFocusedField(countTag: String, inputTag: String, text: String): String {
        composeRule.waitForIdle()
        val findFocused = focused(inputTag)
        val imeFocused = focused("emacs-ime-field")
        val target = when {
            findFocused -> composeRule.onNodeWithTag(inputTag)
            imeFocused -> composeRule.onNodeWithTag("emacs-ime-field", useUnmergedTree = true)
            else -> composeRule.onNodeWithTag(inputTag)
        }
        target.performTextInput(text)
        composeRule.waitForIdle()
        return "фокус: панель=$findFocused, скрытое IME-поле=$imeFocused; " +
            "счётчик=" +
            (if (exists(countTag)) textOf(countTag) else "<нет: запрос пуст>")
    }

    @Test
    fun d14_outline_ctrlS_typingRightAfterGoesIntoTheFindQuery() {
        // S-058 §4.2: «Outline → C-s: открывается панель «Найти»; повтор —
        // следующий матч»; T-312 dogfood 6: «Ctrl+s открывает «Найти», ещё
        // Ctrl+s при вводе — следующий матч». Набранный сразу после C-s текст
        // обязан попадать в запрос (панель изearch принимает фокус — как в
        // повестке и на снимке версии), а не пропадать в скрытом держателе.
        setOutline()
        composeRule.focusScreenKeys()
        composeRule.pressScreenKey(Key.S, ctrl = true)
        assertTrue("C-s открыл панель", waitTag("outline-find-bar"))
        val outcome = typeIntoFocusedField("outline-find-count", "outline-find-input", "door")
        assertTrue(
            "D-14 (outline): после C-s фокус — в поле панели, набранный запрос попадает в него; $outcome",
            outcome.contains("панель=true") && outcome.endsWith("счётчик=1/1"),
        )
    }

    @Test
    fun d14_clocktable_ctrlS_typingRightAfterGoesIntoTheFindQuery() {
        // То же для *Clocktable* (S-058 FR-5): «Headline» есть в отчёте один раз.
        val report = ClocktableSnapshot(
            scope = "home.org",
            block = "today",
            table = "Daily report: [2026-11-24 Tue]\n| File | Headline | Time |\n| ALL *Total time* | *2:30* |\n",
        )
        composeRule.setContent {
            AndromacsTheme { ClocktableScreen(snapshot = report, onClose = {}) }
        }
        composeRule.waitUntil(5_000) { exists("clocktable-table") }
        composeRule.focusScreenKeys()
        composeRule.pressScreenKey(Key.S, ctrl = true)
        assertTrue("C-s открыл панель", waitTag("clocktable-find-panel"))
        val outcome = typeIntoFocusedField("clocktable-find-count", "clocktable-find-input", "Headline")
        assertTrue(
            "D-14 (*Clocktable*): после C-s фокус — в поле панели, набранный запрос попадает в него; $outcome",
            outcome.contains("панель=true") && outcome.endsWith("счётчик=1/1"),
        )
    }

    // ======================================================================
    // D-6. Редактор: префикс M-s перехватывается в полях панелей
    // ======================================================================

    private class FakeEditorRepository(private val text: String) : EditorDocumentRepository {
        override suspend fun load(relativePath: String): EditorLoadResult =
            EditorLoadResult.Loaded(EditorBuffer.fromText(text))
    }

    private class FakeEditorSaveRepository : EditorSaveRepository {
        override suspend fun save(relativePath: String, bytes: ByteArray): SaveOutcome =
            SaveOutcome.Error(SaveErrorCode.PROVIDER_ERROR)
    }

    @Test
    fun d6_editor_metaS_isNotInterceptedInTheFindPanelField() {
        // T-313 п.4 и запрет: «M-s в полях ввода панелей не перехватывается
        // (панель владеет клавиатурой, FR-7)».
        val controller = OccurController()
        var findOpen by mutableStateOf(false)
        composeRule.setContent {
            AndromacsTheme {
                EditorRoute(
                    relativePath = "todo.org",
                    repository = FakeEditorRepository("ab\ncd\n"),
                    saveRepository = FakeEditorSaveRepository(),
                    bufferRegistry = BufferRegistry(),
                    onBack = {},
                    findPanelOpen = findOpen,
                    onOpenFindPanel = { findOpen = true },
                    onCloseFindPanel = { findOpen = false },
                    occurController = controller,
                )
            }
        }
        assertTrue(waitTag("editor-text"))
        composeRule.onNodeWithTag("editor-text").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("editor-text").performKeyPress(
            KeyEvent(
                AndroidKeyEvent(
                    0L, 0L, AndroidKeyEvent.ACTION_DOWN, AndroidKeyEvent.KEYCODE_S, 0,
                    AndroidKeyEvent.META_CTRL_ON,
                ),
            ),
        )
        assertTrue("C-s открыл панель поиска", waitTag("editor-find-bar"))
        composeRule.onNodeWithTag("editor-find-input").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("editor-find-input").assertIsFocused()

        // Аппаратная клавиатура: Alt+s, затем `o` — в поле панели.
        composeRule.onNodeWithTag("editor-find-input").performKeyInput {
            keyDown(Key.AltLeft)
            keyDown(Key.S)
            keyUp(Key.S)
            keyUp(Key.AltLeft)
            keyDown(Key.O)
            keyUp(Key.O)
        }
        composeRule.waitForIdle()
        val occurOpened = exists("occur-input")
        if (occurOpened) composeRule.runOnUiThread { controller.close() }
        val typed = typedText("editor-find-input")
        assertTrue(
            "D-6: M-s o в поле панели поиска не перехватывается слоем редактора — " +
                "диалог occur не открывается (панель владеет клавиатурой, T-313 п.4); " +
                "occur открыт=$occurOpened, в поле '$typed'",
            !occurOpened && typed.contains('o'),
        )
    }
}
