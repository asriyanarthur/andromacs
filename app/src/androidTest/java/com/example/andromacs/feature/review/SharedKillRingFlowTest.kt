package com.example.andromacs.feature.review

import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performKeyPress
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextRange
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.index.IndexStatusStore
import com.example.andromacs.core.parser.OutlineFocus
import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.save.SaveOutcome
import com.example.andromacs.core.io.save.SaveSuccess
import com.example.andromacs.core.mirror.MirrorStatusStore
import com.example.andromacs.core.parser.AgendaDateKind
import com.example.andromacs.core.parser.AgendaEntry
import com.example.andromacs.core.parser.AgendaGroups
import com.example.andromacs.feature.agenda.AgendaRepository
import com.example.andromacs.feature.agenda.AgendaRoute
import com.example.andromacs.feature.editor.EditorDocumentRepository
import com.example.andromacs.feature.editor.EditorLoadResult
import com.example.andromacs.feature.editor.EditorRoute
import com.example.andromacs.feature.editor.EditorSaveRepository
import com.example.andromacs.feature.editor.NarrowingSession
import com.example.andromacs.ui.edit.KillRing
import com.example.andromacs.ui.theme.AndromacsTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import com.example.andromacs.ui.keys.performKeyInput
import com.example.andromacs.ui.keys.toKeyCode

/**
 * Репро dogfood-шага владельца (T-322, 2026-12-07): «повестка M-w → редактор
 * C-y — ничего не вставляется, после 4–5 попыток приложение закрывается».
 *
 * Проходит пути ЦЕЛИКОМ на уровне маршрутов — как их вызывает AppRoot:
 * [AgendaRoute] и [EditorRoute] с одним инстансом [KillRing]
 * (= `container.killRing`), реальная agenda VM и реальный editor VM.
 * Изолированные куски (внутренний AgendaScreen с переданным ring; VM с
 * внедрённым ring) закрыты AgendaScreenTest/VersionViewScreenTest/
 * EditorViewModelMarkTest; здесь — проводка «повестка → редактор».
 */
