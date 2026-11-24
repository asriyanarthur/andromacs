package com.example.andromacs.feature.editor

import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.editor.ReplaceEngine
import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.save.SaveOutcome
import com.example.andromacs.core.io.save.SaveSuccess
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.parser.OutlineFocus
import com.example.andromacs.feature.outline.NarrowingSession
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
 * JVM tests of the editor query-replace session (S-044 FR-R1, T-256):
 * y/n/!/q traversal from the cursor with wrap-around, one undo step per
 * replacement, pre-start error values, narrowing bounds, dirty text source,
 * S-029 window shift to the match.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class EditorViewModelReplaceTest {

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
        narrowingSession: NarrowingSession = NarrowingSession(),
    ): EditorViewModel {
        val viewModel = EditorViewModel(
            relativePath = "todo.org",
            repository = FakeEditorRepository(text),
            saveRepository = FakeSaveRepository(),
            narrowingSession = narrowingSession,
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
        )
        viewModel.load()
        advanceUntilIdle()
        return viewModel
    }

    private fun EditorViewModel.bufferText(): String =
        (state.value as EditorState.Loaded).buffer.text()

    private fun EditorViewModel.start(
        pattern: String,
        replacement: String,
        cursor: Int,
        regex: Boolean = false,
    ): ReplaceStartResult = startQueryReplace(pattern, replacement, regex, cursor)

    @Test
    fun `confirm and skip walk forward from the cursor`() = runTest {
        val viewModel = loaded("a a a\n")
        // Курсор в начале: матчи на 0, 2, 4.
        assertEquals(ReplaceStartResult.Started, viewModel.start("a", "b", cursor = 0))
        assertEquals(0, viewModel.replaceState.value?.match?.absoluteStart)
        assertFalse(viewModel.replaceState.value!!.wrapped)

        viewModel.confirmReplace()
        assertEquals("b a a\n", viewModel.bufferText())
        assertEquals(2, viewModel.replaceState.value?.match?.absoluteStart)
        assertEquals(1, viewModel.replaceState.value?.replacedCount)

        viewModel.skipReplace()
        assertEquals("b a a\n", viewModel.bufferText())
        assertEquals(4, viewModel.replaceState.value?.match?.absoluteStart)
        assertEquals(1, viewModel.replaceState.value?.replacedCount)

        viewModel.confirmReplace()
        assertEquals("b a b\n", viewModel.bufferText())
        // Обход исчерпан: сессия закрыта, отчёт «Заменено: 2».
        assertNull(viewModel.replaceState.value)
        assertEquals(2, viewModel.replaceDone.value?.count)
    }

    @Test
    fun `cursor at the end wraps to the first match with the wrapped mark`() = runTest {
        val viewModel = loaded("a a\n")
        assertEquals(ReplaceStartResult.Started, viewModel.start("a", "b", cursor = 4))
        val session = viewModel.replaceState.value
        requireNotNull(session)
        assertTrue(session.wrapped)
        assertEquals(0, session.match.absoluteStart)

        viewModel.confirmReplace()
        assertEquals("b a\n", viewModel.bufferText())
        assertEquals(2, viewModel.replaceState.value?.match?.absoluteStart)
        viewModel.confirmReplace()
        assertEquals("b b\n", viewModel.bufferText())
        assertNull(viewModel.replaceState.value)
        assertEquals(2, viewModel.replaceDone.value?.count)
    }

    @Test
    fun `forward phase starts at the cursor, wrap covers only earlier matches`() = runTest {
        // Курсор на offset 2 (второй «a»): сначала матч 2, затем wrap к 0.
        val viewModel = loaded("a a\n")
        assertEquals(ReplaceStartResult.Started, viewModel.start("a", "b", cursor = 2))
        assertEquals(2, viewModel.replaceState.value?.match?.absoluteStart)
        assertFalse(viewModel.replaceState.value!!.wrapped)

        viewModel.confirmReplace()
        assertEquals("a b\n", viewModel.bufferText())
        val wrapped = viewModel.replaceState.value
        requireNotNull(wrapped)
        assertTrue(wrapped.wrapped)
        assertEquals(0, wrapped.match.absoluteStart)

        viewModel.confirmReplace()
        assertEquals("b b\n", viewModel.bufferText())
        assertNull(viewModel.replaceState.value)
    }

    @Test
    fun `replacement containing the pattern does not loop (forward and wrap)`() = runTest {
        // «a» → «aa»: обход продолжается ЗА вставленным текстом.
        val forward = loaded("a\n")
        assertEquals(ReplaceStartResult.Started, forward.start("a", "aa", cursor = 0))
        forward.confirmReplace()
        assertEquals("aa\n", forward.bufferText())
        assertNull(forward.replaceState.value)
        assertEquals(1, forward.replaceDone.value?.count)

        val wrap = loaded("a\n")
        assertEquals(ReplaceStartResult.Started, wrap.start("a", "aa", cursor = 1))
        assertTrue(wrap.replaceState.value!!.wrapped)
        wrap.confirmReplace()
        assertEquals("aa\n", wrap.bufferText())
        assertNull(wrap.replaceState.value)
        assertEquals(1, wrap.replaceDone.value?.count)
    }

    @Test
    fun `each replacement is a separate undo step`() = runTest {
        val viewModel = loaded("a a a\n")
        viewModel.start("a", "b", cursor = 0)
        viewModel.confirmReplace()
        viewModel.confirmReplace()
        viewModel.confirmReplace()
        assertEquals("b b b\n", viewModel.bufferText())
        assertTrue(viewModel.isDirty)

        // Undo откатывает ПО ОДНОЙ замене (FR-R1.3).
        assertTrue(viewModel.undo())
        assertEquals("b b a\n", viewModel.bufferText())
        assertTrue(viewModel.undo())
        assertEquals("b a a\n", viewModel.bufferText())
        assertTrue(viewModel.undo())
        assertEquals("a a a\n", viewModel.bufferText())
        assertFalse(viewModel.isDirty)
        assertFalse(viewModel.undo())
        // Redo возвращает шаги по одному.
        assertTrue(viewModel.redo())
        assertEquals("b a a\n", viewModel.bufferText())
    }

    @Test
    fun `replaceAll is a series of undo steps including wrap`() = runTest {
        val viewModel = loaded("a a a\n")
        // Курсор на третьем «a»: «все» заменяет его, затем wrap к 0 и 2.
        viewModel.start("a", "b", cursor = 4)
        viewModel.replaceAll()
        assertEquals("b b b\n", viewModel.bufferText())
        assertNull(viewModel.replaceState.value)
        assertEquals(3, viewModel.replaceDone.value?.count)

        // Порядок замен: offset 4, затем wrap 0 и 2; undo — в обратном.
        assertTrue(viewModel.undo())
        assertEquals("b a b\n", viewModel.bufferText())
        assertTrue(viewModel.undo())
        assertEquals("a a b\n", viewModel.bufferText())
        assertTrue(viewModel.undo())
        assertEquals("a a a\n", viewModel.bufferText())
    }

    @Test
    fun `stop keeps applied replacements and reports the count`() = runTest {
        val viewModel = loaded("a a\n")
        viewModel.start("a", "b", cursor = 0)
        viewModel.confirmReplace()
        viewModel.stopReplace()
        assertEquals("b a\n", viewModel.bufferText())
        assertNull(viewModel.replaceState.value)
        assertEquals(1, viewModel.replaceDone.value?.count)
        // Отчёт одноразовый: экран скрывает баннер.
        viewModel.dismissReplaceDone()
        assertNull(viewModel.replaceDone.value)
    }

    @Test
    fun `regex compile error is reported before start, text untouched`() = runTest {
        val viewModel = loaded("a a\n")
        val result = viewModel.start("[unclosed", "x", cursor = 0, regex = true)
        assertTrue(result is ReplaceStartResult.Invalid)
        assertEquals(
            ReplaceEngine.InvalidReason.BAD_REGEX,
            (result as ReplaceStartResult.Invalid).reason,
        )
        assertNull(viewModel.replaceState.value)
        assertNull(viewModel.replaceDone.value)
        assertEquals("a a\n", viewModel.bufferText())
        assertFalse(viewModel.isDirty)
    }

    @Test
    fun `empty pattern and bad replacement are pre-start error values`() = runTest {
        val viewModel = loaded("ab ab\n")
        val empty = viewModel.start("", "x", cursor = 0)
        assertTrue(empty is ReplaceStartResult.Invalid)
        assertEquals(
            ReplaceEngine.InvalidReason.EMPTY_PATTERN,
            (empty as ReplaceStartResult.Invalid).reason,
        )
        val badReplacement = viewModel.start("(a)b", "$9", cursor = 0, regex = true)
        assertTrue(badReplacement is ReplaceStartResult.Invalid)
        assertEquals(
            ReplaceEngine.InvalidReason.BAD_REPLACEMENT,
            (badReplacement as ReplaceStartResult.Invalid).reason,
        )
        assertEquals("ab ab\n", viewModel.bufferText())
        assertFalse(viewModel.isDirty)
    }

    @Test
    fun `no matches closes without a session or a done report`() = runTest {
        val viewModel = loaded("a a\n")
        assertEquals(ReplaceStartResult.NoMatches, viewModel.start("zzz", "x", cursor = 0))
        assertNull(viewModel.replaceState.value)
        assertNull(viewModel.replaceDone.value)
        assertFalse(viewModel.isDirty)
    }

    @Test
    fun `regex groups expand in the replacement`() = runTest {
        val viewModel = loaded("John Smith\n")
        viewModel.start("(\\w+) (\\w+)", "$2 $1", cursor = 0, regex = true)
        viewModel.confirmReplace()
        assertEquals("Smith John\n", viewModel.bufferText())
    }

    @Test
    fun `literal replacement keeps dollar and backslash literal`() = runTest {
        val viewModel = loaded("cost\n")
        viewModel.start("cost", "$1\\n", cursor = 0)
        viewModel.confirmReplace()
        assertEquals("$1\\n\n", viewModel.bufferText())
    }

    @Test
    fun `empty replacement deletes the match and undo restores it`() = runTest {
        val viewModel = loaded("a-b\n")
        viewModel.start("-", "", cursor = 0)
        viewModel.confirmReplace()
        assertEquals("ab\n", viewModel.bufferText())
        assertTrue(viewModel.undo())
        assertEquals("a-b\n", viewModel.bufferText())
    }

    @Test
    fun `no-op replacement creates no undo step but advances`() = runTest {
        val viewModel = loaded("a a\n")
        viewModel.start("a", "a", cursor = 0)
        viewModel.confirmReplace()
        viewModel.confirmReplace()
        assertEquals("a a\n", viewModel.bufferText())
        assertFalse(viewModel.isDirty)
        assertNull(viewModel.replaceState.value)
        assertEquals(0, viewModel.replaceDone.value?.count)
        assertFalse(viewModel.undo())
    }

    @Test
    fun `dirty buffer text is the replacement source`() = runTest {
        val viewModel = loaded("a a\n")
        viewModel.onTextChanged("a a zzfresh\n")
        assertTrue(viewModel.isDirty)
        viewModel.start("zzfresh", "HIT", cursor = 0)
        viewModel.confirmReplace()
        assertEquals("a a HIT\n", viewModel.bufferText())
    }

    @Test
    fun `refresh re-derives the match after an external edit`() = runTest {
        val viewModel = loaded("a a\n")
        viewModel.start("a", "b", cursor = 0)
        assertEquals(0, viewModel.replaceState.value?.match?.absoluteStart)

        // Правка ДО матча сдвигает offsets; панель переопределяет матч.
        viewModel.onTextChanged("XX a a\n")
        viewModel.refreshReplace()
        assertEquals(3, viewModel.replaceState.value?.match?.absoluteStart)

        viewModel.confirmReplace()
        assertEquals("XX b a\n", viewModel.bufferText())
    }

    @Test
    fun `narrowing bounds the traversal and the wrap`() = runTest {
        // Сужение на «* B» (строки 2..3): «alpha match» вне обхода.
        val session = NarrowingSession()
        session.setFocus(
            "todo.org",
            OutlineFocus(title = "B", level = 1, startLine = 2),
            2..3,
        )
        val viewModel = loaded("* A\nalpha match\n* B\nbeta match\n", session)
        // Курсор 0 клампится в начало сужения (offset 16).
        assertEquals(ReplaceStartResult.Started, viewModel.start("match", "HIT", cursor = 0))
        val match = viewModel.replaceState.value?.match
        requireNotNull(match)
        // «* A\n» (4) + «alpha match\n» (12) + «* B\n» (4) + «beta » (5) = 25.
        assertEquals(25, match.absoluteStart)

        viewModel.confirmReplace()
        assertEquals("* A\nalpha match\n* B\nbeta HIT\n", viewModel.bufferText())
        // Wrap остаётся внутри сужения: раньше курсора матчей нет → конец.
        assertNull(viewModel.replaceState.value)
        assertEquals(1, viewModel.replaceDone.value?.count)
    }

    @Test
    fun `windowed buffer shifts the window to the match`() = runTest {
        // > 150 KiB → окно S-029 в начале файла; матч далеко за окном.
        val text = buildString {
            for (i in 0 until 12_000) append("filler line $i with extra padding text\n")
            append("* marker target\n")
        }
        val viewModel = loaded(text)
        val initialWindow = viewModel.windowState.value.window
        requireNotNull(initialWindow)
        assertTrue(initialWindow.endExclusive <= 1_000)

        viewModel.start("marker", "found", cursor = 0)
        val window = viewModel.windowState.value.window
        requireNotNull(window)
        assertTrue(
            "window $window must contain line 12000",
            12_000 >= window.startLine && 12_000 < window.endExclusive,
        )
        viewModel.confirmReplace()
        assertTrue(viewModel.bufferText().endsWith("* found target\n"))
        // Байты вне матча целы (замена — диапазонная правка).
        assertTrue(viewModel.bufferText().startsWith("filler line 0 with extra padding text\n"))
    }

    @Test
    fun `multiline replacement shifts lines and undo restores`() = runTest {
        val viewModel = loaded("a\nb\n")
        viewModel.start("a", "x\ny", cursor = 0)
        viewModel.confirmReplace()
        assertEquals("x\ny\nb\n", viewModel.bufferText())
        assertTrue(viewModel.undo())
        assertEquals("a\nb\n", viewModel.bufferText())
    }

    @Test
    fun `load resets an active session`() = runTest {
        val viewModel = loaded("a a\n")
        viewModel.start("a", "b", cursor = 0)
        viewModel.load()
        advanceUntilIdle()
        assertNull(viewModel.replaceState.value)
        assertNull(viewModel.replaceDone.value)
    }
}
