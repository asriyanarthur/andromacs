package com.example.andromacs.feature.editor

import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.editor.EditorWindow
import com.example.andromacs.core.editor.EmacsMotion
import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.save.SaveOutcome
import com.example.andromacs.core.io.save.SaveSuccess
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.logging.LogRecord
import com.example.andromacs.core.parser.OutlineFocus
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * JVM tests of the editor mark/region and kill-ring (S-059 FR-1…FR-6,
 * AC-1/AC-2, T-314): `C-SPC` starts/extends the region, `M-w` copies,
 * `C-y`/`M-y` yank and yank-pop as ordinary edits, and the cycle ends on any
 * other input.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class EditorViewModelMarkTest {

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

    private fun TestScope.loaded(
        text: String,
        killRing: KillRing = KillRing(),
        narrowingSession: com.example.andromacs.feature.outline.NarrowingSession =
            com.example.andromacs.feature.outline.NarrowingSession(),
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

    private fun EditorViewModel.move(command: EmacsMotion.Command, offset: Int): Int =
        requireNotNull(movePoint(command, offset, viewportLines = 40, source = "hardware"))

    // --- mark / region ------------------------------------------------------

    @Test
    fun `setMark starts an empty region and publishes it`() = runTest {
        val viewModel = loaded("hello world\n")
        assertFalse(viewModel.markState.value.active)
        assertTrue(viewModel.setMark(6))
        val mark = viewModel.markState.value
        assertTrue(mark.active)
        assertEquals(6, mark.mark)
        assertEquals(6, mark.start)
        assertEquals(6, mark.endExclusive)
        assertEquals(0, mark.length)
    }

    @Test
    fun `motion with an active mark extends the published region`() = runTest {
        val viewModel = loaded("hello world\n")
        viewModel.setMark(0)
        val point = viewModel.move(EmacsMotion.Command.FORWARD_WORD, 0)
        assertEquals(5, point)
        val mark = viewModel.markState.value
        assertEquals(0, mark.mark)
        assertEquals(0, mark.start)
        assertEquals(5, mark.endExclusive)
        assertEquals(5, mark.length)
        // The field receives the region, not a collapsed cursor.
        val request = requireNotNull(viewModel.selectionRequest.value)
        assertEquals(0, request.start)
        assertEquals(5, request.end)
    }

    @Test
    fun `region stays sorted when point moves before the mark`() = runTest {
        val viewModel = loaded("hello world\n")
        viewModel.setMark(6)
        viewModel.move(EmacsMotion.Command.BACKWARD_WORD, 6)
        val mark = viewModel.markState.value
        assertEquals(6, mark.mark)
        assertEquals(0, mark.start)
        assertEquals(6, mark.endExclusive)
    }

    @Test
    fun `user selection report clears the mark`() = runTest {
        val viewModel = loaded("hello world\n")
        viewModel.setMark(0)
        viewModel.move(EmacsMotion.Command.FORWARD_WORD, 0)
        // A tap/typing report arrives through the screen's onSelectionChanged.
        viewModel.onSelectionChanged(2, 2)
        assertFalse(viewModel.markState.value.active)
        // The next motion is a plain cursor move again.
        val point = viewModel.move(EmacsMotion.Command.FORWARD_CHAR, 2)
        assertEquals(3, point)
        assertEquals(3, viewModel.markState.value.start)
        assertEquals(3, viewModel.markState.value.endExclusive)
    }

    @Test
    fun `editing the buffer clears the mark`() = runTest {
        val viewModel = loaded("hello world\n")
        viewModel.setMark(0)
        viewModel.onTextChanged("hello world!\n")
        assertFalse(viewModel.markState.value.active)
    }

    @Test
    fun `repeated setMark deactivates the region like Emacs`() = runTest {
        // S-059 FR-2 / dogfood 2026-12-06: повторный C-SPC снимает регион
        // (Emacs deactivate-mark). Без этого регион «залипал» после M-w и
        // следующий C-y заменял бы выделение вместо вставки в точку.
        val viewModel = loaded("hello world\n")
        viewModel.setMark(0)
        viewModel.setMark(6)
        assertFalse(viewModel.markState.value.active)
        assertNull(viewModel.markState.value.mark)
        // Третий C-SPC снова ставит mark в текущую точку.
        viewModel.setMark(6)
        assertEquals(6, viewModel.markState.value.mark)
    }

    // --- M-w / C-y / M-y ----------------------------------------------------

    @Test
    fun `killRingSave copies the region and pushes the ring`() = runTest {
        val viewModel = loaded("hello world\n")
        viewModel.setMark(0)
        viewModel.move(EmacsMotion.Command.FORWARD_WORD, 0)
        val copied = viewModel.killRingSave(0, 5)
        assertEquals("hello", copied)
        assertEquals("hello", viewModel.killRingHead())
        // Copy does not touch the buffer.
        assertEquals("hello world\n", viewModel.text())
        assertFalse(viewModel.isDirty)
    }

    @Test
    fun `killRingSave deactivates the mark and leaves point at the region end`() = runTest {
        // Dogfood 2026-12-06: после копирования регион снимается, курсор —
        // на конце копии, поэтому C-y вставляет ПОСЛЕ неё, а не заменяет её.
        val viewModel = loaded("hello world\n")
        viewModel.setMark(0)
        viewModel.move(EmacsMotion.Command.FORWARD_WORD, 0) // point = 5
        assertEquals("hello", viewModel.killRingSaveAtPoint(5))
        assertFalse(viewModel.markState.value.active)
        val request = requireNotNull(viewModel.selectionRequest.value)
        assertEquals(5, request.start)
        assertEquals(5, request.end)

        // Копируем-вставляем сценарием владельца: точка 5, вставка в 5.
        val inserted = requireNotNull(viewModel.yank(5))
        assertEquals(5, inserted.start)
        assertEquals("hellohello world\n", viewModel.text())
    }

    @Test
    fun `owner scenario two kills then yank`() = runTest {
        // Точная последовательность instrumented-теста yank-pop.
        val viewModel = loaded("one two\n")
        viewModel.setMark(0)
        viewModel.move(EmacsMotion.Command.FORWARD_WORD, 0)      // 3
        assertEquals("one", viewModel.killRingSaveAtPoint(3))
        viewModel.clearMark()
        viewModel.move(EmacsMotion.Command.BEGINNING_OF_BUFFER, 3) // 0
        viewModel.move(EmacsMotion.Command.FORWARD_WORD, 0)      // 3
        viewModel.move(EmacsMotion.Command.FORWARD_WORD, 3)      // 7
        viewModel.setMark(7)
        viewModel.move(EmacsMotion.Command.BACKWARD_WORD, 7)     // 4
        assertEquals(4, viewModel.markState.value.start)
        assertEquals(7, viewModel.markState.value.endExclusive)
        assertEquals("two", viewModel.killRingSaveAtPoint(4))
        assertEquals("two", viewModel.killRingHead())
        viewModel.move(EmacsMotion.Command.END_OF_BUFFER, 4)     // 8
        // Текст был "one two\n" (8 символов, БЕЗ завершающего перевода
        // строки): M-> = 8, вставка добавляет строку без финального `\n` —
        // буфер сохраняет отсутствие финального перевода строки (T-027).
        val inserted = viewModel.yank(8)
        assertNotNull(inserted)
        assertEquals("one two\ntwo", viewModel.text())
    }

    @Test
    fun `killRingSave with no mark copies nothing`() = runTest {
        val viewModel = loaded("hello\n")
        assertNull(viewModel.killRingSaveAtPoint(3))
        assertNull(viewModel.killRingHead())
    }

    @Test
    fun `killRingSave of an empty or missing region is a no-op`() = runTest {
        val viewModel = loaded("hello world\n")
        assertNull(viewModel.killRingSave(3, 3))
        assertNull(viewModel.killRingHead())
        // Out-of-range clamp collapses to empty as well.
        assertNull(viewModel.killRingSave(500, 600))
    }

    @Test
    fun `yank inserts the ring head at point as one edit`() = runTest {
        val viewModel = loaded("hello world\n")
        viewModel.killRingSave(0, 5)
        val inserted = requireNotNull(viewModel.yank(11))
        assertEquals(11, inserted.start)
        assertEquals(16, inserted.endExclusive)
        assertEquals("hello worldhello\n", viewModel.text())
        assertTrue(viewModel.isDirty)
        assertTrue(viewModel.historyState.value.canUndo)
        // Undo restores the pre-yank buffer in one step.
        viewModel.undo()
        assertEquals("hello world\n", viewModel.text())
    }

    @Test
    fun `yank with an active region replaces it`() = runTest {
        val viewModel = loaded("aaa bbb\n")
        viewModel.killRingSave(4, 7) // "bbb"
        viewModel.setMark(0)
        viewModel.movePoint(EmacsMotion.Command.FORWARD_WORD, 0, 40, "hardware") // 0..3
        val inserted = requireNotNull(viewModel.yank(3))
        assertEquals("bbb bbb\n", viewModel.text())
        assertEquals(0, inserted.start)
        assertEquals(3, inserted.endExclusive)
        // The region is deactivated by yank.
        assertFalse(viewModel.markState.value.active)
    }

    @Test
    fun `yank of an empty ring is inert`() = runTest {
        val viewModel = loaded("hello\n")
        assertNull(viewModel.yank(0))
        assertEquals("hello\n", viewModel.text())
        assertFalse(viewModel.isDirty)
    }

    @Test
    fun `yank at the narrowing end boundary stays visible in the narrowed slice`() = runTest {
        // T-335 (dogfood 2026-12-08): сужение поддерева, курсор на конце
        // среза (`M->`), C-y — строки повестки обязаны попасть ВНУТРЬ
        // сужения (Emacs: point-max узкого буфера — вставка расширяет
        // доступную область), а не за его статическую границу.
        val session = com.example.andromacs.feature.outline.NarrowingSession().apply {
            setFocus(
                "todo.org",
                OutlineFocus(title = "B", level = 2, startLine = 1),
                1..2,
            )
        }
        val ring = KillRing().apply { push("rowA\nrowB\nrowC") }
        val viewModel = loaded(
            "* A\n* B\nbody\n* C\n",
            killRing = ring,
            narrowingSession = session,
        )
        // Сужение [1, 3): строки «* B», «body».
        assertEquals(EditorWindow(1, 3), viewModel.narrowingState.value.window)

        // Точка — граница конца сужения: абсолютное смещение начала
        // строки 3 («* C») = len("* A\n") + len("* B\n") + len("body\n").
        val point = 4 + 4 + 5
        val inserted = requireNotNull(viewModel.yank(point))
        assertEquals(point, inserted.start)

        // Конец сужения вырос за вставку: последняя строка вставки слилась
        // со следующей строкой файла («rowC* C»). T-373 (амандмент D-1,
        // AC-2): ВИДИМА только вставка — EGV = конец «rowC» (13 + 14 = 27),
        // хвост «* C» за EGV скрыт (канон Emacs; прежний ассерт целой слитой
        // строки закреплял дефект dogfood 2026-12-10).
        val narrowing = viewModel.narrowingState.value
        assertEquals(EditorWindow(1, 6), narrowing.window)
        assertEquals(27, narrowing.endOffset)
        val raw = (viewModel.state.value as EditorState.Loaded)
            .buffer.windowText(narrowing.window!!)
        assertEquals("* B\nbody\nrowA\nrowB\nrowC* C\n", raw)
        // Видимая часть — клип до EGV (B = lineStart(1) = 4).
        assertEquals("* B\nbody\nrowA\nrowB\nrowC", raw.substring(0, 27 - 4))
        // Буфер — весь файл; вне сужения байты не тронуты.
        assertEquals("* A\n* B\nbody\nrowA\nrowB\nrowC* C\n", viewModel.text())
        // Undo — один шаг, возвращает и сужение, и маркер, и текст.
        viewModel.undo()
        assertEquals("* A\n* B\nbody\n* C\n", viewModel.text())
        assertEquals(EditorWindow(1, 3), viewModel.narrowingState.value.window)
        assertNull(viewModel.narrowingState.value.endOffset)
    }

    @Test
    fun `single-line yank at the narrowing end boundary stays visible`() = runTest {
        // D-1 ревью круга 1: однострочная вставка на границе конца сужения
        // (delta == 0, текст слипается со следующей строкой файла) обязана
        // быть видна — ранний выход по delta закрывал только delta > 0.
        val session = com.example.andromacs.feature.outline.NarrowingSession().apply {
            setFocus("todo.org", OutlineFocus(title = "B", level = 2, startLine = 1), 1..2)
        }
        val ring = KillRing().apply { push("rowA") } // одна строка БЕЗ \n
        val viewModel = loaded(
            "* A\n* B\nbody\n* C\n",
            killRing = ring,
            narrowingSession = session,
        )
        // point-max сужения [1,3): абсолютное смещение начала строки 3.
        viewModel.yank(13)
        // T-373 (амандмент D-1, AC-2): окно = max(3 + 0, конец правки 4) = 4,
        // но EGV = конец вставки (13 + 4 = 17): виден «rowA», хвост «* C»
        // за EGV скрыт (прежний ассерт целой слитой строки закреплял дефект).
        val narrowing = viewModel.narrowingState.value
        assertEquals(EditorWindow(1, 4), narrowing.window)
        assertEquals(17, narrowing.endOffset)
        val raw = (viewModel.state.value as EditorState.Loaded)
            .buffer.windowText(narrowing.window!!)
        assertEquals("* B\nbody\nrowA* C\n", raw)
        assertEquals("* B\nbody\nrowA", raw.substring(0, 17 - 4))
        assertEquals("* A\n* B\nbody\nrowA* C\n", viewModel.text())
    }

    @Test
    fun `yank ending with newline at the narrowing end does not swallow the next line`() = runTest {
        // D-2 ревью круга 1: вставка с завершающим `\n` на границе не
        // включает в сужение НЕТРОНУТУЮ следующую строку (S-017 FR-3/FR-4):
        // конец правки — по последнему вставленному символу, не по `after`.
        val session = com.example.andromacs.feature.outline.NarrowingSession().apply {
            setFocus("todo.org", OutlineFocus(title = "B", level = 2, startLine = 1), 1..2)
        }
        // Копия целых строк (регион `C-SPC C-n M-w` в редакторе) — с `\n`.
        val ring = KillRing().apply { push("rowA\nrowB\nrowC\n") }
        val viewModel = loaded(
            "* A\n* B\nbody\n* C\n",
            killRing = ring,
            narrowingSession = session,
        )
        viewModel.yank(13)
        // Вставка строк 3–5; конец сужения — за последней тронутой строкой,
        // соседний заголовок «* C» (строка 6) остаётся ВНЕ среза.
        assertEquals(EditorWindow(1, 6), viewModel.narrowingState.value.window)
        // T-373: завершающий `\n` канонизирует конец в построчный (D-2 прежен).
        assertNull(viewModel.narrowingState.value.endOffset)
        val slice = (viewModel.state.value as EditorState.Loaded)
            .buffer.windowText(viewModel.narrowingState.value.window!!)
        assertEquals("* B\nbody\nrowA\nrowB\nrowC\n", slice)
        assertTrue(!slice.contains("* C"))
        assertEquals("* A\n* B\nbody\nrowA\nrowB\nrowC\n* C\n", viewModel.text())
    }

    @Test
    fun `yankPop after trailing-newline yank keeps the replacement tail visible`() = runTest {
        // N-1 (ревью круга 2, репро A): M-y после вставки целых строк с `\n` —
        // замена заканчивается на границе конца сужения; слипшийся хвост
        // обязан оставаться видимым (регрессия закрытия D-2: перебор круга 1
        // маскировал гэп ветки «правка внутри диапазона»).
        val session = com.example.andromacs.feature.outline.NarrowingSession().apply {
            setFocus("todo.org", OutlineFocus(title = "B", level = 2, startLine = 1), 1..2)
        }
        val ring = KillRing().apply {
            push("rowA")                 // старший элемент — одна строка БЕЗ \n
            push("rowA\nrowB\nrowC\n")   // голова — целые строки С \n
        }
        val viewModel = loaded(
            "* A\n* B\nbody\n* C\n",
            killRing = ring,
            narrowingSession = session,
        )
        // M-> + C-y: сужение [1,6) — вставка строк 3–5, нетронутый «* C» вне.
        viewModel.yank(13)
        assertEquals(EditorWindow(1, 6), viewModel.narrowingState.value.window)
        // M-y: замена [13,28) на «rowA» — слипшаяся строка 3 видна.
        viewModel.yankPop()
        assertEquals(EditorWindow(1, 4), viewModel.narrowingState.value.window)
        val slice = (viewModel.state.value as EditorState.Loaded)
            .buffer.windowText(viewModel.narrowingState.value.window!!)
        assertEquals("* B\nbody\nrowA* C\n", slice)
        assertEquals("* A\n* B\nbody\nrowA* C\n", viewModel.text())
    }

    @Test
    fun `region yank ending at point-max keeps the merged tail visible`() = runTest {
        // N-1 (ревью круга 2, репро B): C-y с активным регионом до point-max
        // сужения — замена [8,13) на однострочную копию без `\n`: конец =
        // max(end + delta, конец правки) — строка со вставкой видна.
        val session = com.example.andromacs.feature.outline.NarrowingSession().apply {
            setFocus("todo.org", OutlineFocus(title = "B", level = 2, startLine = 1), 1..2)
        }
        val ring = KillRing().apply { push("rowA") }
        val viewModel = loaded(
            "* A\n* B\nbody\n* C\n",
            killRing = ring,
            narrowingSession = session,
        )
        viewModel.setMark(8) // C-SPC в начале «body» (строка 2 внутри среза)
        viewModel.yank(13)   // M-> (point-max) + C-y: замена региона [8,13)
        assertEquals(EditorWindow(1, 3), viewModel.narrowingState.value.window)
        val slice = (viewModel.state.value as EditorState.Loaded)
            .buffer.windowText(viewModel.narrowingState.value.window!!)
        assertEquals("* B\nrowA* C\n", slice)
        assertEquals("* A\n* B\nrowA* C\n", viewModel.text())
    }

    @Test
    fun `yankPop replaces the last yank with an older ring item`() = runTest {
        val viewModel = loaded("one two three\n")
        viewModel.killRingSave(0, 3) // "one"
        viewModel.killRingSave(4, 7) // "two"
        // Head is "two".
        // Point 13 = end of the first line: the yank appends before `\n`.
        val first = requireNotNull(viewModel.yank(13))
        assertEquals("one two threetwo\n", viewModel.text())
        assertEquals("two", viewModel.text().substring(first.start, first.endExclusive))
        // M-y swaps the insertion for the previous kill "one".
        val popped = requireNotNull(viewModel.yankPop())
        assertEquals("one two threeone\n", viewModel.text())
        assertEquals("one", viewModel.text().substring(popped.start, popped.endExclusive))
        assertEquals(first.start, popped.start)
        // One undo step per replacement: undo brings "two" back.
        viewModel.undo()
        assertEquals("one two threetwo\n", viewModel.text())
    }

    @Test
    fun `yankPop outside the cycle is inert`() = runTest {
        val viewModel = loaded("hello\n")
        viewModel.killRingSave(0, 5)
        assertNull(viewModel.yankPop())
        assertEquals("hello\n", viewModel.text())
    }

    @Test
    fun `any other edit ends the yank cycle`() = runTest {
        val viewModel = loaded("one two\n")
        viewModel.killRingSave(0, 3) // "one"
        viewModel.killRingSave(4, 7) // "two"
        viewModel.yank(7)
        assertTrue(viewModel.yankPopAvailable)
        // Typing after the yank closes the cycle (Emacs: yank-pop not allowed).
        viewModel.onTextChanged(viewModel.text() + "x")
        assertFalse(viewModel.yankPopAvailable)
        assertNull(viewModel.yankPop())
    }

    @Test
    fun `clearMark drops the region and the yank cycle`() = runTest {
        val viewModel = loaded("hello\n")
        viewModel.killRingSave(0, 5)
        viewModel.yank(5)
        viewModel.setMark(2)
        viewModel.clearMark()
        assertFalse(viewModel.markState.value.active)
        assertFalse(viewModel.yankPopAvailable)
    }

    @Test
    fun `kill ring survives a buffer reload but the mark does not`() = runTest {
        val viewModel = loaded("hello\n")
        viewModel.killRingSave(0, 5)
        viewModel.setMark(1)
        viewModel.load()
        advanceUntilIdle()
        // S-059 §6: the ring lives in the VM; the region does not survive.
        assertEquals("hello", viewModel.killRingHead())
        assertFalse(viewModel.markState.value.active)
    }

    @Test
    fun `shared ring one kill-ring across view models`() = runTest {
        // T-322 (OQ-053): один kill-ring на приложение — буферы делят
        // историю, как Emacs делит один ring на сессию (S-059 NFR-2).
        val shared = KillRing()
        val first = loaded("alpha beta\n", killRing = shared)
        val second = loaded("second\n", killRing = shared)
        first.setMark(0)
        assertEquals("alpha", first.killRingSaveAtPoint(5))
        first.setMark(6)
        assertEquals("beta", first.killRingSaveAtPoint(10))
        // Голова общего ring — копия первого буфера: C-y второго вставляет её.
        val inserted = requireNotNull(second.yank(7))
        assertEquals("second\nbeta", second.text())
        assertEquals(7, inserted.start)
        // M-y листает ту же общую историю — вставка меняется на «alpha».
        val popped = requireNotNull(second.yankPop())
        assertEquals("second\nalpha", second.text())
        assertEquals(7, popped.start)
        assertEquals(7 + "alpha".length, popped.endExclusive)
    }

    @Test
    fun `yank imports the system clipboard into an empty ring`() = runTest {
        // T-324 (Emacs interprogram-paste): после перезапуска приложения ring
        // пуст, системный буфер — нет; C-y вставляет буфер и кладёт его в
        // голову истории (dogfood 2026-12-07: «вставка из буфера работает,
        // C-y — нет»).
        val viewModel = loaded("x\n")
        val inserted = requireNotNull(viewModel.yank(2, interprogramPaste = "from clipboard"))
        assertEquals("x\nfrom clipboard", viewModel.text())
        assertEquals(2, inserted.start)
        assertEquals("from clipboard", viewModel.killRingHead())
        assertTrue("импорт входит в историю", viewModel.yankPopAvailable)
    }

    @Test
    fun `yank does not duplicate the clipboard equal to the head`() = runTest {
        // Буфер после M-w равен голове ring — дубля в истории быть не должно:
        // M-y от вставки листает к ПРЕДЫДУЩЕЙ внутренней копии «one»
        // (при дублировании вставка бы не изменилась).
        val viewModel = loaded("one two\n")
        viewModel.setMark(0)
        viewModel.killRingSaveAtPoint(3) // "one"
        viewModel.setMark(4)
        viewModel.killRingSaveAtPoint(7) // "two" — голова; буфер == "two"
        viewModel.yank(8, interprogramPaste = "two")
        assertEquals("one two\ntwo", viewModel.text())
        val popped = requireNotNull(viewModel.yankPop())
        assertEquals("one two\none", viewModel.text())
        assertEquals("one", viewModel.text().substring(popped.start, popped.endExclusive))
    }

    @Test
    fun `yank pushes a different clipboard entry to the head`() = runTest {
        // Внешняя копия перекрыла буфер: C-y импортирует её в голову,
        // M-y листает дальше к внутренней копии.
        val viewModel = loaded("second\n")
        viewModel.setMark(0)
        viewModel.killRingSaveAtPoint(6) // "second" — была головой и в буфере
        val inserted = requireNotNull(viewModel.yank(7, interprogramPaste = "external"))
        assertEquals("second\nexternal", viewModel.text())
        assertEquals(7, inserted.start)
        assertEquals("external", viewModel.killRingHead())
        viewModel.yankPop()
        assertEquals("second\nsecond", viewModel.text())
    }

    @Test
    fun `movement commands keep journaling without buffer content`() = runTest {
        val viewModel = loaded("secret-content\n")
        viewModel.setMark(0)
        viewModel.move(EmacsMotion.Command.FORWARD_WORD, 0)
        val events = AppLog.log.recentRecords().filterIsInstance<LogRecord.Event>()
            .filter { it.name == "ui.editor.emacs_key" }
        assertEquals("forward-word", events.last().attributes["command"])
        for (record in AppLog.log.recentRecords()) {
            for (value in record.attributes.values) {
                assertFalse(value.contains("secret-content"))
            }
        }
        assertNotNull(viewModel.selectionRequest.value)
    }
}
