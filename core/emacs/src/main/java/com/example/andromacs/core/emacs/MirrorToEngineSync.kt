package com.example.andromacs.core.emacs

import com.example.andromacs.core.io.mirror.FileState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** Result of one mirror→engine reconciliation (T-049). */
sealed interface MirrorEngineSyncOutcome {

    data class Synced(val indexed: Int, val changed: Int) : MirrorEngineSyncOutcome

    /** Engine is not AVAILABLE; nothing was sent and nothing is queued. */
    data object EngineUnavailable : MirrorEngineSyncOutcome

    data class Failed(val reason: String) : MirrorEngineSyncOutcome
}

/**
 * Pushes mirror revisions to the engine without ever sending file contents
 * (ADR-0006, T-049).
 *
 * State is the engine's known revision per path, kept in memory:
 * - a path unknown to the engine → `file/index(path, hash, revision)`;
 * - a known path with a new revision → `file/changed(path, revision)` with no
 *   patch/range (the engine re-reads the mirror itself; the mirror sync has no
 *   line-level patch to send);
 * - unchanged revision → nothing;
 * - removed path → forgotten locally (the v1 protocol has no `file/delete`).
 *
 * The manifest is the source of truth: [reconcile] diffs the **current**
 * manifest against [known], so events are never accumulated while the engine is
 * down. The next successful reconciliation re-indexes exactly the files whose
 * revisions differ (and after a process restart everything is re-indexed — the
 * safe default). A failed call stops the pass; successfully sent paths are kept
 * so the next pass resumes where it stopped.
 *
 * All calls are serialized by a [Mutex]: mirror sync and editor save may both
 * try to notify the engine.
 */
class MirrorToEngineSync(
    private val engine: () -> EmacsEngine,
    private val timeout: Duration = DEFAULT_TIMEOUT,
) {

    private val mutex = Mutex()

    /** Revisions the engine has acknowledged; guarded by [mutex]. */
    private val known = mutableMapOf<String, Long>()

    /** `true` when every manifest file matches the engine's known revision. */
    suspend fun isFresh(manifest: FileState): Boolean = mutex.withLock {
        manifest.files.all { (path, tracked) -> known[path] == tracked.revision }
    }

    /** Sends everything the engine is missing for [manifest]. */
    suspend fun reconcile(manifest: FileState): MirrorEngineSyncOutcome = mutex.withLock {
        val current = engine()
        // Readiness restores a dead engine (S-063 FR-3.1); the settle phase of
        // a start never waits for this mutex, so there is no deadlock here.
        if (current.awaitAvailability() != EngineAvailability.AVAILABLE) {
            return MirrorEngineSyncOutcome.EngineUnavailable
        }

        // Deleted files cannot be communicated in v1; forget them locally so a
        // re-created path is indexed again.
        known.keys.retainAll(manifest.files.keys)

        var indexed = 0
        var changed = 0
        for ((path, tracked) in manifest.files) {
            if (!MirrorPath.isValid(path)) continue
            if (known[path] == tracked.revision) continue
            val wasKnown = path in known

            val result = try {
                if (wasKnown) {
                    current.fileChanged(
                        FileChangedParams(path = path, revision = tracked.revision),
                        timeout,
                    )
                } else {
                    current.fileIndex(
                        FileIndexParams(
                            path = path,
                            hash = tracked.fingerprint.sha256Hex,
                            revision = tracked.revision,
                        ),
                        timeout,
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                return MirrorEngineSyncOutcome.Failed(
                    error.message ?: error.javaClass.simpleName,
                )
            }

            when (result) {
                is EngineResult.Success -> {
                    known[path] = tracked.revision
                    if (wasKnown) changed++ else indexed++
                }

                is EngineResult.Failure ->
                    return MirrorEngineSyncOutcome.Failed(result.error.message)
            }
        }
        MirrorEngineSyncOutcome.Synced(indexed = indexed, changed = changed)
    }

    companion object {
        /** Per-call timeout: a local engine should answer index/change quickly. */
        val DEFAULT_TIMEOUT: Duration = 5.seconds
    }
}
