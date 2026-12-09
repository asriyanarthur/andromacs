package com.example.andromacs.feature.agenda

import com.example.andromacs.core.editor.EmacsMotion
import com.example.andromacs.core.emacs.AgendaBuildResult
import com.example.andromacs.core.emacs.AgendaItem
import com.example.andromacs.core.emacs.AgendaSource
import com.example.andromacs.core.emacs.EmacsAgendaSource
import com.example.andromacs.core.emacs.EmacsEngine
import com.example.andromacs.core.emacs.EmacsErrorCode
import com.example.andromacs.core.emacs.EngineAvailability
import com.example.andromacs.core.emacs.FakeEmacsEngine
import com.example.andromacs.core.emacs.RpcError
import com.example.andromacs.core.index.IndexStatus
import com.example.andromacs.core.index.IndexStatusStore
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.logging.EventLog
import com.example.andromacs.core.logging.LogRecord
import com.example.andromacs.core.logging.TimingOutcome
import com.example.andromacs.core.mirror.MirrorStatus
import com.example.andromacs.core.mirror.MirrorStatusStore
import com.example.andromacs.core.parser.AgendaEntry
import com.example.andromacs.core.parser.AgendaGroups
import com.example.andromacs.core.parser.AgendaSection
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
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

/** JVM unit tests for [AgendaViewModel] (T-039/T-048/T-246); `:app` needs SDK. */
@OptIn(ExperimentalCoroutinesApi::class)
class AgendaViewModelTest {

    private val mainDispatcher = StandardTestDispatcher()
    private val today = LocalDate.of(2026, 3, 10)

