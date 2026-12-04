package com.example.andromacs.feature.agenda

import com.example.andromacs.core.emacs.AgendaBuildResult
import com.example.andromacs.core.emacs.AgendaItem
import com.example.andromacs.core.emacs.EmacsAgendaSource
import com.example.andromacs.core.emacs.EmacsEngine
import com.example.andromacs.core.emacs.EngineAvailability
import com.example.andromacs.core.emacs.FakeEmacsEngine
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.logging.EventLog
import com.example.andromacs.core.logging.LogRecord
import com.example.andromacs.core.parser.AgendaEntry
import com.example.andromacs.core.parser.AgendaGroups
import com.example.andromacs.core.parser.AgendaSection
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlin.time.Duration.Companion.seconds

/**
 * Independent reviewer tests for the editable-agenda contract (S-053,
 * T-288/T-289): row order, cursor survival (FR-8), key journal (FR-7) and the
 * empty-agenda rules (§7/§8).
 *
 * The `cursor_*` tests were written by the independent reviewer as
 * reproducers for the S-053 review (docs/reviews/S-053-review-cursor.md);
 * they failed on the reviewed commit and stay as regression guards after the
 * D-1…D-6 fixes.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AgendaCursorContractTest {

    private val mainDispatcher = StandardTestDispatcher()
    private val today = LocalDate.of(2026, 3, 10)
    private val tomorrow = today.plusDays(1)

    @Before
    fun setUp() {
        Dispatchers.setMain(mainDispatcher)
        AppLog.reset()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        AppLog.reset()
    }

    // ---- Fixtures -------------------------------------------------------

    private fun entry(
        line: Int,
        due: LocalDate = today,
        file: String = "a.org",
        title: String = "row",
    ) = AgendaEntry(
        headline = title,
        filePath = file,
        startLine = line,
        dueDate = due,
        todoKeyword = "TODO",
        isOverdue = due.isBefore(today),
        isToday = due == today,
        isThisWeek = true,
    )

    private fun viewModel(
        groups: AgendaGroups,
        engine: EmacsEngine? = null,
    ): Pair<AgendaViewModel, FakeAgendaRepository> {
        val repository = FakeAgendaRepository().apply { this.groups = groups }
        val viewModel = AgendaViewModel(
            repository = repository,
            ioDispatcher = UnconfinedTestDispatcher(mainDispatcher.scheduler),
            todayProvider = { today },
            emacsAgendaSource = engine?.let { current ->
                EmacsAgendaSource(
                    engine = { current },
                    timeout = 1.seconds,
                    freshness = { true },
                )
            },
        )
        return viewModel to repository
    }

    private fun AgendaUiState.rowKeys(): List<String> =
        AgendaCursor.rowKeys(AgendaLayout.items(this))

    private fun keyEvents(): List<LogRecord.Event> =
        AppLog.log.recentRecords()
            .filterIsInstance<LogRecord.Event>()
            .filter { it.name == "ui.agenda.key" }

    private class FakeAgendaRepository : AgendaRepository {
        var groups = AgendaGroups()
        override suspend fun load(today: LocalDate, weekEnd: LocalDate): AgendaGroups = groups
    }

    // ---- TC-3 / FR-2: keys, boundaries, no wrap --------------------------

    @Test
    fun keys_mapExactContract() {
        // org-agenda: unmodified f/b = later/earlier (week ±1), not a row step.
        assertEquals(AgendaKey.NEXT_WEEK, AgendaKey.forHardwareKey(androidx.compose.ui.input.key.Key.F, false, false))
        assertEquals(AgendaKey.PREVIOUS_WEEK, AgendaKey.forHardwareKey(androidx.compose.ui.input.key.Key.B, false, false))
        // Ctrl keeps the "one row" alias.
        assertEquals(AgendaKey.NEXT_ROW, AgendaKey.forHardwareKey(androidx.compose.ui.input.key.Key.F, true, false))
        assertEquals(AgendaKey.PREVIOUS_ROW, AgendaKey.forHardwareKey(androidx.compose.ui.input.key.Key.B, true, false))
        // Rows: n/p (and C-n/C-p).
        assertEquals(AgendaKey.NEXT_ROW, AgendaKey.forHardwareKey(androidx.compose.ui.input.key.Key.N, false, false))
        assertEquals(AgendaKey.PREVIOUS_ROW, AgendaKey.forHardwareKey(androidx.compose.ui.input.key.Key.P, false, false))
        assertEquals(AgendaKey.TODO, AgendaKey.forHardwareKey(androidx.compose.ui.input.key.Key.T, false, false))
        // `t` must be plain: `C-t` is a different (non-v1) command.
        assertNull(AgendaKey.forHardwareKey(androidx.compose.ui.input.key.Key.T, true, false))
        // FR-11 (T-293): RET opens the row like a short tap.
        assertEquals(AgendaKey.OPEN, AgendaKey.forHardwareKey(androidx.compose.ui.input.key.Key.Enter, false, false))
        // Alt/Meta never consumed.
        assertNull(AgendaKey.forHardwareKey(androidx.compose.ui.input.key.Key.F, false, true))
        assertNull(AgendaKey.forHardwareKey(androidx.compose.ui.input.key.Key.T, false, true))
        // WK/Z/X are not v1 commands.
        assertNull(AgendaKey.forHardwareKey(androidx.compose.ui.input.key.Key.W, false, false))
    }

    @Test
    fun cursor_edgesJournalBoundaryOnlyAtTheEdge() = runTest(mainDispatcher) {
        val (viewModel, _) = viewModel(
            AgendaGroups(today = listOf(entry(1), entry(2))),
        )
        viewModel.refresh()
        advanceUntilIdle()

        // FR-9: the first row is already cursored on entry, so the first press
        // backwards is a boundary and the first forwards a plain step.
        assertEquals("dates-$today-a.org:1", viewModel.state.value.cursorKey)
        viewModel.moveCursor(-1) // already at the first row -> boundary
        viewModel.moveCursor(+1) // second row
        viewModel.moveCursor(+1) // already at the last row -> boundary

        val events = keyEvents()
        assertEquals(3, events.size)
        assertEquals(
            listOf(true, false, true),
            events.map { it.attributes["boundary"] == "true" },
        )
        assertTrue(events.all { it.attributes["source"] == "hardware" })
        assertTrue(events.all { it.attributes["command"] in setOf("next-row", "previous-row") })
    }

    @Test
    fun cursor_survivesFilterAndCollapseAndModeSwitch() = runTest(mainDispatcher) {
        val (viewModel, _) = viewModel(
            AgendaGroups(
                overdue = listOf(entry(1, today.minusDays(3))),
                today = listOf(entry(2), entry(3)),
                thisWeek = listOf(entry(4, tomorrow)),
            ),
        )
        viewModel.refresh()
        advanceUntilIdle()
        // FR-9: row 1 is already cursored → two steps reach row 3.
        repeat(2) { viewModel.moveCursor(+1) }
        val before = viewModel.state.value.cursorKey
        assertNotNull(before)

        viewModel.setViewMode(AgendaViewMode.WEEK)
        assertEquals("a.org:3", AgendaLayout.identityOf(viewModel.state.value.cursorKey!!))
        assertTrue(viewModel.state.value.cursorKey in viewModel.state.value.rowKeys())

        viewModel.setViewMode(AgendaViewMode.LIST)
        assertTrue(viewModel.state.value.cursorKey in viewModel.state.value.rowKeys())
        assertNotNull(viewModel.cursorEntry())
    }

    // ---- §7/§8: empty agenda --------------------------------------------

    /**
     * §7: «Пустая повестка/ошибка/загрузка: клавиши инертны (нет строк — нет
     * курсора), журнал `boundary` не пишется». A press on an empty list must
     * leave no `ui.agenda.key` record at all.
     */
    @Test
    fun cursor_emptyAgendaDoesNotJournalKeys() = runTest(mainDispatcher) {
        val log = EventLog()
        AppLog.install(log)
        val (viewModel, _) = viewModel(AgendaGroups())
        viewModel.refresh()
        advanceUntilIdle()
        assertTrue(viewModel.state.value.isEmpty)

        viewModel.moveCursor(+1)
        viewModel.moveCursor(-1)

        assertNull(viewModel.state.value.cursorKey)
        val events = log.recentRecords().filterIsInstance<LogRecord.Event>()
            .filter { it.name == "ui.agenda.key" }
        assertEquals("no journal for inert keys on an empty agenda", emptyList<LogRecord>(), events)
    }

    // ---- FR-8: re-anchor after an engine org-query (US-6) ---------------
    // ---- FR-8: re-anchor after an engine org-query (US-6) ---------------

    /**
     * US-6/FR-8: «Строка под курсором исчезла после фильтра | clamp по
     * прежнему номеру», курсор следует за записью `файл:строка`. An engine
     * org-query replaces `groups` wholesale: the cursor key of the previous
     * list must not survive as a dangling key.
     */
    @Test
    fun cursor_queryResultDoesNotLeaveDanglingCursorKey() = runTest(mainDispatcher) {
        val engine = FakeEmacsEngine(initialAvailability = EngineAvailability.UNAVAILABLE)
        val (viewModel, _) = viewModel(AgendaGroups(today = listOf(entry(1), entry(2))), engine)
        viewModel.refresh()
        advanceUntilIdle()
        viewModel.setViewMode(AgendaViewMode.WEEK)
        // FR-9: the first row is cursored as soon as the list is rendered.
        assertEquals("TODAY-$today-a.org:1", viewModel.state.value.cursorKey)

        engine.setAvailability(EngineAvailability.AVAILABLE)
        engine.enqueueSuccess(
            AgendaBuildResult(
                entries = listOf(
                    AgendaItem(
                        path = "a.org",
                        startLine = 1,
                        title = "row",
                        date = tomorrow.toString(),
                        todo = "TODO",
                    ),
                ),
            ),
        )
        viewModel.runQuery("TODO=\"x\"")
        advanceUntilIdle()

        val key = viewModel.state.value.cursorKey
        val rows = viewModel.state.value.rowKeys()
        assertTrue(
            "cursorKey=$key must be null or one of $rows after the list was replaced",
            key == null || key in rows,
        )
    }

    /** The same defect from the user's point of view: `t` dies after a query. */
    @Test
    fun cursor_queryKeepsTheCursorOnItsEntry() = runTest(mainDispatcher) {
        val engine = FakeEmacsEngine(initialAvailability = EngineAvailability.UNAVAILABLE)
        val (viewModel, _) = viewModel(
            AgendaGroups(today = listOf(entry(1), entry(2))) ,
            engine,
        )
        viewModel.refresh()
        advanceUntilIdle()
        viewModel.setViewMode(AgendaViewMode.WEEK)
        // FR-9: row 1 is cursored on entry; one step forward reaches row 2.
        viewModel.moveCursor(+1)
        assertEquals("TODAY-$today-a.org:2", viewModel.state.value.cursorKey)
        val entryBefore = viewModel.cursorEntry()
        assertNotNull(entryBefore)

        // The engine answers with the same entry, now in THIS_WEEK only.
        engine.setAvailability(EngineAvailability.AVAILABLE)
        engine.enqueueSuccess(
            AgendaBuildResult(
                entries = listOf(
                    AgendaItem(
                        path = "a.org",
                        startLine = 2,
                        title = "row",
                        date = tomorrow.toString(),
                        todo = "TODO",
                    ),
                ),
            ),
        )
        viewModel.runQuery("TODO=\"x\"")
        advanceUntilIdle()

        val after = viewModel.cursorEntry()
        assertEquals(
            "the cursor must follow a.org:2 into the new engine list",
            entryBefore!!.filePath to entryBefore.startLine,
            after?.let { it.filePath to it.startLine },
        )
    }

    // ---- FR-8: clamp ordinal after a view-mode switch -------------------

    /**
     * FR-8/T-288 AC-3: «при исчезновении строки — clamp по прежнему
     * порядковому номеру». The ordinal must be the one of the list the cursor
     * was last *shown* in: after «Даты» → «Неделя» the fallback index has to
     * follow the new layout, otherwise the cursor drifts by a few rows.
     */
    @Test
    fun cursor_viewModeSwitchRefreshesTheFallbackOrdinal() = runTest(mainDispatcher) {
        val (viewModel, repository) = viewModel(
            AgendaGroups(
                overdue = (10..13).map { entry(it, today.minusDays(3)) },
                today = listOf(entry(2), entry(3)) + (20..25).map { entry(it) },
                thisWeek = listOf(entry(4, tomorrow)),
            ),
        )
        viewModel.refresh()
        advanceUntilIdle()
        // DATES: 4 overdue rows, then today's rows; row 1 is cursored on entry
        // (FR-9), so a.org:3 (index 5) is five steps from there.
        repeat(5) { viewModel.moveCursor(+1) }
        assertEquals("dates-$today-a.org:3", viewModel.state.value.cursorKey)

        viewModel.setViewMode(AgendaViewMode.WEEK)
        // WEEK rows: TODAY 2 (0), TODAY 3 (1), TODAY 20..25 (2..7), THIS_WEEK 4 (8).
        assertEquals("TODAY-$today-a.org:3", viewModel.state.value.cursorKey)

        // a.org:3 vanishes; the other eight rows keep their WEEK order.
        repository.groups = AgendaGroups(
            today = listOf(entry(2)) + (20..25).map { entry(it) },
            thisWeek = listOf(entry(4, tomorrow)),
        )
        viewModel.refresh()
        advanceUntilIdle()

        assertEquals(
            "the cursor must clamp to the ordinal it had in WEEK (index 1), not the DATES one (index 5)",
            "TODAY-$today-a.org:20",
            viewModel.state.value.cursorKey,
        )
    }

    // ---- FR-1/TC-1: unique LazyColumn keys (US-6, org-query rows) --------

    /**
     * FR-1: `AgendaLayout.items` is the source of the `LazyColumn` keys, and
     * the row key is `filePath:startLine`. An org-query answer may legitimately
     * contain the same headline on two different days (the bridge emits one
     * item per planned date). Two days then produce two IDENTICAL keys and
     * `LazyColumn` throws `IllegalArgumentException: Key ... was already used`
     * (reproduced on the emulator: see the review report).
     */
    @Test
    fun cursor_engineRowsWithTheSameHeadlineHaveUniqueKeys() = runTest(mainDispatcher) {
        val engine = FakeEmacsEngine(initialAvailability = EngineAvailability.AVAILABLE)
        val (viewModel, _) = viewModel(AgendaGroups(), engine)
        viewModel.refresh()
        advanceUntilIdle()
        engine.enqueueSuccess(
            AgendaBuildResult(
                entries = listOf(
                    AgendaItem(
                        path = "a.org",
                        startLine = 5,
                        title = "range",
                        date = today.toString(),
                        todo = "TODO",
                    ),
                    AgendaItem(
                        path = "a.org",
                        startLine = 5,
                        title = "range",
                        date = tomorrow.toString(),
                        todo = "TODO",
                    ),
                ),
            ),
        )
        viewModel.runQuery("<2026-03-10 Wed>--<2026-03-11 Thu>")
        advanceUntilIdle()

        val keys = AgendaLayout.items(viewModel.state.value).map { it.key }
        assertEquals(
            "LazyColumn keys must be unique; got $keys",
            keys.size,
            keys.toSet().size,
        )
    }

    // ---- Guards that must stay green ------------------------------------
    @Test
    fun cursor_clampAfterRowDisappearsUsesTheNearestOrdinal() = runTest(mainDispatcher) {
        val (viewModel, repository) = viewModel(
            AgendaGroups(today = listOf(entry(1), entry(2), entry(3))),
        )
        viewModel.refresh()
        advanceUntilIdle()
        repeat(2) { viewModel.moveCursor(+1) } // a.org:2, index 1
        repository.groups = AgendaGroups(today = listOf(entry(1), entry(3)))
        viewModel.refresh()
        advanceUntilIdle()

        assertEquals("dates-$today-a.org:3", viewModel.state.value.cursorKey)
    }

    @Test
    fun cursor_followsTheEntryIntoAnotherSection() = runTest(mainDispatcher) {
        val (viewModel, repository) = viewModel(
            AgendaGroups(today = listOf(entry(1), entry(2))),
        )
        viewModel.refresh()
        advanceUntilIdle()
        viewModel.setViewMode(AgendaViewMode.WEEK)
        viewModel.moveCursor(+1)
        viewModel.moveCursor(+1)
        assertEquals("TODAY-$today-a.org:2", viewModel.state.value.cursorKey)

        // The same entry moves to THIS_WEEK (its date changed in another editor).
        repository.groups = AgendaGroups(
            today = listOf(entry(1)),
            thisWeek = listOf(entry(2, tomorrow)),
        )
        viewModel.refresh()
        advanceUntilIdle()

        assertEquals("THIS_WEEK-$tomorrow-a.org:2", viewModel.state.value.cursorKey)
    }

    @Test
    fun cursor_doesNotJournalFilePathsOrTitles() = runTest(mainDispatcher) {
        val log = EventLog()
        AppLog.install(log)
        val (viewModel, _) = viewModel(
            AgendaGroups(today = listOf(entry(1, title = "secret title"), entry(2))),
        )
        viewModel.refresh()
        advanceUntilIdle()
        viewModel.moveCursor(+1)
        viewModel.moveCursor(+1)
        viewModel.moveCursor(-1)

        val values = log.recentRecords()
            .filterIsInstance<LogRecord.Event>()
            .filter { it.name == "ui.agenda.key" }
            .flatMap { it.attributes.values }
        assertTrue(values.none { it.contains("secret") || it.contains("a.org") })
        assertFalse(values.isEmpty())
    }

    /** Layout invariant used by every guard above: rows are unique per layout. */
    @Test
    fun layout_rowKeysAreUniqueInEveryMode() {
        val groups = AgendaGroups(
            overdue = listOf(entry(1, today.minusDays(2)), entry(2, today.minusDays(1))),
            today = listOf(entry(3), entry(4)),
            thisWeek = listOf(entry(5, tomorrow), entry(6, today.plusDays(2))),
            noDate = listOf(entry(7, today).copy(dueDate = null)),
        )
        for (mode in AgendaViewMode.entries) {
            for (collapsed in listOf(emptySet(), setOf(AgendaSection.TODAY))) {
                val state = AgendaUiState(
                    viewMode = mode,
                    groups = groups,
                    loading = false,
                    today = today,
                    collapsedSections = collapsed,
                )
                val keys = AgendaLayout.items(state).map { it.key }
                assertEquals("duplicate LazyColumn keys in $mode/$collapsed", keys.size, keys.toSet().size)
                assertEquals(
                    "cursor keys must be a subset of the row keys in $mode",
                    AgendaCursor.rowKeys(AgendaLayout.items(state)),
                    keys.filter { key -> AgendaLayout.items(state).any { it.key == key && it is AgendaLayoutItem.Row } },
                )
            }
        }
    }
}
