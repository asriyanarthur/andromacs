package com.example.andromacs.core.parser

import java.util.Locale

/**
 * The set of TODO keywords of the app: **active** and **done** ones
 * (S-021 FR-1, T-117).
 *
 * The model mirrors Emacs' `org-todo-keywords`: keywords before the `|`
 * separator are active, keywords after it are done (closed). A done keyword
 * means "this task is finished" — the agenda drops such headlines and the UI
 * paints the same badge as for `DONE`.
 *
 * @property active ordered active keywords (`TODO`, `NEXT`, `WAITING`, …)
 * @property done ordered done keywords (`DONE`, `CANCELLED`, …)
 *
 * Keywords are matched **case-insensitively** here (the parser itself matches
 * exactly, like Org — see [OrgParseConfig]).
 */
data class TodoKeywordSet(
    val active: List<String>,
    val done: List<String>,
) {
    init {
        require(active.none(String::isBlank)) {
            "Active TODO keywords must not be blank: $active"
        }
        require(done.none(String::isBlank)) {
            "Done TODO keywords must not be blank: $done"
        }
        require(active.none { keyword -> keyword.any(Char::isWhitespace) }) {
            "Active TODO keywords must not contain whitespace: $active"
        }
        require(done.none { keyword -> keyword.any(Char::isWhitespace) }) {
            "Done TODO keywords must not contain whitespace: $done"
        }
        val keywords = active + done
        require(keywords.distinct().size == keywords.size) {
            "TODO keywords must be unique: $keywords"
        }
    }

    /** All keywords (active first); this is what the parser is given. */
    val all: List<String> get() = active + done

    /** The parser configuration for this keyword set. */
    val parseConfig: OrgParseConfig get() = OrgParseConfig(all)

    /** `true` when [keyword] is one of the done keywords. */
    fun isDone(keyword: String?): Boolean = matches(keyword, done)

    /** `true` when [keyword] is one of the active keywords. */
    fun isActive(keyword: String?): Boolean = matches(keyword, active)

    /** `true` when [keyword] is known at all (active or done). */
    fun contains(keyword: String?): Boolean = isActive(keyword) || isDone(keyword)

    /**
     * The next keyword of the `org-todo` cycle (S-037 FR-T2, T-203).
     *
     * The order is [all] (active keywords first, then done ones — the S-021
     * setting). The current keyword yields the next one, the **last** keyword
     * yields `null` (the keyword is removed), and an unknown/absent keyword
     * yields the first keyword ([all]`.first()`, normally `TODO`).
     *
     * Matching is case-insensitive, exactly like [isDone]/[isActive]; the
     * returned keyword is the canonical spelling from this set, not the
     * caller's casing.
     */
    fun nextOf(current: String?): String? {
        val keywords = all
        val normalized = current?.trim()?.uppercase(Locale.ROOT)
        if (normalized.isNullOrEmpty()) return keywords.firstOrNull()
        val index = keywords.indexOfFirst { keyword ->
            keyword.trim().uppercase(Locale.ROOT) == normalized
        }
        if (index < 0) return keywords.firstOrNull()
        return keywords.getOrNull(index + 1)
    }

    private fun matches(keyword: String?, keywords: List<String>): Boolean {
        val normalized = keyword?.trim()?.uppercase(Locale.ROOT) ?: return false
        if (normalized.isEmpty()) return false
        return keywords.any { key -> key.trim().uppercase(Locale.ROOT) == normalized }
    }

    companion object {
        /**
         * The built-in set (S-021 FR-1): active `TODO NEXT WAITING`, done
         * `DONE CANCELLED CANCEL` — a cancelled task is "one more DONE"
         * (both spellings, as the user asked).
         */
        val DEFAULT: TodoKeywordSet = TodoKeywordSet(
            active = listOf("TODO", "NEXT", "WAITING"),
            done = listOf("DONE", "CANCELLED", "CANCEL"),
        )
    }
}

/** Why a TODO keyword string could not be parsed (S-021 FR-3). */
enum class TodoKeywordError {
    /** The string is empty (or blank): the built-in default applies. */
    EMPTY,

