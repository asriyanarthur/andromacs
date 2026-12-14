package com.example.andromacs.core.editor

import com.sun.management.ThreadMXBean
import java.lang.management.ManagementFactory
import java.nio.charset.StandardCharsets
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * T-393: the keystroke path of a packed buffer (a document of 1024 lines or
 * more). The packed store keeps the lines as one text; before this task every
 * edit rebuilt the document line by line — three materializing passes over all
 * the lines of the file per keystroke. These tests pin that an edit touches
 * only the lines it changes, that what it allocates does not grow with the
 * number of lines, and that a packed document behaves exactly like a plain one.
 */
class EditorBufferPackedKeystrokeTest {

    private val threadBean = ManagementFactory.getThreadMXBean() as ThreadMXBean

    /** A line of a document: its number and fill up to [width] chars. */
    private fun line(index: Int, width: Int): String {
        val number = "%05d ".format(index)
        return number + "x".repeat(width - number.length)
    }

    /** A document of [count] such lines, with a final newline. */
    private fun document(count: Int, width: Int = 43): String =
        (0 until count).joinToString("") { line(it, width) + "\n" }

    private fun isPacked(buffer: EditorBuffer): Boolean =
        buffer.lines.javaClass.simpleName == "PackedLineList"

    private fun materialized(block: () -> Unit): Long {
        val before = EditorBuffer.materializedLineReads.get()
        block()
        return EditorBuffer.materializedLineReads.get() - before
    }

    private fun allocated(block: () -> Unit): Long {
        val before = threadBean.currentThreadAllocatedBytes
        block()
        return threadBean.currentThreadAllocatedBytes - before
    }

    // --- the keystroke path ---------------------------------------------------

    @Test
    fun `an edit of a large document materializes only the lines it changes`() {
        val buffer = EditorBuffer.fromText(document(10_800))
        assertTrue(isPacked(buffer))
        val offset = 5_400 * 44 + 20 // a line is 43 chars and a separator
        var next = buffer

        val typed = materialized { next = buffer.replaceRanges(listOf(EditorBuffer.RangeEdit(offset, offset, "X"))) }
        assertTrue(typed <= 2, "a typed character materialized $typed lines")
        assertEquals('X', next.editableTextView()[offset])
        assertTrue(isPacked(next))

        val entered = materialized { next = next.replaceRanges(listOf(EditorBuffer.RangeEdit(offset + 1, offset + 1, "\n"))) }
        assertTrue(entered <= 2, "Enter materialized $entered lines")
        assertEquals("\n", next.editableTextView().subSequence(offset + 1, offset + 2).toString())

        val erased = materialized { next = next.replaceRanges(listOf(EditorBuffer.RangeEdit(offset, offset + 2, ""))) }
        assertTrue(erased <= 2, "a replacement materialized $erased lines")
        assertEquals(buffer.editableText(), next.editableText())
    }

    @Test
    fun `the service reads of a large buffer materialize nothing`() {
        val buffer = EditorBuffer.fromText(document(10_800))
        val offset = 5_400 * 44 + 20
        val next = buffer.replaceRanges(listOf(EditorBuffer.RangeEdit(offset, offset, "X")))

        val reads = materialized {
            next.isDirty
            next.maxLineBytes
            next.serializedSize
            next.endsWithNewline
            next.editableLength
            next.lineStartOffset(7_000)
            next.lineStartOffset(next.lineCount)
            next.lineOfOffset(offset)
            next.lineLength(300)
            next.lineByteLength(300)
            next.toBytes()
            next.editableText()
        }

        assertEquals(0L, reads)
    }

    @Test
    fun `the service passes over a large buffer cost no lookup per line`() {
        val buffer = EditorBuffer.fromText(document(10_800))
        val next = buffer.replaceRanges(listOf(EditorBuffer.RangeEdit(5_400 * 44 + 20, 5_400 * 44 + 20, "X")))

        val lookups = EditorBuffer.packedLineLookups.get()
        next.serializedSize
        next.maxLineBytes
        next.editableText()
        next.text()
        val used = EditorBuffer.packedLineLookups.get() - lookups

        // An edit locates its lines by binary search (a dozen lookups); a pass
        // with a lookup per line would be tens of thousands.
        assertTrue(used <= 200, "four service passes made $used line lookups")
    }

