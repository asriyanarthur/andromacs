package com.example.andromacs.core.parser

/**
 * One `:KEY: value` line from a `:PROPERTIES:` drawer (T-022).
 *
 * [key] is kept exactly as written (case-sensitive); [value] is trimmed at both
 * ends. Trimming is deliberate: Org aligns property values with padding spaces
 * for readability, and those spaces are not part of the value (the same
 * behaviour as `org-entry-get`).
 */
data class PropertyEntry(
    val key: String,
    val value: String,
)

/**
 * Parses property lines inside `:PROPERTIES:` (S-004 FR-3, T-022).
 *
 * The parser is syntactic only: callers decide whether the line is inside a
 * properties drawer. `:END:` is **not** a property (it terminates the drawer);
 * a bare `:KEY:` yields an empty value, and values may contain colons, spaces
 * and Unicode. `Key:` duplicates are resolved by the document parser
 * (last value wins).
 */
object PropertyParser {

    fun parse(line: String): PropertyEntry? {
        val content = line.trimEnd('\r')
        val match = PROPERTY.matchEntire(content) ?: return null
        val key = match.groupValues[1]
        if (key.equals(END_KEY, ignoreCase = true)) return null
        return PropertyEntry(key = key, value = match.groupValues[2].trim())
    }

    private const val END_KEY = "END"

    private val PROPERTY = Regex("""^\s*:([^\s:]+):(?:[ \t]*(.*))?$""")
}
