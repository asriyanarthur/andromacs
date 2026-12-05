package com.example.andromacs.core.parser

/**
 * Pure index rows for the Room cache (S-006 FR-1/FR-2, T-033).
 *
 * These rows deliberately have no Android/Room/Fingerprint dependency: the
 * parser module owns the mapping from [OrgDocument] to plain data, while the
 * app maps the rows to `@Entity` classes. This keeps the mapping testable on
 * the JVM without an SDK (ADR-0009).
 */

/** One row of the `org_files` cache table. */
data class OrgFileIndexRow(
    val relativePath: String,
    val sha256Hex: String,
    val sizeBytes: Long,
    val mtimeMillis: Long?,
    val syncedAtMillis: Long,
)

/**
 * One row of the `headlines` cache table.
 *
 * [headlineIndex] is a stable 0-based pre-order ordinal inside the file; the
 * database key is the generated `id`, while `(filePath, startLine)` is unique.
 * [plannedDate] is raw Org text (deadline preferred over scheduled; with
 * neither — the first active timestamp of the body, T-303) and is
 * intentionally not normalized in M5; agenda parsing/normalization is M6.
 * [tagsJson] is a JSON array string (`[]` for no tags), see [TagJsonCodec].
 * [plannedKind] is the kind of the date stored raw in [plannedDate]: `"deadline"`,
 * `"scheduled"`, `"body"` (T-303) or `null` when no date was found (T-171,
 * S-031 FR-A1). It is a *derived* cache value and defaults to `null`, so older
 * rows (before the index rebuild) keep working: the UI treats `null` as an
 * unknown kind.
 * [isDone] is whether [todoKeyword] is a **done** keyword of the effective set
 * of the row's file (`#+TODO:` of the file → setting fallback → default;
 * T-232, S-021 FR-5 ред. M50). It is a *derived* cache value like [plannedKind]
 * and defaults to `false`, so older rows (before the index rebuild) keep
 * working: the UI treats `false` as an active task.
 * [orgId] is the headline's `:ID:` property (key matched case-insensitively,
 * as Emacs org-entry-get — T-236 ред. FR-ID1; missing/blank → `null`) used to
 * resolve `[[id:…]]` links through the index (T-234, S-009 §18 FR-ID1). It is
 * a *derived* cache value like [plannedKind] and defaults to `null`, so older
 * rows (before the index rebuild) keep working: an id lookup simply does not
 * find them until the reindex.
 */
data class HeadlineIndexRow(
    val filePath: String,
    val headlineIndex: Int,
    val level: Int,
    val todoKeyword: String?,
    val priority: String?,
    val title: String,
    val tagsJson: String,
    val startLine: Int,
    val endLine: Int,
    val plannedDate: String?,
    val plannedKind: String? = null,
    val isDone: Boolean = false,
    val orgId: String? = null,
)

/**
 * Statistics collected during [OrgIndexMapper.map] (T-131 diagnostics).
 *
 * - [headlinesTotal]: every headline in the document
 * - [withPlannedDate]: `plannedDate` is non-blank (deadline or scheduled was present)
 * - [withScheduled]: `planning.scheduled` was present, regardless of deadline priority
 * - [withDeadline]: `planning.deadline` was present
 * - [withBodyDate]: `plannedDate` came from an active timestamp of the body
 *   because the headline had no planning date (S-031 FR-A5, T-303)
 * - [nullDateWarning]: set when index produced null `plannedDate` even though a
 *   non-blank planning value was present in at least one headline — signals a
 *   parser → mapper mismatch
 */
data class IndexMappingStats(
    val headlinesTotal: Int = 0,
    val withPlannedDate: Int = 0,
    val withScheduled: Int = 0,
    val withDeadline: Int = 0,
    val withBodyDate: Int = 0,
) {
    val nullDateCount: Int get() = headlinesTotal - withPlannedDate

    fun merge(other: IndexMappingStats): IndexMappingStats = IndexMappingStats(
        headlinesTotal = headlinesTotal + other.headlinesTotal,
        withPlannedDate = withPlannedDate + other.withPlannedDate,
        withScheduled = withScheduled + other.withScheduled,
        withDeadline = withDeadline + other.withDeadline,
        withBodyDate = withBodyDate + other.withBodyDate,
    )
}

