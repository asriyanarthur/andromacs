package com.example.andromacs.feature.editor

import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.editor.EditorWindow
import com.example.andromacs.core.editor.PlanningDate
import com.example.andromacs.core.editor.SourceRange
import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.save.ConflictOutcome
import com.example.andromacs.core.io.save.ConflictResolution
import com.example.andromacs.core.io.save.SaveConflict
import com.example.andromacs.core.io.save.SaveErrorCode
import com.example.andromacs.core.io.save.SaveOutcome
import com.example.andromacs.core.io.save.SaveSuccess
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.parser.OutlineFilter
import com.example.andromacs.core.parser.OutlineFocus
import com.example.andromacs.core.parser.TodoKeywordSet
import com.example.andromacs.feature.editor.NarrowingSession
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
import java.time.LocalDate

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
        // The journal is process-wide (T-073): isolate every test.
        AppLog.reset()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        AppLog.reset()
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
        // Ревью M86, круг 2 (N2): чистый буфер равен зеркалу на ревизии внешнего файла.
        assertEquals(3L, viewModel.loadedMirrorRevision)
    }

    @Test
    fun `keep theirs resets old fold and sparse masks before showing external bytes`() = runTest {
        val conflict = SaveConflict(
            relativePath = "todo.org",
            manifestFingerprint = FileFingerprint.of("old\n".toByteArray()),
            externalFingerprint = FileFingerprint.of("external\n".toByteArray()),
        )
        val externalBytes = "* External\nsecret\n".toByteArray()
        val saveRepository = FakeSaveRepository(SaveOutcome.Conflict(conflict)).apply {
            resolveResult = ConflictOutcome.TheirsLoaded(
                bytes = externalBytes,
                fingerprint = FileFingerprint.of(externalBytes),
                revision = 3,
            )
        }
        val viewModel = viewModel(
            FakeEditorRepository(EditorLoadResult.Loaded(EditorBuffer.fromText("* Alpha\nbody\n"))),
            saveRepository = saveRepository,
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
        )
        viewModel.load()
        advanceUntilIdle()
        viewModel.orgCycle(0)
        advanceUntilIdle()
        viewModel.orgMatchSparseTree("Alpha")
        advanceUntilIdle()
        assertEquals(MxSetPropertyResult.OK, viewModel.mxSetProperty(0, "Effort", "1h"))
        viewModel.save()
        advanceUntilIdle()

        viewModel.resolveConflict(ConflictResolution.KEEP_THEIRS)
        advanceUntilIdle()

        assertEquals("* External\nsecret\n", (viewModel.state.value as EditorState.Loaded).buffer.text())
        assertEquals(listOf(SourceRange(0, externalBytes.size)), viewModel.projectionVisibleRanges())
        assertFalse(viewModel.isDirty)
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
    fun `mxInsertText inserts at the cursor as one undo step`() = runTest {
        // S-043 FR-12 (T-255): org-time-stamp вставка через VM.mxInsertText.
        val viewModel = viewModel(FakeEditorRepository(EditorLoadResult.Loaded(buffer)))
        viewModel.load()
        advanceUntilIdle()
        val initial = buffer.text()

        assertTrue(viewModel.mxInsertText(0, "<2026-11-24 Tue>"))
        assertEquals(
            "<2026-11-24 Tue>* TODO Task\nBody\n",
            (viewModel.state.value as EditorState.Loaded).buffer.text(),
        )
        assertTrue(viewModel.isDirty)
        assertTrue(viewModel.historyState.value.canUndo)
        // Курсор переехал ЗА вставленный текст (Emacs point).
        assertEquals("<2026-11-24 Tue>".length, viewModel.selectionRequest.value?.start)
        assertEquals("<2026-11-24 Tue>".length, viewModel.selectionRequest.value?.end)

        // ОДИН шаг undo откатывает вставку целиком (без форс-сейва).
        viewModel.undo()
        assertEquals(initial, (viewModel.state.value as EditorState.Loaded).buffer.text())
        assertFalse(viewModel.isDirty)
        assertTrue(viewModel.historyState.value.canRedo)
    }

    @Test
    fun `mxInsertText inserts at a middle offset and clamps out-of-range cursors`() = runTest {
        val viewModel = viewModel(FakeEditorRepository(EditorLoadResult.Loaded(buffer)))
        viewModel.load()
        advanceUntilIdle()

        // Offset 2 — сразу после «* » первой строки.
        assertTrue(viewModel.mxInsertText(2, "<2024-01-01 Mon>"))
        assertEquals(
            "* <2024-01-01 Mon>TODO Task\nBody\n",
            (viewModel.state.value as EditorState.Loaded).buffer.text(),
        )
        assertEquals(2 + "<2024-01-01 Mon>".length, viewModel.selectionRequest.value?.start)

        // Курсор за пределами текста клампится в конец (без падения).
        viewModel.undo()
        assertTrue(viewModel.mxInsertText(9999, "X"))
        assertEquals(
            "* TODO Task\nBody\nX",
            (viewModel.state.value as EditorState.Loaded).buffer.text(),
        )
    }

    @Test
    fun `mxInsertText is a no-op for empty text or a missing buffer`() = runTest {
        val empty = viewModel(FakeEditorRepository(EditorLoadResult.Loaded(buffer)))
        empty.load()
        advanceUntilIdle()
        assertFalse(empty.mxInsertText(0, ""))
        assertEquals(buffer.text(), (empty.state.value as EditorState.Loaded).buffer.text())
        assertFalse(empty.historyState.value.canUndo)

        // Не загружен (Loading) — вставка ничего не меняет.
        val loading = viewModel(FakeEditorRepository())
        assertFalse(loading.mxInsertText(0, "<2024-01-01 Mon>"))
        assertEquals(EditorState.Loading, loading.state.value)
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

    // --- Narrowed editor (S-017, T-103) -------------------------------------

    private val narrowBuffer = EditorBuffer.fromText("* A\n* B\nbody\n* C\n")

    private fun narrowedSession(range: IntRange = 1..2): NarrowingSession =
        NarrowingSession().apply {
            setFocus("todo.org", OutlineFocus(title = "B", level = 2, startLine = 1), range)
        }

    @Test
    fun `narrowed load exposes the focused window and keeps the full buffer`() = runTest {
        val viewModel = viewModel(
            FakeEditorRepository(EditorLoadResult.Loaded(narrowBuffer)),
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            narrowingSession = narrowedSession(),
        )

        viewModel.load()
        advanceUntilIdle()

        val narrowing = viewModel.narrowingState.value
        assertTrue(narrowing.isNarrowed)
        assertEquals(EditorWindow(startLine = 1, endExclusive = 3), narrowing.window)
        assertEquals("B", narrowing.title)
        val loaded = viewModel.state.value as EditorState.Loaded
        assertEquals("* B\nbody\n", loaded.buffer.windowText(narrowing.window!!))
        // The buffer is still the whole document, not a slice.
        assertEquals(narrowBuffer.editableText(), loaded.buffer.editableText())
    }

    @Test
    fun `re-entry applies the focus set after the buffer was loaded`() = runTest {
        val session = NarrowingSession()
        val repository = FakeEditorRepository(EditorLoadResult.Loaded(narrowBuffer))
        val viewModel = viewModel(
            repository,
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            narrowingSession = session,
        )
        viewModel.load()
        advanceUntilIdle()
        assertFalse(viewModel.narrowingState.value.isNarrowed)

        // The outline focuses "B" while the editor VM is alive (buffer kept).
        session.setFocus(
            "todo.org",
            OutlineFocus(title = "B", level = 2, startLine = 1),
            1..2,
        )
        viewModel.loadOnEnter()
        advanceUntilIdle()

        val narrowing = viewModel.narrowingState.value
        assertEquals(EditorWindow(startLine = 1, endExclusive = 3), narrowing.window)
        assertEquals("B", narrowing.title)
        // T-238: the live buffer is reused — no reload.
        assertEquals(1, repository.calls)
    }

    @Test
    fun `re-entry widens when the outline dropped the focus`() = runTest {
        val session = narrowedSession()
        val viewModel = viewModel(
            FakeEditorRepository(EditorLoadResult.Loaded(narrowBuffer)),
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            narrowingSession = session,
        )
        viewModel.load()
        advanceUntilIdle()
        assertTrue(viewModel.narrowingState.value.isNarrowed)

        session.clearFocus("todo.org")
        viewModel.loadOnEnter()
        advanceUntilIdle()

        val narrowing = viewModel.narrowingState.value
        assertFalse(narrowing.isNarrowed)
        assertFalse(narrowing.focusLost)
    }

    @Test
    fun `re-entry keeps a dirty buffer's own grown window for the same focus`() = runTest {
        val viewModel = viewModel(
            FakeEditorRepository(EditorLoadResult.Loaded(narrowBuffer)),
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            narrowingSession = narrowedSession(),
        )
        viewModel.load()
        advanceUntilIdle()

        // One line added inside the focused subtree: the local window grows.
        viewModel.onTextChanged("* B\nbody\nadded\n")
        assertEquals(EditorWindow(1, 4), viewModel.narrowingState.value.window)

        viewModel.loadOnEnter()
        advanceUntilIdle()

        // The session still carries the stale first-load range (1..2); it must
        // not shrink the editor window and hide the unsaved line.
        assertEquals(EditorWindow(1, 4), viewModel.narrowingState.value.window)
    }

    @Test
    fun `narrowed edit rewrites only the window and leaves the rest byte-identical`() = runTest {
        val viewModel = viewModel(
            FakeEditorRepository(EditorLoadResult.Loaded(narrowBuffer)),
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            narrowingSession = narrowedSession(),
        )
        viewModel.load()
        advanceUntilIdle()

        viewModel.onTextChanged("* B\nedited\n")

        val loaded = viewModel.state.value as EditorState.Loaded
        val text = loaded.buffer.text()
        assertEquals("* A\n* B\nedited\n* C\n", text)
        assertTrue(loaded.buffer.toBytes().contentEquals("* A\n* B\nedited\n* C\n".toByteArray()))
        assertEquals(EditorWindow(1, 3), viewModel.narrowingState.value.window)
        assertTrue(viewModel.isDirty)
    }

    @Test
    fun `narrowed save writes the whole document`() = runTest {
        val saveRepository = FakeSaveRepository(
            SaveOutcome.Saved(
                SaveSuccess(
                    relativePath = "todo.org",
                    fingerprint = FileFingerprint.of("x".toByteArray()),
                    revision = 4,
                    usedFallback = false,
                ),
            ),
        )
        val viewModel = viewModel(
            FakeEditorRepository(EditorLoadResult.Loaded(narrowBuffer)),
            saveRepository = saveRepository,
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            narrowingSession = narrowedSession(),
        )
        viewModel.load()
        advanceUntilIdle()
        viewModel.onTextChanged("* B\nedited\n")

        viewModel.save()
        advanceUntilIdle()

        val saved = saveRepository.lastBytes
        assertTrue(saved != null)
        assertEquals(
            "* A\n* B\nedited\n* C\n",
            saved!!.toString(Charsets.UTF_8),
        )
        assertTrue(viewModel.narrowingState.value.isNarrowed)
    }

    @Test
    fun `show whole file widens the view and clears the focus but not the filter`() = runTest {
        val filter = OutlineFilter(tags = setOf("home"))
        val session = narrowedSession().apply { setFilter("todo.org", filter) }
        val viewModel = viewModel(
            FakeEditorRepository(EditorLoadResult.Loaded(narrowBuffer)),
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            narrowingSession = session,
        )
        viewModel.load()
        advanceUntilIdle()
        assertTrue(viewModel.narrowingState.value.isNarrowed)

        viewModel.showWholeFile()

        assertFalse(viewModel.narrowingState.value.isNarrowed)
        assertEquals(null, viewModel.narrowingState.value.window)
        val state = session.current("todo.org")
        assertEquals(null, state.focus)
        assertEquals(null, state.focusRange)
        assertEquals(filter, state.filter)
        // The buffer is untouched by widening.
        assertEquals(
            narrowBuffer.editableText(),
            (viewModel.state.value as EditorState.Loaded).buffer.editableText(),
        )
    }

    @Test
    fun `undo and redo restore whole-file snapshots in narrowed mode`() = runTest {
        val viewModel = viewModel(
            FakeEditorRepository(EditorLoadResult.Loaded(narrowBuffer)),
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            narrowingSession = narrowedSession(),
        )
        viewModel.load()
        advanceUntilIdle()
        viewModel.onTextChanged("* B\nchanged\n")

        viewModel.undo()

        assertEquals(
            "* A\n* B\nbody\n* C\n",
            (viewModel.state.value as EditorState.Loaded).buffer.text(),
        )
        assertEquals(EditorWindow(1, 3), viewModel.narrowingState.value.window)

        viewModel.redo()

        assertEquals(
            "* A\n* B\nchanged\n* C\n",
            (viewModel.state.value as EditorState.Loaded).buffer.text(),
        )
        assertTrue(viewModel.narrowingState.value.isNarrowed)
    }

    @Test
    fun `keep theirs drops the window and shows the whole external file`() = runTest {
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
            FakeEditorRepository(EditorLoadResult.Loaded(narrowBuffer)),
            saveRepository = saveRepository,
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            narrowingSession = narrowedSession(),
        )
        viewModel.load()
        advanceUntilIdle()
        assertTrue(viewModel.narrowingState.value.isNarrowed)
        viewModel.onTextChanged("* B\nmine\n")
        viewModel.save()
        advanceUntilIdle()

        viewModel.resolveConflict(ConflictResolution.KEEP_THEIRS)
        advanceUntilIdle()

        assertFalse(viewModel.narrowingState.value.isNarrowed)
        assertEquals(null, viewModel.narrowingState.value.window)
        assertEquals(
            "external\n",
            (viewModel.state.value as EditorState.Loaded).buffer.text(),
        )
    }

    @Test
    fun `without a focus the editor shows the whole file and no banner`() = runTest {
        val viewModel = viewModel(
            FakeEditorRepository(EditorLoadResult.Loaded(narrowBuffer)),
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
        )

        viewModel.load()
        advanceUntilIdle()

        assertFalse(viewModel.narrowingState.value.isNarrowed)
        assertEquals(null, viewModel.narrowingState.value.window)
        assertEquals(null, viewModel.narrowingState.value.title)
        assertFalse(viewModel.narrowingState.value.focusLost)
        assertEquals(
            narrowBuffer.editableText(),
            (viewModel.state.value as EditorState.Loaded).buffer.editableText(),
        )
    }

    @Test
    fun `out of bounds focus falls back to the whole file with an explanation`() = runTest {
        val viewModel = viewModel(
            FakeEditorRepository(EditorLoadResult.Loaded(narrowBuffer)),
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            narrowingSession = narrowedSession(range = 1..99),
        )

        viewModel.load()
        advanceUntilIdle()

        val narrowing = viewModel.narrowingState.value
        assertFalse(narrowing.isNarrowed)
        assertEquals(null, narrowing.window)
        assertTrue(narrowing.focusLost)
        assertEquals("B", narrowing.title)
    }

    @Test
    fun `showWholeFile also clears the lost-focus state`() = runTest {
        // T-317 круг 2 (D-2 ревью): в состоянии «фокус потерян» window уже
        // null, но тап по строке должен реально снять сужение и объяснение,
        // а не только записать событие в журнал.
        val viewModel = viewModel(
            FakeEditorRepository(EditorLoadResult.Loaded(narrowBuffer)),
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            narrowingSession = narrowedSession(range = 1..99),
        )
        viewModel.load()
        advanceUntilIdle()
        assertTrue(viewModel.narrowingState.value.focusLost)

        viewModel.showWholeFile()

        val narrowing = viewModel.narrowingState.value
        assertFalse(narrowing.focusLost)
        assertEquals(null, narrowing.window)
        assertEquals(null, narrowing.title)
    }

    @Test
    fun `focus covering the whole document is not a narrowing`() = runTest {
        val session = NarrowingSession().apply {
            setFocus("todo.org", OutlineFocus(title = "A", level = 1, startLine = 0), 0..3)
        }
        val viewModel = viewModel(
            FakeEditorRepository(EditorLoadResult.Loaded(narrowBuffer)),
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            narrowingSession = session,
        )

        viewModel.load()
        advanceUntilIdle()

        assertFalse(viewModel.narrowingState.value.isNarrowed)
        assertFalse(viewModel.narrowingState.value.focusLost)
    }

    @Test
    fun `adding a line in the window grows it and keeps the whole input`() = runTest {
        val viewModel = viewModel(
            FakeEditorRepository(EditorLoadResult.Loaded(narrowBuffer)),
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            narrowingSession = narrowedSession(),
        )
        viewModel.load()
        advanceUntilIdle()
        assertEquals("* B\nbody\n", viewModel.narrowingState.value.window?.let {
            (viewModel.state.value as EditorState.Loaded).buffer.windowText(it)
        })

        // The user appends one line inside the narrowed range.
        viewModel.onTextChanged("* B\nbody\nextra\n")

        val window = viewModel.narrowingState.value.window
        assertEquals(EditorWindow(startLine = 1, endExclusive = 4), window)
        var buffer = (viewModel.state.value as EditorState.Loaded).buffer
        assertEquals("* B\nbody\nextra\n", buffer.windowText(window!!))
        assertEquals("* A\n* B\nbody\nextra\n* C\n", buffer.text())

        // A further keystroke (one character) must not lose the new line.
        viewModel.onTextChanged("* B\nbody\nextraX\n")

        buffer = (viewModel.state.value as EditorState.Loaded).buffer
        val grown = viewModel.narrowingState.value.window!!
        assertEquals(EditorWindow(startLine = 1, endExclusive = 4), grown)
        assertEquals("* B\nbody\nextraX\n", buffer.windowText(grown))
        assertEquals("* A\n* B\nbody\nextraX\n* C\n", buffer.text())
        // Bytes outside the window are untouched on every step.
        assertTrue(buffer.text().startsWith("* A\n"))
        assertTrue(buffer.text().endsWith("* C\n"))
    }

    @Test
    fun `stale range whose first line is not the focus headline is not applied`() = runTest {
        // The range points at "* A" while the session focuses "B": lines shifted
        // since the outline resolved the range.
        val session = NarrowingSession().apply {
            setFocus("todo.org", OutlineFocus(title = "B", level = 2, startLine = 1), 0..2)
        }
        val viewModel = viewModel(
            FakeEditorRepository(EditorLoadResult.Loaded(narrowBuffer)),
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            narrowingSession = session,
        )

        viewModel.load()
        advanceUntilIdle()

        val narrowing = viewModel.narrowingState.value
        assertFalse(narrowing.isNarrowed)
        assertEquals(null, narrowing.window)
        assertTrue(narrowing.focusLost)
    }

    @Test
    fun `undo of an added line restores the narrower window`() = runTest {
        val viewModel = viewModel(
            FakeEditorRepository(EditorLoadResult.Loaded(narrowBuffer)),
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            narrowingSession = narrowedSession(),
        )
        viewModel.load()
        advanceUntilIdle()
        viewModel.onTextChanged("* B\nbody\nextra\n")
        assertEquals(EditorWindow(1, 4), viewModel.narrowingState.value.window)

        viewModel.undo()

        val buffer = (viewModel.state.value as EditorState.Loaded).buffer
        val window = viewModel.narrowingState.value.window
        assertEquals(EditorWindow(1, 3), window)
        assertEquals("* B\nbody\n", buffer.windowText(window!!))
        assertEquals("* A\n* B\nbody\n* C\n", buffer.text())

        viewModel.redo()

        val redone = (viewModel.state.value as EditorState.Loaded).buffer
        val redoneWindow = viewModel.narrowingState.value.window
        assertEquals(EditorWindow(1, 4), redoneWindow)
        assertEquals("* B\nbody\nextra\n", redone.windowText(redoneWindow!!))
    }

    // --- M-x editor commands (S-038 §5.6, ред. M53, T-235) ------------------

    private val mxBuffer = EditorBuffer.fromText("* TODO Task\nBody\n")

    private suspend fun TestScope.loadedMx(
        buffer: EditorBuffer = mxBuffer,
        saveRepository: FakeSaveRepository = FakeSaveRepository(),
        session: NarrowingSession = NarrowingSession(),
        initialStartLine: Int? = null,
    ): EditorViewModel {
        val viewModel = viewModel(
            FakeEditorRepository(EditorLoadResult.Loaded(buffer)),
            saveRepository = saveRepository,
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            narrowingSession = session,
            initialStartLine = initialStartLine,
        )
        viewModel.load()
        advanceUntilIdle()
        return viewModel
    }

    @Test
    fun `mx org-todo cycles the headline under the cursor as one undo step`() = runTest {
        val saveRepository = FakeSaveRepository()
        val viewModel = loadedMx(saveRepository = saveRepository)
        // Курсор в теле (строка 1): смещение 13 в LF-пространстве буфера.
        val cursor = "* TODO Task\n".length + 1

        assertTrue(viewModel.mxCycleTodo(cursor, TodoKeywordSet.DEFAULT))

        val loaded = viewModel.state.value as EditorState.Loaded
        assertEquals("* NEXT Task\nBody\n", loaded.buffer.text())
        assertTrue(viewModel.isDirty)
        assertTrue(viewModel.historyState.value.canUndo)
        // Без форс-сейва: пайплайн сохранения не вызван, статус Idle.
        assertEquals(0, saveRepository.calls)
        assertEquals(EditorSaveState.Idle, viewModel.saveState.value)

        // Один шаг undo возвращает исходный буфер целиком.
        assertTrue(viewModel.undo())
        val undone = viewModel.state.value as EditorState.Loaded
        assertEquals("* TODO Task\nBody\n", undone.buffer.text())
        assertFalse(viewModel.historyState.value.canUndo)
        assertTrue(viewModel.historyState.value.canRedo)
    }

    @Test
    fun `mx org-todo without a headline leaves the buffer untouched`() = runTest {
        val plain = EditorBuffer.fromText("plain text\nmore text\n")
        val viewModel = loadedMx(buffer = plain)

        assertFalse(viewModel.mxCycleTodo(0, TodoKeywordSet.DEFAULT))
        assertNull(viewModel.mxHeadingLine(0))

        val loaded = viewModel.state.value as EditorState.Loaded
        assertSame(plain, loaded.buffer)
        assertFalse(viewModel.isDirty)
        assertFalse(viewModel.historyState.value.canUndo)
    }

    @Test
    fun `mx narrow-to-subtree narrows the editor and widen restores the file`() = runTest {
        val buffer = EditorBuffer.fromText("* A\none\n* B\ntwo\n")
        val viewModel = loadedMx(buffer = buffer)

        assertTrue(viewModel.mxNarrowToSubtree(0))

        assertEquals(EditorWindow(0, 2), viewModel.narrowingState.value.window)
        assertEquals("A", viewModel.narrowingState.value.title)
        assertFalse("narrowing must not dirty the buffer", viewModel.isDirty)

        viewModel.showWholeFile()
        assertNull(viewModel.narrowingState.value.window)
    }

    @Test
    fun `mx clock-in and clock-out change the live buffer as undoable edits`() = runTest {
        val viewModel = loadedMx(buffer = EditorBuffer.fromText("* Task\nBody\n"))

        assertEquals(MxClockResult.OK, viewModel.mxClockIn(0))
        val withClock = (viewModel.state.value as EditorState.Loaded).buffer.text()
        assertTrue(withClock, withClock.contains(":LOGBOOK:"))
        assertTrue(withClock, withClock.contains("CLOCK: ["))
        assertTrue(viewModel.isDirty)
        assertEquals(MxClockResult.ALREADY, viewModel.mxClockIn(0))

        assertEquals(MxClockResult.OK, viewModel.mxClockOut())
        val closed = (viewModel.state.value as EditorState.Loaded).buffer.text()
        assertTrue(closed, closed.contains("--["))
        assertEquals(MxClockResult.NO_ACTIVE, viewModel.mxClockOut())

        // Each clock action is one undo step; the first undo removes the close.
        assertTrue(viewModel.undo())
        val reopened = (viewModel.state.value as EditorState.Loaded).buffer.text()
        assertFalse(reopened, reopened.contains("--["))
    }

    @Test
    fun `mx clock and narrow commands without a headline leave the buffer untouched`() = runTest {
        val plain = EditorBuffer.fromText("plain text\n")
        val viewModel = loadedMx(buffer = plain)

        assertFalse(viewModel.mxNarrowToSubtree(0))
        assertEquals(MxClockResult.NO_HEADLINE, viewModel.mxClockIn(0))
        assertEquals(MxClockResult.NO_ACTIVE, viewModel.mxClockOut())
        assertSame(plain, (viewModel.state.value as EditorState.Loaded).buffer)
        assertFalse(viewModel.isDirty)
    }

    @Test
    fun `mx org-todo uses the file directive over the app fallback`() = runTest {
        val buffer = EditorBuffer.fromText("#+TODO: OPEN | CLOSED\n* OPEN Task\n")
        val viewModel = loadedMx(buffer = buffer)
        // Курсор на заголовке (строка 1), не на директиве.
        val cursor = buffer[0].length + 1

        assertTrue(viewModel.mxCycleTodo(cursor, TodoKeywordSet.DEFAULT))

        val loaded = viewModel.state.value as EditorState.Loaded
        assertEquals("#+TODO: OPEN | CLOSED\n* CLOSED Task\n", loaded.buffer.text())
    }

    @Test
    fun `mx org-todo inserts into a bare headline and removes after the last keyword`() = runTest {
        val bare = loadedMx(buffer = EditorBuffer.fromText("* Task\n"))
        assertTrue(bare.mxCycleTodo(0, TodoKeywordSet.DEFAULT))
        assertEquals(
            "* TODO Task\n",
            (bare.state.value as EditorState.Loaded).buffer.text(),
        )

        val last = loadedMx(buffer = EditorBuffer.fromText("* CANCEL Task\n"))
        assertTrue(last.mxCycleTodo(0, TodoKeywordSet.DEFAULT))
        assertEquals(
            "* Task\n",
            (last.state.value as EditorState.Loaded).buffer.text(),
        )
    }

    @Test
    fun `mx planning set replace and remove are single buffer changes`() = runTest {
        val saveRepository = FakeSaveRepository()
        val viewModel = loadedMx(saveRepository = saveRepository)
        val date = LocalDate.of(2026, 11, 22)

        assertTrue(viewModel.mxSetPlanningAt(0, PlanningDate.Type.SCHEDULED, date))
        assertEquals(
            "* TODO Task\nSCHEDULED: <2026-11-22 Sun>\nBody\n",
            (viewModel.state.value as EditorState.Loaded).buffer.text(),
        )
        assertTrue(viewModel.isDirty)
        assertEquals(0, saveRepository.calls)
        assertEquals(date, viewModel.mxPlanningDateAt(0, PlanningDate.Type.SCHEDULED))
        assertNull(viewModel.mxPlanningDateAt(0, PlanningDate.Type.DEADLINE))

        // Замена существующей даты — строка не дублируется.
        val replacement = LocalDate.of(2026, 12, 1)
        assertTrue(viewModel.mxSetPlanningAt(0, PlanningDate.Type.SCHEDULED, replacement))
        assertEquals(
            "* TODO Task\nSCHEDULED: <2026-12-01 Tue>\nBody\n",
            (viewModel.state.value as EditorState.Loaded).buffer.text(),
        )

        // Удаление единственной записи убирает строку; undo откатывает по шагу.
        assertTrue(viewModel.mxSetPlanningAt(0, PlanningDate.Type.SCHEDULED, null))
        assertEquals(
            "* TODO Task\nBody\n",
            (viewModel.state.value as EditorState.Loaded).buffer.text(),
        )
        assertTrue(viewModel.undo())
        assertEquals(
            "* TODO Task\nSCHEDULED: <2026-12-01 Tue>\nBody\n",
            (viewModel.state.value as EditorState.Loaded).buffer.text(),
        )
        assertTrue(viewModel.undo())
        assertEquals(
            "* TODO Task\nSCHEDULED: <2026-11-22 Sun>\nBody\n",
            (viewModel.state.value as EditorState.Loaded).buffer.text(),
        )
        assertTrue(viewModel.undo())
        assertEquals("* TODO Task\nBody\n", (viewModel.state.value as EditorState.Loaded).buffer.text())
        assertFalse(viewModel.historyState.value.canUndo)
    }

    @Test
    fun `mx planning on a non-headline is rejected without a change`() = runTest {
        val viewModel = loadedMx()

        assertFalse(viewModel.mxSetPlanningAt(1, PlanningDate.Type.SCHEDULED, LocalDate.of(2026, 11, 22)))

        assertSame(mxBuffer, (viewModel.state.value as EditorState.Loaded).buffer)
        assertFalse(viewModel.historyState.value.canUndo)
    }

    @Test
    fun `mx planning date reads only the planning line of the headline`() = runTest {
        val buffer = EditorBuffer.fromText(
            "* Task\nSCHEDULED: <2026-11-20 Fri> DEADLINE: <2026-12-01 Tue>\n" +
                "Body with <2026-11-21 Sat> timestamp\n",
        )
        val viewModel = loadedMx(buffer = buffer)

        assertEquals(
            LocalDate.of(2026, 11, 20),
            viewModel.mxPlanningDateAt(0, PlanningDate.Type.SCHEDULED),
        )
        assertEquals(
            LocalDate.of(2026, 12, 1),
            viewModel.mxPlanningDateAt(0, PlanningDate.Type.DEADLINE),
        )
        // Timestamp в теле — не planning-строка заголовка.
        assertNull(viewModel.mxPlanningDateAt(2, PlanningDate.Type.SCHEDULED))
    }

    @Test
    fun `mx planning insert inside a narrowed subtree grows the focus window`() = runTest {
        val viewModel = loadedMx(buffer = narrowBuffer, session = narrowedSession())
        assertEquals(EditorWindow(1, 3), viewModel.narrowingState.value.window)
        // Курсор в теле «* B» (строка 2): заголовок под курсором — строка 1.
        val cursor = "* A\n* B\n".length + 1
        assertEquals(1, viewModel.mxHeadingLine(cursor))

        assertTrue(viewModel.mxSetPlanningAt(1, PlanningDate.Type.SCHEDULED, LocalDate.of(2026, 11, 22)))

        // Окно сужения выросло вместе со вставленной planning-строкой.
        val window = viewModel.narrowingState.value.window
        assertEquals(EditorWindow(1, 4), window)
        val buffer = (viewModel.state.value as EditorState.Loaded).buffer
        assertEquals(
            "* B\nSCHEDULED: <2026-11-22 Sun>\nbody\n",
            buffer.windowText(window!!),
        )
        // Полный буфер сохранён вне сужения.
        assertEquals(
            "* A\n* B\nSCHEDULED: <2026-11-22 Sun>\nbody\n* C\n",
            buffer.text(),
        )
    }

    @Test
    fun `mx org-todo in the windowed editor edits the headline outside the window`() = runTest {
        // Заголовок — строка 0, дальше 8000 строк тела (~260 КиБ, оконный
        // режим S-029). Окно открыто далеко от заголовка (initialStartLine).
        val text = buildString {
            append("* TODO Root\n")
            for (index in 0 until 8000) {
                append("body ").append(index).append(' ').append("x".repeat(20)).append('\n')
            }
        }
        val viewModel = loadedMx(
            buffer = EditorBuffer.fromText(text),
            initialStartLine = 5000,
        )
        val windowState = viewModel.windowState.value
        assertTrue(windowState.isWindowed)
        assertTrue(windowState.window!!.startLine > 0)
        // Курсор в начале видимого окна — абсолютное LF-смещение.
        val cursor = windowState.startOffset + 2

        // Скан вверх от строки ~5000 находит заголовок ВНЕ окна (строка 0).
        assertEquals(0, viewModel.mxHeadingLine(cursor))
        assertTrue(viewModel.mxCycleTodo(cursor, TodoKeywordSet.DEFAULT))

        val buffer = (viewModel.state.value as EditorState.Loaded).buffer
        assertEquals("* NEXT Root", buffer[0])
        assertTrue(viewModel.isDirty)
        // Окно не обязано прыгать к заголовку: правка применена к полному буферу.
        assertTrue(viewModel.windowState.value.window!!.startLine > 0)
        assertTrue(viewModel.undo())
        assertEquals("* TODO Root", (viewModel.state.value as EditorState.Loaded).buffer[0])
    }

    // --- org-id-get-create (S-009 §18 FR-ID7, T-236) -----------------------

    private val uuidPattern =
        Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")

    @Test
    fun `mx org-id-get-create inserts a UUID drawer as one undo step`() = runTest {
        val saveRepository = FakeSaveRepository()
        val viewModel = loadedMx(
            buffer = EditorBuffer.fromText("* Task\nBody\n"),
            saveRepository = saveRepository,
        )
        // Курсор в теле (строка 1): заголовок под курсором — строка 0.
        val cursor = "* Task\n".length + 1

        assertEquals(MxCreateIdResult.CREATED, viewModel.mxCreateId(cursor))

        val text = (viewModel.state.value as EditorState.Loaded).buffer.text()
        val uuid = uuidPattern.find(text)?.value
        assertTrue("a UUID was written", uuid != null)
        assertEquals("* Task\n:PROPERTIES:\n:ID: $uuid\n:END:\nBody\n", text)
        assertTrue(viewModel.isDirty)
        assertTrue(viewModel.historyState.value.canUndo)
        // Без форс-сейва (паттерн T-235).
        assertEquals(0, saveRepository.calls)
        assertEquals(EditorSaveState.Idle, viewModel.saveState.value)
        // Журнал: outcome=created, UUID не логируется.
        val record = AppLog.log.recentRecords().single { it.name == "ui.id.create" }
        assertEquals(mapOf("outcome" to "created"), record.attributes)

        // Один шаг undo возвращает исходный буфер; redo — тот же UUID.
        assertTrue(viewModel.undo())
        assertEquals(
            "* Task\nBody\n",
            (viewModel.state.value as EditorState.Loaded).buffer.text(),
        )
        assertFalse(viewModel.historyState.value.canUndo)
        assertTrue(viewModel.redo())
        assertEquals(text, (viewModel.state.value as EditorState.Loaded).buffer.text())
    }

    @Test
    fun `mx org-id-get-create with an existing ID keeps the buffer untouched`() = runTest {
        val existing = EditorBuffer.fromText(
            "* Task\n:PROPERTIES:\n:ID: existing-value\n:END:\nBody\n",
        )
        val viewModel = loadedMx(buffer = existing)

        assertEquals(MxCreateIdResult.EXISTS, viewModel.mxCreateId(0))

        assertSame(existing, (viewModel.state.value as EditorState.Loaded).buffer)
        assertFalse(viewModel.isDirty)
        assertFalse(viewModel.historyState.value.canUndo)
        val record = AppLog.log.recentRecords().single { it.name == "ui.id.create" }
        assertEquals(mapOf("outcome" to "exists"), record.attributes)
    }

    @Test
    fun `mx org-id-get-create treats a lower-case id key as existing — ignoreCase`() = runTest {
        // Уточнение владельца 2026-11-23 (FR-ID1/ID7 ред.): ключ ID без учёта
        // регистра, как org-entry-get в Emacs.
        val existing = EditorBuffer.fromText(
            "* Task\n:PROPERTIES:\n:id: lower-case\n:END:\nBody\n",
        )
        val viewModel = loadedMx(buffer = existing)

        assertEquals(MxCreateIdResult.EXISTS, viewModel.mxCreateId(0))

        assertSame(existing, (viewModel.state.value as EditorState.Loaded).buffer)
        assertFalse(viewModel.historyState.value.canUndo)
    }

    @Test
    fun `mx org-id-get-create without a headline leaves the buffer untouched`() = runTest {
        val plain = EditorBuffer.fromText("plain text\nmore text\n")
        val viewModel = loadedMx(buffer = plain)

        assertEquals(MxCreateIdResult.NO_HEADLINE, viewModel.mxCreateId(0))

        assertSame(plain, (viewModel.state.value as EditorState.Loaded).buffer)
        assertFalse(viewModel.isDirty)
        assertFalse(viewModel.historyState.value.canUndo)
        assertTrue(AppLog.log.recentRecords().none { it.name == "ui.id.create" })
    }

    @Test
    fun `mx org-id-get-create inserts after the planning line and grows the window`() = runTest {
        // Planning-строка остаётся сразу под заголовком, drawer — за ней
        // (PropertiesEditor); сужение растёт вместе со вставленными строками.
        val viewModel = loadedMx(buffer = narrowBuffer, session = narrowedSession())
        assertEquals(EditorWindow(1, 3), viewModel.narrowingState.value.window)
        val cursor = "* A\n* B\n".length + 1

        assertEquals(MxCreateIdResult.CREATED, viewModel.mxCreateId(cursor))

        val buffer = (viewModel.state.value as EditorState.Loaded).buffer
        val uuid = uuidPattern.find(buffer.text())?.value
        assertTrue(uuid != null)
        assertEquals(
            "* A\n* B\n:PROPERTIES:\n:ID: $uuid\n:END:\nbody\n* C\n",
            buffer.text(),
        )
        assertEquals(EditorWindow(1, 6), viewModel.narrowingState.value.window)
    }

    // --- Windowed editor (S-029, ADR-0020, T-159) --------------------------

    /** ~260 KiB / 8000 lines — above the 150 KiB windowed-editor threshold. */
    private fun largeBuffer(
        lineCount: Int = 8000,
        ending: String = "\n",
    ): EditorBuffer {
        val text = buildString {
            for (index in 0 until lineCount) {
                append("* line ")
                append(index)
                append(' ')
                append("x".repeat(20))
                append(ending)
            }
        }
        return EditorBuffer.fromText(text)
    }

    private fun viewModel(
        repository: EditorDocumentRepository,
        saveRepository: EditorSaveRepository = FakeSaveRepository(),
        ioDispatcher: kotlinx.coroutines.CoroutineDispatcher = mainDispatcher,
        narrowingSession: NarrowingSession = NarrowingSession(),
        initialStartLine: Int? = null,
    ): EditorViewModel = EditorViewModel(
        relativePath = "todo.org",
        repository = repository,
        saveRepository = saveRepository,
        narrowingSession = narrowingSession,
        initialStartLine = initialStartLine,
        ioDispatcher = ioDispatcher,
    )

    private suspend fun TestScope.loadedWindowed(
        buffer: EditorBuffer = largeBuffer(),
        session: NarrowingSession = NarrowingSession(),
        initialStartLine: Int? = null,
    ): EditorViewModel {
        val viewModel = viewModel(
            FakeEditorRepository(EditorLoadResult.Loaded(buffer)),
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            narrowingSession = session,
            initialStartLine = initialStartLine,
        )
        viewModel.load()
        advanceUntilIdle()
        return viewModel
    }

    @Test
    fun `large documents expose a window, small ones keep the whole-file path`() = runTest {
        val small = viewModel(FakeEditorRepository(EditorLoadResult.Loaded(buffer)))
        small.load()
        advanceUntilIdle()
        assertEquals(null, small.windowState.value.window)
        assertFalse(small.windowState.value.isWindowed)

        val large = loadedWindowed()
        val window = large.windowState.value.window
        assertTrue(window != null)
        assertTrue(window!!.endExclusive <= large.buffer().lineCount)
        assertTrue(window.startLine >= 0)
    }

    @Test
    fun `window edit leaves bytes outside the window byte-identical`() = runTest {
        val original = largeBuffer()
        val viewModel = loadedWindowed(original)
        val window = viewModel.windowState.value.window!!
        val shown = original.windowText(window)

        // Change the very last line held by the window: content outside the
        // window starts right after it.
        val edited = shown.replaceFirst("* line 0 ", "* line 0 EDITED ")

        viewModel.onWindowTextChanged(window, edited)

        val loaded = viewModel.state.value as EditorState.Loaded
        val expected = original.text().replaceFirst("* line 0 ", "* line 0 EDITED ")
        assertEquals(expected, loaded.buffer.text())
        assertTrue(loaded.buffer.toBytes().contentEquals(expected.toByteArray()))
        // Bytes after the window (everything from its end line on) untouched.
        assertEquals(
            original.windowText(EditorWindow(window.endExclusive, original.lineCount)),
            loaded.buffer.windowText(EditorWindow(window.endExclusive, loaded.buffer.lineCount)),
        )
        assertTrue(viewModel.isDirty)
    }

    @Test
    fun `window edit at the window end keeps the following lines intact`() = runTest {
        val original = largeBuffer()
        val viewModel = loadedWindowed(original)
        val window = viewModel.windowState.value.window!!
        val lastWindowLine = window.endExclusive - 1
        val shown = original.windowText(window)
        val edited = shown.replaceFirst("* line $lastWindowLine ", "* line $lastWindowLine EDITED ")

        viewModel.onWindowTextChanged(window, edited)

        val loaded = viewModel.state.value as EditorState.Loaded
        val expected = original.text()
            .replaceFirst("* line $lastWindowLine ", "* line $lastWindowLine EDITED ")
        assertEquals(expected, loaded.buffer.text())
        assertTrue(loaded.buffer.toBytes().contentEquals(expected.toByteArray()))
    }

    @Test
    fun `undo and redo across a window edit restore text and the window`() = runTest {
        val original = largeBuffer()
        val viewModel = loadedWindowed(original)
        val window = viewModel.windowState.value.window!!
        val shown = original.windowText(window)
        val edited = shown.replaceFirst("* line 5 ", "* line 5 EDITED ")
        viewModel.onWindowTextChanged(window, edited)
        val editedBuffer = viewModel.buffer()

        viewModel.undo()

        assertEquals(original.text(), viewModel.buffer().text())
        assertEquals(window, viewModel.windowState.value.window)
        assertTrue(viewModel.historyState.value.canRedo)

        viewModel.redo()

        assertEquals(editedBuffer.text(), viewModel.buffer().text())
        assertTrue(viewModel.historyState.value.canUndo)
    }

    @Test
    fun `windowed narrowing keeps the window inside the focus range`() = runTest {
        val lines = MutableList(8000) { index -> "* line $index ${"x".repeat(20)}" }
        lines[40] = "* Focus Point ${"x".repeat(20)}"
        val original = EditorBuffer.fromText(lines.joinToString("\n", postfix = "\n"))
        val session = NarrowingSession().apply {
            setFocus("todo.org", OutlineFocus(title = "Focus Point", level = 1, startLine = 40), 40..139)
        }
        val viewModel = loadedWindowed(original, session)

        val narrowing = viewModel.narrowingState.value
        assertEquals(EditorWindow(40, 140), narrowing.window)
        val window = viewModel.windowState.value.window!!
        assertTrue(window.startLine >= 40)
        assertTrue(window.endExclusive <= 140)

        val shown = original.windowText(window)
        val edited = shown.replaceFirst("* Focus Point ", "* Focus Point EDITED ")
        viewModel.onWindowTextChanged(window, edited)

        val loaded = viewModel.state.value as EditorState.Loaded
        // Bytes outside the focus range are untouched.
        assertEquals(
            original.windowText(EditorWindow(0, 40)),
            loaded.buffer.windowText(EditorWindow(0, 40)),
        )
        assertEquals(
            original.windowText(EditorWindow(140, original.lineCount)),
            loaded.buffer.windowText(EditorWindow(140, loaded.buffer.lineCount)),
        )
        // The outer focus range is preserved (not replaced by the small window).
        assertEquals(EditorWindow(40, 140), viewModel.narrowingState.value.window)
        assertTrue(viewModel.windowState.value.window!!.startLine >= 40)
        assertTrue(viewModel.windowState.value.window!!.endExclusive <= 140)
    }

    @Test
    fun `windowed re-entry applies a focus set after the buffer was loaded`() = runTest {
        val session = NarrowingSession()
        val viewModel = loadedWindowed(session = session)
        assertFalse(viewModel.narrowingState.value.isNarrowed)

        session.setFocus(
            "todo.org",
            OutlineFocus(title = "line 500", level = 1, startLine = 500),
            500..599,
        )
        viewModel.loadOnEnter()
        advanceUntilIdle()

        assertEquals(EditorWindow(500, 600), viewModel.narrowingState.value.window)
        val window = viewModel.windowState.value.window!!
        assertTrue(window.startLine >= 500)
        assertTrue(window.endExclusive <= 600)
    }

    @Test
    fun `initial start line centers the window and the cursor`() = runTest {
        val original = largeBuffer()
        val viewModel = loadedWindowed(original, initialStartLine = 6000)

        val window = viewModel.windowState.value.window!!
        assertTrue(6000 in window.startLine until window.endExclusive)
        val expectedOffset = original.lines.take(6000).sumOf { it.length + 1 }
        assertEquals(expectedOffset, viewModel.selectionRequest.value?.start)
        assertEquals(expectedOffset, viewModel.selectionRequest.value?.end)
    }

    @Test
    fun `initial start line at the end of the file is clamped into the window`() = runTest {
        val original = largeBuffer()
        val viewModel = loadedWindowed(original, initialStartLine = 7999)

        val window = viewModel.windowState.value.window!!
        assertTrue(7999 in window.startLine until window.endExclusive)
        assertEquals(original.lineCount, window.endExclusive)
    }

    @Test
    fun `windowed offset mapping round trips`() = runTest {
        val viewModel = loadedWindowed()
        viewModel.onWindowScrolledToLine(5000)
        val window = viewModel.windowState.value.window!!
        assertTrue(5000 in window.startLine until window.endExclusive)

        for (local in listOf(0, 1, 100, 1000)) {
            val absolute = viewModel.toAbsoluteOffset(local)
            assertTrue(absolute != null)
            assertEquals(local, viewModel.toLocalOffset(absolute!!))
        }
    }

    @Test
    fun `window edit preserves CRLF separators of unchanged lines`() = runTest {
        val original = largeBuffer(ending = "\r\n")
        val viewModel = loadedWindowed(original)
        val window = viewModel.windowState.value.window!!
        val shown = original.windowText(window)
        val edited = shown.replaceFirst("* line 3 ", "* line 3 EDITED ")

        viewModel.onWindowTextChanged(window, edited)

        val loaded = viewModel.state.value as EditorState.Loaded
        val expected = original.text().replaceFirst("* line 3 ", "* line 3 EDITED ")
        assertEquals(expected, loaded.buffer.text())
        assertTrue(loaded.buffer.toBytes().contentEquals(expected.toByteArray()))
    }

    @Test
    fun `window shift writes perf editor window with lines bytes and shifts`() = runTest {
        val viewModel = loadedWindowed()

        val initial = windowMetricRecords()
        assertEquals(1, initial.size)
        assertEquals("0", initial.single().attributes["shifts"])
        assertEquals(
            viewModel.windowState.value.window!!.let { it.endExclusive - it.startLine }.toString(),
            initial.single().attributes["lines"],
        )

        viewModel.onWindowScrolledToLine(5000)

        val shifted = windowMetricRecords()
        assertEquals(2, shifted.size)
        val window = viewModel.windowState.value.window!!
        val record = shifted.last()
        assertEquals("1", record.attributes["shifts"])
        assertEquals((window.endExclusive - window.startLine).toString(), record.attributes["lines"])
        assertEquals(window.startLine.toString(), record.attributes["start"])
        val bytes = record.attributes["bytes"]!!.toInt()
        assertTrue(bytes > 0)
        // The window respects the policy byte cap (64 KiB by default).
        assertTrue(bytes <= 64 * 1024)

        // Re-reporting the same viewport publishes the same range: no duplicate
        // record (a recomposition/selection update inside the window behaves the
        // same way).
        viewModel.onWindowScrolledToLine(5000)
        assertEquals(2, windowMetricRecords().size)
    }

    @Test
    fun `whole-file editing writes no window metric`() = runTest {
        val viewModel = viewModel(FakeEditorRepository(EditorLoadResult.Loaded(buffer)))
        viewModel.load()
        advanceUntilIdle()

        viewModel.onTextChanged("* TODO Task\nChanged\n")

        assertTrue(windowMetricRecords().isEmpty())
    }

    private fun windowMetricRecords() =
        AppLog.log.recentRecords().filter { it.name == "perf.editor.window" }

    // --- T-162: window coordinate desync regression ------------------------

    private fun EditorBuffer.offsetOfLine(line: Int): Int =
        lines.take(line).sumOf { it.length + 1 }

    /**
     * AC-1/AC-2 (T-162): 21 insertions at a fixed absolute cursor while the
     * window moves under the cursor (cursor-driven chunk shift). The final
     * document must be the original plus exactly the typed marker — every byte,
     * no text pushed into the shifted window — and the number of real window
     * shifts must stay in the units (the gate saw 2196 events / hundreds of
     * shifts).
     */
    @Test
    fun `typing with cursor-driven window shifts keeps the document byte-exact`() = runTest {
        val original = largeBuffer()
        val viewModel = loadedWindowed(original)
        val marker = "T161-MARKER-LARGE-E2E"
        var cursor = original.offsetOfLine(380) + 5
        val insertedAt = cursor

        for (character in marker) {
            val window = viewModel.windowState.value.window ?: error("no window")
            val windowStart = viewModel.windowState.value.startOffset
            val fieldText = viewModel.buffer().windowText(window)
            val local = cursor - windowStart
            assertTrue(
                "cursor $local outside window text ${fieldText.length}",
                local in 0..fieldText.length,
            )
            val newText = fieldText.substring(0, local) + character + fieldText.substring(local)
            viewModel.onWindowTextChanged(window, newText)
            cursor += 1
            viewModel.onSelectionChanged(cursor, cursor)
        }

        val expected = original.text().let { text ->
            text.substring(0, insertedAt) + marker + text.substring(insertedAt)
        }
        assertEquals(expected, viewModel.buffer().text())
        assertTrue(viewModel.buffer().toBytes().contentEquals(expected.toByteArray()))
        assertTrue(
            "window shifts per typing session: ${viewModel.windowShifts}",
            viewModel.windowShifts <= 5,
        )
    }

    /**
     * AC-1 (T-162) race: the VM has already published a shifted window while
     * the field still shows the previous one. A late keystroke must be applied
     * to the window the field actually showed (consistent `(window, text)`
     * pair) and re-anchor the controller — never write the old text into the
     * new range.
     */
    @Test
    fun `late edit from the previous window re-anchors instead of corrupting the new range`() = runTest {
        val original = largeBuffer()
        val viewModel = loadedWindowed(original)
        val firstWindow = viewModel.windowState.value.window!!
        val firstText = original.windowText(firstWindow)

        // Cursor reaches the margin: the VM publishes a different window; the
        // field has not re-synchronised yet.
        val cursor = original.offsetOfLine(380)
        viewModel.onSelectionChanged(cursor, cursor)
        val shifted = viewModel.windowState.value.window!!
        assertTrue(shifted != firstWindow)

        val edited = firstText.replaceFirst("* line 0 ", "* line 0 STALE ")
        viewModel.onWindowTextChanged(firstWindow, edited)

        val expected = original.text().replaceFirst("* line 0 ", "* line 0 STALE ")
        assertEquals(expected, viewModel.buffer().text())
        assertTrue(viewModel.buffer().toBytes().contentEquals(expected.toByteArray()))
        // The controller follows the field's window, not the newer one.
        assertEquals(firstWindow.startLine, viewModel.windowState.value.window!!.startLine)
        // One shift to the cursor, one re-anchor back to the field's window.
        assertTrue(viewModel.windowShifts <= 2)
    }

    // --- Org tables (S-033 FR-B, T-183) ------------------------------------

    /** Unaligned 3-column table under a headline. */
    private val tableText = "* TODO Table\n" +
        "| a | bb | c |\n" +
        "| dddd | e | ff |\n" +
        "| g | hh | i |\n"

    /** The same table after `OrgTable.alignAt` (widths 4 / 2 / 2). */
    private val alignedTableText = "* TODO Table\n" +
        "| a    | bb | c  |\n" +
        "| dddd | e  | ff |\n" +
        "| g    | hh | i  |\n"

    private fun tableRecords(event: String) =
        AppLog.log.recentRecords().filter { it.name == event }

    @Test
    fun `table tab aligns the whole buffer publishes the next cell and undoes in one step`() = runTest {
        val original = EditorBuffer.fromText(tableText)
        val viewModel = viewModel(FakeEditorRepository(EditorLoadResult.Loaded(original)))
        viewModel.load()
        advanceUntilIdle()

        // Cursor in the first cell of the first table line (line 1).
        val offset = original.offsetOfLine(1) + 2
        assertTrue(viewModel.onTableTab(offset))

        val loaded = viewModel.state.value as EditorState.Loaded
        assertEquals(alignedTableText, loaded.buffer.text())
        assertTrue(viewModel.isDirty)
        assertEquals(EditorSaveState.Idle, viewModel.saveState.value)

        // Cursor: start of the content of the next cell (second column, row one).
        val expectedCursor = original.offsetOfLine(1) + "| a    | ".length
        val request = viewModel.selectionRequest.value
        assertEquals(expectedCursor, request?.start)
        assertEquals(expectedCursor, request?.end)

        val journal = tableRecords(EditorViewModel.TABLE_ALIGN_EVENT).single()
        assertEquals("ok", journal.attributes["result"])
        assertEquals("3", journal.attributes["columns"])
        assertEquals("3", journal.attributes["lines"])

        // One history entry for the whole alignment (TC-8, edge case 7).
        assertTrue(viewModel.undo())
        assertEquals(tableText, viewModel.buffer().text())
        assertFalse(viewModel.historyState.value.canUndo)
    }

    @Test
    fun `table tab aligns a table crossing the window edge and keeps the window`() = runTest {
        val lines = MutableList(8000) { index -> "* line $index ${"x".repeat(20)}" }
        // The initial window holds 400 lines; the table starts just before its
        // end and runs past it (edge case 6).
        val tableStart = 397
        lines[tableStart] = "| a | bb | c |"
        lines[tableStart + 1] = "| dddd | e | ff |"
        lines[tableStart + 2] = "| g | hh | i |"
        lines[tableStart + 3] = "| j | kk | l |"
        lines[tableStart + 4] = "| m | nn | o |"
        val original = EditorBuffer.fromText(lines.joinToString("\n", postfix = "\n"))
        val viewModel = loadedWindowed(original)
        val window = viewModel.windowState.value.window!!
        assertTrue("table must cross the window end: $window", window.endExclusive in tableStart until tableStart + 5)

        val offset = original.offsetOfLine(tableStart) + 2
        assertTrue(viewModel.onTableTab(offset))

        val loaded = viewModel.state.value as EditorState.Loaded
        assertEquals("| a    | bb | c  |", loaded.buffer[tableStart])
        assertEquals("| dddd | e  | ff |", loaded.buffer[tableStart + 1])
        // Rows past the window end are realigned too: the edit is whole-buffer.
        assertEquals("| g    | hh | i  |", loaded.buffer[tableStart + 2])
        assertEquals("| j    | kk | l  |", loaded.buffer[tableStart + 3])
        assertEquals("| m    | nn | o  |", loaded.buffer[tableStart + 4])
        assertEquals(original.lineCount, loaded.buffer.lineCount)
        assertEquals(window, viewModel.windowState.value.window)

        val expectedCursor = loaded.buffer.lines.take(tableStart).sumOf { it.length + 1 } + 9
        assertEquals(expectedCursor, viewModel.selectionRequest.value?.start)
    }

    @Test
    fun `table move column swaps the column and the edge is a consumed no-op`() = runTest {
        val original = EditorBuffer.fromText(tableText)
        val viewModel = viewModel(FakeEditorRepository(EditorLoadResult.Loaded(original)))
        viewModel.load()
        advanceUntilIdle()

        val firstCell = original.offsetOfLine(1) + 2
        // First column + right: swaps the first and the second column.
        assertTrue(viewModel.onTableMoveColumn(firstCell, 1))

        val swapped = "* TODO Table\n" +
            "| bb | a    | c  |\n" +
            "| e  | dddd | ff |\n" +
            "| hh | g    | i  |\n"
        assertEquals(swapped, viewModel.buffer().text())
        // Cursor stays in the moved cell (now the second column, row one).
        assertEquals(
            viewModel.buffer().offsetOfLine(1) + "| bb | ".length,
            viewModel.selectionRequest.value?.start,
        )
        val journal = tableRecords(EditorViewModel.TABLE_MOVE_COLUMN_EVENT).single()
        assertEquals("ok", journal.attributes["result"])
        assertEquals("right", journal.attributes["delta"])
        assertEquals("3", journal.attributes["columns"])
        assertEquals("3", journal.attributes["lines"])

        // Last column + right: consumed (in a table) but a no-op — the buffer
        // object is not even replaced.
        val aligned = viewModel.buffer()
        val lastCell = aligned.offsetOfLine(1) + "| bb | a    | ".length
        assertTrue(viewModel.onTableMoveColumn(lastCell, 1))
        assertSame(aligned, viewModel.buffer())
        // First column + left: mirrored no-op.
        assertTrue(viewModel.onTableMoveColumn(aligned.offsetOfLine(1) + 2, -1))
        assertSame(aligned, viewModel.buffer())

        val noops = tableRecords(EditorViewModel.TABLE_MOVE_COLUMN_EVENT)
        assertEquals(3, noops.size)
        assertEquals(listOf("ok", "noop", "noop"), noops.map { it.attributes["result"] })
        assertEquals(listOf("right", "right", "left"), noops.map { it.attributes["delta"] })
    }

    @Test
    fun `table keys outside a table are not consumed`() = runTest {
        val original = EditorBuffer.fromText("* TODO Task\nBody\n")
        val viewModel = viewModel(FakeEditorRepository(EditorLoadResult.Loaded(original)))
        viewModel.load()
        advanceUntilIdle()

        assertFalse(viewModel.onTableTab(0))
        assertFalse(viewModel.onTableMoveColumn(original.offsetOfLine(1), 1))
        assertEquals("* TODO Task\nBody\n", viewModel.buffer().text())
        assertNull(viewModel.selectionRequest.value)
        assertTrue(AppLog.log.recentRecords().none { it.name.startsWith("ui.editor.table.") })
        // The insertTab path stays untouched: nothing was recorded in history.
        assertFalse(viewModel.historyState.value.canUndo)

        // A line that starts with `|` but has no closing bar is plain text
        // (edge case 9): Tab stays a literal tab.
        val unclosed = EditorBuffer.fromText("| a | b\n")
        val unclosedViewModel = viewModel(
            FakeEditorRepository(EditorLoadResult.Loaded(unclosed)),
        )
        unclosedViewModel.load()
        advanceUntilIdle()
        assertFalse(unclosedViewModel.onTableTab(0))
        assertEquals("| a | b\n", unclosedViewModel.buffer().text())
    }

    @Test
    fun `repeated tab in an aligned table moves the cursor without a second edit`() = runTest {
        val original = EditorBuffer.fromText(tableText)
        val viewModel = viewModel(FakeEditorRepository(EditorLoadResult.Loaded(original)))
        viewModel.load()
        advanceUntilIdle()

        val firstCell = original.offsetOfLine(1) + 2
        assertTrue(viewModel.onTableTab(firstCell))
        val aligned = viewModel.buffer()
        val firstToken = viewModel.selectionRequest.value!!.token
        val firstCursor = viewModel.selectionRequest.value!!.start

        // Already aligned: `changed = false`, but the key is consumed and the
        // cursor must jump to the next cell — otherwise the screen would insert
        // a literal tab into the table.
        assertTrue(viewModel.onTableTab(firstCursor))
        assertSame(aligned, viewModel.buffer())
        val secondRequest = viewModel.selectionRequest.value!!
        assertTrue(secondRequest.token != firstToken)
        // Second cell → third cell of the same row.
        assertEquals(aligned.offsetOfLine(1) + "| a    | bb | ".length, secondRequest.start)

        // Last cell of a row → first cell of the next data row.
        assertTrue(viewModel.onTableTab(secondRequest.start))
        assertSame(aligned, viewModel.buffer())
        assertEquals(aligned.offsetOfLine(2) + 2, viewModel.selectionRequest.value!!.start)
        assertEquals(EditorSaveState.Idle, viewModel.saveState.value)

        val journal = tableRecords(EditorViewModel.TABLE_ALIGN_EVENT)
        assertEquals(listOf("ok", "noop", "noop"), journal.map { it.attributes["result"] })

        // Still exactly one history entry: a single undo restores the table.
        assertTrue(viewModel.undo())
        assertEquals(tableText, viewModel.buffer().text())
        assertFalse(viewModel.historyState.value.canUndo)
    }

    private fun EditorViewModel.buffer(): EditorBuffer =
        (state.value as EditorState.Loaded).buffer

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
