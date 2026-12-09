package com.example.andromacs.feature.agenda

import com.example.andromacs.core.editor.EmacsMotion
import com.example.andromacs.core.editor.ListBuffer
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.parser.AgendaEntry
import com.example.andromacs.core.parser.AgendaGroups
import java.time.LocalDate
import java.util.Locale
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
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * JVM tests of the agenda mark/region (S-059 FR-3/FR-4, S-061 FR-3 ред. T-352):
 * `C-SPC` marks point, motions extend the character region, `M-w` copies the
 * buffer text of the region (with `\n` between lines) from the MODEL, and a
 * data/layout rebuild clears mark (S-061 §8).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AgendaMarkRegionTest {

    private val mainDispatcher = StandardTestDispatcher()
    private val today = LocalDate.of(2026, 3, 10)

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
        AgendaGroups(today = rows.toList(), candidatesTotal = rows.size)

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

    private fun AgendaViewModel.buf(): ListBuffer = bufferOf(state.value)
    private fun AgendaViewModel.rowLines(): List<Int> = rowLineIndicesOf(state.value)

    @Test
    fun setMarkAnchorsAtPointAndRegionStartsEmpty() = runTest(mainDispatcher) {
        val viewModel = viewModel(groups(entry(1, "one"), entry(5, "two"), entry(9, "three")))
        viewModel.refresh()
        advanceUntilIdle()
        // The agenda opens with point on the first task row (S-053 FR-9).
        val firstRow = viewModel.rowLines().first()
        assertEquals(viewModel.buf().offsetOf(firstRow, 0), viewModel.state.value.point)
        assertTrue(viewModel.setMark())
        assertEquals(viewModel.state.value.point, viewModel.state.value.mark)
        // Empty region: mark == point.
        val (from, to) = viewModel.regionBounds()!!
        assertEquals(from, to)
        // S-059 §8 (F-1 ревью M83): пустой регион — regionText null (канон
        // версии T-316), M-w no-op; иначе "" затёр бы системный буфер.
        assertNull(viewModel.regionText())
    }

    @Test
    fun motionWithMarkExtendsTheRegion() = runTest(mainDispatcher) {
        val viewModel = viewModel(groups(entry(1, "one"), entry(5, "two"), entry(9, "three")))
        viewModel.refresh()
        advanceUntilIdle()
        viewModel.setMark()
        val lines = viewModel.rowLines()
        // Move point to the third task row — the region spans three rows.
        viewModel.setPoint(viewModel.buf().offsetOf(lines[2], 0))
        val (from, to) = viewModel.regionBounds()!!
        assertEquals(viewModel.buf().offsetOf(lines[0], 0), from)
        assertEquals(viewModel.buf().offsetOf(lines[2], 0), to)
    }

    @Test
    fun regionStaysSortedWhenMovingBackwards() = runTest(mainDispatcher) {
        val viewModel = viewModel(groups(entry(1, "one"), entry(5, "two"), entry(9, "three")))
        viewModel.refresh()
        advanceUntilIdle()
        val lines = viewModel.rowLines()
        viewModel.setPoint(viewModel.buf().offsetOf(lines[2], 0))
        viewModel.setMark()
        viewModel.setPoint(viewModel.buf().offsetOf(lines[0], 0))
        val (from, to) = viewModel.regionBounds()!!
        assertEquals(viewModel.buf().offsetOf(lines[0], 0), from)
        assertEquals(viewModel.buf().offsetOf(lines[2], 0), to)
    }

    @Test
    fun clearMarkDropsTheRegion() = runTest(mainDispatcher) {
        val viewModel = viewModel(groups(entry(1, "one"), entry(5, "two")))
        viewModel.refresh()
        advanceUntilIdle()
        viewModel.setMark()
        assertNotNull(viewModel.state.value.mark)
        viewModel.clearMark()
        assertNull(viewModel.state.value.mark)
        assertNull(viewModel.regionBounds())
    }

    @Test
    fun repeatedSetMarkDeactivatesTheRegion() = runTest(mainDispatcher) {
        // Dogfood 2026-12-06: повторный C-SPC снимает регион (deactivate-mark).
        val viewModel = viewModel(groups(entry(1, "one"), entry(5, "two")))
        viewModel.refresh()
        advanceUntilIdle()
        viewModel.setMark()
        assertNotNull(viewModel.state.value.mark)
        assertTrue(viewModel.setMark())
        assertNull(viewModel.state.value.mark)
        assertNull(viewModel.regionBounds())
        assertTrue(viewModel.setMark())
        assertNotNull(viewModel.state.value.mark)
    }

    @Test
    fun setMarkOnAnEmptyAgendaIsInert() = runTest(mainDispatcher) {
        val viewModel = viewModel(AgendaGroups())
        viewModel.refresh()
        advanceUntilIdle()
        assertFalse(viewModel.setMark())
        assertNull(viewModel.state.value.mark)
    }

    @Test
    fun regionTextCopiesCharactersAcrossLinesNotTheViewport() = runTest(mainDispatcher) {
        val viewModel = viewModel(
            groups(entry(1, "Alpha"), entry(5, "Beta"), entry(9, "Gamma")),
        )
        viewModel.refresh()
        advanceUntilIdle()
        viewModel.setMark()
        val lines = viewModel.rowLines()
        // Point to the END of the third row — the region covers all three rows.
        viewModel.setPoint(
            viewModel.buf().offsetOf(lines[2], viewModel.buf().lineLength(lines[2])),
        )
        val text = viewModel.regionText()
        assertNotNull(text)
        assertTrue(text!!.contains("Alpha"))
        assertTrue(text.contains("Beta"))
        assertTrue(text.contains("Gamma"))
        // S-061 §8: a multi-line region copies `\n` between the lines (Emacs).
        assertTrue(text.contains("\n"))
    }

    @Test
    fun regionTextWithoutMarkIsNull() = runTest(mainDispatcher) {
        val viewModel = viewModel(groups(entry(1, "one")))
        viewModel.refresh()
        advanceUntilIdle()
        assertNull(viewModel.regionText())
    }

    @Test
    fun charMotionWithMarkExtendsByCharacters() = runTest(mainDispatcher) {
        val viewModel = viewModel(groups(entry(1, "Alpha"), entry(5, "Beta")))
        viewModel.refresh()
        advanceUntilIdle()
        viewModel.setMark()
        val start = viewModel.state.value.point
        viewModel.move(EmacsMotion.Command.FORWARD_CHAR)
        viewModel.move(EmacsMotion.Command.FORWARD_CHAR)
        val (from, to) = viewModel.regionBounds()!!
        assertEquals(start, from)
        assertEquals(start + 2, to)
        assertEquals(2, viewModel.regionText()!!.length)
    }

    @Test
    fun markClearedOnADataRebuild() = runTest(mainDispatcher) {
        // S-061 §8 edge «смена данных»: буфер пересобирается, mark снимается.
        val viewModel = viewModel(groups(entry(1, "one"), entry(5, "two")))
        viewModel.refresh()
        advanceUntilIdle()
        viewModel.setMark()
        assertNotNull(viewModel.state.value.mark)
        viewModel.refresh()
        advanceUntilIdle()
        assertNull(viewModel.state.value.mark)
    }

    @Test
    fun updateLocale_rebuildsBufferAndReanchorsPoint() = runTest(mainDispatcher) {
        // Ревью T-352 D-6 (S-061 FR-2): VM переживает смену конфигурации —
        // locale буфера следует за экраном, offset-ы не расходятся; point
        // reanchor-ится (та же строка, колонка клампится), mark снимается (§8).
        val rows = groups(entry(1, "Alpha"), entry(5, "Beta"))
        val repository = object : AgendaRepository {
            override suspend fun load(today: LocalDate, weekEnd: LocalDate): AgendaGroups = rows
        }
        val viewModel = AgendaViewModel(
            repository = repository,
            ioDispatcher = UnconfinedTestDispatcher(mainDispatcher.scheduler),
            todayProvider = { today },
            emacsAgendaSource = null,
            locale = Locale("ru"),
        )
        viewModel.refresh()
        advanceUntilIdle()
        val ruBuffer = viewModel.buf()
        viewModel.setPoint(ruBuffer.offsetOf(viewModel.rowLines()[1], 3))
        viewModel.setMark()
        viewModel.updateLocale(Locale.ENGLISH) { section -> section.name }
        val next = viewModel.state.value
        val enBuffer = viewModel.bufferOf(next)
        // Буфер VM идентичен буферу, который построил бы экран после смены.
        val screenBuffer = ListBuffer(
            AgendaBufferText.lines(AgendaLayout.items(next), next, Locale.ENGLISH) { it.name },
        )
        assertEquals(screenBuffer.text, enBuffer.text)
        assertNotEquals(ruBuffer.text, enBuffer.text)
        assertNull(next.mark)
        assertEquals(enBuffer.offsetOf(viewModel.rowLineIndicesOf(next)[1], 3), next.point)
    }
}