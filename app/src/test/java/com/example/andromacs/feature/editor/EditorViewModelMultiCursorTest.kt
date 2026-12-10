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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * TC-5 (S-064 §14, T-364): классификация команд FR-7, lifecycle FR-6,
 * M-w-join/M-y-якорь, undo-один-снапшот + дрейф курсоров, лимит (master в
 * счёте), M-x toggle вне mc — no-op, классификатор IME-diff с фолбэком M-4.
 * Мутационный контроль: точные offset'ы/тексты ловят неверный remap,
 * вакуумный лимит и двойной снапшот undo.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class EditorViewModelMultiCursorTest {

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
        var calls: Int = 0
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

    /** Вход в mc через edit-lines: mark 0, point на строке [line] колонка 0. */
    private fun EditorViewModel.enterEditLines(point: Int) {
        setMark(0)
        movePointTo(0, point, "hardware", "test-setup")
        assertTrue(mcEditLines(point))
        assertTrue(mcState.value.active)
    }

    // --- маркировка / вход (FR-1/FR-6) ---------------------------------------

    @Test
    fun `edit-lines puts a cursor on every region line at the point column`() = runTest {
        val viewModel = loaded("aaa\nbbb\nccc\n")
        viewModel.enterEditLines(8)
        val mc = viewModel.mcState.value
        assertEquals(3, mc.count) // master included (m-5)
        assertEquals(listOf(0, 4), mc.cursors.map { it.point })
        assertEquals(8, mc.masterPoint)
        // FR-1: mark снимается.
        assertFalse(viewModel.markState.value.active)
    }

    @Test
    fun `edit-lines without mark is a hint, not a crash`() = runTest {
        val viewModel = loaded("aaa\nbbb\n")
        assertTrue(viewModel.mcEditLines(4))
        assertFalse(viewModel.mcState.value.active)
        assertEquals("Mark a set of lines first", viewModel.mcState.value.hint)
    }

    @Test
    fun `mark-next searches forward from the farthest cursor without wrap`() = runTest {
        val viewModel = loaded("foo bar\nfoo baz\n")
        viewModel.setMark(0)
        viewModel.movePointTo(0, 3, "hardware", "test-setup")
        assertTrue(viewModel.mcMarkNext(3))
        assertEquals(listOf(11), viewModel.mcState.value.cursors.map { it.point })
        assertEquals(listOf(8), viewModel.mcState.value.cursors.map { it.mark })
        // Второе вхождение исчерпано — подсказка, заворота нет.
        assertTrue(viewModel.mcMarkNext(3))
        assertEquals(1, viewModel.mcState.value.cursors.size)
        assertEquals("no more matches found.", viewModel.mcState.value.hint)
    }

    @Test
    fun `mark-next without region adds the next line at the same column`() = runTest {
        val viewModel = loaded("aa\nbb\ncc\n")
        assertTrue(viewModel.mcMarkNext(1))
        assertEquals(listOf(4), viewModel.mcState.value.cursors.map { it.point })
        assertTrue(viewModel.mcState.value.active)
    }

    @Test
    fun `mark-all takes every occurrence except master`() = runTest {
        val viewModel = loaded("foo x\nfoo y\nfoo z\n")
        viewModel.setMark(0)
        viewModel.movePointTo(0, 3, "hardware", "test-setup")
        assertTrue(viewModel.mcMarkAll(3))
        val mc = viewModel.mcState.value
        assertEquals(3, mc.count)
        assertEquals(listOf(9, 15), mc.cursors.map { it.point })
    }

    @Test
    fun `mark-all with empty region is the package hint`() = runTest {
        val viewModel = loaded("abc\n")
        assertTrue(viewModel.mcMarkAll(1))
        assertFalse(viewModel.mcState.value.active)
        assertEquals("Mark a region to match first.", viewModel.mcState.value.hint)
    }

    @Test
    fun `cursor limit counts the master — 1000 ok, 1001 refused`() = runTest {
        // 1000 вхождений: master + 999 fake = 1000 — вход разрешён.
        val ok = loaded("x\n".repeat(1000))
        ok.setMark(0)
        ok.movePointTo(0, 1, "hardware", "test-setup")
        assertTrue(ok.mcMarkAll(1))
        assertEquals(1000, ok.mcState.value.count)
        // 1001 вхождение: master + 1000 fake > лимита — сообщение, режима нет.
        val over = loaded("x\n".repeat(1001))
        over.setMark(0)
        over.movePointTo(0, 1, "hardware", "test-setup")
        assertTrue(over.mcMarkAll(1))
        assertFalse(over.mcState.value.active)
        assertEquals("cursor limit 1000 exceeded", over.mcState.value.hint)
    }

    // --- fan-out исполнение / undo (FR-2/FR-6/FR-7) ---------------------------

    @Test
    fun `insert fans out and undo restores in ONE step with cursor drift`() = runTest {
        val viewModel = loaded("aa\nbb\n")
        viewModel.enterEditLines(3) // fakes [0], master 3
        assertTrue(viewModel.mcInsert("X"))
        assertEquals("Xaa\nXbb\n", viewModel.text())
        // Point следует за СВОЕЙ вставкой и сдвигается более ранней (fake 0).
        assertEquals(5, viewModel.mcState.value.masterPoint)
        assertEquals(listOf(1), viewModel.mcState.value.cursors.map { it.point })
        assertTrue(viewModel.historyState.value.canUndo)
        // Undo — один снапшот на fan-out-команду.
        assertTrue(viewModel.undo())
        assertEquals("aa\nbb\n", viewModel.text())
        assertFalse(viewModel.historyState.value.canUndo)
        // Дрейф курсоров после undo — ожидаемое поведение (m-6): clamp, не
        // восстановление до-правочных offset'ов; режим жив.
        assertTrue(viewModel.mcState.value.active)
        assertTrue(viewModel.mcState.value.cursors.all { it.point <= 6 })
    }

    @Test
    fun `newline and delete fan out to every cursor`() = runTest {
        val viewModel = loaded("aa\nbb\n")
        viewModel.enterEditLines(3)
        assertTrue(viewModel.mcNewline())
        assertEquals("\naa\n\nbb\n", viewModel.text())
        assertTrue(viewModel.mcDeleteBackward())
        assertEquals("aa\nbb\n", viewModel.text())
        assertTrue(viewModel.mcDeleteForward())
        assertEquals("a\nb\n", viewModel.text())
    }

    @Test
    fun `fan-out motions move every cursor, M- less is run-once`() = runTest {
        val viewModel = loaded("aa\nbb\n")
        viewModel.enterEditLines(3) // fakes [0], master 3
        val target = viewModel.mcMove(EmacsMotion.Command.END_OF_LINE, 40, "hardware")
        assertEquals(5, target)
        assertEquals(listOf(2), viewModel.mcState.value.cursors.map { it.point })
        // M-< (BEGINNING_OF_BUFFER) — run-once: fake-курсоры НЕ схлопываются.
        viewModel.movePoint(EmacsMotion.Command.BEGINNING_OF_BUFFER, 5, 40, "hardware")
        assertEquals(listOf(2), viewModel.mcState.value.cursors.map { it.point })
        // Не-whitelist движение в mcMove отвергается.
        assertNull(viewModel.mcMove(EmacsMotion.Command.BEGINNING_OF_BUFFER, 40, "hardware"))
        // Журнал движения — прежний формат (FR-8).
        val events = AppLog.log.recentRecords().filterIsInstance<LogRecord.Event>()
            .filter { it.name == "ui.editor.emacs_key" }
        assertTrue(events.any { it.attributes["command"] == "end-of-line" })
    }

    @Test
    fun `tap moves master point, fakes survive, mark clears`() = runTest {
        val viewModel = loaded("aa\nbb\n")
        viewModel.enterEditLines(3)
        viewModel.onSelectionChanged(4, 4)
        assertEquals(4, viewModel.mcState.value.masterPoint)
        assertEquals(listOf(0), viewModel.mcState.value.cursors.map { it.point })
        assertTrue(viewModel.mcState.value.active)
    }

    // --- C-g / RET / toggle (FR-3/FR-6) ---------------------------------------

    @Test
    fun `keyboard-quit is two-step with marks and immediate without`() = runTest {
        val viewModel = loaded("aa\nbb\n")
        viewModel.enterEditLines(3)
        // C-SPC fan-out ставит mark'и всем курсорам.
        assertTrue(viewModel.mcSetMark())
        assertTrue(viewModel.markState.value.active)
        // Ступень 1: mark'и сняты, режим жив.
        assertTrue(viewModel.mcKeyboardQuit())
        assertTrue(viewModel.mcState.value.active)
        assertFalse(viewModel.markState.value.active)
        assertTrue(viewModel.mcState.value.cursors.all { it.mark == null })
        // Ступень 2: выход.
        assertTrue(viewModel.mcKeyboardQuit())
        assertFalse(viewModel.mcState.value.active)
        // Без mark'ов — выход сразу (холостой ступени нет, m-2).
        viewModel.enterEditLines(3)
        assertTrue(viewModel.mcKeyboardQuit())
        assertFalse(viewModel.mcState.value.active)
    }

    @Test
    fun `toggle exits mc and is a no-op with hint outside`() = runTest {
        val viewModel = loaded("aa\nbb\n")
        // Вне mc — no-op + подсказка (m-7), вход только маркирующей командой.
        assertTrue(viewModel.mcToggleMode())
        assertFalse(viewModel.mcState.value.active)
        assertTrue(viewModel.mcState.value.hint != null)
        viewModel.enterEditLines(3)
        assertTrue(viewModel.mcToggleMode())
        assertFalse(viewModel.mcState.value.active)
        assertEquals("aa\nbb\n", viewModel.text()) // RET без newline
    }

    // --- M-w / C-y / M-y (FR-7) ------------------------------------------------

    @Test
    fun `M-w joins marked regions in buffer order and skips unmarked cursors`() = runTest {
        val ring = KillRing()
        val viewModel = loaded("aa\nbb\n", killRing = ring)
        viewModel.setMark(0)
        viewModel.movePointTo(0, 2, "hardware", "test-setup")
        assertTrue(viewModel.mcMarkNextLines(2)) // fake 5 без mark
        val copied = viewModel.mcKillRingSave()
        assertEquals("aa", copied) // fake без mark пропущен
        assertEquals("aa", ring.head())
        // Mark'и сняты, point master — конец его копии.
        assertFalse(viewModel.markState.value.active)
        assertEquals(2, viewModel.mcState.value.masterPoint)
        assertEquals(listOf(5), viewModel.mcState.value.cursors.map { it.point })
        assertTrue(viewModel.mcState.value.cursors.all { it.mark == null })
    }

    @Test
    fun `M-w joins all marked regions with newline in one ring entry`() = runTest {
        val ring = KillRing()
        val viewModel = loaded("foo x\nfoo y\nfoo z\n", killRing = ring)
        viewModel.setMark(0)
        viewModel.movePointTo(0, 3, "hardware", "test-setup")
        assertTrue(viewModel.mcMarkAll(3))
        val copied = viewModel.mcKillRingSave()
        assertEquals("foo\nfoo\nfoo", copied)
        assertEquals("foo\nfoo\nfoo", ring.head())
        assertEquals(3, viewModel.mcState.value.masterPoint)
        assertEquals(listOf(9, 15), viewModel.mcState.value.cursors.map { it.point })
    }

    @Test
    fun `M-w without any mark returns null for the banner`() = runTest {
        val viewModel = loaded("aa\nbb\n")
        viewModel.enterEditLines(3)
        assertNull(viewModel.mcKillRingSave())
    }

    @Test
    fun `yank fans out and yank-pop replaces the anchor at every cursor`() = runTest {
        val ring = KillRing().apply {
            push("Z")
            push("XY")
        }
        val viewModel = loaded("aa\nbb\n", killRing = ring)
        viewModel.enterEditLines(3) // fakes [0], master 3
        val inserted = viewModel.mcYank()
        assertEquals("XYaa\nXYbb\n", viewModel.text())
        assertEquals(7, inserted?.endExclusive)
        // M-y: якорь = point − длина последнего yank (2) на каждом курсоре.
        val popped = viewModel.mcYankPop()
        assertEquals("Zaa\nZbb\n", viewModel.text())
        assertEquals(5, popped?.endExclusive)
        assertEquals(listOf(1), viewModel.mcState.value.cursors.map { it.point })
    }

    @Test
    fun `yank-pop outside the cycle is a hint`() = runTest {
        val viewModel = loaded("aa\nbb\n", killRing = KillRing().apply { push("X") })
        viewModel.enterEditLines(3)
        assertNull(viewModel.mcYankPop())
        assertTrue(viewModel.mcState.value.hint != null)
        assertEquals("aa\nbb\n", viewModel.text())
    }

    // --- IME-diff (FR-4, M-4 фолбэк) -------------------------------------------

    @Test
    fun `ime insert at master fans out`() = runTest {
        val viewModel = loaded("aa\nbb\n")
        viewModel.enterEditLines(3)
        assertTrue(viewModel.mcImeEdit(McImeEdit.Insert(3, "x")))
        assertEquals("xaa\nxbb\n", viewModel.text())
    }

    @Test
    fun `ime insert away from master falls back with shift and hint`() = runTest {
        val viewModel = loaded("aa\nbb\n")
        viewModel.enterEditLines(3) // fakes [0], master 3
        assertTrue(viewModel.mcImeEdit(McImeEdit.Insert(0, "z")))
        // Правка только в месте diff (master-only), fake сдвинулся.
        assertEquals("zaa\nbb\n", viewModel.text())
        assertEquals(listOf(1), viewModel.mcState.value.cursors.map { it.point })
        assertEquals(4, viewModel.mcState.value.masterPoint)
        assertTrue(viewModel.mcState.value.active)
        assertTrue(viewModel.mcState.value.hint != null)
    }

    @Test
    fun `ime replace of master region containing a fake falls back`() = runTest {
        val viewModel = loaded("aaaa\nbbbb\n")
        viewModel.setMark(0)
        viewModel.movePointTo(0, 6, "hardware", "test-setup")
        // edit-lines: колонка 1, строки 0..1 → fake 1 ВНУТРИ региона [0,6).
        assertTrue(viewModel.mcEditLines(6))
        assertEquals(listOf(1), viewModel.mcState.value.cursors.map { it.point })
        assertTrue(viewModel.mcImeEdit(McImeEdit.Replace(0, 6, "X")))
        // Правка только master: регион заменён, байты вне правки сохранены.
        assertEquals("Xbbb\n", viewModel.text())
        assertTrue(viewModel.mcState.value.hint != null)
        assertTrue(viewModel.mcState.value.active)
    }

    @Test
    fun `ime delete backward at master fans out`() = runTest {
        val viewModel = loaded("aa\nbb\n")
        viewModel.enterEditLines(3)
        assertTrue(viewModel.mcImeEdit(McImeEdit.DeleteBackward(3, 1)))
        // Master на колонке 0 строки 1: DEL удаляет разделитель (склейка);
        // fake 0 на начале буфера — clamp, удаления нет.
        assertEquals("aabb\n", viewModel.text())
    }

    @Test
    fun `ime replace of the master region fans out to marked fakes`() = runTest {
        val viewModel = loaded("foo x\nfoo y\n")
        viewModel.setMark(0)
        viewModel.movePointTo(0, 3, "hardware", "test-setup")
        assertTrue(viewModel.mcMarkAll(3)) // fake (9,6) с mark
        assertTrue(viewModel.mcImeEdit(McImeEdit.Replace(0, 3, "bar")))
        assertEquals("bar x\nbar y\n", viewModel.text())
    }

    // --- lifecycle (FR-6) -------------------------------------------------------

    @Test
    fun `save survives mc mode, release and narrowing exit it`() = runTest {
        val viewModel = loaded("* Head\naa\nbb\n")
        viewModel.enterEditLines(7)
        // save — run-once, режим жив.
        viewModel.save()
        advanceUntilIdle()
        assertTrue(viewModel.mcState.value.active)
        // Смена narrowing — выход.
        assertTrue(viewModel.mxNarrowToSubtree(0))
        assertFalse(viewModel.mcState.value.active)
        // widen — тоже выход (повторный вход).
        viewModel.enterEditLines(7)
        viewModel.showWholeFile()
        assertFalse(viewModel.mcState.value.active)
        // Выгрузка буфера — выход.
        viewModel.enterEditLines(7)
        viewModel.releaseBuffer()
        assertFalse(viewModel.mcState.value.active)
    }

    // --- фикс-круг ревью M85 (M-2/M-3/M-6/m-1/m-7) -------------------------
    // Конвенция выборки поля (S-060): cursor-сторона — selection.start,
    // anchor — selection.end; forward-тач-выделение слова [0,3) приходит как
    // (3,0), backward — как (0,3).

    @Test
    fun `mark-next with touch selection finds the NEXT occurrence (M-2 review M85)`() = runTest {
        val viewModel = loaded("foo foo\n")
        viewModel.onSelectionChanged(3, 0) // тач: cursor 3, anchor 0
        assertTrue(viewModel.mcMarkNext(3, "foo"))
        // Не дубликат текущего региона: следующее вхождение [4,7), forward.
        assertEquals(listOf(7), viewModel.mcState.value.cursors.map { it.point })
        assertEquals(listOf(4), viewModel.mcState.value.cursors.map { it.mark })
    }

    @Test
    fun `mark-next with backward touch selection keeps orientation (M-2, m-7)`() = runTest {
        val viewModel = loaded("foo foo\n")
        viewModel.onSelectionChanged(0, 3) // тач backward: cursor 0, anchor 3
        assertTrue(viewModel.mcMarkNext(0, "foo"))
        assertEquals(listOf(4), viewModel.mcState.value.cursors.map { it.point })
        assertEquals(listOf(7), viewModel.mcState.value.cursors.map { it.mark })
    }

    @Test
    fun `backward touch selection keeps cursor-side master point (m-7 review M85)`() = runTest {
        val viewModel = loaded("aa\nbb\n")
        viewModel.enterEditLines(3)
        viewModel.onSelectionChanged(5, 2) // реверсивное выделение, cursor 5
        assertEquals(5, viewModel.mcState.value.masterPoint)
        // IME-вставка у cursor-стороны — fan-out, не фолбэк.
        assertTrue(viewModel.mcImeEdit(McImeEdit.Insert(5, "x")))
        // Transient-mark: регион master [2,5) заменён, fake 0 получил вставку.
        assertEquals("xaax\n", viewModel.text())
        assertNull(viewModel.mcState.value.hint)
    }

    @Test
    fun `insert at fake region start falls back to master only (M-3 review M85)`() = runTest {
        val viewModel = loaded("bc bc\n")
        viewModel.setMark(0)
        viewModel.movePointTo(0, 2, "hardware", "test-setup")
        assertTrue(viewModel.mcMarkNext(2, "bc")) // fake region [3,5)
        viewModel.onSelectionChanged(3, 3) // тап в mark fake-курсора
        assertTrue(viewModel.mcInsert("Z"))
        // Фолбэк только master: fake не правится и не теряется.
        assertEquals("bc Zbc\n", viewModel.text())
        assertEquals(1, viewModel.mcState.value.cursors.size)
        assertTrue(viewModel.mcState.value.hint != null)
    }

    @Test
    fun `narrowing grows after insert at point-max (M-6 review M85)`() = runTest {
        val viewModel = loaded("* H\na\nb\n")
        assertTrue(viewModel.mxNarrowToSubtree(0))
        viewModel.setMark(4)
        viewModel.movePointTo(4, 6, "hardware", "test-setup")
        assertTrue(viewModel.mcEditLines(6))
        viewModel.movePoint(EmacsMotion.Command.END_OF_BUFFER, 6, 40, "hardware")
        assertTrue(viewModel.mcInsert("x"))
        val buffer = (viewModel.state.value as EditorState.Loaded).buffer
        assertEquals(4, buffer.lineCount)
        assertEquals(4, viewModel.narrowingState.value.window!!.endExclusive)
    }

    @Test
    fun `DEL at point-max in mc deletes the final newline (m-1 review M85)`() = runTest {
        val viewModel = loaded("a\nb\n")
        viewModel.enterEditLines(2)
        viewModel.movePoint(EmacsMotion.Command.END_OF_BUFFER, 2, 40, "hardware")
        assertTrue(viewModel.mcDeleteBackward())
        assertEquals("a\nb", viewModel.text())
    }

    @Test
    fun `no-op fan-out does not record undo snapshot (m-1 review M85)`() = runTest {
        val viewModel = loaded("a\nb\n")
        viewModel.enterEditLines(2)
        viewModel.movePoint(EmacsMotion.Command.BEGINNING_OF_BUFFER, 2, 40, "hardware")
        // Все курсоры в 0: DEL — тождество, снапшота нет.
        assertTrue(viewModel.mcDeleteBackward())
        assertEquals("a\nb\n", viewModel.text())
        assertFalse(viewModel.historyState.value.canUndo)
    }
}