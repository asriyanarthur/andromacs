package com.example.andromacs.feature.editor

import com.example.andromacs.core.editor.EditorBuffer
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
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue

/**
 * T-393 (AC-5): the commands of a typing session on a large document — the
 * real view model, its window document and controller — do not read the lines
 * of the document through the packed store. Before this task one keystroke
 * materialized more than 54 000 lines of a 10 800-line file.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class EditorViewModelPackedKeystrokeTest {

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
    }

    private class FakeSaveRepository : EditorSaveRepository {
        override suspend fun save(relativePath: String, bytes: ByteArray): SaveOutcome =
            SaveOutcome.Saved(
                SaveSuccess(relativePath, FileFingerprint.of(bytes), revision = 6L, usedFallback = false),
            )
    }

    /** 10 800 lines of about 40 bytes: past the 150 KiB threshold, in a window. */
    private fun largeText(): String =
        (0 until 10_800).joinToString("") { "строка %05d текст заметки\n".format(it) }

    private fun TestScope.loaded(text: String): EditorViewModel {
        val viewModel = EditorViewModel(
            relativePath = "todo.org",
            repository = FakeEditorRepository(text),
            saveRepository = FakeSaveRepository(),
            narrowingSession = NarrowingSession(),
            killRing = com.example.andromacs.ui.edit.KillRing(),
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
        )
        viewModel.load()
        advanceUntilIdle()
        return viewModel
    }

    private fun EditorViewModel.buffer(): EditorBuffer = (state.value as EditorState.Loaded).buffer

    @Test
    fun `the commands of a typing session materialize no line of a large document`() = runTest {
        val viewModel = loaded(largeText())
        val document = viewModel.buffer()
        assertEquals("the store of the document", "PackedLineList", document.lines.javaClass.simpleName)
        assertTrue("the document is past the window threshold", document.editableText().length > 150 * 1024)
        val caret = document.lineStartOffset(5_000) + 7
        val far = listOf(9_000, 200, 5_000, 10_700).map { document.lineStartOffset(it) + 3 }

        val before = EditorBuffer.materializedLineReads.get()
        val lookupsBefore = EditorBuffer.packedLineLookups.get()
        var commands = 0
        fun command(block: () -> Unit) {
            block()
            advanceUntilIdle()
            commands++
        }

        repeat(10) { index ->
            val offset = caret + index
            command {
                viewModel.onProjectionEdit(EditorBuffer.RangeEdit(offset, offset, "x"))
                viewModel.onSelectionChanged(offset + 1, offset + 1)
            }
        }
        command {
            viewModel.onProjectionEdit(EditorBuffer.RangeEdit(caret + 10, caret + 11, ""))
            viewModel.onSelectionChanged(caret + 10, caret + 10)
        }
        command {
            viewModel.onProjectionEdit(EditorBuffer.RangeEdit(caret + 10, caret + 10, "\n"))
            viewModel.onSelectionChanged(caret + 11, caret + 11)
        }
        command {
            viewModel.onProjectionEdit(EditorBuffer.RangeEdit(caret + 30, caret + 40, "Q"))
            viewModel.onSelectionChanged(caret + 31, caret + 31)
        }
        // The caret travels through the document: the window follows it.
        far.forEach { offset -> command { viewModel.onSelectionChanged(offset, offset) } }
        command { assertTrue(viewModel.undo()) }
        command { assertTrue(viewModel.undo()) }
        command { assertTrue(viewModel.redo()) }
        command { viewModel.onWindowScrolledToLine(7_000) }
        advanceUntilIdle()

        val reads = EditorBuffer.materializedLineReads.get() - before
        val lookups = EditorBuffer.packedLineLookups.get() - lookupsBefore
        println("T393 typing session: $commands commands materialized $reads lines, made $lookups line lookups")
        // A window shift reads its window line by line (400 lines, twice); a pass
        // over the whole document would be ten times that for every command.
        assertTrue(
            "$commands commands of a typing session made $lookups line lookups",
            lookups <= 3_000L * commands,
        )
        assertTrue(
            "$commands commands of a typing session materialized $reads lines",
            reads <= 16L * commands,
        )
        assertEquals("the store of the document after the session", "PackedLineList", viewModel.buffer().lines.javaClass.simpleName)
    }
}