    @Test
    fun `the line API of a large document materializes nothing`() {
        val buffer = EditorBuffer.fromText(document(5_000))
        var next = buffer

        assertEquals(0L, materialized { next = buffer.replaceLine(2_000, "replaced") })
        assertEquals(0L, materialized { next = next.insertLine(10, "inserted") })
        assertEquals(0L, materialized { next = next.deleteLine(10) })
        assertEquals(0L, materialized { next = next.replaceRange(20, 25, listOf("a", "b")) })

        assertTrue(isPacked(next))
        assertEquals(buffer.lineCount - 3, next.lineCount)
        assertEquals("replaced", next.lines[1_997])
    }

    @Test
    fun `one keystroke allocates bounded memory that does not grow with the line count`() {
        // The same amount of text, split into many short lines and into few long ones.
        val many = EditorBuffer.fromText(document(10_800, width = 43))
        val few = EditorBuffer.fromText(document(1_100, width = 420))
        assertTrue(isPacked(many))
        assertTrue(isPacked(few))
        val manyOffset = 5_400 * 44 + 20
        val fewOffset = 550 * 421 + 20

        fun keystroke(buffer: EditorBuffer, offset: Int): EditorBuffer =
            buffer.replaceRanges(listOf(EditorBuffer.RangeEdit(offset, offset, "X")))

        repeat(5) {
            keystroke(many, manyOffset)
            keystroke(few, fewOffset)
        }
        val manyBytes = allocated { keystroke(many, manyOffset) }
        val fewBytes = allocated { keystroke(few, fewOffset) }

        assertTrue(manyBytes <= 3L * 1024 * 1024, "a keystroke allocated $manyBytes bytes")
        assertTrue(manyBytes <= fewBytes * 5 / 4, "10 800 lines allocate $manyBytes bytes, 1 100 lines $fewBytes")
    }

    // --- a packed document is a plain one ---------------------------------------

    private class Form(val name: String, val body: String, val bom: Boolean)

    /** 1000 short lines; the separator of line `i` and the final newline follow the form. */
    private fun forms(): List<Form> {
        val lines = (0 until 1_000).map { "line %05d".format(it) }
        fun joined(separator: (Int) -> String, last: Boolean) =
            lines.indices.joinToString("") { lines[it] + separator(it) } + if (last) separator(0) else ""
        return listOf(
            Form("LF, final newline", joined({ "\n" }, last = true), bom = false),
            Form("CRLF", joined({ "\r\n" }, last = true), bom = false),
            Form("mixed endings", joined({ if (it % 3 == 0) "\r\n" else "\n" }, last = true), bom = false),
            Form("BOM", joined({ "\n" }, last = true), bom = true),
            Form("no final newline", joined({ "\n" }, last = false), bom = false),
            Form("BOM, mixed, no final newline", joined({ if (it % 2 == 0) "\r\n" else "\n" }, last = false), bom = true),
        )
    }

    /** 100 lines to put in front of the document: in LF text and as raw bytes. */
    private fun filler(form: Form): Pair<String, String> {
        val separator = if (form.body.startsWith("line 00000\r\n")) "\r\n" else "\n"
        val lf = (0 until 100).joinToString("") { "filler %03d\n".format(it) }
        val raw = (0 until 100).joinToString("") { "filler %03d".format(it) + separator }
        return lf to raw
    }

