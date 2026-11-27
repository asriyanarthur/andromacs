package com.example.andromacs.feature.outline

import com.example.andromacs.core.emacs.EmacsEngine
import com.example.andromacs.core.editor.PlanningDate
import com.example.andromacs.core.emacs.FakeEmacsEngine
import com.example.andromacs.core.emacs.OutlineItem
import com.example.andromacs.core.emacs.OutlineQueryResult
import com.example.andromacs.core.io.link.ResolvedLink
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.logging.EventLog
import com.example.andromacs.core.parser.FoldingKey
import com.example.andromacs.core.parser.FoldingState
import com.example.andromacs.core.parser.FoldingStatePersistence
import com.example.andromacs.core.parser.OrgDocument
import com.example.andromacs.core.parser.OrgLinkParser
import com.example.andromacs.TestDocuments
import com.example.andromacs.core.parser.OutlineFilter
import com.example.andromacs.core.parser.OutlineFocus
import com.example.andromacs.core.parser.OutlineNarrowing
import com.example.andromacs.core.parser.OutlineEntry
import com.example.andromacs.feature.clock.ClockFailure
import com.example.andromacs.feature.clock.ClockOutcome
import com.example.andromacs.feature.clock.ClockRepository
import com.example.andromacs.feature.planning.PlanningFailure
import com.example.andromacs.feature.planning.PlanningOutcome
import com.example.andromacs.feature.planning.PlanningRepository
import com.example.andromacs.feature.properties.PropertiesFailure
import com.example.andromacs.feature.properties.PropertiesLoad
import com.example.andromacs.feature.properties.PropertiesRepository
import com.example.andromacs.feature.properties.PropertiesSave
import com.example.andromacs.feature.properties.PropertyRow
import com.example.andromacs.feature.todo.TodoCycleOutcome
import com.example.andromacs.feature.todo.TodoCycleRepository
import com.example.andromacs.feature.todo.TodoFailure
import java.time.Duration
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * JVM unit tests for [OutlineViewModel] (T-025 AC-3).
 *
 * Like every `:app` unit test they need an Android SDK/AGP test task and were
 * **not executed** in the current no-SDK environment (see docs/STATE.md).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class OutlineViewModelTest {

    private val mainDispatcher = StandardTestDispatcher()

    /** T-236: формат UUID создаваемого значения `:ID:` (UUID.randomUUID). */
    private val UUID_PATTERN =
        Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")

    private val document by lazy {
        TestDocuments.parse(
            listOf(
                "* TODO Task [#A] :work:",
                "SCHEDULED: <2026-03-01 Sun>",
                "** DONE Child :home:",
                "* Other",
            ),
        )
    }

    /** The raw text [document] was parsed from (S-033 FR-D1). */
    private val rawText = listOf(
        "* TODO Task [#A] :work:",
        "SCHEDULED: <2026-03-01 Sun>",
        "** DONE Child :home:",
        "* Other",
    ).joinToString("\n")

    /** Deep tree with `#+STARTUP: overview` (S-040 TC-3, T-231). */
    private val startupLines = listOf(
        "#+STARTUP: overview",
        "* Проект",
        "** Раздел",
        "*** TODO Глубокая задача",
        "**** Подзадача",
        "* Другое",
    )
    private val startupDocument by lazy { TestDocuments.parse(startupLines) }
    private val startupRaw = startupLines.joinToString("\n")

    private fun loaded(document: OrgDocument): OutlineLoadResult.Loaded =
        loaded(document, rawText)

    /** Variant with an explicit raw text (S-040 TC-3: `#+STARTUP:` varies). */
    private fun loaded(document: OrgDocument, rawText: String): OutlineLoadResult.Loaded =
        OutlineLoadResult.Loaded(document = document, rawText = rawText)

    @Before
    fun setUp() {
        Dispatchers.setMain(mainDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `starts in Loading`() {
        val viewModel = viewModel(FakeOutlineRepository())

        assertEquals(OutlineState.Loading, viewModel.state.value)
    }

    @Test
    fun `loads the document`() = runTest {
        val repository = FakeOutlineRepository(loaded(document))
        val viewModel = viewModel(repository, ioDispatcher = UnconfinedTestDispatcher(testScheduler))

        viewModel.load()
        advanceUntilIdle()

        assertEquals(OutlineState.Loaded(document, rawText), viewModel.state.value)
        assertEquals(1, repository.calls)
        assertEquals("todo.org", repository.lastPath)
    }

    @Test
    fun `loaded state carries the raw text of the file`() = runTest {
        val repository = FakeOutlineRepository(loaded(document))
        val viewModel = viewModel(repository, ioDispatcher = UnconfinedTestDispatcher(testScheduler))

        viewModel.load()
        advanceUntilIdle()

        // S-033 FR-D1/TC-9: the rows draw this text, so the state must carry it.
        val state = viewModel.state.value as OutlineState.Loaded
        assertEquals(document, state.document)
        assertEquals(rawText, state.rawText)
        assertEquals(rawText.lines(), state.rawText.lines())
    }

    /** T-232 (S-021 FR-7): the faces use the effective set of the open file. */
    @Test
    fun `todoKeywords is the effective set of the loaded file`() = runTest {
        val lines = listOf(
            "#+TODO: TODO NEXT CANCELLED | DONE CANCEL",
            "* TODO Задача",
            "* CANCEL Отменено",
        )
        val fileDocument = TestDocuments.parse(lines)
        val repository = FakeOutlineRepository(loaded(fileDocument, lines.joinToString("\n")))
        val viewModel = viewModel(repository, ioDispatcher = UnconfinedTestDispatcher(testScheduler))

        viewModel.load()
        advanceUntilIdle()

        assertEquals(
            com.example.andromacs.core.parser.TodoKeywordSet(
                active = listOf("TODO", "NEXT", "CANCELLED"),
                done = listOf("DONE", "CANCEL"),
            ),
            viewModel.todoKeywords.value,
        )
    }

    /** Without a directive the fallback applies; Loading/Error keep it too. */
    @Test
    fun `todoKeywords falls back to the configured set without a directive`() = runTest {
        val fallback = com.example.andromacs.core.parser.TodoKeywordSet(
            active = listOf("TODO", "NEXT"),
            done = listOf("DONE", "SHIPPED"),
        )
        val repository = FakeOutlineRepository(loaded(document))
        val viewModel = viewModel(
            repository,
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            fallbackTodoKeywords = fallback,
        )

        // Loading keeps the fallback.
        assertEquals(fallback, viewModel.todoKeywords.value)

        viewModel.load()
        advanceUntilIdle()

        // rawText has no #+TODO: directive → the fallback wins.
        assertEquals(fallback, viewModel.todoKeywords.value)

        repository.result = OutlineLoadResult.Failure(OutlineErrorReason.READ_ERROR, "boom")
        viewModel.retry()
        advanceUntilIdle()

        // Error keeps the fallback as well.
        assertEquals(fallback, viewModel.todoKeywords.value)
    }

    @Test
    fun `missing mirror file becomes an actionable error`() = runTest {
        val repository = FakeOutlineRepository(
            OutlineLoadResult.Failure(OutlineErrorReason.NOT_IN_MIRROR, "not found"),
        )
        val viewModel = viewModel(repository, ioDispatcher = UnconfinedTestDispatcher(testScheduler))

        viewModel.load()
        advanceUntilIdle()

        assertEquals(
            OutlineState.Error(OutlineErrorReason.NOT_IN_MIRROR, "not found"),
            viewModel.state.value,
        )
    }

    @Test
    fun `repository exception is reported as read error`() = runTest {
        val repository = FakeOutlineRepository(error = IllegalStateException("boom"))
        val viewModel = viewModel(repository, ioDispatcher = UnconfinedTestDispatcher(testScheduler))

        viewModel.load()
        advanceUntilIdle()

        assertEquals(
            OutlineState.Error(OutlineErrorReason.READ_ERROR, "boom"),
            viewModel.state.value,
        )
    }

    @Test
    fun `retry reloads after a failure`() = runTest {
        val repository = FakeOutlineRepository(
            OutlineLoadResult.Failure(OutlineErrorReason.NOT_IN_MIRROR),
        )
        val viewModel = viewModel(repository, ioDispatcher = UnconfinedTestDispatcher(testScheduler))

        viewModel.load()
        advanceUntilIdle()
        assertTrue(viewModel.state.value is OutlineState.Error)

        repository.result = loaded(document)
        viewModel.retry()
        advanceUntilIdle()

        assertEquals(OutlineState.Loaded(document, rawText), viewModel.state.value)
        assertEquals(2, repository.calls)
    }

    @Test
    fun `folding toggles, collapseAll and expandAll update visibility state`() = runTest {
        val repository = FakeOutlineRepository(loaded(document))
        val viewModel = viewModel(repository, ioDispatcher = UnconfinedTestDispatcher(testScheduler))
        viewModel.load()
        advanceUntilIdle()

        val parent = document.roots[0]
        viewModel.toggleFolding(parent)
        assertTrue(viewModel.folding.value.isCollapsed(parent))

        viewModel.collapseAll()
        assertEquals(2, viewModel.folding.value.visible(document).size)
        assertTrue(viewModel.folding.value.isCollapsed(parent))

        viewModel.expandAll()
        assertTrue(viewModel.folding.value.collapsed.isEmpty())
        assertEquals(3, viewModel.folding.value.visible(document).size)
    }

    @Test
    fun `reload resets the in-memory folding state`() = runTest {
        val repository = FakeOutlineRepository(loaded(document))
        val viewModel = viewModel(repository, ioDispatcher = UnconfinedTestDispatcher(testScheduler))
        viewModel.load()
        advanceUntilIdle()

        viewModel.toggleFolding(document.roots[0])
        assertFalse(viewModel.folding.value.collapsed.isEmpty())

        viewModel.load()
        advanceUntilIdle()

        assertTrue(viewModel.folding.value.collapsed.isEmpty())
        assertEquals(2, repository.calls)
    }

    @Test
    fun `setFilter hides non-matching headlines and their ancestors stay`() = runTest {
        val viewModel = viewModel(FakeOutlineRepository(loaded(document)))
        viewModel.load()
        advanceUntilIdle()

        viewModel.setFilter(OutlineFilter(todoKeywords = setOf("DONE")))

        val visible = viewModel.narrowing.value.narrow(document.roots)
        assertEquals(listOf("Task"), visible.map { headline -> headline.title })
        assertEquals(listOf("Child"), visible.single().children.map { headline -> headline.title })
        assertTrue(viewModel.narrowing.value.isActive)
    }

    @Test
    fun `focusTo keeps only the focused subtree`() = runTest {
        val viewModel = viewModel(FakeOutlineRepository(loaded(document)))
        viewModel.load()
        advanceUntilIdle()

        val child = document.roots[0].children.single()
        viewModel.focusTo(child)

        assertEquals(OutlineFocus(title = "Child", level = 2, startLine = 2), viewModel.narrowing.value.focus)
        val visible = viewModel.narrowing.value.narrow(document.roots)
        assertEquals(listOf("Child"), visible.map { headline -> headline.title })
    }

    @Test
    fun `setFilter preserves an active focus`() = runTest {
        val viewModel = viewModel(FakeOutlineRepository(loaded(document)))
        viewModel.load()
        advanceUntilIdle()

        viewModel.focusTo(document.roots[0])
        viewModel.setFilter(OutlineFilter(tags = setOf("home")))

        assertEquals(OutlineFocus(title = "Task", level = 1, startLine = 0), viewModel.narrowing.value.focus)
        val visible = viewModel.narrowing.value.narrow(document.roots)
        assertEquals(listOf("Task"), visible.map { headline -> headline.title })
        assertEquals(listOf("Child"), visible.single().children.map { headline -> headline.title })
    }

    @Test
    fun `toggleFocus removes an already focused headline`() = runTest {
        val viewModel = viewModel(FakeOutlineRepository(loaded(document)))
        viewModel.load()
        advanceUntilIdle()

        viewModel.toggleFocus(document.roots[0])
        assertEquals(0, viewModel.narrowing.value.focus?.startLine)

        viewModel.toggleFocus(document.roots[0])
        assertEquals(null, viewModel.narrowing.value.focus)
        assertFalse(viewModel.narrowing.value.isActive)
    }

    @Test
    fun `toggleFocus moves the focus to another headline`() = runTest {
        val viewModel = viewModel(FakeOutlineRepository(loaded(document)))
        viewModel.load()
        advanceUntilIdle()

        viewModel.toggleFocus(document.roots[0])
        viewModel.toggleFocus(document.roots[1])

        assertEquals(
            OutlineFocus(title = "Other", level = 1, startLine = 3),
            viewModel.narrowing.value.focus,
        )
        val visible = viewModel.narrowing.value.narrow(document.roots)
        assertEquals(listOf("Other"), visible.map { headline -> headline.title })
    }

    @Test
    fun `toggleFocus keeps the filter active`() = runTest {
        val viewModel = viewModel(FakeOutlineRepository(loaded(document)))
        viewModel.load()
        advanceUntilIdle()

        viewModel.setFilter(OutlineFilter(text = "task"))
        viewModel.toggleFocus(document.roots[0])
        viewModel.toggleFocus(document.roots[0])

        assertEquals(null, viewModel.narrowing.value.focus)
        assertTrue(viewModel.narrowing.value.filter.isActive)
    }

    @Test
    fun `clearNarrowing drops both the filter and the focus`() = runTest {
        val viewModel = viewModel(FakeOutlineRepository(loaded(document)))
        viewModel.load()
        advanceUntilIdle()

        viewModel.focusTo(document.roots[0])
        viewModel.setFilter(OutlineFilter(text = "child"))
        assertTrue(viewModel.narrowing.value.isActive)

        viewModel.clearNarrowing()

        assertEquals(OutlineNarrowing(), viewModel.narrowing.value)
    }

    // ------------------------------------------------------------------
    // S-043 FR-8 (T-253): widen keeps the task — the scroll anchor.
    // ------------------------------------------------------------------

    @Test
    fun `clearNarrowing anchors the scroll on the focused headline`() = runTest {
        val viewModel = viewModel(FakeOutlineRepository(loaded(document)))
        viewModel.load()
        advanceUntilIdle()

        val child = document.roots[0].children.single()
        viewModel.focusTo(child)
        assertEquals(2, child.startLine)

        viewModel.clearNarrowing()

        // The anchor is the focused line, not the file start (0).
        assertEquals(2, viewModel.scrollAnchor.value)
        assertEquals(OutlineNarrowing(), viewModel.narrowing.value)
    }

    @Test
    fun `toggleFocus off anchors the scroll on the unfocused headline`() = runTest {
        val viewModel = viewModel(FakeOutlineRepository(loaded(document)))
        viewModel.load()
        advanceUntilIdle()

        val other = document.roots[1]
        assertEquals(3, other.startLine)
        viewModel.toggleFocus(other)
        assertEquals(null, viewModel.scrollAnchor.value)

        viewModel.toggleFocus(other)

        assertEquals(null, viewModel.narrowing.value.focus)
        assertEquals(3, viewModel.scrollAnchor.value)
    }

    @Test
    fun `filter-only widen anchors the scroll on the first visible row`() = runTest {
        val viewModel = viewModel(FakeOutlineRepository(loaded(document)))
        viewModel.load()
        advanceUntilIdle()

        viewModel.setFilter(OutlineFilter(text = "other"))
        val narrowed = viewModel.narrowing.value.narrow(document.roots)
        assertEquals(listOf("Other"), narrowed.map { headline -> headline.title })
        assertEquals(3, narrowed.first().startLine)

        viewModel.clearNarrowing()

        // S-043 §7: no focus — the anchor is the first row of the narrowed view.
        assertEquals(3, viewModel.scrollAnchor.value)
    }

    @Test
    fun `repeated widen without a narrowing does not move the scroll`() = runTest {
        val viewModel = viewModel(FakeOutlineRepository(loaded(document)))
        viewModel.load()
        advanceUntilIdle()

        // Nothing is narrowed: the banner/M-x widen is a no-op (FR-T4)...
        viewModel.clearNarrowing()
        assertEquals(null, viewModel.scrollAnchor.value)

        // ...and a second widen never invents an anchor.
        viewModel.focusTo(document.roots[1])
        viewModel.clearNarrowing()
        assertEquals(3, viewModel.scrollAnchor.value)
        viewModel.consumeScrollAnchor()

        viewModel.clearNarrowing()
        assertEquals(null, viewModel.scrollAnchor.value)
    }

    @Test
    fun `consumeScrollAnchor clears the applied anchor`() = runTest {
        val viewModel = viewModel(FakeOutlineRepository(loaded(document)))
        viewModel.load()
        advanceUntilIdle()

        viewModel.focusTo(document.roots[0])
        viewModel.clearNarrowing()
        assertEquals(0, viewModel.scrollAnchor.value)

        viewModel.consumeScrollAnchor()

        assertEquals(null, viewModel.scrollAnchor.value)
    }

    @Test
    fun `reload keeps the narrowing state instead of resetting it`() = runTest {
        val repository = FakeOutlineRepository(loaded(document))
        val viewModel = viewModel(repository)
        viewModel.load()
        advanceUntilIdle()

        val child = document.roots[0].children.single()
        viewModel.focusTo(child)
        viewModel.setFilter(OutlineFilter(todoKeywords = setOf("DONE")))
        val before = viewModel.narrowing.value

        viewModel.load()
        advanceUntilIdle()

        assertEquals(2, repository.calls)
        assertEquals(before.filter, viewModel.narrowing.value.filter)
        assertEquals(before.focus, viewModel.narrowing.value.focus)
        assertTrue(viewModel.narrowing.value.isActive)
    }

    @Test
    fun `load re-resolves the anchor and updates the focus range when lines shift`() = runTest {
        val repository = FakeOutlineRepository(loaded(document))
        val session = NarrowingSession()
        val viewModel = viewModel(repository, session = session)
        viewModel.load()
        advanceUntilIdle()

        val child = document.roots[0].children.single()
        viewModel.focusTo(child)
        assertEquals(2, session.current("todo.org").focus?.startLine)
        assertEquals(2..2, session.current("todo.org").focusRange)

        repository.result = loaded(
            TestDocuments.parse(
                listOf(
                    "",
                    "* TODO Task [#A] :work:",
                    "SCHEDULED: <2026-03-01 Sun>",
                    "** DONE Child :home:",
                    "* Other",
                ),
            ),
        )
        viewModel.load()
        advanceUntilIdle()

        val resolved = session.current("todo.org").focus
        assertEquals(OutlineFocus(title = "Child", level = 2, startLine = 3), resolved)
        assertEquals(3..3, session.current("todo.org").focusRange)
        assertEquals(resolved, viewModel.narrowing.value.focus)
        assertFalse(viewModel.focusLost.value)
    }

    @Test
    fun `lost focus is dropped with an explanation while the filter is kept`() = runTest {
        val repository = FakeOutlineRepository(loaded(document))
        val session = NarrowingSession()
        val viewModel = viewModel(repository, session = session)
        viewModel.load()
        advanceUntilIdle()

        val child = document.roots[0].children.single()
        viewModel.focusTo(child)
        viewModel.setFilter(OutlineFilter(todoKeywords = setOf("DONE")))

        repository.result = loaded(TestDocuments.parse(listOf("* Other")))
        viewModel.load()
        advanceUntilIdle()

        assertEquals(null, viewModel.narrowing.value.focus)
        assertTrue(viewModel.focusLost.value)
        assertTrue("the filter survives a lost focus", viewModel.narrowing.value.filter.isActive)
        assertEquals(OutlineFilter(todoKeywords = setOf("DONE")), session.current("todo.org").filter)
        assertEquals(null, session.current("todo.org").focusRange)
    }

    @Test
    fun `widen drops only the focus and keeps the filter`() = runTest {
        val session = NarrowingSession()
        val viewModel = viewModel(
            FakeOutlineRepository(loaded(document)),
            session = session,
        )
        viewModel.load()
        advanceUntilIdle()

        val parent = document.roots[0]
        viewModel.setFilter(OutlineFilter(tags = setOf("home")))
        viewModel.focusTo(parent)

        viewModel.toggleFocus(parent)

        assertEquals(null, viewModel.narrowing.value.focus)
        assertEquals(OutlineFilter(tags = setOf("home")), viewModel.narrowing.value.filter)
        assertTrue(viewModel.narrowing.value.isActive)
        assertEquals(null, session.current("todo.org").focusRange)
    }

    @Test
    fun `narrowing survives ViewModel recreation`() = runTest {
        val session = NarrowingSession()
        val first = viewModel(
            FakeOutlineRepository(loaded(document)),
            session = session,
        )
        first.load()
        advanceUntilIdle()
        first.focusTo(document.roots[0])
        first.setFilter(OutlineFilter(text = "task"))

        val second = viewModel(
            FakeOutlineRepository(loaded(document)),
            session = session,
        )

        assertEquals(0, second.narrowing.value.focus?.startLine)
        assertEquals("task", second.narrowing.value.filter.text)

        second.load()
        advanceUntilIdle()
        assertEquals(0, second.narrowing.value.focus?.startLine)
        assertEquals("task", second.narrowing.value.filter.text)
    }

    @Test
    fun `narrowing is isolated per path`() = runTest {
        val session = NarrowingSession()
        val fileA = viewModel(
            FakeOutlineRepository(loaded(document)),
            path = "a.org",
            session = session,
        )
        val fileB = viewModel(
            FakeOutlineRepository(loaded(document)),
            path = "b.org",
            session = session,
        )
        fileA.load()
        fileB.load()
        advanceUntilIdle()

        fileA.setFilter(OutlineFilter(todoKeywords = setOf("DONE")))
        fileA.focusTo(document.roots[0])

        assertTrue(fileA.narrowing.value.isActive)
        assertFalse(fileB.narrowing.value.isActive)
        assertEquals(null, session.current("b.org").focus)
        assertFalse(session.current("b.org").filter.isActive)
    }

    @Test
    fun `clearNarrowing drops the session state of the file`() = runTest {
        val session = NarrowingSession()
        val viewModel = viewModel(
            FakeOutlineRepository(loaded(document)),
            session = session,
        )
        viewModel.load()
        advanceUntilIdle()
        viewModel.focusTo(document.roots[0])
        viewModel.setFilter(OutlineFilter(text = "task"))

        viewModel.clearNarrowing()

        assertEquals(OutlineNarrowing(), viewModel.narrowing.value)
        assertEquals(FileNarrowing(), session.current("todo.org"))
        assertTrue(session.states.value.isEmpty())
    }

    @Test
    fun `cancelNarrowing drops the narrowing and reports that something was cancelled`() = runTest {
        val session = NarrowingSession()
        val viewModel = viewModel(
            FakeOutlineRepository(loaded(document)),
            session = session,
        )
        viewModel.load()
        advanceUntilIdle()
        viewModel.focusTo(document.roots[0])
        viewModel.setFilter(OutlineFilter(text = "task"))
        assertTrue(viewModel.narrowing.value.isActive)

        assertTrue(viewModel.cancelNarrowing())

        assertEquals(OutlineNarrowing(), viewModel.narrowing.value)
        assertEquals(FileNarrowing(), session.current("todo.org"))
        assertTrue(session.states.value.isEmpty())
    }

    @Test
    fun `cancelNarrowing reports nothing to cancel when the file is not narrowed`() = runTest {
        val session = NarrowingSession()
        val viewModel = viewModel(
            FakeOutlineRepository(loaded(document)),
            session = session,
        )
        viewModel.load()
        advanceUntilIdle()

        assertFalse(viewModel.cancelNarrowing())

        assertFalse(viewModel.narrowing.value.isActive)
        assertTrue(session.states.value.isEmpty())
    }

    @Test
    fun `cancelNarrowing drops the focus of another file only`() = runTest {
        val session = NarrowingSession()
        val fileA = viewModel(
            FakeOutlineRepository(loaded(document)),
            path = "a.org",
            session = session,
        )
        val fileB = viewModel(
            FakeOutlineRepository(loaded(document)),
            path = "b.org",
            session = session,
        )
        fileA.load()
        fileB.load()
        advanceUntilIdle()
        fileA.focusTo(document.roots[0])
        fileB.focusTo(document.roots[0])

        assertTrue(fileA.cancelNarrowing())

        assertFalse(fileA.narrowing.value.isActive)
        assertTrue(fileB.narrowing.value.isActive)
        assertEquals(0, session.current("b.org").focus?.startLine)
    }

    @Test
    fun `cancelled narrowing is not restored by a reload`() = runTest {
        val repository = FakeOutlineRepository(loaded(document))
        val viewModel = viewModel(
            repository,
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            initialStartLine = 2,
        )
        viewModel.load()
        advanceUntilIdle()
        assertTrue(viewModel.narrowing.value.isActive)

        assertTrue(viewModel.cancelNarrowing())
        viewModel.load()
        advanceUntilIdle()

        assertFalse("the auto-focus must not come back", viewModel.narrowing.value.isActive)
    }

    @Test
    fun `initialStartLine focuses the headline on load`() = runTest {
        val viewModel = viewModel(
            FakeOutlineRepository(loaded(document)),
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            initialStartLine = 2,
        )
        viewModel.load()
        advanceUntilIdle()

        assertEquals(OutlineFocus(title = "Child", level = 2, startLine = 2), viewModel.narrowing.value.focus)
        val visible = viewModel.narrowing.value.narrow(document.roots)
        assertEquals(listOf("Child"), visible.map { headline -> headline.title })
    }

    @Test
    fun `initialStartLine that is not a headline does not focus`() = runTest {
        val viewModel = viewModel(
            FakeOutlineRepository(loaded(document)),
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            initialStartLine = 1,
        )
        viewModel.load()
        advanceUntilIdle()

        assertEquals(null, viewModel.narrowing.value.focus)
        assertFalse(viewModel.narrowing.value.isActive)
    }

    @Test
    fun `initialFocus false does not narrow and keeps the stored focus`() = runTest {
        val session = NarrowingSession()
        // Файл уже сужен на другом заголовке в этой сессии.
        session.setFocus(
            "todo.org",
            OutlineFocus(title = "Other", level = 1, startLine = 3),
            3..3,
        )
        val viewModel = viewModel(
            FakeOutlineRepository(loaded(document)),
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            initialStartLine = 2,
            initialFocus = false,
            session = session,
        )

        viewModel.load()
        advanceUntilIdle()

        // S-032 FR-B4: «Открыть» не перезаписывает сохранённый фокус.
        assertEquals(
            OutlineFocus(title = "Other", level = 1, startLine = 3),
            viewModel.narrowing.value.focus,
        )
        assertEquals(OutlineFocus(title = "Other", level = 1, startLine = 3), session.current("todo.org").focus)
    }

    @Test
    fun `initialFocus false without a stored focus opens the whole file`() = runTest {
        val viewModel = viewModel(
            FakeOutlineRepository(loaded(document)),
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            initialStartLine = 2,
            initialFocus = false,
        )

        viewModel.load()
        advanceUntilIdle()

        assertEquals(null, viewModel.narrowing.value.focus)
        assertFalse(viewModel.narrowing.value.isActive)
        assertEquals(document.roots, viewModel.narrowing.value.narrow(document.roots))
    }

    @Test
    fun `initialFocus true overwrites the stored focus anchor`() = runTest {
        val session = NarrowingSession()
        session.setFocus(
            "todo.org",
            OutlineFocus(title = "Other", level = 1, startLine = 3),
            3..3,
        )
        val viewModel = viewModel(
            FakeOutlineRepository(loaded(document)),
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            initialStartLine = 2,
            session = session,
        )

        viewModel.load()
        advanceUntilIdle()

        // S-032 FR-B3: стартовый якорь приоритетнее сохранённого.
        assertEquals(
            OutlineFocus(title = "Child", level = 2, startLine = 2),
            viewModel.narrowing.value.focus,
        )
        assertEquals(2..2, session.current("todo.org").focusRange)
        assertFalse(viewModel.focusLost.value)
    }

    @Test
    fun `initialFocus true keeps the filter when overwriting the stored anchor`() = runTest {
        val session = NarrowingSession()
        session.setFilter("todo.org", OutlineFilter(todoKeywords = setOf("DONE")))
        session.setFocus(
            "todo.org",
            OutlineFocus(title = "Other", level = 1, startLine = 3),
            3..3,
        )
        val viewModel = viewModel(
            FakeOutlineRepository(loaded(document)),
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            initialStartLine = 2,
            session = session,
        )

        viewModel.load()
        advanceUntilIdle()

        assertEquals(OutlineFilter(todoKeywords = setOf("DONE")), viewModel.narrowing.value.filter)
        assertEquals(2, viewModel.narrowing.value.focus?.startLine)
    }

    @Test
    fun `initial anchor is applied only once so a reload does not override the user`() = runTest {
        val repository = FakeOutlineRepository(loaded(document))
        val session = NarrowingSession()
        val viewModel = viewModel(
            repository,
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            initialStartLine = 2,
            session = session,
        )
        viewModel.load()
        advanceUntilIdle()
        assertEquals(2, viewModel.narrowing.value.focus?.startLine)

        // Пользователь снял фокус (долгий тап по тому же заголовку / «Назад»).
        viewModel.toggleFocus(document.roots[0].children.single())
        assertFalse(viewModel.narrowing.value.isActive)

        viewModel.load()
        advanceUntilIdle()

        assertFalse("the auto-focus must not come back", viewModel.narrowing.value.isActive)
        assertEquals(null, session.current("todo.org").focus)
    }

    @Test
    fun `focusToStartLine ignores unknown lines`() = runTest {
        val viewModel = viewModel(FakeOutlineRepository(loaded(document)))
        viewModel.load()
        advanceUntilIdle()

        viewModel.focusToStartLine(3)
        assertEquals(OutlineFocus(title = "Other", level = 1, startLine = 3), viewModel.narrowing.value.focus)

        viewModel.clearNarrowing()
        viewModel.focusToStartLine(1)
        assertEquals(null, viewModel.narrowing.value.focus)

        viewModel.focusToStartLine(null)
        assertEquals(null, viewModel.narrowing.value.focus)
    }

    @Test
    fun `resolves file links against the current file`() = runTest {
        val viewModel = viewModel(FakeOutlineRepository())
        viewModel.load()
        advanceUntilIdle()

        val link = OrgLinkParser.parse("[[file:notes/other.org::12]]").single()

        assertEquals(
            ResolvedLink.File("notes/other.org", line = 11),
            viewModel.resolveLink(link),
        )
    }

    @Test
    fun `resolves internal links to a headline line`() = runTest {
        val viewModel = viewModel(
            FakeOutlineRepository(result = loaded(document)),
        )
        viewModel.load()
        advanceUntilIdle()

        val internal = OrgLinkParser.parse("[[*Task]]").single()
        assertEquals(ResolvedLink.Internal("Task"), viewModel.resolveLink(internal))
        assertEquals(0, viewModel.headlineLine("Task"))
        assertEquals(0, viewModel.headlineLine("task"))
        assertEquals(null, viewModel.headlineLine("Missing"))
    }

    @Test
    fun `external links stay external`() = runTest {
        val viewModel = viewModel(FakeOutlineRepository())
        viewModel.load()
        advanceUntilIdle()

        val link = OrgLinkParser.parse("[[https://example.com][site]]").single()

        assertEquals(
            ResolvedLink.External("https://example.com"),
            viewModel.resolveLink(link),
        )
    }

    @Test
    fun `clock totals are loaded with the document`() = runTest {
        val clock = FakeClockRepository().apply {
            totals = mapOf(0 to Duration.ofMinutes(90))
        }
        val viewModel = viewModel(
            FakeOutlineRepository(result = loaded(document)),
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            clock = clock,
        )

        viewModel.load()
        advanceUntilIdle()

        assertEquals(mapOf(0 to Duration.ofMinutes(90)), viewModel.clockTotals.value)
    }

    @Test
    fun `clock in success reloads the document and totals`() = runTest {
        val clock = FakeClockRepository(clockIn = ClockOutcome.Saved)
        val repository = FakeOutlineRepository(result = loaded(document))
        val viewModel = viewModel(
            repository,
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            clock = clock,
        )
        viewModel.load()
        advanceUntilIdle()

        viewModel.clockIn(document.roots[0])
        advanceUntilIdle()

        assertEquals("todo.org" to 0, clock.lastClockIn)
        assertTrue(repository.calls >= 2)
        assertEquals(null, viewModel.clockFailure.value)
    }

    @Test
    fun `clock in refusal is surfaced`() = runTest {
        val clock = FakeClockRepository(
            clockIn = ClockOutcome.Failed(ClockFailure.ALREADY_CLOCKED),
        )
        val viewModel = viewModel(
            FakeOutlineRepository(result = loaded(document)),
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            clock = clock,
        )
        viewModel.load()
        advanceUntilIdle()

        viewModel.clockIn(document.roots[0])
        advanceUntilIdle()

        assertEquals(ClockFailure.ALREADY_CLOCKED, viewModel.clockFailure.value)
    }

    @Test
    fun `clock out success reloads`() = runTest {
        val clock = FakeClockRepository(clockOut = ClockOutcome.Saved)
        val repository = FakeOutlineRepository(result = loaded(document))
        val viewModel = viewModel(
            repository,
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            clock = clock,
        )
        viewModel.load()
        advanceUntilIdle()

        viewModel.clockOut()
        advanceUntilIdle()

        assertEquals("todo.org", clock.lastClockOut)
        assertTrue(repository.calls >= 2)
    }

    // ---- S-037 (T-204): TODO/DONE cycle ------------------------------------

    @Test
    fun `todo cycle success reloads the document and clears the failure`() = runTest {
        val todo = FakeTodoCycleRepository(
            outcome = TodoCycleOutcome.Saved(from = "TODO", to = "NEXT"),
        )
        val repository = FakeOutlineRepository(result = loaded(document))
        val viewModel = viewModel(
            repository,
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            todo = todo,
        )
        viewModel.load()
        advanceUntilIdle()

        viewModel.cycleTodoKeyword(document.roots[0])
        advanceUntilIdle()

        assertEquals("todo.org" to 0, todo.lastCycle)
        assertTrue("the outline reloads after the save", repository.calls >= 2)
        assertEquals(null, viewModel.todoFailure.value)
    }

    @Test
    fun `todo cycle failure is surfaced in the banner state`() = runTest {
        val todo = FakeTodoCycleRepository(
            outcome = TodoCycleOutcome.Failed(TodoFailure.MIRROR_STALE),
        )
        val repository = FakeOutlineRepository(result = loaded(document))
        val viewModel = viewModel(
            repository,
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            todo = todo,
        )
        viewModel.load()
        advanceUntilIdle()
        val loadsBefore = repository.calls

        viewModel.cycleTodoKeyword(document.roots[0])
        advanceUntilIdle()

        assertEquals(TodoFailure.MIRROR_STALE, viewModel.todoFailure.value)
        assertEquals("the file is not reloaded on failure", loadsBefore, repository.calls)
    }

    @Test
    fun `todo cycle exception becomes a save error`() = runTest {
        val todo = FakeTodoCycleRepository(error = IllegalStateException("boom"))
        val viewModel = viewModel(
            FakeOutlineRepository(result = loaded(document)),
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            todo = todo,
        )
        viewModel.load()
        advanceUntilIdle()

        viewModel.cycleTodoKeyword(document.roots[0])
        advanceUntilIdle()

        assertEquals(TodoFailure.SAVE_ERROR, viewModel.todoFailure.value)
    }

    @Test
    fun `a successful todo cycle clears the previous failure`() = runTest {
        val todo = FakeTodoCycleRepository(
            outcome = TodoCycleOutcome.Failed(TodoFailure.CONFLICT),
        )
        val viewModel = viewModel(
            FakeOutlineRepository(result = loaded(document)),
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            todo = todo,
        )
        viewModel.load()
        advanceUntilIdle()
        viewModel.cycleTodoKeyword(document.roots[0])
        advanceUntilIdle()
        assertEquals(TodoFailure.CONFLICT, viewModel.todoFailure.value)

        todo.outcome = TodoCycleOutcome.Saved(from = "TODO", to = "NEXT")
        viewModel.cycleTodoKeyword(document.roots[0])
        advanceUntilIdle()

        assertEquals(null, viewModel.todoFailure.value)
    }

    // ---- S-038 (T-210): org-schedule / org-deadline ------------------------

    @Test
    fun `planning success reloads the document and clears the failure`() = runTest {
        val date = LocalDate.of(2026, 11, 20)
        val planning = FakePlanningRepository(outcome = PlanningOutcome.Saved(date))
        val repository = FakeOutlineRepository(result = loaded(document))
        val viewModel = viewModel(
            repository,
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            planning = planning,
        )
        viewModel.load()
        advanceUntilIdle()

        viewModel.setPlanning(document.roots[0], PlanningDate.Type.SCHEDULED, date)
        advanceUntilIdle()

        assertEquals("todo.org", planning.lastCall?.first)
        assertEquals(PlanningDate.Type.SCHEDULED, planning.lastCall?.second)
        assertEquals(date, planning.lastCall?.third)
        assertTrue("the outline reloads after the save", repository.calls >= 2)
        assertEquals(null, viewModel.planningFailure.value)
    }

    @Test
    fun `planning failure is surfaced in the banner state`() = runTest {
        val planning = FakePlanningRepository(
            outcome = PlanningOutcome.Failed(PlanningFailure.MIRROR_STALE),
        )
        val repository = FakeOutlineRepository(result = loaded(document))
        val viewModel = viewModel(
            repository,
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            planning = planning,
        )
        viewModel.load()
        advanceUntilIdle()
        val loadsBefore = repository.calls

        viewModel.setPlanning(document.roots[0], PlanningDate.Type.DEADLINE, LocalDate.now())
        advanceUntilIdle()

        assertEquals(PlanningFailure.MIRROR_STALE, viewModel.planningFailure.value)
        assertEquals("the file is not reloaded on failure", loadsBefore, repository.calls)
    }

    @Test
    fun `planning exception becomes a save error`() = runTest {
        val planning = FakePlanningRepository(error = IllegalStateException("boom"))
        val viewModel = viewModel(
            FakeOutlineRepository(result = loaded(document)),
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            planning = planning,
        )
        viewModel.load()
        advanceUntilIdle()

        viewModel.setPlanning(document.roots[0], PlanningDate.Type.SCHEDULED, LocalDate.now())
        advanceUntilIdle()

        assertEquals(PlanningFailure.SAVE_ERROR, viewModel.planningFailure.value)
    }

    @Test
    fun `a null planning date removes the entry`() = runTest {
        val planning = FakePlanningRepository(outcome = PlanningOutcome.Saved(null))
        val viewModel = viewModel(
            FakeOutlineRepository(result = loaded(document)),
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            planning = planning,
        )
        viewModel.load()
        advanceUntilIdle()

        viewModel.setPlanning(document.roots[0], PlanningDate.Type.DEADLINE, null)
        advanceUntilIdle()

        assertEquals(null, planning.lastCall?.third)
        assertEquals(null, viewModel.planningFailure.value)
    }

    // ------------------------------------------------------------------
    // org-id-get-create (S-009 §18 FR-ID7, T-236)
    // ------------------------------------------------------------------

    @Test
    fun `createId saves a UUID ID row and reloads the document`() = runTest {
        val properties = FakePropertiesRepository()
        val repository = FakeOutlineRepository(result = loaded(document))
        val viewModel = viewModel(
            repository,
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            properties = properties,
        )
        viewModel.load()
        advanceUntilIdle()

        viewModel.createId(document.roots[0])
        advanceUntilIdle()

        assertEquals("todo.org" to 0, properties.lastLoad)
        val save = properties.lastSave
        assertEquals("todo.org", save?.path)
        assertEquals(0, save?.startLine)
        val idRow = save?.properties?.single { row -> row.key == "ID" }
        assertTrue(
            "the value is a UUID",
            idRow != null && UUID_PATTERN.matches(idRow.value),
        )
        assertTrue("the outline reloads after the save", repository.calls >= 2)
        assertEquals(null, viewModel.idCreateNotice.value)
    }

    @Test
    fun `createId journals created without the UUID`() = runTest {
        val log = EventLog()
        AppLog.install(log)
        try {
            val viewModel = viewModel(
                FakeOutlineRepository(result = loaded(document)),
                ioDispatcher = UnconfinedTestDispatcher(testScheduler),
                properties = FakePropertiesRepository(),
            )
            viewModel.load()
            advanceUntilIdle()

            viewModel.createId(document.roots[0])
            advanceUntilIdle()

            val record = log.recentRecords().single { it.name == "ui.id.create" }
            assertEquals(mapOf("outcome" to "created"), record.attributes)
        } finally {
            AppLog.reset()
        }
    }

    @Test
    fun `createId with an existing exact ID keeps the file untouched`() = runTest {
        val properties = FakePropertiesRepository(
            loadResult = PropertiesLoad.Loaded(
                title = "Task",
                properties = listOf(PropertyRow("ID", "existing-value")),
                raw = ByteArray(0),
            ),
        )
        val repository = FakeOutlineRepository(result = loaded(document))
        val viewModel = viewModel(
            repository,
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            properties = properties,
        )
        viewModel.load()
        advanceUntilIdle()
        val loadsBefore = repository.calls

        viewModel.createId(document.roots[0])
        advanceUntilIdle()

        assertEquals(IdCreateNotice.Exists, viewModel.idCreateNotice.value)
        assertEquals("the existing ID is never overwritten", 0, properties.saves)
        assertEquals("no reload on exists", loadsBefore, repository.calls)
    }

    @Test
    fun `createId journals exists without the UUID`() = runTest {
        val log = EventLog()
        AppLog.install(log)
        try {
            val viewModel = viewModel(
                FakeOutlineRepository(result = loaded(document)),
                ioDispatcher = UnconfinedTestDispatcher(testScheduler),
                properties = FakePropertiesRepository(
                    loadResult = PropertiesLoad.Loaded(
                        title = "Task",
                        properties = listOf(PropertyRow("ID", "existing-value")),
                        raw = ByteArray(0),
                    ),
                ),
            )
            viewModel.load()
            advanceUntilIdle()

            viewModel.createId(document.roots[0])
            advanceUntilIdle()

            val record = log.recentRecords().single { it.name == "ui.id.create" }
            assertEquals(mapOf("outcome" to "exists"), record.attributes)
        } finally {
            AppLog.reset()
        }
    }

    @Test
    fun `createId treats a lower-case id key as existing — ignoreCase`() = runTest {
        // Уточнение владельца 2026-11-23 (FR-ID1/ID7 ред.): ключ ID без учёта
        // регистра, как org-entry-get в Emacs — `:id:` считается существующим.
        val properties = FakePropertiesRepository(
            loadResult = PropertiesLoad.Loaded(
                title = "Task",
                properties = listOf(PropertyRow("id", "lower-case")),
                raw = ByteArray(0),
            ),
        )
        val viewModel = viewModel(
            FakeOutlineRepository(result = loaded(document)),
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            properties = properties,
        )
        viewModel.load()
        advanceUntilIdle()

        viewModel.createId(document.roots[0])
        advanceUntilIdle()

        assertEquals(IdCreateNotice.Exists, viewModel.idCreateNotice.value)
        assertEquals("the existing ID is never overwritten", 0, properties.saves)
    }

    @Test
    fun `createId save failure is surfaced without a reload`() = runTest {
        val properties = FakePropertiesRepository(
            saveResult = PropertiesSave.Failed(PropertiesFailure.CONFLICT),
        )
        val repository = FakeOutlineRepository(result = loaded(document))
        val viewModel = viewModel(
            repository,
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            properties = properties,
        )
        viewModel.load()
        advanceUntilIdle()
        val loadsBefore = repository.calls

        viewModel.createId(document.roots[0])
        advanceUntilIdle()

        assertEquals(
            IdCreateNotice.Failed(PropertiesFailure.CONFLICT),
            viewModel.idCreateNotice.value,
        )
        assertEquals("the file is not reloaded on failure", loadsBefore, repository.calls)
    }

    @Test
    fun `createId load failure is surfaced without a save`() = runTest {
        val properties = FakePropertiesRepository(
            loadResult = PropertiesLoad.Failed(PropertiesFailure.NOT_FOUND),
        )
        val viewModel = viewModel(
            FakeOutlineRepository(result = loaded(document)),
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            properties = properties,
        )
        viewModel.load()
        advanceUntilIdle()

        viewModel.createId(document.roots[0])
        advanceUntilIdle()

        assertEquals(
            IdCreateNotice.Failed(PropertiesFailure.NOT_FOUND),
            viewModel.idCreateNotice.value,
        )
        assertEquals(0, properties.saves)
    }

    @Test
    fun `createId exception becomes a save error`() = runTest {
        val properties = FakePropertiesRepository(error = IllegalStateException("boom"))
        val viewModel = viewModel(
            FakeOutlineRepository(result = loaded(document)),
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            properties = properties,
        )
        viewModel.load()
        advanceUntilIdle()

        viewModel.createId(document.roots[0])
        advanceUntilIdle()

        assertEquals(
            IdCreateNotice.Failed(PropertiesFailure.SAVE_ERROR),
            viewModel.idCreateNotice.value,
        )
    }

    @Test
    fun `createId without a repository is a no-op`() = runTest {
        val repository = FakeOutlineRepository(result = loaded(document))
        val viewModel = viewModel(
            repository,
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
        )
        viewModel.load()
        advanceUntilIdle()
        val loadsBefore = repository.calls

        viewModel.createId(document.roots[0])
        advanceUntilIdle()

        assertEquals(null, viewModel.idCreateNotice.value)
        assertEquals(loadsBefore, repository.calls)
    }

    @Test
    fun `a successful createId clears the previous notice`() = runTest {
        val properties = FakePropertiesRepository(
            saveResult = PropertiesSave.Failed(PropertiesFailure.CONFLICT),
        )
        val viewModel = viewModel(
            FakeOutlineRepository(result = loaded(document)),
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            properties = properties,
        )
        viewModel.load()
        advanceUntilIdle()

        viewModel.createId(document.roots[0])
        advanceUntilIdle()
        assertEquals(
            IdCreateNotice.Failed(PropertiesFailure.CONFLICT),
            viewModel.idCreateNotice.value,
        )

        properties.saveResult = PropertiesSave.Saved
        viewModel.createId(document.roots[0])
        advanceUntilIdle()
        assertEquals(null, viewModel.idCreateNotice.value)
    }

    @Test
    fun `engine query maps results and keeps the native document`() = runTest {        val engine = FakeEmacsEngine()
        engine.enqueueSuccess(
            OutlineQueryResult(
                items = listOf(OutlineItem(startLine = 3, level = 2, title = "Child")),
                truncated = true,
            ),
        )
        val viewModel = viewModel(FakeOutlineRepository(), engine = engine)
        viewModel.load()
        advanceUntilIdle()

        viewModel.runEngineQuery("LEVEL=2")
        advanceUntilIdle()

        val state = viewModel.queryState.value
        assertTrue("expected results, got $state", state is OutlineQueryState.Results)
        state as OutlineQueryState.Results
        assertEquals("LEVEL=2", state.query)
        assertEquals(listOf("Child"), state.items.map { it.title })
        assertTrue(state.truncated)
        // The outline itself is untouched by an engine answer.
        assertTrue(viewModel.state.value is OutlineState.Loaded)
    }

    @Test
    fun `engine query without an engine reports it as unavailable`() = runTest {
        val viewModel = viewModel(FakeOutlineRepository())
        viewModel.load()
        advanceUntilIdle()

        viewModel.runEngineQuery("+work")

        assertEquals(OutlineQueryState.Unavailable, viewModel.queryState.value)
    }

    @Test
    fun `engine query failure is reported and clearing resets it`() = runTest {
        val engine = FakeEmacsEngine()
        engine.enqueueError(
            com.example.andromacs.core.emacs.RpcError.of(
                com.example.andromacs.core.emacs.EmacsErrorCode.INVALID_PARAMS,
                "bad query",
            ),
        )
        val viewModel = viewModel(FakeOutlineRepository(), engine = engine)
        viewModel.load()
        advanceUntilIdle()

        viewModel.runEngineQuery("LEVEL=x")
        advanceUntilIdle()
        assertTrue(viewModel.queryState.value is OutlineQueryState.Failed)

        viewModel.clearEngineQuery()
        assertEquals(OutlineQueryState.Idle, viewModel.queryState.value)
    }

    // ---- S-036 (T-198): rows of the loaded outline -------------------------

    @Test
    fun `rows are empty while loading and on error`() = runTest {
        val viewModel = viewModel(
            FakeOutlineRepository(loaded(document)),
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
        )
        observeRows(viewModel)
        assertTrue("no rows before the load", viewModel.rows.value.isEmpty())

        val failing = viewModel(
            FakeOutlineRepository(OutlineLoadResult.Failure(OutlineErrorReason.NOT_IN_MIRROR)),
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
        )
        observeRows(failing)
        failing.load()
        advanceUntilIdle()

        assertTrue(failing.rows.value.isEmpty())
    }

    @Test
    fun `rows flatten the narrowed tree of the loaded document`() = runTest {
        val viewModel = viewModel(
            FakeOutlineRepository(loaded(document)),
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
        )
        observeRows(viewModel)
        viewModel.load()
        advanceUntilIdle()

        assertEquals(listOf(0, 2, 3), viewModel.rows.value.map { entry -> entry.headline.startLine })
        assertEquals(listOf(true, false, false), viewModel.rows.value.map { entry -> entry.hasChildren })

        viewModel.focusTo(document.roots[0].children.single())
        advanceUntilIdle()

        assertEquals(listOf(2), viewModel.rows.value.map { entry -> entry.headline.startLine })
    }

    // ---- T-244 (M54 dogfood-3): atomic open, one emission, one scroll -------

    @Test
    fun `open with initialFocus emits the final rows exactly once`() = runTest {
        val viewModel = viewModel(
            FakeOutlineRepository(loaded(startupDocument, startupRaw)),
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            initialStartLine = 3,
        )
        val emissions = mutableListOf<List<OutlineEntry>>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.rows.collect { emissions.add(it) }
        }

        viewModel.load()
        advanceUntilIdle()

        // AC-2: exactly ONE non-empty rows emission, and it is already the
        // final frame (narrowed to the target + STARTUP folding) — no
        // intermediate «whole tree expanded» / «narrowed but expanded» rows.
        val nonEmpty = emissions.filter { it.isNotEmpty() }
        assertEquals(1, nonEmpty.size)
        assertEquals(listOf(3), nonEmpty.single().map { entry -> entry.headline.startLine })
    }

    @Test
    fun `Loaded is published only after narrowing and folding are ready`() = runTest {
        val viewModel = viewModel(
            FakeOutlineRepository(loaded(startupDocument, startupRaw)),
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            initialStartLine = 3,
        )
        var focusAtLoaded = -1
        var collapsedAtLoaded = -1
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.state.collect { state ->
                if (state is OutlineState.Loaded && collapsedAtLoaded < 0) {
                    focusAtLoaded = viewModel.narrowing.value.focus?.startLine ?: -1
                    collapsedAtLoaded = viewModel.folding.value.collapsed.size
                }
            }
        }

        viewModel.load()
        advanceUntilIdle()

        // AC-1: at the instant Loaded is published the focus anchor and the
        // STARTUP folding are already in place (atomic publication).
        assertEquals(3, focusAtLoaded)
        assertTrue("STARTUP folding ready before Loaded", collapsedAtLoaded > 0)
    }

    @Test
    fun `each narrowing action emits the projection once`() = runTest {
        val viewModel = viewModel(
            FakeOutlineRepository(loaded(document)),
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
        )
        viewModel.load()
        advanceUntilIdle()

        val emissions = mutableListOf<OutlineNarrowing>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.narrowing.collect { emissions.add(it) }
        }
        advanceUntilIdle()
        emissions.clear() // drop the replayed current value

        viewModel.focusTo(document.roots[0])
        advanceUntilIdle()
        assertEquals("focus = one emission (no direct+collector duplicate)", 1, emissions.size)

        emissions.clear()
        viewModel.clearNarrowing()
        advanceUntilIdle()
        assertEquals("widen = one emission", 1, emissions.size)
    }

    @Test
    fun `an idle retained ViewModel does not recompute rows on a session change`() = runTest {
        val session = NarrowingSession()
        val repository = FakeOutlineRepository(loaded(document))
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        // Two ViewModels of the same file (production: distinct refreshKey /
        // startLine keys, both activity-scoped and retained).
        val active = viewModel(repository, ioDispatcher = dispatcher, session = session)
        val idle = viewModel(repository, ioDispatcher = dispatcher, session = session)
        observeRows(active) // only the active screen observes rows
        active.load()
        idle.load()
        advanceUntilIdle()

        val log = EventLog()
        AppLog.install(log)
        try {
            // The narrowing change fans out to both projections, but only the
            // OBSERVED ViewModel flattens — the idle one must not measure
            // (this was the 9–10 perf.outline.narrow/flatten pairs per open).
            active.focusTo(document.roots[0])
            advanceUntilIdle()
            val narrowCount = log.recentRecords().count { it.name == "perf.outline.narrow" }
            assertEquals(1, narrowCount)
        } finally {
            AppLog.reset()
        }
    }

    // ---- S-040 (T-231): #+STARTUP initial folding (TC-3) -------------------

    @Test
    fun `startup overview collapses the tree on load`() = runTest {
        val viewModel = viewModel(
            FakeOutlineRepository(loaded(startupDocument, startupRaw)),
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
        )
        observeRows(viewModel)
        viewModel.load()
        advanceUntilIdle()

        // Every parent is collapsed: only the top-level headlines stay.
        assertEquals(3, viewModel.folding.value.collapsed.size)
        assertEquals(listOf(1, 5), viewModel.rows.value.map { entry -> entry.headline.startLine })
    }

    @Test
    fun `file without a startup directive opens expanded`() = runTest {
        val viewModel = viewModel(
            FakeOutlineRepository(loaded(document)),
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
        )
        observeRows(viewModel)
        viewModel.load()
        advanceUntilIdle()

        assertTrue(viewModel.folding.value.collapsed.isEmpty())
        assertEquals(listOf(0, 2, 3), viewModel.rows.value.map { entry -> entry.headline.startLine })
    }

    @Test
    fun `reload replays the startup folding`() = runTest {
        val repository = FakeOutlineRepository(loaded(startupDocument, startupRaw))
        val viewModel = viewModel(repository, ioDispatcher = UnconfinedTestDispatcher(testScheduler))
        viewModel.load()
        advanceUntilIdle()
        assertEquals(3, viewModel.folding.value.collapsed.size)

        // Manual expansion lives until the next load (FR-5, OQ-006).
        viewModel.expandAll()
        assertTrue(viewModel.folding.value.collapsed.isEmpty())

        viewModel.load()
        advanceUntilIdle()

        assertEquals(2, repository.calls)
        assertEquals(3, viewModel.folding.value.collapsed.size)
    }

    @Test
    fun `initialStartLine of a deep child reveals strict ancestors only`() = runTest {
        val viewModel = viewModel(
            FakeOutlineRepository(loaded(startupDocument, startupRaw)),
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            initialStartLine = 3,
        )
        observeRows(viewModel)
        viewModel.load()
        advanceUntilIdle()

        val project = startupDocument.roots[0]
        val section = project.children[0]
        val target = section.children[0]
        // The focus target is the deep child; its ancestors are revealed,
        // the target itself stays collapsed per the directive (FR-3).
        assertEquals(3, viewModel.narrowing.value.focus?.startLine)
        assertFalse(viewModel.folding.value.isCollapsed(project))
        assertFalse(viewModel.folding.value.isCollapsed(section))
        assertTrue(viewModel.folding.value.isCollapsed(target))
        // Narrowed to the target: its own child stays hidden.
        assertEquals(listOf(3), viewModel.rows.value.map { entry -> entry.headline.startLine })
    }

    @Test
    fun `initialFocus false reveals the scroll target ancestors`() = runTest {
        val viewModel = viewModel(
            FakeOutlineRepository(loaded(startupDocument, startupRaw)),
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            initialStartLine = 3,
            initialFocus = false,
        )
        observeRows(viewModel)
        viewModel.load()
        advanceUntilIdle()

        // «Открыть» does not narrow (S-032 FR-B2), but the scroll target must
        // be visible: strict ancestors expanded, the target itself collapsed.
        assertFalse(viewModel.narrowing.value.isActive)
        val project = startupDocument.roots[0]
        val section = project.children[0]
        val target = section.children[0]
        assertFalse(viewModel.folding.value.isCollapsed(project))
        assertFalse(viewModel.folding.value.isCollapsed(section))
        assertTrue(viewModel.folding.value.isCollapsed(target))
        assertEquals(listOf(1, 2, 3, 5), viewModel.rows.value.map { entry -> entry.headline.startLine })
    }

    @Test
    fun `initialStartLine off a headline applies the directive without reveal`() = runTest {
        val viewModel = viewModel(
            FakeOutlineRepository(loaded(startupDocument, startupRaw)),
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            initialStartLine = 0,
        )
        observeRows(viewModel)
        viewModel.load()
        advanceUntilIdle()

        assertFalse(viewModel.narrowing.value.isActive)
        assertEquals(3, viewModel.folding.value.collapsed.size)
        assertEquals(listOf(1, 5), viewModel.rows.value.map { entry -> entry.headline.startLine })
    }

    @Test
    fun `active filter at load opens the tree expanded`() = runTest {
        val session = NarrowingSession()
        session.setFilter("todo.org", OutlineFilter(text = "Глубокая"))
        val viewModel = viewModel(
            FakeOutlineRepository(loaded(startupDocument, startupRaw)),
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            session = session,
        )
        observeRows(viewModel)
        viewModel.load()
        advanceUntilIdle()

        // FR-3: the sparse filter wins over overview — matches stay visible.
        assertTrue(viewModel.folding.value.collapsed.isEmpty())
        assertEquals(listOf(1, 2, 3), viewModel.rows.value.map { entry -> entry.headline.startLine })
    }

    @Test
    fun `setFilter with an active filter expands the collapsed tree`() = runTest {
        val viewModel = viewModel(
            FakeOutlineRepository(loaded(startupDocument, startupRaw)),
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
        )
        viewModel.load()
        advanceUntilIdle()
        assertEquals(3, viewModel.folding.value.collapsed.size)

        viewModel.setFilter(OutlineFilter(text = "задача"))

        // FR-4: an active filter expands; clearing it does not replay STARTUP.
        assertTrue(viewModel.folding.value.collapsed.isEmpty())
        viewModel.setFilter(OutlineFilter())
        assertTrue(viewModel.folding.value.collapsed.isEmpty())
    }

    @Test
    fun `startup show2levels opens two levels`() = runTest {
        val levelsRaw = startupRaw.replace("#+STARTUP: overview", "#+STARTUP: show2levels")
        val viewModel = viewModel(
            FakeOutlineRepository(loaded(startupDocument, levelsRaw)),
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
        )
        observeRows(viewModel)
        viewModel.load()
        advanceUntilIdle()

        // Parents of level >= 2 collapsed: levels 1–2 visible, level 3+ hidden.
        assertEquals(2, viewModel.folding.value.collapsed.size)
        assertEquals(listOf(1, 2, 5), viewModel.rows.value.map { entry -> entry.headline.startLine })
    }

    @Test
    fun `startup journal records visibility and collapsed count`() = runTest {
        val log = EventLog()
        AppLog.install(log)
        try {
            val repository = FakeOutlineRepository(loaded(startupDocument, startupRaw))
            val viewModel = viewModel(repository, ioDispatcher = UnconfinedTestDispatcher(testScheduler))
            viewModel.load()
            advanceUntilIdle()

            val overview = log.recentRecords().single { it.name == "ui.outline.startup" }
            assertEquals("overview", overview.attributes["visibility"])
            assertEquals("3", overview.attributes["collapsed"])

            repository.result = loaded(document)
            viewModel.load()
            advanceUntilIdle()

            val none = log.recentRecords().last { it.name == "ui.outline.startup" }
            assertEquals("none", none.attributes["visibility"])
            assertEquals("0", none.attributes["collapsed"])
        } finally {
            AppLog.reset()
        }
    }

    /**
     * T-244: `rows` is `WhileSubscribed` — a test that asserts on it must
     * observe it the way the screen does (a retained idle ViewModel does not
     * flatten). The collector lives in the test's background scope.
     */
    private fun TestScope.observeRows(viewModel: OutlineViewModel) {
        viewModel.rows.launchIn(backgroundScope)
    }

    private fun viewModel(
        repository: OutlineDocumentRepository,
        ioDispatcher: kotlinx.coroutines.CoroutineDispatcher = mainDispatcher,
        clock: ClockRepository? = null,
        todo: TodoCycleRepository? = null,
        planning: PlanningRepository? = null,
        properties: PropertiesRepository? = null,
        engine: EmacsEngine? = null,
        initialStartLine: Int? = null,
        initialFocus: Boolean = true,
        path: String = "todo.org",
        session: NarrowingSession = NarrowingSession(),
        fallbackTodoKeywords: com.example.andromacs.core.parser.TodoKeywordSet =
            com.example.andromacs.core.parser.TodoKeywordSet.DEFAULT,
        foldingStore: FoldingStateStore? = null,
    ): OutlineViewModel = OutlineViewModel(
        relativePath = path,
        repository = repository,
        narrowingSession = session,
        ioDispatcher = ioDispatcher,
        clockRepository = clock,
        todoCycleRepository = todo,
        planningRepository = planning,
        propertiesRepository = properties,
        engine = engine?.let { current -> { current } },
        initialStartLine = initialStartLine,
        initialFocus = initialFocus,
        fallbackTodoKeywords = fallbackTodoKeywords,
        foldingStore = foldingStore,
    )

    private class FakeTodoCycleRepository(
        var outcome: TodoCycleOutcome = TodoCycleOutcome.Saved(from = "TODO", to = "NEXT"),
        private val error: Exception? = null,
    ) : TodoCycleRepository {

        var lastCycle: Pair<String, Int>? = null

        override suspend fun cycle(relativePath: String, headlineStartLine: Int): TodoCycleOutcome {
            lastCycle = relativePath to headlineStartLine
            error?.let { throw it }
            return outcome
        }
    }

    private class FakePlanningRepository(
        var outcome: PlanningOutcome = PlanningOutcome.Saved(null),
        private val error: Exception? = null,
    ) : PlanningRepository {

        var lastCall: Triple<String, PlanningDate.Type, LocalDate?>? = null

        override suspend fun setPlanning(
            relativePath: String,
            headlineStartLine: Int,
            type: PlanningDate.Type,
            date: LocalDate?,
        ): PlanningOutcome {
            lastCall = Triple(relativePath, type, date)
            error?.let { throw it }
            return outcome
        }
    }

    /** T-236: fake PropertiesRepository (load/save) для createId. */
    private class FakePropertiesRepository(
        var loadResult: PropertiesLoad = PropertiesLoad.Loaded(
            title = "Task",
            properties = emptyList(),
            raw = ByteArray(0),
        ),
        var saveResult: PropertiesSave = PropertiesSave.Saved,
        private val error: Exception? = null,
    ) : PropertiesRepository {

        data class SaveCall(
            val path: String,
            val startLine: Int,
            val raw: ByteArray,
            val properties: List<PropertyRow>,
        )

        var lastLoad: Pair<String, Int>? = null
        var lastSave: SaveCall? = null
        var saves: Int = 0
            private set

        override suspend fun load(relativePath: String, startLine: Int): PropertiesLoad {
            lastLoad = relativePath to startLine
            error?.let { throw it }
            return loadResult
        }

        override suspend fun save(
            relativePath: String,
            startLine: Int,
            raw: ByteArray,
            properties: List<PropertyRow>,
        ): PropertiesSave {
            saves++
            lastSave = SaveCall(relativePath, startLine, raw, properties)
            error?.let { throw it }
            return saveResult
        }
    }

    private class FakeClockRepository(
        private val clockIn: ClockOutcome = ClockOutcome.Saved,
        private val clockOut: ClockOutcome = ClockOutcome.Saved,
        var totals: Map<Int, Duration> = emptyMap(),
    ) : ClockRepository {

        var lastClockIn: Pair<String, Int>? = null
        var lastClockOut: String? = null

        override suspend fun clockIn(relativePath: String, headlineStartLine: Int): ClockOutcome {
            lastClockIn = relativePath to headlineStartLine
            return clockIn
        }

        override suspend fun clockOut(relativePath: String): ClockOutcome {
            lastClockOut = relativePath
            return clockOut
        }

        override suspend fun totals(relativePath: String): Map<Int, Duration> = totals
    }

    /** TC-3 (S-046 FR-1): a persisted snapshot for the path wins over STARTUP. */
    @Test
    fun `load restores the persisted folding over STARTUP overview`() = runTest {
        Dispatchers.resetMain()
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val dir = java.io.File.createTempFile("folding", "dir").apply { delete(); mkdir() }
        val relativePath = "todo.org"
        val store = FoldingStateStore(
            file = java.io.File(dir, FoldingStateStore.FILE_NAME),
            livePaths = { setOf(relativePath) },
            scope = this,
            ioDispatcher = dispatcher,
        )
        java.io.File(dir, FoldingStateStore.FILE_NAME).writeText(
            FoldingStatePersistence.write(
                linkedMapOf(relativePath to FoldingState(collapsed = setOf(FoldingKey(2, 2))))
            ).joinToString("\n") + "\n",
        )
        val repository = FakeOutlineRepository(
            OutlineLoadResult.Loaded(startupDocument, startupRaw)
        )
        val viewModel = viewModel(repository, path = relativePath, foldingStore = store, ioDispatcher = dispatcher)
        viewModel.load()
        advanceUntilIdle()

        val collapsed = viewModel.folding.value.collapsed
        assertEquals(setOf(FoldingKey(2, 2)), collapsed)
    }

    /** TC-3: an untouched path (no persisted entry) keeps the STARTUP default. */
    @Test
    fun `load without a persisted entry keeps STARTUP and writes no store file`() = runTest {
        Dispatchers.resetMain()
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val dir = java.io.File.createTempFile("folding", "dir").apply { delete(); mkdir() }
        val store = FoldingStateStore(
            file = java.io.File(dir, FoldingStateStore.FILE_NAME),
            livePaths = { setOf("todo.org") },
            scope = this,
            ioDispatcher = dispatcher,
        )
        val repository = FakeOutlineRepository(
            OutlineLoadResult.Loaded(startupDocument, startupRaw)
        )
        val viewModel = viewModel(repository, foldingStore = store, ioDispatcher = dispatcher)
        viewModel.load()
        advanceUntilIdle()

        // S-040 FR-3: overview collapses the parents... from the directive file.
        assertTrue(viewModel.folding.value.collapsed.isNotEmpty())
        assertFalse(java.io.File(dir, FoldingStateStore.FILE_NAME).exists())
    }

    /** FR-2: an in-session toggle schedules a debounced snapshot write. */
    @Test
    fun `toggle folding schedules a debounced store write`() = runTest {
        Dispatchers.resetMain()
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val dir = java.io.File.createTempFile("folding", "dir").apply { delete(); mkdir() }
        val store = FoldingStateStore(
            file = java.io.File(dir, FoldingStateStore.FILE_NAME),
            livePaths = { setOf("todo.org") },
            scope = this,
            ioDispatcher = dispatcher,
        )
        val repository = FakeOutlineRepository(
            OutlineLoadResult.Loaded(startupDocument, startupRaw)
        )
        val viewModel = viewModel(repository, foldingStore = store, ioDispatcher = dispatcher)
        viewModel.load()
        advanceUntilIdle()

        viewModel.toggleFolding(startupDocument.roots[0])
        advanceTimeBy(1100)
        val map = FoldingStatePersistence.read(
            java.io.File(dir, FoldingStateStore.FILE_NAME).readLines()
        )
        // roots[0] ("Проект") was collapsed by the STARTUP overview, so the
        // toggle REMOVES it: snapshot == post-toggle in-memory folding.
        assertEquals(1, map.size)
        assertEquals(viewModel.folding.value.collapsed, map.getValue("todo.org").collapsed)
    }

    /** TC-3 / AC-3 (S-046): an empty persisted entry means "touched, everything
     *  expanded" — it beats STARTUP overview and opens the tree expanded. */
    @Test
    fun `load with an empty persisted entry expands everything over STARTUP overview`() = runTest {
        Dispatchers.resetMain()
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val dir = java.io.File.createTempFile("folding", "dir").apply { delete(); mkdir() }
        val store = FoldingStateStore(
            file = java.io.File(dir, FoldingStateStore.FILE_NAME),
            livePaths = { setOf("todo.org") },
            scope = this,
            ioDispatcher = dispatcher,
        )
        java.io.File(dir, FoldingStateStore.FILE_NAME).writeText(
            FoldingStatePersistence.write(
                linkedMapOf("todo.org" to FoldingState())
            ).joinToString("\n") + "\n",
        )
        val repository = FakeOutlineRepository(
            OutlineLoadResult.Loaded(startupDocument, startupRaw)
        )
        val viewModel = viewModel(repository, foldingStore = store, ioDispatcher = dispatcher)
        viewModel.load()
        advanceUntilIdle()

        assertTrue(viewModel.folding.value.collapsed.isEmpty())
    }

    /** TC-3 / FR-3 (S-046): flushFoldingStore writes immediately on ON_STOP —
     *  no need to wait out the ~1 s debounce. */
    @Test
    fun `flushFoldingStore writes immediately without the debounce wait`() = runTest {
        Dispatchers.resetMain()
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val dir = java.io.File.createTempFile("folding", "dir").apply { delete(); mkdir() }
        val store = FoldingStateStore(
            file = java.io.File(dir, FoldingStateStore.FILE_NAME),
            livePaths = { setOf("todo.org") },
            scope = this,
            ioDispatcher = dispatcher,
        )
        val repository = FakeOutlineRepository(
            OutlineLoadResult.Loaded(startupDocument, startupRaw)
        )
        val viewModel = viewModel(repository, foldingStore = store, ioDispatcher = dispatcher)
        viewModel.load()
        advanceUntilIdle()

        viewModel.toggleFolding(startupDocument.roots[0])
        viewModel.flushFoldingStore() // ON_STOP hook — fire-and-forget on store scope
        advanceUntilIdle()

        val map = FoldingStatePersistence.read(
            java.io.File(dir, FoldingStateStore.FILE_NAME).readLines()
        )
        assertEquals(viewModel.folding.value.collapsed, map.getValue("todo.org").collapsed)
    }

    private class FakeOutlineRepository(
        var result: OutlineLoadResult = OutlineLoadResult.Loaded(
            TestDocuments.parse(listOf("* Task")),
            rawText = "",
        ),
        private val error: Exception? = null,
    ) : OutlineDocumentRepository {

        var calls: Int = 0
            private set
        var lastPath: String? = null
            private set

        override suspend fun load(relativePath: String): OutlineLoadResult {
            calls++
            lastPath = relativePath
            error?.let { throw it }
            return result
        }
    }
}
