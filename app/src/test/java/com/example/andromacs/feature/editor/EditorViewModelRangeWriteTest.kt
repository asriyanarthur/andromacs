package com.example.andromacs.feature.editor

import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.editor.EditorWindow
import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.save.SaveOutcome
import com.example.andromacs.core.io.save.SaveSuccess
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.parser.OutlineFocus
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
import org.junit.Assert.assertFalse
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
 * The deliberate differences have tests of their own: the separators of the
 * lines outside the edit are no longer normalized to the document style, a
 * lone CR there is no longer turned into a line break, and an edit covering
 * the final newline keeps the style of that last separator.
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

    private class BufferRepository(private val buffer: EditorBuffer) : EditorDocumentRepository {
        override suspend fun load(relativePath: String): EditorLoadResult =
            EditorLoadResult.Loaded(buffer)
    }

    private class FakeSaveRepository : EditorSaveRepository {
        override suspend fun save(relativePath: String, bytes: ByteArray): SaveOutcome =
            SaveOutcome.Saved(
                SaveSuccess(relativePath, FileFingerprint.of(bytes), revision = 6L, usedFallback = false),
            )
    }

    private fun utf8(text: String): ByteArray = text.toByteArray(StandardCharsets.UTF_8)

    private val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())

    private val filler = (0 until 1_100).joinToString("") { "filler %04d\n".format(it) }

    private fun hasBom(bytes: ByteArray): Boolean =
        bytes.size >= bom.size && bytes[0] == bom[0] && bytes[1] == bom[1] && bytes[2] == bom[2]

    /**
     * A document of one line-ending style — the reference normalizes mixed
     * ones — and the offsets an edit is tried at ([places] for a plain one).
     */
    private class Form(val name: String, val bytes: ByteArray, val packed: Boolean = false, val places: List<Int> = emptyList()) {
        /** The text the editor works on (LF, without the BOM). */
        val text: String = EditorBuffer.fromBytes(bytes).editableText()
    }

    /** A plain document; its places are counted in the editor text (LF, no BOM). */
    private fun plainForm(name: String, text: String, withBom: Boolean = false): Form {
        val bytes = (if (withBom) bom else byteArrayOf()) + utf8(text)
        return Form(name, bytes, places = places(EditorBuffer.fromBytes(bytes).editableText()))
    }

    /**
     * The same document behind 1 100 filler lines: past the packing
     * threshold. The filler takes the style of the document, so that the
     * whole stays of one line-ending style.
     */
    private fun Form.packed(): Form {
        val body = if (hasBom(bytes)) bytes.copyOfRange(bom.size, bytes.size) else bytes
        val head = if (body !== bytes) bom else byteArrayOf()
        val bodyEditorText = EditorBuffer.fromBytes(body).editableText()
        val bodyText = String(body, StandardCharsets.UTF_8)
        val firstBreak = bodyText.indexOf('\n')
        val lines = if (firstBreak > 0 && bodyText[firstBreak - 1] == '\r') filler.replace("\n", "\r\n") else filler
        // The places of the plain document, behind the filler, and a few
        // inside it: its start, its middle, its last break. In the editor
        // text a CRLF filler is as long as the LF one.
        val at = (places(bodyEditorText).map { it + filler.length } +
            listOf(0, 1, filler.length / 2, filler.length - 1, filler.length))
            .distinct()
            .sorted()
        return Form("$name, packed", head + utf8(lines) + body, packed = true, places = at)
    }

    private val documents = listOf(
        plainForm("one line, final newline", "one two\n"),
        plainForm("empty last line", "a\n\n"),
        plainForm("no final newline", "one two"),
        plainForm("empty document", ""),
        plainForm("CRLF", "a\r\nb\r\n"),
        plainForm("CRLF, no final newline", "a\r\nb"),
        plainForm("BOM", "a\nb\n", withBom = true),
        plainForm("BOM, CRLF, no final newline", "a\r\nb", withBom = true),
        plainForm("several lines", "* heading\nbody\n** child\n"),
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

    private fun TestScope.loaded(
        repository: EditorDocumentRepository,
        killRing: KillRing = KillRing(),
        narrowingSession: NarrowingSession = NarrowingSession(),
    ): EditorViewModel {
        val viewModel = EditorViewModel(
            relativePath = "todo.org",
            repository = repository,
            saveRepository = FakeSaveRepository(),
            narrowingSession = narrowingSession,
            killRing = killRing,
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
        )
        viewModel.load()
        advanceUntilIdle()
        return viewModel
    }

    private fun TestScope.loaded(bytes: ByteArray, killRing: KillRing = KillRing()): EditorViewModel =
        loaded(BytesRepository(bytes), killRing)

    private fun TestScope.loaded(
        buffer: EditorBuffer,
        killRing: KillRing = KillRing(),
        narrowingSession: NarrowingSession = NarrowingSession(),
    ): EditorViewModel = loaded(BufferRepository(buffer), killRing, narrowingSession)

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

    /** The store of the document is the one the form asks for, before and after the edit. */
    private fun assertStore(form: Form, viewModel: EditorViewModel) {
        assertEquals(form.name, form.packed, viewModel.buffer().lines.javaClass.simpleName == "PackedLineList")
    }

    @Test
    fun `yank gives the document of the whole-text write`() = runTest {
        for (form in documents.flatMap { listOf(it, it.packed()) }) {
            for (point in form.places) {
                for (inserted in killed) {
                    val label = "${form.name}, C-y at $point of ${shown(inserted)}"
                    val ring = KillRing().apply {
                        push("older")
                        push(inserted)
                    }
                    val viewModel = loaded(form.bytes, ring)
                    val buffer = viewModel.buffer()
                    assertStore(form, viewModel)

                    val region = requireNotNull(viewModel.yank(point)) { label }

                    assertSameDocument(label, wholeTextWrite(buffer, point, point, inserted), viewModel.buffer())
                    assertEquals(label, Region(point, point + lfLength(inserted)), region)
                    assertStore(form, viewModel)
                }
            }
        }
    }

    @Test
    fun `yank over a region gives the document of the whole-text write`() = runTest {
        for (form in documents.flatMap { listOf(it, it.packed()) }) {
            // A packed document has places across its filler: its start, middle
            // and end make the regions; the plain ones keep them all.
            val all = form.places
            val bounds = if (form.packed) listOf(all.first(), all[all.size / 2], all.last()) else all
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
        for (form in documents.flatMap { listOf(it, it.packed()) }) {
            for (point in form.places) {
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
    fun `yank-pop after a yank over a region gives the document of the whole-text write`() = runTest {
        // Review round 2: `M-y` replaces the insertion a `C-y` made over an
        // active region, whatever the region held.
        for (form in documents.flatMap { listOf(it, it.packed()) }) {
            val all = form.places
            val bounds = if (form.packed) listOf(all.first(), all[all.size / 2], all.last()) else all
            for (mark in listOf(bounds.first(), bounds.last(), bounds[bounds.size / 2])) {
                for (point in listOf(bounds.first(), bounds.last(), bounds[bounds.size / 2])) {
                    val label = "${form.name}, region [$mark, $point), then M-y"
                    val ring = KillRing().apply {
                        push("older\n")
                        push("first\n")
                    }
                    val viewModel = loaded(form.bytes, ring)
                    val from = minOf(mark, point)
                    viewModel.setMark(mark)
                    val first = requireNotNull(viewModel.yank(point)) { label }
                    val buffer = viewModel.buffer()

                    val region = requireNotNull(viewModel.yankPop()) { label }

                    assertSameDocument(label, wholeTextWrite(buffer, first.start, first.endExclusive, "older\n"), viewModel.buffer())
                    assertEquals(label, Region(from, from + "older\n".length), region)
                }
            }
        }
    }

    @Test
    fun `a replacement of query-replace gives the document of the whole-text write`() = runTest {
        // A match inside a line, one over a line break, the last line and one
        // that covers the final newline (an empty match is never offered:
        // the engine skips those). None of the patterns occurs in the filler.
        val queries = listOf(
            plainForm("one line, final newline", "one two\n") to ("two" to false),
            plainForm("one line, final newline", "one two\n") to ("one two\n" to false),
            plainForm("no final newline", "one two") to ("two" to false),
            plainForm("CRLF", "a\r\nb\r\n") to ("b" to false),
            plainForm("several lines", "* heading\nbody\n** child\n") to ("g\nb" to false),
            plainForm("several lines", "* heading\nbody\n** child\n") to ("\\*\\*" to true),
        )
        val replacements = listOf("X", "X\n", "X\r\n", "", "a\nb\nc\n")

        for ((plain, query) in queries) {
            val (pattern, regex) = query
            for (form in listOf(plain, plain.packed())) {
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
    }

    @Test
    fun `a palette insertion gives the document of the whole-text write`() = runTest {
        for (form in documents.flatMap { listOf(it, it.packed()) }) {
            for (offset in form.places) {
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

    /** T-386: `["a", ""]` + `[LF, null]` — shows `a⏎`, has no final newline; left behind by the line API. */
    private fun phantom(): EditorBuffer = EditorBuffer.fromText("a").insertLine(1, "")

    @Test
    fun `a document with an empty unterminated last line answers like the text it shows`() = runTest {
        // Review round 2 (N-2): the decision about the final newline follows
        // what the document shows; before, this form kept the final newline
        // where the terminated form drops it.
        for (inserted in killed) {
            val label = "empty unterminated last line, C-y at point-max of ${shown(inserted)}"
            val viewModel = loaded(phantom(), KillRing().apply { push(inserted) })
            val buffer = viewModel.buffer()
            assertEquals("a\n", buffer.editableText())
            assertFalse(buffer.endsWithNewline)

            requireNotNull(viewModel.yank(2)) { label }

            assertSameDocument(label, wholeTextWrite(buffer, 2, 2, inserted), viewModel.buffer())
            // …and gives the bytes the terminated form gives.
            val terminated = loaded(utf8("a\n"), KillRing().apply { push(inserted) })
            requireNotNull(terminated.yank(2)) { label }
            assertArrayEquals(label, terminated.buffer().toBytes(), viewModel.buffer().toBytes())
        }

        val label = "empty unterminated last line"
        val palette = loaded(phantom())
        assertTrue(palette.mxInsertText(2, "<2026-12-14 Mon>"))
        assertSameDocument("$label, insertion at point-max", wholeTextWrite(phantom(), 2, 2, "<2026-12-14 Mon>"), palette.buffer())

        val region = loaded(phantom(), KillRing().apply { push("older") })
        region.setMark(1)
        val replaced = requireNotNull(region.yank(2)) { "$label, region to point-max" }
        assertEquals(Region(1, 6), replaced)
        assertSameDocument("$label, region to point-max", wholeTextWrite(phantom(), 1, 2, "older"), region.buffer())
    }

    @Test
    fun `inside a narrowing the range write is clipped like the whole-text write`() = runTest {
        // T-373: in the partial mode the inputs are clamped to [B, E]; the
        // clamped range is what the reference replaces.
        val session = NarrowingSession().apply {
            setFocus("todo.org", OutlineFocus(title = "B", level = 2, startLine = 1), 1..2)
        }
        val document = utf8("* A\n* B\nbody\n* C\n")
        val viewModel = loaded(BytesRepository(document), KillRing(), session)
        assertEquals(EditorWindow(1, 3), viewModel.narrowingState.value.window)
        // A single-line yank on the end of the narrowing: the partial mode, E = 17.
        requireNotNull(viewModel.yank(13, interprogramPaste = "rowA"))
        assertEquals(17, viewModel.narrowingState.value.endOffset)

        // An insertion beyond E lands on E.
        var buffer = viewModel.buffer()
        var region = requireNotNull(viewModel.yank(19, interprogramPaste = "rowB"))
        assertSameDocument("insertion beyond E", wholeTextWrite(buffer, 17, 17, "rowB"), viewModel.buffer())
        assertEquals(Region(17, 21), region)

        // The insertion on E grew the accessible area with it (T-335): E = 21.
        assertEquals(21, viewModel.narrowingState.value.endOffset)

        // A region that runs past E is cut at E.
        buffer = viewModel.buffer()
        viewModel.setMark(10)
        region = requireNotNull(viewModel.yank(30, interprogramPaste = "rowC"))
        assertSameDocument("region past E", wholeTextWrite(buffer, 10, 21, "rowC"), viewModel.buffer())
        assertEquals(Region(10, 14), region)
    }

    @Test
    fun `a command leaves the endings of the other lines alone`() = runTest {
        // The difference from the whole-text write, kept on purpose (ADR-0025
        // §3, like a typed edit): a document with mixed line endings used to
        // be turned into the style of its first line by a yank anywhere in it
        // — the reference below still does so; a range edit touches the lines
        // it edits and no other.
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

    @Test
    fun `a command leaves a lone CR and the style of the last separator alone`() = runTest {
        // Two more forms of the same difference (review round 2). (1) A lone
        // CR inside a line outside the edit: the whole-text write took it for
        // a line break and split the line; the range edit leaves it.
        val withCr = utf8("x\ry\nlast\n")
        val yank = loaded(withCr, KillRing().apply { push("X") })
        requireNotNull(yank.yank(0))
        assertArrayEquals("yank", utf8("Xx\ry\nlast\n"), yank.buffer().toBytes())
        assertArrayEquals(
            "what the whole-text write makes of the same document",
            utf8("Xx\ny\nlast\n"),
            EditorBuffer.fromBytes(withCr).withEditableText("Xx\ry\nlast\n").toBytes(),
        )

        // (2) An edit that covers the final newline of a text ending with one
        // keeps the style of that last separator; the whole-text write gave
        // it the style of the document (CRLF here, the first line's).
        val mixed = utf8("a\r\nb\n")
        val replace = loaded(mixed)
        assertEquals(ReplaceStartResult.Started, replace.startQueryReplace("b\n", "B\n", false, 0))
        replace.confirmReplace()
        assertArrayEquals("query-replace", utf8("a\r\nB\n"), replace.buffer().toBytes())
        assertArrayEquals(
            "what the whole-text write makes of the same document",
            utf8("a\r\nB\r\n"),
            EditorBuffer.fromBytes(mixed).withEditableText("a\nB\n").toBytes(),
        )
    }
}