    private val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())

    @Test
    fun `the same edits give the same bytes from a plain and from a packed document`() {
        for (form in forms()) {
            val (fillerLf, fillerRaw) = filler(form)
            val bomBytes = if (form.bom) bom else byteArrayOf()
            var plain = EditorBuffer.fromBytes(bomBytes + form.body.toByteArray(StandardCharsets.UTF_8))
            var packed = EditorBuffer.fromBytes(
                bomBytes + fillerRaw.toByteArray(StandardCharsets.UTF_8) + form.body.toByteArray(StandardCharsets.UTF_8),
            )
            assertFalse(isPacked(plain), form.name)
            assertTrue(isPacked(packed), form.name)
            val prefix = bomBytes.size + fillerRaw.toByteArray(StandardCharsets.UTF_8).size

            // Edits in the coordinates of the plain document.
            val edits: List<Pair<String, (EditorBuffer) -> List<EditorBuffer.RangeEdit>>> = listOf(
                "a letter inside a line" to { listOf(EditorBuffer.RangeEdit(100, 100, "X")) },
                "Backspace" to { listOf(EditorBuffer.RangeEdit(201, 202, "")) },
                "a deletion across lines" to { listOf(EditorBuffer.RangeEdit(300, 345, "")) },
                "Enter" to { listOf(EditorBuffer.RangeEdit(50, 50, "\n")) },
                "a multi-line paste" to { listOf(EditorBuffer.RangeEdit(60, 60, "p1\np2\n")) },
                "text with CRLF" to { listOf(EditorBuffer.RangeEdit(70, 75, "a\r\nb")) },
                "a batch of edits in one call" to { listOf(EditorBuffer.RangeEdit(5, 5, "b"), EditorBuffer.RangeEdit(22, 22, "c")) },
                "the virtual end" to { a -> val total = a.editableLength; listOf(EditorBuffer.RangeEdit(total, total, "tail")) },
                "the final newline deleted" to { a ->
                    val total = a.editableLength
                    listOf(EditorBuffer.RangeEdit(total - 1, total, ""))
                },
                "two breaks at an EOF without newline" to { a ->
                    val total = a.editableLength
                    listOf(EditorBuffer.RangeEdit(total, total, "\n\n"))
                },
            )
            edits.forEach { (what, editsOf) ->
                val label = "${form.name}, $what"
                val batch = editsOf(plain)
                val shifted = batch.map { it.copy(start = it.start + fillerLf.length, end = it.end + fillerLf.length) }

                val reads = materialized { packed = packed.replaceRanges(shifted) }
                plain = plain.replaceRanges(batch)

                assertTrue(reads <= 2L * batch.size, "the packed edit materialized $reads lines: $label")
                val plainBytes = plain.toBytes()
                val packedBytes = packed.toBytes()
                // The packed document is the BOM, the filler, then the plain one.
                assertTrue(
                    plainBytes.copyOfRange(bomBytes.size, plainBytes.size).contentEquals(
                        packedBytes.copyOfRange(prefix, packedBytes.size),
                    ),
                    "the bytes differ: $label",
                )
                assertTrue(
                    plainBytes.copyOfRange(0, bomBytes.size).contentEquals(packedBytes.copyOfRange(0, bomBytes.size)),
                    "the BOM differs: $label",
                )
                assertEquals(plain.editableText(), packed.editableText().removePrefix(fillerLf), label)
                assertEquals(plain.lineCount + 100, packed.lineCount, label)
                assertEquals(plain.endsWithNewline, packed.endsWithNewline, label)
                assertFalse(isPacked(plain), label)
                assertTrue(isPacked(packed), label)
                // The service answers of the packed buffer are those of its bytes and lines.
                assertEquals(packedBytes.size, packed.serializedSize, "serializedSize: $label")
                assertEquals(
                    String(packedBytes, bomBytes.size, packedBytes.size - bomBytes.size, StandardCharsets.UTF_8),
                    packed.text(),
                    "text: $label",
                )
                assertEquals(
                    packed.lines.joinToString("\n") + if (packed.endsWithNewline) "\n" else "",
                    packed.editableText(),
                    "editableText: $label",
                )
                assertEquals(
                    packed.lines.maxOf { it.toByteArray(StandardCharsets.UTF_8).size },
                    packed.maxLineBytes,
                    "maxLineBytes: $label",
                )
                assertEquals(packed.editableLength, packed.editableText().length, "editableLength: $label")
            }
        }
    }

    @Test
    fun `a document crosses the packing threshold without changing its lines`() {
        val base = (0 until 1_023).map { line(it, 20) }
        var buffer = EditorBuffer.fromText(base.joinToString("\n", postfix = "\n"))
        assertFalse(isPacked(buffer))

        buffer = buffer.insertLine(500, "new line")
        val withInserted = base.take(500) + "new line" + base.drop(500)
        assertTrue(isPacked(buffer))
        assertEquals(withInserted, buffer.lines.toList())

        buffer = buffer.replaceRanges(listOf(EditorBuffer.RangeEdit(10, 10, "X")))
        val typed = withInserted.toMutableList().also { lines -> lines[0] = lines[0].substring(0, 10) + "X" + lines[0].substring(10) }
        assertEquals(typed, buffer.lines.toList())

        // The first 501 lines go, the document is small again: a plain list.
        val endOfLine500 = typed.take(501).sumOf { it.length + 1 }
        buffer = buffer.replaceRanges(listOf(EditorBuffer.RangeEdit(0, endOfLine500, "")))
        assertFalse(isPacked(buffer))
        assertEquals(typed.drop(501), buffer.lines.toList())
    }

    // --- offsets and lengths ---------------------------------------------------

    /** The line of an offset by walking the lines — the implementation before T-393. */
    private fun lineByWalk(buffer: EditorBuffer, offset: Int): Int {
        var remaining = offset.coerceAtLeast(0)
        for (index in 0 until buffer.lineCount) {
            val length = buffer.lines[index].length
            if (remaining <= length) return index
            remaining -= length + 1
        }
        return maxOf(0, buffer.lineCount - 1)
    }

    /** The start of a line by summing the lines before it. */
    private fun startByWalk(buffer: EditorBuffer, line: Int): Int {
        if (line <= 0) return 0
        var offset = 0
        for (index in 0 until minOf(line, buffer.lineCount)) offset += buffer.lines[index].length + 1
        if (line < buffer.lineCount) return offset
        // Past the document: just past the last char.
        return (offset - 1).coerceAtLeast(0) + if (buffer.endsWithNewline) 1 else 0
    }

    @Test
    fun `offsets and lengths match a walk over the lines at every position`() {
        val documents = listOf(
            "",
            "a",
            "a\n",
            "a\nb",
            "a\nb\n",
            "a\r\nb\r\n",
            document(1_100, width = 12),
            document(1_100, width = 12).dropLast(1),
        )
        for (text in documents) {
            val buffer = EditorBuffer.fromText(text)
            val name = "${text.take(12)}… (${buffer.lineCount} lines)"
            assertEquals(startByWalk(buffer, buffer.lineCount), buffer.editableLength, name)
            for (line in -1..buffer.lineCount + 1) {
                assertEquals(startByWalk(buffer, line), buffer.lineStartOffset(line), "line $line of $name")
            }
            for (offset in -2..buffer.editableLength + 2) {
                assertEquals(lineByWalk(buffer, offset), buffer.lineOfOffset(offset), "offset $offset of $name")
            }
            for (line in buffer.lines.indices) {
                assertEquals(buffer.lines[line].length, buffer.lineLength(line), "length of line $line")
                assertEquals(buffer.lines[line].toByteArray(StandardCharsets.UTF_8).size, buffer.lineByteLength(line))
            }
        }
    }

    // --- the first line with a prefix --------------------------------------------

    /** The first line that starts with [prefix] after whitespace, by walking. */
    private fun <T> prefixedByWalk(buffer: EditorBuffer, prefix: String, accept: (Int, String) -> T?): T? {
        for (index in buffer.lines.indices) {
            val line = buffer.lines[index]
            if (line.trimStart().startsWith(prefix, ignoreCase = true)) accept(index, line)?.let { return it }
        }
        return null
    }

    @Test
    fun `the first line with a prefix is found like a walk over the lines`() {
        val shapes = listOf(
            document(1_100, width = 12),
            document(1_100, width = 12) + " #+TODO: ONE | DONE\n",
            (0 until 1_100).joinToString("") { index ->
                when (index % 7) {
                    3 -> "x #+TODO: not at the start\n"
                    5 -> "\t #+seq_todo: A B | C\n"
                    else -> "%05d\n".format(index)
                }
            },
            // Review round 1 (m-1): a letter whose upper case is an ASCII
            // letter of the prefix — `ſ` (U+017F) is `S` in upper case.
            (0 until 1_100).joinToString("") { index ->
                when (index % 9) {
                    4 -> "#+\u017FEQ_TODO: A B | C\n"
                    6 -> " #+\u017Feq_todo: D | E\n"
                    else -> "%05d\n".format(index)
                }
            },
            // Review round 2 (N-4): a prefix that starts with a letter.
            (0 until 1_100).joinToString("") { index ->
                when (index % 11) {
                    3 -> "TODO first\n"
                    5 -> "\ttodo: second\n"
                    8 -> "x Todo not at the start\n"
                    else -> "%05d\n".format(index)
                }
            },
            // Review round 3 (R3-1): the first char of the prefix outside ASCII.
            (0 until 1_100).joinToString("") { index ->
                when (index % 13) {
                    2 -> "\u1E9Eeta: A | B\n"     // ẞ, the partner of ß
                    4 -> " \u00DFETA: C | D\n"     // ß, the partner of ẞ
                    6 -> "\u017FEQ: E | F\n"       // ſ, an S in upper case
                    7 -> "kELVIN x\n"
                    9 -> "\u212AELVIN y\n"         // K (U+212A), a k in lower case
                    else -> "%05d\n".format(index)
                }
            },
        )
        val accepts = listOf<(Int, String) -> String?>(
            { _, line -> line },
            { line, text -> text.uppercase().takeIf { line % 2 == 0 && it.contains("0") } },
            { _, text -> text.takeIf { it.contains('\u017F') } },
            { _, _ -> null },
        )
        for (text in shapes) {
            val buffer = EditorBuffer.fromText(text)
            for (prefix in listOf(
                "#+", "#+TODO:", "#+SEQ_TODO:", "#+TYP_TODO:", "#00000",
                "todo", "TODO:", "Todo", "tODO:",
                "\u00DFeta", "\u1E9EETA", "\u017FEQ", "\u017Feq:", "Kelvin", "KELVIN", "\u212Aelvin",
            )) {
                for (accept in accepts) {
                    assertEquals(prefixedByWalk(buffer, prefix, accept), buffer.firstLinePrefixed(prefix, accept), prefix)
                }
            }
        }
    }

    @Test
    fun `a prefix found in a plain document is found in a packed one`() {
        // Review round 1 (m-1): the packed search compared the lower-case
        // chars of a candidate only, the plain path `startsWith(ignoreCase)`
        // takes the upper case too — the same document answered differently
        // depending on its number of lines.
        val directive = "#+\u017FEQ_TODO: ONE | TWO"
        val body = "* heading\n$directive\nbody\n"
        val filler = (0 until 1_100).joinToString("") { "filler %04d\n".format(it) }

        fun first(buffer: EditorBuffer) = buffer.firstLinePrefixed("#+SEQ_TODO:") { _, line -> line }

        assertEquals(directive, first(EditorBuffer.fromText(body)))
        assertEquals(directive, first(EditorBuffer.fromText(filler + body)))
    }

    @Test
    fun `a prefix that starts with a letter is matched without case in a packed document too`() {
        // Review round 2 (N-4): the first char of a candidate was looked up
        // with `indexOf`, i.e. with its case — the plain path ignores it.
        val line = "TODO: ONE | TWO"
        val body = "* heading\n$line\nbody\n"
        val filler = (0 until 1_100).joinToString("") { "filler %04d\n".format(it) }

        for (prefix in listOf("todo", "TODO", "Todo", "tODO:")) {
            fun first(buffer: EditorBuffer) = buffer.firstLinePrefixed(prefix) { _, text -> text }

            assertEquals(line, first(EditorBuffer.fromText(body)), prefix)
            assertEquals(line, first(EditorBuffer.fromText(filler + body)), prefix)
        }
    }

    @Test
    fun `a letter without a simple upper case is matched through its case partner in a packed document too`() {
        // Review round 3 (R3-1): `ß` has no simple upper case, so it looked
        // caseless to the packed search — but `ẞ` has it for a lower case. The
        // platform premises of the form come first: red here means the form
        // does not exist on this platform.
        assertEquals('\u00DF', '\u00DF'.uppercaseChar())
        assertEquals('\u00DF', '\u1E9E'.lowercaseChar())
        assertTrue("\u1E9Eeta: ONE | TWO".startsWith("\u00DFeta", ignoreCase = true))

        val line = "\u1E9Eeta: ONE | TWO"
        val body = "* heading\n$line\nbody\n"
        val filler = (0 until 1_100).joinToString("") { "filler %04d\n".format(it) }
        fun first(buffer: EditorBuffer) = buffer.firstLinePrefixed("\u00DFeta") { _, text -> text }

        assertEquals(line, first(EditorBuffer.fromText(body)))
        assertEquals(line, first(EditorBuffer.fromText(filler + body)))
    }

    @Test
    fun `a directive of a large file is found without reading its other lines`() {
        val text = document(10_800, width = 12) + "  #+TODO: ONE TWO | DONE\nx #+TODO: not at the start\n\t#+TODO: late\n"
        val buffer = EditorBuffer.fromText(text)
        assertTrue(isPacked(buffer))

        val reads = materialized {
            assertEquals("  #+TODO: ONE TWO | DONE", buffer.firstLinePrefixed("#+TODO:") { _, line -> line })
            assertNull(buffer.firstLinePrefixed("#+SEQ_TODO:") { _, line -> line })
            // The first candidate is refused: the search goes on to the next one.
            assertEquals(
                "\t#+TODO: late",
                buffer.firstLinePrefixed("#+TODO:") { line, text -> text.takeIf { line > 10_800 } },
            )
        }

        assertTrue(reads <= 3, "the directive search materialized $reads lines")
    }
}
