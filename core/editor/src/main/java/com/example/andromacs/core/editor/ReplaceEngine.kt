package com.example.andromacs.core.editor

import java.util.regex.Matcher
import java.util.regex.Pattern
import java.util.regex.PatternSyntaxException

/**
 * Pure-JVM replacement engine of query-replace (S-044 FR-R1, T-256): match
 * scanning and replacement expansion over a plain text, no Android/editor
 * dependencies (NFR-2). The interactive traversal (y/n/!/q, wrap-around
 * policy, undo steps) lives in the editor ViewModel; this object provides the
 * two pure primitives it needs — [scan] and [firstFrom].
 *
 * Regex is `java.util.regex` (OQ-034: Java syntax, not Emacs). The literal
 * mode quotes the pattern ([Pattern.quote]) and the replacement
 * ([Matcher.quoteReplacement]), so metacharacters and `$1`/`\` stay literal.
 * Errors are **values**, never exceptions (the [com.example.andromacs.core.parser.RegexFind]
 * pattern of T-254): an invalid pattern/replacement is reported BEFORE any
 * text is touched (FR-R1.4).
 */
object ReplaceEngine {

    /** Why a [ReplaceScan.Invalid] was produced (the UI localizes the reason). */
    enum class InvalidReason { EMPTY_PATTERN, BAD_REGEX, BAD_REPLACEMENT }

    /** One non-overlapping match with its already-expanded replacement text. */
    data class Match(val start: Int, val end: Int, val replacement: String)

    /** Result of a replacement scan: matches or a pre-traversal error value. */
    sealed interface Scan {

        /** Non-overlapping matches left-to-right, each with expanded replacement. */
        data class Found(val matches: List<Match>) : Scan

        /**
         * The pattern/replacement is unusable; [message] is the technical
         * reason (JDK text), [reason] selects the localized UI message.
         */
        data class Invalid(val reason: InvalidReason, val message: String) : Scan
    }

    /**
     * Scans [text] for [pattern] and expands [replacement] for every match.
     *
     * - empty [pattern] → [InvalidReason.EMPTY_PATTERN] (edge case S-044 §7:
     *   the traversal must not start);
     * - [regexMode] `false` → literal substring ([Pattern.quote], case
     *   SENSITIVE — unlike the case-insensitive TextFind of the find panels);
     *   the replacement is literal too ([Matcher.quoteReplacement] escapes
     *   `\`/`$`, FR-R1.4);
     * - [regexMode] `true` → Java [Pattern]; the replacement follows
     *   [Matcher.appendReplacement] semantics (`$1`/`${name}` groups, `\`
     *   escapes). A replacement that does not expand (dangling `$`/`\`,
     *   unknown group) → [InvalidReason.BAD_REPLACEMENT] **before** the
     *   traversal: every match is expanded eagerly here.
     *
     * Matches are non-overlapping and zero-width matches are skipped (the
     * RegexFind rule — there is nothing to replace). Offsets are UTF-16 code
     * units into [text] as-is; an empty replacement (deletion) is valid.
     */
    fun scan(text: String, pattern: String, replacement: String, regexMode: Boolean): Scan {
        if (pattern.isEmpty()) {
            return Scan.Invalid(InvalidReason.EMPTY_PATTERN, "empty pattern")
        }
        val compiled = try {
            if (regexMode) Pattern.compile(pattern) else Pattern.compile(Pattern.quote(pattern))
        } catch (failure: PatternSyntaxException) {
            return Scan.Invalid(
                InvalidReason.BAD_REGEX,
                failure.description ?: failure.message ?: "invalid pattern",
            )
        }
        if (text.isEmpty()) return Scan.Found(emptyList())

        val matcher = compiled.matcher(text)
        val effectiveReplacement =
            if (regexMode) replacement else Matcher.quoteReplacement(replacement)
        val result = ArrayList<Match>()
        // appendReplacement appends input[appendPos..start) + expanded. Every
        // find(from) RESETS the matcher (append position back to 0), so the
        // appended prefix is exactly input[0..start) and the expanded part
        // starts at index `start` of the buffer.
        val buffer = StringBuffer()
        var from = 0
        while (from <= text.length && matcher.find(from)) {
            val start = matcher.start()
            val end = matcher.end()
            if (end == start) {
                from = end + 1
                continue
            }
            try {
                matcher.appendReplacement(buffer, effectiveReplacement)
            } catch (failure: IllegalArgumentException) {
                return Scan.Invalid(
                    InvalidReason.BAD_REPLACEMENT,
                    failure.message ?: "invalid replacement",
                )
            } catch (failure: IndexOutOfBoundsException) {
                return Scan.Invalid(
                    InvalidReason.BAD_REPLACEMENT,
                    failure.message ?: "invalid replacement",
                )
            }
            val expanded = buffer.substring(start)
            buffer.setLength(0)
            result += Match(start, end, expanded)
            from = end
        }
        return Scan.Found(result)
    }

    /**
     * First match at/after [fromOffset] whose start is below [wrapLimit]
     * (exclusive; [Int.MAX_VALUE] = unbounded) — the traversal primitive of
     * the editor replace session. The wrap-around POLICY (when to wrap, how
     * the limit follows edits) belongs to the session; this function is the
     * pure ordered pick both its phases use. `null` — no such match.
     */
    fun firstFrom(matches: List<Match>, fromOffset: Int, wrapLimit: Int = Int.MAX_VALUE): Match? =
        matches.firstOrNull { it.start >= fromOffset && it.start < wrapLimit }
}
