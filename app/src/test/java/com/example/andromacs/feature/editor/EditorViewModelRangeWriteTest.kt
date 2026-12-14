package com.example.andromacs.feature.editor

import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.save.SaveOutcome
import com.example.andromacs.core.io.save.SaveSuccess
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.ui.edit.KillRing
import com.example.andromacs.ui.edit.Region
import java.nio.charset.StandardCharsets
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
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * T-393, review M-1: yank, yank-pop, query-replace and the palette insertion
 * write ONE range edit of the buffer instead of rebuilding the document from
 * its whole text. The whole-text write ([EditorBuffer.withEditableText]) is the
 * reference: for every form of the document, of the inserted text and of the
 * place of the edit, the command gives the bytes it gave before.
 *
 * The one deliberate difference has a test of its own: the separators of the
 * lines outside the edit are no longer normalized to the document style.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class EditorViewModelRangeWriteTest {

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

    private class BytesRepository(private val bytes: ByteArray) : EditorDocumentRepository {
        override suspend fun load(relativePath: String): EditorLoadResult =
            EditorLoadResult.Loaded(EditorBuffer.fromBytes(bytes))
    }

    private class FakeSaveRepository : EditorSaveRepository {
        override suspend fun save(relativePath: String, bytes: ByteArray): SaveOutcome =
            SaveOutcome.Saved(
                SaveSuccess(relativePath, FileFingerprint.of(bytes), revision = 6L, usedFallback = false),
            )
    }

    private fun utf8(text: String): ByteArray = text.toByteArray(StandardCharsets.UTF_8)

    private val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())

    /** A document of one line-ending style — the reference normalizes mixed ones. */
    private class Form(val name: String, val bytes: ByteArray) {
        /** The text the editor works on (LF, without the BOM). */
        val text: String = EditorBuffer.fromBytes(bytes).editableText()
    }

    private val documents = listOf(
        Form("one line, final newline", utf8("one two\n")),
        Form("empty last line", utf8("a\n\n")),
        Form("no final newline", utf8("one two")),
        Form("empty document", byteArrayOf()),
        Form("CRLF", utf8("a\r\nb\r\n")),
        Form("CRLF, no final newline", utf8("a\r\nb")),
        Form("BOM", bom + utf8("a\nb\n")),
        Form("BOM, CRLF, no final newline", bom + utf8("a\r\nb")),
        Form("several lines", utf8("* heading\nbody\n** child\n")),
    )

    /** What a kill leaves in the ring: inline, whole lines, CRLF from another app. */
    private val killed = listOf("y", "y\n", "y\r\n", "p\nq", "p\nq\n", "\n", "row\r\nrow2\r\n", "ü\n")

    /**
     * The offsets an edit can sit at: both ends, one char from either, the
     * middle, every line boundary (after a break and right before one).
     */
    private fun places(text: String): List<Int> = (0..text.length).filter {
        it <= 1 || it >= text.length - 1 || it == text.length / 2 ||
            (it > 0 && text[it - 1] == '\n') || (it < text.length && text[it] == '\n')
    }

    private fun TestScope.loaded(bytes: ByteArray, killRing: KillRing = KillRing()): EditorViewModel {
        val viewModel = EditorViewModel(
            relativePath = "todo.org",
            repository = BytesRepository(bytes),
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

    private fun lfLength(text: String): Int = text.replace("\r\n", "\n").replace('\r', '\n').length

    private fun shown(text: String): String = text.replace("\r", "␍").replace("\n", "⏎")

    /** The reference: [from, to) of the whole text replaced by [replacement]. */
    private fun wholeTextWrite(buffer: EditorBuffer, from: Int, to: Int, replacement: String): EditorBuffer =
        buffer.editableText().let { buffer.withEditableText(it.substring(0, from) + replacement + it.substring(to)) }

    private fun assertSameDocument(label: String, expected: EditorBuffer, actual: EditorBuffer) {
        assertArrayEquals(label, expected.toBytes(), actual.toBytes())
        assertEquals(label, expected.editableText(), actual.editableText())
    }

    @Test
    fun `yank gives the document of the whole-text write`() = runTest {
        for (form in documents) {
            for (point in places(form.text)) {
                for (inserted in killed) {
                    val label = "${form.name}, C-y at $point of ${shown(inserted)}"
                    val ring = KillRing().apply {
                        push("older")
                        push(inserted)
                    }
                    val viewModel = loaded(form.bytes, ring)
                    val buffer = viewModel.buffer()

                    val region = requireNotNull(viewModel.yank(point)) { label }

                    assertSameDocument(label, wholeTextWrite(buffer, point, point, inserted), viewModel.buffer())
                    assertEquals(label, Region(point, point + lfLength(inserted)), region)
                }
            }
        }
    }

    @Test
    fun `yank over a region gives the document of the whole-text write`() = runTest {
        for (form in documents) {
            val bounds = places(form.text)
            for (mark in bounds) {
                for (point in bounds) {
                    for (inserted in listOf("y", "p\nq\n")) {
                        val label = "${form.name}, region [$mark, $point) by ${shown(inserted)}"
                        val viewModel = loaded(form.bytes, KillRing().apply { push(inserted) })
                        val buffer = viewModel.buffer()
                        val from = minOf(mark, point)
                        val to = maxOf(mark, point)

                        viewModel.setMark(mark)
                        val region = requireNotNull(viewModel.yank(point)) { label }

                        assertSameDocument(label, wholeTextWrite(buffer, from, to, inserted), viewModel.buffer())
                        assertEquals(label, Region(from, from + lfLength(inserted)), region)
                    }
                }
            }
        }
    }

    @Test
    fun `yank-pop gives the document of the whole-text write`() = runTest {
        for (form in documents) {
            for (point in places(form.text)) {
                for (older in killed) {
                    val label = "${form.name}, M-y at $point by ${shown(older)}"
                    val ring = KillRing().apply {
                        push(older)
                        push("first\n")
                    }
                    val viewModel = loaded(form.bytes, ring)
                    val first = requireNotNull(viewModel.yank(point)) { label }
                    // `M-y` replaces the insertion in the document it made.
                    val buffer = viewModel.buffer()

                    val region = requireNotNull(viewModel.yankPop()) { label }

                    assertSameDocument(label, wholeTextWrite(buffer, first.start, first.endExclusive, older), viewModel.buffer())
                    assertEquals(label, Region(first.start, first.start + lfLength(older)), region)
                }
            }
        }
    }

    @Test
    fun `a replacement of query-replace gives the document of the whole-text write`() = runTest {
        // A match inside a line, one over a line break, the last line and one
        // that covers the final newline (an empty match is never offered:
        // the engine skips those).
        val queries = listOf(
            "one two\n" to ("two" to false),
            "one two\n" to ("one two\n" to false),
            "one two" to ("two" to false),
            "a\r\nb\r\n" to ("b" to false),
            "* heading\nbody\n** child\n" to ("g\nb" to false),
            "* heading\nbody\n** child\n" to ("\\*\\*" to true),
        )
        val replacements = listOf("X", "X\n", "X\r\n", "", "a\nb\nc\n")

        for ((document, query) in queries) {
            val form = Form(shown(document), utf8(document))
            val (pattern, regex) = query
            for (replacement in replacements) {
                val label = "${form.name}, /$pattern/ by ${shown(replacement)}"
                val viewModel = loaded(form.bytes)
                val buffer = viewModel.buffer()
                assertEquals(label, ReplaceStartResult.Started, viewModel.startQueryReplace(pattern, replacement, regex, 0))
                val match = requireNotNull(viewModel.replaceState.value) { label }.match

                viewModel.confirmReplace()

                assertSameDocument(
                    label,
                    wholeTextWrite(buffer, match.absoluteStart, match.absoluteEnd, replacement),
                    viewModel.buffer(),
                )
            }
        }
    }

    @Test
    fun `a palette insertion gives the document of the whole-text write`() = runTest {
        for (form in documents) {
            for (offset in places(form.text)) {
                for (inserted in killed.filter { it.isNotEmpty() }) {
                    val label = "${form.name}, insertion at $offset of ${shown(inserted)}"
                    val viewModel = loaded(form.bytes)
                    val buffer = viewModel.buffer()

                    assertTrue(label, viewModel.mxInsertText(offset, inserted))

                    assertSameDocument(label, wholeTextWrite(buffer, offset, offset, inserted), viewModel.buffer())
                    val caret = requireNotNull(viewModel.selectionRequest.value) { label }
                    assertEquals(label, offset + lfLength(inserted), caret.start)
                }
            }
        }
    }

    @Test
    fun `a command leaves the endings of the other lines alone`() = runTest {
        // The one difference from the whole-text write, kept on purpose: a
        // document with mixed line endings used to be turned into the style of
        // its first line by a yank anywhere in it — the reference below still
        // does; a range edit touches the lines it edits and no other.
        val mixed = utf8("a\r\nb\nc\r\nd\n")

        val yank = loaded(mixed, KillRing().apply { push("X") })
        requireNotNull(yank.yank(1))
        assertArrayEquals("yank", utf8("aX\r\nb\nc\r\nd\n"), yank.buffer().toBytes())
        assertArrayEquals(
            "what the whole-text write makes of the same document",
            utf8("aX\r\nb\r\nc\r\nd\r\n"),
            EditorBuffer.fromBytes(mixed).withEditableText("aX\nb\nc\nd\n").toBytes(),
        )

        val insert = loaded(mixed)
        assertTrue(insert.mxInsertText(1, "X"))
        assertArrayEquals("insertion", utf8("aX\r\nb\nc\r\nd\n"), insert.buffer().toBytes())

        val replace = loaded(mixed)
        assertEquals(ReplaceStartResult.Started, replace.startQueryReplace("b", "X", false, 0))
        replace.confirmReplace()
        assertArrayEquals("query-replace", utf8("a\r\nX\nc\r\nd\n"), replace.buffer().toBytes())
    }
}
