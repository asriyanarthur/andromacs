package com.example.andromacs.feature.editor

import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.save.SaveOutcome
import com.example.andromacs.core.io.save.SaveSuccess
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * AC-3 на JVM (S-064 FR-2/FR-6, T-364): fan-out по большому буферу оконного
 * размера — маркировка всех вхождений, правка, save (run-once), C-j после
 * save; байты вне правок сохраняются точно (мутационный контроль remap).
 * Дополняет instrumented EditorMultiCursorWindowedTest быстрым контуром.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class EditorViewModelMcLargeBufferTest {

    private val mainDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(mainDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private class FakeEditorRepository(private val text: String) : EditorDocumentRepository {
        override suspend fun load(relativePath: String): EditorLoadResult =
            EditorLoadResult.Loaded(EditorBuffer.fromText(text))

        override suspend fun revision(relativePath: String): Long? = 5L
    }

    private class FakeSaveRepository : EditorSaveRepository {
        var lastBytes: ByteArray? = null
        override suspend fun save(relativePath: String, bytes: ByteArray): SaveOutcome {
            lastBytes = bytes
            return SaveOutcome.Saved(
                SaveSuccess(relativePath, FileFingerprint.of(bytes), revision = 6L, usedFallback = false),
            )
        }
    }

    private fun TestScope.loaded(text: String, save: FakeSaveRepository): EditorViewModel {
        val viewModel = EditorViewModel(
            relativePath = "todo.org",
            repository = FakeEditorRepository(text),
            saveRepository = save,
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
        )
        viewModel.load()
        advanceUntilIdle()
        return viewModel
    }

    @Test
    fun `markAll insert save newline keeps bytes outside edits exact`() = runTest {
        // 900 строк × 177 байт — оконный размер (>150 KiB).
        val text = (0 until 900).joinToString("") { "line %04d token %s\n".format(it, "x".repeat(160)) }
        val save = FakeSaveRepository()
        val viewModel = loaded(text, save)
        viewModel.setMark(10)
        viewModel.movePointTo(10, 15, "hardware", "test-setup")
        assertTrue(viewModel.mcMarkAll(15))
        assertEquals(900, viewModel.mcState.value.count)
        assertTrue(viewModel.mcInsert("Z"))
        val expected = (0 until 900).joinToString("") { "line %04d Z %s\n".format(it, "x".repeat(160)) }
        assertEquals(expected, (viewModel.state.value as EditorState.Loaded).buffer.editableText())
        viewModel.save()
        advanceUntilIdle()
        assertEquals(expected, String(save.lastBytes!!, Charsets.UTF_8))
        // C-j после save: point после "Z" (перед пробелом) — x-хвост уходит
        // на новую строку вместе с пробелом; режим переживает save.
        assertTrue(viewModel.mcState.value.active)
        assertTrue(viewModel.mcNewline())
        val expected2 = (0 until 900).joinToString("") { "line %04d Z\n %s\n".format(it, "x".repeat(160)) }
        assertEquals(expected2, (viewModel.state.value as EditorState.Loaded).buffer.editableText())
        save.lastBytes = null
        viewModel.save()
        advanceUntilIdle()
        assertEquals(expected2, String(save.lastBytes!!, Charsets.UTF_8))
    }
}