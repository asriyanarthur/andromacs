package com.example.andromacs.core.parser

/**
 * Stable anchor of a focused outline subtree (S-017 FR-2, amend S-012 FR-6).
 *
 * A raw `startLine` does not survive a document reload: lines shift and the
 * line may point at a different headline (or at none). The anchor therefore
 * keeps the headline identity ([title] + [level]) and the line as a **hint**.
 * It is re-resolved against the parsed tree on every load: an exact
 * `startLine`+`title`+`level` match wins, otherwise the closest headline with
 * the same [title] and [level] is taken, otherwise the focus is dropped.
 *
 * @property title headline title as parsed (without TODO/priority/tags)
 * @property level 1-based headline level
 * @property startLine 0-based line where the headline was last seen (hint)
 */
data class OutlineFocus(
    val title: String,
    val level: Int,
    val startLine: Int,
)

/**
 * Pure resolution of [focus] against the parsed [roots] (S-017 FR-2, T-100).
 *
 * Order (deterministic):
 * 1. exact match by `startLine` **and** `title` **and** `level`;
 * 2. otherwise the headline with the same [OutlineFocus.level] and
 *    [OutlineFocus.title] whose `startLine` is closest to
 *    [OutlineFocus.startLine]; equal distances keep the first in tree order;
 * 3. otherwise `null` — the anchor cannot be resolved and the focus is dropped.
 *
 * The returned headline carries both `startLine` and the exclusive `endLine` of
 * the focused subtree. The input tree is never mutated.
 */
fun resolveFocus(roots: List<Headline>, focus: OutlineFocus): Headline? {
    val headlines = flatten(roots)
    val exact = headlines.firstOrNull { headline ->
        headline.startLine == focus.startLine &&
            headline.title == focus.title &&
            headline.level == focus.level
    }
    if (exact != null) return exact

    var best: Headline? = null
    var bestDistance = Int.MAX_VALUE
    for (headline in headlines) {
        if (headline.title != focus.title || headline.level != focus.level) continue
        val distance = kotlin.math.abs(headline.startLine - focus.startLine)
        if (distance < bestDistance) {
            best = headline
            bestDistance = distance
        }
    }
    return best
}

private fun flatten(headlines: List<Headline>): List<Headline> {
    val result = ArrayList<Headline>()
    fun visit(headline: Headline) {
        result += headline
        headline.children.forEach(::visit)
    }
    headlines.forEach(::visit)
    return result
}
