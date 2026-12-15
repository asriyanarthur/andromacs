package com.example.andromacs.feature.editor

import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.editor.SourceRange
import com.example.andromacs.core.emacs.EmacsErrorCode
import com.example.andromacs.core.emacs.FakeEmacsEngine
import com.example.andromacs.core.emacs.OutlineItem
import com.example.andromacs.core.emacs.OutlineQueryResult
import com.example.andromacs.core.emacs.RpcError
import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.save.SaveOutcome
import com.example.andromacs.core.io.save.SaveSuccess
import com.example.andromacs.core.logging.AppLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** T-388 AC-6: `org-query` evaluates MATCH in Emacs and projects the exact live buffer. */
@OptIn(ExperimentalCoroutinesApi::class)
class EditorViewModelOrgQueryTest {

    private val mainDispatcher = StandardTestDispatcher()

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

    private val text = "* Alpha\nbody\n** Beta\nbody beta\n** Gamma\nbody gamma\n* Delta\nbody delta\n"

    private class FakeRepository(private val text: String) : EditorDocumentRepository {
        override suspend fun load(relativePath: String): EditorLoadResult =
            EditorLoadResult.Loaded(EditorBuffer.fromText(text))

        override suspend fun revision(relativePath: String): Long? = 7L
    }

    private class FakeSaveRepository : EditorSaveRepository {
        override suspend fun save(relativePath: String, bytes: ByteArray): SaveOutcome =
            SaveOutcome.Saved(SaveSuccess(relativePath, FileFingerprint.of(bytes), 8L, false))
    }

    private fun TestScope.loaded(
        source: String = text,
        engine: FakeEmacsEngine? = null,
    ): EditorViewModel {
        val viewModel = EditorViewModel(
            relativePath = "sparse.org",
            repository = FakeRepository(source),
            saveRepository = FakeSaveRepository(),
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            engine = engine?.let { fake -> { fake } },
        )
        viewModel.load()
        advanceUntilIdle()
        return viewModel
    }

    @Test
    fun engineMatchAddsOnlyMatchesAndAncestorsToTheSparseProjection() = runTest {
        val engine = FakeEmacsEngine()
        engine.enqueueSuccess(
            OutlineQueryResult(
                items = listOf(OutlineItem(startLine = 2, level = 2, title = "Beta")),
                truncated = true,
            ),
        )
        val viewModel = loaded(engine = engine)

        viewModel.orgQuery("  LEVEL=2  ")
        advanceUntilIdle()

        assertEquals(1, engine.outlineQueryCalls)
        assertEquals("sparse.org", engine.lastOutlineQueryRequest?.path)
        assertEquals("LEVEL=2", engine.lastOutlineQueryRequest?.query)
        assertEquals(
            listOf(SourceRange(0, 8), SourceRange(13, 21)),
            viewModel.projectionVisibleRanges(),
        )
        val result = viewModel.orgQueryState.value as EditorOrgQueryState.Results
        assertEquals("LEVEL=2", result.query)
        assertEquals(1, result.matchCount)
        assertTrue(result.truncated)
        assertEquals(text, viewModel.buffer().editableText())
        assertFalse(viewModel.isDirty)
        assertFalse(viewModel.historyState.value.canUndo)
    }

    @Test
    fun emptyEngineResultProducesTheEmptyProjectionWithoutAnEdit() = runTest {
        val engine = FakeEmacsEngine()
        engine.enqueueSuccess(OutlineQueryResult(items = emptyList()))
        val viewModel = loaded(engine = engine)

        viewModel.orgQuery("TODO=\"MISSING\"")
        advanceUntilIdle()

        assertEquals(listOf(SourceRange(0, 0)), viewModel.projectionVisibleRanges())
        assertEquals(0, (viewModel.orgQueryState.value as EditorOrgQueryState.Results).matchCount)
        assertEquals(text, viewModel.buffer().editableText())
        assertFalse(viewModel.isDirty)
    }

