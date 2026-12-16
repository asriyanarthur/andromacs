package com.example.andromacs.feature.editor

import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.save.SaveOutcome
import com.example.andromacs.core.io.save.SaveSuccess
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.ui.edit.KillRing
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * T-393 (AC-5): the commands of a typing session on a large document — the
 * real view model, its window document and controller — do not read the lines
 * of the document through the packed store. Before this task one keystroke
 * materialized more than 54 000 lines of a 10 800-line file; before the fix of
 * review M-1 one `C-y` at line 5000 read the 5000 lines in front of the caret
 * (`yank` rebuilt the document from its whole text).
 *
 * Every command answers for itself (review round 1, m-2): a budget for the
 * whole session would let one command walk the document while the others
 * spend nothing.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class EditorViewModelPackedKeystrokeTest {

    /** Per command: lines of the document read through the packed store. */
    private val linesPerCommand = 16L

    /**
     * Per command: line starts the packed store answered. A window shift reads
     * its 400 lines one by one, twice; a pass over the whole document would be
     * ten times that for every command.
     */
    private val lookupsPerCommand = 3_000L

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

    private fun TestScope.loaded(text: String, killRing: KillRing = KillRing()): EditorViewModel {
        val viewModel = EditorViewModel(
            relativePath = "todo.org",
            repository = FakeEditorRepository(text),
            saveRepository = FakeSaveRepository(),
            narrowingSession = NarrowingSession(),
            killRing = killRing,
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
        )
        viewModel.load()
        advanceUntilIdle()
        return viewModel
    }

    private fun EditorViewModel.buffer(): EditorBuffer = (state.value as EditorState.Loaded).buffer

    @Test
    fun `the commands of a typing session materialize no line of a large document`() = runTest {
        val ring = KillRing().apply {
            push("older kill")
            push("yanked text")
        }
        val viewModel = loaded(largeText(), ring)
        val document = viewModel.buffer()
        assertEquals("the store of the document", "PackedLineList", document.lines.javaClass.simpleName)
        assertTrue("the document is past the window threshold", document.editableText().length > 150 * 1024)
        // The guard must cover the windowed path: should the threshold move,
        // the controller and its document would silently leave the scenario.
        assertNotNull("the document is shown through a window", viewModel.windowState.value.window)
        val caret = document.lineStartOffset(5_000) + 7
        val far = listOf(9_000, 200, 5_000, 10_700).map { document.lineStartOffset(it) + 3 }
        // The field reports the caret before it compiles the first keystroke,
        // and the edit window follows the caret. Without this placement the
        // session would type outside the visible window, which a real field
        // never compiles: T-398 reveals and rejects such a first write.
        viewModel.onSelectionChanged(caret, caret)

        var commands = 0
        var keys = 0
        var linesRead = 0L
        var lookupsMade = 0L
        val spent = ArrayList<String>()
        fun command(what: String, block: () -> Unit) {
            val readsBefore = EditorBuffer.materializedLineReads.get()
            val lookupsBefore = EditorBuffer.packedLineLookups.get()
            block()
            advanceUntilIdle()
            commands++
            val reads = EditorBuffer.materializedLineReads.get() - readsBefore
            val lookups = EditorBuffer.packedLineLookups.get() - lookupsBefore
            linesRead += reads
            lookupsMade += lookups
            spent += "$what: $reads lines, $lookups lookups"
            assertTrue(
                "$what materialized $reads lines of the document (AC-5: at most $linesPerCommand);\n" +
                    spent.joinToString("\n"),
                reads <= linesPerCommand,
            )
            assertTrue("$what made $lookups line lookups", lookups <= lookupsPerCommand)
        }

        /** One edit the text field compiled, and the caret the field reports. */
        fun key(what: String, start: Int, end: Int, text: String, caretAfter: Int) {
            command(what) {
                assertTrue(viewModel.onProjectionEdit(EditorBuffer.RangeEdit(start, end, text)))
                viewModel.onSelectionChanged(caretAfter, caretAfter)
            }
            keys++
        }

        var point = caret
        repeat(12) { index ->
            key("letter ${index + 1}", point, point, "x", point + 1)
            point++
        }
        repeat(3) {
            point--
            key("Backspace", point, point + 1, "", point)
        }
        repeat(2) {
            key("Enter", point, point, "\n", point + 1)
            point++
        }
        repeat(2) { index ->
            val from = point + 20 + index * 40
            key("a selection replaced", from, from + 10, "Q", from + 1)
        }
        key("C-d", point, point + 1, "", point)
        assertEquals("the keys of the session", 20, keys)

        // `C-y` / `M-y` at the caret (review M-1: they wrote the whole text).
        command("C-y") {
            point = requireNotNull(viewModel.yank(point)).endExclusive
        }
        command("M-y") {
            point = requireNotNull(viewModel.yankPop()).endExclusive
        }
        command("C-y over a region") {
            viewModel.setMark(point - 4)
            point = requireNotNull(viewModel.yank(point)).endExclusive
        }
        // M-x org-time-stamp — the palette insertion (review round 2, N-3: the
        // one form of the write class on a production path the scenario lacked).
        command("M-x org-time-stamp") {
            assertTrue(viewModel.mxInsertText(point, "<2026-12-14 Mon>"))
            point += 16
        }

        // Query-replace: one replacement (the write of `applyReplacement`).
        command("query-replace started") {
            assertEquals(
                ReplaceStartResult.Started,
                viewModel.startQueryReplace("строка 06000", "X", regexMode = false, absoluteCursorOffset = point),
            )
        }
        command("query-replace: one replaced") { viewModel.confirmReplace() }
        command("query-replace: stopped") { viewModel.stopReplace() }

        // The caret travels through the document: the window follows it.
        far.forEach { offset ->
            command("the caret travels to $offset") { viewModel.onSelectionChanged(offset, offset) }
        }
        command("undo") { assertTrue(viewModel.undo()) }
        command("undo") { assertTrue(viewModel.undo()) }
        command("redo") { assertTrue(viewModel.redo()) }
        command("scroll") { viewModel.onWindowScrolledToLine(7_000) }

        println(
            "T393 typing session: $keys keys and $commands commands materialized $linesRead lines, " +
                "made $lookupsMade line lookups: " + spent.joinToString("; "),
        )
        assertEquals("the store of the document after the session", "PackedLineList", viewModel.buffer().lines.javaClass.simpleName)
    }
}
