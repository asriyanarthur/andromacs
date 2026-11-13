package com.example.andromacs.core.io

import com.example.andromacs.core.io.mirror.MirrorStore
import com.example.andromacs.core.parser.ContentMatch
import com.example.andromacs.core.parser.ContentSearch
import com.example.andromacs.core.parser.Headline
import com.example.andromacs.core.parser.HeadlineOwner
import com.example.andromacs.core.parser.OrgDocument
import com.example.andromacs.core.parser.OrgDocumentReader
import com.example.andromacs.core.parser.RustParseCache
import com.example.andromacs.core.parser.SearchHighlightSpan
import com.example.andromacs.core.parser.SearchQuery
import com.example.andromacs.core.parser.TodoKeywordSet
import java.io.ByteArrayInputStream
import java.io.IOException

/** Hard limits of one «Текст файлов» pass (S-020 FR-B7, T-113). */
data class ContentSearchLimits(
    val maxFiles: Int = DEFAULT_MAX_FILES,
    val maxMatches: Int = DEFAULT_MAX_MATCHES,
) {
    init {
        require(maxFiles > 0) { "maxFiles must be > 0: $maxFiles" }
        require(maxMatches > 0) { "maxMatches must be > 0: $maxMatches" }
    }

    companion object {
        const val DEFAULT_MAX_FILES: Int = 500
        const val DEFAULT_MAX_MATCHES: Int = 200
    }
}

/**
 * One line hit of the «Текст файлов» corpus (S-020 FR-B5).
 *
 * [startLine] is the 0-based source line of the match, [text] the source line
 * (the UI truncates it visually), [spans] the highlight ranges inside [text].
 * [headline] is the deepest headline owning the line, or `null` when the line
 * is before the first headline/outside the model.
 */
data class ContentSearchHit(
    val filePath: String,
    val startLine: Int,
    val text: String,
    val spans: List<SearchHighlightSpan>,
    val headline: Headline? = null,
) {
    /** Line to focus in the outline: the owner headline, or the hit itself. */
    val openAtLine: Int get() = headline?.startLine ?: startLine
}

/**
 * Outcome of one pass. [truncated] is honest: it is set when a limit stopped
 * the pass early, so the UI can say «показаны первые N» (FR-B7). A skipped
 * (missing/unreadable) file is counted in [skippedFiles], not fatal.
 */
data class ContentSearchScanResult(
    val hits: List<ContentSearchHit> = emptyList(),
    val truncated: Boolean = false,
    val filesScanned: Int = 0,
    val skippedFiles: Int = 0,
    val invalidRegexMessage: String? = null,
) {
    val matchCount: Int get() = hits.size
}

/**
 * Supplies the document model for a file so the owner headline of a hit line
 * can be found (S-020 FR-B5). Returning `null` keeps the hit without an owner.
 *
 * Production wiring uses [MirrorContentSearch.forMirror] (the Rust core through
 * [OrgDocumentReader]/[RustParseCache]); tests supply a fake.
 */
fun interface ContentDocumentProvider {
    fun load(rootId: String, relativePath: String): OrgDocument?
}

/**
 * Line-by-line scan of the private mirror (S-020 FR-B4, T-113).
 *
 * Pure JVM code (ADR-0009): the mirror is read through [MirrorStore] streaming
 * helpers (NFR-07), matching is [ContentSearch] (T-112), and the owner headline
 * comes from the document model supplied by [documents]. Files are processed
 * one at a time; cancellation is checked at file boundaries (FR-B7), limits are
 * [ContentSearchLimits].
 *
 * Not thread-safe; call it from one background coroutine/thread.
 */