data class OrgIndexRows(
    val file: OrgFileIndexRow,
    val headlines: List<HeadlineIndexRow>,
    val stats: IndexMappingStats = IndexMappingStats(),
)

/** Maps a parsed document to pure cache rows (T-033). */
object OrgIndexMapper {

    /**
     * @param keywords the **effective keyword set of the file** (T-232, S-021
     *   FR-5/FR-9 ред. M50): its `#+TODO:` directive, else the configured
     *   fallback, else [TodoKeywordSet.DEFAULT]. It decides [HeadlineIndexRow.isDone]
     *   per row — the agenda mixes files with different workflows, so the
     *   done flag travels with the row, not with a global set.
     */
    fun map(
        document: OrgDocument,
        relativePath: String = document.path,
        sha256Hex: String,
        sizeBytes: Long,
        mtimeMillis: Long?,
        syncedAtMillis: Long,
        keywords: TodoKeywordSet = TodoKeywordSet.DEFAULT,
    ): OrgIndexRows {
        require(relativePath.isNotBlank()) { "relativePath must not be blank" }
        require(sha256Hex.isNotBlank()) { "sha256Hex must not be blank" }
        require(sizeBytes >= 0) { "sizeBytes must be >= 0: $sizeBytes" }

        val rows = ArrayList<HeadlineIndexRow>()
        val stats = flatten(document.roots, relativePath, rows, keywords)

        return OrgIndexRows(
            file = OrgFileIndexRow(
                relativePath = relativePath,
                sha256Hex = sha256Hex,
                sizeBytes = sizeBytes,
                mtimeMillis = mtimeMillis,
                syncedAtMillis = syncedAtMillis,
            ),
            headlines = rows,
            stats = stats,
        )
    }

    /**
     * Kind of the raw planning value kept in [HeadlineIndexRow.plannedDate]
     * (T-171, S-031 FR-A1). Deadline wins over scheduled, exactly like
     * [AgendaDateParser.select]; a malformed value is ignored. [bodyDate] is
     * set only when the headline has **no** planning value at all (T-303):
     * then the body's active timestamp makes the row `"body"` — the same
     * fallback [AgendaDateParser.selectWithBody] uses for a parsed headline, so
     * the index and the engine paths agree.
     */
    private fun plannedKindOf(
        deadline: String?,
        scheduled: String?,
        bodyDate: String?,
    ): String? = when {
        AgendaDateParser.parse(deadline) != null -> "deadline"
        AgendaDateParser.parse(scheduled) != null -> "scheduled"
        bodyDate != null -> "body"
        else -> null
    }

    private fun flatten(
        headlines: List<Headline>,
        filePath: String,
        out: MutableList<HeadlineIndexRow>,
        keywords: TodoKeywordSet,
    ): IndexMappingStats {
        var stats = IndexMappingStats()
        for (headline in headlines) {
            val deadline = headline.planning?.deadline
            val scheduled = headline.planning?.scheduled
            // T-303 (S-031 FR-A5): no planning date → the body's own active
            // timestamp dates the row; a planning date always wins.
            val bodyDate = if (deadline == null && scheduled == null) {
                AgendaDateParser.parseFirstInText(headline.body)?.raw
            } else {
                null
            }
            val plannedDate = deadline ?: scheduled ?: bodyDate
            out += HeadlineIndexRow(
                filePath = filePath,
                headlineIndex = out.size,
                level = headline.level,
                todoKeyword = headline.todoKeyword,
                priority = headline.priority?.toString(),
                title = headline.title,
                tagsJson = TagJsonCodec.encode(headline.tags),
                startLine = headline.startLine,
                endLine = headline.endLine,
                plannedDate = plannedDate,
                plannedKind = plannedKindOf(deadline, scheduled, bodyDate),
                // T-232: done per the file's set; a null keyword is never done
                // (isDone matches case-insensitively, like AgendaSelector did).
                isDone = keywords.isDone(headline.todoKeyword),
                // T-234/T-236 (S-009 §18 FR-ID1 ред.): the `ID` key is matched
                // case-insensitively (Emacs org-entry-get); duplicates differing
                // only by case — the first in source order. A missing or blank
                // value is no id at all (the link lookup must not match it).
                orgId = headline.properties.entries
                    .firstOrNull { entry -> entry.key.equals("ID", ignoreCase = true) }
                    ?.value?.ifBlank { null },
            )
            stats = stats.copy(
                headlinesTotal = stats.headlinesTotal + 1,
                withPlannedDate = stats.withPlannedDate + if (!plannedDate.isNullOrBlank()) 1 else 0,
                withScheduled = stats.withScheduled + if (!scheduled.isNullOrBlank()) 1 else 0,
                withDeadline = stats.withDeadline + if (!deadline.isNullOrBlank()) 1 else 0,
                withBodyDate = stats.withBodyDate + if (bodyDate != null) 1 else 0,
            )
            stats = stats.merge(flatten(headline.children, filePath, out, keywords))
        }
        return stats
    }
}

