package com.example.andromacs.core.parser

/**
 * Visibility requested by a file's `#+STARTUP:` directive (S-040 FR-1, T-231).
 *
 * Only the visibility options of Emacs are modelled; every other startup
 * option (`logdone`, `hideblocks`, `num`, …) is an unknown token and is
 * ignored. [Content] maps to a fully expanded tree in the app: there is no
 * separate body-hiding mechanism (S-040 §3/FR-2 — the body follows the
 * headline row, S-018).
 */
sealed interface StartupVisibility {

    /** `overview` — only top-level headlines are visible. */
    data object Overview : StartupVisibility

    /** `content` — headlines of every level, bodies hidden in Emacs; expanded here. */
    data object Content : StartupVisibility

    /** `showall` / `showeverything` — the whole tree is visible. */
    data object ShowAll : StartupVisibility

    /** `show2levels`…`show5levels` — headlines of levels 1…[levels] are visible. */
    data class ShowLevels(val levels: Int) : StartupVisibility {
        init {
            require(levels in 2..5) { "showNlevels supports 2..5: $levels" }
        }
    }
}

/**
 * Reads the visibility of `#+STARTUP:` lines (S-040 FR-1, T-231; pattern of
 * [OrgTodoKeywords], S-021 FR-4). Only the directive is parsed — no other
 * startup semantics.
 *
 * Emacs semantics kept here:
 * - the directive **name** is case-insensitive (`#+startup:` is valid);
 * - visibility tokens are the lowercase Emacs symbols (`overview`, `content`,
 *   `showall`, `showeverything`, `show2levels`…`show5levels`);
 * - tokens of one line and of several lines accumulate and the **last
 *   visibility token in file order wins**;
 * - unknown tokens (including non-visibility startup options and
 *   `show1levels`/`show6levels`/`showlevels`) are ignored.
 */
object OrgStartup {

    private val STARTUP_DIRECTIVE = Regex(
        pattern = """^\s*#\+STARTUP:(.*)$""",
        option = RegexOption.IGNORE_CASE,
    )

    private val WHITESPACE = Regex("""\s+""")

    /**
     * @return the last visibility token of a `#+STARTUP:` directive line, or
     *   `null` when the line is not such a directive (a body line, `#+TITLE:`)
     *   or the directive carries no visibility token (empty/unknown only).
     */
    fun fromLine(line: String): StartupVisibility? {
        val body = STARTUP_DIRECTIVE.matchEntire(line)?.groupValues?.get(1) ?: return null
        return body
            .split(WHITESPACE)
            .asSequence()
            .mapNotNull(::visibilityOfToken)
            .lastOrNull()
    }

    /**
     * The visibility a whole file requests: every line is scanned and the
     * last non-null [fromLine] result wins (file order, Emacs). `null` when
     * the file has no directive with a visibility token. One pass, O(lines).
     */
    fun fromText(text: String): StartupVisibility? =
        text.lineSequence()
            .mapNotNull(::fromLine)
            .lastOrNull()

    private fun visibilityOfToken(token: String): StartupVisibility? = when (token) {
        "overview" -> StartupVisibility.Overview
        "content" -> StartupVisibility.Content
        "showall", "showeverything" -> StartupVisibility.ShowAll
        "show2levels" -> StartupVisibility.ShowLevels(2)
        "show3levels" -> StartupVisibility.ShowLevels(3)
        "show4levels" -> StartupVisibility.ShowLevels(4)
        "show5levels" -> StartupVisibility.ShowLevels(5)
        else -> null
    }
}
