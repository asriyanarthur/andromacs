package com.example.andromacs.feature.occur

import com.example.andromacs.TestDocuments
import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.save.SaveOutcome
import com.example.andromacs.core.io.save.SaveSuccess
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.logging.EventLog
import com.example.andromacs.core.logging.LogRecord
import com.example.andromacs.core.parser.OccurMatch
import com.example.andromacs.core.parser.SearchHighlightSpan
import com.example.andromacs.feature.buffer.BufferListModel
import com.example.andromacs.feature.buffer.BufferRegistry
import com.example.andromacs.feature.buffer.BufferView
import com.example.andromacs.feature.buffer.OccurSnapshot
import com.example.andromacs.feature.editor.EditorDocumentRepository
import com.example.andromacs.feature.editor.EditorLoadResult
import com.example.andromacs.feature.editor.EditorSaveRepository
import com.example.andromacs.feature.editor.EditorViewModel
import com.example.andromacs.feature.outline.OutlineDocumentRepository
import com.example.andromacs.feature.outline.OutlineLoadResult
import com.example.andromacs.ui.navigation.Screen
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * JVM tests of the `*Occur*` ViewModel (S-041 FR-O3/O4/O5/O6/O7, AC-D1,
 * T-239): the snapshot comes from the registry slot, replacement/kill are
 * observed live, the stale banner follows the revision/source state, and a
 * match tap maps to the jump target (including a killed source buffer).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class OccurViewModelTest {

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

    // preamble(0) / * Top(1) / body(2) / ** Child(3) / child body(4)
    private val nestedLines = listOf(
        "preamble line",
        "* Top",
        "top body",
        "** Child",
        "child body",
    )

    private class FakeOutlineRepository(
        var revision: Long? = 5L,
        private val lines: List<String> = emptyList(),
    ) : OutlineDocumentRepository {
        override suspend fun load(relativePath: String): OutlineLoadResult =
            OutlineLoadResult.Loaded(
                document = TestDocuments.parse(lines, relativePath),
                rawText = lines.joinToString("\n"),
            )

        override suspend fun revision(relativePath: String): Long? = revision
    }

    private class FakeEditorRepository(var text: String) : EditorDocumentRepository {
        override suspend fun load(relativePath: String): EditorLoadResult =
            EditorLoadResult.Loaded(EditorBuffer.fromText(text))

        override suspend fun revision(relativePath: String): Long? = 5L
    }

    private class FakeSaveRepository : EditorSaveRepository {
        override suspend fun save(relativePath: String, bytes: ByteArray): SaveOutcome =
            SaveOutcome.Saved(
                SaveSuccess(relativePath, FileFingerprint.of(bytes), revision = 6L, usedFallback = false),
            )
    }

    private fun match(line: Int = 1, text: String = "body") =
        OccurMatch(line, text, listOf(SearchHighlightSpan(0, text.length)))

    private fun snapshot(
        view: BufferView = BufferView.OUTLINE,
        revision: Long? = 5L,
        matches: List<OccurMatch> = listOf(match()),
    ) = OccurSnapshot("home.org", view, "body", matches, truncated = false, sourceRevision = revision)

    private fun viewModel(
        registry: BufferRegistry,
        repository: OutlineDocumentRepository? = FakeOutlineRepository(),
    ) = OccurViewModel(registry, repository, UnconfinedTestDispatcher())

    // --- slot states (FR-O3/O5, AC-D1) ----------------------------------------

    @Test
    fun emptySlot_isUnavailable_notACrash() = runTest {
        val viewModel = viewModel(BufferRegistry())
        advanceUntilIdle()

        assertEquals(OccurUiState.Unavailable, viewModel.state.value)
    }

    @Test
    fun snapshot_showsReady_withMatches() = runTest {
        val registry = BufferRegistry()
        val viewModel = viewModel(registry)
        advanceUntilIdle()

        registry.setOccur(snapshot())
        advanceUntilIdle()

        val state = viewModel.state.value
        assertTrue(state is OccurUiState.Ready)
        assertEquals(listOf(1), (state as OccurUiState.Ready).snapshot.matches.map { it.line })
        assertFalse(state.stale)
    }

    @Test
    fun zeroMatches_isEmptyState() = runTest {
        val registry = BufferRegistry()
        val viewModel = viewModel(registry)
        registry.setOccur(snapshot(matches = emptyList()))
        advanceUntilIdle()

        assertEquals(OccurUiState.Empty, viewModel.state.value)
    }

    @Test
    fun newOccur_replacesTheShownSnapshot() = runTest {
        val registry = BufferRegistry()
        val viewModel = viewModel(registry)
        registry.setOccur(snapshot())
        advanceUntilIdle()

        registry.setOccur(snapshot(matches = listOf(match(line = 3, text = "child body"))))
        advanceUntilIdle()

        val state = viewModel.state.value as OccurUiState.Ready
        assertEquals(listOf(3), state.snapshot.matches.map { it.line })
    }

    @Test
    fun killOccur_becomesUnavailable() = runTest {
        val registry = BufferRegistry()
        val viewModel = viewModel(registry)
        registry.setOccur(snapshot())
        advanceUntilIdle()

        registry.kill(BufferListModel.OCCUR_PATH)
        advanceUntilIdle()

        assertEquals(OccurUiState.Unavailable, viewModel.state.value)
        assertNull(registry.occur.value)
    }

    // --- stale banner (FR-O6) --------------------------------------------------

    @Test
    fun revisionMoved_showsStaleBanner() = runTest {
        val registry = BufferRegistry()
        val repository = FakeOutlineRepository(revision = 5L)
        val viewModel = viewModel(registry, repository)
        registry.setOccur(snapshot())
        advanceUntilIdle()
        assertFalse((viewModel.state.value as OccurUiState.Ready).stale)

        repository.revision = 6L
        viewModel.refresh()
        advanceUntilIdle()

        assertTrue((viewModel.state.value as OccurUiState.Ready).stale)
    }

    @Test
    fun editorDirtyScan_afterSave_showsStaleBanner() = runTest {
        val registry = BufferRegistry()
        val viewModel = viewModel(registry)
        val editor = EditorViewModel(
            relativePath = "home.org",
            repository = FakeEditorRepository("* Task\nbody\n"),
            saveRepository = FakeSaveRepository(),
            ioDispatcher = UnconfinedTestDispatcher(),
            bufferRegistry = registry,
        )
        editor.load()
        advanceUntilIdle()
        registry.attachEditor("home.org", editor)
        editor.onTextChanged("* Task EDIT\nbody\n")
        assertTrue(editor.isDirty)

        // Dirty scan: revision null, the matched line still reads the same.
        registry.setOccur(snapshot(view = BufferView.EDITOR, revision = null))
        advanceUntilIdle()
        assertFalse((viewModel.state.value as OccurUiState.Ready).stale)

        // Save completes: the buffer is clean now — legitimate staleness.
        editor.save()
        advanceUntilIdle()

        assertTrue((viewModel.state.value as OccurUiState.Ready).stale)
    }

    @Test
    fun editorKilledAfterDirtyScan_showsStaleBanner() = runTest {
        val registry = BufferRegistry()
        val viewModel = viewModel(registry)
        val editor = EditorViewModel(
            relativePath = "home.org",
            repository = FakeEditorRepository("* Task\nbody\n"),
            saveRepository = FakeSaveRepository(),
            ioDispatcher = UnconfinedTestDispatcher(),
            bufferRegistry = registry,
        )
        editor.load()
        advanceUntilIdle()
        registry.attachEditor("home.org", editor)
        editor.onTextChanged("* Task EDIT\nbody\n")
        registry.setOccur(snapshot(view = BufferView.EDITOR, revision = null))
        advanceUntilIdle()

        registry.kill("home.org")
        advanceUntilIdle()

        assertTrue((viewModel.state.value as OccurUiState.Ready).stale)
    }

    // --- jumps (FR-O4/O7) ------------------------------------------------------

    @Test
    fun outlineJump_navigatesToTheOwnerHeadline_andJournalsTheLineOnly() = runTest {
        AppLog.install(EventLog())
        val registry = BufferRegistry()
        val repository = FakeOutlineRepository(lines = nestedLines)
        val viewModel = viewModel(registry, repository)
        registry.setOccur(snapshot(matches = listOf(match(line = 4, text = "child body"))))
        advanceUntilIdle()

        var target: Screen? = null
        viewModel.jumpTo(match(line = 4, text = "child body")) { target = it }
        advanceUntilIdle()

        // FR-O4 ред. M54 dogfood (T-242): scroll-only, initialFocus=false.
        assertEquals(Screen.Outline("home.org", initialStartLine = 3, initialFocus = false), target)
        val jump = AppLog.log.recentRecords()
            .filterIsInstance<LogRecord.Event>()
            .single { it.name == "ui.occur.jump" }
        assertEquals(mapOf("line" to "4"), jump.attributes)
        assertTrue(AppLog.log.recentRecords().none { it.toString().contains("child body") })
    }

    @Test
    fun editorJump_navigatesToTheMatchLine() = runTest {
        val registry = BufferRegistry()
        val viewModel = viewModel(registry)
        registry.setOccur(snapshot(view = BufferView.EDITOR, revision = null))
        advanceUntilIdle()

        var target: Screen? = null
        viewModel.jumpTo(match()) { target = it }
        advanceUntilIdle()

        assertEquals(Screen.Editor("home.org", initialStartLine = 1), target)
    }

    @Test
    fun killedSourceBuffer_jumpStillNavigates_fileReopens() = runTest {
        val registry = BufferRegistry()
        val repository = FakeOutlineRepository(lines = nestedLines)
        val viewModel = viewModel(registry, repository)
        registry.touch("home.org", BufferView.OUTLINE)
        registry.setOccur(snapshot(matches = listOf(match(line = 4, text = "child body"))))
        advanceUntilIdle()
        registry.kill("home.org")

        var target: Screen? = null
        viewModel.jumpTo(match(line = 4, text = "child body")) { target = it }
        advanceUntilIdle()

        // FR-O6 default: the pushed outline reopens the file at the owner
        // (scroll-only, initialFocus=false — FR-O4 ред. M54 dogfood, T-242).
        assertEquals(Screen.Outline("home.org", initialStartLine = 3, initialFocus = false), target)
    }

    @Test
    fun emptySlot_jumpIsANoOp() = runTest {
        val registry = BufferRegistry()
        val viewModel = viewModel(registry)
        advanceUntilIdle()

        var target: Screen? = null
        viewModel.jumpTo(match()) { target = it }
        advanceUntilIdle()

        assertNull(target)
    }
}