    @Before
    fun setUp() {
        Dispatchers.setMain(mainDispatcher)
        // T-247: isolate the process-wide journal so coalescing tests can count
        // perf.agenda.query records without leakage from other tests.
        AppLog.reset()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        AppLog.reset()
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
    fun `todo filter narrows groups locally`() = runTest {
        val repository = FakeAgendaRepository().apply {
            groups = AgendaGroups(
                today = listOf(
                    entry("Todo", todo = "TODO"),
                    entry("Next", todo = "NEXT"),
                ),
            )
        }
        val viewModel = viewModel(repository, testScheduler)
        viewModel.refresh()
        advanceUntilIdle()
        val callsAfterLoad = repository.calls

        viewModel.toggleTodoKeyword("NEXT")

        assertEquals(1, viewModel.state.value.groups.todayCount)
        assertEquals("Next", viewModel.state.value.groups.today.single().headline)
        assertEquals(callsAfterLoad, repository.calls)

        viewModel.clearFilters()
        assertEquals(2, viewModel.state.value.groups.todayCount)
    }

    @Test
    fun `tag filter reloads and narrows groups`() = runTest {
        val repository = FakeAgendaRepository().apply {
            groups = AgendaGroups(
                today = listOf(
                    entry("Work", tags = listOf("work")),
                    entry("Home", tags = listOf("home")),
                ),
            )
        }
        val viewModel = viewModel(repository, testScheduler)
        viewModel.refresh()
        advanceUntilIdle()

        viewModel.toggleTag("work")
        advanceUntilIdle()

        assertEquals(1, viewModel.state.value.groups.todayCount)
        assertEquals("Work", viewModel.state.value.groups.today.single().headline)
        assertEquals(listOf("work"), viewModel.state.value.filter.tags.toList())
    }

    @Test
    fun `available filter values come from the unfiltered groups`() = runTest {
        val repository = FakeAgendaRepository().apply {
            groups = AgendaGroups(
                today = listOf(
                    entry("Todo", todo = "TODO", tags = listOf("z")),
                    entry("Next", todo = "NEXT", tags = listOf("a")),
                ),
            )
        }
        val viewModel = viewModel(repository, testScheduler)
        viewModel.refresh()
        advanceUntilIdle()

        // T-232 (S-021 FR-6): chips are the keywords of the visible rows in
        // first-appearance order — no global set sorts or filters them.
        assertEquals(listOf("TODO", "NEXT"), viewModel.state.value.availableTodoKeywords)
        assertEquals(listOf("a", "z"), viewModel.state.value.availableTags)
    }

    /** T-232 (FR-6): a keyword outside the setting gets a chip when a file's
     * workflow keeps it active — the chips come from the data. */
    @Test
    fun `chips include per-file keywords outside the global setting`() = runTest {
        val repository = FakeAgendaRepository().apply {
            groups = AgendaGroups(
                today = listOf(
                    entry("Todo", todo = "TODO"),
                    entry("Cancelled per file", todo = "CANCELLED"),
                ),
            )
        }
        val viewModel = viewModel(repository, testScheduler)
        viewModel.refresh()
        advanceUntilIdle()

        assertEquals(listOf("TODO", "CANCELLED"), viewModel.state.value.availableTodoKeywords)
    }

    @Test
    fun `query without an engine explains the requirement`() = runTest {
        val repository = FakeAgendaRepository().apply {
            groups = AgendaGroups(today = listOf(entry("Native")))
        }
        val viewModel = viewModel(repository, testScheduler)
        viewModel.refresh()
        advanceUntilIdle()

        viewModel.runQuery("TODO=\"x\"")
        advanceUntilIdle()

        assertEquals(AgendaQueryProblem.ENGINE_UNAVAILABLE, viewModel.state.value.queryProblem)
        assertFalse(viewModel.state.value.queryActive)
        assertEquals(1, viewModel.state.value.groups.todayCount)
    }

    @Test
    fun `query success replaces groups and marks query mode`() = runTest {
        val repository = FakeAgendaRepository().apply {
            groups = AgendaGroups(today = listOf(entry("Native")))
        }
        val engine = FakeEmacsEngine(initialAvailability = EngineAvailability.UNAVAILABLE)
        val viewModel = viewModel(repository, testScheduler, engine)
        viewModel.refresh()
        advanceUntilIdle()

        engine.setAvailability(EngineAvailability.AVAILABLE)
        engine.enqueueSuccess(
            AgendaBuildResult(
                entries = listOf(
                    AgendaItem(
                        path = "engine.org",
                        startLine = 5,
                        title = "Queried",
                        date = today.toString(),
                        todo = "TODO",
                    ),
                ),
            ),
        )
        viewModel.runQuery("TODO=\"x\"")
        advanceUntilIdle()

        assertTrue(viewModel.state.value.queryActive)
        assertEquals(AgendaSource.EMACS, viewModel.state.value.source)
        assertEquals("Queried", viewModel.state.value.groups.today.single().headline)
        assertNull(viewModel.state.value.queryProblem)
    }

    @Test
    fun `query unavailable keeps the native list`() = runTest {
        val repository = FakeAgendaRepository().apply {
            groups = AgendaGroups(today = listOf(entry("Native")))
        }
        val engine = FakeEmacsEngine(initialAvailability = EngineAvailability.UNAVAILABLE)
        val viewModel = viewModel(repository, testScheduler, engine)
        viewModel.refresh()
        advanceUntilIdle()

        viewModel.runQuery("TODO=\"x\"")
        advanceUntilIdle()

        assertEquals(
            AgendaQueryProblem.ENGINE_UNAVAILABLE,
            viewModel.state.value.queryProblem,
        )
        assertEquals("Native", viewModel.state.value.groups.today.single().headline)
        assertFalse(viewModel.state.value.queryActive)
    }

    @Test
    fun `stale mirror rejects the query`() = runTest {
        val repository = FakeAgendaRepository().apply {
            groups = AgendaGroups(today = listOf(entry("Native")))
        }
        val engine = FakeEmacsEngine()
        val viewModel = viewModel(repository, testScheduler, engine, fresh = false)
        viewModel.refresh()
        advanceUntilIdle()

        viewModel.runQuery("TODO=\"x\"")
        advanceUntilIdle()

        assertEquals(AgendaQueryProblem.MIRROR_STALE, viewModel.state.value.queryProblem)
        assertFalse(viewModel.state.value.queryActive)
    }

    @Test
    fun `clearing a query returns to the native filtered list`() = runTest {
        val repository = FakeAgendaRepository().apply {
            groups = AgendaGroups(today = listOf(entry("Native")))
        }
        val engine = FakeEmacsEngine(initialAvailability = EngineAvailability.UNAVAILABLE)
        val viewModel = viewModel(repository, testScheduler, engine)
        viewModel.refresh()
        advanceUntilIdle()
        engine.setAvailability(EngineAvailability.AVAILABLE)
        engine.enqueueSuccess(AgendaBuildResult(entries = emptyList()))
        viewModel.runQuery("x")
        advanceUntilIdle()
        assertTrue(viewModel.state.value.groups.today.isEmpty())

        viewModel.clearQuery()
        advanceUntilIdle()

        assertFalse(viewModel.state.value.queryActive)
        assertEquals("", viewModel.state.value.query)
        assertEquals("Native", viewModel.state.value.groups.today.single().headline)
    }

    @Test
    fun `view mode switch changes visible sections`() = runTest {
        val repository = FakeAgendaRepository().apply {
            groups = AgendaGroups(
                today = listOf(entry("Today")),
                thisWeek = listOf(entry("Week", due = today.plusDays(2))),
            )
        }
        val viewModel = viewModel(repository, testScheduler)
        viewModel.refresh()
        advanceUntilIdle()

        // T-275 (S-043 FR-13): дефолт — «Даты» (org-agenda: неделя + просрочка).
        assertEquals(AgendaViewMode.DATES, viewModel.state.value.viewMode)
        assertTrue(viewModel.state.value.sections.isEmpty())
        assertEquals(2, viewModel.state.value.dateGroups.size)

        // «Неделя»: секции WEEK-модели (включая «Без даты», если она есть).
        viewModel.setViewMode(AgendaViewMode.WEEK)
        assertEquals(AgendaViewMode.WEEK, viewModel.state.value.viewMode)
        assertEquals(2, viewModel.state.value.sections.size)
        assertTrue(viewModel.state.value.dateGroups.isEmpty())

        // «Список»: те же секции, что и «Неделя» (дневные заголовки — на экране).
        viewModel.setViewMode(AgendaViewMode.LIST)
        assertEquals(2, viewModel.state.value.sections.size)
        assertTrue(viewModel.state.value.dateGroups.isEmpty())
    }

    // --- T-249 (S-043 FR-13): навигация по неделям ---------------------------

    @Test
    fun `week navigation shifts the offset and the label window`() = runTest {
        val repository = FakeAgendaRepository().apply {
            groups = AgendaGroups(today = listOf(entry("Today")))
        }
        val viewModel = viewModel(repository, testScheduler)
        viewModel.refresh()
        advanceUntilIdle()
        assertEquals(0, viewModel.state.value.weekOffset)

        viewModel.nextWeek()
        advanceUntilIdle()
        assertEquals(1, viewModel.state.value.weekOffset)
        assertEquals(
            today.plusDays(7),
            AgendaPresentation.weekStart(viewModel.state.value.today, viewModel.state.value.weekOffset),
        )

        viewModel.prevWeek()
        viewModel.prevWeek()
        advanceUntilIdle()
        assertEquals(-1, viewModel.state.value.weekOffset)
        assertEquals(today.minusDays(7), AgendaPresentation.weekStart(today, -1))
    }

    @Test
    fun `forward week navigation reloads with a widened window`() = runTest {
        val repository = FakeAgendaRepository().apply {
            groups = AgendaGroups(today = listOf(entry("Today")))
        }
        val viewModel = viewModel(repository, testScheduler)
        viewModel.refresh()
        advanceUntilIdle()
        assertEquals(today.plusDays(7), repository.lastWeekEnd)
        val callsAfterLoad = repository.calls

        viewModel.nextWeek()
        advanceUntilIdle()

        // Окно загрузки расширено до today+14.
        assertEquals(today.plusDays(14), repository.lastWeekEnd)
        assertEquals(callsAfterLoad + 1, repository.calls)

        // Шаг назад к текущей неделе сужает окно обратно (иначе расширенный
        // THIS_WEEK протёк бы в offset 0).
        viewModel.prevWeek()
        advanceUntilIdle()
        assertEquals(0, viewModel.state.value.weekOffset)
        assertEquals(today.plusDays(7), repository.lastWeekEnd)
        assertEquals(callsAfterLoad + 2, repository.calls)
    }

    @Test
    fun `backward week navigation does not reload and keeps overdue anchored`() = runTest {
        val repository = FakeAgendaRepository().apply {
            groups = AgendaGroups(
                overdue = listOf(
                    entry("LastWeek", due = today.minusDays(3)),
                    entry("Ancient", due = today.minusDays(30)),
                ),
                today = listOf(entry("Today")),
            )
        }
        val viewModel = viewModel(repository, testScheduler)
        viewModel.refresh()
        advanceUntilIdle()
        // T-275: дефолт — «Даты»; навигации по неделям нужен вид «Неделя».
        viewModel.setViewMode(AgendaViewMode.WEEK)
        val callsAfterLoad = repository.calls

        viewModel.prevWeek()
        advanceUntilIdle()

        // Прошлое уже в OVERDUE — перезагрузка не нужна.
        assertEquals(callsAfterLoad, repository.calls)
        // Просрочка считается от РЕАЛЬНОГО сегодня: секция не смещается.
        assertEquals(2, viewModel.state.value.groups.overdueCount)
        assertEquals(1, viewModel.state.value.groups.todayCount)
        // THIS_WEEK показывает записи смещённой недели (из OVERDUE).
        val thisWeek = viewModel.state.value.sections
            .first { it.section == AgendaSection.THIS_WEEK }
        assertEquals(listOf("LastWeek"), thisWeek.entries.map { it.headline })
    }

    @Test
    fun `week offset survives a refresh`() = runTest {
        val repository = FakeAgendaRepository().apply {
            groups = AgendaGroups(today = listOf(entry("Today")))
        }
        val viewModel = viewModel(repository, testScheduler)
        viewModel.refresh()
        advanceUntilIdle()
        viewModel.nextWeek()
        advanceUntilIdle()

        viewModel.refresh()
        advanceUntilIdle()

        assertEquals(1, viewModel.state.value.weekOffset)
        assertEquals(today.plusDays(14), repository.lastWeekEnd)
    }

    @Test
    fun `week shift reanchor reads the on-screen previous layout, not a hybrid`() = runTest {
        // D-1 (ревью M83): previous для reanchor — раскладка КАК ОНА БЫЛА на
        // экране (старый weekOffset + старые groups). Гибрид (новый offset +
        // старые groups) не содержит THIS_WEEK-строки W → offset W проецируется
        // на NO_DATE-строку N и point следует за чужой identity. Паритет
        // key-based reanchor S-053 FR-8: W ушла из окна → ordinal-кламп на W2.
        val t = row(1, title = "T")
        val w = row(5, due = today.plusDays(3), title = "W")
        val w2 = row(91, due = today.plusDays(9), title = "W2")
        val n = row(9, title = "N").copy(dueDate = null, isToday = false, isThisWeek = false)
        val first = AgendaGroups(today = listOf(t), thisWeek = listOf(w), noDate = listOf(n))
        val second = AgendaGroups(today = listOf(t), thisWeek = listOf(w2), noDate = listOf(n))
        val repository = object : AgendaRepository {
            override suspend fun load(today: LocalDate, weekEnd: LocalDate): AgendaGroups =
                if (weekEnd <= today.plusDays(7)) first else second
        }
        val viewModel = viewModel(repository, testScheduler)
        viewModel.refresh()
        advanceUntilIdle()
        viewModel.setViewMode(AgendaViewMode.WEEK)
        viewModel.setPoint(viewModel.rowOffset(5)) // point на THIS_WEEK-строке W
        assertNull(viewModel.state.value.mark)

        viewModel.nextWeek() // span 1→2 → reload с расширенным окном
        advanceUntilIdle()

        // W (due today+3) не отображается в неделе 2: ordinal-кламп на вторую
        // строку задач новой раскладки (W2), а не follow за NO_DATE-строкой N.
        assertEquals(viewModel.rowOffset(91), viewModel.state.value.point)
        assertNull(viewModel.state.value.mark)
    }

    @Test
    fun `week navigation in query mode shifts presentation without reload`() = runTest {
        val repository = FakeAgendaRepository().apply {
            groups = AgendaGroups(today = listOf(entry("Native")))
        }
        val engine = FakeEmacsEngine()
        val viewModel = viewModel(repository, testScheduler, engine)
        viewModel.refresh()
        advanceUntilIdle()
        engine.enqueueSuccess(AgendaBuildResult(entries = emptyList()))
        viewModel.runQuery("x")
        advanceUntilIdle()
        assertTrue(viewModel.state.value.queryActive)
        val callsAfterQuery = repository.calls

        viewModel.nextWeek()
        advanceUntilIdle()

        // Query-режим не сбрасывается и не перезагружается нативно.
        assertEquals(1, viewModel.state.value.weekOffset)
        assertTrue(viewModel.state.value.queryActive)
        assertEquals(callsAfterQuery, repository.calls)
    }

    @Test
    fun `clear filters resets tags too`() = runTest {
        val repository = FakeAgendaRepository().apply {
            groups = AgendaGroups(
                today = listOf(
                    entry("Work", tags = listOf("work")),
                    entry("Home", tags = listOf("home")),
                ),
            )
        }
        val viewModel = viewModel(repository, testScheduler)
        viewModel.refresh()
        advanceUntilIdle()

        viewModel.toggleTag("work")
        advanceUntilIdle()
        assertEquals(setOf("work"), viewModel.state.value.filter.tags)

        viewModel.clearFilters()
        advanceUntilIdle()
        assertTrue(viewModel.state.value.filter.tags.isEmpty())
        assertFalse(viewModel.state.value.filter.isActive)
        assertEquals(2, viewModel.state.value.groups.todayCount)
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

    /**
     * T-129: the index pass that follows a save finishes while the agenda is
     * off-screen — the event must not be lost, otherwise the agenda keeps the
     * old date until the next reload.
     */
    @Test
    fun `a finished index pass refreshes the agenda`() = runTest {
        val repository = FakeAgendaRepository().apply {
            groups = AgendaGroups(overdue = listOf(entry("Old", due = today.minusDays(1))))
        }
        val indexStatusStore = IndexStatusStore()
        val viewModel = viewModel(repository, testScheduler, indexStatusStore = indexStatusStore)
        advanceUntilIdle()

        viewModel.refresh()
        advanceUntilIdle()
        assertEquals(1, viewModel.state.value.groups.overdueCount)

        // The task was rescheduled: the index pass finished.
        repository.groups = AgendaGroups(today = listOf(entry("Rescheduled")))
        indexStatusStore.publish(
            IndexStatus(running = false, processed = 1, total = 1, indexed = 1),
        )
        advanceUntilIdle()

        assertEquals(0, viewModel.state.value.groups.overdueCount)
        assertEquals(listOf("Rescheduled"), viewModel.state.value.groups.today.map { it.headline })
    }

    /** The initial status value must not cause a double load on startup. */
    @Test
    fun `the initial index status does not reload the agenda`() = runTest {
        val repository = FakeAgendaRepository().apply {
            groups = AgendaGroups(today = listOf(entry("Today")))
        }
        val indexStatusStore = IndexStatusStore()
        val viewModel = viewModel(repository, testScheduler, indexStatusStore = indexStatusStore)
        advanceUntilIdle()

        viewModel.refresh()
        advanceUntilIdle()
        val callsAfterLoad = repository.calls

        advanceUntilIdle()

        assertEquals(callsAfterLoad, repository.calls)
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

    /**
     * T-246 (S-042 FR-2.1, TC-2): the default view is native even when the
     * engine is AVAILABLE — the enqueued engine answer stays unconsumed.
     */
    @Test
    fun `available engine is not used by the default view`() = runTest {
        val repository = FakeAgendaRepository().apply {
            groups = AgendaGroups(today = listOf(entry("Native")))
        }
        val engine = FakeEmacsEngine()
        engine.enqueueSuccess(
            AgendaBuildResult(
                entries = listOf(
                    AgendaItem(
                        path = "engine.org",
                        startLine = 5,
                        title = "From engine",
                        date = today.toString(),
                        todo = "TODO",
                    ),
                ),
            ),
        )
        val viewModel = viewModel(repository, testScheduler, engine)

        viewModel.refresh()
        advanceUntilIdle()

        assertEquals(AgendaSource.NATIVE, viewModel.state.value.source)
        assertFalse(viewModel.state.value.engineError)
        assertFalse(viewModel.state.value.engineStale)
        assertFalse(viewModel.state.value.truncated)
        assertEquals("Native", viewModel.state.value.groups.today.single().headline)
        assertEquals(1, repository.calls)
        assertEquals(0, engine.agendaBuildCalls)

        // The enqueued answer survived refresh (FIFO): query mode receives it,
        // proving the default view never called the engine.
        viewModel.runQuery("TODO=\"x\"")
        advanceUntilIdle()

        assertEquals(1, engine.agendaBuildCalls)
        assertEquals(AgendaSource.EMACS, viewModel.state.value.source)
        assertEquals("From engine", viewModel.state.value.groups.today.single().headline)
    }

    /**
     * T-246: truncated is a query-mode property now (S-011/OQ-016 limit belongs
     * to the engine answer); the native default view is never truncated.
     */
    @Test
    fun `truncated engine answer is shown in query mode only`() = runTest {
        val repository = FakeAgendaRepository().apply {
            groups = AgendaGroups(today = listOf(entry("Native")))
        }
        val engine = FakeEmacsEngine()
        engine.enqueueSuccess(
            AgendaBuildResult(
                entries = listOf(
                    AgendaItem(
                        path = "engine.org",
                        startLine = 5,
                        title = "First of many",
                        date = today.toString(),
                        todo = "TODO",
                    ),
                ),
                truncated = true,
            ),
        )
        val viewModel = viewModel(repository, testScheduler, engine)

        viewModel.refresh()
        advanceUntilIdle()

        assertEquals(AgendaSource.NATIVE, viewModel.state.value.source)
        assertFalse(viewModel.state.value.truncated)
        assertEquals(1, repository.calls)
        assertEquals(0, engine.agendaBuildCalls)

        viewModel.runQuery("x")
        advanceUntilIdle()

        assertEquals(AgendaSource.EMACS, viewModel.state.value.source)
        assertTrue(viewModel.state.value.truncated)
        assertEquals(1, engine.agendaBuildCalls)
    }

    /**
     * T-246: an engine error cannot affect the default view — the engine is not
     * called at all; the error surfaces only in query mode (T-055 fallback).
     */
    @Test
    fun `engine error does not affect the native default view`() = runTest {
        val repository = FakeAgendaRepository().apply {
            groups = AgendaGroups(today = listOf(entry("Native")))
        }
        val engine = FakeEmacsEngine()
        engine.enqueueError(RpcError.of(EmacsErrorCode.PARSE, "bad agenda"))
        val viewModel = viewModel(repository, testScheduler, engine)

        viewModel.refresh()
        advanceUntilIdle()

        assertEquals(AgendaSource.NATIVE, viewModel.state.value.source)
        assertFalse(viewModel.state.value.engineError)
        assertEquals("Native", viewModel.state.value.groups.today.single().headline)
        assertEquals(1, repository.calls)
        assertNull(viewModel.state.value.errorMessage)
        assertEquals(0, engine.agendaBuildCalls)

        // The scripted error is consumed by query mode, not by the default view.
        viewModel.runQuery("TODO=\"x\"")
        advanceUntilIdle()

        assertEquals(1, engine.agendaBuildCalls)
        assertEquals(AgendaQueryProblem.QUERY_FAILED, viewModel.state.value.queryProblem)
        assertFalse(viewModel.state.value.queryActive)
    }

    @Test
    fun `unavailable engine uses the native path without an engine call`() = runTest {
        val repository = FakeAgendaRepository().apply {
            groups = AgendaGroups(today = listOf(entry("Native")))
        }
        val engine = FakeEmacsEngine(initialAvailability = EngineAvailability.UNAVAILABLE)
        val viewModel = viewModel(repository, testScheduler, engine)

        viewModel.refresh()
        advanceUntilIdle()

        assertEquals(AgendaSource.NATIVE, viewModel.state.value.source)
        assertFalse(viewModel.state.value.engineError)
        assertEquals(1, repository.calls)
        assertEquals(0, engine.agendaBuildCalls)
    }

    /**
     * T-246: a stale mirror no longer flags the default view — it is native
     * regardless; the freshness gate lives in query mode (T-049/T-055, covered
     * by `stale mirror rejects the query`).
     */
    @Test
    fun `stale mirror does not flag the native default view`() = runTest {
        val repository = FakeAgendaRepository().apply {
            groups = AgendaGroups(today = listOf(entry("Native")))
        }
        val engine = FakeEmacsEngine()
        val viewModel = viewModel(repository, testScheduler, engine, fresh = false)

        viewModel.refresh()
        advanceUntilIdle()

        assertEquals(AgendaSource.NATIVE, viewModel.state.value.source)
        assertFalse(viewModel.state.value.engineStale)
        assertFalse(viewModel.state.value.engineError)
        assertEquals("Native", viewModel.state.value.groups.today.single().headline)
        assertEquals(0, engine.agendaBuildCalls)
    }

    @Test
    fun `agenda without an engine is labeled native`() = runTest {
        val repository = FakeAgendaRepository().apply {
            groups = AgendaGroups(today = listOf(entry("Native")))
        }
        val viewModel = viewModel(repository, testScheduler)

        viewModel.refresh()
        advanceUntilIdle()

        assertEquals(AgendaSource.NATIVE, viewModel.state.value.source)
        assertFalse(viewModel.state.value.engineError)
    }

    /**
     * TC-2 (S-042 §14, T-246): refresh never calls EmacsAgendaSource.load
     * whatever the engine availability — including the subscription-triggered
     * reload (T-129, scheduleRefresh).
     */
    @Test
    fun `refresh never calls the engine regardless of availability`() = runTest {
        val repository = FakeAgendaRepository().apply {
            groups = AgendaGroups(today = listOf(entry("Native")))
        }
        val engine = FakeEmacsEngine()
        val viewModel = viewModel(repository, testScheduler, engine)

        viewModel.refresh()
        advanceUntilIdle()
        assertEquals(0, engine.agendaBuildCalls)

        engine.setAvailability(EngineAvailability.UNAVAILABLE)
        viewModel.refresh()
        advanceUntilIdle()
        assertEquals(0, engine.agendaBuildCalls)

        // Subscription path (T-129) with an AVAILABLE engine and a scripted
        // answer: still native, the answer stays unconsumed.
        engine.setAvailability(EngineAvailability.AVAILABLE)
        engine.enqueueSuccess(AgendaBuildResult(entries = emptyList()))
        viewModel.scheduleRefresh()
        advanceUntilIdle()

        assertEquals(0, engine.agendaBuildCalls)
        assertEquals(AgendaSource.NATIVE, viewModel.state.value.source)
        assertEquals("Native", viewModel.state.value.groups.today.single().headline)
    }

    /** TC-2 (T-246): tag filters stay native even with an AVAILABLE engine. */
    @Test
    fun `tag filter stays native with an available engine`() = runTest {
        val repository = FakeAgendaRepository().apply {
            groups = AgendaGroups(
                today = listOf(
                    entry("Work", tags = listOf("work")),
                    entry("Home", tags = listOf("home")),
                ),
            )
        }
        val engine = FakeEmacsEngine()
        engine.enqueueSuccess(AgendaBuildResult(entries = emptyList()))
        val viewModel = viewModel(repository, testScheduler, engine)
        viewModel.refresh()
        advanceUntilIdle()

        viewModel.toggleTag("work")
        advanceUntilIdle()

        assertEquals(AgendaSource.NATIVE, viewModel.state.value.source)
        assertEquals(0, engine.agendaBuildCalls)
        assertEquals("Work", viewModel.state.value.groups.today.single().headline)
    }

    @Test
    fun `the overdue section is collapsed at the start of the session`() = runTest {
        val repository = FakeAgendaRepository().apply {
            groups = AgendaGroups(
                overdue = listOf(entry("Old", due = today.minusDays(3))),
                today = listOf(entry("Today")),
            )
        }
        val viewModel = viewModel(repository, testScheduler)

        // T-130: по умолчанию «Просрочено» свёрнуто — иначе длинный список
        // просроченных выталкивает «Сегодня» за экран.
        assertEquals(setOf(AgendaSection.OVERDUE), viewModel.state.value.collapsedSections)
    }

    @Test
    fun `section folding toggles and survives a refresh`() = runTest {
        val repository = FakeAgendaRepository().apply {
            groups = AgendaGroups(
                overdue = listOf(entry("Old", due = today.minusDays(3))),
                today = listOf(entry("Today")),
            )
        }
        val viewModel = viewModel(repository, testScheduler)
        viewModel.refresh()
        advanceUntilIdle()
        // T-275: дефолт — «Даты» (секций нет); тест — про секции WEEK.
        viewModel.setViewMode(AgendaViewMode.WEEK)

        // По умолчанию «Просрочено» свёрнуто (T-130).
        assertEquals(setOf(AgendaSection.OVERDUE), viewModel.state.value.collapsedSections)

        // Тап — развернуть: раздел появляется со своим заголовком и счётчиком.
        viewModel.toggleSection(AgendaSection.OVERDUE)
        assertTrue(viewModel.state.value.collapsedSections.isEmpty())
        assertEquals(1, viewModel.state.value.sections.first { it.section == AgendaSection.OVERDUE }.count)

        // Повторный тап — свернуть.
        viewModel.toggleSection(AgendaSection.OVERDUE)
        assertEquals(setOf(AgendaSection.OVERDUE), viewModel.state.value.collapsedSections)

        // Свёрнутое состояние переживает обновление данных.
        viewModel.refresh()
        advanceUntilIdle()
        assertEquals(setOf(AgendaSection.OVERDUE), viewModel.state.value.collapsedSections)
    }

    /**
     * TC-3 (S-042 §14, T-247, FR-3.1): the start-up burst — screen leading
     * trigger + first index/mirror emissions raised BEFORE the leading load
     * reads data — coalesces into ONE perf.agenda.query (not three): the load
     * snapshots their seq and absorbs them.
     */
    @Test
    fun `start-up burst coalesces into one query`() = runTest {
        val log = EventLog()
        AppLog.install(log)
        val repository = FakeAgendaRepository().apply {
            groups = AgendaGroups(today = listOf(entry("Today")))
        }
        val indexStore = IndexStatusStore()
        val mirrorStore = MirrorStatusStore()
        val viewModel = viewModel(
            repository, testScheduler,
            indexStatusStore = indexStore, mirrorStatusStore = mirrorStore,
        )
        advanceUntilIdle() // init subscription collects; drop(1) skips initial

        // The burst invalidations are raised and processed before the leading
        // load reads — they are part of the same start-up burst it absorbs.
        indexStore.publish(IndexStatus(running = false, processed = 1, total = 1, indexed = 1))
        mirrorStore.publish(MirrorStatus(copiedFiles = 1))
        runCurrent() // scheduleRefresh runs: invalidationSeq advances, debounce armed

        viewModel.refresh() // leading screen trigger snapshots the burst seq
        advanceUntilIdle()

        assertEquals(1, repository.calls)
        val queries = log.recentRecords().filterIsInstance<LogRecord.Timing>()
            .filter { it.name == "perf.agenda.query" }
        assertEquals(1, queries.size)
        assertEquals(TimingOutcome.SUCCESS, queries.single().outcome)
    }

    /**
     * TC-3 (T-247 round 2, FR-3.3): an index pass finishing DURING a load (data
     * read at load start is stale) must NOT be absorbed — the trailing reload
     * happens and the agenda shows the fresh rows. Closes the freshness race.
     */
    @Test
    fun `invalidation during a load triggers a trailing reload`() = runTest {
        val log = EventLog()
        AppLog.install(log)
        val repository = FakeAgendaRepository().apply {
            groups = AgendaGroups(today = listOf(entry("Old")))
            loadDelayMs = 100 // leading load reads slowly
        }
        val indexStore = IndexStatusStore()
        val viewModel = viewModel(repository, testScheduler, indexStatusStore = indexStore)
        advanceUntilIdle()

        viewModel.refresh() // leading load starts reading (snapshots seq before read)
        advanceTimeBy(10) // load still in flight

        // The index pass finishes WHILE the load runs: its result is newer than
        // the data the load read at start.
        repository.groups = AgendaGroups(today = listOf(entry("Fresh")))
        indexStore.publish(IndexStatus(running = false, processed = 1, total = 1, indexed = 1))
        advanceUntilIdle()

        assertEquals(2, repository.calls) // leading + trailing
        assertEquals("Fresh", viewModel.state.value.groups.today.single().headline)
        val queries = log.recentRecords().filterIsInstance<LogRecord.Timing>()
            .filter { it.name == "perf.agenda.query" }
        assertEquals(2, queries.size)
        assertTrue(queries.all { it.outcome == TimingOutcome.SUCCESS })
    }

    /**
     * TC-3 (T-247, FR-3.3): an invalidation arriving AFTER the leading load
     * completed (a finished index pass with new data) is not swallowed — the
     * trailing reload happens and the agenda shows the fresh rows (T-129).
     */
    @Test
    fun `trailing invalidation after the window reloads`() = runTest {
        val log = EventLog()
        AppLog.install(log)
        val repository = FakeAgendaRepository().apply {
            groups = AgendaGroups(today = listOf(entry("Old")))
        }
        val indexStore = IndexStatusStore()
        val viewModel = viewModel(repository, testScheduler, indexStatusStore = indexStore)
        advanceUntilIdle()
        viewModel.refresh()
        advanceUntilIdle()
        assertEquals(1, repository.calls)

        repository.groups = AgendaGroups(today = listOf(entry("Fresh")))
        indexStore.publish(IndexStatus(running = false, processed = 1, total = 1, indexed = 1))
        advanceUntilIdle()

        assertEquals(2, repository.calls)
        assertEquals("Fresh", viewModel.state.value.groups.today.single().headline)
        val queries = log.recentRecords().filterIsInstance<LogRecord.Timing>()
            .filter { it.name == "perf.agenda.query" }
        assertEquals(2, queries.size)
        assertTrue(queries.all { it.outcome == TimingOutcome.SUCCESS })
    }

    /**
     * TC-3 (T-247, FR-3.2): a refresh superseded on purpose (explicit refresh
     * cancels the in-flight load) is journaled as coalesced, never failure.
     */
    @Test
    fun `superseded refresh is coalesced not failure`() = runTest {
        val log = EventLog()
        AppLog.install(log)
        val repository = FakeAgendaRepository().apply {
            groups = AgendaGroups(today = listOf(entry("Today")))
            loadDelayMs = 100
        }
        val viewModel = viewModel(repository, testScheduler)

        viewModel.refresh() // load #1 in flight
        advanceTimeBy(10)
        viewModel.refresh() // explicit supersede cancels load #1
        advanceUntilIdle()

        val queries = log.recentRecords().filterIsInstance<LogRecord.Timing>()
            .filter { it.name == "perf.agenda.query" }
        assertEquals(2, queries.size)
        assertEquals(1, queries.count { it.outcome == TimingOutcome.COALESCED })
        assertEquals(1, queries.count { it.outcome == TimingOutcome.SUCCESS })
        assertTrue(queries.none { it.outcome == TimingOutcome.FAILURE })
    }

    /**
     * TC-3 (T-247, FR-3.4): a lone refresh outside start-up is the leading edge
     * — it loads immediately, without waiting the coalescing window.
     */
    @Test
    fun `single refresh outside start-up loads immediately`() = runTest {
        val repository = FakeAgendaRepository().apply {
            groups = AgendaGroups(today = listOf(entry("Today")))
        }
        val viewModel = viewModel(repository, testScheduler)

        viewModel.refresh()
        advanceTimeBy(1) // far less than REFRESH_DEBOUNCE_MS — no window wait

        assertEquals(1, repository.calls)
        assertFalse(viewModel.state.value.loading)
        assertEquals(1, viewModel.state.value.groups.todayCount)
    }

    private fun viewModel(
        repository: AgendaRepository,
        scheduler: kotlinx.coroutines.test.TestCoroutineScheduler,
        engine: EmacsEngine? = null,
        fresh: Boolean = true,
        indexStatusStore: IndexStatusStore? = null,
        mirrorStatusStore: MirrorStatusStore? = null,
    ) = AgendaViewModel(
        repository = repository,
        ioDispatcher = UnconfinedTestDispatcher(scheduler),
        todayProvider = { today },
        emacsAgendaSource = engine?.let { current ->
            EmacsAgendaSource(
                engine = { current },
                timeout = 1.seconds,
                freshness = { fresh },
            )
        },
        indexStatusStore = indexStatusStore,
        mirrorStatusStore = mirrorStatusStore,
    )

    private fun entry(
        title: String,
        todo: String = "TODO",
        tags: List<String> = emptyList(),
        due: LocalDate = today,
        overdue: Boolean = false,
    ) = AgendaEntry(
        headline = title,
        filePath = "a.org",
        startLine = 1,
        dueDate = due,
        todoKeyword = todo,
        isOverdue = overdue,
        isToday = !overdue,
        isThisWeek = !overdue,
        tags = tags,
    )

    // ---- Point/mark buffer (S-053 → S-061, T-352) ------------------------

    private fun row(line: Int, due: LocalDate = today, title: String = "row") =
        entry(title, due = due).copy(startLine = line)

    private fun repositoryWith(vararg entries: AgendaEntry): FakeAgendaRepository =
        FakeAgendaRepository().apply { groups = AgendaGroups(today = entries.toList()) }

    /** Layout key of the item under point (row or header), or `null`. */
    private fun AgendaViewModel.pointItemKey(): String? {
        val line = bufferOf(state.value).rowOf(state.value.point)
        return layoutOf(state.value).getOrNull(line)?.key
    }

    /** Buffer offset of the first char of the task row with [startLine]. */
    private fun AgendaViewModel.rowOffset(startLine: Int): Int {
        val state = state.value
        val items = layoutOf(state)
        val line = items.indexOfFirst {
            it is AgendaLayoutItem.Row && it.entry.startLine == startLine
        }
        return bufferOf(state).offsetOf(line, 0)
    }

    /**
     * S-062 FR-3/TC-2 (T-355): read-only-инвариант буфера — point/mark-
     * манипуляции команд редактирования (`t`/`s`/`d` ставят/читают point,
     * не пишут текст) НЕ меняют текст буфера: пересборка только при refresh.
     */
    @Test
    fun editCommandPointManipulationsDoNotChangeBufferText() = runTest(mainDispatcher) {
        val repository = repositoryWith(
            row(1, title = "one"),
            row(2, title = "two"),
            row(3, due = today.plusDays(1), title = "three"),
        )
        val viewModel = viewModel(repository, testScheduler)
        viewModel.refresh()
        advanceUntilIdle()
        val textBefore = viewModel.bufferOf(viewModel.state.value).lines.joinToString("\n")

        // Что делают исполнители команд до записи: движения, постановка
        // point на первую строку (`t` fallback), mark/регион, чтение entry.
        viewModel.move(EmacsMotion.Command.NEXT_LINE)
        viewModel.move(EmacsMotion.Command.PREVIOUS_LINE)
        viewModel.placePointForTodo(source = "hardware")
        viewModel.setPoint(viewModel.rowOffset(2))
        viewModel.setMark()
        viewModel.regionText()
        viewModel.cursorEntry()
        viewModel.clearMark()

        assertEquals(
            "текст буфера до пересборки обязан быть идентичен исходному",
            textBefore,
            viewModel.bufferOf(viewModel.state.value).lines.joinToString("\n"),
        )
    }

    @Test
    fun pointMovesByCharactersAndLines() = runTest(mainDispatcher) {
        val repository = repositoryWith(
            row(1, title = "one"),
            row(2, title = "two"),
            row(3, due = today.plusDays(1), title = "three"),
        )
        val vm = viewModel(repository, testScheduler)
        vm.refresh()
        advanceUntilIdle()

        // FR-9: point opens on the first task row.
        assertEquals("dates-$today-a.org:1", vm.pointItemKey())
        val start = vm.state.value.point
        // C-f moves one character; C-b back.
        assertEquals(start + 1, vm.move(EmacsMotion.Command.FORWARD_CHAR))
        assertEquals(start, vm.move(EmacsMotion.Command.BACKWARD_CHAR))
        // n/p walk buffer LINES (headers included, S-061 FR-3): the next line
        // after row 1 is row 2 (same day, no grid).
        assertEquals("dates-$today-a.org:2", vm.move(EmacsMotion.Command.NEXT_LINE)?.let { vm.pointItemKey() })
        // Boundary: M-> goes to the buffer end, M-< to the start (no wrap).
        vm.move(EmacsMotion.Command.END_OF_BUFFER)
        assertEquals(vm.bufferOf(vm.state.value).length, vm.state.value.point)
        vm.move(EmacsMotion.Command.BEGINNING_OF_BUFFER)
        assertEquals(0, vm.state.value.point)
    }

    @Test
    fun pointKeepsItsEntryAcrossViewModeSwitch() = runTest(mainDispatcher) {
        val vm = viewModel(
            repositoryWith(row(1, title = "one"), row(2, title = "two")),
            testScheduler,
        )
        vm.refresh()
        advanceUntilIdle()
        vm.setPoint(vm.rowOffset(2))
        assertEquals(2, vm.cursorEntry()?.startLine)

        vm.setViewMode(AgendaViewMode.WEEK)

        // The entry identity follows point into the new mode (S-053 FR-8).
        assertEquals(2, vm.cursorEntry()?.startLine)
        assertEquals("a.org:2", AgendaLayout.rowKeyOf(vm.cursorEntry()!!))
    }

    @Test
    fun pointSurvivesRefreshAndClampsWhenItsRowDisappears() = runTest(mainDispatcher) {
        val repository = repositoryWith(row(1), row(2), row(3))
        val vm = viewModel(repository, testScheduler)
        vm.refresh()
        advanceUntilIdle()
        vm.setPoint(vm.rowOffset(3))
        assertEquals(3, vm.cursorEntry()?.startLine)

        repository.groups = AgendaGroups(today = listOf(row(1), row(2)))
        vm.refresh()
        advanceUntilIdle()

        // Row 3 gone → clamp by the previous task-row ordinal → row 2.
        assertEquals(2, vm.cursorEntry()?.startLine)
    }

    @Test
    fun pointSurvivesRefreshWhenItsRowStillExists() = runTest(mainDispatcher) {
        val repository = repositoryWith(row(1), row(2))
        val vm = viewModel(repository, testScheduler)
        vm.refresh()
        advanceUntilIdle()
        vm.setPoint(vm.rowOffset(2))

        repository.groups = AgendaGroups(today = listOf(row(1), row(2), row(3)))
        vm.refresh()
        advanceUntilIdle()

        assertEquals(2, vm.cursorEntry()?.startLine)
    }

    @Test
    fun pointResetWhenAgendaBecomesEmpty() = runTest(mainDispatcher) {
        val repository = repositoryWith(row(1))
        val vm = viewModel(repository, testScheduler)
        vm.refresh()
        advanceUntilIdle()
        vm.setPoint(vm.rowOffset(1))

        repository.groups = AgendaGroups()
        vm.refresh()
        advanceUntilIdle()

        assertEquals(0, vm.state.value.point)
        assertNull(vm.cursorEntry())
    }

    @Test
    fun collapsingThePointSectionMovesItOffTheHiddenRow() = runTest(mainDispatcher) {
        val vm = viewModel(repositoryWith(row(1)), testScheduler)
        vm.refresh()
        advanceUntilIdle()
        vm.setViewMode(AgendaViewMode.WEEK)
        vm.setPoint(vm.rowOffset(1))
        assertEquals(1, vm.cursorEntry()?.startLine)

        // Collapsing «Сегодня» hides its only row — point cannot stay there.
        vm.toggleSection(AgendaSection.TODAY)

        assertNull(vm.cursorEntry())
    }

    @Test
    fun pointDoesNotJournalPathsOrTitles() = runTest(mainDispatcher) {
        val vm = viewModel(repositoryWith(row(1, title = "secret title")), testScheduler)
        vm.refresh()
        advanceUntilIdle()
        vm.move(EmacsMotion.Command.NEXT_LINE)

        val values = AppLog.log.recentRecords()
            .filterIsInstance<LogRecord.Event>()
            .filter { it.name == "ui.agenda.key" }
            .flatMap { record -> record.attributes.values }
        assertTrue(values.none { it.contains("secret") || it.contains("a.org") })
    }

    // ---- S-053 FR-9: editable on entry ----------------------------------

    @Test
    fun agendaOpensWithPointOnTheFirstRow() = runTest(mainDispatcher) {
        val vm = viewModel(repositoryWith(row(1), row(2)), testScheduler)
        vm.refresh()
        advanceUntilIdle()

        assertEquals("dates-$today-a.org:1", vm.pointItemKey())
        assertNotNull(vm.cursorEntry())
    }

    @Test
    fun emptyAgendaOpensAtZero() = runTest(mainDispatcher) {
        val vm = viewModel(FakeAgendaRepository(), testScheduler)
        vm.refresh()
        advanceUntilIdle()

        assertEquals(0, vm.state.value.point)
        assertNull(vm.cursorEntry())
    }

    @Test
    fun autoPointFollowsTheFirstRowIntoAnotherMode() = runTest(mainDispatcher) {
        val vm = viewModel(repositoryWith(row(1)), testScheduler)
        vm.refresh()
        advanceUntilIdle()

        vm.setViewMode(AgendaViewMode.WEEK)

        assertEquals("a.org:1", AgendaLayout.rowKeyOf(vm.cursorEntry()!!))
    }

    private class FakeAgendaRepository : AgendaRepository {
        var groups = AgendaGroups()
        var error: Exception? = null
        var calls: Int = 0
            private set
        var lastToday: LocalDate? = null
            private set

        /** T-249: the week window end of the last load (default = today + 7). */
        var lastWeekEnd: LocalDate? = null
            private set

        /** Simulates an in-flight load so coalescing/trailing can be observed. */
        var loadDelayMs: Long = 0

        override suspend fun load(today: LocalDate, weekEnd: LocalDate): AgendaGroups {
            calls++
            lastToday = today
            lastWeekEnd = weekEnd
            if (loadDelayMs > 0) delay(loadDelayMs)
            error?.let { throw it }
            return groups
        }
    }
}
