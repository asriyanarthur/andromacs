package com.example.andromacs.feature.search

import com.example.andromacs.core.parser.SearchMatchKind
import com.example.andromacs.core.parser.SearchQuery
import com.example.andromacs.core.parser.SearchResult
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** JVM unit tests for [SearchViewModel] (T-035); `:app` needs SDK. */
@OptIn(ExperimentalCoroutinesApi::class)
class SearchViewModelTest {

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
    fun `blank query clears results without a repository call`() = runTest {
        val repository = FakeSearchRepository()
        val viewModel = viewModel(repository, testScheduler)

        viewModel.onQueryChanged("   ")
        advanceUntilIdle()

        assertEquals(0, repository.calls)
        assertTrue(viewModel.state.value.isEmptyQuery)
        assertTrue(viewModel.state.value.results.isEmpty())
    }

    @Test
    fun `debounce searches only the latest query`() = runTest {
        val repository = FakeSearchRepository()
        val viewModel = viewModel(repository, testScheduler)

        viewModel.onQueryChanged("al")
        advanceTimeBy(100)
        viewModel.onQueryChanged("alpha")
        advanceUntilIdle()

        assertEquals(1, repository.calls)
        assertEquals("alpha", repository.lastQuery?.text)
        assertFalse(viewModel.state.value.loading)
    }

    @Test
    fun `results and stale flag are exposed`() = runTest {
        val result = SearchResult(
            filePath = "todo.org",
            startLine = 2,
            headline = "Fix the door handle",
            todoKeyword = "TODO",
            context = "",
            matchKind = SearchMatchKind.SUBSTRING,
        )
        val repository = FakeSearchRepository().apply {
            results = SearchResults(listOf(result), indexStale = true)
        }
        val viewModel = viewModel(repository, testScheduler)

        viewModel.onQueryChanged("door")
        advanceUntilIdle()

        assertEquals(listOf(result), viewModel.state.value.results)
        assertTrue(viewModel.state.value.indexStale)
        assertEquals("door", viewModel.state.value.query)
    }

    private fun viewModel(
        repository: SearchRepository,
        scheduler: kotlinx.coroutines.test.TestCoroutineScheduler,
    ) = SearchViewModel(
        repository = repository,
        ioDispatcher = UnconfinedTestDispatcher(scheduler),
        debounceMillis = 250,
    )

    private class FakeSearchRepository : SearchRepository {
        var results = SearchResults(emptyList())
        var calls: Int = 0
            private set
        var lastQuery: SearchQuery? = null
            private set

        override suspend fun search(query: SearchQuery): SearchResults {
            calls++
            lastQuery = query
            return results
        }
    }
}
