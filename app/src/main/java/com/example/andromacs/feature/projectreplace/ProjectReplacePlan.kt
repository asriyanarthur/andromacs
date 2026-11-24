package com.example.andromacs.feature.projectreplace

import com.example.andromacs.core.io.ContentSearchHit
import com.example.andromacs.core.io.ContentSearchScanResult
import com.example.andromacs.core.parser.SearchMode
import com.example.andromacs.core.parser.SearchQuery
import java.util.regex.Pattern

/**
 * One file of the project-replace traversal plan (S-044 FR-R2, T-257): the
 * dry-run hits of [com.example.andromacs.core.io.MirrorContentSearch] grouped
 * by file in scan order. [hitCount] is the dry-run count (the live traversal
 * re-scans the buffer — the file may have changed since the scan); [firstLine]
 * centers the editor window when the file opens (S-029 §4 pattern).
 */
data class ProjectReplaceFilePlan(
    val path: String,
    val hitCount: Int,
    val firstLine: Int,
)

/**
 * The dry-run plan of one project-replace session (S-044 FR-R2.1): the ordered
 * file list the traversal walks, the raw hits for the preview list
 * (file/line/context) and the HONEST limits of the scan (500 files / 200
 * matches, [truncated] — «показаны первые N», обход по найденным).
 */
data class ProjectReplacePlan(
    val files: List<ProjectReplaceFilePlan>,
    val hits: List<ContentSearchHit>,
    val truncated: Boolean,
    val filesScanned: Int,
    val skippedFiles: Int,
) {
    val totalHits: Int get() = hits.size
}

/** Pure helpers of the project-replace scan/plan (JVM-tested, T-257). */
object ProjectReplaceScan {

    /**
     * The dry-run query for [pattern]: [SearchMode.REGEX] in BOTH modes —
     * literal project-replace quotes the pattern ([Pattern.quote], FR-R2.5)
     * so the scan is case-SENSITIVE exactly like
     * [com.example.andromacs.core.editor.ReplaceEngine] (the TEXT mode of
     * S-020 is case-insensitive multi-term — wrong semantics for a replace
     * dry-run). Regex compile errors travel as values inside the scan result.
     */
    fun query(pattern: String, regexMode: Boolean): SearchQuery =
        SearchQuery(
            text = if (regexMode) pattern else Pattern.quote(pattern),
            mode = SearchMode.REGEX,
        )

    /**
     * Groups the scan [result] into the traversal plan: files in first-hit
     * order, hits untouched (the preview renders them flat). The limits and
     * the truncated flag pass through honestly (FR-R2.1).
     */
    fun buildPlan(result: ContentSearchScanResult): ProjectReplacePlan {
        val files = LinkedHashMap<String, MutableList<ContentSearchHit>>()
        for (hit in result.hits) {
            files.getOrPut(hit.filePath) { ArrayList() } += hit
        }
        return ProjectReplacePlan(
            files = files.map { (path, hits) ->
                ProjectReplaceFilePlan(
                    path = path,
                    hitCount = hits.size,
                    firstLine = hits.first().startLine,
                )
            },
            hits = result.hits,
            truncated = result.truncated,
            filesScanned = result.filesScanned,
            skippedFiles = result.skippedFiles,
        )
    }
}
