package com.example.andromacs.core.io.link

import com.example.andromacs.core.io.ScanPath
import com.example.andromacs.core.parser.OrgLink

/** Where an Org link points after resolution (T-053). */
sealed interface ResolvedLink {

    /**
     * A file inside the mirror.
     *
     * @property path normalized mirror-relative path
     * @property line 0-based line from `::NN` (Org is 1-based), or `null`
     * @property heading heading from `::*Heading`, or `null` (v1: target file
     *   opens at the top; heading search inside another file is deferred)
     */
    data class File(
        val path: String,
        val line: Int? = null,
        val heading: String? = null,
    ) : ResolvedLink

    /** `[[*Heading]]` / `[[Heading]]` — a headline in the current file. */
    data class Internal(val heading: String) : ResolvedLink

    /** `http(s):`, `mailto:` and any unknown scheme; shown/copied, never opened. */
    data class External(val url: String) : ResolvedLink

    /** `id:` links are not resolved in v1 (OQ-015). */
    data class UnsupportedId(val id: String) : ResolvedLink

    data class Invalid(val reason: Reason) : ResolvedLink

    enum class Reason {
        EMPTY,
        UNSAFE_PATH,
        MALFORMED_SEARCH,
    }
}

/**
 * Pure link resolution against the private mirror (S-009 FR-4, T-053).
 *
 * - `file:` paths are relative to the current file's directory, normalized by
 *   [ScanPath]; `..`, absolute paths, `~`, backslashes and NUL are rejected
 *   (a link must never escape the mirror);
 * - `file:x.org::42` → 0-based `line = 41` (Org line numbers are 1-based);
 * - `file:x.org::*Heading` → [ResolvedLink.File.heading] (v1: opens the file at
 *   the top; searching the heading in another file is deferred);
 * - a link without a scheme is an internal headline reference;
 * - `id:` is reported as unsupported (OQ-015), external schemes as
 *   [ResolvedLink.External] — no network/intent is ever created (ADR-0010).
 */
object LinkResolver {

    fun resolve(link: OrgLink, currentFilePath: String): ResolvedLink =
        when (link.scheme?.lowercase()) {
            null -> {
                val heading = link.target.trim().removePrefix("*").trim()
                if (heading.isEmpty()) {
                    ResolvedLink.Invalid(ResolvedLink.Reason.EMPTY)
                } else {
                    ResolvedLink.Internal(heading)
                }
            }

            "file" -> resolveFile(link.target, currentFilePath)
            "id" -> ResolvedLink.UnsupportedId(link.target.trim())
            else -> ResolvedLink.External("${link.scheme}:${link.target}")
        }

    private fun resolveFile(target: String, currentFilePath: String): ResolvedLink {
        // The parser removed `scheme:`, so `file::42` arrives as ":42": the
        // remaining colon is the second half of the `::` separator.
        val separator = target.indexOf("::")
        val rawPath: String
        val search: String?
        when {
            separator >= 0 -> {
                rawPath = target.substring(0, separator)
                search = target.substring(separator + 2)
            }

            target.startsWith(":") -> {
                rawPath = ""
                search = target.drop(1)
            }

            else -> {
                rawPath = target
                search = null
            }
        }

        if (rawPath.startsWith("/") || rawPath.startsWith("~") ||
            '\\' in rawPath || '\u0000' in rawPath
        ) {
            return ResolvedLink.Invalid(ResolvedLink.Reason.UNSAFE_PATH)
        }

        val path = if (rawPath.isEmpty() || rawPath == ".") {
            currentFilePath
        } else {
            val cleaned = rawPath.removePrefix("./")
            val baseDir = currentFilePath.substringBeforeLast('/', "")
            val joined = if (baseDir.isEmpty()) cleaned else "$baseDir/$cleaned"
            normalizeInsideMirror(joined) ?: return ResolvedLink.Invalid(
                ResolvedLink.Reason.UNSAFE_PATH,
            )
        }

        val parsedSearch = parseSearch(search)
            ?: return ResolvedLink.Invalid(ResolvedLink.Reason.MALFORMED_SEARCH)
        return ResolvedLink.File(
            path = path,
            line = parsedSearch.first,
            heading = parsedSearch.second,
        )
    }

    /**
     * Resolves `.`/`..` segments relative to the mirror root. Unlike
     * [ScanPath.normalize], a `..` is allowed while it stays inside the root
     * (`notes/a/../b.org`); escaping the mirror is rejected.
     */
    private fun normalizeInsideMirror(path: String): String? {
        val segments = ArrayDeque<String>()
        for (segment in path.split('/')) {
            when (segment) {
                "", "." -> if (segment.isEmpty()) return null else Unit
                ".." -> if (segments.isEmpty()) return null else segments.removeLast()
                else -> {
                    if (!ScanPath.isSafeSegment(segment)) return null
                    segments.addLast(segment)
                }
            }
        }
        if (segments.isEmpty()) return null
        return ScanPath.normalize(segments.joinToString("/"))
    }

    /** `null` = malformed; `(line, heading)` with both `null` = no search. */
    private fun parseSearch(search: String?): Pair<Int?, String?>? {
        val text = search?.trim().orEmpty()
        if (text.isEmpty()) return null to null
        if (text.startsWith("*")) {
            val heading = text.removePrefix("*").trim()
            return if (heading.isEmpty()) null else null to heading
        }
        val line = text.toIntOrNull() ?: return null
        if (line <= 0) return null
        // Org `::NN` is 1-based; the app uses 0-based headline lines.
        return (line - 1) to null
    }
}
