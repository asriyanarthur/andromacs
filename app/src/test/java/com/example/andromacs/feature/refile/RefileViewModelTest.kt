package com.example.andromacs.feature.refile

import com.example.andromacs.core.parser.Headline
import com.example.andromacs.core.parser.OrgDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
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

/**
 * JVM unit tests for [RefileViewModel] (T-050).
 *
 * ⚠️ `:app` tests require an Android SDK and were **not run** in the current
 * environment; the pure refile engine is covered by `:core:editor`.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RefileViewModelTest {

    private val mainDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(mainDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `loads target files`() = runTest {
        val repository = FakeRefileRepository()
        val viewModel = viewModel(repository)

        advanceUntilIdle()

        assertFalse(viewModel.state.value.loadingFiles)
        assertEquals(listOf("notes/a.org", "notes/b.org"), viewModel.state.value.files)
        assertNull(viewModel.state.value.failure)
    }

    @Test
    fun `selecting a file loads its outline`() = runTest {
        val repository = FakeRefileRepository()
        val viewModel = viewModel(repository)
        advanceUntilIdle()

        viewModel.selectFile("notes/b.org")
        advanceUntilIdle()

        assertEquals("notes/b.org", viewModel.state.value.selectedFile)
        assertEquals(listOf("Target"), viewModel.state.value.document?.roots?.map { it.title })
        assertFalse(viewModel.state.value.loadingDocument)
    }

    @Test
    fun `confirm sends selected headline and reports moved`() = runTest {
        val repository = FakeRefileRepository()
        val viewModel = viewModel(repository)
        advanceUntilIdle()
        viewModel.selectFile("notes/b.org")
        advanceUntilIdle()

        viewModel.selectHeadline(repository.headline)
        assertTrue(viewModel.state.value.canConfirm)
        viewModel.confirm()
        advanceUntilIdle()

        val (source, target) = requireNotNull(repository.request)
        assertEquals(RefileSource("notes/a.org", 3), source)
        assertEquals(RefileTarget("notes/b.org", 2, 1), target)
        assertTrue(viewModel.state.value.moved)
        assertFalse(viewModel.state.value.busy)
    }

    @Test
    fun `root target uses minus one and level zero`() = runTest {
        val repository = FakeRefileRepository()
        val viewModel = viewModel(repository)
        advanceUntilIdle()
        viewModel.selectFile("notes/b.org")
        advanceUntilIdle()

        viewModel.selectRoot()
        assertTrue(viewModel.state.value.canConfirm)
        viewModel.confirm()
        advanceUntilIdle()

        val target = requireNotNull(repository.request).second
        assertEquals(-1, target.startLine)
        assertEquals(0, target.level)
    }

    @Test
    fun `failure is surfaced and nothing reports moved`() = runTest {
        val repository = FakeRefileRepository().apply {
            outcome = RefileOutcome.Rejected(RefileFailure.TARGET_INSIDE_SOURCE, "notes/b.org")
        }
        val viewModel = viewModel(repository)
        advanceUntilIdle()
        viewModel.selectFile("notes/b.org")
        advanceUntilIdle()
        viewModel.selectHeadline(repository.headline)

        viewModel.confirm()
        advanceUntilIdle()

        assertEquals(RefileFailure.TARGET_INSIDE_SOURCE, viewModel.state.value.failure)
        assertFalse(viewModel.state.value.moved)
    }

    @Test
    fun `partial write keeps rolled back flag`() = runTest {
        val repository = FakeRefileRepository().apply {
            outcome = RefileOutcome.PartiallyWritten("notes/b.org", rolledBack = true)
        }
        val viewModel = viewModel(repository)
        advanceUntilIdle()
        viewModel.selectFile("notes/b.org")
        advanceUntilIdle()
        viewModel.selectHeadline(repository.headline)

        viewModel.confirm()
        advanceUntilIdle()

        assertEquals(RefileFailure.SAVE_ERROR, viewModel.state.value.failure)
        assertEquals(true, viewModel.state.value.partialRolledBack)
    }

    @Test
    fun `confirm is disabled before a target is chosen`() = runTest {
        val repository = FakeRefileRepository()
        val viewModel = viewModel(repository)
        advanceUntilIdle()

        assertFalse(viewModel.state.value.canConfirm)

        viewModel.selectFile("notes/b.org")
        advanceUntilIdle()
        assertFalse(viewModel.state.value.canConfirm)
    }

    private fun viewModel(repository: RefileRepository) =
        RefileViewModel(repository = repository, sourcePath = "notes/a.org", sourceStartLine = 3)

    private class FakeRefileRepository : RefileRepository {

        val headline = Headline(
            level = 1,
            title = "Target",
            startLine = 2,
            endLine = 4,
        )

        override suspend fun listFiles(): List<String> = listOf("notes/a.org", "notes/b.org")

        override suspend fun loadOutline(relativePath: String): OrgDocument = OrgDocument(
            path = relativePath,
            lines = 4,
            roots = listOf(headline),
        )

        var request: Pair<RefileSource, RefileTarget>? = null
        var outcome: RefileOutcome = RefileOutcome.Moved

        override suspend fun refile(source: RefileSource, target: RefileTarget): RefileOutcome {
            request = source to target
            return outcome
        }
    }
}
