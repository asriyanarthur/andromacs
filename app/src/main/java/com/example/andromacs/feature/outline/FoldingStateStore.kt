package com.example.andromacs.feature.outline

import com.example.andromacs.core.parser.FoldingState
import com.example.andromacs.core.parser.FoldingStatePersistence
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * App-private persistent folding store between sessions (S-046 FR-2/FR-3/FR-6/FR-7,
 * T-264 круг 2): one text file `filesDir/andromacs-folding.el` in the restricted
 * elisp subset that [FoldingStatePersistence] reads/writes (FR-4).
 *
 * The cache is held in memory as `Map<path, FoldingState>` (NFR-3): [loadOnce]
 * reads the file lazily once per process, mutations [scheduleWrite] update the
 * in-memory map and coalesce a full-snapshot write (~1 s single-flight), and
 * [flushOnStop] writes immediately (best-effort, FR-3). Before every write the
 * snapshot is GC'ed against [livePaths] (FR-6): keys whose mirror path no longer
 * exists are dropped; an empty map means the file is deleted, not written.
 *
 * The store is a plain Kotlin component (no Android APIs): the file lives in the
 * app-private `filesDir` passed from the container; [livePaths] is supplied by
 * the :app wiring (mirror file paths, one per root).
 *
 * Failures never propagate (FR-7): unreadable/corrupt file → empty map on read,
 * write/flush errors are swallowed (the in-memory folding keeps working — the
 * v1 in-session path is unaffected).
 */
class FoldingStateStore(
    private val file: File,
    private val livePaths: () -> Set<String>,
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineContext = kotlinx.coroutines.Dispatchers.IO,
) {
    companion object {
        const val FILE_NAME = "andromacs-folding.el"
        private const val DEBOUNCE_MS = 1_000L
        private const val TEMP_SUFFIX = ".tmp"
    }

    @Volatile private var cache: Map<String, FoldingState>? = null
    @Volatile private var pendingWrite: Job? = null

    /** FR-1: reads the file once per process (lazy); missing/corrupt → empty map. */
    suspend fun loadOnce(): Map<String, FoldingState> {
        cache?.let { return it }
        val read = readFileSafe()
        cache = read
        return read
    }

    /** FR-2: coalesced full-snapshot write; the path's latest snapshot wins. */
    fun scheduleWrite(path: String, snapshot: FoldingState) {
        val current = cache ?: emptyMap()
        cache = current + (path to snapshot)
        pendingWrite?.cancel()
        pendingWrite = scope.launch {
            delay(DEBOUNCE_MS)
            writeSnapshot()
        }
    }

    /** FR-3: immediate best-effort flush (screen ON_STOP); cancels the debounce. */
    suspend fun flushOnStop() {
        pendingWrite?.cancel()
        pendingWrite = null
        try {
            writeSnapshot()
        } catch (_: Exception) {
            // FR-7: best-effort — an onStop write must never throw.
        }
    }

    /** Resets the in-memory cache (tests / process-level reinit). Not in the hot path. */
    fun resetForTest() {
        pendingWrite?.cancel()
        pendingWrite = null
        cache = null
    }

    private suspend fun readFileSafe(): Map<String, FoldingState> =
        withContext(ioDispatcher) {
            try {
                if (!file.exists()) emptyMap() else FoldingStatePersistence.read(file.readLines())
            } catch (_: IOException) {
                emptyMap()
            } catch (_: SecurityException) {
                emptyMap()
            } catch (_: Exception) {
                emptyMap()
            }
        }

    private suspend fun writeSnapshot() {
        val map = cache ?: return
        withContext(ioDispatcher) {
            try {
                val live = livePaths()
                val gcMap = map.filterKeys { it in live }
                val lines = FoldingStatePersistence.write(gcMap)
                if (lines.isEmpty()) {
                    try {
                        file.delete()
                    } catch (_: Exception) {
                        // GC to an empty state: deleting is best-effort too.
                    }
                    return@withContext
                }
                val parent = file.parentFile
                if (parent != null && !parent.exists()) parent.mkdirs()
                val tmp = File(parent, file.name + TEMP_SUFFIX)
                try {
                    tmp.writeText(lines.joinToString("\n") + "\n")
                    val moved = tmp.renameTo(file)
                    if (!moved) {
                        Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE)
                    }
                } finally {
                    if (tmp.exists()) tmp.delete()
                }
            } catch (_: Exception) {
                // FR-7: a failed write never breaks v1 in-session folding.
            }
        }
    }
}
