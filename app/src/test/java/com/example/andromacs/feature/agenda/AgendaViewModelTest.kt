package com.example.andromacs.feature.agenda

import com.example.andromacs.core.parser.AgendaEntry
import com.example.andromacs.core.parser.AgendaGroups
import com.example.andromacs.core.parser.AgendaMode
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** JVM unit tests for [AgendaViewModel] (T-039); `:app` needs SDK. */
@OptIn(ExperimentalCoroutinesApi::class)
class AgendaViewModelTest {

    private val mainDispatcher = StandardTestDispatcher()
    private val today = LocalDate.of(2026, 3, 10)

    @Before
    fun setUp() {
        Dispatchers.setMain(mainDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `refresh loads groups using injected today`() = runTest {
        val repository = FakeAgendaRepository().apply {
            groups = AgendaGroups(today = listOf(entry("Today")))
        }
        val viewModel = viewModel(repository, testScheduler)

        viewModel.refresh()
        advanceUntilIdle()

        assertEquals(today, repository.lastToday)
        assertEquals(1, viewModel.state.value.groups.todayCount)
        assertFalse(viewModel.state.value.loading)
        assertFalse(viewModel.state.value.isEmpty)
    }

    @Test
    fun `mode switch changes visible sections`() = runTest {
        val repository = FakeAgendaRepository().apply {
            groups = AgendaGroups(
                today = listOf(entry("Today")),
                thisWeek = listOf(entry("Week")),
            )
        }
        val viewModel = viewModel(repository, testScheduler)
        viewModel.refresh()
        advanceUntilIdle()

        viewModel.setMode(AgendaMode.WEEK)

        assertEquals(AgendaMode.WEEK, viewModel.state.value.mode)
        assertEquals(2, viewModel.state.value.sections.size)
    }

    @Test
    fun `empty groups produce empty state`() = runTest {
        val viewModel = viewModel(FakeAgendaRepository(), testScheduler)

        viewModel.refresh()
        advanceUntilIdle()

        assertTrue(viewModel.state.value.isEmpty)
    }

    @Test
    fun `scheduled refresh debounces duplicate invalidation`() = runTest {
        val repository = FakeAgendaRepository().apply {
            groups = AgendaGroups(today = listOf(entry("Today")))
        }
        val viewModel = viewModel(repository, testScheduler)
        viewModel.refresh()
        advanceUntilIdle()
        assertEquals(1, repository.calls)

        viewModel.scheduleRefresh()
        viewModel.scheduleRefresh()
        advanceTimeBy(100)
        viewModel.scheduleRefresh()
        advanceUntilIdle()

        assertEquals(2, repository.calls)
    }

    @Test
    fun `repository error is exposed and retry reloads`() = runTest {
        val repository = FakeAgendaRepository().apply {
            error = IllegalStateException("boom")
        }
        val viewModel = viewModel(repository, testScheduler)
        viewModel.refresh()
        advanceUntilIdle()

        assertEquals("Agenda failed", viewModel.state.value.errorMessage)

        repository.error = null
        repository.groups = AgendaGroups(today = listOf(entry("After retry")))
        viewModel.retry()
        advanceUntilIdle()

        assertNull(viewModel.state.value.errorMessage)
        assertEquals(1, viewModel.state.value.groups.todayCount)
    }

    private fun viewModel(
        repository: AgendaRepository,
        scheduler: kotlinx.coroutines.test.TestCoroutineScheduler,
    ) = AgendaViewModel(
        repository = repository,
        ioDispatcher = UnconfinedTestDispatcher(scheduler),
        todayProvider = { today },
    )

    private fun entry(title: String) = AgendaEntry(
        headline = title,
        filePath = "a.org",
        startLine = 1,
        dueDate = today,
        todoKeyword = "TODO",
        isOverdue = false,
        isToday = true,
        isThisWeek = true,
    )

    private class FakeAgendaRepository : AgendaRepository {
        var groups = AgendaGroups()
        var error: Exception? = null
        var calls: Int = 0
            private set
        var lastToday: LocalDate? = null
            private set

        override suspend fun load(today: LocalDate): AgendaGroups {
            calls++
            lastToday = today
            error?.let { throw it }
            return groups
        }
    }
}
