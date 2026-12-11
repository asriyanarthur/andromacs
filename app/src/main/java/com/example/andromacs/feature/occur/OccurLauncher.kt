package com.example.andromacs.feature.occur

import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.parser.OccurScan
import com.example.andromacs.core.parser.OccurScanResult
import com.example.andromacs.core.parser.OrgDocument
import com.example.andromacs.core.parser.OutlineFocus
import com.example.andromacs.core.parser.resolveFocus
import com.example.andromacs.feature.buffer.BufferRegistry
import com.example.andromacs.feature.buffer.BufferView
import com.example.andromacs.feature.buffer.OccurSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Corpus of one occur scan (S-041 FR-O2, T-239) — everything [OccurLauncher]
 * needs to know about the source buffer. Pure data, JVM-tested.
 *
 * @property path source file (jump target, FR-O4)
 * @property view screen the scan runs from (outline raw text / editor buffer)
 * @property lines the WHOLE buffer lines: outline — `rawText.lines()`
 *   (folding does NOT limit the scan), editor — `EditorBuffer.lines` of the
 *   VM (unsaved edits included)
 * @property startIndex first scanned line (active narrowing in either view)
 * @property endIndex exclusive end of the scanned range
 * @property accessibleEndOffset optional absolute UTF-16/LF narrowing end
 *   inside the last line (T-376): only the visible prefix is searched; the
 *   complete source line remains in `OccurMatch.sourceText` for occur-edit
 * @property dirty unsaved editor changes at scan time: the snapshot revision
 *   is `null` then (always potentially stale after a save, FR-O6)
 * @property editCount editor's edit counter at scan time (S-065 FR-5, T-368):
 *   the BUFFER-path stale token of occur-edit ([OccurSnapshot.sourceEditCount]);
 *   `null` — not an editor scan
 */
data class OccurSource(
    val path: String,
    val view: BufferView,
    val lines: List<String>,
    val startIndex: Int = 0,
    val endIndex: Int = lines.size,
    val dirty: Boolean = false,
    val editCount: Long? = null,
    val accessibleEndOffset: Int? = null,
)

/** Corpus helpers of the occur scan (S-041 FR-O2, T-239). */
object OccurCorpus {

    /**
     * Line range of the active narrowing focus, resolved against the CURRENT
     * document model (the `[startLine, endLine)` semantics of S-017 FR-3).
     * `null` — no focus (a sparse filter alone is not a narrowing range):
     * the scan covers the whole buffer. Folding never limits the scan.
     */
    fun narrowedRange(document: OrgDocument, focus: OutlineFocus?): IntRange? {
        val headline = focus?.let { resolveFocus(document.roots, it) } ?: return null
        return headline.startLine until headline.endLine
    }
}

/**
 * Public launch API of `M-x occur` (S-041 FR-O1/O2/O5/O7/O8, T-239): runs the
 * pure [OccurScan] outside the main thread and publishes the snapshot into
 * the `*Occur*` slot of the registry (replacement + MRU touch, FR-O5).
 * T-240 wires the M-x command to the route callbacks that call [run].
 *
 * A new run CANCELS the previous one (NFR-3, AC-D2); the scan time is
 * journalled as `perf.occur.scan` (FR-O8). The query text and the match
 * texts are NEVER journalled (FR-O7, ADR-0013) — only counts and flags.
 *
 * The caller supplies the [CoroutineScope] of the source screen: leaving the
 * screen cancels an unfinished scan, the result is never published then.
 */
class OccurLauncher(
    private val registry: BufferRegistry,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {

    private var job: Job? = null

    /**
     * Scans [source] for [query] (Java regex, OQ-034).
     *
     * - an invalid pattern calls [onInvalidRegex] with the user-facing
     *   message — the previous `*Occur*` results stay intact (FR-O1);
     * - a success replaces the slot, remembers the query for the dialog
     *   pre-fill, writes `ui.occur.run` and calls [onSuccess] (the route
     *   pushes `Screen.Occur` then);
     * - [revisionOf] reads the current mirror revision of the source file
     *   (both document repositories expose it); a dirty editor scan stores
     *   `null` instead (FR-O6).
     */
    fun run(
        scope: CoroutineScope,
        source: OccurSource,
        query: String,
        revisionOf: suspend (String) -> Long?,
        onInvalidRegex: (String) -> Unit,
        onSuccess: () -> Unit,
    ) {
        if (query.isBlank()) return
        job?.cancel()
        job = scope.launch {
            val result = try {
                AppLog.measureSuspend(PERF_OCCUR_SCAN) {
                    withContext(ioDispatcher) {
                        OccurScan.scan(
                            lines = source.lines,
                            query = query,
                            startIndex = source.startIndex,
                            endIndex = source.endIndex,
                            accessibleEndOffset = source.accessibleEndOffset,
                        )
                    }
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                // The scan is a pure function; a failure here is structural
                // (dispatcher/cancellation plumbing) — surface it inline
                // instead of crashing, the previous results stay intact.
                onInvalidRegex(error.message ?: "occur scan failed")
                return@launch
            }
            when (result) {
                is OccurScanResult.InvalidRegex -> onInvalidRegex(result.message)
                is OccurScanResult.Success -> {
                    val revision = if (source.dirty) {
                        null
                    } else {
                        withContext(ioDispatcher) { revisionOf(source.path) }
                    }
                    registry.lastOccurQuery = query
                    registry.setOccur(
                        OccurSnapshot(
                            sourcePath = source.path,
                            sourceView = source.view,
                            query = query,
                            matches = result.matches,
                            truncated = result.truncated,
                            sourceRevision = revision,
                            // S-065 FR-5 (T-368): stale-токен buffer-path и
                            // диапазон скана (сужение) — для apply/перескана.
                            sourceEditCount = source.editCount,
                            scanStart = source.startIndex,
                            scanEndExclusive = source.endIndex,
                            scanEndOffset = source.accessibleEndOffset,
                        ),
                    )
                    AppLog.event(
                        "ui.occur.run",
                        attributes = mapOf(
                            "matches" to result.matches.size.toString(),
                            "truncated" to result.truncated.toString(),
                        ),
                    )
                    onSuccess()
                }
            }
        }
    }

    private companion object {
        /** FR-O8: scan time of one buffer (budget ≤ 300 ms / 1 MB, S-041 §10). */
        const val PERF_OCCUR_SCAN = "perf.occur.scan"
    }
}