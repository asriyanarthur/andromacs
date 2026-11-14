package com.example.andromacs.core.editor

import java.lang.management.ManagementFactory
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Cache and cost tests for [EditorBuffer] (T-152, S-028 TC-2/TC-3, FR-1…FR-3).
 *
 * The buffer is immutable, so the editable text, the serialized size and the
 * dirty flag are computed at most once per instance. These tests pin that
 * contract: repeated reads must not allocate/serialise, and a changed buffer
 * must invalidate all three. [serializedSize] must stay byte-exact against
 * [EditorBuffer.toBytes] (BOM, CRLF, non-ASCII, surrogate pairs).
 */
class EditorBufferCachingTest {

    private val threadBean =
        ManagementFactory.getThreadMXBean() as? com.sun.management.ThreadMXBean

    /** Bytes allocated by the current thread while [block] runs (JVM counter). */
    private inline fun allocated(block: () -> Unit): Long? {
        val bean = threadBean ?: return null
        val before = bean.currentThreadAllocatedBytes
        block()
        return bean.currentThreadAllocatedBytes - before
    }

    // --- TC-2: editableText is one string per buffer instance -----------------

    @Test
    fun `editableText returns the same instance while the buffer is unchanged`() {
        val buffer = EditorBuffer.fromText("a\nb\n")

        val first = buffer.editableText()
        val second = buffer.editableText()

        assertSame(first, second)
        assertEquals("a\nb\n", first)
    }

    @Test
    fun `an edit produces a new instance with its own editable text`() {
        val buffer = EditorBuffer.fromText("a\nb\n")
        val before = buffer.editableText()

        val edited = buffer.replaceLine(0, "A")
        val after = edited.editableText()

        assertNotSame(before, after)
        assertEquals("A\nb\n", after)
        // The original instance keeps its cached value.
        assertSame(before, buffer.editableText())
    }

    // --- TC-3: dirty is computed once per instance ---------------------------

    @Test
    fun `repeated isDirty reads do not serialise the buffer again`() {
        val buffer = EditorBuffer.fromText("one\ntwo\n".repeat(2_000))
        // Warm the cache (first call may serialise the document).
        buffer.isDirty

        val second = allocated { check(!buffer.isDirty) }

        if (second != null) {
            assertTrue(second < 256, "cached dirty read allocated $second bytes")
        }
    }

    @Test
    fun `dirty after an edit is decided by size without serialising`() {
        val buffer = EditorBuffer.fromText("one\ntwo\n".repeat(2_000))
        // Growth changes the serialized size, so the byte compare is skipped.
        val edited = buffer.replaceLine(0, "oneX")
        assertNotSame(buffer, edited)

        val firstRead = allocated { check(edited.isDirty) }

        if (firstRead != null) {
            assertTrue(firstRead < 8 * 1024, "dirty check allocated $firstRead bytes")
        }
        // And the second read is free.
        val secondRead = allocated { check(edited.isDirty) }
        if (secondRead != null) {
            assertTrue(secondRead < 256, "cached dirty read allocated $secondRead bytes")
        }
    }

    @Test
    fun `dirty stays content based across an edit and back`() {
        val buffer = EditorBuffer.fromText("a\nb\n")
        val changed = buffer.withEditableText("a\nB\n")
        assertTrue(changed.isDirty)

        val restored = changed.withEditableText("a\nb\n")
        assertFalse(restored.isDirty)
    }

    @Test
    fun `withEditableText treats a trailing empty line as the same rendered text`() {
        // ["a", ""] without a final newline renders as "a\n" — the same text as
        // ["a"] with a final newline; the no-op check must accept it.
        val buffer = EditorBuffer.fromText("a").insertLine(1, "")
        assertEquals("a\n", buffer.text())
        assertFalse(buffer.endsWithNewline)

        assertSame(buffer, buffer.withEditableText("a\n"))
    }

    // --- serializedSize is exact ---------------------------------------------

