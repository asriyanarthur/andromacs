package com.example.andromacs.feature.editor

import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.editor.EmacsMotion
import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.save.SaveOutcome
import com.example.andromacs.core.io.save.SaveSuccess
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.logging.LogRecord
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
    ): EditorViewModel {
        val viewModel = EditorViewModel(
            relativePath = "todo.org",
            repository = FakeEditorRepository(text),
            saveRepository = FakeSaveRepository(),
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            killRing = killRing,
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
