package com.example.andromacs.feature.editor

import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.editor.WindowDocument

/**
 * [WindowDocument] adapter over an immutable [EditorBuffer] (S-029, T-159).
 *
 * [EditWindowController][com.example.andromacs.core.editor.EditWindowController]
 * is a pure-JVM policy class and only needs line counts plus per-line
 * character/byte lengths. This adapter keeps the current buffer (replaced after
 * every edit) and caches the LF line-start offsets so absolute↔local offset and
 * offset→line lookups stay O(log lines) instead of rescanning the document on
 * every keystroke.
 *
 * UTF-8 byte lengths are computed without allocating a string/array, mirroring
 * `EditorBuffer`'s own size accounting (BOM and lone surrogates included).
 */
internal class BufferWindowDocument(var buffer: EditorBuffer) : WindowDocument {

    /** `true` when the cache must be rebuilt (after [buffer] was replaced). */
    private var dirty = true

    private var starts: IntArray? = null

    override val lineCount: Int get() = buffer.lineCount

    override val endsWithNewline: Boolean get() = buffer.endsWithNewline

    override fun lineCharLength(line: Int): Int = buffer.lines[line].length

    override fun lineByteLength(line: Int): Int = utf8Length(buffer.lines[line])

    /** Replaces the buffer and invalidates the offset cache. */
    fun update(newBuffer: EditorBuffer) {
        buffer = newBuffer
        dirty = true
        starts = null
    }

    /** Absolute LF offset of the first char of [line] (clamped to the document). */
    fun lineStartOffset(line: Int): Int {
        if (line <= 0) return 0
        val count = lineCount
        if (line >= count) return documentLength()
        return lineStarts()[line]
    }

    /** Absolute LF offset just past the last char of the document. */
    fun documentLength(): Int {
        if (lineCount == 0) return 0
        val total = lineStarts()[lineCount]
        return total - 1 + if (endsWithNewline) 1 else 0
    }

    /**
     * Document line containing the LF [offset] (clamped to the document).
     *
     * Used to bring the cursor/selection into view: the text field reports
     * window-local offsets, the controller works with lines.
     */
    fun lineOfOffset(offset: Int): Int {
        val count = lineCount
        if (count == 0) return 0
        val clamped = offset.coerceIn(0, documentLength())
        val prefix = lineStarts()
        var low = 0
        var high = count - 1
        while (low < high) {
            val mid = (low + high + 1) / 2
            if (prefix[mid] <= clamped) low = mid else high = mid - 1
        }
        return low
    }

    private fun lineStarts(): IntArray {
        starts?.let { if (!dirty) return it }
        val count = lineCount
        val result = IntArray(count + 1)
        var offset = 0
        for (line in 0 until count) {
            result[line] = offset
            offset += buffer.lines[line].length + 1
        }
        result[count] = offset
        starts = result
        dirty = false
        return result
    }

    /** UTF-8 byte length without allocating (same rules as `EditorBuffer`). */
    private fun utf8Length(text: String): Int {
        var bytes = 0
        var index = 0
        while (index < text.length) {
            val char = text[index]
            when {
                char.code < 0x80 -> bytes += 1
                char.code < 0x800 -> bytes += 2
                char.isHighSurrogate() && index + 1 < text.length &&
                    text[index + 1].isLowSurrogate() -> {
                    bytes += 4
                    index++
                }

                char.isSurrogate() -> bytes += 1 // encoder substitutes '?'
                else -> bytes += 3
            }
            index++
        }
        return bytes
    }
}
