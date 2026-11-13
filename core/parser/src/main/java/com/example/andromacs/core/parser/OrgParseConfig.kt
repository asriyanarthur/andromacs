package com.example.andromacs.core.parser

/**
 * Parser configuration for the local Org parser v1 (S-004 FR-1).
 *
 * @property todoKeywords ordered keyword list; the **first token** of a
 *   headline is treated as a TODO keyword only when it matches one of these
 *   entries exactly (case-sensitive, like Org). Defaults to
 *   [DEFAULT_TODO_KEYWORDS]. A file's `#+TODO:` line can be read with
 *   [OrgTodoKeywords.fromLine] / [OrgTodoKeywords.fromLines] and passed here.
 */
data class OrgParseConfig(
    val todoKeywords: List<String> = DEFAULT_TODO_KEYWORDS,
) {
    init {
        require(todoKeywords.none(String::isBlank)) {
            "TODO keywords must not be blank: $todoKeywords"
        }
        require(todoKeywords.none { keyword -> keyword.any(Char::isWhitespace) }) {
            "TODO keywords must not contain whitespace: $todoKeywords"
        }
    }

    companion object {
        /** v1 default keyword set; files may override it with `#+TODO:`. */
        val DEFAULT_TODO_KEYWORDS: List<String> = listOf("TODO", "DONE", "NEXT", "WAITING")

        /** Default configuration: [DEFAULT_TODO_KEYWORDS] and no other options. */
        val DEFAULT: OrgParseConfig = OrgParseConfig()
    }
}

/**
 * Reads TODO keyword lists from `#+TODO:` / `#+SEQ_TODO:` / `#+TYP_TODO:` lines
 * (S-004, T-021; S-021 FR-4 adds the keyword **set** of a directive).
 * Only the list is parsed - no workflow/state semantics.
 *
 * Supported extras, all optional and ignored after parsing:
 * - fast-access suffixes `TODO(t)`, `DONE(d!)`, `WAITING(w@/!)`;
 * - the `|` separator between active and done keywords;
 * - case-insensitive directive names (`#+todo:` is valid in Org).
 */
object OrgTodoKeywords {

    private val TODO_DIRECTIVE = Regex(
        pattern = """^\s*#\+(?:TODO|SEQ_TODO|TYP_TODO):(.*)$""",
        option = RegexOption.IGNORE_CASE,
    )

    private val FAST_KEY_SUFFIX = Regex("""\([^)]*\)$""")

    /**
     * @return keywords from a TODO keyword directive line, or `null` when the
     *   line is not such a directive (for example a body line or `#+TITLE:`).
     *   An empty directive yields an empty list.
     */
    fun fromLine(line: String): List<String>? {
        val body = TODO_DIRECTIVE.matchEntire(line)?.groupValues?.get(1) ?: return null
        return body
            .split(WHITESPACE)
            .asSequence()
            .map { token -> FAST_KEY_SUFFIX.replace(token, "") }
            .filter { token -> token.isNotEmpty() && token != "|" }
            .toList()
    }

    /**
     * First TODO directive in [lines], or `null` when the document has none.
     * Useful for building an [OrgParseConfig] before parsing a file (T-024).
     */
    fun fromLines(lines: Iterable<String>): List<String>? =
        lines.firstNotNullOfOrNull(::fromLine)

    /**
     * The keyword set of a TODO keyword directive line (S-021 FR-4).
     *
     * The `|` separator splits the active keywords from the done ones; without
     * it every keyword is active (as in Org). Fast-access suffixes are
     * dropped.
     *
     * @return the set, or `null` when the line is not a directive or the
     *   directive carries no usable keywords (an empty directive must not
     *   silently disable the keywords of the file).
     */
    fun keywordSetFromLine(line: String): TodoKeywordSet? {
        val body = TODO_DIRECTIVE.matchEntire(line)?.groupValues?.get(1) ?: return null
        return when (val parsed = TodoKeywordSpec.parse(body)) {
            is TodoKeywordParseResult.Ok -> parsed.keywords
            is TodoKeywordParseResult.Error -> null
        }
    }

    /**
     * The keyword set a document is parsed with (S-021 FR-4): the file's own
     * `#+TODO:` line wins over the configured set; without a directive the
     * configured set applies.
     */
    fun effectiveSet(text: String, configured: TodoKeywordSet): TodoKeywordSet {
        val directive = text.lineSequence()
            .firstNotNullOfOrNull { line -> keywordSetFromLine(line) }
        return directive ?: configured
    }

    private val WHITESPACE = Regex("""\s+""")
}
