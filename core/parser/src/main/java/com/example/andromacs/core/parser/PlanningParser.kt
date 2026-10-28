package com.example.andromacs.core.parser

/** Planning keyword of an Org planning line (S-004 FR-2). */
enum class PlanningKind {
    SCHEDULED,
    DEADLINE,
    CLOSED,
}

/**
 * One parsed planning line (T-022).
 *
 * [value] is the raw text after the keyword in v1: dates/sexps are **not**
 * interpreted yet (S-004 FR-2). Surrounding whitespace is trimmed.
 */
data class PlanningLine(
    val kind: PlanningKind,
    val value: String,
)

/**
 * Parses `SCHEDULED:` / `DEADLINE:` / `CLOSED:` lines (T-022).
 *
 * Keyword matching is **case-insensitive** (`scheduled:` works): Org's own
 * planning checks run with case folding, and accepting lowercase makes the
 * parser tolerant of hand-edited files. The returned [PlanningLine.kind] is
 * always canonical uppercase.
 *
 * v1 parses only the first keyword of a line: `SCHEDULED: <...> DEADLINE: <...>`
 * is returned as one planning entry with the raw remainder as its value.
 * Leading whitespace is allowed; an empty value is accepted.
 */
object PlanningParser {

    fun parse(line: String): PlanningLine? {
        val content = line.trimEnd('\r')
        val match = PLANNING.matchEntire(content) ?: return null
        val kind = when (match.groupValues[1].uppercase()) {
            "SCHEDULED" -> PlanningKind.SCHEDULED
            "DEADLINE" -> PlanningKind.DEADLINE
            else -> PlanningKind.CLOSED
        }
        return PlanningLine(kind = kind, value = match.groupValues[2].trim())
    }

    private val PLANNING = Regex(
        pattern = """^\s*(SCHEDULED|DEADLINE|CLOSED):[ \t]*(.*)$""",
        option = RegexOption.IGNORE_CASE,
    )
}
