package com.example.andromacs.feature.editor

import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.parser.OrgTodoKeywords
import com.example.andromacs.core.parser.TodoKeywordSet

private val TODO_DIRECTIVE_PREFIXES = listOf("#+TODO:", "#+SEQ_TODO:", "#+TYP_TODO:")

/**
 * The effective TODO keyword set of the editor buffer (T-232, S-021 FR-7
 * ред. M50): the first `#+TODO:`/`#+SEQ_TODO:`/`#+TYP_TODO:` directive line
 * with usable keywords wins over the app [fallback]; a directive the file
 * does not have leaves the fallback in place.
 *
 * Reads the buffer lines directly — no document serialization: the directive
 * may sit outside the visible window (S-029), and the windowed editor must not
 * build the whole text for the faces. Since T-393 it does not walk the lines
 * either: the buffer looks for the few lines that start like a directive, so a
 * file without one (the owner's `home.org`) costs one pass over the text
 * instead of a materialized line per line of the document.
 */
internal fun effectiveTodoKeywords(buffer: EditorBuffer, fallback: TodoKeywordSet): TodoKeywordSet {
    var first: Pair<Int, TodoKeywordSet>? = null
    for (prefix in TODO_DIRECTIVE_PREFIXES) {
        val found = buffer.firstLinePrefixed(prefix) { line, text ->
            OrgTodoKeywords.keywordSetFromLine(text)?.let { line to it }
        }
        val current = first
        if (found != null && (current == null || found.first < current.first)) first = found
    }
    return first?.second ?: fallback
}
