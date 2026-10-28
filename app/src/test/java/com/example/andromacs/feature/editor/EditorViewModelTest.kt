package com.example.andromacs.feature.editor

import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.save.ConflictOutcome
import com.example.andromacs.core.io.save.ConflictResolution
import com.example.andromacs.core.io.save.SaveConflict
import com.example.andromacs.core.io.save.SaveErrorCode
import com.example.andromacs.core.io.save.SaveOutcome
import com.example.andromacs.core.io.save.SaveSuccess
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
 * JVM unit tests for [EditorViewModel] (T-028).
 *
 * Like every `:app` test they require an Android SDK/AGP and were **not
 * executed** in the current no-SDK environment (see docs/STATE.md).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class EditorViewModelTest {

    private val mainDispatcher = StandardTestDispatcher()
    private val buffer = EditorBuffer.fromText("* TODO Task\nBody\n")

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
        val viewModel = viewModel(FakeEditorRepository())

        assertEquals(EditorState.Loading, viewModel.state.value)
    }

    @Test
    fun `loads the buffer`() = runTest {
        val repository = FakeEditorRepository(EditorLoadResult.Loaded(buffer))
        val viewModel = viewModel(repository, ioDispatcher = UnconfinedTestDispatcher(testScheduler))

        viewModel.load()
        advanceUntilIdle()

        assertEquals(EditorState.Loaded(buffer), viewModel.state.value)
        assertEquals("todo.org", repository.lastPath)
        assertFalse(viewModel.isDirty)
    }

    @Test
    fun `missing mirror file is an actionable error`() = runTest {
        val repository = FakeEditorRepository(
            EditorLoadResult.Failure(EditorErrorReason.NOT_IN_MIRROR, "missing"),
        )
        val viewModel = viewModel(repository, ioDispatcher = UnconfinedTestDispatcher(testScheduler))

        viewModel.load()
        advanceUntilIdle()

        assertEquals(
            EditorState.Error(EditorErrorReason.NOT_IN_MIRROR, "missing"),
            viewModel.state.value,
        )
    }

    @Test
    fun `repository exception becomes read error`() = runTest {
        val repository = FakeEditorRepository(error = IllegalStateException("boom"))
        val viewModel = viewModel(repository, ioDispatcher = UnconfinedTestDispatcher(testScheduler))

        viewModel.load()
        advanceUntilIdle()

        assertEquals(
            EditorState.Error(EditorErrorReason.READ_ERROR, "boom"),
            viewModel.state.value,
        )
    }

    @Test
    fun `text changes update the buffer and dirty state`() = runTest {
        val viewModel = viewModel(FakeEditorRepository(EditorLoadResult.Loaded(buffer)))
        viewModel.load()
        advanceUntilIdle()

        viewModel.onTextChanged("* TODO Task\nChanged\n")

        val loaded = viewModel.state.value as EditorState.Loaded
        assertEquals("* TODO Task\nChanged\n", loaded.buffer.text())
        assertTrue(viewModel.isDirty)
    }

    @Test
    fun `exit is guarded only when dirty and can be cancelled`() = runTest {
        val viewModel = viewModel(FakeEditorRepository(EditorLoadResult.Loaded(buffer)))
        viewModel.load()
        advanceUntilIdle()

        assertFalse(viewModel.requestExit())
        assertFalse(viewModel.confirmDiscard.value)

        viewModel.onTextChanged("* TODO Task\nChanged\n")
        assertTrue(viewModel.requestExit())
        assertTrue(viewModel.confirmDiscard.value)

        viewModel.cancelExit()
        assertFalse(viewModel.confirmDiscard.value)
    }

    @Test
    fun `save success marks the buffer clean and exposes revision`() = runTest {
        val saveRepository = FakeSaveRepository(
            SaveOutcome.Saved(
                SaveSuccess(
                    relativePath = "todo.org",
                    fingerprint = FileFingerprint.of("changed\n".toByteArray()),
                    revision = 7,
                    usedFallback = false,
                ),
            ),
        )
        val viewModel = viewModel(
            FakeEditorRepository(EditorLoadResult.Loaded(buffer)),
            saveRepository = saveRepository,
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
        )
        viewModel.load()
        advanceUntilIdle()
        viewModel.onTextChanged("changed\n")
        assertTrue(viewModel.isDirty)

        viewModel.save()
        advanceUntilIdle()

        assertFalse(viewModel.isDirty)
        assertEquals(
            EditorSaveState.Saved(revision = 7, usedFallback = false),
            viewModel.saveState.value,
        )
        assertEquals(1, saveRepository.calls)
        assertEquals("changed\n", saveRepository.lastBytes?.toString(Charsets.UTF_8))
    }

    @Test
    fun `save conflict keeps dirty state and exposes conflict`() = runTest {
        val conflict = SaveConflict(
            relativePath = "todo.org",
            manifestFingerprint = FileFingerprint.of("old\n".toByteArray()),
            externalFingerprint = FileFingerprint.of("external\n".toByteArray()),
        )
        val viewModel = viewModel(
            FakeEditorRepository(EditorLoadResult.Loaded(buffer)),
            saveRepository = FakeSaveRepository(SaveOutcome.Conflict(conflict)),
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
        )
        viewModel.load()
        advanceUntilIdle()
        viewModel.onTextChanged("changed\n")

        viewModel.save()
        advanceUntilIdle()

        assertTrue(viewModel.isDirty)
        assertEquals(EditorSaveState.Conflict(conflict), viewModel.saveState.value)
    }

    @Test
    fun `save error keeps dirty state and exposes code`() = runTest {
        val viewModel = viewModel(
            FakeEditorRepository(EditorLoadResult.Loaded(buffer)),
            saveRepository = FakeSaveRepository(
                SaveOutcome.Error(SaveErrorCode.PERMISSION_DENIED, "denied", mirrorWritten = true),
            ),
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
        )
        viewModel.load()
        advanceUntilIdle()
        viewModel.onTextChanged("changed\n")

        viewModel.save()
        advanceUntilIdle()

        assertTrue(viewModel.isDirty)
        assertEquals(
            EditorSaveState.Error(
                code = SaveErrorCode.PERMISSION_DENIED,
                message = "denied",
                mirrorWritten = true,
            ),
            viewModel.saveState.value,
        )
    }

    @Test
    fun `use mine resolves conflict and marks buffer clean`() = runTest {
        val conflict = SaveConflict(
            relativePath = "todo.org",
            manifestFingerprint = FileFingerprint.of("old\n".toByteArray()),
            externalFingerprint = FileFingerprint.of("external\n".toByteArray()),
        )
        val saveRepository = FakeSaveRepository(SaveOutcome.Conflict(conflict)).apply {
            resolveResult = ConflictOutcome.MineSaved(
                result = SaveSuccess(
                    relativePath = "todo.org",
                    fingerprint = FileFingerprint.of("changed\n".toByteArray()),
                    revision = 5,
                    usedFallback = false,
                ),
                recoveryPath = ".conflict-backups/todo.conflict-x.org",
            )
        }
        val viewModel = viewModel(
            FakeEditorRepository(EditorLoadResult.Loaded(buffer)),
            saveRepository = saveRepository,
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
        )
        viewModel.load()
        advanceUntilIdle()
        viewModel.onTextChanged("changed\n")
        viewModel.save()
        advanceUntilIdle()

        viewModel.resolveConflict(ConflictResolution.USE_MINE)
        advanceUntilIdle()

        assertFalse(viewModel.isDirty)
        assertEquals(EditorSaveState.Saved(revision = 5, usedFallback = false), viewModel.saveState.value)
        assertEquals(ConflictResolution.USE_MINE, saveRepository.lastResolution)
    }

    @Test
    fun `keep theirs reloads external bytes and clears dirty`() = runTest {
        val conflict = SaveConflict(
            relativePath = "todo.org",
            manifestFingerprint = FileFingerprint.of("old\n".toByteArray()),
            externalFingerprint = FileFingerprint.of("external\n".toByteArray()),
        )
        val externalBytes = "external\n".toByteArray()
        val saveRepository = FakeSaveRepository(SaveOutcome.Conflict(conflict)).apply {
            resolveResult = ConflictOutcome.TheirsLoaded(
                bytes = externalBytes,
                fingerprint = FileFingerprint.of(externalBytes),
                revision = 3,
            )
        }
        val viewModel = viewModel(
            FakeEditorRepository(EditorLoadResult.Loaded(buffer)),
            saveRepository = saveRepository,
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
        )
        viewModel.load()
        advanceUntilIdle()
        viewModel.onTextChanged("mine\n")
        viewModel.save()
        advanceUntilIdle()

        viewModel.resolveConflict(ConflictResolution.KEEP_THEIRS)
        advanceUntilIdle()

        assertFalse(viewModel.isDirty)
        assertEquals("external\n", (viewModel.state.value as EditorState.Loaded).buffer.text())
        assertEquals(EditorSaveState.TheirsLoaded, viewModel.saveState.value)
    }

    @Test
    fun `save copy leaves the original dirty and reports the copy name`() = runTest {
        val conflict = SaveConflict(
            relativePath = "todo.org",
            manifestFingerprint = FileFingerprint.of("old\n".toByteArray()),
            externalFingerprint = FileFingerprint.of("external\n".toByteArray()),
        )
        val saveRepository = FakeSaveRepository(SaveOutcome.Conflict(conflict)).apply {
            resolveResult = ConflictOutcome.CopySaved(
                fileName = "todo.conflict-x.org",
                fingerprint = FileFingerprint.of("mine\n".toByteArray()),
            )
        }
        val viewModel = viewModel(
            FakeEditorRepository(EditorLoadResult.Loaded(buffer)),
            saveRepository = saveRepository,
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
        )
        viewModel.load()
        advanceUntilIdle()
        viewModel.onTextChanged("mine\n")
        viewModel.save()
        advanceUntilIdle()

        viewModel.resolveConflict(ConflictResolution.SAVE_COPY)
        advanceUntilIdle()

        assertTrue(viewModel.isDirty)
        assertEquals(
            EditorSaveState.CopySaved("todo.conflict-x.org"),
            viewModel.saveState.value,
        )
    }

    @Test
    fun `file missing offers and performs save copy`() = runTest {
        val saveRepository = FakeSaveRepository(
            SaveOutcome.Error(SaveErrorCode.FILE_MISSING),
        ).apply {
            saveCopyResult = ConflictOutcome.CopySaved(
                fileName = "todo.conflict-y.org",
                fingerprint = FileFingerprint.of("mine\n".toByteArray()),
            )
        }
        val viewModel = viewModel(
            FakeEditorRepository(EditorLoadResult.Loaded(buffer)),
            saveRepository = saveRepository,
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
        )
        viewModel.load()
        advanceUntilIdle()
        viewModel.onTextChanged("mine\n")
        viewModel.save()
        advanceUntilIdle()
        assertEquals(
            EditorSaveState.Error(SaveErrorCode.FILE_MISSING, null, mirrorWritten = false),
            viewModel.saveState.value,
        )

        viewModel.saveCopy()
        advanceUntilIdle()

        assertEquals(
            EditorSaveState.CopySaved("todo.conflict-y.org"),
            viewModel.saveState.value,
        )
        assertEquals(1, saveRepository.copyCalls)
    }

    @Test
    fun `undo and redo restore text and dirty state`() = runTest {
        val viewModel = viewModel(FakeEditorRepository(EditorLoadResult.Loaded(buffer)))
        viewModel.load()
        advanceUntilIdle()
        val initial = buffer.text()
        viewModel.onTextChanged("changed\n")
        assertTrue(viewModel.historyState.value.canUndo)

        viewModel.undo()
        assertEquals(initial, (viewModel.state.value as EditorState.Loaded).buffer.text())
        assertFalse(viewModel.isDirty)
        assertTrue(viewModel.historyState.value.canRedo)

        viewModel.redo()
        assertEquals("changed\n", (viewModel.state.value as EditorState.Loaded).buffer.text())
        assertTrue(viewModel.isDirty)
        assertFalse(viewModel.historyState.value.canRedo)
    }

    @Test
    fun `new edit after undo clears redo availability`() = runTest {
        val viewModel = viewModel(FakeEditorRepository(EditorLoadResult.Loaded(buffer)))
        viewModel.load()
        advanceUntilIdle()
        viewModel.onTextChanged("first\n")
        viewModel.undo()
        assertTrue(viewModel.historyState.value.canRedo)

        viewModel.onTextChanged("second\n")

        assertFalse(viewModel.historyState.value.canRedo)
        assertEquals("second\n", (viewModel.state.value as EditorState.Loaded).buffer.text())
    }

    @Test
    fun `save keeps history and undo to saved content is clean`() = runTest {
        val saveRepository = FakeSaveRepository(
            SaveOutcome.Saved(
                SaveSuccess(
                    relativePath = "todo.org",
                    fingerprint = FileFingerprint.of("saved\n".toByteArray()),
                    revision = 2,
                    usedFallback = false,
                ),
            ),
        )
        val viewModel = viewModel(
            FakeEditorRepository(EditorLoadResult.Loaded(buffer)),
            saveRepository = saveRepository,
        )
        viewModel.load()
        advanceUntilIdle()
        viewModel.onTextChanged("saved\n")
        viewModel.save()
        advanceUntilIdle()
        assertFalse(viewModel.isDirty)

        viewModel.undo()
        assertTrue(viewModel.isDirty)
        viewModel.redo()
        assertFalse(viewModel.isDirty)
    }

    @Test
    fun `reload resets dirty and discard state`() = runTest {
        val repository = FakeEditorRepository(EditorLoadResult.Loaded(buffer))
        val viewModel = viewModel(repository)
        viewModel.load()
        advanceUntilIdle()
        viewModel.onTextChanged("changed")
        viewModel.requestExit()

        viewModel.load()
        advanceUntilIdle()

        assertFalse(viewModel.isDirty)
        assertFalse(viewModel.confirmDiscard.value)
        assertEquals(2, repository.calls)
    }

    private fun viewModel(
        repository: EditorDocumentRepository,
        saveRepository: EditorSaveRepository = FakeSaveRepository(),
        ioDispatcher: kotlinx.coroutines.CoroutineDispatcher = mainDispatcher,
    ): EditorViewModel = EditorViewModel(
        relativePath = "todo.org",
        repository = repository,
        saveRepository = saveRepository,
        ioDispatcher = ioDispatcher,
    )

    private class FakeEditorRepository(
        var result: EditorLoadResult = EditorLoadResult.Loaded(
            EditorBuffer.fromText("* Task\n"),
        ),
        private val error: Exception? = null,
    ) : EditorDocumentRepository {

        var calls: Int = 0
            private set
        var lastPath: String? = null
            private set

        override suspend fun load(relativePath: String): EditorLoadResult {
            calls++
            lastPath = relativePath
            error?.let { throw it }
            return result
        }
    }

    private class FakeSaveRepository(
        var outcome: SaveOutcome = SaveOutcome.Error(SaveErrorCode.PROVIDER_ERROR),
    ) : EditorSaveRepository {

        var calls: Int = 0
            private set
        var lastBytes: ByteArray? = null
            private set
        var resolveResult: ConflictOutcome = ConflictOutcome.Error(SaveErrorCode.PROVIDER_ERROR)
        var saveCopyResult: ConflictOutcome = ConflictOutcome.Error(SaveErrorCode.PROVIDER_ERROR)
        var resolveCalls: Int = 0
            private set
        var copyCalls: Int = 0
            private set
        var lastResolution: ConflictResolution? = null
            private set

        override suspend fun save(relativePath: String, bytes: ByteArray): SaveOutcome {
            calls++
            lastBytes = bytes.copyOf()
            return outcome
        }

        override suspend fun resolve(
            conflict: SaveConflict,
            resolution: ConflictResolution,
            bytes: ByteArray,
        ): ConflictOutcome {
            resolveCalls++
            lastResolution = resolution
            return resolveResult
        }

        override suspend fun saveCopy(relativePath: String, bytes: ByteArray): ConflictOutcome {
            copyCalls++
            return saveCopyResult
        }
    }
}
