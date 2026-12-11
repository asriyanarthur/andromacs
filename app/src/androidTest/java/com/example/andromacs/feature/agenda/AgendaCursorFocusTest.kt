package com.example.andromacs.feature.agenda

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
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
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTextInput
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.andromacs.core.editor.EmacsMotion
import com.example.andromacs.core.editor.ListBuffer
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import com.example.andromacs.core.keys.KeyCode
import com.example.andromacs.ui.keys.performImeText
import com.example.andromacs.ui.keys.performKeyInput
import com.example.andromacs.ui.keys.toKeyCode

/**
 * Independent reviewer tests for the agenda key layer (S-053 FR-1/FR-4/FR-7,
 * T-289; S-061 buffer model ред. T-352): render/layout parity, motion commands,
 * inertness with the M-x sheet and the pending-row banner, focus restoration
 * and the journal on an empty agenda.
 *
 * The `point_*` reproducers descend from the S-053 review
 * (docs/reviews/S-053-review-cursor.md); they stay as regression guards,
 * projected to the character buffer (point/mark offsets, S-061).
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

    // ---- Buffer projection helpers (S-061) -------------------------------

    private fun bufferOf(state: AgendaUiState): ListBuffer =
        ListBuffer(AgendaBufferText.lines(AgendaLayout.items(state), state))

    private fun pointRowKey(state: AgendaUiState): String? {
        val line = bufferOf(state).rowOf(state.point)
        return AgendaLayout.items(state).getOrNull(line)?.key
    }

    private fun firstRowPoint(state: AgendaUiState): Int {
        val line = AgendaLayout.items(state).indexOfFirst { it is AgendaLayoutItem.Row }
        return bufferOf(state).offsetOf(line, 0)
    }

    private fun movePoint(state: AgendaUiState, cmd: EmacsMotion.Command): Int =
        EmacsMotion.move(bufferOf(state), state.point, cmd).offset

    /** A state with point already on the first task row (S-053 FR-9 entry). */
    private fun cursoredState(
        groups: AgendaGroups = groups(),
        now: LocalTime? = null,
    ): AgendaUiState {
        val base = AgendaUiState(groups = groups, loading = false, today = today, now = now)
        return base.copy(point = firstRowPoint(base))
    }

    private fun keyEvents(): List<LogRecord.Event> =
        AppLog.log.recentRecords()
            .filterIsInstance<LogRecord.Event>()
            .filter { it.name == "ui.agenda.key" }

    private fun focusAgenda() {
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

            for (tag in expected) {
                val nodes = composeRule.onAllNodesWithTag(tag).fetchSemanticsNodes()
                assertEquals("$candidate: $tag must be rendered exactly once", 1, nodes.size)
            }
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

    // ---- FR-2: motion commands reach the handler -------------------------

    @Test
    fun keys_motionCommandsMovePoint() {
        var state by mutableStateOf(cursoredState())
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = state,
                    onMove = { cmd, _ -> state = state.copy(point = movePoint(state, cmd)) },
                )
            }
        }
        focusAgenda()

        // Point opens on the first task row (overdue a.org:0 on today's line).
        assertEquals("dates-$today-a.org:0", pointRowKey(state))
        val start = state.point
        // C-f / C-b move by CHARACTER (point stays on the row).
        performKeyInput(KeyCode.F, ctrl = true)
        composeRule.waitForIdle()
        assertEquals(start + 1, state.point)
        assertEquals("dates-$today-a.org:0", pointRowKey(state))
        performKeyInput(KeyCode.B, ctrl = true)
        composeRule.waitForIdle()
        assertEquals(start, state.point)
        // n / p move by buffer LINE; the next task row is a.org:1.
        performKeyInput(KeyCode.N)
        composeRule.waitForIdle()
        assertEquals("dates-$today-a.org:1", pointRowKey(state))
        performKeyInput(KeyCode.P)
        composeRule.waitForIdle()
        assertEquals("dates-$today-a.org:0", pointRowKey(state))
    }

    // ---- FR-4: M-x sheet owns the letters --------------------------------

    @Test
    fun keys_areInertWhileMxSheetIsOpen_andWorkAgainAfterClose() {
        val cycles = mutableListOf<Pair<String, Int>>()
        var state by mutableStateOf(cursoredState())
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = state,
                    onOpenCapture = {},
                    onMove = { cmd, _ -> state = state.copy(point = movePoint(state, cmd)) },
                    onTodoAtCursor = { _ ->
                        val line = bufferOf(state).rowOf(state.point)
                        (AgendaLayout.items(state).getOrNull(line) as? AgendaLayoutItem.Row)
                            ?.entry?.let { cycles += it.filePath to it.startLine }
                    },
                )
            }
        }
        focusAgenda()

        performKeyInput(KeyCode.T)
        composeRule.waitForIdle()
        assertEquals(1, cycles.size)

        composeRule.onNodeWithTag("agenda-mx-fab").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("mx-sheet").assertIsDisplayed()
        performKeyInput(KeyCode.T)
        performKeyInput(KeyCode.N)
        composeRule.waitForIdle()
        assertEquals("sheet open: t must not write", 1, cycles.size)

        Espresso.pressBack()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("mx-sheet").assertDoesNotExist()
        performKeyInput(KeyCode.T)
        composeRule.waitForIdle()
        assertEquals("after the sheet closed t must write again", 2, cycles.size)
    }

    // ---- FR-4: pending-row ------------------------------------------------

    @Test
    fun keys_pendingRow_movesPointButNeverWrites() {
        val cycles = mutableListOf<Pair<String, Int>>()
        var state by mutableStateOf(cursoredState())
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = state,
                    pendingCommand = MxCommands.byId(MxCommands.ORG_TODO),
                    onMove = { cmd, _ -> state = state.copy(point = movePoint(state, cmd)) },
                    onTodoAtCursor = { _ ->
                        val line = bufferOf(state).rowOf(state.point)
                        (AgendaLayout.items(state).getOrNull(line) as? AgendaLayoutItem.Row)
                            ?.entry?.let { cycles += it.filePath to it.startLine }
                    },
                    onCycleTodo = { path, line -> cycles += path to line },
                )
            }
        }
        composeRule.onNodeWithTag("agenda-mx-target-banner").assertIsDisplayed()
        focusAgenda()

        performKeyInput(KeyCode.N)
        composeRule.waitForIdle()
        assertEquals("pending-row: n still moves point", "dates-$today-a.org:1", pointRowKey(state))

        performKeyInput(KeyCode.T)
        composeRule.waitForIdle()
        assertTrue("pending-row: t must not write", cycles.isEmpty())
    }

    // ---- §7: empty agenda -------------------------------------------------

    @Test
    fun point_emptyAgendaDoesNotJournalKeyPresses() {
        val repository = object : AgendaRepository {
            override suspend fun load(today: LocalDate, weekEnd: LocalDate) = AgendaGroups()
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

        performKeyInput(KeyCode.N)
        performKeyInput(KeyCode.T)
        performKeyInput(KeyCode.B)
        composeRule.waitForIdle()

        assertEquals(
            "no ui.agenda.key records on an empty agenda",
            emptyList<LogRecord.Event>(),
            keyEvents(),
        )
    }

    @Test
    fun point_errorStateDoesNotWriteBlindly() {
        val cycles = mutableListOf<Pair<String, Int>>()
        var state by mutableStateOf(
            cursoredState().copy(errorMessage = "Agenda failed"),
        )
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = state,
                    onMove = { cmd, _ -> state = state.copy(point = movePoint(state, cmd)) },
                    onTodoAtCursor = { _ ->
                        val line = bufferOf(state).rowOf(state.point)
                        (AgendaLayout.items(state).getOrNull(line) as? AgendaLayoutItem.Row)
                            ?.entry?.let { cycles += it.filePath to it.startLine }
                    },
                    onCycleTodo = { path, line -> cycles += path to line },
                )
            }
        }
        composeRule.onAllNodesWithText(context.getString(com.example.andromacs.R.string.agenda_error))
            .fetchSemanticsNodes()
        focusAgenda()

        performKeyInput(KeyCode.T)
        composeRule.waitForIdle()

        assertTrue("error state: t must not write to an invisible row, got $cycles", cycles.isEmpty())
        assertEquals(
            "error state: no ui.agenda.key records",
            emptyList<LogRecord.Event>(),
            keyEvents(),
        )
    }

    // ---- FR-5: a row under point is selected ------------------------------

    @Test
    fun point_selectedRowIsTheOneUnderPoint() {
        var state by mutableStateOf(cursoredState())
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = state,
                    onMove = { cmd, _ -> state = state.copy(point = movePoint(state, cmd)) },
                )
            }
        }
        focusAgenda()
        // Move point onto the today row (a.org:1).
        performKeyInput(KeyCode.N)
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("agenda-row-a.org-1").assertIsSelected()
        composeRule.onNodeWithTag("agenda-row-a.org-2").assertIsNotSelected()
    }

    // ---- FR-4: focus is taken by the screen itself -----------------------

    @Test
    fun agendaTakesKeyboardFocusWithoutATap() {
        var state by mutableStateOf(cursoredState())
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = state,
                    onMove = { cmd, _ -> state = state.copy(point = movePoint(state, cmd)) },
                )
            }
        }
        composeRule.waitForIdle()

        performKeyInput(KeyCode.N)
        composeRule.waitForIdle()

        assertEquals(
            "n must move point right after the screen is shown (no tap)",
            "dates-$today-a.org:1",
            pointRowKey(state),
        )
    }

    // ---- FR-4: DatePicker (pending-row) owns the keyboard -----------------

    @Test
    fun keys_areInertWhileThePlanningDatePickerIsOpen() {
        val cycles = mutableListOf<Pair<String, Int>>()
        var state by mutableStateOf(cursoredState())
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = state,
                    pendingCommand = MxCommands.byId(MxCommands.ORG_SCHEDULE),
                    onMove = { cmd, _ -> state = state.copy(point = movePoint(state, cmd)) },
                    onCycleTodo = { path, line -> cycles += path to line },
                    onSetPlanning = { _, _, _, _ -> },
                    onReadPlanningDate = { _, _, _ -> null },
                )
            }
        }
        focusAgenda()
        val pointBeforePicker = state.point

        // Single tap on the row runs the pending schedule command → DatePicker.
        composeRule.onNodeWithTag("agenda-row-a.org-0").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("agenda-mx-date-picker")
                .fetchSemanticsNodes().isNotEmpty()
        }

        performKeyInput(KeyCode.N)
        performKeyInput(KeyCode.T)
        composeRule.waitForIdle()

        assertEquals("DatePicker open: n must not move point", pointBeforePicker, state.point)
        assertTrue("DatePicker open: t must not write", cycles.isEmpty())
    }

    // ---- FR-7: the execution of `t` is journaled as ui.mx.command ---------

    @Test
    fun point_todoFromPointJournalsMxCommand() {
        composeRule.setContent {
            AndromacsTheme {
                AgendaRoute(
                    repository = object : AgendaRepository {
                        override suspend fun load(today: LocalDate, weekEnd: LocalDate) = groups()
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
        performKeyInput(KeyCode.T)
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

    @Test
    fun point_imeKeysJournalSourceIme() {
        composeRule.setContent {
            AndromacsTheme {
                AgendaRoute(
                    repository = object : AgendaRepository {
                        override suspend fun load(today: LocalDate, weekEnd: LocalDate) = groups()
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

        performImeText("n")
        composeRule.waitForIdle()
        performImeText("t")
        composeRule.waitForIdle()

        val keys = keyEvents()
        assertTrue("no ui.agenda.key records; got $keys", keys.isNotEmpty())
        assertTrue(
            "IME-built letters must journal source=ime, got ${keys.map { it.attributes["source"] }}",
            keys.all { it.attributes["source"] == "ime" },
        )
        assertTrue(
            "n/t must be journalled as next-line/org-todo",
            keys.mapNotNull { it.attributes["command"] }.toSet() ==
                setOf("next-line", "org-todo"),
        )
    }

    // ---- S-062 FR-4 (T-356): журнал клавиши и M-x идентичен ---------------

    private fun mxEvents(): List<LogRecord.Event> =
        AppLog.log.recentRecords()
            .filterIsInstance<LogRecord.Event>()
            .filter { it.name == "ui.mx.command" }

    /** Route с живыми edit-колбэками (VM сама ставит point на первую строку). */
    private fun setRouteContent(
        onOpen: (String, Int, Boolean) -> Unit = { _, _, _ -> },
    ) {
        composeRule.setContent {
            AndromacsTheme {
                AgendaRoute(
                    repository = object : AgendaRepository {
                        override suspend fun load(today: LocalDate, weekEnd: LocalDate) = groups()
                    },
                    indexStatusStore = IndexStatusStore(),
                    mirrorStatusStore = MirrorStatusStore(),
                    onBack = null,
                    onOpen = onOpen,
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
        // Урок флейков mx-* (AgendaScreenTest): открытая клавиатура перекрывает
        // FAB/палитру — гасим её после композиции, до тапов.
        runCatching { Espresso.closeSoftKeyboard() }
        focusAgenda()
    }

    @Test
    fun journal_scheduleKeyAndMxPathAreIdentical() {
        setRouteContent()

        // Клавиатурный путь: `s` → picker → отмена (no-op).
        performKeyInput(KeyCode.S)
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("agenda-mx-date-picker")
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Отмена").performClick()
        composeRule.waitForIdle()
        val keyPath = keyEvents().filter {
            it.attributes["command"] == MxCommands.ORG_AGENDA_SCHEDULE
        }
        val keyMx = mxEvents().filter {
            it.attributes["id"] == MxCommands.ORG_AGENDA_SCHEDULE
        }
        assertEquals(1, keyPath.size)
        assertEquals("hardware", keyPath.single().attributes["source"])
        assertEquals(1, keyMx.size)
        assertEquals("agenda-row", keyMx.single().attributes["target"])

        // M-x-путь: тот же исполнитель на строке под point (без pending-row).
        AppLog.install(EventLog())
        composeRule.onNodeWithTag("agenda-mx-fab").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("mx-sheet").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("mx-input").performTextInput("org-agenda-schedule")
        composeRule.onNodeWithTag("mx-item-org-agenda-schedule", useUnmergedTree = true)
            .performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("agenda-mx-date-picker")
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("agenda-mx-target-banner").assertDoesNotExist()
        composeRule.onNodeWithText("Отмена").performClick()
        composeRule.waitForIdle()
        val mxPath = keyEvents().filter {
            it.attributes["command"] == MxCommands.ORG_AGENDA_SCHEDULE
        }
        val mxMx = mxEvents().filter {
            it.attributes["id"] == MxCommands.ORG_AGENDA_SCHEDULE
        }
        assertEquals(1, mxPath.size)
        assertEquals("mx", mxPath.single().attributes["source"])
        assertEquals(1, mxMx.size)
        assertEquals("agenda-row", mxMx.single().attributes["target"])
        // FR-4/AC-3: события идентичны, кроме source (hardware vs mx).
        assertEquals(
            keyPath.single().attributes - "source",
            mxPath.single().attributes - "source",
        )
        assertEquals(keyMx.single().attributes, mxMx.single().attributes)
    }

    @Test
    fun journal_retAndCuRetUseRegistryNames() {
        var opened: Triple<String, Int, Boolean>? = null
        setRouteContent(onOpen = { path, line, focus -> opened = Triple(path, line, focus) })

        // RET — org-agenda-open (прежнее журнальное `ret` заменено, FR-4).
        performKeyInput(KeyCode.ENTER)
        composeRule.waitForIdle()
        assertEquals(Triple("a.org", 0, false), opened)
        assertTrue(
            keyEvents().any {
                it.attributes["command"] == MxCommands.ORG_AGENDA_OPEN &&
                    it.attributes["source"] == "hardware"
            },
        )

        // C-u RET — org-narrow-to-subtree на строке под point (focus=true).
        opened = null
        performKeyInput(KeyCode.U, ctrl = true)
        performKeyInput(KeyCode.ENTER)
        composeRule.waitForIdle()
        assertEquals(Triple("a.org", 0, true), opened)
        assertTrue(
            keyEvents().any {
                it.attributes["command"] == MxCommands.ORG_NARROW_TO_SUBTREE
            },
        )
        assertTrue(
            mxEvents().any {
                it.attributes["id"] == MxCommands.ORG_NARROW_TO_SUBTREE &&
                    it.attributes["target"] == "agenda-row"
            },
        )
    }

    @Test
    fun journal_openKeyAndMxPathAreIdentical() {
        // m-5 (ревью M84): паритет журнала для org-agenda-open (RET vs M-x).
        var opened = 0
        setRouteContent(onOpen = { _, _, _ -> opened++ })

        performKeyInput(KeyCode.ENTER)
        composeRule.waitForIdle()
        assertEquals(1, opened)
        val keyPath = keyEvents().filter {
            it.attributes["command"] == MxCommands.ORG_AGENDA_OPEN
        }
        assertEquals(1, keyPath.size)
        assertEquals("hardware", keyPath.single().attributes["source"])

        AppLog.install(EventLog())
        composeRule.onNodeWithTag("agenda-mx-fab").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("mx-sheet").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("mx-input").performTextInput("org-agenda-open")
        composeRule.onNodeWithTag("mx-item-org-agenda-open", useUnmergedTree = true)
            .performClick()
        composeRule.waitForIdle()
        assertEquals(2, opened)
        val mxPath = keyEvents().filter {
            it.attributes["command"] == MxCommands.ORG_AGENDA_OPEN
        }
        assertEquals(1, mxPath.size)
        assertEquals("mx", mxPath.single().attributes["source"])
        assertEquals(
            keyPath.single().attributes - "source",
            mxPath.single().attributes - "source",
        )
    }

    // ---- FR-6: the point row is scrolled into view ------------------------

    @Test
    fun layout_engineRowsForTwoDaysDoNotCrashTheList() {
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
        composeRule.onNodeWithTag("agenda-day-$today").assertIsDisplayed()
        composeRule.onNodeWithTag("agenda-day-$tomorrow").assertIsDisplayed()
    }

    @Test
    fun point_scrollsAcrossTheTimeGridSoTheNextRowStaysVisible() {
        // T-307 D-1: the dates view interleaves the grid/`now` between rows; a
        // neighbouring-task-row step must still scroll (shouldFollow ordinals).
        val now = LocalTime.of(13, 15)
        val rows = (0 until 144).map { index ->
            entry("Row $index", line = index, start = LocalTime.of(index / 6, (index % 6) * 10))
        }
        val base = AgendaUiState(
            groups = AgendaGroups(today = rows), loading = false, today = today, now = now,
        )
        // Point on row 79 (13:10); row 80 (13:20) is separated by the `now` line.
        val items = AgendaLayout.items(base)
        val line79 = items.indexOfFirst { it is AgendaLayoutItem.Row && it.entry.startLine == 79 }
        var state by mutableStateOf(base.copy(point = bufferOf(base).offsetOf(line79, 0)))
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = state,
                    onMove = { cmd, _ -> state = state.copy(point = movePoint(state, cmd)) },
                )
            }
        }
        focusAgenda()

        val line80 = items.indexOfFirst { it is AgendaLayoutItem.Row && it.entry.startLine == 80 }
        assertTrue("now must separate the rows: $line79 vs $line80", abs(line80 - line79) > 1)
        val rowLines = AgendaBufferText.rowLineIndices(items)
        assertTrue(
            AgendaBufferText.shouldFollow(line79, line80, rowLines.indexOf(line79), rowLines.indexOf(line80)),
        )

        val listBounds = composeRule.onNodeWithTag("agenda-list").fetchSemanticsNode().boundsInRoot
        val visibleBefore = composeRule.onAllNodesWithTag("agenda-row-a.org-80")
            .fetchSemanticsNodes()
            .any { node ->
                val b = node.boundsInRoot
                b.bottom > listBounds.top && b.top < listBounds.bottom
            }
        assertFalse("row 80 must be outside the viewport before n", visibleBefore)

        performKeyInput(KeyCode.N)
        composeRule.waitUntil(5_000) {
            val nodes = composeRule.onAllNodesWithTag("agenda-row-a.org-80").fetchSemanticsNodes()
            if (nodes.isEmpty()) return@waitUntil false
            val bounds = nodes.first().boundsInRoot
            bounds.top >= listBounds.top && bounds.bottom <= listBounds.bottom
        }
    }

    @Test
    fun point_movesTheListSoTheRowStaysVisible() {
        val rows = (0 until 80).map { index -> entry("Row $index", line = index, due = today) }
        var state by mutableStateOf(cursoredState(AgendaGroups(today = rows)))
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = state,
                    onMove = { cmd, _ -> state = state.copy(point = movePoint(state, cmd)) },
                )
            }
        }
        focusAgenda()
        repeat(60) {
            performKeyInput(KeyCode.N)
            composeRule.waitForIdle()
        }
        val key = pointRowKey(state)!!
        val cursorTag = "agenda-row-" + AgendaLayout.identityOf(key).replaceFirst(":", "-")
        val node = composeRule.onNodeWithTag(cursorTag).fetchSemanticsNode()
        val bounds = node.boundsInRoot
        val listBounds = composeRule.onNodeWithTag("agenda-list").fetchSemanticsNode().boundsInRoot
        assertTrue(
            "point row must be inside the list viewport: row=$bounds list=$listBounds",
            bounds.top >= listBounds.top && bounds.bottom <= listBounds.bottom,
        )
    }

    // ---- S-058 FR-3 (T-311): C-v/M-v — едет окно, point остаётся видимым ---

    private fun pressPageKey(key: Key, ctrl: Boolean = false, alt: Boolean = false) {
        performKeyInput(key.toKeyCode(), ctrl = ctrl, alt = alt)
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
    fun page_ctrlV_scrollsTheWindow_altVBack_andPointStaysVisible() {
        val rows = (0 until 80).map { index -> entry("Row $index", line = index, due = today) }
        var state by mutableStateOf(cursoredState(AgendaGroups(today = rows)))
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = state,
                    onMove = { cmd, _ -> state = state.copy(point = movePoint(state, cmd)) },
                    onSetPoint = { offset -> state = state.copy(point = offset) },
                )
            }
        }
        focusAgenda()
        val listBounds = composeRule.onNodeWithTag("agenda-list").fetchSemanticsNode().boundsInRoot
        // Верхний content-padding списка (зона паддинга видима, PageScroll.snapCutPx (T-379)).
        val padTop = composeRule.onNodeWithTag("agenda-day-$today")
            .fetchSemanticsNode().boundsInRoot.top - listBounds.top

        fun cursorTag(): String? =
            pointRowKey(state)?.let { "agenda-row-" + AgendaLayout.identityOf(it).replaceFirst(":", "-") }

        fun cursorInsideViewport(): Boolean {
            val tag = cursorTag() ?: return false
            val nodes = composeRule.onAllNodesWithTag(tag).fetchSemanticsNodes()
            if (nodes.isEmpty()) return false
            val bounds = nodes.first().boundsInRoot
            return bounds.top >= listBounds.top && bounds.bottom <= listBounds.bottom
        }

        fun cursorLine(): Int =
            (AgendaLayout.items(state).getOrNull(bufferOf(state).rowOf(state.point))
                as? AgendaLayoutItem.Row)?.entry?.startLine ?: -1

        fun rowTagOfLine(line: Int): String {
            val item = AgendaLayout.items(state)
                .first { it is AgendaLayoutItem.Row && it.entry.startLine == line }
            return "agenda-row-" + AgendaLayout.identityOf((item as AgendaLayoutItem.Row).key)
                .replaceFirst(":", "-")
        }

        /** Строка point — первая видимая (ниже — только за экраном). */
        fun cursorIsFirstVisible(): Boolean {
            val tag = cursorTag() ?: return false
            val visible = agendaRowsInsideViewport(listBounds)
            return visible.isNotEmpty() && visible.minBy { it.second.top }.first == tag
        }

        // Point on the second row — visible base.
        pressPageKey(Key.N)
        assertTrue("point виден до страницы", cursorInsideViewport())
        val visibleBefore = agendaRowsInsideViewport(listBounds).size
        assertTrue("на экране больше трёх строк: $visibleBefore", visibleBefore > 3)

        // C-v: окно едет, point прижимается к первой видимой строке.
        pressPageKey(Key.V, ctrl = true)
        assertTrue("point прижат к видимой строке", cursorInsideViewport())
        val clampedLine = cursorLine()
        assertTrue("прижатие — вперёд по списку: $clampedLine", clampedLine > 1)
        // Регрессионный страж дефекта круга 2: C-v катит ОКНО на страницу
        // (visible − 2), а не двигает point на одну строку (EmacsMotion.SCROLL_UP
        // как движение). Строка «Row N» имеет startLine=N, поэтому clampedLine —
        // ordinal строки: страница не короче половины окна.
        assertTrue(
            "страница не короче половины окна: $clampedLine (visible=$visibleBefore)",
            clampedLine >= (visibleBefore - 2) / 2,
        )
        // Ревью T-352 D-9: кламп не «слишком рано» — строка перед point не
        // должна быть ЦЕЛИКОМ в контент-viewport (сразу после C-v, до M-v).
        // Верхний край контента = listTop + contentPadding: срезанная строка
        // после snap живёт в зоне паддинга (PageScroll.snapCutPx (T-379)); padTop меряем по
        // заголовку дня на нулевом скролле.
        val prevNodes = composeRule.onAllNodesWithTag(rowTagOfLine(clampedLine - 1))
            .fetchSemanticsNodes()
        assertTrue(
            "строка перед point не целиком в контент-viewport (кламп не «слишком рано»)",
            prevNodes.isEmpty() ||
                prevNodes.first().boundsInRoot.bottom <= listBounds.top + padTop + 1f,
        )

        // M-v: окно возвращается, point остаётся пока строка видна.
        val beforeBack = state.point
        pressPageKey(Key.V, alt = true)
        assertTrue("после M-v point виден", cursorInsideViewport())
        assertEquals("M-v: point остаётся, пока строка видна", beforeBack, state.point)

        // Ревью T-352 D-9: восстановленные края S-058 FR-3 (утрачены при
        // миграции круга 2): начало/конец списка.
        assertFalse("строка point больше не первая видимая", cursorIsFirstVisible())

        // Второй M-v доходит до начала списка: заголовок дня вытесняет строку
        // point — point прижимается к ПОСЛЕДНЕЙ ЦЕЛИКОМ видимой строке.
        pressPageKey(Key.V, alt = true)
        assertTrue("у начала списка point виден", cursorInsideViewport())
        val visibleAtTop = agendaRowsInsideViewport(listBounds).sortedBy { it.second.top }
        val lastLine = visibleAtTop.last().first.substringAfterLast('-').toInt()
        assertTrue(
            "point в одной из двух последних видимых строк: ${cursorLine()} last=$lastLine",
            cursorLine() >= lastLine - 1,
        )

        // До конца списка: на каждой странице point виден; у края страница
        // инертна — point НЕ прыгает к последней строке (Emacs:
        // `scroll-error-top-bottom` nil).
        repeat(60) {
            pressPageKey(Key.V, ctrl = true)
            assertTrue("point виден после страницы (point=${state.point})", cursorInsideViewport())
        }
        val atEnd = state.point
        assertTrue(cursorInsideViewport())
        pressPageKey(Key.V, ctrl = true)
        assertEquals("за последней строкой point не прыгает к концу", atEnd, state.point)
        assertTrue(cursorInsideViewport())

        // M-v с конца: point на месте, пока строка видна.
        pressPageKey(Key.V, alt = true)
        assertTrue("после M-v с конца point виден", cursorInsideViewport())
        assertEquals(atEnd, state.point)

        // Журнал: страницы записаны Emacs-именами.
        val commands = keyEvents().mapNotNull { it.attributes["command"] }
        assertTrue("журнал содержит scroll-up-command: $commands", "scroll-up-command" in commands)
        assertTrue("журнал содержит scroll-down-command: $commands", "scroll-down-command" in commands)
    }

    @Test
    fun page_initialPointOnHeader_scrollsTheWindow_andClampsPoint() {
        // Edge S-058 §8 в буферной модели (ревью T-352 D-9): point=0 на
        // заголовке — существующий point (null-курсора S-058 больше нет);
        // страница катит окно и клампит point к видимой строке (FR-3),
        // не «изобретая» point в конце списка.
        val rows = (0 until 80).map { index -> entry("Row $index", line = index, due = today) }
        var state by mutableStateOf(
            AgendaUiState(groups = AgendaGroups(today = rows), loading = false, today = today),
        )
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = state,
                    onMove = { cmd, _ -> state = state.copy(point = movePoint(state, cmd)) },
                    onSetPoint = { offset -> state = state.copy(point = offset) },
                )
            }
        }
        focusAgenda()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("agenda-row-a.org-0").fetchSemanticsNodes().isNotEmpty()
        }
        val top = composeRule.verticalScrollValue("agenda-list")
        pressPageKey(Key.V, ctrl = true)
        // Ревью T-352 D-9: в буферной модели point=0 (заголовок) — СУЩЕСТВУЮЩИЙ
        // point, а не null-курсор S-058 §8: страница клампит его к видимой
        // строке (FR-3), но не «изобретает» point в конце списка.
        assertTrue("point прижат вперёд к видимой строке: ${state.point}", state.point > 0)
        assertTrue("point не прыгнул в конец буфера", state.point < bufferOf(state).length)
        val paged = composeRule.verticalScrollValue("agenda-list")
        assertTrue("C-v катит окно: $top → $paged", paged > top)

        pressPageKey(Key.V, alt = true)
        val back = composeRule.verticalScrollValue("agenda-list")
        assertTrue("M-v катит окно назад: $paged → $back", back < paged)
    }

    // ---- S-058 FR-5 (T-312): isearch по строкам повестки -------------------

    private fun pressCtrl(key: Key) {
        performKeyInput(key.toKeyCode(), ctrl = true)
        composeRule.waitForIdle()
    }

    private fun setSearchContent(): () -> AgendaUiState {
        var state by mutableStateOf(cursoredState())
        var search by mutableStateOf(false)
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = state,
                    onMove = { cmd, _ -> state = state.copy(point = movePoint(state, cmd)) },
                    onSetPoint = { offset -> state = state.copy(point = offset) },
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
    fun isearch_ctrlS_opensThePanel_jumpsToMatches_andCtrlG_restoresPoint() {
        val stateOf = setSearchContent()
        val startPoint = stateOf().point
        assertEquals("dates-$today-a.org:0", pointRowKey(stateOf()))
        fun rowKey(ordinal: Int): String? =
            AgendaLayout.items(stateOf()).filterIsInstance<AgendaLayoutItem.Row>()
                .map { it.key }.getOrNull(ordinal)
        assertEquals(3, AgendaLayout.items(stateOf()).filterIsInstance<AgendaLayoutItem.Row>().size)

        pressCtrl(Key.S)
        composeRule.onNodeWithTag("agenda-search-panel").assertIsDisplayed()
        composeRule.onNodeWithTag("agenda-search-count").assertTextEquals("0/0")
        assertEquals(startPoint, stateOf().point)

        composeRule.onNodeWithTag("agenda-search-input").performTextInput("week")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("agenda-search-count").assertTextEquals("1/1")
        assertEquals(rowKey(2), pointRowKey(stateOf()))

        composeRule.onNodeWithTag("agenda-search-input").performTextReplacement("e")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("agenda-search-count").assertTextEquals("1/2")
        assertEquals(rowKey(0), pointRowKey(stateOf()))
        pressCtrl(Key.S)
        composeRule.onNodeWithTag("agenda-search-count").assertTextEquals("2/2")
        assertEquals(rowKey(2), pointRowKey(stateOf()))
        pressCtrl(Key.S)
        composeRule.onNodeWithTag("agenda-search-count").assertTextEquals("1/2")
        assertEquals("заворот: снова первый матч", rowKey(0), pointRowKey(stateOf()))
        pressCtrl(Key.R)
        composeRule.onNodeWithTag("agenda-search-count").assertTextEquals("2/2")
        assertEquals(rowKey(2), pointRowKey(stateOf()))

        pressCtrl(Key.G)
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag("agenda-search-panel").fetchSemanticsNodes().apply {
            assertTrue("панель закрыта", isEmpty())
        }
        assertEquals(startPoint, stateOf().point)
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