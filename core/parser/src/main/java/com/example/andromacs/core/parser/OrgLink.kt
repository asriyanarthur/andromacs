package com.example.andromacs.core.parser

/**
 * One Org link found in text (S-009 FR-4, T-053).
 *
 * @property raw full source text `[[target]]` / `[[target][description]]`
 * @property scheme lower-cased scheme (`file`, `id`, `https`, …) or `null` for
 *   a link without a scheme (v1: an internal headline reference)
 * @property target text after the scheme, e.g. `notes/a.org::12`, `*Heading`,
 *   `//example.com/page`
 * @property description bracketed description, or `null`
 * @property start inclusive offset of `[[` in the parsed text
 * @property end exclusive offset just after `]]`
 */
data class OrgLink(
    val raw: String,
    val scheme: String?,
    val target: String,
    val description: String?,
    val start: Int,
    val end: Int,
) {
    /** Text to render for the link (description, else the target). */
    val displayText: String get() = description ?: target

    /** `http:`/`https:`/`mailto:`/custom schemes — never opened by the app. */
    val isExternal: Boolean get() = scheme != null && scheme != "file" && scheme != "id"
}

/**
 * Parser for `[[target][description]]` / `[[target]]` (T-053).
 *
 * v1 rules:
 * - the target ends at the first `]]`; nested brackets are not supported and a
 *   target containing `[` is rejected as malformed;
 * - `][` splits target and description; the description may contain spaces;
 * - an empty target or an unterminated `[[` is ignored; parsing continues after
 *   the rejected bracket pair;
 * - links may appear anywhere in the text; positions are offsets into it;
 * - escaped brackets (`\[`) are not interpreted — Org markup is treated as
 *   plain text elsewhere (docs/08).
 */
object OrgLinkParser {

    private val SCHEME = Regex("""^([A-Za-z][A-Za-z0-9+.\-]*):(.*)$""", RegexOption.DOT_MATCHES_ALL)

    fun parse(text: String): List<OrgLink> {
        val links = mutableListOf<OrgLink>()
        var index = 0
        while (index < text.length) {
            val open = text.indexOf("[[", index)
            if (open < 0) break
            val close = text.indexOf("]]", open + 2)
            if (close < 0) break

            val body = text.substring(open + 2, close)
            val separator = body.indexOf("][")
            val target = if (separator >= 0) body.substring(0, separator) else body
            val description = if (separator >= 0) {
                body.substring(separator + 2).ifEmpty { null }
            } else {
                null
            }
            // Nested/extra brackets are not supported; skip this candidate.
            if ('[' in target || ']' in target ||
                description?.let { it.contains('[') || it.contains(']') } == true
            ) {
                index = close + 2
                continue
            }

            if (target.isNotEmpty()) {
                val scheme = SCHEME.find(target)?.let { match ->
                    match.groupValues[1].lowercase() to match.groupValues[2]
                }
                links += OrgLink(
                    raw = text.substring(open, close + 2),
                    scheme = scheme?.first,
                    target = scheme?.second ?: target,
                    description = description,
                    start = open,
                    end = close + 2,
                )
            }
            index = close + 2
        }
        return links
    }
}