class MirrorContentSearch(
    private val store: MirrorStore,
    private val documents: ContentDocumentProvider = ContentDocumentProvider { _, _ -> null },
    private val limits: ContentSearchLimits = ContentSearchLimits(),
) {

    /**
     * Scans [rootId] for [query].
     *
     * @param files relative `.org` paths to scan, in order
     * @param isCancelled polled before each file; a `true` stops the pass
     */
    fun scan(
        rootId: String,
        query: SearchQuery,
        files: List<String>,
        isCancelled: () -> Boolean = { false },
    ): ContentSearchScanResult {
        if (query.isEmpty) return ContentSearchScanResult()

        // The regex error is a value (FR-B6): report it once instead of
        // failing on every line. The query is compiled once for the whole pass
        // (T-115 measurement: per-line compilation dominated the scan on ART).
        val lineMatcher = ContentSearch.matcher(query)
        val probe = lineMatcher.match("")
        if (probe is ContentMatch.InvalidRegex) {
            return ContentSearchScanResult(invalidRegexMessage = probe.message)
        }

        val hits = ArrayList<ContentSearchHit>()
        var attempted = 0
        var skipped = 0
        var truncated = false

        for (file in files) {
            if (attempted >= limits.maxFiles) {
                truncated = true
                break
            }
            if (isCancelled()) break
            attempted++

            var document: OrgDocument? = null
            var documentLoaded = false
            try {
                store.openReader(rootId, file).use { reader ->
                    var lineNumber = 0
                    while (true) {
                        val line = reader.readLine() ?: break
                        val match = lineMatcher.match(line)
                        if (match is ContentMatch.InvalidRegex) {
                            return ContentSearchScanResult(
                                invalidRegexMessage = match.message,
                                filesScanned = attempted - skipped,
                                skippedFiles = skipped,
                            )
                        }
                        if (match is ContentMatch.Found) {
                            if (!documentLoaded) {
                                document = loadDocument(rootId, file)
                                documentLoaded = true
                            }
                            hits += ContentSearchHit(
                                filePath = file,
                                startLine = lineNumber,
                                text = line,
                                spans = match.spans,
                                headline = document?.let { HeadlineOwner.ownerOf(it, lineNumber) },
                            )
                            if (hits.size >= limits.maxMatches) {
                                truncated = true
                                break
                            }
                        }
                        lineNumber++
                    }
                }
            } catch (error: IOException) {
                // Missing/unreadable/broken-UTF-8 file: warn through the
                // counter and keep going (S-020 §8).
                skipped++
            }
            if (truncated) break
        }

        return ContentSearchScanResult(
            hits = hits,
            truncated = truncated,
            filesScanned = attempted - skipped,
            skippedFiles = skipped,
        )
    }

    /** Scans every `.org` file of the mirror root, sorted by path. */
    fun scanAll(
        rootId: String,
        query: SearchQuery,
        isCancelled: () -> Boolean = { false },
    ): ContentSearchScanResult =
        scan(rootId, query, orgFiles(rootId), isCancelled)

    /** Scans only one mirrored file («Текущий файл»). */
    fun scanFile(
        rootId: String,
        relativePath: String,
        query: SearchQuery,
        isCancelled: () -> Boolean = { false },
    ): ContentSearchScanResult =
        scan(rootId, query, listOf(relativePath), isCancelled)

    /** The `.org` files of the mirror root (manifest/temp files excluded). */
    fun orgFiles(rootId: String): List<String> =
        store.listRelativeFiles(rootId).filter { it.endsWith(ORG_EXTENSION) }

    private fun loadDocument(rootId: String, relativePath: String): OrgDocument? = try {
        documents.load(rootId, relativePath)
    } catch (_: Exception) {
        // The scan must continue even if the model cannot be built.
        null
    }

    companion object {
        const val ORG_EXTENSION: String = ".org"

        /**
         * Production wiring: reads the file a second time (only for files with
         * hits) and parses it through the shared cache (S-015 FR-5, ADR-0017).
         *
         * @param keywords the TODO keyword set of the app (S-021 FR-9): the same
         *   set as in the outline, so both share the entries of the parse cache.
         */
        fun forMirror(
            store: MirrorStore,
            parseCache: RustParseCache? = null,
            limits: ContentSearchLimits = ContentSearchLimits(),
            keywords: () -> TodoKeywordSet = { TodoKeywordSet.DEFAULT },
        ): MirrorContentSearch = MirrorContentSearch(
            store = store,
            documents = ContentDocumentProvider { rootId, relativePath ->
                val bytes = store.read(rootId, relativePath)
                if (parseCache != null) {
                    OrgDocumentReader.readCached(
                        input = ByteArrayInputStream(bytes),
                        path = relativePath,
                        cache = parseCache,
                        keywords = keywords(),
                    )
                } else {
                    OrgDocumentReader.read(
                        input = ByteArrayInputStream(bytes),
                        path = relativePath,
                        keywords = keywords(),
                    )
                }
            },
            limits = limits,
        )
    }
}