    @Test
    fun `serializedSize equals the serialized byte count for all fixtures`() {
        val fixtures = listOf(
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
            "large.org",
            "large-400k.org",
        )

        for (name in fixtures) {
            val bytes = Files.readAllBytes(FixturePaths.org(name))
            val buffer = EditorBuffer.fromBytes(bytes)
            assertEquals(bytes.size, buffer.serializedSize, name)
            assertEquals(buffer.toBytes().size, buffer.serializedSize, name)
        }
    }

    @Test
    fun `serializedSize matches toBytes for BOM and CRLF documents`() {
        val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
        val original = bom + "a\r\nПривет\r\nb".toByteArray(Charsets.UTF_8)
        val buffer = EditorBuffer.fromBytes(original)

        assertEquals(original.size, buffer.serializedSize)
        assertContentEquals(original, buffer.toBytes())
    }

    @Test
    fun `serializedSize matches toBytes for surrogate pairs and lone surrogates`() {
        val samples = listOf(
            "a\n",
            "emoji \uD83D\uDE00\n",
            "lone high \uD800\n",
            "lone low \uDC00 end\n",
            "кириллица\n",
            "\u00e9\u00e9\u00e9",
            "",
            "\uFEFFwith BOM char\n",
        )

        for (sample in samples) {
            val buffer = EditorBuffer.fromText(sample)
            val text = buffer.text()
            assertEquals(
                text.toByteArray(Charsets.UTF_8).size +
                    if (buffer.hadBom) 3 else 0,
                buffer.serializedSize,
                "sample=${sample.replace("\uD800", "<hi>").replace("\uDC00", "<lo>")}",
            )
            assertEquals(buffer.toBytes().size, buffer.serializedSize)
        }
    }

    @Test
    fun `serializedSize does not drift across byte-affecting edits`() {
        val buffer = EditorBuffer.fromBytes(
            Files.readAllBytes(FixturePaths.org("crlf.org")),
        )

        var edited = buffer
        repeat(5) { index ->
            edited = edited.replaceLine(0, "line-$index")
            assertEquals(edited.toBytes().size, edited.serializedSize, "step $index")
        }
        edited = edited.insertLine(edited.lineCount, "tail")
        assertEquals(edited.toBytes().size, edited.serializedSize)
    }

    // --- maxLineBytes: long-line guard input (T-164) --------------------------

    @Test
    fun `maxLineBytes counts UTF-8 bytes of the longest line`() {
        // "Привет" = 12 bytes, "🙂🙂" = 8 bytes, separators are not counted.
        val buffer = EditorBuffer.fromText("a\nПривет\n🙂🙂\n")
        assertEquals(12, buffer.maxLineBytes)
        assertEquals(0, EditorBuffer.fromText("").maxLineBytes)
        assertEquals(0, EditorBuffer.fromText("\n\n").maxLineBytes)
    }

    @Test
    fun `maxLineBytes matches the encoded lines for all fixtures`() {
        val fixtures = listOf(
            "empty.org",
            "no-final-newline.org",
            "crlf.org",
            "simple.org",
            "todo.org",
            "unicode.org",
            "nested.org",
            "planning.org",
            "large.org",
            "large-400k.org",
        )

        for (name in fixtures) {
            val buffer = EditorBuffer.fromBytes(Files.readAllBytes(FixturePaths.org(name)))
            val expected = buffer.lines.maxOfOrNull { it.toByteArray(Charsets.UTF_8).size } ?: 0
            assertEquals(expected, buffer.maxLineBytes, name)
        }
    }

    @Test
    fun `maxLineBytes is cached and follows edits`() {
        val buffer = EditorBuffer.fromText("short\n" + "x".repeat(200) + "\n")
        assertEquals(200, buffer.maxLineBytes)

        // Warm cache: a repeated read must not walk the lines again.
        val repeated = allocated { check(buffer.maxLineBytes == 200) }
        if (repeated != null) {
            assertTrue(repeated < 256, "cached maxLineBytes read allocated $repeated bytes")
        }

        val edited = buffer.replaceLine(0, "y".repeat(250))
        assertEquals(250, edited.maxLineBytes)
        // The original instance keeps its own value.
        assertEquals(200, buffer.maxLineBytes)
    }
}
