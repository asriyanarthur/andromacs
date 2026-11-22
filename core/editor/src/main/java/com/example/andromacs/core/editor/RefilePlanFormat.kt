package com.example.andromacs.core.editor

/**
 * Pure application of an Emacs `refile/plan` proposal (T-095, ADR-0023).
 *
 * The engine returns a move plan — remove source lines `[rangeStart, rangeEnd)`
 * and insert [text] at the 0-based target [line] — and this function computes
 * the new bytes of BOTH files without any I/O. The engine never writes; the
 * result is handed to `SafSavePipeline.refile` (`RefileCommit`, rollback).
 *
 * Byte-faithful outside the move: BOM, every untouched line's content and its
 * exact separator (LF/CRLF, mixed endings) and each document's final-newline
 * state are preserved. The moved [text] is normalized to the TARGET document's
 * [EditorBuffer.lineEndingStyle] and keeps its trailing blank lines (Org carries
 * the subtree's separator blanks into the target). The only byte added outside
 * the moved text is a terminator for an unterminated last line when inserting at
 * EOF, so the subtree starts on its own line (mirrors `org-refile`'s
 * `(unless (bolp) (newline))`).
 *
 * Coordinates are validated against the loaded buffers; an out-of-range plan is
 * rejected with [IllegalArgumentException] (fault-injection seam, ADR-0023 R10).
 */
object RefilePlanFormat {

    /** The new bytes of both files after the move. */
    data class Applied(val source: ByteArray, val target: ByteArray)

    fun apply(
        sourceBytes: ByteArray,
        targetBytes: ByteArray,
        rangeStart: Int,
        rangeEnd: Int,
        targetLine: Int,
        text: String,
    ): Applied {
        val source = EditorBuffer.fromBytes(sourceBytes)
        val target = EditorBuffer.fromBytes(targetBytes)
        require(rangeStart in 0 until source.lineCount) {
            "rangeStart out of range: $rangeStart (lines=${source.lineCount})"
        }
        require(rangeEnd in (rangeStart + 1)..source.lineCount) {
            "rangeEnd out of range: $rangeEnd (start=$rangeStart, lines=${source.lineCount})"
        }
        require(targetLine in 0..target.lineCount) {
            "targetLine out of range: $targetLine (lines=${target.lineCount})"
        }
        val normalized = text.replace("\r\n", "\n").replace('\r', '\n')
        require(normalized.isNotBlank()) { "Refile text must not be blank" }
        val fragment = if (normalized.endsWith("\n")) normalized else normalized + "\n"
        val ending = target.lineEndingStyle.text
        val fragmentText = fragment.replace("\n", ending)

        // Source: byte-exact removal of the lines [rangeStart, rangeEnd).
        val sourceDocument = source.text()
        val removeStart = lineStartOffset(sourceDocument, rangeStart)
        val removeEnd = lineStartOffset(sourceDocument, rangeEnd)
        val newSource = EditorBuffer.fromText(
            text = sourceDocument.substring(0, removeStart) +
                sourceDocument.substring(removeEnd),
            hadBom = source.hadBom,
        ).toBytes()

        // Target: insertion at the line boundary, preserving trailing blanks.
        val targetDocument = target.text()
        val offset = lineStartOffset(targetDocument, targetLine)
        val separator =
            if (targetLine == target.lineCount && target.lineCount > 0 && !target.endsWithNewline) {
                ending
            } else {
                ""
            }
        val newTarget = EditorBuffer.fromText(
            text = targetDocument.substring(0, offset) + separator + fragmentText +
                targetDocument.substring(offset),
            hadBom = target.hadBom,
        ).toBytes()

        return Applied(source = newSource, target = newTarget)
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