package com.example.andromacs.core.parser

/**
 * The list of tags that are **not inherited** by child headlines during
 * search — Emacs' `org-tags-exclude-from-inheritance` (S-054 FR-1, T-297).
 *
 * Org inherits the tags of a parent headline to its children when it matches
 * headlines (`org-map-entries`); the tags listed here are the exception: they
 * are not passed down. The default mirrors Org (`ARCHIVE`).
 *
 * The on-device format is the Emacs one: the tags separated by whitespace:
 *
 * ```
 * ARCHIVE project
 * ```
 *
 * - tags are case-sensitive (`archive` and `ARCHIVE` are different tags);
 * - duplicates are collapsed keeping the first occurrence;
 * - the empty string is a **valid** value: an empty list, nothing is excluded
 *   (Org `nil`) — unlike [TodoKeywordSpec], where an empty string means
 *   "use the default".
 */
object OrgTagsExclusion {

    /** The Org default (S-054 FR-1): `ARCHIVE` is not inherited. */
    val DEFAULT: List<String> = listOf("ARCHIVE")

    /** Maximum length of the setting string (defensive bound). */
    const val MAX_LENGTH: Int = 200

    /** Org's `org-tag-re`: letters (Cyrillic included), digits, `_@#%`. */
    private val TAG = Regex("""^[\p{L}\p{N}_@#%]+$""")

    private val WHITESPACE = Regex("""\s+""")

    /**
     * `true` when [tag] is a valid Org tag: non-empty, no `:`, no whitespace,
     * no MATCH operators (`+ - | { }` …) — see [TAG].
     */
    fun isValidTag(tag: String): Boolean = TAG.matches(tag)

    /**
     * Parses [text] into an ordered tag list.
     *
     * A blank string is [TagsExclusionParseResult.Ok] with an empty list (an
     * empty exclusion list is meaningful in Org); invalid characters are
     * [TagsExclusionError.INVALID_CHAR]; an over-long string is
     * [TagsExclusionError.TOO_LONG]. Duplicates are collapsed, keeping the
     * first occurrence.
     */
    fun parse(text: String): TagsExclusionParseResult {
        if (text.length > MAX_LENGTH) {
            return TagsExclusionParseResult.Error(TagsExclusionError.TOO_LONG)
        }
        val trimmed = text.trim()
        if (trimmed.isEmpty()) {
            return TagsExclusionParseResult.Ok(emptyList())
        }
        val tags = mutableListOf<String>()
        for (token in trimmed.split(WHITESPACE)) {
            if (token.isEmpty()) continue
            if (!isValidTag(token)) {
                return TagsExclusionParseResult.Error(TagsExclusionError.INVALID_CHAR)
            }
            if (token !in tags) tags += token
        }
        return TagsExclusionParseResult.Ok(tags)
    }

    /**
     * The effective exclusion list of a stored setting (S-054 FR-2):
     *
     * - `null` (no key) → [DEFAULT] (`ARCHIVE`);
     * - blank (an empty string saved by the user) → an empty list;
     * - otherwise the parsed list; an invalid stored value falls back to
     *   [DEFAULT] (defensive, like [TodoKeywordSpec.fromTextOrDefault]).
     */
    fun fromStorageOrDefault(text: String?): List<String> {
        if (text == null) return DEFAULT
        if (text.isBlank()) return emptyList()
        return when (val result = parse(text)) {
            is TagsExclusionParseResult.Ok -> result.tags
            is TagsExclusionParseResult.Error -> DEFAULT
        }
    }

    /** The canonical text of [tags]: `ARCHIVE project` (empty list → `""`). */
    fun format(tags: List<String>): String = tags.joinToString(" ")
}

/** Why a tag exclusion string could not be parsed (S-054 FR-1). */
enum class TagsExclusionError {
    /** A tag contains a forbidden character (`:`, whitespace, `+`, `|`, …). */
    INVALID_CHAR,

    /** The string is longer than [OrgTagsExclusion.MAX_LENGTH]. */
    TOO_LONG,
}

/** The result of parsing a tag exclusion string (S-054 FR-1). */
sealed interface TagsExclusionParseResult {

    /** The parsed tag list (possibly empty). */
    data class Ok(val tags: List<String>) : TagsExclusionParseResult

    /** The string is invalid; [reason] explains why. */
    data class Error(val reason: TagsExclusionError) : TagsExclusionParseResult
}
