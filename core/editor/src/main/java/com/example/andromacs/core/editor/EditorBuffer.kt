package com.example.andromacs.core.editor

import java.nio.charset.StandardCharsets

/** Line-ending style detected from the first newline in a document (OQ-007). */
enum class LineEnding(val text: String) {
    LF("\n"),
    CRLF("\r\n"),
}

/**
 * Editable, byte-faithful line buffer (S-005 FR-1, T-027).
 *
 * The buffer keeps lines and their **original separators**, so loading and
 * serializing an unchanged document is byte-for-byte identical — including
 * mixed line endings, BOM, and a missing final newline. New/changed lines use
 * [lineEndingStyle] (detected from the first `\n`, LF when there is none); an
 * existing BOM is preserved, a missing one is never added (OQ-007).
 *
 * The buffer is immutable: edit operations return a new instance. Dirty state
 * compares the serialized bytes with the last saved snapshot, so editing back
 * to the original content (including a future undo) becomes clean again.
 *
 * Line operations accept single-line strings; embedded `\n`/`\r` are rejected.
 * The buffer stores the document as a list of lines (no parser model); the UI
 * may use lazy ranges later without changing this API.
 */
class EditorBuffer private constructor(
    lines: List<String>,
    endings: List<LineEnding?>,
    val lineEndingStyle: LineEnding,
    val hadBom: Boolean,
    private val savedBytes: ByteArray,
) {

    val lines: List<String> = lines.toList()
    private val endings: List<LineEnding?> = endings.toList()

    init {
        require(this.endings.size == this.lines.size) {
            "endings (${this.endings.size}) must match lines (${this.lines.size})"
        }
        require(this.lines.none { line -> line.contains('\n') }) {
            "line content must not contain LF; use range operations"
        }
        for (index in this.endings.indices) {
            if (index != this.endings.lastIndex) {
                require(this.endings[index] != null) {
                    "only the last line may lack a line ending (index $index)"
                }
            }
        }
    }

    val lineCount: Int get() = lines.size

    /** `true` when the serialized document ends with a line break. */
    val endsWithNewline: Boolean get() = lines.isNotEmpty() && endings.last() != null

    /** Compares current serialized bytes with the last [markSaved] snapshot. */
    val isDirty: Boolean get() = !toBytes().contentEquals(savedBytes)

    operator fun get(index: Int): String = lines[index]

    fun range(start: Int, endExclusive: Int): List<String> {
        require(start in 0..lines.size) { "start out of range: $start" }
        require(endExclusive in start..lines.size) { "end out of range: $endExclusive" }
        return lines.subList(start, endExclusive).toList()
    }

    /** Serializes lines with their original/BOM-free text. */
    fun text(): String = buildString {
        lines.forEachIndexed { index, line ->
            append(line)
            endings[index]?.let { ending -> append(ending.text) }
        }
    }

    /** Serializes to UTF-8, re-adding the BOM when the loaded document had one. */
    fun toBytes(): ByteArray = encode(text(), hadBom)

    /** Marks the current content as saved; dirty becomes `false`. */
    fun markSaved(): EditorBuffer = withState(savedBytes = toBytes())

    /**
     * Replaces the dirty baseline without changing content (T-031).
     *
     * Used when the user saves: history snapshots must compare against the
     * newly saved bytes, otherwise undoing to an older snapshot would report a
     * stale dirty state. Kept internal to `:core:editor`.
     */
    internal fun withSavedBaseline(savedBytes: ByteArray): EditorBuffer =
        withState(savedBytes = savedBytes.copyOf())

    /**
     * LF-normalized text for a text editor widget (T-028).
     *
     * The editor UI works with `\n` regardless of the document's line-ending
     * style/BOM; those are metadata restored by [withEditableText]/[toBytes].
     */
    fun editableText(): String {
        val body = lines.joinToString("\n")
        return if (endsWithNewline && lines.isNotEmpty()) "$body\n" else body
    }

    /**
     * Replaces the whole content from LF-normalized editor text (T-028).
     *
     * BOM, [lineEndingStyle] and the dirty baseline are preserved; the final
     * newline follows [text]. Existing mixed line endings are normalized to
     * [lineEndingStyle] on the first edit (unchanged text returns `this`).
     */
    fun withEditableText(text: String): EditorBuffer {
        val normalized = text.replace("\r\n", "\n").replace('\r', '\n')
        if (normalized == editableText()) return this

        val parsed = parseEditedText(normalized)
        val newEndings = ArrayList<LineEnding?>(parsed.lines.size)
        for (index in parsed.lines.indices) {
            newEndings += when {
                index != parsed.lines.lastIndex -> lineEndingStyle
                parsed.endsWithNewline -> lineEndingStyle
                else -> null
            }
        }
        return withState(lines = parsed.lines, endings = newEndings)
    }

    /**
     * Text of [window] in LF-normalized editor form (S-017 FR-4, T-102).
     *
     * Mirrors [editableText]: embedded separators are returned as `\n`; BOM and
     * the document's line-ending style are metadata restored by
     * [replaceWindow]. The range's trailing separator is included when present
     * (always for a range that does not reach the end of the document).
     */
    fun windowText(window: EditorWindow): String {
        require(window.endExclusive <= lines.size) {
            "window end out of range: ${window.endExclusive} (lines=${lines.size})"
        }
        if (window.startLine == window.endExclusive) return ""
        val start = lineStartOffset(window.startLine)
        val end = lineStartOffset(window.endExclusive)
        return normalizeNewlines(text().substring(start, end))
    }

    /**
     * Replaces the lines of [window] with [text] (S-017 FR-5, T-102).
     *
     * Only the lines of the range are touched; BOM, line endings of untouched
     * lines, the document's final-newline state (unless the range reaches the
     * end of the document) and every byte outside the range stay
     * byte-for-byte identical. Line breaks *inside* [text] are normalized to
     * [lineEndingStyle] (as [withEditableText] does); line breaks outside the
     * range are never changed. The separator after the replacement stays
     * present when the range is followed by more lines, so a narrowed edit can
     * never silently merge into invisible content.
     *
     * An empty range (`startLine == endExclusive`) inserts [text] at that line
     * boundary; when the range reaches the end of the document the document's
     * final newline follows [text] (as [withEditableText]).
     *
     * Normalized [text] equal to [windowText] returns `this` (no-op).
     */
    fun replaceWindow(window: EditorWindow, text: String): EditorBuffer =
        replaceWindowEdit(window, text).buffer

    /**
     * Replaces the lines of [window] with [text] and returns the window that now
     * covers the typed text (S-017 FR-5, T-103).
     *
     * This is the single implementation of the range write: [replaceWindow] is a
     * thin wrapper returning only the buffer. [WindowEdit.window] starts at the
     * same line and spans exactly as many lines as [text] unfolds into — so a
     * UI holding the window keeps showing the whole typed text after it grows or
     * shrinks. The end is clamped to the new document length (an empty range at
     * the end of a file without a final newline appends inline).
     *
     * Byte semantics are those of [replaceWindow]: only the range is touched.
     */
    fun replaceWindowEdit(window: EditorWindow, text: String): WindowEdit {
        require(window.endExclusive <= lines.size) {
            "window end out of range: ${window.endExclusive} (lines=${lines.size})"
        }
        val normalized = normalizeNewlines(text)
        if (normalized == windowText(window)) return WindowEdit(this, window)

        val start = window.startLine
        val end = window.endExclusive
        val block = parseEditedText(normalized)

        // Empty range: insert at the line boundary, never rewriting bytes of
        // the lines around it.
        if (start == end) {
            val document = text()
            val offset = lineStartOffset(start)
            val encodedBlock = normalized.replace("\n", lineEndingStyle.text)
            val newText = document.substring(0, offset) + encodedBlock + document.substring(offset)
            val parsed = parse(newText)
            val inserted = withState(lines = parsed.lines, endings = parsed.endings)
            return WindowEdit(inserted, grownWindow(start, block.lines.size, inserted.lineCount))
        }

        val newTexts = ArrayList<String>(start + block.lines.size + (lines.size - end))
        for (index in 0 until start) newTexts += lines[index]
        newTexts += block.lines
        for (index in end until lines.size) newTexts += lines[index]

        val newEndings = ArrayList<LineEnding?>(newTexts.size)
        for (index in 0 until start) newEndings += endings[index]
        for (index in block.lines.indices) {
            val last = index == block.lines.lastIndex
            newEndings += when {
                !last -> lineEndingStyle
                // A following line exists: keep a separator using document style.
                end < lines.size -> lineEndingStyle
                // Range reaches EOF: the final newline follows the text.
                block.endsWithNewline -> lineEndingStyle
                else -> null
            }
        }
        for (index in end until lines.size) newEndings += endings[index]

        val updated = withState(lines = newTexts, endings = newEndings)
        return WindowEdit(updated, grownWindow(start, block.lines.size, updated.lineCount))
    }

    /** Window spanning [lineCount] lines from [start], clamped to the document. */
    private fun grownWindow(start: Int, lineCount: Int, documentLines: Int): EditorWindow =
        EditorWindow(start, maxOf(start, minOf(start + lineCount, documentLines)))

    private fun lineStartOffset(index: Int): Int {
        var offset = 0
        for (lineIndex in 0 until index) {
            offset += lines[lineIndex].length + (endings[lineIndex]?.text?.length ?: 0)
        }
        return offset
    }

    private fun normalizeNewlines(text: String): String =
        text.replace("\r\n", "\n").replace('\r', '\n')

    private fun parseEditedText(text: String): EditedText {
        if (text.isEmpty()) return EditedText(emptyList(), endsWithNewline = false)
        return if (text.endsWith('\n')) {
            val body = text.dropLast(1)
            val lines = if (body.isEmpty()) listOf("") else body.split('\n')
            EditedText(lines, endsWithNewline = true)
        } else {
            EditedText(text.split('\n'), endsWithNewline = false)
        }
    }

    fun replaceLine(index: Int, text: String): EditorBuffer =
        replaceRange(index, index + 1, listOf(text))

    fun insertLine(index: Int, text: String): EditorBuffer {
        require(index in 0..lines.size) { "index out of range: $index" }
        return replaceRange(index, index, listOf(text))
    }

    fun deleteLine(index: Int): EditorBuffer {
        require(index in lines.indices) { "index out of range: $index" }
        return replaceRange(index, index + 1, emptyList())
    }

    /**
     * Replaces lines `[start, endExclusive)` with [newLines].
     *
     * Existing boundary separators are preserved; inserted lines use
     * [lineEndingStyle]. The final newline / BOM of the original document is
     * preserved across edits.
     */
    fun replaceRange(
        start: Int,
        endExclusive: Int,
        newLines: List<String>,
    ): EditorBuffer {
        require(start in 0..lines.size) { "start out of range: $start" }
        require(endExclusive in start..lines.size) { "end out of range: $endExclusive" }
        require(newLines.all { line -> !line.contains('\n') && !line.contains('\r') }) {
            "new lines must not contain CR/LF"
        }

        val sources = ArrayList<Int?>(start + newLines.size + (lines.size - endExclusive))
        for (index in 0 until start) sources += index
        repeat(newLines.size) { sources += null }
        for (index in endExclusive until lines.size) sources += index

        val newTexts = ArrayList<String>(sources.size)
        for (index in 0 until start) newTexts += lines[index]
        newTexts += newLines
        for (index in endExclusive until lines.size) newTexts += lines[index]

        val newEndings = ArrayList<LineEnding?>(sources.size)
        for (index in sources.indices) {
            if (index == sources.lastIndex) {
                // Preserve the document's final-newline state and its exact style.
                newEndings += endings.lastOrNull()
            } else {
                val source = sources[index]
                newEndings += if (source == null) {
                    lineEndingStyle
                } else {
                    endings[source] ?: lineEndingStyle
                }
            }
        }

        return withState(lines = newTexts, endings = newEndings)
    }

    private fun withState(
        lines: List<String> = this.lines,
        endings: List<LineEnding?> = this.endings,
        savedBytes: ByteArray = this.savedBytes,
    ): EditorBuffer = EditorBuffer(
        lines = lines,
        endings = endings,
        lineEndingStyle = lineEndingStyle,
        hadBom = hadBom,
        savedBytes = savedBytes,
    )

    companion object {

        /** Loads UTF-8 bytes; BOM and line endings are detected and preserved. */
        fun fromBytes(bytes: ByteArray): EditorBuffer {
            val hasBom = bytes.size >= BOM.size &&
                bytes[0] == BOM[0] &&
                bytes[1] == BOM[1] &&
                bytes[2] == BOM[2]
            val payload = if (hasBom) bytes.copyOfRange(BOM.size, bytes.size) else bytes
            val text = String(payload, StandardCharsets.UTF_8)
            val parsed = parse(text)
            return EditorBuffer(
                lines = parsed.lines,
                endings = parsed.endings,
                lineEndingStyle = detectLineEnding(text),
                hadBom = hasBom,
                savedBytes = bytes.copyOf(),
            )
        }

        /**
         * Creates a buffer from already decoded text.
         *
         * A leading U+FEFF is treated as a BOM (unless [hadBom] is already
         * set); the buffer's [text] never includes it, [toBytes] re-adds it.
         */
        fun fromText(text: String, hadBom: Boolean = false): EditorBuffer {
            val startsWithBom = text.startsWith('\uFEFF')
            val content = if (startsWithBom) text.substring(1) else text
            val parsed = parse(content)
            return EditorBuffer(
                lines = parsed.lines,
                endings = parsed.endings,
                lineEndingStyle = detectLineEnding(content),
                hadBom = hadBom || startsWithBom,
                savedBytes = encode(content, hadBom || startsWithBom),
            )
        }

        private fun detectLineEnding(text: String): LineEnding {
            val firstLf = text.indexOf('\n')
            return if (firstLf > 0 && text[firstLf - 1] == '\r') LineEnding.CRLF else LineEnding.LF
        }

        private fun parse(text: String): Parsed {
            val lines = ArrayList<String>()
            val endings = ArrayList<LineEnding?>()
            var lineStart = 0
            var index = 0
            while (index < text.length) {
                if (text[index] == '\n') {
                    val crlf = index > lineStart && text[index - 1] == '\r'
                    val lineEnd = if (crlf) index - 1 else index
                    lines += text.substring(lineStart, lineEnd)
                    endings += if (crlf) LineEnding.CRLF else LineEnding.LF
                    lineStart = index + 1
                }
                index++
            }
            if (lineStart < text.length) {
                lines += text.substring(lineStart)
                endings += null
            }
            return Parsed(lines, endings)
        }

        private fun encode(text: String, hadBom: Boolean): ByteArray {
            val content = text.toByteArray(StandardCharsets.UTF_8)
            if (!hadBom) return content
            val result = ByteArray(BOM.size + content.size)
            System.arraycopy(BOM, 0, result, 0, BOM.size)
            System.arraycopy(content, 0, result, BOM.size, content.size)
            return result
        }

        private val BOM = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
    }

    private data class Parsed(
        val lines: List<String>,
        val endings: List<LineEnding?>,
    )

    private data class EditedText(
        val lines: List<String>,
        val endsWithNewline: Boolean,
    )
}
