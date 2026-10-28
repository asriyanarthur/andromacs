package com.example.andromacs.core.io

import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

private const val MAX_BASE_BYTES = 200

private val CONFLICT_TIMESTAMP: DateTimeFormatter = DateTimeFormatter
    .ofPattern("yyyyMMdd'T'HHmmss.SSS'Z'", Locale.ROOT)
    .withZone(ZoneOffset.UTC)

/**
 * Generates the name for a conflict copy (S-003, T-019 AC-2; write flow M4).
 *
 * Format: `<base>.conflict-<UTC timestamp>.org`, for example
 * `todo.conflict-20231114T221320.000Z.org`.
 *
 * - a trailing `.org` (case-insensitive) is replaced, other dots stay part of
 *   the base (`a.b.org` → `a.b.conflict-…org`);
 * - only the last path segment is used (the call returns a file **name**);
 * - the timestamp is fixed-width UTC with milliseconds, so lexicographic order
 *   equals chronological order and the name is locale-independent;
 * - the base is truncated to [MAX_BASE_BYTES] UTF-8 bytes so the result stays
 *   below the 255-byte file-name limit on common filesystems.
 *
 * The function is pure; the actual copy/rename is M4.
 *
 * @param attempt `0` for the normal name; positive values append `-1`, `-2`…
 *   before `.org` when an earlier candidate already exists (T-030 collision
 *   policy: never overwrite an existing conflict copy).
 */
fun conflictCopyName(
    originalName: String,
    timestampEpochMillis: Long,
    attempt: Int = 0,
): String {
    require(originalName.isNotBlank()) { "originalName must not be blank" }
    require(attempt >= 0) { "attempt must be >= 0: $attempt" }

    val fileName = originalName
        .substringAfterLast('/')
        .substringAfterLast('\\')
    require(fileName.isNotBlank()) { "originalName must not be blank" }

    val withoutOrg = if (fileName.endsWith(".org", ignoreCase = true)) {
        fileName.dropLast(4)
    } else {
        fileName
    }
    val base = truncateUtf8(withoutOrg.ifBlank { "file" }, MAX_BASE_BYTES)
    val timestamp = CONFLICT_TIMESTAMP.format(Instant.ofEpochMilli(timestampEpochMillis))
    val suffix = if (attempt == 0) "" else "-$attempt"
    return "$base.conflict-$timestamp$suffix.org"
}

private fun truncateUtf8(value: String, maxBytes: Int): String {
    if (value.toByteArray(Charsets.UTF_8).size <= maxBytes) return value

    val builder = StringBuilder()
    var bytes = 0
    var index = 0
    while (index < value.length) {
        val codePoint = value.codePointAt(index)
        val charCount = Character.charCount(codePoint)
        val piece = value.substring(index, index + charCount)
        val pieceBytes = piece.toByteArray(Charsets.UTF_8).size
        if (bytes + pieceBytes > maxBytes) break
        builder.append(piece)
        bytes += pieceBytes
        index += charCount
    }
    return builder.toString()
}
