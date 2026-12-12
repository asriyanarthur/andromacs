package com.example.andromacs.feature.buffer

import androidx.compose.runtime.saveable.SaverScope
import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.save.SaveOutcome
import com.example.andromacs.core.io.save.SaveSuccess
import com.example.andromacs.core.parser.OccurMatch
import com.example.andromacs.core.parser.OutlineFilter
import com.example.andromacs.core.parser.OutlineFocus
import com.example.andromacs.feature.editor.EditorDocumentRepository
import com.example.andromacs.feature.editor.EditorLoadResult
import com.example.andromacs.feature.editor.EditorSaveRepository
import com.example.andromacs.feature.editor.EditorState
import com.example.andromacs.feature.editor.EditorViewModel
import com.example.andromacs.feature.editor.FileNarrowing
import com.example.andromacs.feature.editor.NarrowingSession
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
 * JVM tests of the session buffer registry (S-041 FR-B1/B6/B8, TC-3/TC-4,
 * T-238; S-066): registration/MRU, dirty map, narrowing, kill/evict
 * state release (editor VM included) and the process-death Saver round-trip.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class BufferRegistryTest {

    private val mainDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(mainDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private val saverScope = object : SaverScope {
        override fun canBeSaved(value: Any): Boolean = true
    }

    private fun roundTrip(entries: List<BufferEntry>): List<BufferEntry>? {
        val saved = BufferListSaver.run { saverScope.save(entries) } ?: return null
        @Suppress("UNCHECKED_CAST")
        return BufferListSaver.restore(saved as List<Any>)
    }

    // --- registration / MRU (FR-B1) -----------------------------------------

    @Test
    fun `touch registers a new buffer at the front and reports it as new`() {
        val registry = BufferRegistry()

        assertTrue(registry.touch("a.org"))
        assertTrue(registry.touch("b.org"))

        assertEquals(
            listOf(BufferEntry("b.org"), BufferEntry("a.org")),
            registry.state.value.entries,
        )
    }

    @Test
    fun `touch of an existing buffer moves it to the front`() {
        val registry = BufferRegistry()
        registry.touch("a.org")
        registry.touch("b.org")

        assertFalse(registry.touch("a.org"))

        assertEquals(
            listOf(BufferEntry("a.org"), BufferEntry("b.org")),
            registry.state.value.entries,
        )
    }

    // --- dirty map (FR-B6) ---------------------------------------------------

    @Test
    fun `setDirty publishes and clears the marker`() {
        val registry = BufferRegistry()
        registry.touch("a.org")

        registry.setDirty("a.org", true)
        assertEquals(setOf("a.org"), registry.state.value.dirtyPaths)

        registry.setDirty("a.org", false)
        assertTrue(registry.state.value.dirtyPaths.isEmpty())
    }

    @Test
    fun `kill forgets the dirty flag`() {
        val registry = BufferRegistry()
        registry.touch("a.org")
        registry.setDirty("a.org", true)

        assertTrue(registry.kill("a.org"))

        assertTrue(registry.state.value.entries.isEmpty())
        assertTrue(registry.state.value.dirtyPaths.isEmpty())
        assertFalse(registry.kill("a.org"))
    }

    // --- per-path narrowing and editor VM release -----------------------------

    @Test
    fun `kill clears the per-path narrowing`() {
        val session = NarrowingSession()
        val registry = BufferRegistry(session)
        registry.touch("a.org")
        session.setFocus("a.org", OutlineFocus("Task", 1, 0), 0..4)

        registry.kill("a.org")

        assertEquals(FileNarrowing(), session.current("a.org"))
    }

    // --- editor VM release on kill/eviction (FR-B1/B4, NFR-4, AC-D2) ---------

    private fun editorViewModel(
        path: String,
        registry: BufferRegistry,
        text: String = "* Task\n",
    ): EditorViewModel = EditorViewModel(
        relativePath = path,
        repository = FakeEditorRepository(text),
        saveRepository = FakeSaveRepository(),
        ioDispatcher = UnconfinedTestDispatcher(),
        bufferRegistry = registry,
    )

    @Test
    fun `kill releases the editor buffer and undo without touching the file`() = runTest {
        val registry = BufferRegistry()
        val viewModel = editorViewModel("a.org", registry)
        registry.touch("a.org")
        registry.attachEditor("a.org", viewModel)
        viewModel.load()
        advanceUntilIdle()
        viewModel.onTextChanged("* Task EDITED\n")
        assertTrue(viewModel.isDirty)
        assertTrue(viewModel.historyState.value.canUndo)

        assertTrue(registry.kill("a.org"))
        advanceUntilIdle()

        // The VM is reset (buffer/undo dropped), the registry forgot it, and
        // the save pipeline was never invoked — the file on disk is intact.
        assertEquals(EditorState.Loading, viewModel.state.value)
        assertFalse(viewModel.isDirty)
        assertFalse(viewModel.historyState.value.canUndo)
        assertNull(registry.editor("a.org"))
        assertTrue(registry.state.value.dirtyPaths.isEmpty())
    }

    @Test
    fun `overflow eviction releases the oldest clean buffer state`() = runTest {
        val session = NarrowingSession()
        val registry = BufferRegistry(session, capacity = 2)
        val oldest = editorViewModel("old.org", registry)
        registry.touch("old.org")
        registry.attachEditor("old.org", oldest)
        oldest.load()
        advanceUntilIdle()
        session.setFilter("old.org", OutlineFilter(text = "x"))

        registry.touch("mid.org")
        // The third buffer evicts the oldest CLEAN one (capacity 2).
        registry.touch("new.org")
        advanceUntilIdle()

        assertEquals(
            listOf("new.org", "mid.org"),
            registry.state.value.entries.map { it.path },
        )
        assertNull(registry.editor("old.org"))
        assertEquals(EditorState.Loading, oldest.state.value)
        assertEquals(FileNarrowing(), session.current("old.org"))
    }

    @Test
    fun `dirty buffers are never evicted`() = runTest {
        val registry = BufferRegistry(capacity = 2)
        val dirty = editorViewModel("dirty.org", registry)
        registry.touch("dirty.org")
        registry.attachEditor("dirty.org", dirty)
        dirty.load()
        advanceUntilIdle()
        dirty.onTextChanged("* Task EDITED\n")
        advanceUntilIdle()

        registry.touch("b.org")
        registry.touch("c.org")

        // The clean b.org is evicted instead of the dirty one: the dirty
        // buffer stays even though the list is at capacity.
        assertEquals(
            listOf("c.org", "dirty.org"),
            registry.state.value.entries.map { it.path },
        )
        assertEquals(EditorState.Loaded::class, dirty.state.value::class)
        assertTrue("dirty.org" in registry.state.value.dirtyPaths)
    }

    @Test
    fun `editor VM publishes dirty to the registry on edit and save`() = runTest {
        val registry = BufferRegistry()
        val saveRepository = FakeSaveRepository()
        val viewModel = EditorViewModel(
            relativePath = "a.org",
            repository = FakeEditorRepository("* Task\n"),
            saveRepository = saveRepository,
            ioDispatcher = UnconfinedTestDispatcher(),
            bufferRegistry = registry,
        )
        registry.touch("a.org")
        registry.attachEditor("a.org", viewModel)
        viewModel.load()
        advanceUntilIdle()
        assertTrue(registry.state.value.dirtyPaths.isEmpty())

        viewModel.onTextChanged("* Task EDITED\n")
        advanceUntilIdle()
        assertTrue("a.org" in registry.state.value.dirtyPaths)

        saveRepository.outcome = saved(revision = 2L)
        viewModel.save()
        advanceUntilIdle()
        assertFalse("a.org" in registry.state.value.dirtyPaths)
    }

    // --- *Occur* slot (FR-O5; T-239 fills it) --------------------------------

    @Test
    fun `occur slot is replaced, touched to the front and killed`() {
        val registry = BufferRegistry()
        registry.touch("a.org")
        val snapshot = OccurSnapshot(
            sourcePath = "a.org",
            sourceView = BufferView.EDITOR,
            query = "TODO",
            matches = listOf(OccurMatch(line = 0, text = "* TODO Task", spans = emptyList())),
            truncated = false,
        )

        registry.setOccur(snapshot)
        assertTrue(registry.state.value.hasOccur)
        assertEquals(BufferListModel.OCCUR_PATH, registry.state.value.entries.first().path)
        assertEquals(snapshot, registry.occur.value)

        val replacement = snapshot.copy(query = "DONE")
        registry.setOccur(replacement)
        assertEquals(1, registry.state.value.entries.count { it.path == BufferListModel.OCCUR_PATH })
        assertEquals(replacement, registry.occur.value)

        registry.setOccur(null)
        assertFalse(registry.state.value.hasOccur)
        assertNull(registry.occur.value)
    }

    // --- *Clocktable* slot (S-045 FR-C2.2, T-258) -----------------------------

    @Test
    fun `clocktable slot is replaced, touched to the front and killed`() {
        val registry = BufferRegistry()
        registry.touch("a.org")
        val snapshot = ClocktableSnapshot(
            scope = "a.org",
            block = "today",
            table = "| ALL *Total time* | *2:30* |",
        )

        registry.setClocktable(snapshot)
        assertEquals(BufferListModel.CLOCKTABLE_PATH, registry.state.value.entries.first().path)
        assertEquals(snapshot, registry.clocktable.value)

        val replacement = snapshot.copy(block = "thisweek")
        registry.setClocktable(replacement)
        assertEquals(
            1,
            registry.state.value.entries.count { it.path == BufferListModel.CLOCKTABLE_PATH },
        )
        assertEquals(replacement, registry.clocktable.value)

        registry.setClocktable(null)
        assertNull(registry.clocktable.value)
        assertTrue(registry.state.value.entries.none { it.path == BufferListModel.CLOCKTABLE_PATH })
    }

    @Test
    fun `kill of the clocktable path clears the slot`() {
        val registry = BufferRegistry()
        registry.setClocktable(ClocktableSnapshot("all", "today", "table"))

        assertTrue(registry.kill(BufferListModel.CLOCKTABLE_PATH))

        assertNull(registry.clocktable.value)
    }

    @Test
    fun `saver never persists the clocktable buffer`() {
        val entries = listOf(
            BufferEntry(BufferListModel.CLOCKTABLE_PATH),
            BufferEntry("a.org"),
        )

        assertEquals(listOf(BufferEntry("a.org")), roundTrip(entries))
        assertNull(BufferListSaver.restore(listOf(BufferListModel.CLOCKTABLE_PATH)))
    }

    @Test
    fun `persistableEntries drops both special slots and keeps the MRU order`() {
        val registry = BufferRegistry()
        registry.touch("a.org")
        registry.setOccur(OccurSnapshot("a.org", BufferView.EDITOR, "q", emptyList(), false))
        registry.setClocktable(ClocktableSnapshot("all", "today", "table"))

        assertEquals(
            listOf(BufferEntry("a.org")),
            registry.persistableEntries(),
        )
    }

    // --- Saver round-trip (FR-B8, TC-3, AC-D3) -------------------------------

    @Test
    fun `saver round-trips path and order in the editor-only registry`() {
        val entries = listOf(
            BufferEntry("b.org"),
            BufferEntry("projects/a.org"),
        )

        assertEquals(entries, roundTrip(entries))
    }

    @Test
    fun `saver never persists the occur buffer`() {
        val entries = listOf(
            BufferEntry(BufferListModel.OCCUR_PATH),
            BufferEntry("a.org"),
        )

        assertEquals(listOf(BufferEntry("a.org")), roundTrip(entries))
    }

    @Test
    fun `saver saves an empty list as null (listSaver convention)`() {
        // listSaver maps an empty save list to null — Compose then restores
        // the initial value (an empty registry), which is the same outcome.
        assertNull(roundTrip(emptyList()))
        assertEquals(emptyList<BufferEntry>(), BufferListSaver.restore(emptyList<Any>()))
    }

    @Test
    fun `saver rejects corrupted data and accepts every ordinary path`() {
        assertEquals(
            listOf(BufferEntry("a.org"), BufferEntry("b.org")),
            BufferListSaver.restore(listOf("a.org", "b.org")),
        )
        assertNull(BufferListSaver.restore(listOf(1)))
        assertNull(BufferListSaver.restore(listOf(BufferListModel.OCCUR_PATH)))
        assertNull(
            "legacy view tokens must not become phantom file buffers",
            BufferListSaver.restore(listOf("a.org", "OUTLINE", "b.org", "EDITOR")),
        )
    }

    @Test
    fun `persistableEntries drops occur and keeps the MRU order`() {
        val registry = BufferRegistry()
        registry.touch("a.org")
        registry.touch("b.org")
        registry.setOccur(
            OccurSnapshot("b.org", BufferView.EDITOR, "q", emptyList(), false),
        )

        assertEquals(
            listOf(BufferEntry("b.org"), BufferEntry("a.org")),
            registry.persistableEntries(),
        )
    }

    // --- restore after process death (FR-B8) ---------------------------------

    @Test
    fun `restore applies the saved order into an empty registry`() {
        val registry = BufferRegistry()
        val saved = listOf(
            BufferEntry("b.org"),
            BufferEntry("a.org"),
            BufferEntry(BufferListModel.OCCUR_PATH),
        )

        registry.restore(saved)

        assertEquals(
            listOf(BufferEntry("b.org"), BufferEntry("a.org")),
            registry.state.value.entries,
        )
        // Dirty flags and special slots are NOT restored.
        assertTrue(registry.state.value.dirtyPaths.isEmpty())
        assertFalse(registry.state.value.hasOccur)
    }

    @Test
    fun `restore is a no-op for a live registry (rotation keeps state)`() {
        val registry = BufferRegistry()
        registry.touch("live.org")
        registry.setDirty("live.org", true)

        registry.restore(listOf(BufferEntry("saved.org")))

        assertEquals(listOf("live.org"), registry.state.value.entries.map { it.path })
        assertTrue("live.org" in registry.state.value.dirtyPaths)
    }

    // --- fakes (the EditorViewModelTest pattern) -----------------------------

    private class FakeEditorRepository(private val text: String) : EditorDocumentRepository {
        override suspend fun load(relativePath: String): EditorLoadResult =
            EditorLoadResult.Loaded(EditorBuffer.fromText(text))
    }

    private fun saved(revision: Long): SaveOutcome = SaveOutcome.Saved(
        SaveSuccess(
            relativePath = "a.org",
            fingerprint = FileFingerprint.of("saved\n".toByteArray()),
            revision = revision,
            usedFallback = false,
        ),
    )

    private class FakeSaveRepository : EditorSaveRepository {
        var outcome: SaveOutcome = SaveOutcome.Saved(
            SaveSuccess(
                relativePath = "a.org",
                fingerprint = FileFingerprint.of("saved\n".toByteArray()),
                revision = 1L,
                usedFallback = false,
            ),
        )
        override suspend fun save(relativePath: String, bytes: ByteArray): SaveOutcome = outcome
    }
}