    /** No active keyword: the agenda would stay empty forever. */
    NO_ACTIVE_KEYWORDS,

    /** The same keyword appears twice. */
    DUPLICATE,

    /** The string is longer than [TodoKeywordSpec.MAX_LENGTH]. */
    TOO_LONG,
}

/** The result of parsing a TODO keyword string (S-021 FR-3). */
sealed interface TodoKeywordParseResult {

    /** The parsed keyword set. */
    data class Ok(val keywords: TodoKeywordSet) : TodoKeywordParseResult

    /** The string is invalid; [reason] explains why. */
    data class Error(val reason: TodoKeywordError) : TodoKeywordParseResult
}

/**
 * Parsing and formatting of the TODO keyword string (S-021 FR-2/FR-3, T-117).
 *
 * The format is the Emacs one (`org-todo-keywords`):
 *
 * ```
 * TODO NEXT WAITING | DONE CANCELLED CANCEL
 * ```
 *
 * - `|` separates the active keywords from the done ones (several separators
 *   count as one);
 * - fast-access suffixes (`TODO(t)`, `DONE(d!)`, `WAITING(w@/!)`) are dropped;
 * - without `|` every keyword is active.
 */
object TodoKeywordSpec {

    /** Maximum length of the keyword string (defensive bound). */
    const val MAX_LENGTH: Int = 200

    private val FAST_KEY_SUFFIX = Regex("""\([^)]*\)$""")

    /**
     * Parses [text] into a keyword set.
     *
     * An empty (or blank) string is [TodoKeywordError.EMPTY] — callers that
     * read a stored setting use [fromTextOrDefault] instead.
     */
    fun parse(text: String): TodoKeywordParseResult {
        if (text.length > MAX_LENGTH) {
            return TodoKeywordParseResult.Error(TodoKeywordError.TOO_LONG)
        }
        val trimmed = text.trim()
        if (trimmed.isEmpty()) {
            return TodoKeywordParseResult.Error(TodoKeywordError.EMPTY)
        }

        val separator = trimmed.indexOf('|')
        val activePart = if (separator < 0) trimmed else trimmed.substring(0, separator)
        val donePart = if (separator < 0) "" else trimmed.substring(separator + 1)

        val active = tokens(activePart)
        val done = tokens(donePart)

        if (active.isEmpty()) {
            return TodoKeywordParseResult.Error(TodoKeywordError.NO_ACTIVE_KEYWORDS)
        }
        val keywords = active + done
        if (keywords.distinct().size != keywords.size) {
            return TodoKeywordParseResult.Error(TodoKeywordError.DUPLICATE)
        }
        return TodoKeywordParseResult.Ok(TodoKeywordSet(active = active, done = done))
    }

    /**
     * Parses [text] and falls back to [TodoKeywordSet.DEFAULT] when the string
     * is empty or invalid — the behaviour of a stored setting.
     */
    fun fromTextOrDefault(text: String?): TodoKeywordSet {
        if (text.isNullOrBlank()) return TodoKeywordSet.DEFAULT
        return when (val result = parse(text)) {
            is TodoKeywordParseResult.Ok -> result.keywords
            is TodoKeywordParseResult.Error -> TodoKeywordSet.DEFAULT
        }
    }

    /** The canonical text of a keyword set: `TODO NEXT | DONE CANCELLED CANCEL`. */
    fun format(keywords: TodoKeywordSet): String {
        val active = keywords.active.joinToString(" ")
        val done = keywords.done.joinToString(" ")
        return if (done.isEmpty()) active else "$active | $done"
    }

    /** The canonical text of the built-in set. */
    fun defaultText(): String = format(TodoKeywordSet.DEFAULT)

    private fun tokens(part: String): List<String> =
        part.split(WHITESPACE)
            .asSequence()
            .map { token -> FAST_KEY_SUFFIX.replace(token.trim(), "") }
            .filter { token -> token.isNotEmpty() && token != "|" }
            .toList()

    private val WHITESPACE = Regex("""\s+""")
}