@RunWith(AndroidJUnit4::class)
@OptIn(ExperimentalTestApi::class)
class SharedKillRingFlowTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val today: LocalDate = LocalDate.now()

    @After
    fun closeSoftKeyboard() {
        runCatching {
            val imm = InstrumentationRegistry.getInstrumentation().targetContext
                .getSystemService(android.content.Context.INPUT_METHOD_SERVICE)
                as android.view.inputmethod.InputMethodManager
            imm.hideSoftInputFromWindow(composeRule.activity.window.decorView.windowToken, 0)
        }
        runCatching { composeRule.waitForIdle() }
    }

    private fun entry(title: String, line: Int) = AgendaEntry(
        headline = title,
        filePath = "a.org",
        startLine = line,
        dueDate = today,
        todoKeyword = "TODO",
        isOverdue = false,
        isToday = true,
        isThisWeek = true,
        startTime = null,
        dateKind = AgendaDateKind.SCHEDULED,
    )

    private fun agendaRepository(groups: AgendaGroups) = object : AgendaRepository {
        override suspend fun load(today: LocalDate, weekEnd: LocalDate): AgendaGroups = groups
    }

    private class FakeEditorRepository(private val text: String) : EditorDocumentRepository {
        override suspend fun load(relativePath: String): EditorLoadResult =
            EditorLoadResult.Loaded(EditorBuffer.fromText(text))
    }

    private class FakeSaveRepository : EditorSaveRepository {
        override suspend fun save(relativePath: String, bytes: ByteArray): SaveOutcome =
            SaveOutcome.Saved(
                SaveSuccess(relativePath, FileFingerprint.of(bytes), revision = 1L, usedFallback = false),
            )
    }

    /** Хорда повестки — хук инъекции активного KeyHost (S-060 FR-11). */
    private fun pressAgendaKey(key: Key, ctrl: Boolean = false, alt: Boolean = false) {
        performKeyInput(key.toKeyCode(), ctrl = ctrl, alt = alt)
        composeRule.waitForIdle()
    }

    /** Хорда редактора — как pressKey EditorScreenTest (KeyEvent на поле). */
    private fun pressEditorKey(code: Int, metaState: Int) {
        composeRule.onNodeWithTag("editor-text").performKeyPress(
            KeyEvent(
                android.view.KeyEvent(0L, 0L, android.view.KeyEvent.ACTION_DOWN, code, 0, metaState),
            ),
        )
        composeRule.waitForIdle()
    }

    @Test
    fun agendaCopy_editorYank_insertsTheAgendaRowsThroughTheSharedRing() {
        val ring = KillRing()
        val groups = AgendaGroups(
            today = listOf(entry("Row A", 0), entry("Row B", 1), entry("Row C", 2)),
        )
        // Оба маршрута в одном composition — смена экрана как в AppRoot.
        var showEditor by mutableStateOf(false)

        // 1) Повестка уровня маршрута (реальная VM) с общим ring.
        composeRule.setContent {
            AndromacsTheme {
                if (!showEditor) {
                    AgendaRoute(
                        repository = agendaRepository(groups),
                        indexStatusStore = IndexStatusStore(),
                        mirrorStatusStore = MirrorStatusStore(),
                        killRing = ring,
                        onBack = null,
                        onOpen = { _, _, _ -> },
                    )
                } else {
                    EditorRoute(
                        // Как вход из повестки: окно S-029 центрируется на
                        // строке — windowed-путь C-y непротестирован выше.
                        initialStartLine = 1,
                        relativePath = "shared-ring-flow.org",
                        repository = FakeEditorRepository("line zero\nline one\nline two\n"),
                        saveRepository = FakeSaveRepository(),
                        onBack = {},
                        killRing = ring,
                    )
                }
            }
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("agenda-list").fetchSemanticsNodes().isNotEmpty()
        }
        // S-060 (T-328): хост берёт фокус сам на входе — RequestFocus корня
        // больше не нужен (root не focusable, урок T-310 снят).
        composeRule.waitForIdle()

        // 2) C-SPC на первой строке, n×2 — символьный регион [RowA.col0, RowC.col0)
        //    = две строки (Row A, Row B), M-w — копия (S-061).
        pressAgendaKey(Key.Spacebar, ctrl = true)
        composeRule.onNodeWithTag("agenda-mark-modeline").assertIsDisplayed()
        pressAgendaKey(Key.N)
        pressAgendaKey(Key.N)
        pressAgendaKey(Key.W, alt = true)
        composeRule.onNodeWithTag("agenda-mark-modeline").assertDoesNotExist()

        val copied = requireNotNull(ring.head()) {
            "M-w повестки не положил копию региона в общий ring (T-322)"
        }
        // Текст — реальный Emacs-формат строки повестки (категория + лидер +
        // заголовок, AgendaWeekText); проверяем состав, не точный формат.
        assertEquals(true, copied.contains("Row A") && copied.contains("Row B"))

        // 3) Смена экрана: редактор уровня маршрута с ТЕМ ЖЕ инстансом —
        //    как AppRoot передаёт container.killRing обоим маршрутам.
        showEditor = true
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("editor-text").fetchSemanticsNodes().isNotEmpty()
        }

        // 4) Фокус в начало (M-<) и C-y: вставляются строки повестки.
        composeRule.onNodeWithTag("editor-text").performClick()
        composeRule.waitForIdle()
        pressEditorKey(
            android.view.KeyEvent.KEYCODE_COMMA,
            android.view.KeyEvent.META_ALT_ON or android.view.KeyEvent.META_SHIFT_ON,
        )
        pressEditorKey(android.view.KeyEvent.KEYCODE_Y, android.view.KeyEvent.META_CTRL_ON)
        composeRule.onNodeWithTag("editor-text").assertTextContains(copied, substring = true)

        // 5) Повторные C-y (сценарий владельца «4–5 попыток») не ломают
        //    буфер и не валят приложение — каждая вставка своя правка.
        repeat(4) {
            pressEditorKey(android.view.KeyEvent.KEYCODE_Y, android.view.KeyEvent.META_CTRL_ON)
        }
        composeRule.onNodeWithTag("editor-text").assertTextContains(copied, substring = true)
    }

    /** Selection+текст поля (semantics, паттерн fieldGeometry EditorScreenTest). */
    private fun fieldSelectionAndText(): Pair<TextRange, String> {
        var plain: String? = null
        composeRule.onNodeWithTag("editor-text").performSemanticsAction(
            SemanticsActions.GetTextLayoutResult,
        ) { action ->
            val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            action(layouts)
            plain = layouts.first().layoutInput.text.text
        }
        val node = composeRule.onNodeWithTag("editor-text").fetchSemanticsNode()
        val selection = if (node.config.contains(SemanticsProperties.TextSelectionRange)) {
            node.config[SemanticsProperties.TextSelectionRange]
        } else {
            TextRange.Zero
        }
        return selection to checkNotNull(plain)
    }

    /**
     * Репро алгоритма владельца (T-335, 2026-12-08): «выдели 3 таски в
     * agenda. M-w, перейти в текущую задачу по Enter. запустить сужение.
     * перейти в редактирование. перейти в конец задачи и нажать на C-y» —
     * приложение закрывается (сборка 2ed924b). Отличия от теста выше:
     * редактор в СУЖЕНИИ (фокус поддерева из NarrowingSession — как после
     * сужения в outline, S-017 FR-3) на большом файле (windowed), и вставка
     * в КОНЕЦ сужения (M->), а не в начало буфера.
     */
    @Test
    fun agendaCopyThreeRows_narrowedEditor_endOfSubtree_yank_keepsProcessAlive() {
        val ring = KillRing()
        val groups = AgendaGroups(
            today = listOf(entry("Row A", 0), entry("Row B", 1), entry("Row C", 2)),
        )
        // Конфигурация владельца: сужение где-то в середине большого файла
        // (паттерн bigNarrowedText EditorScreenTest): окно == сужению.
        val subLine = 6000
        val text = buildString {
            for (i in 0 until subLine) append("* filler $i ${"x".repeat(30)}\n")
            append("** Sub $subLine\n")
            for (j in 1 until 115) append("*** leaf $j ${"y".repeat(20)}\n")
            for (i in 0 until 2000) append("* tail $i ${"x".repeat(30)}\n")
        }
        // «Запустить сужение» (outline) → фокус поддерева в сессии; вход в
        // редактор из outline — БЕЗ initialStartLine (Screen.Editor(path)).
        val session = NarrowingSession().apply {
            setFocus(
                "todo.org",
                OutlineFocus(title = "Sub $subLine", level = 2, startLine = subLine),
                IntRange(subLine, subLine + 114),
            )
        }
        var showEditor by mutableStateOf(false)
        composeRule.setContent {
            AndromacsTheme {
                if (!showEditor) {
                    AgendaRoute(
                        repository = agendaRepository(groups),
                        indexStatusStore = IndexStatusStore(),
                        mirrorStatusStore = MirrorStatusStore(),
                        killRing = ring,
                        onBack = null,
                        onOpen = { _, _, _ -> },
                    )
                } else {
                    EditorRoute(
                        relativePath = "todo.org",
                        repository = FakeEditorRepository(text),
                        saveRepository = FakeSaveRepository(),
                        onBack = {},
                        killRing = ring,
                        narrowingSession = session,
                    )
                }
            }
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("agenda-list").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()

        // 1) Регион ТРЁХ строк повестки (алгоритм владельца) и M-w. S-061:
        //    символьный регион — n×3 доводит point до конца Row C (последняя
        //    строка: next-line → конец строки), копия охватывает Row A…Row C.
        pressAgendaKey(Key.Spacebar, ctrl = true)
        composeRule.onNodeWithTag("agenda-mark-modeline").assertIsDisplayed()
        pressAgendaKey(Key.N)
        pressAgendaKey(Key.N)
        pressAgendaKey(Key.N)
        pressAgendaKey(Key.W, alt = true)
        val copied = requireNotNull(ring.head()) {
            "M-w повестки не положил копию региона 3 строк в общий ring (T-335)"
        }
        assertEquals(true, copied.contains("Row A") && copied.contains("Row C"))

        // 2) Смена экрана: редактор в СУЖЕНИИ с тем же инстансом ring.
        showEditor = true
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("editor-text").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("editor-text").assertTextContains("** Sub $subLine", substring = true)

        // 3) «Перейти в конец задачи»: M-> — курсор в конец сужения.
        composeRule.onNodeWithTag("editor-text").performClick()
        composeRule.waitForIdle()
        pressEditorKey(
            android.view.KeyEvent.KEYCODE_PERIOD,
            android.view.KeyEvent.META_ALT_ON or android.view.KeyEvent.META_SHIFT_ON,
        )
        val (atEndSelection, atEndText) = fieldSelectionAndText()
        assertTrue(
            "курсор у конца сужения: sel=${atEndSelection.start}, len=${atEndText.length}",
            atEndSelection.start >= atEndText.length - 1,
        )

        // 4) Цикл владельца: C-y ×5 («4–5 попыток», после которых приложение
        //    закрывалось) БЕЗ промежуточных ассертов — репро должен пройти
        //    весь цикл и показать, что происходит с полем/процессом.
        repeat(5) {
            pressEditorKey(android.view.KeyEvent.KEYCODE_Y, android.view.KeyEvent.META_CTRL_ON)
        }
        // Наблюдение после цикла (D-3 ревью): живость процесса доказана самим
        // завершением цикла и чтением семантики выше; здесь — содержательная
        // проверка: срез ПОСЛЕ цикла длиннее среза до `M->` (5 вставок видны).
        val (_, afterText) = fieldSelectionAndText()
        // Вставка обязана быть видна в срезе сужения (Emacs: yank в конец
        // сужения вставляет ВНУТРИ сужения, D-дефект T-335: строки уходили
        // за статическую границу и были невидимы).
        assertTrue(
            "5×C-y: строки повестки видны в срезе сужения (длина=${afterText.length})",
            afterText.contains("Row A") && afterText.contains("Row C"),
        )
        assertTrue(
            "срез вырос после 5 вставок: ${afterText.length} > ${atEndText.length}",
            afterText.length > atEndText.length,
        )
    }

    /**
     * Репро краша с устройства (T-335 круг 4, стек 2026-12-08: три падения
     * `IllegalArgumentException: offset(N) is out of bounds` в
     * `getHorizontalPosition` эффекта truncate-lines S-048 FR-4). Гонка
     * кадра: после правки (yank) / сдвига окна `fieldValue` уже держит
     * НОВЫЙ текст, а захваченный `layout` — проход СТАРОГО (onTextLayout
     * отстаёт на кадр); офсет, валидный в новом тексте, выходит за границы
     * старого layout'а. У владельца truncate-lines включён — эффект обязан
     * переживать этот кадр (пропуск + перезапуск по ключу `layout`).
     */
    @Test
    fun agendaCopyTruncateLines_on_yankInNarrowing_keepsProcessAlive() {
        val ring = KillRing()
        val groups = AgendaGroups(
            today = listOf(entry("Row A", 0), entry("Row B", 1), entry("Row C", 2)),
        )
        val subLine = 6000
        val text = buildString {
            for (i in 0 until subLine) append("* filler $i ${"x".repeat(30)}\n")
            append("** Sub $subLine\n")
            for (j in 1 until 115) append("*** leaf $j ${"y".repeat(20)}\n")
            for (i in 0 until 2000) append("* tail $i ${"x".repeat(30)}\n")
        }
        val session = NarrowingSession().apply {
            setFocus(
                "todo.org",
                OutlineFocus(title = "Sub $subLine", level = 2, startLine = subLine),
                IntRange(subLine, subLine + 114),
            )
        }
        var showEditor by mutableStateOf(false)
        composeRule.setContent {
            AndromacsTheme {
                if (!showEditor) {
                    AgendaRoute(
                        repository = agendaRepository(groups),
                        indexStatusStore = IndexStatusStore(),
                        mirrorStatusStore = MirrorStatusStore(),
                        killRing = ring,
                        onBack = null,
                        onOpen = { _, _, _ -> },
                    )
                } else {
                    EditorRoute(
                        relativePath = "todo.org",
                        repository = FakeEditorRepository(text),
                        saveRepository = FakeSaveRepository(),
                        onBack = {},
                        killRing = ring,
                        narrowingSession = session,
                        // Конфигурация владельца: truncate-lines ON —
                        // горизонтальный эффект S-048 FR-4 активен.
                        truncateLinesEnabled = true,
                    )
                }
            }
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("agenda-list").fetchSemanticsNodes().isNotEmpty()
        }
        pressAgendaKey(Key.Spacebar, ctrl = true)
        pressAgendaKey(Key.N)
        pressAgendaKey(Key.N)
        pressAgendaKey(Key.N)
        pressAgendaKey(Key.W, alt = true)
        requireNotNull(ring.head()) { "M-w повестки не положил копию в ring" }

        showEditor = true
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("editor-text").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("editor-text").performClick()
        composeRule.waitForIdle()
        pressEditorKey(
            android.view.KeyEvent.KEYCODE_PERIOD,
            android.view.KeyEvent.META_ALT_ON or android.view.KeyEvent.META_SHIFT_ON,
        )
        // Цикл владельца из журнала (12:21:06–15): yank → движения/recenter →
        // yank — каждый C-y меняет текст поля; эффект запускается на кадре
        // со старым layout'ом и обязан не упасть.
        pressEditorKey(android.view.KeyEvent.KEYCODE_Y, android.view.KeyEvent.META_CTRL_ON)
        pressEditorKey(
            android.view.KeyEvent.KEYCODE_PERIOD,
            android.view.KeyEvent.META_ALT_ON or android.view.KeyEvent.META_SHIFT_ON,
        )
        pressEditorKey(android.view.KeyEvent.KEYCODE_Y, android.view.KeyEvent.META_CTRL_ON)
        repeat(3) {
            pressEditorKey(android.view.KeyEvent.KEYCODE_Y, android.view.KeyEvent.META_CTRL_ON)
        }
        val (_, afterText) = fieldSelectionAndText()
        assertTrue(
            "строки повестки видны в срезе сужения (truncate-lines ON)",
            afterText.contains("Row A") && afterText.contains("Row C"),
        )
    }
}
