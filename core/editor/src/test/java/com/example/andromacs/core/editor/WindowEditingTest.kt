package com.example.andromacs.core.editor

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * JVM tests for the windowed-editor primitives of T-156 (S-029 FR-2,
 * ADR-0020 §3):
 *
 * - [EditorBuffer.windowText] is O(window) and byte-identical to the previous
 *   `text().substring(...)` implementation (AC-1/AC-5);
 * - [EditorBuffer.replaceWindowEditPreservingEndings] keeps the original
 *   separators of unchanged lines inside the window, uses the document style
 *   for changed/new lines, and leaves every byte outside the window untouched
 *   (AC-2/AC-3).
 *
 * The legacy `replaceWindow` is deliberately not touched; its S-017 tests stay
 * green in `EditorWindowTest`.
 */
class WindowEditingTest {

    private val bomBytes = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())

    private val fixtures = listOf(
        "empty.org",
        "no-final-newline.org",
        "crlf.org",
        "simple.org",
        "todo.org",
        "unicode.org",
        "links-and-blocks.org",
        "nested.org",
        "planning.org",
        "properties.org",
        "tables-and-lists.org",
        "large.org",
        "large-400k.org",
    )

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

    /** The pre-T-156 algorithm: `text().substring(...)` + LF normalization. */
    private fun legacyWindowText(buffer: EditorBuffer, window: EditorWindow): String {
        val text = buffer.text()
        val starts = lineStarts(text)
        val start = if (window.startLine >= buffer.lineCount) text.length else starts[window.startLine]
        val end = if (window.endExclusive >= buffer.lineCount) {
            text.length
        } else {
            starts[window.endExclusive]
        }
        return text.substring(start, end).replace("\r\n", "\n").replace('\r', '\n')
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

    /** Representative windows: boundaries, empty ranges and sampled interiors. */
    private fun sampleWindows(buffer: EditorBuffer): List<EditorWindow> {
        val n = buffer.lineCount
        val windows = LinkedHashSet<EditorWindow>()
        windows += EditorWindow(0, 0)
        windows += EditorWindow(n, n)
        windows += EditorWindow(0, n)
        if (n > 0) {
            windows += EditorWindow(0, 1)
            windows += EditorWindow(n - 1, n)
            windows += EditorWindow(n / 2, n / 2)
        }
        val starts = if (n <= 40) {
            (0..n).toList()
        } else {
            listOf(0, 1, 2, n / 4, n / 2, n - 2, n - 1, n)
        }
        for (start in starts) {
            for (length in listOf(1, 2, 3, 5, 8)) {
                val end = minOf(start + length, n)
                if (end >= start) windows += EditorWindow(start, end)
            }
            windows += EditorWindow(start, n)
        }
        return windows.toList()
    }

    // --- AC-1: windowText equivalence --------------------------------------

    @Test
    fun `windowText matches the legacy implementation on every fixture`() {
        for (name in fixtures) {
            val (buffer, _) = load(name)
            for (window in sampleWindows(buffer)) {
                assertEquals(
                    legacyWindowText(buffer, window),
                    buffer.windowText(window),
                    "$name window=$window",
                )
            }
        }
    }

    @Test
    fun `windowText matches the legacy implementation for mixed endings and lone CR`() {
        val samples = listOf(
            "a\r\nb\nc\r\n",
            "a\rb\nc\n",
            "a\r\n\r\nb",
            "\r\n\r\n",
            "\uFEFFbom\r\nline\n",
            "tail\r",
        )
        for (sample in samples) {
            val buffer = EditorBuffer.fromText(sample)
            for (window in sampleWindows(buffer)) {
                assertEquals(
                    legacyWindowText(buffer, window),
                    buffer.windowText(window),
                    "sample=${sample.replace("\r", "<CR>").replace("\n", "<LF>")} window=$window",
                )
            }
        }
    }

    @Test
    fun `windowText validates bounds like the legacy implementation`() {
        val buffer = EditorBuffer.fromText("a\nb")
        assertFailsWith<IllegalArgumentException> { buffer.windowText(EditorWindow(0, 3)) }
    }

    // --- AC-5: no full-document read on window operations ------------------

    @Test
    fun `window reads and window edits never build the whole document`() {
        val (buffer, _) = load("large-400k.org")
        val before = buffer.textBuildCount

        buffer.windowText(EditorWindow(5_000, 5_400))
        buffer.windowText(EditorWindow(0, buffer.lineCount))
        buffer.replaceWindowEditPreservingEndings(EditorWindow(5_000, 5_000), "inserted\n")
        buffer.replaceWindowEditPreservingEndings(EditorWindow(5_000, 5_400), "inserted\nline")
        buffer.replaceWindowEditPreservingEndings(EditorWindow(5_500, 5_300 + 200), "")

        assertEquals(before, buffer.textBuildCount, "window operations serialized the document")
    }

    // --- AC-2: mixed endings inside the window -----------------------------

    @Test
    fun `unchanged leading line keeps its separator, changed line uses the document style`() {
        // Document style is LF; the preserved line `b` ends with CRLF.
        val buffer = EditorBuffer.fromText("a\nb\r\nc\nd\n")
        assertEquals(LineEnding.LF, buffer.lineEndingStyle)
        val window = EditorWindow(1, 3)

        val edit = buffer.replaceWindowEditPreservingEndings(window, "b\nC\n")

        assertContentEquals(
            "a\nb\r\nC\nd\n".toByteArray(Charsets.UTF_8),
            edit.buffer.toBytes(),
        )
        assertBytesOutsideWindowUnchanged(buffer, window, edit.buffer, "mixed leading")
        assertEquals(EditorWindow(1, 3), edit.window)
    }

    @Test
    fun `unchanged trailing line keeps its separator when leading lines change`() {
        // Document style is CRLF; the preserved line `b` ends with LF.
        val buffer = EditorBuffer.fromText("a\r\nb\nc\r\n")
        assertEquals(LineEnding.CRLF, buffer.lineEndingStyle)
        val window = EditorWindow(0, 2)

        val edit = buffer.replaceWindowEditPreservingEndings(window, "X\nb\n")

        assertContentEquals(
            "X\r\nb\nc\r\n".toByteArray(Charsets.UTF_8),
            edit.buffer.toBytes(),
        )
        assertBytesOutsideWindowUnchanged(buffer, window, edit.buffer, "mixed trailing")
    }

    @Test
    fun `deleting leading window lines preserves the surviving line bytes`() {
        val buffer = EditorBuffer.fromText("a\r\nb\nc\r\n")
        val window = EditorWindow(0, 2)

        val edit = buffer.replaceWindowEditPreservingEndings(window, "b\n")

        assertContentEquals(
            "b\nc\r\n".toByteArray(Charsets.UTF_8),
            edit.buffer.toBytes(),
        )
        assertBytesOutsideWindowUnchanged(buffer, window, edit.buffer, "delete leading")
        assertEquals(EditorWindow(0, 1), edit.window)
    }

    // --- AC-3: edge cases ---------------------------------------------------

    @Test
    fun `preserve-endings write equals replaceWindow on uniformly ended documents`() {
        for (name in listOf("crlf.org", "simple.org", "large.org")) {
            val (buffer, _) = load(name)
            val window = EditorWindow(1, minOf(3, buffer.lineCount))
            val text = "one\ntwo\nthree"

            val legacy = buffer.replaceWindow(window, text).toBytes()
            val additive = buffer.replaceWindowEditPreservingEndings(window, text).buffer.toBytes()

            assertContentEquals(legacy, additive, name)
        }
    }

    @Test
    fun `range reaching EOF follows the text final newline`() {
        val (buffer, _) = load("no-final-newline.org")
        val window = EditorWindow(buffer.lineCount - 1, buffer.lineCount)

        val withoutNewline = buffer.replaceWindowEditPreservingEndings(window, "last line").buffer
        assertFalse(withoutNewline.endsWithNewline)
        assertTrue(withoutNewline.text().endsWith("last line"))

        val withNewline = buffer.replaceWindowEditPreservingEndings(window, "last line\n").buffer
        assertTrue(withNewline.endsWithNewline)
        assertTrue(withNewline.text().endsWith("last line\n"))
    }

    @Test
    fun `range not reaching the end keeps the document final-newline state`() {
        val (buffer, _) = load("no-final-newline.org")
        val edited = buffer.replaceWindowEditPreservingEndings(EditorWindow(0, 1), "x\n").buffer
        assertFalse(edited.endsWithNewline)
    }

    @Test
    fun `BOM survives a preserved-endings edit`() {
        val original = bomBytes + "a\r\nb\r\nc\r\n".toByteArray(Charsets.UTF_8)
        val buffer = EditorBuffer.fromBytes(original)
        assertTrue(buffer.hadBom)

        val edited = buffer.replaceWindowEditPreservingEndings(EditorWindow(1, 2), "B").buffer

        assertTrue(edited.hadBom)
        assertContentEquals(
            bomBytes + "a\r\nB\r\nc\r\n".toByteArray(Charsets.UTF_8),
            edited.toBytes(),
        )
    }

    @Test
    fun `deleting window lines keeps outside bytes and the final newline`() {
        val (buffer, _) = load("crlf.org")
        val window = EditorWindow(2, 4)

        val edit = buffer.replaceWindowEditPreservingEndings(window, "")

        assertEquals(buffer.lines[4], edit.buffer.lines[2])
        assertBytesOutsideWindowUnchanged(buffer, window, edit.buffer, "delete window")
        assertEquals(buffer.lineCount - 2, edit.buffer.lineCount)
        assertEquals(EditorWindow(2, 2), edit.window)
    }

    @Test
    fun `empty range inserts at the boundary with document style`() {
        val buffer = EditorBuffer.fromText("a\r\nb\nc\r\n")

        val edit = buffer.replaceWindowEditPreservingEndings(EditorWindow(1, 1), "X\n").buffer

        assertContentEquals(
            "a\r\nX\r\nb\nc\r\n".toByteArray(Charsets.UTF_8),
            edit.toBytes(),
        )
    }

    @Test
    fun `empty range without a trailing newline merges inline with the next line`() {
        val buffer = EditorBuffer.fromText("a\nb\nc\n")

        val edit = buffer.replaceWindowEditPreservingEndings(EditorWindow(1, 1), "X\nY").buffer

        assertEquals("a\nX\nYb\nc\n", edit.text())
    }

    @Test
    fun `empty range at end of a document without final newline appends inline`() {
        val buffer = EditorBuffer.fromText("a\nb")

        val edit = buffer.replaceWindowEditPreservingEndings(EditorWindow(2, 2), "X")

        assertEquals("a\nbX", edit.buffer.text())
        assertFalse(edit.buffer.endsWithNewline)
        assertEquals(EditorWindow(2, 2), edit.window)
    }

    @Test
    fun `empty range at end of a document with final newline adds terminated lines`() {
        val buffer = EditorBuffer.fromText("a\nb\n")

        val edit = buffer.replaceWindowEditPreservingEndings(EditorWindow(2, 2), "X\n").buffer

        assertContentEquals("a\nb\nX\n".toByteArray(Charsets.UTF_8), edit.toBytes())
    }

    @Test
    fun `empty range at an unterminated EOF merges with the last line`() {
        val buffer = EditorBuffer.fromText("a\nb")

        val edit = buffer.replaceWindowEditPreservingEndings(EditorWindow(2, 2), "X\nY\n").buffer

        assertContentEquals("a\nbX\nY\n".toByteArray(Charsets.UTF_8), edit.toBytes())
    }

    @Test
    fun `unchanged text returns the same buffer and window`() {
        val buffer = EditorBuffer.fromText("a\nb\nc\n")
        val window = EditorWindow(1, 2)

        val edit = buffer.replaceWindowEditPreservingEndings(window, buffer.windowText(window))

        assertSame(buffer, edit.buffer)
        assertEquals(window, edit.window)
    }

    @Test
    fun `preserve-endings edit is immutable and validates bounds`() {
        val (buffer, bytes) = load("crlf.org")
        val window = EditorWindow(0, 1)

        buffer.replaceWindowEditPreservingEndings(window, "changed")
        assertContentEquals(bytes, buffer.toBytes())
        assertFalse(buffer.isDirty)

        assertFailsWith<IllegalArgumentException> {
            buffer.replaceWindowEditPreservingEndings(EditorWindow(0, buffer.lineCount + 1), "x")
        }
    }

    @Test
    fun `grown window covers the typed text`() {
        val buffer = EditorBuffer.fromText("a\nb\nc\nd\n")

        val edit = buffer.replaceWindowEditPreservingEndings(EditorWindow(1, 3), "B\nB2\nB3\n")

        assertEquals(EditorWindow(1, 4), edit.window)
        assertEquals("B\nB2\nB3\n", edit.buffer.windowText(edit.window))
    }
}
