package com.example.andromacs.core.editor

/**
 * Headline target for a TODO keyword edit (S-037 FR-T3, T-203).
 *
 * [startLine] is the headline line (0-based); [currentKeyword] is the keyword
 * the parser saw on that line, `null` when the headline has none. The target
 * carries no `endLine`: only the heading line is touched.
 */
data class TodoTarget(
    val startLine: Int,
    val currentKeyword: String?,
)

sealed interface TodoEditResult {

    data class Success(val buffer: EditorBuffer) : TodoEditResult

    /** [TodoTarget.startLine] is outside the buffer, or the line is not a `*` headline. */
    data object HeadlineMissing : TodoEditResult

    /** [TodoTarget.currentKeyword] is set but is not the token after the stars. */
    data object MalformedHeadline : TodoEditResult
}

/**
 * Pure editing of the TODO keyword in a headline line (S-037 FR-T3, T-203).
 *
 * Org order is `** KEYWORD [#A] Title :tags:` — stars, keyword, priority,
 * title, tags. Only the keyword slot changes:
 * - `currentKeyword` set, `nextKeyword` set → replacement in place (the file
 *   spelling becomes [TodoKeywordEdit.apply]'s `nextKeyword`);
 * - `currentKeyword == null`, `nextKeyword` set → insertion right after the
 *   stars' whitespace, i.e. **before** a priority cookie when present;
 * - `nextKeyword == null` → the keyword and its following whitespace are
 *   removed, so no double space is left behind (`** TODO Title` →
 *   `** Title`).
 *
 * The rest of the document stays byte-for-byte identical: the buffer edit is
 * a single [EditorBuffer.replaceLine], which keeps every other line's bytes and
 * the original line separators (CRLF/LF, final newline, BOM).
 *
 * Matching of `currentKeyword` is case-insensitive (as the rest of the model);
 * the keyword is a whitespace-delimited token, so `TODOLIST` is never taken for
 * `TODO`.
 */
object TodoKeywordEdit {

    /**
     * Applies [nextKeyword] to the headline at [target].
     *
     * @param target line and the keyword the parser saw on it
     * @param nextKeyword keyword to write, or `null` to remove the keyword
     */
    fun apply(
        buffer: EditorBuffer,
        target: TodoTarget,
        nextKeyword: String?,
    ): TodoEditResult {
        if (target.startLine !in 0 until buffer.lineCount) return TodoEditResult.HeadlineMissing

        val line = buffer[target.startLine]
        val starsEnd = line.indexOfFirst { char -> char != '*' }
        val stars = if (starsEnd < 0) line.length else starsEnd
        if (stars == 0) return TodoEditResult.HeadlineMissing // not a headline

        var tokenStart = stars
        while (tokenStart < line.length &&
            (line[tokenStart] == ' ' || line[tokenStart] == '\t')
        ) {
            tokenStart++
        }
        var tokenEnd = tokenStart
        while (tokenEnd < line.length &&
            line[tokenEnd] != ' ' && line[tokenEnd] != '\t'
        ) {
            tokenEnd++
        }

        val current = target.currentKeyword
        val starsPrefix = line.substring(0, stars)
        val gap = line.substring(stars, tokenStart)
        val updated = when {
            current == null -> insert(line, starsPrefix, gap, tokenStart, nextKeyword ?: return noChange(buffer))
            equalsKeyword(line.substring(tokenStart, tokenEnd), current) ->
                if (nextKeyword == null) {
                    remove(line, starsPrefix, tokenEnd)
                } else {
                    line.substring(0, tokenStart) + nextKeyword +
                        line.substring(tokenEnd)
                }

            else -> return TodoEditResult.MalformedHeadline
        }
        return TodoEditResult.Success(
            if (updated == line) buffer else buffer.replaceLine(target.startLine, updated),
        )
    }

    /** `nextKeyword + " "` after the stars' whitespace, before priority/title. */
    private fun insert(
        line: String,
        starsPrefix: String,
        gap: String,
        tokenStart: Int,
        nextKeyword: String,
    ): String {
        val hasTail = tokenStart < line.length
        val separator = when {
            gap.isEmpty() -> " "
            else -> ""
        }
        val suffix = if (hasTail) " " else ""
        return starsPrefix + gap + separator + nextKeyword + suffix + line.substring(tokenStart)
    }

    /**
     * Drops the keyword and the whitespace that separated it from the title.
     *
     * The heading keeps one space between the stars and the remaining text, so
     * `** TODO Title` → `** Title` and no double space can appear.
     */
    private fun remove(line: String, starsPrefix: String, tokenEnd: Int): String {
        var rest = tokenEnd
        while (rest < line.length && (line[rest] == ' ' || line[rest] == '\t')) rest++
        val tail = line.substring(rest)
        return if (tail.isEmpty()) starsPrefix else "$starsPrefix $tail"
    }

    private fun equalsKeyword(token: String, keyword: String): Boolean {
        val expected = keyword.trim()
        if (expected.isEmpty() || token.length != expected.length) return false
        return token.equals(expected, ignoreCase = true)
    }

    /** No-op request (`currentKeyword == null` and `nextKeyword == null`). */
    private fun noChange(buffer: EditorBuffer): TodoEditResult =
        TodoEditResult.Success(buffer)
}
