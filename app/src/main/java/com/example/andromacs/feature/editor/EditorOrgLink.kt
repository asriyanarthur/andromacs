package com.example.andromacs.feature.editor

import com.example.andromacs.core.parser.Headline
import com.example.andromacs.core.parser.OrgDocument
import com.example.andromacs.core.parser.OrgLink
import com.example.andromacs.core.parser.OrgLinkParser

/**
 * What `org-open-at-point` resolved to (T-388, S-066 FR-6). The view model
 * answers from the live buffer; the screen decides what a target means for
 * navigation — it owns the routes, the view model owns the text.
 */
sealed interface OrgOpenTarget {

    /** A headline of the current buffer: an in-place jump, the live buffer stays. */
    data class Local(val line: Int) : OrgOpenTarget

    /** Another file of the mirror; [line] is 0-based or `null` (open at the top). */
    data class File(val path: String, val line: Int?) : OrgOpenTarget

    /** The caret line has no link under the caret. */
    data object NoLink : OrgOpenTarget

    /** The link names a headline the current file does not have. */
    data object HeadingNotFound : OrgOpenTarget

    /** `id:` link whose headline the index does not know (or a stale index). */
    data object IdNotFound : OrgOpenTarget

    /** `http(s):`, `mailto:` and any unknown scheme — shown and copied, never opened. */
    data class External(val url: String) : OrgOpenTarget

    data object Invalid : OrgOpenTarget
}

/**
 * Pure link lookup of the editor buffer (T-388). No I/O, no parser call:
 * the caller hands in the one line under the caret and the parse it already
 * holds, so nothing here can block the field.
 */
internal object EditorOrgLink {

    /** The link of [lineText] that contains the 0-based [column], or `null`. */
    fun at(lineText: String, column: Int): OrgLink? {
        if (column < 0) return null
        return OrgLinkParser.parse(lineText).firstOrNull { column >= it.start && column < it.end }
    }

    /**
     * 0-based line of the first headline whose title is [heading] — exactly,
     * else ignoring case (the pre-cutover outline rule, T-053); `null` when
     * the tree has no such headline.
     */
    fun headlineLine(document: OrgDocument, heading: String): Int? {
        val normalized = heading.trim()
        if (normalized.isEmpty()) return null

        fun walk(headlines: List<Headline>, ignoreCase: Boolean): Int? {
            for (headline in headlines) {
                if (headline.title.equals(normalized, ignoreCase = ignoreCase)) return headline.startLine
                walk(headline.children, ignoreCase)?.let { return it }
            }
            return null
        }

        return walk(document.roots, ignoreCase = false) ?: walk(document.roots, ignoreCase = true)
    }
}

/**
 * The screen-side half of `org-open-at-point` (T-388): one parameter through
 * the composable layers. The view model resolves from the live buffer, the
 * screen owns what a target means for navigation.
 */
class OrgLinkBinding(
    /** The link under the absolute point and what it resolves to (VM). */
    val resolve: suspend (Int) -> OrgOpenTarget,
    /** In-place jump inside the live buffer; the reveal policy shows a hidden target. */
    val jumpToLine: (Int) -> Unit,
    /** Navigation to another file of the mirror; `null` — the command explains instead. */
    val openFile: ((path: String, startLine: Int?) -> Unit)?,
)

/** What the link dialog of the editor explains (T-388; the pre-cutover outline dialog). */
internal data class EditorLinkMessage(
    val text: String,
    /** Address offered for copying — external links are never opened (ADR-0010). */
    val copyText: String? = null,
)