/**
 * Minimal JSON array codec for headline tags (T-033).
 *
 * A separate `headline_tags` table would add joins and a second DAO for a small
 * list that is not searched in M5. The cache is rebuilt from files, so a plain
 * JSON text column is sufficient; the encoding is deterministic so repeated
 * indexing produces identical rows.
 */
object TagJsonCodec {

    /**
     * Decodes a `[...]` JSON string array (T-055). Malformed input yields an
     * empty list — agenda filtering must never crash on a corrupt index row.
     */
    fun decode(json: String?): List<String> {
        val text = json?.trim().orEmpty()
        if (text.length < 2 || !text.startsWith('[') || !text.endsWith(']')) {
            return emptyList()
        }
        val inner = text.substring(1, text.length - 1).trim()
        if (inner.isEmpty()) return emptyList()

        val result = mutableListOf<String>()
        var index = 0
        while (index < inner.length) {
            while (index < inner.length && inner[index].isWhitespace()) index++
            if (index >= inner.length || inner[index] != '"') return emptyList()
            index++
            val value = StringBuilder()
            var closed = false
            while (index < inner.length) {
                when (val char = inner[index++]) {
                    '"' -> {
                        closed = true
                        break
                    }

                    '\\' -> {
                        if (index >= inner.length) return emptyList()
                        when (val escape = inner[index++]) {
                            '"' -> value.append('"')
                            '\\' -> value.append('\\')
                            '/' -> value.append('/')
                            'n' -> value.append('\n')
                            'r' -> value.append('\r')
                            't' -> value.append('\t')
                            'b' -> value.append('\b')
                            'f' -> value.append('\u000C')
                            'u' -> {
                                if (index + 4 > inner.length) return emptyList()
                                val code = inner.substring(index, index + 4).toIntOrNull(16)
                                    ?: return emptyList()
                                index += 4
                                value.append(code.toChar())
                            }

                            else -> return emptyList()
                        }
                    }

                    else -> value.append(char)
                }
            }
            if (!closed) return emptyList()
            result += value.toString()
            while (index < inner.length && inner[index].isWhitespace()) index++
            if (index >= inner.length) break
            if (inner[index] != ',') return emptyList()
            index++
        }
        return result
    }

    fun encode(tags: List<String>): String = buildString {
        append('[')
        tags.forEachIndexed { index, tag ->
            if (index > 0) append(',')
            append('"')
            for (char in tag) {
                when (char) {
                    '\\' -> append("\\\\")
                    '"' -> append("\\\"")
                    '\n' -> append("\\n")
                    '\r' -> append("\\r")
                    '\t' -> append("\\t")
                    else -> if (char < ' ') {
                        append("\\u")
                        append(char.code.toString(16).padStart(4, '0'))
                    } else {
                        append(char)
                    }
                }
            }
            append('"')
        }
        append(']')
    }
}
