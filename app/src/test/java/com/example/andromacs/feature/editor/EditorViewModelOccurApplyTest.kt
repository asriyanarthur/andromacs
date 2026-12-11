package com.example.andromacs.feature.editor

import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.editor.EditorWindow
import com.example.andromacs.core.editor.ListMotionDocument
import com.example.andromacs.core.editor.OccurApplyPlan
import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.save.SaveOutcome
import com.example.andromacs.core.io.save.SaveSuccess
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.parser.OccurMatch
import com.example.andromacs.core.parser.OutlineFocus
import com.example.andromacs.core.parser.SearchHighlightSpan
import com.example.andromacs.feature.outline.NarrowingSession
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * S-065 FR-5 (T-368, ред. F-6): the cross-buffer entry point of occur-edit —
 * [EditorViewModel.applyOccurEdits] and the edit counter (the BUFFER-path
 * stale token). The package is ONE buffer change: dirty, no forced save,
 * ONE undo record (`C-/` returns every line in a single step); the byte
 * marker of the narrowing end (T-373) follows the minimal change of each
 * edited line.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class EditorViewModelOccurApplyTest {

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

    /** The manifest revision MOVES on save (ревью M86, находка 1), as in production. */
    private class FakeEditorRepository(private val text: String) : EditorDocumentRepository {
        var revisionValue: Long? = 5L

        override suspend fun load(relativePath: String): EditorLoadResult =
            EditorLoadResult.Loaded(EditorBuffer.fromText(text))

        override suspend fun revision(relativePath: String): Long? = revisionValue
    }

    private class FakeSaveRepository : EditorSaveRepository {
        var calls = 0
            private set
        var lastBytes: ByteArray? = null
            private set
        var repository: FakeEditorRepository? = null

        override suspend fun save(relativePath: String, bytes: ByteArray): SaveOutcome {
            calls++
            lastBytes = bytes
            repository?.revisionValue = 6L
            return SaveOutcome.Saved(
                SaveSuccess(relativePath, FileFingerprint.of(bytes), revision = 6L, usedFallback = false),
            )
        }
    }

    private val save = FakeSaveRepository()

    // "* A"(0) / "body a"(1) / "* B"(2) / "body b"(3)
    private val text = "* A\nbody a\n* B\nbody b\n"

    private fun matches() = listOf(
        OccurMatch(1, "body a", listOf(SearchHighlightSpan(0, 6))),
        OccurMatch(3, "body b", listOf(SearchHighlightSpan(0, 6))),
    )

    private val edits = mapOf(1 to "body A edited", 3 to "note b")

    private fun TestScope.loaded(
        text: String = this@EditorViewModelOccurApplyTest.text,
        narrowingSession: NarrowingSession = NarrowingSession(),
        killRing: KillRing = KillRing(),
    ): EditorViewModel {
        val repository = FakeEditorRepository(text).also { save.repository = it }
        val viewModel = EditorViewModel(
            relativePath = "todo.org",
            repository = repository,
            saveRepository = save,
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            killRing = killRing,
            narrowingSession = narrowingSession,
        )
        viewModel.load()
        advanceUntilIdle()
        return viewModel
    }

    private fun EditorViewModel.buffer(): EditorBuffer =
        (state.value as EditorState.Loaded).buffer

    private fun EditorViewModel.text(): String = buffer().editableText()

    // --- the package as ONE buffer change ------------------------------------

    @Test
    fun `apply edits every dirty line and makes the buffer dirty without saving`() = runTest {
        val viewModel = loaded()

        val plan = viewModel.applyOccurEdits(matches(), edits)

        assertEquals(listOf(1, 3), (plan as OccurApplyPlan.Applied).appliedLines)
        assertEquals("* A\nbody A edited\n* B\nnote b\n", viewModel.text())
        assertTrue(viewModel.isDirty)
        assertEquals(0, save.calls)
    }

    @Test
    fun `one undo step returns the whole package and redo re-applies it`() = runTest {
        val viewModel = loaded()
        viewModel.applyOccurEdits(matches(), edits)
        assertTrue(viewModel.historyState.value.canUndo)

        assertTrue(viewModel.undo())
        assertEquals(text, viewModel.text())
        assertFalse(viewModel.isDirty)
        assertTrue(viewModel.historyState.value.canRedo)

        assertTrue(viewModel.redo())
        assertEquals("* A\nbody A edited\n* B\nnote b\n", viewModel.text())
    }

    @Test
    fun `the package is exactly one history step - earlier edits stay apart`() = runTest {
        val viewModel = loaded()
        viewModel.onTextChanged("* A X\nbody a\n* B\nbody b\n")
        viewModel.applyOccurEdits(matches(), edits)

        viewModel.undo()
        // Only the package is gone; the typing before it is still there.
        assertEquals("* A X\nbody a\n* B\nbody b\n", viewModel.text())

        viewModel.undo()
        assertEquals(text, viewModel.text())
    }

    @Test
    fun `a refused guard leaves the buffer and the history untouched`() = runTest {
        // The snapshot texts no longer describe the buffer lines.
        val staleMatches = listOf(
            OccurMatch(1, "body a OLD", emptyList()),
            OccurMatch(3, "body b", emptyList()),
        )
        val viewModel = loaded()

        val plan = viewModel.applyOccurEdits(staleMatches, edits)

        assertEquals(OccurApplyPlan.Refused(OccurApplyPlan.Refusal.LINE_CHANGED, 1), plan)
        assertEquals(text, viewModel.text())
        assertFalse(viewModel.isDirty)
        assertFalse(viewModel.historyState.value.canUndo)
    }

    @Test
    fun `bytes outside the edited lines survive - BOM and CRLF`() = runTest {
        val viewModel = loaded("\uFEFF* A\r\nbody a\r\n* B\r\nbody b\r\n")

        viewModel.applyOccurEdits(matches(), edits)

        assertEquals(
            "\uFEFF* A\r\nbody A edited\r\n* B\r\nnote b\r\n",
            String(viewModel.buffer().toBytes()),
        )
    }

    @Test
    fun `apply without a loaded buffer is null`() = runTest {
        val viewModel = EditorViewModel(
            relativePath = "todo.org",
            repository = FakeEditorRepository(text),
            saveRepository = save,
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
        )

        assertNull(viewModel.applyOccurEdits(matches(), edits))
    }

    @Test
    fun `saving the editor afterwards writes the applied lines - the ordinary save`() = runTest {
        // AC-2 (integration): the package lives in the buffer; the owner saves
        // it the usual way — one save-pipeline write with the edited lines.
        val viewModel = loaded()
        viewModel.applyOccurEdits(matches(), edits)

        viewModel.save()
        advanceUntilIdle()

        assertEquals(1, save.calls)
        assertEquals("* A\nbody A edited\n* B\nnote b\n", String(save.lastBytes!!))
        assertFalse(viewModel.isDirty)
    }

    // --- edit counter (the BUFFER-path stale token) --------------------------

    @Test
    fun `edit counter grows on every content change - typing mx undo redo reload`() = runTest {
        val viewModel = loaded()
        val afterLoad = viewModel.editCount
        assertTrue(afterLoad > 0)

        viewModel.onTextChanged("* A X\nbody a\n* B\nbody b\n")
        assertEquals(afterLoad + 1, viewModel.editCount)

        viewModel.mxInsertText(0, "!")
        assertEquals(afterLoad + 2, viewModel.editCount)

        viewModel.undo()
        assertEquals(afterLoad + 3, viewModel.editCount)
        viewModel.redo()
        assertEquals(afterLoad + 4, viewModel.editCount)

        viewModel.load()
        advanceUntilIdle()
        assertEquals(afterLoad + 5, viewModel.editCount)
    }

    @Test
    fun `edit counter also counts the occur package itself`() = runTest {
        val viewModel = loaded()
        val before = viewModel.editCount

        viewModel.applyOccurEdits(matches(), edits)

        assertEquals(before + 1, viewModel.editCount)
    }

    @Test
    fun `saving does not move the edit counter`() = runTest {
        val viewModel = loaded()
        viewModel.onTextChanged("* A X\nbody a\n* B\nbody b\n")
        val before = viewModel.editCount

        viewModel.save()
        advanceUntilIdle()

        assertFalse(viewModel.isDirty)
        assertEquals(before, viewModel.editCount)
        // Ревью M86, находка 1: ревизия буфера следует ЕГО сохранению — иначе
        // чистый только что сохранённый буфер выглядит «отстающим от файла».
        assertEquals(6L, viewModel.loadedMirrorRevision)
    }

    @Test
    fun `loadedMirrorRevision follows the buffer save - re-entry keeps the live clean buffer`() = runTest {
        val viewModel = loaded()
        assertEquals(5L, viewModel.loadedMirrorRevision)
        viewModel.onTextChanged("* A X\nbody a\n* B\nbody b\n")
        viewModel.save()
        advanceUntilIdle()
        assertEquals(6L, viewModel.loadedMirrorRevision)
        assertFalse(viewModel.isDirty)

        // The buffer IS the mirror content at revision 6: nothing to reload.
        val savedBuffer = viewModel.buffer()
        viewModel.loadOnEnter()
        advanceUntilIdle()
        assertSame(savedBuffer, viewModel.buffer())
    }

    // --- ревью M86, находка 13: курсор/mark под дельтой пакета -------------------
    // Текст: «* A\n»(0..3) «body a»(4..9) «\n» «* B\n»(11..14) «body b»(15..20) «\n»;
    // точка-максимум 22. Пакет: строка 1 «body a» → «body A edited» (+7).

    @Test
    fun `the cursor at point-max stays at point-max when an edited line grows`() = runTest {
        val viewModel = loaded()
        viewModel.onSelectionChanged(22, 22)
        val tokenBefore = viewModel.selectionRequest.value?.token ?: 0

        viewModel.applyOccurEdits(matches(), edits)

        val request = viewModel.selectionRequest.value!!
        assertEquals(29, request.start)
        assertEquals(29, request.end)
        assertTrue("token ${request.token} <= $tokenBefore", request.token > tokenBefore)
        assertEquals(29, viewModel.buffer().editableText().length)
    }

    @Test
    fun `a region below the package shifts with its text`() = runTest {
        val viewModel = loaded()
        viewModel.onSelectionChanged(21, 21) // конец «body b»
        viewModel.setMark(15) // начало «body b»

        viewModel.applyOccurEdits(matches(), mapOf(1 to "body A edited"))

        val request = viewModel.selectionRequest.value!!
        assertEquals(28, request.end)
        assertEquals(22, viewModel.markState.value.mark)
        assertEquals(22, viewModel.markState.value.start)
        assertEquals(28, viewModel.markState.value.endExclusive)
    }

    @Test
    fun `a cursor inside a replaced piece moves to its end - at its start it stays`() = runTest {
        val viewModel = loaded()
        // «body b» → «note b»: общий суффикс « b» — заменён кусок [15, 19)
        // старого буфера («body»), длина замены 4.
        viewModel.onSelectionChanged(17, 17) // внутри «body»

        viewModel.applyOccurEdits(matches(), mapOf(3 to "note b"))

        assertEquals(19, viewModel.selectionRequest.value!!.start)

        // Курсор В НАЧАЛЕ заменённого куска (как маркер Emacs) стоит на месте.
        val other = loaded()
        other.onSelectionChanged(15, 15)
        other.applyOccurEdits(matches(), mapOf(3 to "note b"))
        assertNull(other.selectionRequest.value)
    }

    @Test
    fun `a cursor that no edited line crosses is not moved - no selection request`() = runTest {
        val viewModel = loaded()
        viewModel.onSelectionChanged(2, 2) // «* A», до всех строк пакета
        assertNull(viewModel.selectionRequest.value)

        viewModel.applyOccurEdits(matches(), edits)

        assertNull(viewModel.selectionRequest.value)
    }

    // --- ревью M86, круг 2 (N1): позиция внутри заменённого куска при нескольких span'ах

    @Test
    fun `a cursor inside a replaced piece of a LATER line carries the earlier deltas`() = runTest {
        val viewModel = loaded()
        viewModel.onSelectionChanged(17, 17) // внутри «body» строки 3
        viewModel.setMark(16)

        // Строка 1: +7; строка 3: «body b» → «note b» (span [15, 19), замена 4).
        viewModel.applyOccurEdits(matches(), mapOf(1 to "body A edited", 3 to "note b"))

        assertEquals("* A\nbody A edited\n* B\nnote b\n", viewModel.text())
        // Конец замены в НОВОМ буфере — после «note» строки 3 (15 + 4 + 7).
        assertEquals(26, viewModel.selectionRequest.value!!.start)
        assertEquals(26, viewModel.markState.value.mark)
    }

    @Test
    fun `a cursor inside a replaced piece carries a NEGATIVE earlier delta`() = runTest {
        val viewModel = loaded()
        viewModel.onSelectionChanged(17, 17)

        // Строка 1: «body a» → «b» (−5); строка 3: «body b» → «note b».
        viewModel.applyOccurEdits(matches(), mapOf(1 to "b", 3 to "note b"))

        assertEquals("* A\nb\n* B\nnote b\n", viewModel.text())
        // «note» строки 3 заканчивается на offset 14 нового буфера.
        assertEquals(14, viewModel.selectionRequest.value!!.start)
    }

    @Test
    fun `the cursor exactly at the insertion point stays before the inserted text`() = runTest {
        val viewModel = loaded()
        viewModel.onSelectionChanged(4, 4) // начало «body a»

        viewModel.applyOccurEdits(matches(), mapOf(1 to "Xbody a"))

        assertEquals("* A\nXbody a\n* B\nbody b\n", viewModel.text())
        // Вставка ровно в point — курсор остаётся ПЕРЕД вставкой (Emacs):
        // позиция не изменилась, запроса выборки нет.
        assertNull(viewModel.selectionRequest.value)
    }

    // --- the byte marker of the narrowing end (T-373) -------------------------

    private fun sessionB() = NarrowingSession().apply {
        setFocus("todo.org", OutlineFocus(title = "B", level = 2, startLine = 1), 1..2)
    }

    /**
     * The `EditorViewModelNarrowingEndTest` scenario: "* A\n* B\nbody\n* C\n",
     * narrowing [1,3), yank "rowA" on point-max → the merged line
     * "rowA* C" with EGV = 17 (the tail "* C" is hidden).
     */
    private fun TestScope.merged(): EditorViewModel {
        val ring = KillRing().apply { push("rowA") }
        val viewModel = loaded("* A\n* B\nbody\n* C\n", narrowingSession = sessionB(), killRing = ring)
        viewModel.yank(13)
        assertEquals(17, viewModel.narrowingState.value.endOffset)
        assertEquals("* A\n* B\nbody\nrowA* C\n", viewModel.text())
        return viewModel
    }

    /** Visible part: the window slice clipped to EGV (the EditorScreen parity). */
    private fun EditorViewModel.visibleSlice(): String {
        val narrowing = narrowingState.value
        val window = narrowing.window ?: return text()
        val raw = buffer().windowText(window)
        val end = narrowing.endOffset ?: return raw
        val origin = ListMotionDocument(buffer().lines, buffer().endsWithNewline)
            .lineStartOffset(window.startLine)
        return raw.substring(0, (end - origin).coerceIn(0, raw.length))
    }

    private fun mergedMatch(line: Int, text: String) =
        listOf(OccurMatch(line, text, emptyList()))

    @Test
    fun `occur edit in the VISIBLE prefix of the merged line shifts the marker - the tail stays hidden`() = runTest {
        val viewModel = merged()

        viewModel.applyOccurEdits(
            listOf(OccurMatch(3, "rowA", emptyList(), sourceText = "rowA* C")),
            mapOf(3 to "roowA"),
        )

        assertEquals("* A\n* B\nbody\nroowA* C\n", viewModel.text())
        assertEquals(18, viewModel.narrowingState.value.endOffset)
        assertEquals(EditorWindow(1, 4), viewModel.narrowingState.value.window)
        assertEquals("* B\nbody\nroowA", viewModel.visibleSlice())
    }

    @Test
    fun `occur edit in the HIDDEN tail of the merged line does not open it`() = runTest {
        val viewModel = merged()

        viewModel.applyOccurEdits(mergedMatch(3, "rowA* C"), mapOf(3 to "rowA* CC"))

        assertEquals("* A\n* B\nbody\nrowA* CC\n", viewModel.text())
        assertEquals(17, viewModel.narrowingState.value.endOffset)
        assertEquals("* B\nbody\nrowA", viewModel.visibleSlice())
    }

    @Test
    fun `occur edits before the narrowing and inside it shift the marker by the sum of their deltas`() = runTest {
        val viewModel = merged()

        // Line 0 (before the narrowing): +1; line 2 (inside): −1 → EGV unchanged.
        viewModel.applyOccurEdits(
            listOf(OccurMatch(0, "* A", emptyList()), OccurMatch(2, "body", emptyList())),
            mapOf(0 to "* AA", 2 to "bod"),
        )
        assertEquals(17, viewModel.narrowingState.value.endOffset)
        assertEquals("* B\nbod\nrowA", viewModel.visibleSlice())
        assertEquals("* AA\n* B\nbod\nrowA* C\n", viewModel.text())

        // Line 2 again and line 0 once more: +1 each → EGV moves by 2 (two
        // spans in one package).
        viewModel.applyOccurEdits(
            listOf(OccurMatch(0, "* AA", emptyList()), OccurMatch(2, "bod", emptyList())),
            mapOf(0 to "* AAA", 2 to "body"),
        )
        assertEquals("* B\nbody\nrowA", viewModel.visibleSlice())
        assertEquals(19, viewModel.narrowingState.value.endOffset)
        assertEquals("* AAA\n* B\nbody\nrowA* C\n", viewModel.text())
    }

    @Test
    fun `occur edit before a LINE-mode narrowing keeps the line end`() = runTest {
        // Narrowing [2,3) («* B») without a merge: the end is a line boundary.
        val session = NarrowingSession().apply {
            setFocus("todo.org", OutlineFocus(title = "B", level = 1, startLine = 2), 2..2)
        }
        val viewModel = loaded(text, narrowingSession = session)
        assertEquals(EditorWindow(2, 3), viewModel.narrowingState.value.window)

        viewModel.applyOccurEdits(mergedMatch(1, "body a"), mapOf(1 to "body a — much longer line"))

        assertNull(viewModel.narrowingState.value.endOffset)
        assertEquals(EditorWindow(2, 3), viewModel.narrowingState.value.window)
        // windowText keeps the separator of the single line (no partial end).
        assertEquals("* B\n", viewModel.visibleSlice())
    }
}
