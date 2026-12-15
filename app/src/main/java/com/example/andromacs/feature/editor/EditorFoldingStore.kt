package com.example.andromacs.feature.editor

import android.content.Context
import com.example.andromacs.core.parser.FoldingState
import com.example.andromacs.core.parser.FoldingStatePersistence
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Cross-session folding state of one open buffer (T-388, S-066 FR-8; the
 * store format itself is S-046/T-264). An implementation must distinguish
 * "no entry for the path" ([load] returns `null` — `#+STARTUP` applies) from
 * an entry with an empty state (the user touched folding; everything stays
 * expanded).
 */
interface EditorFoldingStore {

    /** `null` — the path has no entry; `FoldingState()` — "touched, expanded". */
    suspend fun load(relativePath: String): FoldingState?

    /** Writes the state of [relativePath]; other entries must survive. */
    suspend fun save(relativePath: String, state: FoldingState)
}

/**
 * The app-private `filesDir/andromacs-folding.el` store: the exact format
 * [FoldingStatePersistence] reads and writes (restricted elisp subset, never
 * evaluated). I/O stays on [ioDispatcher]; writes are atomic and, when the
 * mirror index is available, garbage-collect deleted paths (S-046 FR-6/NFR-2).
 * A broken file degrades to "no entry" — folding never blocks the editor.
 */
class FileEditorFoldingStore(
    context: Context,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    /** Current mirror index; `null`/failure preserves entries (fail-open GC). */
    private val livePaths: (suspend () -> Set<String>)? = null,
    /** Test seam: a failed temporary write must leave the old file intact. */
    private val tempWriter: (File, String) -> Unit = { file, text -> file.writeText(text) },
) : EditorFoldingStore {

    private val file: File = File(context.filesDir, STORE_FILE)

    override suspend fun load(relativePath: String): FoldingState? = storeMutex.withLock {
        withContext(ioDispatcher) {
            if (!file.isFile) return@withContext null
            val map = FoldingStatePersistence.read(file.readLines())
            if (relativePath in map) map.getValue(relativePath) else null
        }
    }

    override suspend fun save(relativePath: String, state: FoldingState) {
        // All instances share the process lock: read-modify-write of two paths
        // must not lose one entry, and the per-VM ordered jobs decide recency.
        storeMutex.withLock {
            withContext(ioDispatcher) {
                val existing = if (file.isFile) FoldingStatePersistence.read(file.readLines()) else linkedMapOf()
                val live = try {
                    livePaths?.invoke()
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Exception) {
                    null // an unavailable index must not erase the whole store
                }
                val next = LinkedHashMap(existing)
                if (live != null) {
                    next.keys.retainAll(live + relativePath)
                }
                next[relativePath] = state
                val lines = FoldingStatePersistence.write(next)
                if (lines.isEmpty()) {
                    file.delete()
                } else {
                    file.parentFile?.mkdirs()
                    writeAtomically(lines.joinToString("\n", postfix = "\n"))
                }
            }
        }
    }

    /** Temp + atomic rename: a kill/failure never truncates the valid snapshot. */
    private fun writeAtomically(text: String) {
        val temporary = File(file.parentFile, "${file.name}.tmp")
        try {
            tempWriter(temporary, text)
            Files.move(
                temporary.toPath(),
                file.toPath(),
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING,
            )
        } finally {
            if (temporary.exists()) temporary.delete()
        }
    }

    private companion object {
        const val STORE_FILE = "andromacs-folding.el"
        val storeMutex = Mutex()
    }
}
