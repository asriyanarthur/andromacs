package com.example.andromacs.feature.search

import com.example.andromacs.core.io.ContentSearchHit
import com.example.andromacs.core.io.ContentSearchScanResult
import com.example.andromacs.core.parser.SearchMatchKind
import com.example.andromacs.core.parser.SearchMode
import com.example.andromacs.core.parser.SearchQuery
import com.example.andromacs.core.parser.SearchResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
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

/** JVM unit tests for [SearchViewModel] (T-035, S-020 T-113); `:app` needs SDK. */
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
        val contentRepository = FakeContentSearchRepository()
        val viewModel = viewModel(repository, contentRepository, testScheduler)

        viewModel.onQueryChanged("   ")
        advanceUntilIdle()

        assertEquals(0, repository.calls)
        assertEquals(0, contentRepository.calls)
        assertTrue(viewModel.state.value.isEmptyQuery)
        assertTrue(viewModel.state.value.results.isEmpty())
    }

    @Test
    fun `defaults are text mode and the headline corpus`() = runTest {
        val viewModel = viewModel(FakeSearchRepository(), FakeContentSearchRepository(), testScheduler)

        assertEquals(SearchMode.TEXT, viewModel.state.value.mode)
        assertEquals(SearchScope.HEADLINES, viewModel.state.value.scope)
        assertFalse(viewModel.state.value.isContentScope)
    }

    @Test
    fun `query length is capped at the OQ-037 bound`() = runTest {
        val repository = FakeSearchRepository()
        val viewModel = viewModel(repository, FakeContentSearchRepository(), testScheduler)

        val longQuery = "a".repeat(SearchViewModel.MAX_QUERY_LENGTH + 40)
        viewModel.onQueryChanged(longQuery)
        advanceUntilIdle()

        assertEquals(SearchViewModel.MAX_QUERY_LENGTH, viewModel.state.value.query.length)
        assertEquals(SearchViewModel.MAX_QUERY_LENGTH, repository.lastQuery?.text?.length)
    }

    @Test
    fun `debounce searches only the latest query`() = runTest {
        val repository = FakeSearchRepository()
        val viewModel = viewModel(repository, FakeContentSearchRepository(), testScheduler)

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
        val viewModel = viewModel(repository, FakeContentSearchRepository(), testScheduler)

        viewModel.onQueryChanged("door")
        advanceUntilIdle()

        assertEquals(listOf(result), viewModel.state.value.results)
        assertEquals(1, viewModel.state.value.matchCount)
        assertTrue(viewModel.state.value.indexStale)
        assertEquals("door", viewModel.state.value.query)
    }

    @Test
    fun `switching the scope to all files scans the mirror instead of the index`() = runTest {
        val repository = FakeSearchRepository()
        val contentRepository = FakeContentSearchRepository().apply {
            outcome = ContentSearchOutcome.Success(
                ContentSearchScanResult(hits = listOf(hit(line = 4))),
            )
        }
        val viewModel = viewModel(repository, contentRepository, testScheduler)

        viewModel.onQueryChanged("milk")
        viewModel.onScopeChanged(SearchScope.ALL_FILES)
        advanceUntilIdle()

        assertEquals(0, repository.calls)
        assertEquals(1, contentRepository.calls)
        assertEquals(SearchScope.ALL_FILES, viewModel.state.value.scope)
        assertNull(contentRepository.lastCurrentFile)
        assertEquals(1, viewModel.state.value.contentResults.size)
        assertEquals(4, viewModel.state.value.contentResults.single().line)
        assertEquals(1, viewModel.state.value.matchCount)
        assertFalse(viewModel.state.value.scanning)
    }

    @Test
    fun `switching the mode restarts the search with the new mode`() = runTest {
        val contentRepository = FakeContentSearchRepository()
        val viewModel = viewModel(FakeSearchRepository(), contentRepository, testScheduler)

        viewModel.onScopeChanged(SearchScope.CURRENT_FILE)
        viewModel.setCurrentFile("a.org")
        viewModel.onQueryChanged("TODO")
        viewModel.onModeChanged(SearchMode.REGEX)
        advanceUntilIdle()

        assertEquals(SearchMode.REGEX, contentRepository.lastQuery?.mode)
        assertEquals("a.org", contentRepository.lastCurrentFile)
    }

    @Test
    fun `current file scope without an open file explains itself`() = runTest {
        val contentRepository = FakeContentSearchRepository()
        val viewModel = viewModel(
            FakeSearchRepository(),
            contentRepository,
            testScheduler,
            currentFilePath = null,
        )

        viewModel.onQueryChanged("milk")
        viewModel.onScopeChanged(SearchScope.CURRENT_FILE)
        advanceUntilIdle()

        assertEquals(0, contentRepository.calls)
        assertEquals(ContentSearchMessage.NO_CURRENT_FILE, viewModel.state.value.contentMessage)
        assertFalse(viewModel.state.value.scanning)
    }

    @Test
    fun `an invalid regex is shown and previous results stay`() = runTest {
        val contentRepository = FakeContentSearchRepository().apply {
            outcome = ContentSearchOutcome.Success(
                ContentSearchScanResult(hits = listOf(hit(line = 1))),
            )
        }
        val viewModel = viewModel(FakeSearchRepository(), contentRepository, testScheduler)

        viewModel.onScopeChanged(SearchScope.ALL_FILES)
        viewModel.onQueryChanged("milk")
        advanceUntilIdle()
        assertEquals(1, viewModel.state.value.contentResults.size)

        contentRepository.outcome = ContentSearchOutcome.Success(
            ContentSearchScanResult(invalidRegexMessage = "Unclosed character class"),
        )
        viewModel.onQueryChanged("milk[")
        advanceUntilIdle()

        assertEquals("Unclosed character class", viewModel.state.value.regexError)
        assertEquals(1, viewModel.state.value.contentResults.size)
        assertFalse(viewModel.state.value.scanning)
    }

    @Test
    fun `truncation and skipped files are exposed`() = runTest {
        val contentRepository = FakeContentSearchRepository().apply {
            outcome = ContentSearchOutcome.Success(
                ContentSearchScanResult(
                    hits = listOf(hit(line = 0)),
                    truncated = true,
                    skippedFiles = 2,
                ),
            )
        }
        val viewModel = viewModel(FakeSearchRepository(), contentRepository, testScheduler)

        viewModel.onScopeChanged(SearchScope.ALL_FILES)
        viewModel.onQueryChanged("hit")
        advanceUntilIdle()

        assertTrue(viewModel.state.value.truncated)
        assertEquals(2, viewModel.state.value.skippedFiles)
    }

    @Test
    fun `a new query cancels the previous content pass`() = runTest {
        val contentRepository = FakeContentSearchRepository().apply {
            outcome = ContentSearchOutcome.Success(ContentSearchScanResult())
        }
        val viewModel = viewModel(FakeSearchRepository(), contentRepository, testScheduler)

        viewModel.onScopeChanged(SearchScope.ALL_FILES)
        viewModel.onQueryChanged("mi")
        advanceTimeBy(100)
        viewModel.onQueryChanged("milk")
        advanceUntilIdle()

        assertEquals(1, contentRepository.calls)
        assertEquals("milk", contentRepository.lastQuery?.text)
    }

    private fun hit(line: Int) = ContentSearchHit(
        filePath = "a.org",
        startLine = line,
        text = "milk here",
        spans = emptyList(),
    )

    private fun viewModel(
        repository: SearchRepository,
        contentRepository: ContentSearchRepository,
        scheduler: TestCoroutineScheduler,
        currentFilePath: String? = null,
    ) = SearchViewModel(
        repository = repository,
        contentRepository = contentRepository,
        currentFilePath = currentFilePath,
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

    private class FakeContentSearchRepository : ContentSearchRepository {
        var outcome: ContentSearchOutcome = ContentSearchOutcome.Success(ContentSearchScanResult())
        var calls: Int = 0
            private set
        var lastQuery: SearchQuery? = null
            private set
        var lastCurrentFile: String? = null
            private set

        override suspend fun scan(
            query: SearchQuery,
            currentFile: String?,
        ): ContentSearchOutcome {
            calls++
            lastQuery = query
            lastCurrentFile = currentFile
            return outcome
        }
    }
}
