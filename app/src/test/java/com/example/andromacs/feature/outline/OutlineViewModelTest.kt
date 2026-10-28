package com.example.andromacs.feature.outline

import com.example.andromacs.core.parser.OrgParser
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
 * JVM unit tests for [OutlineViewModel] (T-025 AC-3).
 *
 * Like every `:app` unit test they need an Android SDK/AGP test task and were
 * **not executed** in the current no-SDK environment (see docs/STATE.md).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class OutlineViewModelTest {

    private val mainDispatcher = StandardTestDispatcher()
    private val document = OrgParser.parse(
        listOf(
            "* TODO Task [#A] :work:",
            "SCHEDULED: <2026-03-01 Sun>",
            "** DONE Child :home:",
            "* Other",
        ),
    )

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
        val repository = FakeOutlineRepository(OutlineLoadResult.Loaded(document))
        val viewModel = viewModel(repository, ioDispatcher = UnconfinedTestDispatcher(testScheduler))

        viewModel.load()
        advanceUntilIdle()

        assertEquals(OutlineState.Loaded(document), viewModel.state.value)
        assertEquals(1, repository.calls)
        assertEquals("todo.org", repository.lastPath)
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

        repository.result = OutlineLoadResult.Loaded(document)
        viewModel.retry()
        advanceUntilIdle()

        assertEquals(OutlineState.Loaded(document), viewModel.state.value)
        assertEquals(2, repository.calls)
    }

    @Test
    fun `folding toggles, collapseAll and expandAll update visibility state`() = runTest {
        val repository = FakeOutlineRepository(OutlineLoadResult.Loaded(document))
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
        val repository = FakeOutlineRepository(OutlineLoadResult.Loaded(document))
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

    private fun viewModel(
        repository: OutlineDocumentRepository,
        ioDispatcher: kotlinx.coroutines.CoroutineDispatcher = mainDispatcher,
    ): OutlineViewModel = OutlineViewModel(
        relativePath = "todo.org",
        repository = repository,
        ioDispatcher = ioDispatcher,
    )

    private class FakeOutlineRepository(
        var result: OutlineLoadResult = OutlineLoadResult.Loaded(
            OrgParser.parse(listOf("* Task")),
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
