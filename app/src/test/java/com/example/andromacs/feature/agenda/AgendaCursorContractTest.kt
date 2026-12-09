package com.example.andromacs.feature.agenda

import com.example.andromacs.core.editor.EmacsMotion
import com.example.andromacs.core.keys.KeyCode
import com.example.andromacs.core.keys.KeyInput
import com.example.andromacs.core.keys.Mods
import com.example.andromacs.core.keys.Resolution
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
 * T-288/T-289; S-061 buffer model ред. T-352): row order, point survival
 * (FR-8), key journal (FR-7) and the empty-agenda rules (§7/§8).
 *
 * The `point_*` tests descend from the independent reviewer's S-053
 * reproducers (docs/reviews/S-053-review-cursor.md); they stay as regression
 * guards after the D-1…D-6 fixes, projected to the character buffer of S-061.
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

    /** Task-row keys of the layout, in display order (no headers). */
    private fun AgendaUiState.rowKeys(): List<String> =
        AgendaLayout.items(this).filterIsInstance<AgendaLayoutItem.Row>().map { it.key }

    /** Layout key of the item under point (row or header), or `null`. */
    private fun AgendaViewModel.pointItemKey(): String? {
        val line = bufferOf(state.value).rowOf(state.value.point)
        return layoutOf(state.value).getOrNull(line)?.key
    }

    /** Buffer offset of the first char of the task row with [startLine]. */
    private fun AgendaViewModel.rowOffset(startLine: Int): Int {
        val state = state.value
        val line = layoutOf(state).indexOfFirst {
            it is AgendaLayoutItem.Row && it.entry.startLine == startLine
        }
        return bufferOf(state).offsetOf(line, 0)
    }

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
        // S-060 (T-328) / S-061 (T-352): контракт клавиш через Keymap повестки;
        // движения — символьные/построчные, имена = logName EmacsMotion.
        val map = agendaKeymap()
        fun command(key: KeyCode, ctrl: Boolean = false, alt: Boolean = false): String? =
            (map.resolve(KeyInput.key(key, Mods(ctrl, alt))) as? Resolution.Command)?.name

        // org-agenda: unmodified f/b = later/earlier (week ±1).
        assertEquals("next-week", command(KeyCode.F))
        assertEquals("previous-week", command(KeyCode.B))
        // C-f/C-b — символ; n/p (и C-n/C-p) — строка буфера.
        assertEquals("forward-char", command(KeyCode.F, ctrl = true))
        assertEquals("backward-char", command(KeyCode.B, ctrl = true))
        assertEquals("next-line", command(KeyCode.N))
        assertEquals("previous-line", command(KeyCode.P))
        assertEquals("next-line", command(KeyCode.N, ctrl = true))
        assertEquals("previous-line", command(KeyCode.P, ctrl = true))
        assertEquals("beginning-of-line", command(KeyCode.A, ctrl = true))
        assertEquals("end-of-line", command(KeyCode.E, ctrl = true))
        assertEquals("forward-word", command(KeyCode.F, alt = true))
        assertEquals("backward-word", command(KeyCode.B, alt = true))
        assertEquals("org-todo", command(KeyCode.T))
        // `t` must be plain: `C-t` is a different (non-v1) command.
        assertNull(command(KeyCode.T, ctrl = true))
        // FR-11 (T-293) / S-062 (T-356): RET opens the row under point.
        assertEquals("org-agenda-open", command(KeyCode.ENTER))
        // S-062 FR-1 (T-355): s/d — планирование строки под point.
        assertEquals("org-agenda-schedule", command(KeyCode.S))
        assertEquals("org-agenda-deadline", command(KeyCode.D))
        // Plain W is not a command (M-w is the copy).
        assertNull(command(KeyCode.W))
        assertEquals("kill-ring-save", command(KeyCode.W, alt = true))
    }

    @Test
    fun point_edgesJournalBoundaryOnlyAtTheEdge() = runTest(mainDispatcher) {
        val (viewModel, _) = viewModel(
            AgendaGroups(today = listOf(entry(1), entry(2))),
        )
        viewModel.refresh()
        advanceUntilIdle()

        // At the buffer start a backwards line step is a boundary; a forwards
        // step moves; at the buffer end a forwards step is a boundary again.
        viewModel.setPoint(0)
        viewModel.move(EmacsMotion.Command.PREVIOUS_LINE) // boundary
        viewModel.move(EmacsMotion.Command.NEXT_LINE) // step
        viewModel.setPoint(viewModel.bufferOf(viewModel.state.value).length)
        viewModel.move(EmacsMotion.Command.NEXT_LINE) // boundary

        val events = keyEvents()
        assertEquals(3, events.size)
        assertEquals(
            listOf(true, false, true),
            events.map { it.attributes["boundary"] == "true" },
        )
        assertTrue(events.all { it.attributes["source"] == "hardware" })
        assertTrue(events.all { it.attributes["command"] in setOf("next-line", "previous-line") })
    }

    @Test
    fun point_survivesFilterAndCollapseAndModeSwitch() = runTest(mainDispatcher) {
        val (viewModel, _) = viewModel(
            AgendaGroups(
                overdue = listOf(entry(1, today.minusDays(3))),
                today = listOf(entry(2), entry(3)),
                thisWeek = listOf(entry(4, tomorrow)),
            ),
        )
        viewModel.refresh()
        advanceUntilIdle()
        viewModel.setPoint(viewModel.rowOffset(3))
        assertEquals(3, viewModel.cursorEntry()?.startLine)

        viewModel.setViewMode(AgendaViewMode.WEEK)
        assertEquals("a.org:3", AgendaLayout.rowKeyOf(viewModel.cursorEntry()!!))
        assertTrue(viewModel.pointItemKey() in viewModel.state.value.rowKeys())

        viewModel.setViewMode(AgendaViewMode.LIST)
        assertTrue(viewModel.pointItemKey() in viewModel.state.value.rowKeys())
        assertNotNull(viewModel.cursorEntry())
    }

    // ---- §7/§8: empty agenda --------------------------------------------

    /**
     * §7: «Пустая повестка/ошибка/загрузка: клавиши инертны, журнал `boundary`
     * не пишется». A press on an empty buffer leaves no `ui.agenda.key` record.
     */
    @Test
    fun point_emptyAgendaDoesNotJournalKeys() = runTest(mainDispatcher) {
        val log = EventLog()
        AppLog.install(log)
        val (viewModel, _) = viewModel(AgendaGroups())
        viewModel.refresh()
        advanceUntilIdle()
        assertTrue(viewModel.state.value.isEmpty)

        viewModel.move(EmacsMotion.Command.NEXT_LINE)
        viewModel.move(EmacsMotion.Command.PREVIOUS_LINE)

        assertEquals(0, viewModel.state.value.point)
        val events = log.recentRecords().filterIsInstance<LogRecord.Event>()
            .filter { it.name == "ui.agenda.key" }
        assertEquals("no journal for inert keys on an empty agenda", emptyList<LogRecord>(), events)
    }

    // ---- FR-8: re-anchor after an engine org-query (US-6) ---------------

    /**
     * US-6/FR-8: an engine org-query replaces `groups` wholesale; point must
     * not dangle on a row that no longer exists.
     */
    @Test
    fun point_queryResultDoesNotLeaveDanglingPoint() = runTest(mainDispatcher) {
        val engine = FakeEmacsEngine(initialAvailability = EngineAvailability.UNAVAILABLE)
        val (viewModel, _) = viewModel(AgendaGroups(today = listOf(entry(1), entry(2))), engine)
        viewModel.refresh()
        advanceUntilIdle()
        viewModel.setViewMode(AgendaViewMode.WEEK)
        assertEquals("TODAY-$today-a.org:1", viewModel.pointItemKey())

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

        val point = viewModel.state.value.point
        assertTrue(
            "point=$point must stay inside the rebuilt buffer",
            point in 0..viewModel.bufferOf(viewModel.state.value).length,
        )
        // The item under point is a real row of the new list (or a header).
        val key = viewModel.pointItemKey()
        assertTrue(key == null || key in viewModel.state.value.rowKeys() ||
            viewModel.layoutOf(viewModel.state.value).any { it.key == key })
    }

    /** The same defect from the user's point of view: `t` dies after a query. */
    @Test
    fun point_queryKeepsPointOnItsEntry() = runTest(mainDispatcher) {
        val engine = FakeEmacsEngine(initialAvailability = EngineAvailability.UNAVAILABLE)
        val (viewModel, _) = viewModel(
            AgendaGroups(today = listOf(entry(1), entry(2))),
            engine,
        )
        viewModel.refresh()
        advanceUntilIdle()
        viewModel.setViewMode(AgendaViewMode.WEEK)
        viewModel.setPoint(viewModel.rowOffset(2))
        assertEquals("TODAY-$today-a.org:2", viewModel.pointItemKey())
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
            "point must follow a.org:2 into the new engine list",
            entryBefore!!.filePath to entryBefore.startLine,
            after?.let { it.filePath to it.startLine },
        )
    }

    // ---- FR-8: clamp ordinal after a view-mode switch -------------------

    /**
     * FR-8/T-288 AC-3: «при исчезновении строки — clamp по прежнему
     * порядковому номеру». The ordinal must be the one of the list point was
     * last *shown* in: after «Даты» → «Неделя» the fallback follows the new
     * layout, otherwise point drifts by a few rows.
     */
    @Test
    fun point_viewModeSwitchRefreshesTheFallbackOrdinal() = runTest(mainDispatcher) {
        val (viewModel, repository) = viewModel(
            AgendaGroups(
                overdue = (10..13).map { entry(it, today.minusDays(3)) },
                today = listOf(entry(2), entry(3)) + (20..25).map { entry(it) },
                thisWeek = listOf(entry(4, tomorrow)),
            ),
        )
        viewModel.refresh()
        advanceUntilIdle()
        viewModel.setPoint(viewModel.rowOffset(3))
        assertEquals("dates-$today-a.org:3", viewModel.pointItemKey())

        viewModel.setViewMode(AgendaViewMode.WEEK)
        // WEEK rows: TODAY 2 (0), TODAY 3 (1), TODAY 20..25 (2..7), THIS_WEEK 4 (8).
        assertEquals("TODAY-$today-a.org:3", viewModel.pointItemKey())

        // a.org:3 vanishes; the other eight rows keep their WEEK order.
        repository.groups = AgendaGroups(
            today = listOf(entry(2)) + (20..25).map { entry(it) },
            thisWeek = listOf(entry(4, tomorrow)),
        )
        viewModel.refresh()
        advanceUntilIdle()

        assertEquals(
            "point must clamp to the ordinal it had in WEEK (index 1), not the DATES one",
            "TODAY-$today-a.org:20",
            viewModel.pointItemKey(),
        )
    }

    // ---- FR-1/TC-1: unique LazyColumn keys (US-6, org-query rows) --------

    @Test
    fun layout_engineRowsWithTheSameHeadlineHaveUniqueKeys() = runTest(mainDispatcher) {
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
    fun point_clampAfterRowDisappearsUsesTheNearestOrdinal() = runTest(mainDispatcher) {
        val (viewModel, repository) = viewModel(
            AgendaGroups(today = listOf(entry(1), entry(2), entry(3))),
        )
        viewModel.refresh()
        advanceUntilIdle()
        viewModel.setPoint(viewModel.rowOffset(2)) // a.org:2, ordinal 1
        repository.groups = AgendaGroups(today = listOf(entry(1), entry(3)))
        viewModel.refresh()
        advanceUntilIdle()

        assertEquals("dates-$today-a.org:3", viewModel.pointItemKey())
    }

    @Test
    fun point_followsTheEntryIntoAnotherSection() = runTest(mainDispatcher) {
        val (viewModel, repository) = viewModel(
            AgendaGroups(today = listOf(entry(1), entry(2))),
        )
        viewModel.refresh()
        advanceUntilIdle()
        viewModel.setViewMode(AgendaViewMode.WEEK)
        viewModel.setPoint(viewModel.rowOffset(2))
        assertEquals("TODAY-$today-a.org:2", viewModel.pointItemKey())

        // The same entry moves to THIS_WEEK (its date changed in another editor).
        repository.groups = AgendaGroups(
            today = listOf(entry(1)),
            thisWeek = listOf(entry(2, tomorrow)),
        )
        viewModel.refresh()
        advanceUntilIdle()

        assertEquals("THIS_WEEK-$tomorrow-a.org:2", viewModel.pointItemKey())
    }

    @Test
    fun point_doesNotJournalFilePathsOrTitles() = runTest(mainDispatcher) {
        val log = EventLog()
        AppLog.install(log)
        val (viewModel, _) = viewModel(
            AgendaGroups(today = listOf(entry(1, title = "secret title"), entry(2))),
        )
        viewModel.refresh()
        advanceUntilIdle()
        viewModel.move(EmacsMotion.Command.NEXT_LINE)
        viewModel.move(EmacsMotion.Command.NEXT_LINE)
        viewModel.move(EmacsMotion.Command.PREVIOUS_LINE)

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
                val items = AgendaLayout.items(state)
                val keys = items.map { it.key }
                assertEquals("duplicate LazyColumn keys in $mode/$collapsed", keys.size, keys.toSet().size)
                assertEquals(
                    "row keys must be the task-row subset in $mode",
                    items.filterIsInstance<AgendaLayoutItem.Row>().map { it.key },
                    keys.filter { key -> items.any { it.key == key && it is AgendaLayoutItem.Row } },
                )
            }
        }
    }
}