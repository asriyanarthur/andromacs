package com.example.andromacs.feature.editor

import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.editor.WindowDocument

/**
 * [WindowDocument] adapter over an immutable [EditorBuffer] (S-029, T-159).
 *
 * [EditWindowController][com.example.andromacs.core.editor.EditWindowController]
 * is a pure-JVM policy class and only needs line counts, per-line
 * character/byte lengths and the LF offsets of line starts. The buffer answers
 * all of it without materializing a line (T-393): a large document costs the
 * window policy no pass over its lines, neither here nor in a rebuilt cache.
 *
 * UTF-8 byte lengths follow `EditorBuffer`'s own size accounting (BOM and lone
 * surrogates included).
 */
internal class BufferWindowDocument(var buffer: EditorBuffer) : WindowDocument {

    override val lineCount: Int get() = buffer.lineCount

    override val endsWithNewline: Boolean get() = buffer.endsWithNewline

    override fun lineCharLength(line: Int): Int = buffer.lineLength(line)

    override fun lineByteLength(line: Int): Int = buffer.lineByteLength(line)

    override fun lineStartOffset(line: Int): Int = buffer.lineStartOffset(line)


    /** Replaces the buffer; the answers follow it at once. */
    fun update(newBuffer: EditorBuffer) {
        buffer = newBuffer
    }

    /** Absolute LF offset just past the last char of the document. */
    fun documentLength(): Int = buffer.editableLength

    /** Document line containing the LF [offset] (clamped to the document). */
    fun lineOfOffset(offset: Int): Int = buffer.lineOfOffset(offset)
}
