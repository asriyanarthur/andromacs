package com.example.andromacs.core.editor

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Appends one capture entry to an Org inbox (S-005 US-10, T-032).
 *
 * Entry format (decided for capture-lite):
 * ```
 * * 2026-10-29 14:05:33
 * <note text>
 * ```
 * A local timestamp heading keeps entries distinguishable without requiring a
 * title prompt; the note body follows on subsequent lines. Existing inbox
 * content is preserved byte-for-byte (BOM, CRLF, Unicode) except for the
 * appended separator/entry.
 *
 * Appending rules:
 * - empty inbox → heading starts the file;
 * - existing file ends with a newline → one blank line before the heading;
 * - existing file has no final newline → terminate the line, then one blank
 *   line before the heading;
 * - the result always ends with a newline and uses the inbox's line-ending
 *   style (LF for a new/empty file).
 */
object CaptureFormat {

    /** Default capture target relative to the selected folder root. */
    const val INBOX_RELATIVE_PATH: String = "inbox.org"

    private val TIMESTAMP: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.ROOT)

    fun append(
        existingBytes: ByteArray?,
        note: String,
        timestampEpochMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): ByteArray {
        val normalizedNote = note
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .trimEnd()
        require(normalizedNote.isNotBlank()) { "Capture note must not be blank" }

        val heading = TIMESTAMP.format(
            Instant.ofEpochMilli(timestampEpochMillis).atZone(zoneId),
        )
        return appendEntry(existingBytes, heading = heading, body = normalizedNote)
    }

    /**
     * Appends one entry with an explicit heading (T-054 capture templates).
     *
     * The heading is the text after `* `; [body] may be empty (heading-only
     * entry). Existing bytes, BOM, line endings and the final newline follow the
     * same rules as [append].
     */
    fun appendEntry(
        existingBytes: ByteArray?,
        heading: String,
        body: String,
    ): ByteArray {
        val normalizedHeading = heading.replace("\r\n", "\n").replace('\r', '\n').trim()
        require(normalizedHeading.isNotBlank()) { "Capture heading must not be blank" }
        val normalizedBody = body.replace("\r\n", "\n").replace('\r', '\n').trimEnd()

        val existing = existingBytes?.let(EditorBuffer::fromBytes) ?: EditorBuffer.fromText("")
        val ending = existing.lineEndingStyle.text

        val entry = buildString {
            append("* ")
            append(normalizedHeading)
            append(ending)
            if (normalizedBody.isNotEmpty()) {
                for (line in normalizedBody.split('\n')) {
                    append(line)
                    append(ending)
                }
            }
        }

        val prefix = existing.text()
        val separator = when {
            prefix.isEmpty() -> ""
            existing.endsWithNewline -> ending
            else -> ending + ending
        }

        return EditorBuffer.fromText(
            text = prefix + separator + entry,
            hadBom = existing.hadBom,
        ).toBytes()
    }

    /**
     * Inserts a rendered capture [fragment] at a 0-based [line] boundary
     * (T-094, ADR-0023): the fragment becomes new lines starting at [line];
     * `line == lineCount` appends at end of file. Used to apply the engine's
     * `capture/render` proposal through the save pipeline.
     *
     * Byte-faithful outside the insertion: BOM, every untouched line's content
     * and its exact separator (LF/CRLF, mixed endings) and the document's final
     * newline state are preserved. The fragment itself is normalized to the
     * document's [EditorBuffer.lineEndingStyle] and always terminates with a
     * newline (a complete entry). The only byte added outside the fragment is a
     * terminator for an unterminated last line when appending at EOF, so the
     * fragment starts on its own line rather than merging into the last one.
     *
     * [line] is clamped to `[0, lineCount]`. A blank fragment is rejected.
     */
    fun insertAtLine(
        existingBytes: ByteArray?,
        line: Int,
        fragment: String,
    ): ByteArray {
        val buffer = existingBytes?.let(EditorBuffer::fromBytes) ?: EditorBuffer.fromText("")
        val ending = buffer.lineEndingStyle.text
        val normalized = fragment.replace("\r\n", "\n").replace('\r', '\n').trimEnd('\n')
        require(normalized.isNotBlank()) { "Capture fragment must not be blank" }
        val fragmentText = normalized.split('\n').joinToString(ending) + ending

        val at = line.coerceIn(0, buffer.lineCount)
        val document = buffer.text()
        val offset = lineStartOffset(document, at)
        val before = document.substring(0, offset)
        val after = document.substring(offset)
        // Appending at EOF onto an unterminated last line: terminate it first.
        val separator =
            if (at == buffer.lineCount && buffer.lineCount > 0 && !buffer.endsWithNewline) {
                ending
            } else {
                ""
            }
        return EditorBuffer.fromText(
            text = before + separator + fragmentText + after,
            hadBom = buffer.hadBom,
        ).toBytes()
    }

    /** Char offset where 0-based [line] starts (right after the line-th '\n'). */
    private fun lineStartOffset(document: String, line: Int): Int {
        if (line == 0) return 0
        var seen = 0
        for (index in document.indices) {
            if (document[index] == '\n') {
                seen++
                if (seen == line) return index + 1
            }
        }
        return document.length
    }
}
