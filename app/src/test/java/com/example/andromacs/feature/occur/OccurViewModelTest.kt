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
import com.example.andromacs.core.parser.OutlineFocus
import com.example.andromacs.core.parser.SearchHighlightSpan
import com.example.andromacs.feature.buffer.BufferListModel
import com.example.andromacs.feature.buffer.BufferRegistry
import com.example.andromacs.feature.buffer.BufferView
import com.example.andromacs.feature.buffer.OccurSnapshot
import com.example.andromacs.feature.editor.EditorDocumentRepository
import com.example.andromacs.feature.editor.EditorLoadResult
import com.example.andromacs.feature.editor.EditorSaveRepository
import com.example.andromacs.feature.editor.EditorState
import com.example.andromacs.feature.editor.EditorViewModel
import com.example.andromacs.feature.editor.OrgDocumentRepository
import com.example.andromacs.feature.editor.OrgDocumentErrorReason
import com.example.andromacs.feature.editor.NarrowingSession
import com.example.andromacs.feature.editor.OrgDocumentLoadResult
import com.example.andromacs.ui.navigation.Screen
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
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

    private class FakeOrgDocumentRepository(
        var revision: Long? = 5L,
        private val lines: List<String> = emptyList(),
    ) : OrgDocumentRepository {
        override suspend fun load(relativePath: String): OrgDocumentLoadResult =
            OrgDocumentLoadResult.Loaded(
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
        view: BufferView = BufferView.EDITOR,
        revision: Long? = 5L,
        matches: List<OccurMatch> = listOf(match()),
    ) = OccurSnapshot("home.org", view, "body", matches, truncated = false, sourceRevision = revision)

    private fun viewModel(
        registry: BufferRegistry,
        repository: OrgDocumentRepository? = FakeOrgDocumentRepository(),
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
        val repository = FakeOrgDocumentRepository(revision = 5L)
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
    fun jump_navigatesToTheExactLine_andJournalsTheLineOnly() = runTest {
        AppLog.install(EventLog())
        val registry = BufferRegistry()
        val repository = FakeOrgDocumentRepository(lines = nestedLines)
        val viewModel = viewModel(registry, repository)
        registry.setOccur(snapshot(matches = listOf(match(line = 4, text = "child body"))))
        advanceUntilIdle()

        var target: Screen? = null
        viewModel.jumpTo(match(line = 4, text = "child body")) { target = it }
        advanceUntilIdle()

        // FR-O4 ред. M54 dogfood (T-242): scroll-only, initialFocus=false.
        assertEquals(Screen.Editor("home.org", initialStartLine = 4, initialFocus = false), target)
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
        val repository = FakeOrgDocumentRepository(lines = nestedLines)
        val viewModel = viewModel(registry, repository)
        registry.touch("home.org")
        registry.setOccur(snapshot(matches = listOf(match(line = 4, text = "child body"))))
        advanceUntilIdle()
        registry.kill("home.org")

        var target: Screen? = null
        viewModel.jumpTo(match(line = 4, text = "child body")) { target = it }
        advanceUntilIdle()

        // FR-O6 default: the pushed outline reopens the file at the owner
        // (scroll-only, initialFocus=false — FR-O4 ред. M54 dogfood, T-242).
        assertEquals(Screen.Editor("home.org", initialStartLine = 4, initialFocus = false), target)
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

    // --- occur-edit state (S-065 FR-1/FR-6/FR-7, T-367) -----------------------

    @Test
    fun enterEdit_createsStateAtTheGivenPoint() = runTest {
        val registry = BufferRegistry()
        val viewModel = viewModel(registry)
        registry.setOccur(snapshot(matches = listOf(match(line = 1, text = "top body"), match(line = 3, text = "child body"))))
        advanceUntilIdle()

        assertTrue(viewModel.enterEdit(pointLine = 3, pointColumn = 2))
        val state = viewModel.editState.value
        assertTrue(state != null)
        assertEquals(3, state!!.pointLine)
        assertEquals(2, state.pointColumn)
        assertFalse(state.isDirty)
        assertEquals(listOf("top body", "child body"), state.texts)
    }

    @Test
    fun enterEdit_clampsColumnToTheLineLength() = runTest {
        val registry = BufferRegistry()
        val viewModel = viewModel(registry)
        registry.setOccur(snapshot())
        advanceUntilIdle()

        assertTrue(viewModel.enterEdit(pointLine = 1, pointColumn = 99))
        assertEquals(4, viewModel.editState.value!!.pointColumn) // "body".length
    }

    @Test
    fun enterEdit_noSnapshotOrEmptyMatches_isFalse() = runTest {
        val registry = BufferRegistry()
        val viewModel = viewModel(registry)
        advanceUntilIdle()
        assertFalse(viewModel.enterEdit(null, 0))

        registry.setOccur(snapshot(matches = emptyList()))
        advanceUntilIdle()
        assertFalse(viewModel.enterEdit(null, 0))
        assertNull(viewModel.editState.value)
    }

    @Test
    fun enterEdit_twice_doesNotResetEdits() = runTest {
        val registry = BufferRegistry()
        val viewModel = viewModel(registry)
        registry.setOccur(snapshot())
        advanceUntilIdle()
        assertTrue(viewModel.enterEdit(1, 0))
        viewModel.updateEdit(viewModel.editState.value!!.insert("X"))

        assertFalse(viewModel.enterEdit(1, 0))
        assertEquals("Xbody", viewModel.editState.value!!.currentText(1))
    }

    @Test
    fun updateEdit_publishesTheCoreOperation() = runTest {
        val registry = BufferRegistry()
        val viewModel = viewModel(registry)
        registry.setOccur(snapshot())
        advanceUntilIdle()
        viewModel.enterEdit(1, 0)

        viewModel.updateEdit(viewModel.editState.value!!.insert("X"))
        assertEquals("Xbody", viewModel.editState.value!!.currentText(1))
        assertEquals(setOf(1), viewModel.editState.value!!.dirtyLines)

        // Вне edit-режима публикация игнорируется (режим — владелец).
        val stale = viewModel.editState.value!!
        viewModel.abortEdit()
        viewModel.updateEdit(stale)
        assertNull(viewModel.editState.value)
    }

    @Test
    fun abortEdit_discardsAndJournalsTheCount() = runTest {
        AppLog.install(EventLog())
        val registry = BufferRegistry()
        val viewModel = viewModel(registry)
        registry.setOccur(snapshot(matches = listOf(match(line = 1), match(line = 3, text = "child body"))))
        advanceUntilIdle()
        viewModel.enterEdit(1, 0)
        viewModel.updateEdit(viewModel.editState.value!!.insert("X"))
        viewModel.updateEdit(viewModel.editState.value!!.withPoint(3, 0).insert("Y"))

        assertEquals(2, viewModel.abortEdit())
        assertNull(viewModel.editState.value)
        val abort = AppLog.log.recentRecords()
            .filterIsInstance<LogRecord.Event>()
            .single { it.name == "ui.occur.edit_abort" }
        assertEquals(mapOf("discarded" to "2"), abort.attributes)
    }

    @Test
    fun abortEdit_withoutEdits_exitsWithZero() = runTest {
        val registry = BufferRegistry()
        val viewModel = viewModel(registry)
        registry.setOccur(snapshot())
        advanceUntilIdle()
        viewModel.enterEdit(1, 0)

        assertEquals(0, viewModel.abortEdit())
        assertNull(viewModel.editState.value)
    }

    // --- occur-edit apply (S-065 FR-5/FR-7, T-368) ---------------------------

    private val sourceText = "* Task one\nbody alpha\n* Task two\nbody beta\n"

    /** Outline repository fake: `rawText` is the rescan corpus, [revision] the token. */
    private class FakeSourceRepository(
        var text: String,
        var revision: Long? = 5L,
    ) : OrgDocumentRepository {
        var failLoad = false

        override suspend fun load(relativePath: String): OrgDocumentLoadResult =
            if (failLoad) {
                OrgDocumentLoadResult.Failure(OrgDocumentErrorReason.READ_ERROR, "boom")
            } else {
                OrgDocumentLoadResult.Loaded(
                    document = TestDocuments.parse(text.lines(), relativePath),
                    rawText = text,
                )
            }

        override suspend fun revision(relativePath: String): Long? = revision
    }

    /** File-path source fake: the «mirror» bytes + one recorded write. */
    private class FakeFileStore(var bytes: ByteArray) : OccurEditFileStore {
        var fresh = true
        var reads = 0
            private set
        var writes = 0
            private set
        var lastBytes: ByteArray? = null
            private set

        override suspend fun read(path: String): OccurFileSource? {
            reads++
            return OccurFileSource(bytes, fresh)
        }

        override suspend fun write(path: String, bytes: ByteArray): SaveOutcome {
            writes++
            lastBytes = bytes
            this.bytes = bytes
            return SaveOutcome.Saved(
                SaveSuccess(path, FileFingerprint.of(bytes), revision = 6L, usedFallback = false),
            )
        }
    }

    /** Snapshot of `body` over [text] as the launcher would publish it (lines 1 and 3). */
    private fun scanOf(
        text: String = sourceText,
        view: BufferView = BufferView.EDITOR,
        revision: Long? = 5L,
        editCount: Long? = null,
    ): OccurSnapshot {
        val lines = text.lines()
        val body = { line: Int -> "body" in lines[line] }
        val matches = lines.indices.filter(body).map { line ->
            val start = lines[line].indexOf("body")
            OccurMatch(line, lines[line], listOf(SearchHighlightSpan(start, start + 4)))
        }
        return OccurSnapshot(
            sourcePath = "home.org",
            sourceView = view,
            query = "body",
            matches = matches,
            truncated = false,
            sourceRevision = revision,
            sourceEditCount = editCount,
        )
    }

    private fun TestScope.liveEditor(
        registry: BufferRegistry,
        text: String,
        narrowingSession: NarrowingSession = NarrowingSession(),
    ): EditorViewModel {
        val editor = EditorViewModel(
            relativePath = "home.org",
            repository = FakeEditorRepository(text),
            saveRepository = FakeSaveRepository(),
            narrowingSession = narrowingSession,
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            bufferRegistry = registry,
        )
        editor.load()
        advanceUntilIdle()
        registry.attachEditor("home.org", editor)
        return editor
    }

    private fun applyEvents(): List<LogRecord.Event> = AppLog.log.recentRecords()
        .filterIsInstance<LogRecord.Event>()
        .filter { it.name == "ui.occur.edit_apply" }

    @Test
    fun ceaseEdit_withoutDirty_justExits_andJournalsZero() = runTest {
        AppLog.install(EventLog())
        val registry = BufferRegistry()
        val viewModel = viewModel(registry)
        registry.setOccur(scanOf())
        advanceUntilIdle()
        val shown = registry.occur.value
        viewModel.enterEdit(1, 0)

        viewModel.ceaseEdit()
        advanceUntilIdle()

        // §8: «C-c C-c без dirty — просто выход» — без apply и уведомления.
        assertNull(viewModel.editState.value)
        assertNull(viewModel.notice.value)
        assertSame(shown, registry.occur.value)
        assertEquals(listOf(mapOf("applied" to "0")), applyEvents().map { it.attributes })
    }

    @Test
    fun ceaseEdit_appliesToTheFile_replacesTheSnapshotAndNotifies() = runTest {
        AppLog.install(EventLog())
        val registry = BufferRegistry()
        val store = FakeFileStore(sourceText.toByteArray())
        val viewModel = OccurViewModel(
            registry,
            FakeSourceRepository(sourceText),
            UnconfinedTestDispatcher(testScheduler),
            store,
        )
        registry.setOccur(scanOf())
        advanceUntilIdle()
        viewModel.enterEdit(1, 0)
        viewModel.updateEdit(viewModel.editState.value!!.insert("X"))
        viewModel.updateEdit(viewModel.editState.value!!.withPoint(3, 0).insert("note "))

        viewModel.ceaseEdit()
        advanceUntilIdle()

        // Read-only again; ONE write carrying both lines.
        assertNull(viewModel.editState.value)
        assertEquals(1, store.writes)
        assertEquals(
            "* Task one\nXbody alpha\n* Task two\nnote body beta\n",
            String(store.lastBytes!!),
        )
        // The slot shows the applied texts with rescanned spans and the new
        // revision; the screen learns the result from the notice.
        val updated = registry.occur.value!!
        assertEquals(listOf("Xbody alpha", "note body beta"), updated.matches.map { it.text })
        assertEquals(listOf(SearchHighlightSpan(1, 5)), updated.matches[0].spans)
        assertEquals(listOf(SearchHighlightSpan(5, 9)), updated.matches[1].spans)
        assertEquals(6L, updated.sourceRevision)
        assertEquals(BufferView.EDITOR, updated.sourceView)
        assertEquals(OccurEditEvent.Applied(2, toBuffer = false), viewModel.notice.value!!.event)
        assertEquals(listOf(mapOf("applied" to "2")), applyEvents().map { it.attributes })
        viewModel.dismissNotice()
        assertNull(viewModel.notice.value)
    }

    @Test
    fun ceaseEdit_refusedByRevision_rescansExitsAndNotifies() = runTest {
        AppLog.install(EventLog())
        val registry = BufferRegistry()
        // The source changed externally AFTER the scan: a line was inserted.
        val changed = "* Task one\ninserted\nbody alpha\n* Task two\nbody beta\n"
        val repository = FakeSourceRepository(changed, revision = 6L)
        val store = FakeFileStore(changed.toByteArray())
        val viewModel = OccurViewModel(registry, repository, UnconfinedTestDispatcher(testScheduler), store)
        registry.setOccur(scanOf())
        advanceUntilIdle()
        viewModel.enterEdit(1, 0)
        viewModel.updateEdit(viewModel.editState.value!!.insert("X"))

        viewModel.ceaseEdit()
        advanceUntilIdle()

        // Whole package dropped: nothing written, the source keeps the line.
        assertEquals(0, store.reads)
        assertEquals(0, store.writes)
        assertNull(viewModel.editState.value)
        assertEquals(
            OccurEditEvent.Refused(OccurApplyRefusal.SOURCE_REVISION_CHANGED),
            viewModel.notice.value!!.event,
        )
        assertEquals(
            listOf(mapOf("refused" to "source_revision_changed")),
            applyEvents().map { it.attributes },
        )
        // ред. F-4: read-only occur with the RESCANNED snapshot — the line
        // numbers follow the external insertion, the revision is the new one.
        val rescanned = registry.occur.value!!
        assertEquals(listOf(2, 4), rescanned.matches.map { it.line })
        assertEquals("body alpha", rescanned.matches[0].text)
        assertEquals(6L, rescanned.sourceRevision)
        assertFalse(rescanned.stale)
    }

    @Test
    fun ceaseEdit_refusedWithUnreadableSource_marksTheSnapshotStale() = runTest {
        AppLog.install(EventLog())
        val registry = BufferRegistry()
        val repository = FakeSourceRepository(sourceText).apply { failLoad = true }
        // The mirrored dirty line differs from the snapshot: the guard refuses.
        val store = FakeFileStore("* Task one\nbody changed\n* Task two\nbody beta\n".toByteArray())
        val viewModel = OccurViewModel(registry, repository, UnconfinedTestDispatcher(testScheduler), store)
        registry.setOccur(scanOf())
        advanceUntilIdle()
        viewModel.enterEdit(1, 0)
        viewModel.updateEdit(viewModel.editState.value!!.insert("X"))

        viewModel.ceaseEdit()
        advanceUntilIdle()

        assertEquals(0, store.writes)
        assertEquals(
            OccurEditEvent.Refused(OccurApplyRefusal.LINE_CHANGED),
            viewModel.notice.value!!.event,
        )
        // The rescan could not read the source: the previous rows stay and
        // the stale banner explains it (the revision alone would not).
        val marked = registry.occur.value!!
        assertTrue(marked.stale)
        assertEquals(listOf(1, 3), marked.matches.map { it.line })
        assertEquals(5L, marked.sourceRevision)
        val state = viewModel.state.value
        assertTrue(state is OccurUiState.Ready && state.stale)
    }

    @Test
    fun ceaseEdit_withoutAFileStore_refusesAsUnavailable() = runTest {
        AppLog.install(EventLog())
        val registry = BufferRegistry()
        // Direct calls/tests without a store: only the buffer path can apply.
        val viewModel = OccurViewModel(registry, FakeSourceRepository(sourceText), UnconfinedTestDispatcher(testScheduler))
        registry.setOccur(scanOf())
        advanceUntilIdle()
        viewModel.enterEdit(1, 0)
        viewModel.updateEdit(viewModel.editState.value!!.insert("X"))

        viewModel.ceaseEdit()
        advanceUntilIdle()

        assertNull(viewModel.editState.value)
        assertEquals(
            OccurEditEvent.Refused(OccurApplyRefusal.SOURCE_UNAVAILABLE),
            viewModel.notice.value!!.event,
        )
        assertEquals("body alpha", registry.occur.value!!.matches[0].text)
    }

    @Test
    fun ceaseEdit_appliesToTheLiveEditorBuffer_andTheNextCycleIsNotStale() = runTest {
        AppLog.install(EventLog())
        val registry = BufferRegistry()
        val editor = liveEditor(registry, sourceText)
        editor.onTextChanged("* Task one EDIT\nbody alpha\n* Task two\nbody beta\n")
        val store = FakeFileStore(sourceText.toByteArray())
        val viewModel = OccurViewModel(registry, FakeSourceRepository(sourceText), UnconfinedTestDispatcher(testScheduler), store)
        registry.setOccur(scanOf(view = BufferView.EDITOR, revision = null, editCount = editor.editCount))
        advanceUntilIdle()
        viewModel.enterEdit(1, 0)
        viewModel.updateEdit(viewModel.editState.value!!.insert("X"))

        viewModel.ceaseEdit()
        advanceUntilIdle()

        // The buffer is the target: dirty, the FILE is not written.
        assertEquals(0, store.writes)
        assertEquals(
            "* Task one EDIT\nXbody alpha\n* Task two\nbody beta\n",
            editor.bufferText(),
        )
        assertTrue(editor.isDirty)
        assertEquals(OccurEditEvent.Applied(1, toBuffer = true), viewModel.notice.value!!.event)
        val updated = registry.occur.value!!
        assertEquals(BufferView.EDITOR, updated.sourceView)
        assertNull(updated.sourceRevision)
        assertEquals(editor.editCount, updated.sourceEditCount)

        // ред. F-5: the second cycle over the updated snapshot is not stale.
        viewModel.dismissNotice()
        viewModel.enterEdit(3, 0)
        viewModel.updateEdit(viewModel.editState.value!!.insert("note "))
        viewModel.ceaseEdit()
        advanceUntilIdle()

        assertEquals(OccurEditEvent.Applied(1, toBuffer = true), viewModel.notice.value!!.event)
        assertEquals(
            "* Task one EDIT\nXbody alpha\n* Task two\nnote body beta\n",
            editor.bufferText(),
        )
    }

    @Test
    fun ceaseEdit_editorBufferEditedAfterTheScan_isRefusedByTheCounter() = runTest {
        AppLog.install(EventLog())
        val registry = BufferRegistry()
        val editor = liveEditor(registry, sourceText)
        val viewModel = OccurViewModel(registry, FakeSourceRepository(sourceText), UnconfinedTestDispatcher(testScheduler))
        registry.setOccur(scanOf(view = BufferView.EDITOR, revision = null, editCount = editor.editCount))
        advanceUntilIdle()
        viewModel.enterEdit(1, 0)
        viewModel.updateEdit(viewModel.editState.value!!.insert("X"))
        // A later edit of the buffer outside the dirty lines.
        editor.onTextChanged("* Task one LATER\nbody alpha\n* Task two\nbody beta\n")

        viewModel.ceaseEdit()
        advanceUntilIdle()

        assertEquals(
            OccurEditEvent.Refused(OccurApplyRefusal.BUFFER_EDITED),
            viewModel.notice.value!!.event,
        )
        assertEquals("body alpha", (editor.state.value as EditorState.Loaded).buffer.lines[1])
        // The rescan reads the LIVE buffer (the source of an editor scan).
        val rescanned = registry.occur.value!!
        assertEquals(editor.editCount, rescanned.sourceEditCount)
        assertNull(rescanned.sourceRevision)
    }

    @Test
    fun ceaseEdit_partialNarrowing_postRefusalRescanStillExcludesHiddenTail() = runTest {
        AppLog.install(EventLog())
        val session = NarrowingSession().apply {
            setFocus(
                "home.org",
                OutlineFocus(title = "B", level = 1, startLine = 1),
                1..2,
            )
        }
        val registry = BufferRegistry()
        val editor = liveEditor(registry, "* A\n* B\nbody\n* C HIDDEN\n", session)
        editor.yank(13, interprogramPaste = "rowA")
        assertEquals(17, editor.narrowingState.value.endOffset)
        val viewModel = OccurViewModel(
            registry,
            FakeSourceRepository(editor.bufferText()),
            UnconfinedTestDispatcher(testScheduler),
        )
        registry.setOccur(
            OccurSnapshot(
                sourcePath = "home.org",
                sourceView = BufferView.EDITOR,
                query = "rowA|HIDDEN",
                matches = listOf(
                    OccurMatch(
                        line = 3,
                        text = "rowA",
                        spans = listOf(SearchHighlightSpan(0, 4)),
                        sourceText = "rowA* C HIDDEN",
                    ),
                ),
                truncated = false,
                sourceRevision = null,
                // Force BUFFER_EDITED: the post-refusal path rescans the SAME
                // live buffer without applying the edit-session text.
                sourceEditCount = editor.editCount - 1,
                scanStart = 1,
                scanEndExclusive = 4,
                scanEndOffset = 17,
            ),
        )
        advanceUntilIdle()
        viewModel.enterEdit(3, 0)
        viewModel.updateEdit(viewModel.editState.value!!.insert("X"))

        viewModel.ceaseEdit()
        advanceUntilIdle()

        assertEquals(
            OccurEditEvent.Refused(OccurApplyRefusal.BUFFER_EDITED),
            viewModel.notice.value!!.event,
        )
        val match = registry.occur.value!!.matches.single()
        assertEquals("rowA", match.text)
        assertEquals("rowA* C HIDDEN", match.sourceText)
        assertEquals(listOf(SearchHighlightSpan(0, 4)), match.spans)
        assertEquals(17, registry.occur.value!!.scanEndOffset)
    }

    @Test
    fun ceaseEdit_partialNarrowing_postRefusalRescanUsesCurrentEgv() = runTest {
        val session = NarrowingSession().apply {
            setFocus("home.org", OutlineFocus(title = "B", level = 1, startLine = 1), 1..2)
        }
        val registry = BufferRegistry()
        val editor = liveEditor(registry, "* A\n* B\nbody\n* C HIDDEN\n", session)
        editor.yank(13, interprogramPaste = "rowA")
        val viewModel = OccurViewModel(
            registry,
            FakeSourceRepository(editor.bufferText()),
            UnconfinedTestDispatcher(testScheduler),
        )
        registry.setOccur(
            OccurSnapshot(
                sourcePath = "home.org",
                sourceView = BufferView.EDITOR,
                query = "rowA|\\* C",
                matches = listOf(
                    OccurMatch(
                        line = 3,
                        text = "rowA",
                        spans = listOf(SearchHighlightSpan(0, 4)),
                        sourceText = "rowA* C HIDDEN",
                    ),
                ),
                truncated = false,
                sourceRevision = null,
                sourceEditCount = editor.editCount,
                scanStart = 1,
                scanEndExclusive = 4,
                scanEndOffset = 17,
            ),
        )
        advanceUntilIdle()
        viewModel.enterEdit(3, 0)
        viewModel.updateEdit(viewModel.editState.value!!.insert("X"))

        // Real deletion before EGV: current EGV=13, stale scan EGV=17 would
        // expose four chars of the hidden suffix after the new line start.
        editor.onTextChanged("* B\n\nrowA")
        assertEquals(13, editor.narrowingState.value.endOffset)
        viewModel.ceaseEdit()
        advanceUntilIdle()

        assertEquals(
            OccurEditEvent.Refused(OccurApplyRefusal.BUFFER_EDITED),
            viewModel.notice.value!!.event,
        )
        val refreshed = registry.occur.value!!
        assertEquals("rowA", refreshed.matches.single().text)
        assertEquals(listOf(SearchHighlightSpan(0, 4)), refreshed.matches.single().spans)
        assertEquals(13, refreshed.scanEndOffset)
    }

    @Test
    fun ceaseEdit_whileAnApplyIsInFlight_isInert() = runTest {
        AppLog.install(EventLog())
        val registry = BufferRegistry()
        val store = FakeFileStore(sourceText.toByteArray())
        // A non-eager IO dispatcher keeps the apply in flight.
        val viewModel = OccurViewModel(registry, FakeSourceRepository(sourceText), StandardTestDispatcher(testScheduler), store)
        registry.setOccur(scanOf())
        advanceUntilIdle()
        viewModel.enterEdit(1, 0)
        viewModel.updateEdit(viewModel.editState.value!!.insert("X"))

        viewModel.ceaseEdit()
        // In flight: the mode is still alive, further input is ignored.
        assertEquals("Xbody alpha", viewModel.editState.value!!.currentText(1))
        viewModel.updateEdit(viewModel.editState.value!!.insert("Y"))
        // Инертный abort отличим от «отброшено 0 строк» (ревью M86, находка 5).
        assertNull(viewModel.abortEdit())
        viewModel.ceaseEdit()
        assertEquals("Xbody alpha", viewModel.editState.value!!.currentText(1))

        advanceUntilIdle()

        assertEquals(1, store.writes)
        assertNull(viewModel.editState.value)
        assertEquals(OccurEditEvent.Applied(1, toBuffer = false), viewModel.notice.value!!.event)
        assertEquals(1, applyEvents().size)
    }

    @Test
    fun leaveDuringAnApply_updatesTheSlotSilently() = runTest {
        AppLog.install(EventLog())
        val registry = BufferRegistry()
        val store = FakeFileStore(sourceText.toByteArray())
        val viewModel = OccurViewModel(registry, FakeSourceRepository(sourceText), StandardTestDispatcher(testScheduler), store)
        registry.setOccur(scanOf())
        advanceUntilIdle()
        viewModel.enterEdit(1, 0)
        viewModel.updateEdit(viewModel.editState.value!!.insert("X"))
        viewModel.ceaseEdit()

        // FR-7: the screen is left while the write is in flight.
        viewModel.discardEditsOnLeave()
        advanceUntilIdle()

        // The source changed — the slot shows it; no stale message on return.
        assertEquals(1, store.writes)
        assertEquals("Xbody alpha", registry.occur.value!!.matches[0].text)
        assertNull(viewModel.notice.value)
        assertNull(viewModel.editState.value)
    }

    // --- ревью M86: гонки полёта и причины отказов --------------------------------

    @Test
    fun leaveDuringThePostRefusalRescan_dropsTheNotice() = runTest {
        AppLog.install(EventLog())
        val registry = BufferRegistry()
        val gate = CompletableDeferred<Unit>()
        val repository = object : OrgDocumentRepository {
            override suspend fun load(relativePath: String): OrgDocumentLoadResult {
                gate.await()
                return OrgDocumentLoadResult.Loaded(
                    TestDocuments.parse(sourceText.lines(), relativePath),
                    sourceText,
                )
            }

            override suspend fun revision(relativePath: String): Long? = 5L
        }
        // The file changed under the package: the content guard refuses it.
        val store = FakeFileStore("* Task one\nbody CHANGED\n* Task two\nbody beta\n".toByteArray())
        val viewModel = OccurViewModel(registry, repository, UnconfinedTestDispatcher(testScheduler), store)
        registry.setOccur(scanOf())
        advanceUntilIdle()
        viewModel.enterEdit(1, 0)
        viewModel.updateEdit(viewModel.editState.value!!.insert("X"))

        viewModel.ceaseEdit()
        advanceUntilIdle() // refused; the rescan is parked on the gate
        viewModel.discardEditsOnLeave() // the user left *Occur*
        gate.complete(Unit)
        advanceUntilIdle()

        assertNull(viewModel.notice.value)
        assertNull(viewModel.editState.value)
    }

    @Test
    fun ceaseEdit_failingRevisionRead_isRefusedAsUnavailable_notAsAWriteError() = runTest {
        AppLog.install(EventLog())
        val registry = BufferRegistry()
        val repository = object : OrgDocumentRepository {
            override suspend fun load(relativePath: String): OrgDocumentLoadResult =
                OrgDocumentLoadResult.Loaded(TestDocuments.parse(sourceText.lines(), relativePath), sourceText)

            override suspend fun revision(relativePath: String): Long? =
                throw java.io.IOException("manifest unreadable")
        }
        val store = FakeFileStore(sourceText.toByteArray())
        val viewModel = OccurViewModel(registry, repository, UnconfinedTestDispatcher(testScheduler), store)
        registry.setOccur(scanOf())
        advanceUntilIdle()
        viewModel.enterEdit(1, 0)
        viewModel.updateEdit(viewModel.editState.value!!.insert("X"))

        viewModel.ceaseEdit()
        advanceUntilIdle()

        assertEquals(OccurEditEvent.Refused(OccurApplyRefusal.SOURCE_UNAVAILABLE), viewModel.notice.value!!.event)
        assertEquals(0, store.writes)
        assertEquals(mapOf("refused" to "source_unavailable"), applyEvents().single().attributes)
    }

    @Test
    fun ceaseEdit_throwingWrite_isRefusedAsAWriteError() = runTest {
        AppLog.install(EventLog())
        val registry = BufferRegistry()
        val store = object : OccurEditFileStore {
            override suspend fun read(path: String): OccurFileSource? = OccurFileSource(sourceText.toByteArray(), fresh = true)
            override suspend fun write(path: String, bytes: ByteArray): SaveOutcome =
                throw java.io.IOException("disk full")
        }
        val viewModel = OccurViewModel(registry, FakeSourceRepository(sourceText), UnconfinedTestDispatcher(testScheduler), store)
        registry.setOccur(scanOf())
        advanceUntilIdle()
        viewModel.enterEdit(1, 0)
        viewModel.updateEdit(viewModel.editState.value!!.insert("X"))

        viewModel.ceaseEdit()
        advanceUntilIdle()

        assertEquals(OccurEditEvent.Refused(OccurApplyRefusal.SAVE_ERROR), viewModel.notice.value!!.event)
        assertEquals(mapOf("refused" to "save_error"), applyEvents().single().attributes)
        assertNull(viewModel.editState.value)
    }

    private fun EditorViewModel.bufferText(): String =
        (state.value as EditorState.Loaded).buffer.editableText()

    @Test
    fun newOccurRun_discardsEdits() = runTest {
        val registry = BufferRegistry()
        val viewModel = viewModel(registry)
        registry.setOccur(snapshot())
        advanceUntilIdle()
        viewModel.enterEdit(1, 0)
        viewModel.updateEdit(viewModel.editState.value!!.insert("X"))

        // FR-7: новый запуск occur — снапшот заменён (изменившиеся матчи).
        registry.setOccur(snapshot(matches = listOf(match(line = 3, text = "child body"))))
        advanceUntilIdle()
        assertNull(viewModel.editState.value)
    }

    @Test
    fun equalSnapshotReplacement_isConflatedByStateFlow_editsStay() = runTest {
        // Нюанс T-367: StateFlow сливает РАВНЫЕ значения — повторный setOccur
        // с идентичным содержимым не эмиссит, коллектор идентичности его не
        // видит. Через UI недостижимо: новый запуск occur выполняется с
        // другого экрана (уход с occur-экрана отбрасывает правки, FR-7
        // discardEditsOnLeave); kill слота эмиссит null. Поведение зафиксировано.
        val registry = BufferRegistry()
        val viewModel = viewModel(registry)
        registry.setOccur(snapshot())
        advanceUntilIdle()
        viewModel.enterEdit(1, 0)
        viewModel.updateEdit(viewModel.editState.value!!.insert("X"))

        registry.setOccur(snapshot()) // равный снапшот — нет эмиссии
        advanceUntilIdle()
        assertEquals("Xbody", viewModel.editState.value!!.currentText(1))
    }

    @Test
    fun killOccur_discardsEdits() = runTest {
        val registry = BufferRegistry()
        val viewModel = viewModel(registry)
        registry.setOccur(snapshot())
        advanceUntilIdle()
        viewModel.enterEdit(1, 0)

        registry.kill(BufferListModel.OCCUR_PATH)
        advanceUntilIdle()
        assertNull(viewModel.editState.value)
    }

    @Test
    fun refresh_sameSnapshotInstance_keepsEdits() = runTest {
        // Повторный probe (вход на экран/refresh) НЕ отбрасывает правки:
        // снапшот тот же инстанс (FR-7 — только новый запуск/уход).
        val registry = BufferRegistry()
        val viewModel = viewModel(registry)
        registry.setOccur(snapshot())
        advanceUntilIdle()
        viewModel.enterEdit(1, 0)
        viewModel.updateEdit(viewModel.editState.value!!.insert("X"))

        viewModel.refresh()
        advanceUntilIdle()
        assertEquals("Xbody", viewModel.editState.value!!.currentText(1))
    }

    @Test
    fun discardEditsOnLeave_clearsSilently() = runTest {
        AppLog.install(EventLog())
        val registry = BufferRegistry()
        val viewModel = viewModel(registry)
        registry.setOccur(snapshot())
        advanceUntilIdle()
        viewModel.enterEdit(1, 0)
        viewModel.updateEdit(viewModel.editState.value!!.insert("X"))

        viewModel.discardEditsOnLeave()
        assertNull(viewModel.editState.value)
        // Lifecycle-отброс не журналируется как abort (это не команда).
        assertTrue(AppLog.log.recentRecords().none { it.toString().contains("edit_abort") })
    }
}