package com.example.andromacs.core.parser

/**
 * What a line can be in the document parser's TEXT mode (S-014 §5.1, T-078).
 *
 * The four line parsers are mutually exclusive by their **first meaningful
 * character**: a headline starts with `*`, a src block with `#+`, a drawer with
 * `:` and a planning line with a keyword. A line can therefore match at most
 * one of them, and the kind below is enough to route the line.
 */
internal enum class TextKind {

    /** `*` at the start of the line — maybe a headline. */
    HEADLINE,

    /** `#+…` — maybe the opening of a `#+BEGIN_SRC` block. */
    SRC_BLOCK,

    /** `:…` — maybe a drawer (`:PROPERTIES:`, `:LOGBOOK:`, …). */
    DRAWER,

    /** `SCHEDULED:` / `DEADLINE:` / `CLOSED:` — maybe a planning line. */
    PLANNING,

    /** Ordinary text: no line parser can match it. */
    PLAIN,
}

/**
 * Strategy that routes a line to the parser which can match it.
 *
 * The production implementation is [FastPath] — a cheap dispatch by the first
 * meaningful character. The interface exists so that tests can plug in the
 * pre-T-078 behaviour (try every parser on every line) and prove that the fast
 * path yields **the same document** (S-014 AC-1).
 */
internal interface TextDispatch {

    /** Decides which line parser may match [line] in TEXT mode. */
    fun classify(line: String, config: OrgParseConfig): TextKind

    /** `true` when [line] may close a `#+BEGIN_SRC` block. */
    fun mayCloseSrcBlock(line: String): Boolean

    /** `true` when [line] may close a drawer (`:END:`). */
    fun mayCloseDrawer(line: String): Boolean
}

/**
 * Cheap dispatch of a line to the parser that can match it (S-014 §5.1, T-078).
 *
 * Before T-078 the document parser ran four regex-based helpers on **every**
 * line (`SrcBlockParser.parseOpen`, `DrawerParser.openName`,
 * `DrawerParser.isClose`, `PlanningParser.parse`), although only lines that
 * start with `#`, `:` or a planning keyword can ever match. On ART those
 * "blind" calls were 75–80 % of the parse time (S-014 §1.2).
 *
 * This object replaces them with a scan of the first meaningful character:
 * - `*` → a headline (the headline parser already exits early otherwise);
 * - `#` → a src block, but only when `#+` follows;
 * - `:` → a drawer;
 * - a letter → a planning line, but only when the line starts with
 *   `SCHEDULED:` / `DEADLINE:` / `CLOSED:` — the comparison is
 *   **case-insensitive**, because planning keywords are case-insensitive
 *   (`scheduled:` is a valid planning line, see [PlanningParser]);
 * - anything else → ordinary text, no parser is called at all.
 *
 * The whitespace set is exactly the one the regular expressions use (`\s`:
 * space, tab, newline, vertical tab, form feed, carriage return). The wider
 * `Character.isWhitespace` set must not be used here: it would let the dispatch
 * skip a character the regexes do not skip, and a real match could be lost.
 *
 * A leading BOM is skipped as well, because [HeadlineParser] ignores it; the
 * regex-based parsers do not skip it, so a BOM-prefixed line never matches them
 * anyway.
 */
internal object FastPath : TextDispatch {

    /** Byte-order mark; [HeadlineParser] ignores it at the start of a line. */
    private const val BOM = '\uFEFF'

    /** Planning keywords, as written by Org (upper case). */
    private val PLANNING_KEYWORDS = arrayOf("SCHEDULED", "DEADLINE", "CLOSED")

    override fun classify(line: String, config: OrgParseConfig): TextKind {
        val index = firstMeaningfulIndex(line)
        if (index < 0) return TextKind.PLAIN
        return when (line[index]) {
            '*' -> TextKind.HEADLINE
            '#' -> if (hasSrcPrefix(line, index)) TextKind.SRC_BLOCK else TextKind.PLAIN
            ':' -> TextKind.DRAWER
            else -> if (hasPlanningPrefix(line, index)) TextKind.PLANNING else TextKind.PLAIN
        }
    }

    override fun mayCloseSrcBlock(line: String): Boolean {
        val index = firstMeaningfulIndex(line)
        return index >= 0 && hasSrcPrefix(line, index)
    }

    override fun mayCloseDrawer(line: String): Boolean {
        val index = firstMeaningfulIndex(line)
        return index >= 0 && line[index] == ':'
    }

    /**
     * Index of the first character that is neither whitespace nor a leading BOM,
     * or `-1` when the line holds nothing else.
     */
    private fun firstMeaningfulIndex(line: String): Int {
        var index = 0
        if (index < line.length && line[index] == BOM) index++
        while (index < line.length && isRegexWhitespace(line[index])) index++
        return if (index < line.length) index else -1
    }

    /** `true` for the characters `\s` matches in a regular expression. */
    private fun isRegexWhitespace(char: Char): Boolean = when (char) {
        ' ', '\t', '\n', '\u000B', '\u000C', '\r' -> true
        else -> false
    }

    /** `true` when `#+` follows at [index] — the prefix every src line has. */
    private fun hasSrcPrefix(line: String, index: Int): Boolean =
        index + 1 < line.length && line[index] == '#' && line[index + 1] == '+'

    /**
     * `true` when a planning keyword (case-insensitively) and its colon follow
     * at [index].
     */
    private fun hasPlanningPrefix(line: String, index: Int): Boolean {
        for (keyword in PLANNING_KEYWORDS) {
            if (!matchesIgnoreCase(line, index, keyword)) continue
            val colon = index + keyword.length
            if (colon < line.length && line[colon] == ':') return true
        }
        return false
    }

    /**
     * ASCII-only case-insensitive comparison, matching the semantics of
     * `RegexOption.IGNORE_CASE` (Unicode folding is off by default).
     */
    private fun matchesIgnoreCase(line: String, index: Int, keyword: String): Boolean {
        if (index + keyword.length > line.length) return false
        for (offset in keyword.indices) {
            val actual = line[index + offset]
            val expected = keyword[offset]
            if (actual != expected && actual != expected + ASCII_CASE_OFFSET) return false
        }
        return true
    }

    /** Distance between an ASCII upper-case letter and its lower-case twin. */
    private const val ASCII_CASE_OFFSET = 32
}
