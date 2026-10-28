package com.example.andromacs.core.parser

/** Language declared on `#+BEGIN_SRC`; `null` when it was omitted. */
data class SrcBlockOpen(
    val language: String?,
)

/**
 * Opening/closing lines of Org drawers (T-022).
 *
 * `:END:` is a close line, never an open one. Names are returned as written;
 * comparisons (e.g. `PROPERTIES`) are the document parser's job and are
 * case-insensitive, like Org.
 */
object DrawerParser {

    /** Drawer name for `:NAME:` / `  :NAME:` lines, or `null` for non-drawer/`:END:`. */
    fun openName(line: String): String? {
        val content = line.trimEnd('\r')
        val name = DRAWER.matchEntire(content)?.groupValues?.get(1) ?: return null
        return name.takeUnless { it.equals(END, ignoreCase = true) }
    }

    /** `true` for `:END:` (case-insensitive, surrounding whitespace allowed). */
    fun isClose(line: String): Boolean = CLOSE.matches(line.trimEnd('\r'))

    private const val END = "END"

    private val DRAWER = Regex("""^\s*:([\p{L}\p{N}_@#%-]+):\s*$""")
    private val CLOSE = Regex("""^\s*:END:\s*$""", RegexOption.IGNORE_CASE)
}

/**
 * Opening/closing lines of `#+BEGIN_SRC` blocks (T-022).
 *
 * The language is the first token after `#+BEGIN_SRC` (`kotlin` in
 * `#+BEGIN_SRC kotlin`), or `null` when absent. Language names are returned
 * as written; switches after the language are ignored in v1. Block contents
 * are never parsed — see [OrgParser].
 */
object SrcBlockParser {

    fun parseOpen(line: String): SrcBlockOpen? {
        val content = line.trimEnd('\r')
        val rest = OPEN.matchEntire(content)?.groupValues?.get(1) ?: return null
        val language = rest
            .trim()
            .takeIf { it.isNotEmpty() }
            ?.split(WHITESPACE)
            ?.first()
        return SrcBlockOpen(language)
    }

    /** `true` for `#+END_SRC` (case-insensitive, surrounding whitespace allowed). */
    fun isClose(line: String): Boolean = CLOSE.containsMatchIn(line.trimEnd('\r'))

    private val OPEN = Regex(
        pattern = """^\s*#\+BEGIN_SRC(?:\s+(.*))?\s*$""",
        option = RegexOption.IGNORE_CASE,
    )
    private val CLOSE = Regex(
        pattern = """^\s*#\+END_SRC\b""",
        option = RegexOption.IGNORE_CASE,
    )
    private val WHITESPACE = Regex("""\s+""")
}
