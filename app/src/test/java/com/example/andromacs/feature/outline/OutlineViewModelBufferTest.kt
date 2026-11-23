package com.example.andromacs.feature.outline

import com.example.andromacs.TestDocuments
import com.example.andromacs.core.parser.FoldingState
import com.example.andromacs.core.parser.OutlineFilter
import com.example.andromacs.feature.buffer.BufferRegistry
import com.example.andromacs.feature.buffer.BufferView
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * JVM tests of the outline buffer-state behaviour (S-041 FR-B5, TC-5, T-238):
 * the reload skip at an unchanged mirror revision, folding restoration from
 * the registry cache (independent of the ViewModel key) and buffer-local
 * narrowing across two files sharing one session.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class OutlineViewModelBufferTest {

    private val mainDispatcher = StandardTestDispatcher()

    private val lines = listOf("* Task", "** Child", "* Other")
    private val document by lazy { TestDocuments.parse(lines) }
    private val rawText = lines.joinToString("\n")

    @Before
    fun setUp() {
        Dispatchers.setMain(mainDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel(
        repository: FakeOutlineRepository,
        registry: BufferRegistry?,
        path: String = "todo.org",
        session: NarrowingSession = NarrowingSession(),
        initialStartLine: Int? = null,
    ): OutlineViewModel = OutlineViewModel(
        relativePath = path,
        repository = repository,
        narrowingSession = session,
        ioDispatcher = UnconfinedTestDispatcher(),
        initialStartLine = initialStartLine,
        bufferRegistry = registry,
    )

    // --- reload skip (FR-B5) -------------------------------------------------

    @Test
    fun `load skips the reload while the mirror revision is unchanged`() = runTest {
        val repository = FakeOutlineRepository(document, rawText, revision = 5L)
        val registry = BufferRegistry()
        val viewModel = viewModel(repository, registry)

        viewModel.load()
        advanceUntilIdle()
        assertEquals(1, repository.calls)
        assertEquals(5L, registry.outlineState("todo.org")!!.mirrorRevision)

        // Re-entry of the same live buffer: no second read/parse.
        viewModel.load()
        advanceUntilIdle()
        assertEquals(1, repository.calls)
        assertTrue(viewModel.state.value is OutlineState.Loaded)
    }

    @Test
    fun `load reloads when the mirror revision moved`() = runTest {
        val repository = FakeOutlineRepository(document, rawText, revision = 5L)
        val registry = BufferRegistry()
        val viewModel = viewModel(repository, registry)
        viewModel.load()
        advanceUntilIdle()

        repository.revision = 6L
        viewModel.load()
        advanceUntilIdle()

        assertEquals(2, repository.calls)
        assertEquals(6L, registry.outlineState("todo.org")!!.mirrorRevision)
    }

    @Test
    fun `load never skips when the revision is unknown`() = runTest {
        val repository = FakeOutlineRepository(document, rawText, revision = null)
        val registry = BufferRegistry()
        val viewModel = viewModel(repository, registry)

        viewModel.load()
        advanceUntilIdle()
        viewModel.load()
        advanceUntilIdle()

        assertEquals(2, repository.calls)
    }

    @Test
    fun `without a registry the always-reload behaviour is kept`() = runTest {
        val repository = FakeOutlineRepository(document, rawText, revision = 5L)
        val viewModel = viewModel(repository, registry = null)

        viewModel.load()
        advanceUntilIdle()
        viewModel.load()
        advanceUntilIdle()

        assertEquals(2, repository.calls)
    }

    // --- folding restoration from the cache (FR-B5, task risk: VM key) -------

    @Test
    fun `a new ViewModel restores the cached folding at the same revision`() = runTest {
        val repository = FakeOutlineRepository(document, rawText, revision = 5L)
        val registry = BufferRegistry()
        registry.touch("todo.org", BufferView.OUTLINE)

        val first = viewModel(repository, registry)
        first.load()
        advanceUntilIdle()
        first.toggleFolding(document.roots[0])
        val folded = first.folding.value
        assertFalse(folded.collapsed.isEmpty())
        // The route snapshots folding+scroll when leaving composition.
        registry.saveOutlineView("todo.org", folded, scrollIndex = 2, scrollOffset = 17)

        // Returning to the buffer may create a NEW VM (the key includes
        // refreshKey/initialStartLine): the cache is the source of restoration.
        val second = viewModel(repository, registry, initialStartLine = null)
        second.load()
        advanceUntilIdle()

        assertEquals(2, repository.calls) // a fresh VM does load…
        assertEquals(folded, second.folding.value) // …but keeps the user's folding
        val cached = registry.outlineState("todo.org")!!
        assertEquals(2, cached.scrollIndex)
        assertEquals(17, cached.scrollOffset)
    }

    @Test
    fun `a moved revision replays STARTUP instead of the stale cached folding`() = runTest {
        val repository = FakeOutlineRepository(document, rawText, revision = 5L)
        val registry = BufferRegistry()
        val first = viewModel(repository, registry)
        first.load()
        advanceUntilIdle()
        first.toggleFolding(document.roots[0])
        registry.saveOutlineView("todo.org", first.folding.value, 0, 0)

        repository.revision = 6L
        val second = viewModel(repository, registry)
        second.load()
        advanceUntilIdle()

        // No #+STARTUP directive → the fresh document opens expanded.
        assertEquals(FoldingState(), second.folding.value)
    }

    @Test
    fun `the skip keeps the loaded document and the active narrowing`() = runTest {
        val repository = FakeOutlineRepository(document, rawText, revision = 5L)
        val registry = BufferRegistry()
        val session = NarrowingSession()
        val viewModel = viewModel(repository, registry, session = session)
        viewModel.load()
        advanceUntilIdle()
        viewModel.focusTo(document.roots[0])
        val stateBefore = viewModel.state.value

        viewModel.load()
        advanceUntilIdle()

        assertEquals(stateBefore, viewModel.state.value)
        assertTrue(viewModel.narrowing.value.isActive)
        assertEquals(1, repository.calls)
    }

    // --- narrowing is buffer-local (S-012/S-017 amend, FR-B5) ----------------

    @Test
    fun `narrowing of one file does not leak into another`() = runTest {
        val repository = FakeOutlineRepository(document, rawText, revision = 5L)
        val session = NarrowingSession()
        val registry = BufferRegistry(session)
        val a = viewModel(repository, registry, path = "a.org", session = session)
        val b = viewModel(repository, registry, path = "b.org", session = session)
        a.load()
        advanceUntilIdle()
        b.load()
        advanceUntilIdle()

        a.focusTo(document.roots[0])
        a.setFilter(OutlineFilter(todoKeywords = setOf("TODO")))

        assertTrue(a.narrowing.value.isActive)
        assertFalse(b.narrowing.value.isActive)
        assertFalse(session.current("b.org").isActive)

        // Killing buffer A clears its narrowing; B stays untouched.
        registry.touch("b.org", BufferView.OUTLINE)
        registry.kill("a.org")
        assertEquals(FileNarrowing(), session.current("a.org"))
        assertFalse(session.current("b.org").isActive)
    }

    /** Fake mirror with a controllable manifest revision (the FR-B5 probe). */
    private class FakeOutlineRepository(
        private val document: com.example.andromacs.core.parser.OrgDocument,
        private val rawText: String,
        var revision: Long?,
    ) : OutlineDocumentRepository {

        var calls: Int = 0
            private set

        override suspend fun load(relativePath: String): OutlineLoadResult {
            calls++
            return OutlineLoadResult.Loaded(document, rawText)
        }

        override suspend fun revision(relativePath: String): Long? = revision
    }
}