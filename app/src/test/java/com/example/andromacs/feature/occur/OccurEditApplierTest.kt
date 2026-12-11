package com.example.andromacs.feature.occur

import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.editor.EditorWindow
import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.save.ConflictOutcome
import com.example.andromacs.core.io.save.ConflictResolution
import com.example.andromacs.core.io.save.SaveConflict
import com.example.andromacs.core.io.save.SaveErrorCode
import com.example.andromacs.core.io.save.SaveOutcome
import com.example.andromacs.core.io.save.SaveSuccess
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.parser.OccurMatch
import com.example.andromacs.core.parser.OccurScan
import com.example.andromacs.core.parser.OccurScanResult
import com.example.andromacs.core.parser.OutlineFocus
import com.example.andromacs.core.parser.SearchHighlightSpan
import com.example.andromacs.feature.buffer.BufferRegistry
import com.example.andromacs.feature.buffer.BufferView
import com.example.andromacs.feature.buffer.OccurSnapshot
import com.example.andromacs.feature.editor.EditorDocumentRepository
import com.example.andromacs.feature.editor.EditorLoadResult
import com.example.andromacs.feature.editor.EditorSaveRepository
import com.example.andromacs.feature.editor.EditorState
import com.example.andromacs.feature.editor.EditorViewModel
import com.example.andromacs.feature.outline.NarrowingSession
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * S-065 FR-5, TC-4 (T-368): apply of an occur-edit package — target
 * resolution (live editor buffer / mirror file / unavailable), the stale
 * tokens (file revision, buffer edit counter — incl. the external line
 * insertion of duplicates), the all-or-nothing content guard, one
 * save-pipeline write, the rescanned spans and the metadata after success
 * (ред. F-5: the updated snapshot passes the tokens again).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class OccurEditApplierTest {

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

    private class FakeEditorRepository(private val text: String) : EditorDocumentRepository {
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

    /** Fake of the file-path source: the bytes the mirror «holds» + one write. */
    private class FakeFileStore(
        var bytes: ByteArray? = null,
        var fresh: Boolean = true,
        var outcome: SaveOutcome? = null,
    ) : OccurEditFileStore {
        var reads = 0
            private set
        var writes = 0
            private set
        var lastPath: String? = null
            private set
        var lastBytes: ByteArray? = null
            private set

        override suspend fun read(path: String): OccurFileSource? {
            reads++
            return bytes?.let { OccurFileSource(it, fresh) }
        }

        override suspend fun write(path: String, bytes: ByteArray): SaveOutcome {
            writes++
            lastPath = path
            lastBytes = bytes
            this.bytes = bytes
            return outcome ?: SaveOutcome.Saved(
                SaveSuccess(path, FileFingerprint.of(bytes), revision = 6L, usedFallback = false),
            )
        }
    }

    // CRLF + BOM: bytes outside the dirty lines must survive byte-for-byte.
    private val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
    private val sourceLines = listOf("* Task one", "body alpha", "* Task two", "body beta")
    private val sourceText = sourceLines.joinToString("\r\n") + "\r\n"
    private val sourceBytes: ByteArray = bom + sourceText.toByteArray()

    private fun match(line: Int, text: String = sourceLines[line]) =
        OccurMatch(line, text, listOf(SearchHighlightSpan(0, 4)))

    private fun snapshot(
        view: BufferView = BufferView.OUTLINE,
        revision: Long? = 5L,
        editCount: Long? = null,
    ) = OccurSnapshot(
        sourcePath = "home.org",
        sourceView = view,
        query = "body",
        matches = listOf(match(1), match(3)),
        truncated = false,
        sourceRevision = revision,
        sourceEditCount = editCount,
    )

    private val edits = mapOf(1 to "body ALPHA", 3 to "note beta")

    private fun TestScope.editor(
        registry: BufferRegistry,
        text: String = sourceLines.joinToString("\n") + "\n",
    ): EditorViewModel {
        val viewModel = EditorViewModel(
            relativePath = "home.org",
            repository = FakeEditorRepository(text),
            saveRepository = FakeSaveRepository(),
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            bufferRegistry = registry,
        )
        viewModel.load()
        advanceUntilIdle()
        registry.attachEditor("home.org", viewModel)
        return viewModel
    }

    private fun TestScope.applier(
        registry: BufferRegistry,
        store: OccurEditFileStore?,
    ) = OccurEditApplier(registry, store, UnconfinedTestDispatcher(testScheduler))

    private fun EditorViewModel.buffer(): EditorBuffer =
        (state.value as EditorState.Loaded).buffer

    // --- file path -----------------------------------------------------------

    @Test
    fun `file applies as ONE write with every byte outside the dirty lines preserved`() = runTest {
        val registry = BufferRegistry()
        val store = FakeFileStore(bytes = sourceBytes)

        val outcome = applier(registry, store).apply(snapshot(), edits, currentRevision = 5L)

        val applied = outcome as OccurApplyOutcome.Applied
        assertEquals(2, applied.count)
        assertFalse(applied.toBuffer)
        assertEquals(1, store.writes)
        assertEquals("home.org", store.lastPath)
        assertTrue(
            String(store.lastBytes!!) ==
                "\uFEFF* Task one\r\nbody ALPHA\r\n* Task two\r\nnote beta\r\n",
        )
    }

    @Test
    fun `file success updates the snapshot texts spans and revision`() = runTest {
        val store = FakeFileStore(bytes = sourceBytes)

        val applied = applier(BufferRegistry(), store).apply(snapshot(), edits, 5L)
            as OccurApplyOutcome.Applied

        assertEquals(listOf("body ALPHA", "note beta"), applied.snapshot.matches.map { it.text })
        // Spans are rescanned with the same query: «note beta» no longer matches
        // and STAYS in the list with empty spans (Emacs parity, ADR-0026 п.7).
        assertEquals(listOf(SearchHighlightSpan(0, 4)), applied.snapshot.matches[0].spans)
        assertEquals(emptyList<SearchHighlightSpan>(), applied.snapshot.matches[1].spans)
        assertEquals(6L, applied.snapshot.sourceRevision)
        assertNull(applied.snapshot.sourceEditCount)
        assertEquals(BufferView.OUTLINE, applied.snapshot.sourceView)
        assertFalse(applied.snapshot.stale)
        assertEquals("body", applied.snapshot.query)
    }

    @Test
    fun `file partial narrowing preserves the hidden suffix and shifts the rescan boundary`() = runTest {
        val source = "* A\n* B\nbody\nrowA* C HIDDEN\n"
        val store = FakeFileStore(bytes = source.toByteArray())
        val scan = OccurSnapshot(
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
            sourceRevision = 5L,
            scanStart = 1,
            scanEndExclusive = 4,
            scanEndOffset = 17,
        )

        val applied = applier(BufferRegistry(), store)
            .apply(scan, mapOf(3 to "rowAX"), currentRevision = 5L) as OccurApplyOutcome.Applied

        assertEquals("* A\n* B\nbody\nrowAX* C HIDDEN\n", store.lastBytes!!.decodeToString())
        assertEquals(18, applied.snapshot.scanEndOffset)
        assertEquals("rowAX", applied.snapshot.matches.single().text)
        assertEquals("rowAX* C HIDDEN", applied.snapshot.matches.single().sourceText)
        assertEquals(listOf(SearchHighlightSpan(0, 4)), applied.snapshot.matches.single().spans)
    }

    @Test
    fun bufferPartialApply_emptyVisiblePrefix_doesNotRescanHiddenSuffix() = runTest {
        val session = NarrowingSession().apply {
            setFocus("home.org", OutlineFocus(title = "B", level = 1, startLine = 1), 1..2)
        }
        val registry = BufferRegistry()
        val editor = EditorViewModel(
            relativePath = "home.org",
            repository = FakeEditorRepository("* A\n* B\nbody\n* C HIDDEN\n"),
            saveRepository = FakeSaveRepository(),
            narrowingSession = session,
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            bufferRegistry = registry,
        )
        editor.load()
        advanceUntilIdle()
        registry.attachEditor("home.org", editor)
        editor.yank(13, interprogramPaste = "rowA")
        val scan = OccurSnapshot(
            sourcePath = "home.org",
            sourceView = BufferView.EDITOR,
            query = "rowA|\\* C",
            matches = listOf(
                OccurMatch(3, "rowA", listOf(SearchHighlightSpan(0, 4)), "rowA* C HIDDEN"),
            ),
            truncated = false,
            sourceRevision = null,
            sourceEditCount = editor.editCount,
            scanStart = 1,
            scanEndExclusive = 4,
            scanEndOffset = 17,
        )

        val applied = applier(registry, null)
            .apply(scan, mapOf(3 to ""), currentRevision = 5L) as OccurApplyOutcome.Applied
        assertEquals(EditorWindow(1, 3), editor.narrowingState.value.window)
        assertNull(editor.narrowingState.value.endOffset)

        val rescanned = OccurScan.scan(
            lines = editor.buffer().lines,
            query = scan.query,
            startIndex = applied.snapshot.scanStart,
            endIndex = applied.snapshot.scanEndExclusive,
            accessibleEndOffset = applied.snapshot.scanEndOffset,
        ) as OccurScanResult.Success

        assertTrue(rescanned.matches.isEmpty())
    }

    @Test
    fun `file revision moved is refused BEFORE the source is read - external line insertion with duplicates`() = runTest {
        // Ред. F-2: внешняя вставка строки сдвигает номера; «номер + текст» не
        // ловит дубликаты — спасает только токен ревизии.
        val registry = BufferRegistry()
        val store = FakeFileStore(
            bytes = "inserted\n* Task one\nbody alpha\n* Task two\nbody beta\n".toByteArray(),
        )

        val outcome = applier(registry, store).apply(snapshot(), edits, currentRevision = 6L)

        assertEquals(OccurApplyOutcome.Refused(OccurApplyRefusal.SOURCE_REVISION_CHANGED), outcome)
        assertEquals(0, store.reads)
        assertEquals(0, store.writes)
    }

    @Test
    fun `file line changed without a revision move is refused by the guard - nothing written`() = runTest {
        val store = FakeFileStore(
            bytes = "* Task one\r\nbody ALPHA edited elsewhere\r\n* Task two\r\nbody beta\r\n"
                .toByteArray(),
        )

        val outcome = applier(BufferRegistry(), store).apply(snapshot(), edits, 5L)

        assertEquals(OccurApplyOutcome.Refused(OccurApplyRefusal.LINE_CHANGED), outcome)
        assertEquals(0, store.writes)
    }

    @Test
    fun `file line outside the source is refused as LINE_MISSING`() = runTest {
        val store = FakeFileStore(bytes = "* Task one\r\nbody alpha\r\n".toByteArray())

        val outcome = applier(BufferRegistry(), store).apply(snapshot(), edits, 5L)

        assertEquals(OccurApplyOutcome.Refused(OccurApplyRefusal.LINE_MISSING), outcome)
        assertEquals(0, store.writes)
    }

    @Test
    fun `file mirror not fresh is refused - nothing written`() = runTest {
        val store = FakeFileStore(bytes = sourceBytes, fresh = false)

        val outcome = applier(BufferRegistry(), store).apply(snapshot(), edits, 5L)

        assertEquals(OccurApplyOutcome.Refused(OccurApplyRefusal.MIRROR_STALE), outcome)
        assertEquals(0, store.writes)
    }

    @Test
    fun `file save conflict and save error are refused`() = runTest {
        val conflict = FakeFileStore(bytes = sourceBytes)
        conflict.outcome = SaveOutcome.Conflict(
            SaveConflict("home.org", manifestFingerprint = null, externalFingerprint = FileFingerprint.of(byteArrayOf(1))),
        )
        assertEquals(
            OccurApplyOutcome.Refused(OccurApplyRefusal.CONFLICT),
            applier(BufferRegistry(), conflict).apply(snapshot(), edits, 5L),
        )

        val failing = FakeFileStore(bytes = sourceBytes)
        failing.outcome = SaveOutcome.Error(SaveErrorCode.PROVIDER_ERROR, "boom")
        assertEquals(
            OccurApplyOutcome.Refused(OccurApplyRefusal.SAVE_ERROR),
            applier(BufferRegistry(), failing).apply(snapshot(), edits, 5L),
        )
    }

    @Test
    fun `file without a revision token is refused as unavailable - nothing read`() = runTest {
        // ADR-0026 п.2: the token is unknown and there is no buffer — refuse
        // with the hint instead of writing blind.
        val store = FakeFileStore(bytes = sourceBytes)

        val outcome = applier(BufferRegistry(), store)
            .apply(snapshot(view = BufferView.EDITOR, revision = null), edits, currentRevision = 5L)

        assertEquals(OccurApplyOutcome.Refused(OccurApplyRefusal.SOURCE_UNAVAILABLE), outcome)
        assertEquals(0, store.reads)
    }

    @Test
    fun `file source missing or not wired is refused as unavailable`() = runTest {
        val missing = FakeFileStore(bytes = null)
        assertEquals(
            OccurApplyOutcome.Refused(OccurApplyRefusal.SOURCE_UNAVAILABLE),
            applier(BufferRegistry(), missing).apply(snapshot(), edits, 5L),
        )
        assertEquals(
            OccurApplyOutcome.Refused(OccurApplyRefusal.SOURCE_UNAVAILABLE),
            applier(BufferRegistry(), null).apply(snapshot(), edits, 5L),
        )
    }

    // --- buffer path ---------------------------------------------------------

    @Test
    fun `live dirty editor buffer receives the package - the file is not written`() = runTest {
        val registry = BufferRegistry()
        val editor = editor(registry)
        editor.onTextChanged("* Task one EDIT\nbody alpha\n* Task two\nbody beta\n")
        val scan = snapshot(view = BufferView.EDITOR, revision = null, editCount = editor.editCount)
        val store = FakeFileStore(bytes = sourceBytes)

        val outcome = applier(registry, store).apply(scan, edits, currentRevision = 5L)

        val applied = outcome as OccurApplyOutcome.Applied
        assertTrue(applied.toBuffer)
        assertEquals(2, applied.count)
        assertEquals(0, store.reads)
        assertEquals(0, store.writes)
        assertEquals(
            "* Task one EDIT\nbody ALPHA\n* Task two\nnote beta\n",
            editor.buffer().editableText(),
        )
        assertTrue(editor.isDirty)
        // Metadata of the updated snapshot: the buffer is the source now.
        assertEquals(BufferView.EDITOR, applied.snapshot.sourceView)
        assertNull(applied.snapshot.sourceRevision)
        assertEquals(editor.editCount, applied.snapshot.sourceEditCount)
        assertEquals(listOf("body ALPHA", "note beta"), applied.snapshot.matches.map { it.text })
    }

    @Test
    fun `clean buffer at the current revision receives the package too - outline scan`() = runTest {
        val registry = BufferRegistry()
        val editor = editor(registry)
        val scanCount = editor.editCount
        val store = FakeFileStore(bytes = sourceBytes)

        val applied = applier(registry, store).apply(snapshot(), edits, 5L) as OccurApplyOutcome.Applied

        assertTrue(applied.toBuffer)
        assertEquals("body ALPHA", editor.buffer().lines[1])
        assertEquals(0, store.writes)
        // ред. F-5: the resolve went into the buffer — the snapshot says so,
        // otherwise the next cycle shows a false stale banner.
        assertEquals(BufferView.EDITOR, applied.snapshot.sourceView)
        assertNull(applied.snapshot.sourceRevision)
        assertEquals(scanCount + 1, applied.snapshot.sourceEditCount)
    }

    @Test
    fun `clean buffer BEHIND the mirror revision is skipped - the file is written`() = runTest {
        val registry = BufferRegistry()
        val editor = editor(registry) // loaded at revision 5L
        val before = editor.buffer()
        val store = FakeFileStore(bytes = sourceBytes)

        val applied = applier(registry, store)
            .apply(snapshot().copy(sourceRevision = 6L), edits, currentRevision = 6L)
            as OccurApplyOutcome.Applied

        assertFalse(applied.toBuffer)
        assertEquals(1, store.writes)
        assertEquals(BufferView.OUTLINE, applied.snapshot.sourceView)
        assertEquals(6L, applied.snapshot.sourceRevision)
        // The stale buffer is untouched — it reloads on its next entry.
        assertEquals(before, editor.buffer())
        assertFalse(editor.isDirty)
    }

    // --- ревью M86, находка 1: ревизия чистого буфера следует его сохранению ----

    /** Repository whose revision MOVES on save, like the real manifest. */
    private class BumpingEditorRepository(private val text: String) : EditorDocumentRepository {
        var revisionValue: Long? = 5L

        override suspend fun load(relativePath: String): EditorLoadResult =
            EditorLoadResult.Loaded(EditorBuffer.fromText(text))

        override suspend fun revision(relativePath: String): Long? = revisionValue
    }

    private class BumpingSaveRepository(private val repository: BumpingEditorRepository) : EditorSaveRepository {
        override suspend fun save(relativePath: String, bytes: ByteArray): SaveOutcome {
            repository.revisionValue = 6L
            return SaveOutcome.Saved(
                SaveSuccess(relativePath, FileFingerprint.of(bytes), revision = 6L, usedFallback = false),
            )
        }
    }

    private fun TestScope.savedEditor(registry: BufferRegistry): EditorViewModel {
        val repository = BumpingEditorRepository(sourceLines.joinToString("\n") + "\n")
        val viewModel = EditorViewModel(
            relativePath = "home.org",
            repository = repository,
            saveRepository = BumpingSaveRepository(repository),
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            bufferRegistry = registry,
        )
        viewModel.load()
        advanceUntilIdle()
        registry.attachEditor("home.org", viewModel)
        return viewModel
    }

    @Test
    fun `clean buffer saved since the load is NOT behind - the package goes to the buffer`() = runTest {
        // Править → C-x C-s → occur из этого же редактора → e → C-c C-c:
        // источник — открытый буфер (AC-2), файл не пишется.
        val registry = BufferRegistry()
        val editor = savedEditor(registry)
        editor.onTextChanged("* Task one EDIT\nbody alpha\n* Task two\nbody beta\n")
        editor.save()
        advanceUntilIdle()
        assertFalse(editor.isDirty)
        val scan = snapshot(view = BufferView.EDITOR, revision = 6L, editCount = editor.editCount)
        val store = FakeFileStore(bytes = sourceBytes)

        val applied = applier(registry, store).apply(scan, edits, currentRevision = 6L)
            as OccurApplyOutcome.Applied

        assertTrue(applied.toBuffer)
        assertEquals("body ALPHA", editor.buffer().lines[1])
        assertTrue(editor.isDirty)
        assertEquals(0, store.writes)
    }

    @Test
    fun `dirty scan whose buffer was saved before the apply goes to the buffer - not refused as unavailable`() = runTest {
        val registry = BufferRegistry()
        val editor = savedEditor(registry)
        editor.onTextChanged("* Task one EDIT\nbody alpha\n* Task two\nbody beta\n")
        // Снапшот взят, пока буфер был грязным (токен ревизии неизвестен)…
        val scan = snapshot(view = BufferView.EDITOR, revision = null, editCount = editor.editCount)
        // …затем его сохранили.
        editor.save()
        advanceUntilIdle()

        val applied = applier(registry, FakeFileStore(bytes = sourceBytes)).apply(scan, edits, currentRevision = 6L)

        assertTrue((applied as OccurApplyOutcome.Applied).toBuffer)
        assertEquals("body ALPHA", editor.buffer().lines[1])
    }

    // --- ревью M86, круг 2 (N2): KEEP_THEIRS — ревизия следует новому содержимому ---

    @Test
    fun `KEEP_THEIRS moves the buffer revision with its new content - the package goes to the buffer`() = runTest {
        val registry = BufferRegistry()
        val repository = BumpingEditorRepository(sourceLines.joinToString("\n") + "\n")
        val external = "* Task one\nbody external\n* Task two\nbody beta\n".toByteArray()
        val save = object : EditorSaveRepository {
            override suspend fun save(relativePath: String, bytes: ByteArray): SaveOutcome =
                SaveOutcome.Conflict(SaveConflict(relativePath, null, FileFingerprint.of(bytes)))

            override suspend fun resolve(
                conflict: SaveConflict,
                resolution: ConflictResolution,
                bytes: ByteArray,
            ): ConflictOutcome {
                repository.revisionValue = 7L
                return ConflictOutcome.TheirsLoaded(external, FileFingerprint.of(external), 7L)
            }
        }
        val editor = EditorViewModel(
            relativePath = "home.org",
            repository = repository,
            saveRepository = save,
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            bufferRegistry = registry,
        )
        editor.load()
        advanceUntilIdle()
        registry.attachEditor("home.org", editor)
        editor.onTextChanged("* Task one EDIT\nbody alpha\n* Task two\nbody beta\n")
        editor.save()
        advanceUntilIdle()
        editor.resolveConflict(ConflictResolution.KEEP_THEIRS)
        advanceUntilIdle()
        assertFalse(editor.isDirty)

        assertEquals(7L, editor.loadedMirrorRevision)
        val scan = snapshot(view = BufferView.EDITOR, revision = 7L, editCount = editor.editCount)
            .copy(matches = listOf(match(3, "body beta")))
        val store = FakeFileStore(bytes = external)

        val outcome = applier(registry, store).apply(scan, mapOf(3 to "note beta"), currentRevision = 7L)

        assertTrue((outcome as OccurApplyOutcome.Applied).toBuffer)
        assertEquals(0, store.writes)
    }

    // --- ревью M86, находка 3: скан без токена + грязный буфер -------------------

    @Test
    fun `outline scan over a DIRTY buffer without a token is refused - duplicates cannot pass`() = runTest {
        val registry = BufferRegistry()
        val editor = editor(registry)
        // Above the original line a COPY of it was inserted (unsaved): the
        // «number + text» guard passes on the duplicate.
        editor.onTextChanged(
            listOf(sourceLines[0], sourceLines[1], sourceLines[1], sourceLines[2], sourceLines[3])
                .joinToString("\n") + "\n",
        )
        val before = editor.buffer()

        val outcome = applier(registry, FakeFileStore(bytes = sourceBytes))
            .apply(snapshot(), mapOf(1 to "body ALPHA"), currentRevision = 5L)

        assertEquals(OccurApplyOutcome.Refused(OccurApplyRefusal.BUFFER_DIRTY), outcome)
        assertEquals(before, editor.buffer())
    }

    // --- ревью M86, находка 8/14: одинокий CR и сбой самой записи ----------------

    @Test
    fun `a line with a lone CR is refused as unsupported - never an exception`() = runTest {
        val registry = BufferRegistry()
        val editor = editor(registry, text = "head\r\ntail\r\nx\ry\r\n")
        assertEquals("x\ry", editor.buffer().lines[2])
        val scan = OccurSnapshot(
            sourcePath = "home.org",
            sourceView = BufferView.EDITOR,
            query = "x",
            matches = listOf(OccurMatch(2, "x\ry", emptyList())),
            truncated = false,
            sourceRevision = null,
            sourceEditCount = editor.editCount,
        )

        val outcome = applier(registry, FakeFileStore(bytes = sourceBytes)).apply(scan, mapOf(2 to "Xx\ry"), 5L)

        assertEquals(OccurApplyOutcome.Refused(OccurApplyRefusal.LINE_UNSUPPORTED), outcome)
        assertEquals("x\ry", editor.buffer().lines[2])
    }

    @Test
    fun `a throwing write is a save error`() = runTest {
        val store = object : OccurEditFileStore {
            override suspend fun read(path: String): OccurFileSource? = OccurFileSource(sourceBytes, fresh = true)
            override suspend fun write(path: String, bytes: ByteArray): SaveOutcome =
                throw java.io.IOException("disk full")
        }

        val outcome = applier(BufferRegistry(), store).apply(snapshot(), edits, currentRevision = 5L)

        assertEquals(OccurApplyOutcome.Refused(OccurApplyRefusal.SAVE_ERROR), outcome)
    }

    @Test
    fun `buffer edited since the scan is refused by the counter - buffer untouched`() = runTest {
        val registry = BufferRegistry()
        val editor = editor(registry)
        val scan = snapshot(view = BufferView.EDITOR, revision = null, editCount = editor.editCount)
        // An edit AFTER the scan that leaves the dirty lines intact: only the
        // counter tells the package about it (undo/redo count as edits too).
        editor.onTextChanged("* Task one EDIT\nbody alpha\n* Task two\nbody beta\n")
        val before = editor.buffer()

        val outcome = applier(registry, FakeFileStore(bytes = sourceBytes)).apply(scan, edits, 5L)

        assertEquals(OccurApplyOutcome.Refused(OccurApplyRefusal.BUFFER_EDITED), outcome)
        assertEquals(before, editor.buffer())
    }

    @Test
    fun `buffer undo and redo move the edit counter`() = runTest {
        val registry = BufferRegistry()
        val editor = editor(registry)
        editor.onTextChanged("* Task one EDIT\nbody alpha\n* Task two\nbody beta\n")
        val count = editor.editCount
        editor.undo()
        assertEquals(count + 1, editor.editCount)
        editor.redo()
        assertEquals(count + 2, editor.editCount)
    }

    @Test
    fun `buffer line differing from the snapshot is refused by the guard`() = runTest {
        val registry = BufferRegistry()
        val editor = editor(registry, text = "* Task one\nbody changed\n* Task two\nbody beta\n")
        val scan = snapshot(view = BufferView.EDITOR, revision = null, editCount = editor.editCount)

        val outcome = applier(registry, FakeFileStore(bytes = sourceBytes)).apply(scan, edits, 5L)

        assertEquals(OccurApplyOutcome.Refused(OccurApplyRefusal.LINE_CHANGED), outcome)
        assertEquals("body changed", editor.buffer().lines[1])
    }

    @Test
    fun `editor scan whose buffer is gone falls back to the file`() = runTest {
        // Killed/dirty-discarded source buffer: no live buffer, but the token
        // is known — the package goes to the file.
        val store = FakeFileStore(bytes = sourceBytes)

        val applied = applier(BufferRegistry(), store).apply(snapshot(), edits, 5L)
            as OccurApplyOutcome.Applied

        assertFalse(applied.toBuffer)
        assertEquals(1, store.writes)
    }

    // --- ред. F-5: no false stale on the next cycle --------------------------

    @Test
    fun `second cycle after a buffer apply passes the tokens again`() = runTest {
        val registry = BufferRegistry()
        val editor = editor(registry)
        val applier = applier(registry, FakeFileStore(bytes = sourceBytes))
        val first = applier.apply(
            snapshot(view = BufferView.EDITOR, revision = null, editCount = editor.editCount),
            mapOf(1 to "body ALPHA"),
            currentRevision = 5L,
        ) as OccurApplyOutcome.Applied

        val second = applier.apply(first.snapshot, mapOf(3 to "note beta"), currentRevision = 5L)

        assertEquals(1, (second as OccurApplyOutcome.Applied).count)
        assertEquals("note beta", editor.buffer().lines[3])
        assertEquals("body ALPHA", editor.buffer().lines[1])
    }

    @Test
    fun `second cycle after a file apply passes the tokens again`() = runTest {
        val store = FakeFileStore(bytes = sourceBytes)
        val applier = applier(BufferRegistry(), store)
        val first = applier.apply(snapshot(), mapOf(1 to "body ALPHA"), 5L) as OccurApplyOutcome.Applied

        val second = applier.apply(first.snapshot, mapOf(3 to "note beta"), first.snapshot.sourceRevision)

        assertEquals(2, store.writes)
        assertEquals(
            "* Task one\r\nbody ALPHA\r\n* Task two\r\nnote beta\r\n",
            String(store.lastBytes!!).removePrefix("\uFEFF"),
        )
        assertEquals(1, (second as OccurApplyOutcome.Applied).count)
    }
}