    @Test
    fun engineFailureKeepsThePreviousProjectionAndCanBeCleared() = runTest {
        val engine = FakeEmacsEngine()
        engine.enqueueSuccess(
            OutlineQueryResult(listOf(OutlineItem(startLine = 2, level = 2, title = "Beta"))),
        )
        val viewModel = loaded(engine = engine)
        viewModel.orgQuery("LEVEL=2")
        advanceUntilIdle()
        val visible = viewModel.projectionVisibleRanges()
        engine.enqueueError(RpcError.of(EmacsErrorCode.INVALID_PARAMS, "bad query"))

        viewModel.orgQuery("LEVEL=x")
        advanceUntilIdle()

        assertEquals(EditorOrgQueryState.Failed("bad query"), viewModel.orgQueryState.value)
        assertEquals(visible, viewModel.projectionVisibleRanges())
        assertEquals(text, viewModel.buffer().editableText())
        viewModel.clearOrgQuery()
        assertEquals(EditorOrgQueryState.Idle, viewModel.orgQueryState.value)
        assertEquals(visible, viewModel.projectionVisibleRanges())
    }

    @Test
    fun missingEngineLeavesTheNativeProjectionUntouched() = runTest {
        val viewModel = loaded()

        viewModel.orgQuery("LEVEL=2")
        advanceUntilIdle()

        assertEquals(EditorOrgQueryState.Unavailable, viewModel.orgQueryState.value)
        assertEquals(listOf(SourceRange(0, text.length)), viewModel.projectionVisibleRanges())
    }

    @Test
    fun dirtyBufferIsRefusedBeforeCallingEmacs() = runTest {
        val engine = FakeEmacsEngine()
        val viewModel = loaded(engine = engine)
        viewModel.mxInsertText(0, "dirty\n")

        viewModel.orgQuery("LEVEL=2")
        advanceUntilIdle()

        assertEquals(EditorOrgQueryState.Dirty, viewModel.orgQueryState.value)
        assertEquals(0, engine.outlineQueryCalls)
        assertTrue(viewModel.isDirty)
        assertTrue(viewModel.buffer().editableText().startsWith("dirty\n* Alpha"))
    }

    @Test
    fun anEditDuringTheRequestRejectsTheLateAnswer() = runTest {
        val engine = FakeEmacsEngine(delayMillis = 1_000)
        engine.enqueueSuccess(
            OutlineQueryResult(listOf(OutlineItem(startLine = 2, level = 2, title = "Beta"))),
        )
        val viewModel = loaded(engine = engine)

        viewModel.orgQuery("LEVEL=2")
        runCurrent()
        viewModel.mxInsertText(0, "dirty\n")
        advanceUntilIdle()

        assertEquals(EditorOrgQueryState.Stale, viewModel.orgQueryState.value)
        assertEquals(listOf(SourceRange(0, viewModel.buffer().editableText().length)), viewModel.projectionVisibleRanges())
        assertTrue(viewModel.isDirty)
    }

    @Test
    fun anAnswerThatDoesNotMatchTheLiveHeadlinesIsRejectedAtomically() = runTest {
        val engine = FakeEmacsEngine()
        engine.enqueueSuccess(
            OutlineQueryResult(listOf(OutlineItem(startLine = 2, level = 2, title = "Not Beta"))),
        )
        val viewModel = loaded(engine = engine)

        viewModel.orgQuery("LEVEL=2")
        advanceUntilIdle()

        assertEquals(EditorOrgQueryState.Stale, viewModel.orgQueryState.value)
        assertEquals(listOf(SourceRange(0, text.length)), viewModel.projectionVisibleRanges())
        assertEquals(text, viewModel.buffer().editableText())
        assertFalse(viewModel.isDirty)
    }

    private fun EditorViewModel.buffer() = (state.value as EditorState.Loaded).buffer
}
