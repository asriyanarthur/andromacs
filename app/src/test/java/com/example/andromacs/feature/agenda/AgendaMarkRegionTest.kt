package com.example.andromacs.feature.agenda

import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.logging.LogRecord
import com.example.andromacs.core.parser.AgendaEntry
import com.example.andromacs.core.parser.AgendaGroups
import com.example.andromacs.ui.theme.OrgFaces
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

/**
 * JVM tests of the agenda mark/region (S-059 FR-3/FR-4, T-315): `C-SPC` marks
 * the row under the cursor, row motions extend the region, `M-w` copies the
 * display text of the region from the MODEL (not Compose), and a stale mark is
 * clamped instead of losing the whole region.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AgendaMarkRegionTest {

    private val mainDispatcher = StandardTestDispatcher()
    private val today = LocalDate.of(2026, 3, 10)
    private val testFaces = OrgFaces.light()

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

    private fun entry(line: Int, title: String) = AgendaEntry(
        headline = title,
        filePath = "a.org",
        startLine = line,
        dueDate = today,
        todoKeyword = "TODO",
        isOverdue = false,
        isToday = true,
        isThisWeek = true,
    )

    private fun groups(vararg rows: AgendaEntry): AgendaGroups =
        AgendaGroups(
            today = rows.toList(),
            candidatesTotal = rows.size,
        )

    private fun viewModel(rows: AgendaGroups): AgendaViewModel {
        val repository = object : AgendaRepository {
            override suspend fun load(today: LocalDate, weekEnd: LocalDate): AgendaGroups = rows
        }
        return AgendaViewModel(
            repository = repository,
            ioDispatcher = UnconfinedTestDispatcher(mainDispatcher.scheduler),
            todayProvider = { today },
            emacsAgendaSource = null,
        )
    }

    private fun AgendaUiState.rowKeys(): List<String> =
        AgendaCursor.rowKeys(AgendaLayout.items(this))

    private fun keyEvents(): List<LogRecord.Event> =
        AppLog.log.recentRecords()
            .filterIsInstance<LogRecord.Event>()
            .filter { it.name == "ui.agenda.key" }

    @Test
    fun setMarkAnchorsOnTheCursorRowAndRegionStartsEmpty() = runTest(mainDispatcher) {
        val viewModel = viewModel(groups(entry(1, "one"), entry(5, "two"), entry(9, "three")))
        viewModel.refresh()
        advanceUntilIdle()
        val state = viewModel.state.value
        val keys = state.rowKeys()
        // The agenda opens with the cursor on the first row (S-053 FR-9).
        assertEquals(keys.first(), state.cursorKey)
        assertTrue(viewModel.setMark())
        assertEquals(keys.first(), viewModel.state.value.markKey)
        // Empty region: mark row == cursor row.
        assertEquals(0..0, viewModel.regionRowsOf(viewModel.state.value))
    }

    @Test
    fun motionWithMarkExtendsTheRegionInclusive() = runTest(mainDispatcher) {
        val viewModel = viewModel(groups(entry(1, "one"), entry(5, "two"), entry(9, "three")))
        viewModel.refresh()
        advanceUntilIdle()
        viewModel.setMark()
        viewModel.moveCursor(+1)
        viewModel.moveCursor(+1)
        // Region rows [mark, cursor] inclusive — three rows.
        assertEquals(0..2, viewModel.regionRowsOf(viewModel.state.value))
    }

    @Test
    fun regionStaysSortedWhenMovingBackwards() = runTest(mainDispatcher) {
        val viewModel = viewModel(groups(entry(1, "one"), entry(5, "two"), entry(9, "three")))
        viewModel.refresh()
        advanceUntilIdle()
        viewModel.moveCursor(+2)
        viewModel.setMark()
        viewModel.moveCursor(-2)
        assertEquals(0..2, viewModel.regionRowsOf(viewModel.state.value))
    }

    @Test
    fun clearMarkDropsTheRegion() = runTest(mainDispatcher) {
        val viewModel = viewModel(groups(entry(1, "one"), entry(5, "two")))
        viewModel.refresh()
        advanceUntilIdle()
        viewModel.setMark()
        assertNotNull(viewModel.state.value.markKey)
        viewModel.clearMark()
        assertNull(viewModel.state.value.markKey)
        assertNull(viewModel.regionRowsOf(viewModel.state.value))
    }

    @Test
    fun repeatedSetMarkDeactivatesTheRegion() = runTest(mainDispatcher) {
        // Dogfood 2026-12-06: повторный C-SPC снимает регион (deactivate-mark).
        val viewModel = viewModel(groups(entry(1, "one"), entry(5, "two")))
        viewModel.refresh()
        advanceUntilIdle()
        viewModel.setMark()
        assertNotNull(viewModel.state.value.markKey)
        assertTrue(viewModel.setMark())
        assertNull(viewModel.state.value.markKey)
        assertNull(viewModel.regionRowsOf(viewModel.state.value))
        // Следующий C-SPC снова ставит регион.
        assertTrue(viewModel.setMark())
        assertNotNull(viewModel.state.value.markKey)
    }

    @Test
    fun setMarkOnAnEmptyAgendaIsInert() = runTest(mainDispatcher) {
        val viewModel = viewModel(AgendaGroups())
        viewModel.refresh()
        advanceUntilIdle()
        assertFalse(viewModel.setMark())
        assertNull(viewModel.state.value.markKey)
    }

    @Test
    fun regionTextCopiesTheModelLinesNotTheViewport() = runTest(mainDispatcher) {
        val viewModel = viewModel(
            groups(entry(1, "Alpha"), entry(5, "Beta"), entry(9, "Gamma")),
        )
        viewModel.refresh()
        advanceUntilIdle()
        viewModel.setMark()
        viewModel.moveCursor(+2)
        val text = viewModel.regionText(testFaces)
        assertNotNull(text)
        val lines = text!!.lines()
        // One display line per row of the region, in display order.
        assertEquals(3, lines.size)
        assertTrue(lines[0].contains("Alpha"))
        assertTrue(lines[1].contains("Beta"))
        assertTrue(lines[2].contains("Gamma"))
    }

    @Test
    fun regionTextWithoutMarkIsNull() = runTest(mainDispatcher) {
        val viewModel = viewModel(groups(entry(1, "one")))
        viewModel.refresh()
        advanceUntilIdle()
        assertNull(viewModel.regionText(testFaces))
    }

    @Test
    fun markClearedWhenTheRowVanishesKeepsRegionOnTheCursor() = runTest(mainDispatcher) {
        val viewModel = viewModel(groups(entry(1, "one"), entry(5, "two"), entry(9, "three")))
        viewModel.refresh()
        advanceUntilIdle()
        viewModel.setMark()
        viewModel.moveCursor(+2)
        // The mark row disappears on a reload (e.g. not DONE / filtered out).
        val repository = viewModel.state.value
        assertNotNull(repository.markKey)
        // A stale mark key is clamped to the cursor row, not dropped entirely.
        val stale = viewModel.state.value.copy(markKey = "gone-row-key")
        assertEquals(
            viewModel.regionRowsOf(viewModel.state.value)?.last,
            viewModel.regionRowsOf(stale)?.last,
        )
    }

    @Test
    fun markSurvivesAReloadByKey() = runTest(mainDispatcher) {
        val viewModel = viewModel(groups(entry(1, "one"), entry(5, "two")))
        viewModel.refresh()
        advanceUntilIdle()
        viewModel.setMark()
        val mark = viewModel.state.value.markKey
        viewModel.refresh()
        advanceUntilIdle()
        assertEquals(mark, viewModel.state.value.markKey)
    }
}
