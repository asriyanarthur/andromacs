package com.example.andromacs.core.editor

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * JVM tests for [EditorWindow] / [EditorBuffer.windowText] /
 * [EditorBuffer.replaceWindow] (S-017 FR-4/FR-5, AC-4, TC-3, T-102).
 *
 * Byte assertions compare the full serialized document, so BOM, line endings
 * outside the window and the final newline are verified on real fixtures.
 */
class EditorWindowTest {

    private val bomBytes = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())

    // --- helpers -----------------------------------------------------------

    private fun load(name: String): Pair<EditorBuffer, ByteArray> {
        val bytes = Files.readAllBytes(FixturePaths.org(name))
        return EditorBuffer.fromBytes(bytes) to bytes
    }

    /** Character offsets of line starts, derived from the BOM-free document text. */
    private fun lineStarts(text: String): IntArray {
        val starts = ArrayList<Int>()
        starts += 0
        for (index in text.indices) {
            if (text[index] == '\n') starts += index + 1
        }
        return starts.toIntArray()
    }

    private fun windowOffsets(buffer: EditorBuffer, window: EditorWindow): Pair<Int, Int> {
        val text = buffer.text()
        val starts = lineStarts(text)
        val start = if (window.startLine >= buffer.lineCount) {
            text.length
        } else {
            starts[window.startLine]
        }
        val end = if (window.endExclusive >= buffer.lineCount) {
            text.length
        } else {
            starts[window.endExclusive]
        }
        return start to end
    }

    private fun assertBytesOutsideWindowUnchanged(
        buffer: EditorBuffer,
        window: EditorWindow,
        edited: EditorBuffer,
        label: String,
    ) {
        val (start, end) = windowOffsets(buffer, window)
        val prefix = buffer.text().substring(0, start).toByteArray(Charsets.UTF_8)
        val suffix = buffer.text().substring(end).toByteArray(Charsets.UTF_8)
        val bomLength = if (buffer.hadBom) bomBytes.size else 0

        val newBytes = edited.toBytes()
        assertContentEquals(
            prefix,
            newBytes.copyOfRange(bomLength, bomLength + prefix.size),
            "$label: prefix bytes changed",
        )
        assertContentEquals(
            suffix,
            newBytes.copyOfRange(newBytes.size - suffix.size, newBytes.size),
            "$label: suffix bytes changed",
        )
    }

    // --- windowText --------------------------------------------------------

    @Test
    fun `windowText is LF-normalized like editableText`() {
        val (buffer, _) = load("crlf.org")
        val window = EditorWindow(2, 4)

        val windowText = buffer.windowText(window)
        assertFalse(windowText.contains('\r'))
        assertEquals(buffer.lines.subList(2, 4).joinToString("\n") + "\n", windowText)
    }

    @Test
    fun `windowText does not include a missing final newline`() {
        val (buffer, _) = load("no-final-newline.org")
        assertFalse(buffer.endsWithNewline)

        val wholeText = buffer.windowText(EditorWindow(0, buffer.lineCount))
        assertEquals(buffer.editableText(), wholeText)
        assertFalse(wholeText.endsWith("\n"))
    }

    @Test
    fun `empty window text is empty`() {
        val (buffer, _) = load("simple.org")
        assertTrue(buffer.windowText(EditorWindow(0, 0)).isEmpty())
        assertTrue(buffer.windowText(EditorWindow(buffer.lineCount, buffer.lineCount)).isEmpty())
    }

    @Test
    fun `windowText of the whole document equals editableText`() {
        for (name in listOf("crlf.org", "unicode.org", "no-final-newline.org", "large.org")) {
            val (buffer, _) = load(name)
            assertEquals(
                buffer.editableText(),
                buffer.windowText(EditorWindow(0, buffer.lineCount)),
                name,
            )
        }
    }

    // --- fixture byte preservation (AC-4) ---------------------------------

    @Test
    fun `replaceWindow keeps every byte outside the range on crlf fixture`() {
        val (buffer, _) = load("crlf.org")
        val window = EditorWindow(2, 4)
        val before = buffer.lines.subList(2, 4)

        val edited = buffer.replaceWindow(window, "edited\nline")

        assertEquals(before.size, 2)
        assertEquals("edited", edited[2])
        assertEquals("line", edited[3])
        assertEquals(LineEnding.CRLF, edited.lineEndingStyle)
        assertTrue(edited.text().contains("edited\r\nline\r\n"))
        assertBytesOutsideWindowUnchanged(buffer, window, edited, "crlf.org")
        assertEquals(buffer.lineCount, edited.lineCount)
    }

    @Test
    fun `replaceWindow on unicode fixture keeps outside bytes`() {
        val (buffer, _) = load("unicode.org")
        val window = EditorWindow(1, 3)
        val replacement = "Привет, мир\nмир привет"

        val edited = buffer.replaceWindow(window, replacement)

        assertEquals("Привет, мир", edited[1])
        assertEquals("мир привет", edited[2])
        assertBytesOutsideWindowUnchanged(buffer, window, edited, "unicode.org")
        assertEquals(buffer.hadBom, edited.hadBom)
    }

    @Test
    fun `replaceWindow on large fixture keeps outside bytes`() {
        val (buffer, _) = load("large.org")
        assertEquals(3_403, buffer.lineCount)
        val window = EditorWindow(1_000, 1_005)

        val edited = buffer.replaceWindow(window, "one\ntwo\nthree")

        assertEquals("one", edited[1_000])
        assertEquals("three", edited[1_002])
        assertEquals(buffer.lineCount - 2, edited.lineCount)
        assertBytesOutsideWindowUnchanged(buffer, window, edited, "large.org")
    }

    @Test
    fun `replaceWindow on no-final-newline fixture keeps the missing final newline`() {
        val (buffer, _) = load("no-final-newline.org")
        assertFalse(buffer.endsWithNewline)
        val window = EditorWindow(0, 1)

        val edited = buffer.replaceWindow(window, "first line")

        assertFalse(edited.endsWithNewline)
        assertBytesOutsideWindowUnchanged(buffer, window, edited, "no-final-newline.org")
    }

    @Test
    fun `replaceWindow keeps BOM when present`() {
        val original = bomBytes + "a\r\nb\r\nc\r\n".toByteArray(Charsets.UTF_8)
        val buffer = EditorBuffer.fromBytes(original)
        assertTrue(buffer.hadBom)

        val edited = buffer.replaceWindow(EditorWindow(1, 2), "B")

        assertTrue(edited.hadBom)
        assertContentEquals(
            bomBytes + "a\r\nB\r\nc\r\n".toByteArray(Charsets.UTF_8),
            edited.toBytes(),
        )
    }

    // --- boundary semantics ------------------------------------------------

    @Test
    fun `range reaching the end of the document follows the text final newline`() {
        val (buffer, _) = load("no-final-newline.org")
        val window = EditorWindow(buffer.lineCount - 1, buffer.lineCount)

        val withoutNewline = buffer.replaceWindow(window, "last line")
        assertFalse(withoutNewline.endsWithNewline)
        assertTrue(withoutNewline.text().endsWith("last line"))

        val withNewline = buffer.replaceWindow(window, "last line\n")
        assertTrue(withNewline.endsWithNewline)
        assertTrue(withNewline.text().endsWith("last line\n"))
    }

    @Test
    fun `range not reaching the end keeps the document final-newline state`() {
        val (buffer, _) = load("no-final-newline.org")
        val window = EditorWindow(0, 1)

        val edited = buffer.replaceWindow(window, "x\n")

        assertFalse(edited.endsWithNewline)
        assertFalse(edited.text().endsWith("\n"))
    }

    @Test
    fun `mixed endings outside the range are never rewritten`() {
        val original = "a\r\nb\nc\r\n"
        val buffer = EditorBuffer.fromText(original)
        assertEquals(LineEnding.CRLF, buffer.lineEndingStyle)

        val edited = buffer.replaceWindow(EditorWindow(1, 2), "B")

        assertContentEquals("a\r\nB\r\nc\r\n".toByteArray(Charsets.UTF_8), edited.toBytes())
        assertBytesOutsideWindowUnchanged(buffer, EditorWindow(1, 2), edited, "mixed")
    }

    @Test
    fun `empty range inserts text at the boundary`() {
        val buffer = EditorBuffer.fromText("a\nb\nc\n")
        val window = EditorWindow(1, 1)

        val edited = buffer.replaceWindow(window, "X\nY\n")

        assertEquals("a\nX\nY\nb\nc\n", edited.text())
        assertEquals(buffer.lineCount + 2, edited.lineCount)
        assertBytesOutsideWindowUnchanged(buffer, window, edited, "empty window")
    }

    @Test
    fun `empty range at end of a document without final newline appends inline`() {
        val buffer = EditorBuffer.fromText("a\nb")
        val window = EditorWindow(2, 2)

        val edited = buffer.replaceWindow(window, "X")

        assertEquals("a\nbX", edited.text())
        assertFalse(edited.endsWithNewline)
    }

    @Test
    fun `replacing a range with empty text deletes those lines`() {
        val buffer = EditorBuffer.fromText("a\nb\nc\n")

        val edited = buffer.replaceWindow(EditorWindow(1, 2), "")

        assertEquals("a\nc\n", edited.text())
        assertEquals(2, edited.lineCount)
    }

    @Test
    fun `whole document window matches withEditableText`() {
        for (name in listOf("crlf.org", "unicode.org", "no-final-newline.org", "large.org")) {
            val (buffer, _) = load(name)
            val window = EditorWindow(0, buffer.lineCount)
            val newText = "replacement one\nreplacement two\n"

            val viaWindow = buffer.replaceWindow(window, newText)
            val viaWhole = buffer.withEditableText(newText)

            assertContentEquals(viaWhole.toBytes(), viaWindow.toBytes(), name)
            assertTrue(viaWindow.isDirty, name)
        }
    }

    @Test
    fun `unchanged window text returns the same buffer`() {
        val buffer = EditorBuffer.fromText("a\nb\nc\n")
        val window = EditorWindow(1, 2)

        val same = buffer.replaceWindow(window, buffer.windowText(window))

        assertTrue(same === buffer)
        assertFalse(same.isDirty)
    }

    @Test
    fun `window operations validate bounds`() {
        val buffer = EditorBuffer.fromText("a\nb")

        assertFailsWith<IllegalArgumentException> { EditorWindow(-1, 1) }
        assertFailsWith<IllegalArgumentException> { EditorWindow(2, 1) }
        assertFailsWith<IllegalArgumentException> {
            buffer.windowText(EditorWindow(0, 3))
        }
        assertFailsWith<IllegalArgumentException> {
            buffer.replaceWindow(EditorWindow(0, 3), "x")
        }
    }

    @Test
    fun `replaceWindow is immutable and leaves the source buffer untouched`() {
        val (buffer, bytes) = load("crlf.org")

        buffer.replaceWindow(EditorWindow(0, 1), "changed")

        assertContentEquals(bytes, buffer.toBytes())
        assertFalse(buffer.isDirty)
    }

    // --- replaceWindowEdit (T-103 fix) -------------------------------------

    @Test
    fun `replaceWindowEdit shrinks the window when the text has fewer lines`() {
        val buffer = EditorBuffer.fromText("a\nb\nc\nd\n")

        val edit = buffer.replaceWindowEdit(EditorWindow(1, 3), "B")

        assertEquals("a\nB\nd\n", edit.buffer.text())
        assertEquals(EditorWindow(1, 2), edit.window)
        // A non-EOF window keeps the separator before the next (hidden) line.
        assertEquals("B", edit.buffer.windowText(edit.window).removeSuffix("\n"))
        assertBytesOutsideWindowUnchanged(buffer, EditorWindow(1, 3), edit.buffer, "shorter")
    }

    @Test
    fun `replaceWindowEdit grows the window when the text has more lines`() {
        val buffer = EditorBuffer.fromText("a\nb\nc\nd\n")

        val edit = buffer.replaceWindowEdit(EditorWindow(1, 3), "B\nB2\nB3\n")

        assertEquals("a\nB\nB2\nB3\nd\n", edit.buffer.text())
        assertEquals(EditorWindow(1, 4), edit.window)
        assertEquals("B\nB2\nB3\n", edit.buffer.windowText(edit.window))
        assertBytesOutsideWindowUnchanged(buffer, EditorWindow(1, 3), edit.buffer, "longer")
    }

    @Test
    fun `replaceWindowEdit counts a trailing newline as no extra empty line`() {
        val buffer = EditorBuffer.fromText("a\nb\nc\n")

        val edit = buffer.replaceWindowEdit(EditorWindow(1, 2), "B\n")

        assertEquals("a\nB\nc\n", edit.buffer.text())
        assertEquals(EditorWindow(1, 2), edit.window)
        assertEquals("B\n", edit.buffer.windowText(edit.window))
    }

    @Test
    fun `replaceWindowEdit collapses the window for empty text`() {
        val buffer = EditorBuffer.fromText("a\nb\nc\n")

        val edit = buffer.replaceWindowEdit(EditorWindow(1, 2), "")

        assertEquals("a\nc\n", edit.buffer.text())
        assertEquals(EditorWindow(1, 1), edit.window)
        assertTrue(edit.buffer.windowText(edit.window).isEmpty())
    }

    @Test
    fun `replaceWindowEdit reports the whole document as the new window`() {
        val buffer = EditorBuffer.fromText("a\nb\nc\n")

        val edit = buffer.replaceWindowEdit(EditorWindow(0, 3), "x\ny")

        assertEquals("x\ny", edit.buffer.text())
        assertEquals(EditorWindow(0, 2), edit.window)
        assertEquals("x\ny", edit.buffer.windowText(edit.window))
    }

    @Test
    fun `replaceWindowEdit of unchanged text returns the same buffer and window`() {
        val buffer = EditorBuffer.fromText("a\nb\nc\n")
        val window = EditorWindow(1, 2)

        val edit = buffer.replaceWindowEdit(window, buffer.windowText(window))

        assertTrue(edit.buffer === buffer)
        assertEquals(window, edit.window)
    }

    @Test
    fun `replaceWindowEdit on an empty range inserts and covers the inserted lines`() {
        val buffer = EditorBuffer.fromText("a\nb\nc\n")

        val edit = buffer.replaceWindowEdit(EditorWindow(1, 1), "X\nY\n")

        assertEquals("a\nX\nY\nb\nc\n", edit.buffer.text())
        assertEquals(EditorWindow(1, 3), edit.window)
    }

    @Test
    fun `replaceWindowEdit keeps the window within the document at EOF`() {
        val buffer = EditorBuffer.fromText("a\nb")
        assertFalse(buffer.endsWithNewline)

        val edit = buffer.replaceWindowEdit(EditorWindow(2, 2), "X")

        assertEquals("a\nbX", edit.buffer.text())
        assertEquals(EditorWindow(2, 2), edit.window)
    }

    @Test
    fun `replaceWindowEdit matches replaceWindow buffers on fixtures`() {
        for (name in listOf("crlf.org", "unicode.org", "no-final-newline.org", "large.org")) {
            val (buffer, _) = load(name)
            val window = EditorWindow(1, minOf(3, buffer.lineCount))
            val text = "one\ntwo\nthree"
            val viaEdit = buffer.replaceWindowEdit(window, text)
            val viaWindow = buffer.replaceWindow(window, text)
            assertContentEquals(viaWindow.toBytes(), viaEdit.buffer.toBytes(), name)
            assertEquals(
                text,
                viaEdit.buffer.windowText(viaEdit.window).removeSuffix("\n"),
                name,
            )
        }
    }
}
