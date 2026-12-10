package com.example.andromacs.feature.editor

import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.editor.EditorWindow
import com.example.andromacs.core.editor.EmacsMotion
import com.example.andromacs.core.editor.ListMotionDocument
import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.save.SaveOutcome
import com.example.andromacs.core.io.save.SaveSuccess
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.parser.OutlineFocus
import com.example.andromacs.core.parser.TodoKeywordSet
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * T-373 (S-017 FR-4 amend, R-ARCH A-гибрид): байтовый маркер конца сужения
 * (Emacs EGV) — `EditorNarrowingState.endOffset`. Вставка без `\n` на
 * point-max сливается со строкой следующей задачи физически, но EGV = конец
 * вставки: следующая задача за EGV не видна; невидимый хвост сохраняется
 * write-путями дословно и виден после widen. Null-режим (без merge) —
 * прежнее построчное поведение.
 *
 * Базовый сценарий: "* A\n* B\nbody\n* C\n", сужение [1,3) («* B», «body»),
 * B = 4, point-max = 13; yank "rowA" → merge "rowA* C", EGV = 17.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class EditorViewModelNarrowingEndTest {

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

    private fun sessionB() = NarrowingSession().apply {
        setFocus("todo.org", OutlineFocus(title = "B", level = 2, startLine = 1), 1..2)
    }

    private fun TestScope.loaded(
        text: String,
        killRing: KillRing = KillRing(),
        narrowingSession: NarrowingSession = NarrowingSession(),
    ): EditorViewModel {
        val viewModel = EditorViewModel(
            relativePath = "todo.org",
            repository = FakeEditorRepository(text),
            saveRepository = FakeSaveRepository(),
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            killRing = killRing,
            narrowingSession = narrowingSession,
        )
        viewModel.load()
        advanceUntilIdle()
        return viewModel
    }

    private fun EditorViewModel.text(): String =
        (state.value as EditorState.Loaded).buffer.editableText()

    private fun EditorViewModel.buffer(): EditorBuffer =
        (state.value as EditorState.Loaded).buffer

    /** Видимая часть: срез окна, клипнутый до EGV (паритет EditorScreen). */
    private fun EditorViewModel.visibleSlice(): String {
        val narrowing = narrowingState.value
        val window = narrowing.window ?: return text()
        val raw = buffer().windowText(window)
        val end = narrowing.endOffset ?: return raw
        val origin = ListMotionDocument(buffer().lines, buffer().endsWithNewline)
            .lineStartOffset(window.startLine)
        return raw.substring(0, (end - origin).coerceIn(0, raw.length))
    }

    private fun EditorViewModel.move(command: EmacsMotion.Command, offset: Int): Int =
        requireNotNull(movePoint(command, offset, viewportLines = 40, source = "hardware"))

    /** Сужение [1,3) + yank "rowA" на point-max (13) → partial EGV = 17. */
    private fun TestScope.merged(): EditorViewModel {
        val ring = KillRing().apply { push("rowA") }
        val viewModel = loaded("* A\n* B\nbody\n* C\n", killRing = ring, narrowingSession = sessionB())
        assertEquals(EditorWindow(1, 3), viewModel.narrowingState.value.window)
        viewModel.yank(13)
        assertEquals(EditorWindow(1, 4), viewModel.narrowingState.value.window)
        assertEquals(17, viewModel.narrowingState.value.endOffset)
        assertEquals("* A\n* B\nbody\nrowA* C\n", viewModel.text())
        assertEquals("* B\nbody\nrowA", viewModel.visibleSlice())
        return viewModel
    }

    @Test
    fun `typing after boundary merge preserves the hidden tail`() = runTest {
        val viewModel = merged()
        // Поле показало клип "* B\nbody\nrowA"; набор "X" в конце.
        viewModel.onTextChanged("* B\nbody\nrowAX")
        assertEquals("* A\n* B\nbody\nrowAX* C\n", viewModel.text())
        assertEquals(18, viewModel.narrowingState.value.endOffset)
        assertEquals(EditorWindow(1, 4), viewModel.narrowingState.value.window)
        assertEquals("* B\nbody\nrowAX", viewModel.visibleSlice())
        assertTrue(!viewModel.visibleSlice().contains("* C"))
    }

    @Test
    fun `typing newline at partial end canonicalizes to line mode`() = runTest {
        val viewModel = merged()
        viewModel.onTextChanged("* B\nbody\nrowA\n")
        assertEquals("* A\n* B\nbody\nrowA\n* C\n", viewModel.text())
        assertEquals(EditorWindow(1, 4), viewModel.narrowingState.value.window)
        assertNull(viewModel.narrowingState.value.endOffset)
        assertEquals("* B\nbody\nrowA\n", viewModel.visibleSlice())
    }

    @Test
    fun `backspace at partial end shrinks the marker`() = runTest {
        val viewModel = merged()
        viewModel.onTextChanged("* B\nbody\nrow")
        assertEquals("* A\n* B\nbody\nrow* C\n", viewModel.text())
        assertEquals(16, viewModel.narrowingState.value.endOffset)
        assertEquals("* B\nbody\nrow", viewModel.visibleSlice())
    }

    @Test
    fun `backspace eating the merge restores line mode`() = runTest {
        val viewModel = merged()
        // Съедены "rowA" и завершающий \n предыдущей строки — слияния больше нет.
        viewModel.onTextChanged("* B\nbody\n")
        assertEquals("* A\n* B\nbody\n* C\n", viewModel.text())
        assertEquals(EditorWindow(1, 3), viewModel.narrowingState.value.window)
        assertNull(viewModel.narrowingState.value.endOffset)
    }

    @Test
    fun `yankPop replaces the insert and moves the marker`() = runTest {
        val ring = KillRing().apply { push("olderRow"); push("rowA") }
        val viewModel = loaded("* A\n* B\nbody\n* C\n", killRing = ring, narrowingSession = sessionB())
        viewModel.yank(13)
        assertEquals(17, viewModel.narrowingState.value.endOffset)
        viewModel.yankPop()
        assertEquals("* A\n* B\nbody\nolderRow* C\n", viewModel.text())
        assertEquals(21, viewModel.narrowingState.value.endOffset)
        assertEquals("* B\nbody\nolderRow", viewModel.visibleSlice())
    }

    @Test
    fun `undo and redo restore the marker`() = runTest {
        val viewModel = merged()
        viewModel.undo()
        assertEquals("* A\n* B\nbody\n* C\n", viewModel.text())
        assertEquals(EditorWindow(1, 3), viewModel.narrowingState.value.window)
        assertNull(viewModel.narrowingState.value.endOffset)
        viewModel.redo()
        assertEquals("* A\n* B\nbody\nrowA* C\n", viewModel.text())
        assertEquals(EditorWindow(1, 4), viewModel.narrowingState.value.window)
        assertEquals(17, viewModel.narrowingState.value.endOffset)
        assertEquals("* B\nbody\nrowA", viewModel.visibleSlice())
    }

    @Test
    fun `widen resets the marker and shows the merged bytes`() = runTest {
        val viewModel = merged()
        viewModel.showWholeFile()
        assertNull(viewModel.narrowingState.value.window)
        assertNull(viewModel.narrowingState.value.endOffset)
        // Канон Emacs: буфер не «чинится» — после widen слитый текст виден.
        assertEquals("* A\n* B\nbody\nrowA* C\n", viewModel.text())
    }

    @Test
    fun `motions clamp to EGV on the partial last line`() = runTest {
        val viewModel = merged()
        // Физический конец слитой строки — 20; доступный конец (EGV) — 17.
        assertEquals(17, viewModel.move(EmacsMotion.Command.END_OF_LINE, 14))
        assertEquals(17, viewModel.move(EmacsMotion.Command.NEXT_LINE, 17))
        assertEquals(17, viewModel.move(EmacsMotion.Command.END_OF_BUFFER, 4))
        assertEquals(13, viewModel.move(EmacsMotion.Command.BEGINNING_OF_LINE, 17))
        assertEquals(17, viewModel.movePointTo(17, 25, "hardware", "test"))
    }

    @Test
    fun `mxInsertText at EGV creates the partial end`() = runTest {
        val viewModel = loaded("* A\n* B\nbody\n* C\n", narrowingSession = sessionB())
        assertTrue(viewModel.mxInsertText(13, "X"))
        assertEquals("* A\n* B\nbody\nX* C\n", viewModel.text())
        assertEquals(EditorWindow(1, 4), viewModel.narrowingState.value.window)
        assertEquals(14, viewModel.narrowingState.value.endOffset)
        assertEquals("* B\nbody\nX", viewModel.visibleSlice())
    }

    @Test
    fun `insertion inside the narrowing shifts the marker`() = runTest {
        val viewModel = merged()
        assertTrue(viewModel.mxInsertText(4, "Z"))
        assertEquals("* A\nZ* B\nbody\nrowA* C\n", viewModel.text())
        assertEquals(18, viewModel.narrowingState.value.endOffset)
        assertEquals(EditorWindow(1, 4), viewModel.narrowingState.value.window)
        assertEquals("Z* B\nbody\nrowA", viewModel.visibleSlice())
    }

    @Test
    fun `mc fan-out at EGV creates the partial end`() = runTest {
        val viewModel = loaded("* A\n* B\nbody\n* C\n", narrowingSession = sessionB())
        // master на строке «body», колонка 0 (offset 8); fake — следующая
        // строка, та же колонка = EGV (13). Колонка 1 (offset 9) дала бы
        // pos 14 > pointMax — маркировка за доступной границей невозможна.
        assertTrue(viewModel.mcMarkNextLines(8))
        assertEquals(2, viewModel.mcState.value.count)
        assertTrue(viewModel.mcInsert("X"))
        assertEquals("* A\n* B\nXbody\nX* C\n", viewModel.text())
        assertEquals(EditorWindow(1, 4), viewModel.narrowingState.value.window)
        assertEquals(15, viewModel.narrowingState.value.endOffset)
        assertEquals("* B\nXbody\nX", viewModel.visibleSlice())
    }

    @Test
    fun `windowed partial typing preserves the hidden tail`() = runTest {
        // >150 KiB → оконный режим; поддерево в середине файла (паттерн
        // EditorWindowedNarrowedTest). Мутация m6: пропуск маркера в
        // onWindowTextChanged (early-return по line-delta == 0) → red.
        val subLine = 6000
        val text = buildString {
            for (i in 0 until subLine) append("* filler $i ${"x".repeat(30)}\n")
            append("** Sub $subLine\n")
            for (j in 1 until 115) append("*** leaf $j ${"y".repeat(20)}\n")
            for (i in 0 until 2000) append("* tail $i ${"x".repeat(30)}\n")
        }
        val session = NarrowingSession().apply {
            setFocus(
                "todo.org",
                OutlineFocus(title = "Sub $subLine", level = 2, startLine = subLine),
                IntRange(subLine, subLine + 114),
            )
        }
        val ring = KillRing().apply { push("rowA") }
        val viewModel = loaded(text, killRing = ring, narrowingSession = session)
        val windowed = viewModel.windowState.value.window
        assertTrue("большой файл обязан быть оконным", windowed != null)
        val document = ListMotionDocument(viewModel.buffer().lines, viewModel.buffer().endsWithNewline)
        val egv = document.lineStartOffset(subLine + 115)
        viewModel.yank(egv)
        assertEquals(egv + 4, viewModel.narrowingState.value.endOffset)

        // Поле оконного редактора: срез editWindow, клипнутый до EGV.
        val editWindow = requireNotNull(viewModel.windowState.value.window)
        val origin = viewModel.windowState.value.startOffset
        val raw = viewModel.buffer().windowText(editWindow)
        val clipped = raw.substring(0, (egv + 4 - origin).coerceIn(0, raw.length))
        assertTrue(clipped.endsWith("rowA"))
        viewModel.onWindowTextChanged(editWindow, clipped + "X")

        // Хвост «* tail 0 …» сохранён дословно; EGV сдвинут за набор.
        val expected = text.substring(0, egv) + "rowAX" + text.substring(egv)
        assertEquals(expected, viewModel.text())
        assertEquals(egv + 5, viewModel.narrowingState.value.endOffset)
        assertTrue(viewModel.visibleSlice().endsWith("rowAX"))
        assertTrue(!viewModel.visibleSlice().contains("* tail 0"))
    }

    @Test
    fun `crlf bytes survive partial typing`() = runTest {
        val ring = KillRing().apply { push("rowA") }
        val viewModel = loaded(
            "* A\r\n* B\r\nbody\r\n* C\r\n",
            killRing = ring,
            narrowingSession = sessionB(),
        )
        viewModel.yank(13)
        viewModel.onTextChanged("* B\nbody\nrowAX")
        // Разделители нетронутых строк и стиль документа сохранены (FR-5).
        assertEquals(
            "* A\r\n* B\r\nbody\r\nrowAX* C\r\n",
            String(viewModel.buffer().toBytes(), Charsets.UTF_8),
        )
    }

    // --- Фикс-круг ревью R-REVIEW-IND (D1–D6, D8) ---------------------------

    /** D1: удаление всего видимого среза — сужение пустое (BEGV==EGV), хвост скрыт. */
    @Test
    fun `delete-all of partial slice keeps the next task hidden`() = runTest {
        val viewModel = merged()
        viewModel.onTextChanged("")
        assertEquals("* A\n* C\n", viewModel.text())
        assertTrue("сужение пустое (канон Emacs BEGV==EGV)", viewModel.visibleSlice().isEmpty())
    }

    /** D1/D8: single-line сужение — граничная вставка и delete-all. */
    @Test
    fun `single-line narrowing boundary insert and delete-all`() = runTest {
        val session = NarrowingSession().apply {
            setFocus("todo.org", OutlineFocus(title = "A", level = 1, startLine = 0), 0..0)
        }
        val ring = KillRing().apply { push("x") }
        val viewModel = loaded("* A\n* B\n", killRing = ring, narrowingSession = session)
        viewModel.yank(4)
        assertEquals("* A\nx* B\n", viewModel.text())
        assertEquals(5, viewModel.narrowingState.value.endOffset)
        assertEquals("* A\nx", viewModel.visibleSlice())
        viewModel.onTextChanged("")
        assertEquals("* B\n", viewModel.text())
        assertTrue(viewModel.visibleSlice().isEmpty())
    }

    /** D2: query-replace в partial — корпус клипнут до EGV, хвост не ищется/не правится. */
    @Test
    fun `query-replace in partial mode cannot touch the hidden tail`() = runTest {
        val viewModel = merged()
        // «C» есть ТОЛЬКО в скрытом хвосте — матч не должен найтись.
        assertEquals(
            ReplaceStartResult.NoMatches,
            viewModel.startQueryReplace("C", "Z", regexMode = false, absoluteCursorOffset = 4),
        )
        assertEquals("* A\n* B\nbody\nrowA* C\n", viewModel.text())
        // Положительный контроль: замена ВНУТРИ доступной части работает.
        assertEquals(
            ReplaceStartResult.Started,
            viewModel.startQueryReplace("rowA", "rowZ", regexMode = false, absoluteCursorOffset = 4),
        )
        viewModel.confirmReplace()
        assertEquals("* A\n* B\nbody\nrowZ* C\n", viewModel.text())
        assertEquals(17, viewModel.narrowingState.value.endOffset)
        assertEquals("* B\nbody\nrowZ", viewModel.visibleSlice())
    }

    /** D3: таблица, затрагивающая слитую строку, не выравнивается (хвост дословно). */
    @Test
    fun `table align touching the merged line is refused in partial mode`() = runTest {
        val session = NarrowingSession().apply {
            setFocus("todo.org", OutlineFocus(title = "A", level = 1, startLine = 0), 0..3)
        }
        // Слитая строка САМА табличная: строка ЗА сужением — табличная
        // «| x |y|»; yank «| z» на EGV сливается с ней → «| z| x |y|»
        // (начинается и кончается «|» — строка таблицы).
        val ring = KillRing().apply { push("| z") }
        val viewModel = loaded(
            "* A\n| a |b|\n| c |d|\n| e |f|\n| x |y|\n",
            killRing = ring,
            narrowingSession = session,
        )
        val egv = 4 + 8 + 8 + 8 // lineStart(4)
        viewModel.yank(egv)
        assertEquals(egv + 3, viewModel.narrowingState.value.endOffset)
        // Tab на строке таблицы: выравнивание задело бы слитую строку → отказ.
        viewModel.onTableTab(5)
        assertEquals("* A\n| a |b|\n| c |d|\n| e |f|\n| z| x |y|\n", viewModel.text())
        assertEquals(egv + 3, viewModel.narrowingState.value.endOffset)
        assertTrue(!viewModel.visibleSlice().contains("| x |y|"))
    }

    /** D3: таблица ДО слитой строки выравнивается, маркер сдвигается байтовой дельтой. */
    @Test
    fun `table align before the merged line shifts the marker`() = runTest {
        val session = NarrowingSession().apply {
            setFocus("todo.org", OutlineFocus(title = "A", level = 1, startLine = 0), 0..2)
        }
        val ring = KillRing().apply { push("X") }
        val viewModel = loaded("* A\n| a |b|\nbody\n* B\n", killRing = ring, narrowingSession = session)
        val egv = 4 + 8 + 5 // lineStart(3)
        viewModel.yank(egv)
        assertEquals(egv + 1, viewModel.narrowingState.value.endOffset)
        assertTrue(viewModel.onTableTab(5))
        // Выравнивание «| a |b|» → «| a | b |» (+2 байта): EGV сдвинут, хвост дословно.
        assertEquals(egv + 3, viewModel.narrowingState.value.endOffset)
        assertTrue(viewModel.text().endsWith("X* B\n"))
        assertTrue(viewModel.visibleSlice().endsWith("X"))
        assertTrue(!viewModel.visibleSlice().contains("* B"))
    }

    /** D4: mc C-d на EGV инертен (Emacs end-of-buffer), хвост не удаляется. */
    @Test
    fun `mc C-d at EGV must not delete the hidden tail`() = runTest {
        val viewModel = merged()
        assertTrue(viewModel.mcMarkNextLines(8)) // master 8, fake 13
        viewModel.movePointTo(8, 17, "hardware", "test") // master → EGV
        assertTrue(viewModel.mcDeleteForward())
        // Удалён только символ у fake (13: «r» строки «rowA»); правка на E инертна.
        assertEquals("* A\n* B\nbody\nowA* C\n", viewModel.text())
        assertEquals(16, viewModel.narrowingState.value.endOffset)
    }

    /** D4 (симметрия): mc DEL на B не правит текст ДО сужения. */
    @Test
    fun `mc DEL at B must not delete text before the narrowing`() = runTest {
        val viewModel = merged()
        assertTrue(viewModel.mcMarkNextLines(8)) // master 8, fake 13
        viewModel.movePointTo(8, 4, "hardware", "test") // master → B
        assertTrue(viewModel.mcDeleteBackward())
        // Master на B инертен; fake на 13 (колонка 0 слитой строки) удаляет
        // ПРЕДЫДУЩИЙ разделитель (12) — «body» склеивается с видимой частью.
        assertEquals("* A\n* B\nbodyrowA* C\n", viewModel.text())
        assertEquals(16, viewModel.narrowingState.value.endOffset)
    }

    /** D5: headline-команда на слитой строке с `*` сдвигает EGV (правка до E). */
    @Test
    fun `org-todo on a starred merged line shifts EGV`() = runTest {
        val session = NarrowingSession().apply {
            setFocus("todo.org", OutlineFocus(title = "A", level = 1, startLine = 0), 0..0)
        }
        val ring = KillRing().apply { push("* X") }
        val viewModel = loaded("* A\n* B\n", killRing = ring, narrowingSession = session)
        viewModel.yank(4) // «* A\n* X* B\n», window (0,2), EGV=7
        assertEquals(7, viewModel.narrowingState.value.endOffset)
        viewModel.movePointTo(4, 5, "hardware", "test")
        assertTrue(viewModel.mxCycleTodo(5, TodoKeywordSet.DEFAULT))
        assertEquals("* A\n* TODO X* B\n", viewModel.text())
        assertEquals(12, viewModel.narrowingState.value.endOffset)
        assertEquals("* A\n* TODO X", viewModel.visibleSlice())
    }

    /** D6: mc-замена региона, кончающаяся на E (null-режим) — partial создаётся (N-1). */
    @Test
    fun `mc region-yank ending at point-max stays visible`() = runTest {
        val viewModel = loaded("* A\n* B\nbody\n* C\n", narrowingSession = sessionB())
        assertTrue(viewModel.mcMarkNextLines(4)) // master 4, fake 8 (внутри региона → fallback)
        assertTrue(viewModel.mcSetMark())
        viewModel.movePointTo(4, 13, "hardware", "test") // регион master [4,13)
        assertTrue(viewModel.mcInsert("X"))
        assertEquals("* A\nX* C\n", viewModel.text())
        assertEquals(5, viewModel.narrowingState.value.endOffset)
        assertEquals("X", viewModel.visibleSlice())
    }

    /** D8: EOF без финального newline — граничная вставка остаётся построчной (E==docLen). */
    @Test
    fun `boundary insert at EOF without final newline stays line mode`() = runTest {
        val session = NarrowingSession().apply {
            setFocus("todo.org", OutlineFocus(title = "B", level = 1, startLine = 1), 1..1)
        }
        val ring = KillRing().apply { push("X") }
        val viewModel = loaded("* A\n* B", killRing = ring, narrowingSession = session)
        viewModel.yank(7) // point-max = docLen (нет финального \n)
        assertEquals("* A\n* BX", viewModel.text())
        assertNull(viewModel.narrowingState.value.endOffset)
        assertEquals("* BX", viewModel.visibleSlice())
    }

    /** D8: CRLF-ТЕКСТ вставки в LF-документ — lfText-координаты, маркер за вставкой. */
    @Test
    fun `crlf insert text into lf document keeps marker coordinates`() = runTest {
        val ring = KillRing().apply { push("rowA\r\nrowB") }
        val viewModel = loaded("* A\n* B\nbody\n* C\n", killRing = ring, narrowingSession = sessionB())
        viewModel.yank(13)
        assertEquals("* A\n* B\nbody\nrowA\nrowB* C\n", viewModel.text())
        assertEquals(22, viewModel.narrowingState.value.endOffset) // 13 + lenLF(9)
        assertEquals("* B\nbody\nrowA\nrowB", viewModel.visibleSlice())
    }

    // --- Круг 2 ревью: N1/N4/N5 ---------------------------------------------

    /** N1: набор после delete-all (пустое окно) не раскрывает скрытый хвост. */
    @Test
    fun `typing after delete-all of partial slice keeps the tail hidden`() = runTest {
        val viewModel = merged()
        viewModel.onTextChanged("") // пустое окно (1,1), EGV==B
        viewModel.onTextChanged("X")
        assertEquals("* A\nX* C\n", viewModel.text())
        assertEquals(5, viewModel.narrowingState.value.endOffset)
        assertEquals("X", viewModel.visibleSlice())
        // Многострочный набор: строки принадлежат сужению, хвост за EGV.
        viewModel.onTextChanged("X\nY")
        assertEquals("* A\nX\nY* C\n", viewModel.text())
        assertEquals(7, viewModel.narrowingState.value.endOffset)
        assertEquals("X\nY", viewModel.visibleSlice())
    }

    /** N4: IME delete-forward на EGV инертен (defense in depth публичного API). */
    @Test
    fun `mc IME delete-forward at EGV must not delete the hidden tail`() = runTest {
        val viewModel = merged()
        assertTrue(viewModel.mcMarkNextLines(8)) // master 8, fake 13
        viewModel.movePointTo(8, 17, "hardware", "test") // master → EGV
        assertTrue(viewModel.mcImeEdit(McImeEdit.DeleteForward(17, 1)))
        // Правка master на E инертна; fake удаляет «r» (13).
        assertEquals("* A\n* B\nbody\nowA* C\n", viewModel.text())
        assertEquals(16, viewModel.narrowingState.value.endOffset)
    }

    /** N5: undo/redo снапшота пустого окна сохраняет сужение (не «фокус потерян»). */
    @Test
    fun `undo redo of empty narrowing snapshot keeps the narrowing`() = runTest {
        val viewModel = merged()
        viewModel.onTextChanged("")
        assertTrue(viewModel.visibleSlice().isEmpty())
        viewModel.undo()
        assertEquals(17, viewModel.narrowingState.value.endOffset)
        viewModel.redo()
        assertEquals(EditorWindow(1, 1), viewModel.narrowingState.value.window)
        assertTrue(viewModel.visibleSlice().isEmpty())
        assertTrue(!viewModel.narrowingState.value.focusLost)
    }

    // --- Круг 3 ревью: K1/K2 ------------------------------------------------

    /** Гарнесс оконного сужения (>150 KiB): поддерево в середине файла. */
    private fun TestScope.windowedNarrowed(): Pair<EditorViewModel, Int> {
        val subLine = 6000
        val text = buildString {
            for (i in 0 until subLine) append("* filler $i ${"x".repeat(30)}\n")
            append("** Sub $subLine\n")
            for (j in 1 until 115) append("*** leaf $j ${"y".repeat(20)}\n")
            for (i in 0 until 2000) append("* tail $i ${"x".repeat(30)}\n")
        }
        val session = NarrowingSession().apply {
            setFocus(
                "todo.org",
                OutlineFocus(title = "Sub $subLine", level = 2, startLine = subLine),
                IntRange(subLine, subLine + 114),
            )
        }
        val ring = KillRing().apply { push("rowA") }
        val viewModel = loaded(text, killRing = ring, narrowingSession = session)
        val egv = ListMotionDocument(viewModel.buffer().lines, viewModel.buffer().endsWithNewline)
            .lineStartOffset(subLine + 115)
        viewModel.yank(egv)
        return viewModel to egv
    }

    /** K1: оконный МНОГОСТРОЧНЫЙ batch-набор в пустое окно — маркер, хвост скрыт. */
    @Test
    fun `windowed batch typing into empty narrowing keeps the tail hidden`() = runTest {
        val (viewModel, _) = windowedNarrowed()
        val editWindow = requireNotNull(viewModel.windowState.value.window)
        // delete-all доступной части → пустое сужение.
        viewModel.onWindowTextChanged(editWindow, "")
        assertTrue(viewModel.visibleSlice().isEmpty())
        // Многострочный batch БЕЗ завершающего \n (K1): свои строки видны,
        // хвост скрыт, маркер за набором.
        val w2 = requireNotNull(viewModel.windowState.value.window)
        viewModel.onWindowTextChanged(w2, "X\nY")
        assertNotNull(viewModel.narrowingState.value.endOffset)
        assertEquals("X\nY", viewModel.visibleSlice())
        assertTrue(viewModel.text().contains("Y* tail 0"))
    }

    /** N1 оконный: однострочный набор и набор с `\n` из пустого окна. */
    @Test
    fun `windowed single-line and newline typing into empty narrowing`() = runTest {
        val (viewModel, _) = windowedNarrowed()
        val editWindow = requireNotNull(viewModel.windowState.value.window)
        viewModel.onWindowTextChanged(editWindow, "")
        assertTrue(viewModel.visibleSlice().isEmpty())
        val w2 = requireNotNull(viewModel.windowState.value.window)
        viewModel.onWindowTextChanged(w2, "X")
        assertNotNull(viewModel.narrowingState.value.endOffset)
        assertEquals("X", viewModel.visibleSlice())
        assertTrue(!viewModel.visibleSlice().contains("* tail 0"))
        // Набор с завершающим \n — построчный конец (канонизация).
        val w3 = requireNotNull(viewModel.windowState.value.window)
        viewModel.onWindowTextChanged(w3, "X\n")
        assertNull(viewModel.narrowingState.value.endOffset)
        assertEquals("X\n", viewModel.visibleSlice())
        assertTrue(!viewModel.visibleSlice().contains("* tail 0"))
    }

    /** K2: fallback IME delete-backward ЗА EGV клампится (хвост не правится). */
    @Test
    fun `mc IME fallback delete-backward beyond EGV is clamped`() = runTest {
        val viewModel = merged() // EGV=17, хвост «* C» с 17
        assertTrue(viewModel.mcMarkNextLines(8))
        viewModel.movePointTo(8, 17, "hardware", "test")
        // diff НЕ на master (19 ≠ 17) → fallback; диапазон за EGV.
        assertTrue(viewModel.mcImeEdit(McImeEdit.DeleteBackward(19, 1)))
        assertEquals("* A\n* B\nbody\nrowA* C\n", viewModel.text())
        assertEquals(17, viewModel.narrowingState.value.endOffset)
    }
}
