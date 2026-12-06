package com.example.andromacs.feature.agenda

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.andromacs.core.index.IndexStatusStore
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.logging.EventLog
import com.example.andromacs.core.logging.LogRecord
import com.example.andromacs.core.mirror.MirrorStatusStore
import com.example.andromacs.core.parser.AgendaDateKind
import com.example.andromacs.core.parser.AgendaEntry
import com.example.andromacs.core.parser.AgendaGroups
import com.example.andromacs.feature.mx.MxCommands
import com.example.andromacs.ui.keys.verticalScrollValue
import com.example.andromacs.ui.theme.AndromacsTheme
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.abs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Independent reviewer tests for the agenda key layer (S-053 FR-1/FR-4/FR-7,
 * T-289): render/layout parity (TC-2), Ctrl aliases, inertness with the M-x
 * sheet and the pending-row banner, focus restoration and the journal on an
 * empty agenda.
 *
 * The `cursor_*` reproducers of the S-053 review
 * (docs/reviews/S-053-review-cursor.md) stay as regression guards after the
 * D-1…D-6 fixes.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class AgendaCursorFocusTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val today = LocalDate.of(2026, 3, 10)
    private val tomorrow = today.plusDays(1)

    @Before
    fun setUp() {
        AppLog.install(EventLog())
    }

    /**
     * FR-9 поднимает системную клавиатуру при входе на повестку; в тестовом
     * хосте IME-инсеты не приходят, и открытая клавиатура перекрывает низ
     * экрана следующего теста. Клавиатура — системный ресурс на процесс,
     * поэтому гасим её после каждого теста (тот же флейк, что вычищен в
     * [AgendaScreenTest]).
     */
    @After
    fun closeSoftKeyboard() {
        runCatching { Espresso.closeSoftKeyboard() }
        runCatching { composeRule.waitForIdle() }
    }

    private fun entry(
        title: String,
        line: Int,
        due: LocalDate? = today,
        start: LocalTime? = null,
    ) = AgendaEntry(
        headline = title,
        filePath = "a.org",
        startLine = line,
        dueDate = due,
        todoKeyword = "TODO",
        isOverdue = due != null && due.isBefore(today),
        isToday = due == today,
        isThisWeek = due == today,
        startTime = start,
        dateKind = AgendaDateKind.SCHEDULED,
    )

    private fun groups() = AgendaGroups(
        overdue = listOf(entry("Overdue", line = 0, due = today.minusDays(2))),
        today = listOf(entry("Today", line = 1)),
        thisWeek = listOf(entry("Week", line = 2, due = tomorrow)),
        noDate = listOf(entry("No date", line = 3, due = null)),
    )

    private fun keyEvents(): List<LogRecord.Event> =
        AppLog.log.recentRecords()
            .filterIsInstance<LogRecord.Event>()
            .filter { it.name == "ui.agenda.key" }

    private fun focusAgenda() {
        composeRule.onNodeWithTag("agenda-keyboard-root")
            .performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.waitForIdle()
    }

    // ---- TC-2 / FR-1: rendered rows == AgendaLayout.items -----------------

    @Test
    fun render_matchesTheLayoutInDatesAndWeek() {
        var mode by mutableStateOf(AgendaViewMode.DATES)
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = AgendaUiState(
                        viewMode = mode,
                        groups = groups(),
                        loading = false,
                        today = today,
                    ),
                )
            }
        }

        for (candidate in listOf(AgendaViewMode.DATES, AgendaViewMode.WEEK, AgendaViewMode.LIST)) {
            composeRule.runOnUiThread { mode = candidate }
            composeRule.waitForIdle()

            val state = AgendaUiState(
                viewMode = candidate,
                groups = groups(),
                loading = false,
                today = today,
            )
            val expected = AgendaLayout.items(state)
                .filterIsInstance<AgendaLayoutItem.Row>()
                .map { item -> "agenda-row-${item.entry.filePath}-${item.entry.startLine}" }

            // Every expected row exists exactly once (no lost/duplicated rows).
            for (tag in expected) {
                val nodes = composeRule.onAllNodesWithTag(tag).fetchSemanticsNodes()
                assertEquals("$candidate: $tag must be rendered exactly once", 1, nodes.size)
            }
            // And the visual order is the layout order.
            val ys = expected.map { tag ->
                composeRule.onNodeWithTag(tag).fetchSemanticsNode().positionInRoot.y
            }
            assertEquals("$candidate: rows must be in layout order", ys.sorted(), ys)
        }
    }

    @Test
    fun render_datesHasNoSectionHeaders() {
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = AgendaUiState(
                        viewMode = AgendaViewMode.DATES,
                        groups = groups(),
                        loading = false,
                        today = today,
                    ),
                )
            }
        }
        composeRule.onNodeWithTag("agenda-section-today").assertDoesNotExist()
        composeRule.onNodeWithTag("agenda-day-$today").assertIsDisplayed()
    }

    // ---- FR-2: Ctrl aliases reach the same handler -----------------------

    @Test
    fun keys_ctrlAliasesMoveTheCursor() {
        var state by mutableStateOf(
            AgendaUiState(groups = groups(), loading = false, today = today),
        )
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = state,
                    onCursorMove = { delta, _ ->
                        state = state.copy(
                            cursorKey = AgendaCursor.move(
                                AgendaLayout.items(state),
                                state.cursorKey,
                                delta,
                            ).key,
                        )
                    },
                )
            }
        }
        focusAgenda()

        composeRule.onRoot().performKeyInput {
            keyDown(Key.CtrlLeft)
            keyDown(Key.F)
            keyUp(Key.F)
            keyUp(Key.CtrlLeft)
        }
        composeRule.waitForIdle()
        assertEquals("dates-$today-a.org:0", state.cursorKey)

        composeRule.onRoot().performKeyInput { pressKey(Key.CtrlLeft) }
        composeRule.onRoot().performKeyInput {
            keyDown(Key.CtrlLeft)
            keyDown(Key.N)
            keyUp(Key.N)
            keyUp(Key.CtrlLeft)
        }
        composeRule.waitForIdle()
        assertEquals("dates-$today-a.org:1", state.cursorKey)

        composeRule.onRoot().performKeyInput {
            keyDown(Key.CtrlLeft)
            keyDown(Key.B)
            keyUp(Key.B)
            keyUp(Key.CtrlLeft)
        }
        composeRule.waitForIdle()
        assertEquals("dates-$today-a.org:0", state.cursorKey)

        composeRule.onRoot().performKeyInput {
            keyDown(Key.CtrlLeft)
            keyDown(Key.P)
            keyUp(Key.P)
            keyUp(Key.CtrlLeft)
        }
        composeRule.waitForIdle()
        assertEquals("dates-$today-a.org:0", state.cursorKey) // clamped at the first row
    }

    // ---- FR-4: M-x sheet owns the letters --------------------------------

    @Test
    fun keys_areInertWhileMxSheetIsOpen_andWorkAgainAfterClose() {
        val cycles = mutableListOf<Pair<String, Int>>()
        composeRule.setContent {
            AndromacsTheme {
                var cursor by remember { mutableStateOf<String?>(null) }
                AgendaScreen(
                    state = AgendaUiState(
                        groups = groups(),
                        loading = false,
                        today = today,
                        cursorKey = cursor,
                    ),
                    onOpenCapture = {},
                    onCursorMove = { delta, _ ->
                        cursor = AgendaCursor.move(
                            AgendaLayout.items(
                                AgendaUiState(
                                    groups = groups(),
                                    loading = false,
                                    today = today,
                                    cursorKey = cursor,
                                ),
                            ),
                            cursor,
                            delta,
                        ).key
                    },
                    onTodoAtCursor = { _ ->
                        cursor?.let { key ->
                            AgendaLayout.items(
                                AgendaUiState(
                                    groups = groups(),
                                    loading = false,
                                    today = today,
                                    cursorKey = cursor,
                                ),
                            ).filterIsInstance<AgendaLayoutItem.Row>()
                                .firstOrNull { it.key == key }
                                ?.entry?.let { cycles += it.filePath to it.startLine }
                        }
                    },
                )
            }
        }
        focusAgenda()

        // Cursor on the first row, then open the M-x sheet.
        composeRule.onRoot().performKeyInput { pressKey(Key.N) }
        composeRule.waitForIdle()
        composeRule.onRoot().performKeyInput { pressKey(Key.T) }
        composeRule.waitForIdle()
        assertEquals(1, cycles.size)

        composeRule.onNodeWithTag("agenda-mx-fab").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("mx-sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("agenda-keyboard-root").performKeyInput { pressKey(Key.T) }
        composeRule.onNodeWithTag("agenda-keyboard-root").performKeyInput { pressKey(Key.N) }
        composeRule.waitForIdle()
        assertEquals("sheet open: t must not write", 1, cycles.size)

        // Close the sheet — the agenda must take the keys back without a tap.
        Espresso.pressBack()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("mx-sheet").assertDoesNotExist()
        composeRule.onRoot().performKeyInput { pressKey(Key.T) }
        composeRule.waitForIdle()
        assertEquals("after the sheet closed t must write again", 2, cycles.size)
    }

    // ---- FR-4: pending-row ------------------------------------------------

    @Test
    fun keys_pendingRow_movesTheCursorButNeverWrites() {
        val cycles = mutableListOf<Pair<String, Int>>()
        var state by mutableStateOf(
            AgendaUiState(groups = groups(), loading = false, today = today),
        )
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = state,
                    pendingCommand = MxCommands.byId(MxCommands.ORG_TODO),
                    onCursorMove = { delta, _ ->
                        state = state.copy(
                            cursorKey = AgendaCursor.move(
                                AgendaLayout.items(state),
                                state.cursorKey,
                                delta,
                            ).key,
                        )
                    },
                    onTodoAtCursor = { _ ->
                        state.cursorKey?.let { key ->
                            AgendaLayout.items(state)
                                .filterIsInstance<AgendaLayoutItem.Row>()
                                .firstOrNull { it.key == key }
                                ?.entry?.let { cycles += it.filePath to it.startLine }
                        }
                    },
                    onCycleTodo = { path, line -> cycles += path to line },
                )
            }
        }
        composeRule.onNodeWithTag("agenda-mx-target-banner").assertIsDisplayed()
        focusAgenda()

        composeRule.onRoot().performKeyInput { pressKey(Key.N) }
        composeRule.waitForIdle()
        assertEquals("pending-row: n still moves the cursor", "dates-$today-a.org:0", state.cursorKey)

        composeRule.onRoot().performKeyInput { pressKey(Key.T) }
        composeRule.waitForIdle()
        assertTrue("pending-row: t must not write", cycles.isEmpty())
    }

    // ---- §7: empty agenda -------------------------------------------------

    /**
     * §7: «Пустая повестка/ошибка/загрузка: клавиши инертны (нет строк — нет
     * курсора), журнал `boundary` не пишется». End-to-end through
     * [AgendaRoute], which is where the journal is written.
     */
    @Test
    fun cursor_emptyAgendaDoesNotJournalKeyPresses() {
        val repository = object : AgendaRepository {
            override suspend fun load(today: LocalDate, weekEnd: LocalDate) =
                AgendaGroups()
        }
        composeRule.setContent {
            AndromacsTheme {
                AgendaRoute(
                    repository = repository,
                    indexStatusStore = IndexStatusStore(),
                    mirrorStatusStore = MirrorStatusStore(),
                    onBack = null,
                    onOpen = { _, _, _ -> },
                )
            }
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("agenda-empty").fetchSemanticsNodes().isNotEmpty() ||
                composeRule.onAllNodesWithTag("agenda-list").fetchSemanticsNodes().isNotEmpty()
        }
        focusAgenda()

        composeRule.onRoot().performKeyInput { pressKey(Key.N) }
        composeRule.onRoot().performKeyInput { pressKey(Key.T) }
        composeRule.onRoot().performKeyInput { pressKey(Key.B) }
        composeRule.waitForIdle()

        assertEquals(
            "no ui.agenda.key records on an empty agenda",
            emptyList<LogRecord.Event>(),
            keyEvents(),
        )
    }

    /**
     * §7: «Пустая повестка/**ошибка**/загрузка: клавиши инертны». A failed
     * reload keeps the previous rows in the model but the screen renders
     * [AgendaError] instead of the list; `t` must not write to a row the user
     * cannot see and `f`/`b` must not journal.
     */
    @Test
    fun cursor_errorStateDoesNotWriteBlindly() {
        val cycles = mutableListOf<Pair<String, Int>>()
        var state by mutableStateOf(
            AgendaUiState(
                groups = groups(),
                loading = false,
                today = today,
                cursorKey = "dates-$today-a.org:0",
                errorMessage = "Agenda failed",
            ),
        )
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = state,
                    onCursorMove = { delta, _ ->
                        state = state.copy(
                            cursorKey = AgendaCursor.move(
                                AgendaLayout.items(state),
                                state.cursorKey,
                                delta,
                            ).key,
                        )
                    },
                    onTodoAtCursor = { _ ->
                        state.cursorKey?.let { key ->
                            AgendaLayout.items(state)
                                .filterIsInstance<AgendaLayoutItem.Row>()
                                .firstOrNull { it.key == key }
                                ?.entry?.let { cycles += it.filePath to it.startLine }
                        }
                    },
                    onCycleTodo = { path, line -> cycles += path to line },
                )
            }
        }
        composeRule.onAllNodesWithText(context.getString(com.example.andromacs.R.string.agenda_error))
            .fetchSemanticsNodes()
        focusAgenda()

        composeRule.onRoot().performKeyInput { pressKey(Key.T) }
        composeRule.waitForIdle()

        assertTrue("error state: t must not write to an invisible row, got $cycles", cycles.isEmpty())
        assertEquals(
            "error state: no ui.agenda.key records",
            emptyList<LogRecord.Event>(),
            keyEvents(),
        )
    }

    // ---- FR-5: a row under the cursor is selected ------------------------

    @Test
    fun cursor_selectedRowIsTheOneUnderTheKey() {
        var state by mutableStateOf(
            AgendaUiState(groups = groups(), loading = false, today = today),
        )
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = state,
                    onCursorMove = { delta, _ ->
                        state = state.copy(
                            cursorKey = AgendaCursor.move(
                                AgendaLayout.items(state),
                                state.cursorKey,
                                delta,
                            ).key,
                        )
                    },
                )
            }
        }
        focusAgenda()
        composeRule.onRoot().performKeyInput { pressKey(Key.N) }
        composeRule.waitForIdle()
        composeRule.onRoot().performKeyInput { pressKey(Key.N) }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("agenda-row-a.org-1").assertIsSelected()
        composeRule.onNodeWithTag("agenda-row-a.org-2").assertIsNotSelected()
    }

    // ---- FR-4: focus is taken by the screen itself -----------------------
    /**
     * FR-4: «`AgendaScreen` (корневой `Box`) получает `focusRequester` +
     * `focusable()` + `onPreviewKeyEvent`»; US-5: «после закрытия панели
     * клавиши снова работают без повторного тапа по экрану». Coming back from
     * another screen (or entering the agenda) must not require a tap on the
     * list: the root requests focus when no dialog is open.
     */
    @Test
    fun agendaTakesKeyboardFocusWithoutATap() {
        var state by mutableStateOf(
            AgendaUiState(groups = groups(), loading = false, today = today),
        )
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = state,
                    // No RequestFocus semantics action is performed by the test:
                    // the screen must own the focus on its own (FR-4/US-5).
                    onCursorMove = { delta, _ ->
                        state = state.copy(
                            cursorKey = AgendaCursor.move(
                                AgendaLayout.items(state),
                                state.cursorKey,
                                delta,
                            ).key,
                        )
                    },
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onRoot().performKeyInput { pressKey(Key.N) }
        composeRule.waitForIdle()

        assertEquals(
            "f must move the cursor right after the screen is shown (no tap)",
            "dates-$today-a.org:0",
            state.cursorKey,
        )
    }

    // ---- FR-4: DatePicker (pending-row) owns the keyboard -----------------

    @Test
    fun keys_areInertWhileThePlanningDatePickerIsOpen() {
        val cycles = mutableListOf<Pair<String, Int>>()
        var state by mutableStateOf(
            AgendaUiState(groups = groups(), loading = false, today = today),
        )
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = state,
                    pendingCommand = MxCommands.byId(MxCommands.ORG_SCHEDULE),
                    onCursorMove = { delta, _ ->
                        state = state.copy(
                            cursorKey = AgendaCursor.move(
                                AgendaLayout.items(state),
                                state.cursorKey,
                                delta,
                            ).key,
                        )
                    },
                    onCycleTodo = { path, line -> cycles += path to line },
                    onSetPlanning = { _, _, _, _ -> },
                    onReadPlanningDate = { _, _, _ -> null },
                )
            }
        }
        focusAgenda()
        composeRule.onRoot().performKeyInput { pressKey(Key.N) }
        composeRule.waitForIdle()
        val cursorBeforePicker = state.cursorKey

        // Tap the row -> the DatePicker dialog opens (pending-row schedule).
        composeRule.onNodeWithTag("agenda-row-a.org-0").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("agenda-mx-date-picker")
                .fetchSemanticsNodes().isNotEmpty()
        }

        // The dialog lives in its own window; the agenda root is exercised
        // directly to prove the `planningTarget != null` gate of FR-4.
        composeRule.onNodeWithTag("agenda-keyboard-root").performKeyInput { pressKey(Key.N) }
        composeRule.onNodeWithTag("agenda-keyboard-root").performKeyInput { pressKey(Key.T) }
        composeRule.waitForIdle()

        assertEquals("DatePicker open: f must not move the cursor", cursorBeforePicker, state.cursorKey)
        assertTrue("DatePicker open: t must not write", cycles.isEmpty())
    }

    // ---- FR-7: the execution of `t` is journaled as ui.mx.command ---------
    /**
     * FR-7: «Факт исполнения `org-todo` дополнительно журналируется
     * существующим `ui.mx.command` (`id=org-todo`, `target=agenda-row`)».
     */
    @Test
    fun cursor_todoFromCursorJournalsMxCommand() {
        composeRule.setContent {
            AndromacsTheme {
                AgendaRoute(
                    repository = object : AgendaRepository {
                        override suspend fun load(today: LocalDate, weekEnd: LocalDate) =
                            groups()
                    },
                    indexStatusStore = IndexStatusStore(),
                    mirrorStatusStore = MirrorStatusStore(),
                    onBack = null,
                    onOpen = { _, _, _ -> },
                    onCycleTodo = { _, _ -> },
                    onClockIn = { _, _ -> },
                    onCreateId = { _, _ -> },
                    onSetPlanning = { _, _, _, _ -> },
                )
            }
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("agenda-list").fetchSemanticsNodes().isNotEmpty()
        }
        focusAgenda()
        composeRule.onRoot().performKeyInput { pressKey(Key.N) }
        composeRule.onRoot().performKeyInput { pressKey(Key.T) }
        composeRule.waitForIdle()

        val mxCommands = AppLog.log.recentRecords()
            .filterIsInstance<LogRecord.Event>()
            .filter { it.name == "ui.mx.command" }
        assertTrue(
            "t on a row must journal ui.mx.command(id=org-todo, target=agenda-row); got $mxCommands",
            mxCommands.any {
                it.attributes["id"] == MxCommands.ORG_TODO &&
                    it.attributes["target"] == "agenda-row"
            },
        )
    }

    /**
     * FR-7 (ред. T-293): буква с ЭКРАННОЙ клавиатуры журналируется
     * `source=ime`, а не `hardware`. Раньше `n`/`p`/`t` всегда писали
     * `hardware`, и журнал не отличал телефон от физической клавиатуры —
     * `ret` при этом уже был честным. Проверяем через [AgendaRoute], где
     * журнал реально пишется.
     */
    @Test
    fun cursor_imeKeysJournalSourceIme() {
        composeRule.setContent {
            AndromacsTheme {
                AgendaRoute(
                    repository = object : AgendaRepository {
                        override suspend fun load(today: LocalDate, weekEnd: LocalDate) =
                            groups()
                    },
                    indexStatusStore = IndexStatusStore(),
                    mirrorStatusStore = MirrorStatusStore(),
                    onBack = null,
                    onOpen = { _, _, _ -> },
                    onCycleTodo = { _, _ -> },
                    onClockIn = { _, _ -> },
                    onCreateId = { _, _ -> },
                    onSetPlanning = { _, _, _, _ -> },
                )
            }
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("agenda-list").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()

        // `n`, затем `t` — оба набраны в невидимом IME-поле (FR-10).
        composeRule.onNodeWithTag("agenda-ime-field").performTextInput("n")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("agenda-ime-field").performTextInput("t")
        composeRule.waitForIdle()

        val keys = keyEvents()
        assertTrue("no ui.agenda.key records; got $keys", keys.isNotEmpty())
        assertTrue(
            "IME-built letters must journal source=ime, got ${keys.map { it.attributes["source"] }}",
            keys.all { it.attributes["source"] == "ime" },
        )
        assertTrue(
            "n/t must be journalled as next-row/org-todo",
            keys.mapNotNull { it.attributes["command"] }.toSet() ==
                setOf("next-row", "org-todo"),
        )
    }

    // ---- FR-6: the cursor row is scrolled into view ----------------------

    /**
     * FR-1 (US-6): the row key is `filePath:startLine` and it is also the
     * `LazyColumn` key. An org-query answer from the Emacs bridge emits one
     * item per planned date, so the same headline legitimately appears on two
     * days — with the same `file:line`. Two identical LazyColumn keys crash
     * the list (`Key ... was already used`).
     */
    @Test
    fun cursor_engineRowsForTwoDaysDoNotCrashTheList() {
        val engineRows = listOf(
            entry("Range", line = 5, due = today),
            entry("Range", line = 5, due = tomorrow),
        )
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = AgendaUiState(
                        groups = AgendaGroups(today = engineRows),
                        loading = false,
                        today = today,
                    ),
                )
            }
        }
        composeRule.waitForIdle()
        // The list must render both days, not throw.
        composeRule.onNodeWithTag("agenda-day-$today").assertIsDisplayed()
        composeRule.onNodeWithTag("agenda-day-$tomorrow").assertIsDisplayed()
    }

    @Test
    fun cursor_scrollsAcrossTheTimeGridSoTheNextRowStaysVisible() {
        // T-307 D-1 (review S-053): the dates view interleaves the time grid
        // and `now` between rows, so the item index jumps by more than one on
        // a NEIGHBOURING-row step. The screen must still follow the cursor —
        // the old item-index predicate would leave the next row off-screen.
        val now = LocalTime.of(13, 15)
        val rows = (0 until 144).map { index ->
            entry(
                title = "Row $index",
                line = index,
                start = LocalTime.of(index / 6, (index % 6) * 10),
            )
        }
        var state by mutableStateOf(
            AgendaUiState(
                groups = AgendaGroups(today = rows),
                loading = false,
                today = today,
                now = now,
                // Row 79 = 13:10, row 80 = 13:20; the `now` line sits between.
                cursorKey = "dates-$today-a.org:79",
            ),
        )
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = state,
                    onCursorMove = { delta, _ ->
                        state = state.copy(
                            cursorKey = AgendaCursor.move(
                                AgendaLayout.items(state),
                                state.cursorKey,
                                delta,
                            ).key,
                        )
                    },
                )
            }
        }
        focusAgenda()

        // Precondition: the pair is adjacent by rows but far apart in the list.
        val items = AgendaLayout.items(state)
        val before = AgendaCursor.itemIndexOf(items, "dates-$today-a.org:79")
        val after = AgendaCursor.itemIndexOf(items, "dates-$today-a.org:80")
        assertTrue(
            "now must separate the rows in the item list: $before vs $after",
            abs(after - before) > 1,
        )
        // ... and by ROWS it is a single step, so the screen must scroll.
        assertTrue(
            AgendaCursor.isAdjacentRowStep(
                items,
                "dates-$today-a.org:79",
                "dates-$today-a.org:80",
            ),
        )

        // D-7 (review round 2): the target row must start OUTSIDE the
        // viewport, otherwise the test would pass without any scrolling and
        // would not catch the old item-index predicate.
        val listBounds = composeRule.onNodeWithTag("agenda-list")
            .fetchSemanticsNode().boundsInRoot
        val visibleBefore = composeRule.onAllNodesWithTag("agenda-row-a.org-80")
            .fetchSemanticsNodes()
            .any { node ->
                val b = node.boundsInRoot
                b.bottom > listBounds.top && b.top < listBounds.bottom
            }
        assertFalse("row 80 must be outside the viewport before n", visibleBefore)

        composeRule.onRoot().performKeyInput { pressKey(Key.N) }
        val cursorTag = AgendaLayout.identityOf(state.cursorKey!!).replaceFirst(":", "-")
        composeRule.waitUntil(5_000) {
            val nodes = composeRule.onAllNodesWithTag("agenda-row-$cursorTag")
                .fetchSemanticsNodes()
            if (nodes.isEmpty()) return@waitUntil false
            val bounds = nodes.first().boundsInRoot
            bounds.top >= listBounds.top && bounds.bottom <= listBounds.bottom
        }
    }

    @Test
    fun cursor_movesTheListSoTheRowStaysVisible() {
        // A list much taller than the screen: the last page must be reachable.
        val rows = (0 until 80).map { index -> entry("Row $index", line = index, due = today) }
        var state by mutableStateOf(
            AgendaUiState(
                groups = AgendaGroups(today = rows),
                loading = false,
                today = today,
            ),
        )
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = state,
                    onCursorMove = { delta, _ ->
                        state = state.copy(
                            cursorKey = AgendaCursor.move(
                                AgendaLayout.items(state),
                                state.cursorKey,
                                delta,
                            ).key,
                        )
                    },
                )
            }
        }
        focusAgenda()
        repeat(60) {
            composeRule.onRoot().performKeyInput { pressKey(Key.N) }
            composeRule.waitForIdle()
        }
        val cursorTag = AgendaLayout.identityOf(state.cursorKey!!).replaceFirst(":", "-")
        val node = composeRule.onNodeWithTag("agenda-row-$cursorTag").fetchSemanticsNode()
        val bounds = node.boundsInRoot
        val listBounds = composeRule.onNodeWithTag("agenda-list")
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "cursor row must be inside the list viewport: row=$bounds list=$listBounds",
            bounds.top >= listBounds.top && bounds.bottom <= listBounds.bottom,
        )
    }

    // ---- S-058 FR-3 (T-311): C-v/M-v — едет окно, курсор остаётся видимым --

    private fun pressPageKey(key: Key, ctrl: Boolean = false, alt: Boolean = false) {
        composeRule.onRoot().performKeyInput {
            if (ctrl) keyDown(Key.CtrlLeft)
            if (alt) keyDown(Key.AltLeft)
            keyDown(key)
            keyUp(key)
            if (alt) keyUp(Key.AltLeft)
            if (ctrl) keyUp(Key.CtrlLeft)
        }
        composeRule.waitForIdle()
    }

    private fun agendaRowsInsideViewport(listBounds: androidx.compose.ui.geometry.Rect): List<Pair<String, androidx.compose.ui.geometry.Rect>> =
        composeRule.onAllNodes(
            SemanticsMatcher("agendaRow") { node ->
                node.config.contains(SemanticsProperties.TestTag) &&
                    node.config[SemanticsProperties.TestTag].startsWith("agenda-row-")
            },
        )
            .fetchSemanticsNodes()
            .map { node -> node.config[SemanticsProperties.TestTag] to node.boundsInRoot }
            .filter { (_, bounds) -> bounds.bottom > listBounds.top && bounds.top < listBounds.bottom }

    @Test
    fun page_ctrlV_scrollsTheWindow_altVBack_andTheCursorStaysVisible() {
        val rows = (0 until 80).map { index -> entry("Row $index", line = index, due = today) }
        var state by mutableStateOf(
            AgendaUiState(
                groups = AgendaGroups(today = rows),
                loading = false,
                today = today,
            ),
        )
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = state,
                    onCursorMove = { delta, _ ->
                        state = state.copy(
                            cursorKey = AgendaCursor.move(
                                AgendaLayout.items(state),
                                state.cursorKey,
                                delta,
                            ).key,
                        )
                    },
                )
            }
        }
        focusAgenda()
        val listBounds = composeRule.onNodeWithTag("agenda-list")
            .fetchSemanticsNode().boundsInRoot

        fun rowTag(line: Int): String =
            "agenda-row-" + AgendaLayout.identityOf("dates-$today-a.org:$line").replaceFirst(":", "-")

        fun cursorTag(): String? =
            state.cursorKey?.let { "agenda-row-" + AgendaLayout.identityOf(it).replaceFirst(":", "-") }

        /** Строка курсора целиком внутри viewport — как в cursor_movesTheList… */
        fun cursorInsideViewport(): Boolean {
            val tag = cursorTag() ?: return false
            val nodes = composeRule.onAllNodesWithTag(tag).fetchSemanticsNodes()
            if (nodes.isEmpty()) return false
            val bounds = nodes.first().boundsInRoot
            return bounds.top >= listBounds.top && bounds.bottom <= listBounds.bottom
        }

        /**
         * Курсор прижат к нижнему краю: он видим и находится в одной из двух
         * последних строк окна (низ окна может быть срезан — тогда курсор на
         * последней ЦЕЛОЙ строке, S-058 FR-3).
         */
        fun assertAmongLastVisibleRows() {
            assertTrue("курсор у нижнего края виден", cursorInsideViewport())
            val visible = agendaRowsInsideViewport(listBounds).sortedBy { it.second.top }
            val cursorLine = state.cursorKey!!.substringAfterLast(':').toInt()
            val lastLine = visible.last().first.substringAfterLast('-').toInt()
            assertTrue(
                "курсор в одной из двух последних видимых строк: cursor=$cursorLine last=$lastLine",
                cursorLine >= lastLine - 1,
            )
        }

        /** Строка курсора — первая видимая (ниже — только за экраном). */
        fun cursorIsFirstVisible(): Boolean {
            val tag = cursorTag() ?: return false
            val visible = agendaRowsInsideViewport(listBounds)
            return visible.isNotEmpty() && visible.minBy { it.second.top }.first == tag
        }

        // Курсор на второй строке (вторая видимая) — база.
        pressPageKey(Key.N)
        pressPageKey(Key.N)
        val before = state.cursorKey
        assertEquals("dates-$today-a.org:1", before)
        assertTrue("курсор виден до страницы", cursorInsideViewport())
        val visibleBefore = agendaRowsInsideViewport(listBounds).size
        assertTrue("на экране больше трёх строк: $visibleBefore", visibleBefore > 3)

        // C-v: окно едет, строка курсора уезжает вверх — курсор прижимается к
        // ПЕРВОЙ видимой строке и остаётся видимым.
        pressPageKey(Key.V, ctrl = true)
        val clamped = state.cursorKey
        assertTrue("курсор прижат к видимой строке", cursorInsideViewport())
        assertTrue("курсор — первая видимая строка", cursorIsFirstVisible())
        // Прижатие — вперёд примерно на страницу (visible − 2), но не дальше:
        // строка НЕПОСРЕДСТВЕННО перед курсором уже за экраном, сам курсор —
        // первая видимая (страница с доводкой до границы строки).
        val clampedIndex = AgendaCursor.indexOf(AgendaLayout.items(state), clamped)
        assertTrue("прижатие — вперёд по списку: $before → $clamped", clampedIndex > 1)
        assertTrue(
            "страница не короче половины окна: $clampedIndex (visible=$visibleBefore)",
            clampedIndex >= (visibleBefore - 2) / 2,
        )
        assertFalse(
            "строка перед курсором за экраном — курсор не прижат «слишком рано»",
            composeRule.onAllNodesWithTag("agenda-row-$today-a.org-${clampedIndex - 1}")
                .fetchSemanticsNodes().isNotEmpty(),
        )

        // M-v: окно возвращается, строка курсора видна в середине — курсор
        // ОСТАЁТСЯ на своей строке (решение владельца P-003 §2.1(2)).
        pressPageKey(Key.V, alt = true)
        assertTrue("после M-v курсор виден", cursorInsideViewport())
        assertEquals("M-v: курсор остаётся, пока строка виден", clamped, state.cursorKey)
        assertFalse("строка курсора больше не первая видимая", cursorIsFirstVisible())

        // Второй M-v доходит до начала списка (окно упирается): заголовок дня
        // вытесняет строку курсора — курсор прижимается к ПОСЛЕДНЕЙ видимой
        // строке и остаётся видимым.
        pressPageKey(Key.V, alt = true)
        assertTrue("у начала списка курсор виден", cursorInsideViewport())
        assertAmongLastVisibleRows()

        // До конца списка: на каждой странице курсор виден. В конце окна
        // останавливается: курсор НЕ прыгает к последней строке (Emacs:
        // `scroll-error-top-bottom` nil — «End of buffer» без движения point),
        // страница дальше инертна.
        repeat(60) {
            pressPageKey(Key.V, ctrl = true)
            assertTrue("курсор виден после страницы (cursor=${state.cursorKey})", cursorInsideViewport())
        }
        composeRule.onNodeWithTag(rowTag(79)).assertExists()
        val atEnd = state.cursorKey
        assertTrue(cursorInsideViewport())
        pressPageKey(Key.V, ctrl = true)
        assertEquals("за последней строкой курсор не прыгает к концу", atEnd, state.cursorKey)
        assertTrue(cursorInsideViewport())

        // M-v с конца: окно назад; строка курсора остаётся видимой — курсор на
        // месте (пока строка видна, он не двигается).
        pressPageKey(Key.V, alt = true)
        assertTrue("после M-v с конца курсор виден", cursorInsideViewport())
        assertEquals(atEnd, state.cursorKey)

        // Журнал: страницы записаны Emacs-именами (S-058 NFR).
        val commands = keyEvents().mapNotNull { it.attributes["command"] }
        assertTrue("журнал содержит scroll-up-command: $commands", "scroll-up-command" in commands)
        assertTrue("журнал содержит scroll-down-command: $commands", "scroll-down-command" in commands)
    }

    @Test
    fun page_withoutCursor_scrollsTheWindow_andInventsNoCursor() {
        // Edge S-058 §8: без курсора страница лишь катит окно; курсор не
        // появляется сам (его ставит `n`/тап, S-053).
        val rows = (0 until 80).map { index -> entry("Row $index", line = index, due = today) }
        var state by mutableStateOf(
            AgendaUiState(
                groups = AgendaGroups(today = rows),
                loading = false,
                today = today,
            ),
        )
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = state,
                    onCursorMove = { delta, _ ->
                        state = state.copy(
                            cursorKey = AgendaCursor.move(
                                AgendaLayout.items(state),
                                state.cursorKey,
                                delta,
                            ).key,
                        )
                    },
                )
            }
        }
        focusAgenda()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("agenda-row-a.org-0").fetchSemanticsNodes().isNotEmpty()
        }
        val top = composeRule.verticalScrollValue("agenda-list")
        pressPageKey(Key.V, ctrl = true)
        assertNull("страница не ставит курсор сама", state.cursorKey)
        val paged = composeRule.verticalScrollValue("agenda-list")
        assertTrue("C-v катит окно: $top → $paged", paged > top)
        assertTrue(
            "первая строка уехала за экран",
            composeRule.onAllNodesWithTag("agenda-row-a.org-0").fetchSemanticsNodes().isEmpty(),
        )

        pressPageKey(Key.V, alt = true)
        val back = composeRule.verticalScrollValue("agenda-list")
        assertTrue("M-v катит окно назад: $paged → $back", back < paged)
        assertNull("M-v тоже не ставит курсор", state.cursorKey)
    }
    // ---- S-058 FR-5 (T-312): isearch по строкам повестки -------------------

    private fun pressCtrl(key: Key) {
        composeRule.onRoot().performKeyInput {             keyDown(Key.CtrlLeft)
            keyDown(key)
            keyUp(key)
            keyUp(Key.CtrlLeft)
 }
        composeRule.waitForIdle()
    }

    /**
     * Повестка из трёх строк (Overdue / Today / Week — вид «Даты»; их
     * отображаемый текст передан экрану) с hoisted-панелью isearch.
     */
    private fun setSearchContent(): () -> AgendaUiState {
        var state by mutableStateOf(
            AgendaUiState(groups = groups(), loading = false, today = today),
        )
        var search by mutableStateOf(false)
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = state,
                    onCursorMove = { delta, _ ->
                        state = state.copy(
                            cursorKey = AgendaCursor.move(
                                AgendaLayout.items(state),
                                state.cursorKey,
                                delta,
                            ).key,
                        )
                    },
                    onCursorTo = { key -> state = state.copy(cursorKey = key) },
                    rowTexts = { listOf("Overdue", "Today", "Week") },
                    findPanelOpen = search,
                    onOpenFindPanel = { search = true },
                    onCloseFindPanel = { search = false },
                )
            }
        }
        focusAgenda()
        return { state }
    }

    @Test
    fun isearch_ctrlS_opensThePanel_jumpsToMatches_andCtrlG_restoresTheCursor() {
        val stateOf = setSearchContent()
        composeRule.onRoot().performKeyInput { pressKey(Key.N) }
        composeRule.waitForIdle()
        val startKey = stateOf().cursorKey
        assertEquals("dates-$today-a.org:0", startKey)
        // Ключи строк — из layout (Week — завтра, не сегодня).
        fun rowKey(ordinal: Int): String? =
            AgendaCursor.rowKeys(AgendaLayout.items(stateOf())).getOrNull(ordinal)
        assertEquals(3, AgendaCursor.rowKeys(AgendaLayout.items(stateOf())).size)

        // C-s при закрытой панели — открыть; курсор не двигается, счётчик 0/0.
        pressCtrl(Key.S)
        composeRule.onNodeWithTag("agenda-search-panel").assertIsDisplayed()
        composeRule.onNodeWithTag("agenda-search-count").assertTextEquals("0/0")
        assertEquals(startKey, stateOf().cursorKey)

        // Запрос: курсор — на первый матч, счётчик 1/1.
        composeRule.onNodeWithTag("agenda-search-input").performTextInput("week")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("agenda-search-count").assertTextEquals("1/1")
        assertEquals(rowKey(2), stateOf().cursorKey)

        // Несколько матчей («e» — в Overdue и в Week): повторный C-s идёт
        // вперёд с заворотом, C-r — назад.
        composeRule.onNodeWithTag("agenda-search-input").performTextReplacement("e")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("agenda-search-count").assertTextEquals("1/2")
        assertEquals(rowKey(0), stateOf().cursorKey)
        pressCtrl(Key.S)
        composeRule.onNodeWithTag("agenda-search-count").assertTextEquals("2/2")
        assertEquals(rowKey(2), stateOf().cursorKey)
        pressCtrl(Key.S)
        composeRule.onNodeWithTag("agenda-search-count").assertTextEquals("1/2")
        assertEquals("заворот: снова первый матч", rowKey(0), stateOf().cursorKey)
        pressCtrl(Key.R)
        composeRule.onNodeWithTag("agenda-search-count").assertTextEquals("2/2")
        assertEquals(rowKey(2), stateOf().cursorKey)

        // C-g: панель закрыта, курсор — на стартовой строке (AC-3).
        pressCtrl(Key.G)
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag("agenda-search-panel").fetchSemanticsNodes().apply {
            assertTrue("панель закрыта", isEmpty())
        }
        assertEquals(startKey, stateOf().cursorKey)
    }

    @Test
    fun mxIsearch_opensTheSearchPanel() {
        setSearchContent()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("agenda-mx-fab").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("agenda-mx-fab").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("mx-sheet").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("mx-item-isearch-forward", useUnmergedTree = true).performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("agenda-search-panel").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("agenda-search-panel").assertIsDisplayed()
    }
}
