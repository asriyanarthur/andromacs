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
}
