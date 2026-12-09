package com.example.andromacs.core.git

import com.example.andromacs.core.io.mirror.rootIdToDirName
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.logging.EventKind
import com.example.andromacs.core.logging.TimingOutcome
import com.example.andromacs.core.mirror.AndroidMirrorStore
import com.example.andromacs.core.settings.FolderSettings
import com.example.andromacs.core.settings.FolderSettingsRepository
import java.io.File
import java.nio.file.Path
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Availability of the org history for the versions screen (S-035 FR-D/FR-E,
 * T-194).
 */
enum class HistoryStatus {
    /** Folder, mirror and `git_history_enabled` are all in place. */
    AVAILABLE,

    /** `git_history_enabled` is off: no commits, the screen offers to enable it. */
    DISABLED,

    /** No folder selected or the mirror is off/missing. */
    UNAVAILABLE,
}

/**
 * Auto-commit service for the private org mirror (S-035 FR-B/FR-C/FR-H/FR-I,
 * T-193; ADR-0022).
 *
 * Two triggers feed one [GitHistory] per folder root:
 * - [onSaved] — every successful save/resolve/capture/refile through
 *   [com.example.andromacs.core.mirror.SafSavePipeline]; the batch is committed
 *   after [debounceMillis] of quiet, so a burst collapses into one commit
 *   `save: <≤3 paths> [ … +N]`;
 * - [onSynced] — the end of a [com.example.andromacs.core.mirror.SafMirrorSyncEngine]
 *   sync: the pending debounce is dropped and everything is committed at once
 *   as `sync`.
 * [flush] commits a pending `save` batch immediately (`MainActivity.onStop`).
 *
 * Layout (ADR-0022 §3): gitdir `filesDir/git/<rootDir>` **outside** the work
 * tree `filesDir/mirror/<rootDir>`, so mirror rebuilds and orphan cleanup never
 * destroy history. `<rootDir>` is [rootIdToDirName] — the same mapping the
 * [com.example.andromacs.core.io.mirror.MirrorStore] uses.
 *
 * Safety contract:
 * - all git work runs on [ioDispatcher] under [gitMutex]; it is **never**
 *   performed inside the mirror mutex (the save callback does not commit);
 * - nothing here throws: settings/IO/JGit failures become a `git.error`
 *   journal event, save and sync keep working (FR-H);
 * - perf records follow the returned value (T-346): `Failed`/`Corrupt` →
 *   `outcome=failure`; a commit skipped because the history is off is a
 *   no-op (`outcome=success`); a settings/open error during a commit
 *   attempt is a `failure` next to its `git.error` line;
 * - history is a no-op while the mirror is off, no folder is selected, the
 *   mirror directory does not exist or `git_history_enabled` is off — the
 *   setting is read again on every operation, so switching it off stops
 *   commits without an app restart.
 *
 * `history`/`content`/`commitNowSync`/`resetHistory` are the read/repair API
 * used by the versions screen (T-194).
 */
class GitVersioning(
    filesDir: File,
    private val settingsRepository: FolderSettingsRepository,
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val debounceMillis: Long = DEFAULT_DEBOUNCE_MILLIS,
    private val historyFactory: (gitDir: Path, workTree: Path) -> GitHistory = { gitDir, workTree ->
        JGitHistory.open(gitDir, workTree)
    },
) {

    private val gitBaseDir = File(filesDir, GIT_DIR_NAME)
    private val mirrorBaseDir = File(filesDir, AndroidMirrorStore.MIRROR_DIR_NAME)

    /** Serialises every git operation; independent of the mirror mutex (T-029). */
    private val gitMutex = Mutex()

    /** Guards the cached history instance and the pending save batch. */
    private val stateLock = Any()

    private var cachedHistory: GitHistory? = null
    private var cachedRootId: String? = null

    private var pendingRootId: String? = null
    private val pendingPaths = LinkedHashSet<String>()
    private var pendingJob: Job? = null

    /**
     * Records a successful mirror write of [relativePath] and (re)starts the
     * debounce. Never suspends and never touches git: the caller holds the
     * mirror mutex, so doing work here would lengthen the critical section
     * (FR-B, NFR-1).
     */
    fun onSaved(rootId: String, relativePath: String) {
        if (rootId.isBlank() || relativePath.isBlank()) return
        synchronized(stateLock) {
            if (pendingRootId != rootId) {
                // A different root: the old batch belongs to another repository.
                pendingPaths.clear()
                pendingRootId = rootId
            }
            pendingPaths += relativePath
            pendingJob?.cancel()
            val job = scope.launch(start = CoroutineStart.LAZY) {
                delay(debounceMillis)
                val request = synchronized(stateLock) {
                    pendingJob = null
                    snapshotPending()
                } ?: return@launch
                runCommit(request.rootId, SAVE_TRIGGER, saveMessage(request.paths))
            }
            pendingJob = job
            job.start()
        }
    }

    /**
     * Called after a successful mirror sync (FR-C): drops the pending save
     * debounce and commits the whole work tree as `sync` (nothing to commit is
     * a silent no-op). The commit runs on [scope], so the sync caller — which
     * is already outside the mirror mutex — is not delayed.
     */
    fun onSynced(rootId: String) {
        if (rootId.isBlank()) return
        synchronized(stateLock) {
            pendingJob?.cancel()
            pendingJob = null
            pendingPaths.clear()
            pendingRootId = null
        }
        scope.launch { runCommit(rootId, SYNC_TRIGGER, SYNC_MESSAGE) }
    }

    /**
     * Commits a pending `save` batch right away — `MainActivity.onStop`
     * (FR-B: leaving the app must not lose the debounced commit).
     */
    fun flush() {
        val request = synchronized(stateLock) {
            pendingJob?.cancel()
            pendingJob = null
            snapshotPending()
        } ?: return
        scope.launch { runCommit(request.rootId, FLUSH_TRIGGER, saveMessage(request.paths)) }
    }

    /**
     * Read-only availability check for the versions screen and the outline
     * menu entry (S-035 FR-D, T-194). No JGit call: only the settings and the
     * mirror directory are inspected. Never throws.
     */
    suspend fun status(): HistoryStatus {
        return try {
            val settings = readSettings() ?: return HistoryStatus.UNAVAILABLE
            if (!settings.mirrorEnabled) return HistoryStatus.UNAVAILABLE
            if (!settings.gitHistoryEnabled) return HistoryStatus.DISABLED
            val rootId = settings.folderRootId?.takeUnless { it.isBlank() }
                ?: return HistoryStatus.UNAVAILABLE
            val dirName = rootIdToDirName(rootId) ?: return HistoryStatus.UNAVAILABLE
            if (File(mirrorBaseDir, dirName).isDirectory) {
                HistoryStatus.AVAILABLE
            } else {
                HistoryStatus.UNAVAILABLE
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            logError(OP_SETTINGS, error.message)
            HistoryStatus.UNAVAILABLE
        }
    }

    /** Commits touching [relativePath], newest first (T-194). */
    suspend fun history(
        relativePath: String,
        limit: Int = GitHistory.DEFAULT_HISTORY_LIMIT,
    ): HistoryResult {
        return try {
            // T-346: failures come back as values (FR-H) — the perf outcome
            // follows the returned result.
            AppLog.measureSuspend<HistoryResult>(
                PERF_HISTORY,
                mapOf(ATTR_OPERATION to OP_HISTORY),
                outcomeOf = { result -> perfOutcome(result) },
            ) {
                gitMutex.withLock {
                    withContext(ioDispatcher) {
                        val history = (historyForCurrentRoot() as? HistoryLookup.Open)?.history
                            ?: return@withContext HistoryResult.Failed(UNAVAILABLE_MESSAGE)
                        history.history(relativePath, limit).also { logResult(OP_HISTORY, it) }
                    }
                }
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            logError(OP_HISTORY, error.message)
            HistoryResult.Failed(error.message ?: UNAVAILABLE_MESSAGE)
        }
    }

    /** Bytes of [relativePath] in [commitHash] (T-194); never throws. */
    suspend fun content(relativePath: String, commitHash: String): ContentResult {
        return try {
            // T-346: the outcome follows the returned result; `Missing` is an
            // answer, not an error.
            AppLog.measureSuspend<ContentResult>(
                PERF_CONTENT,
                mapOf(ATTR_OPERATION to OP_CONTENT),
                outcomeOf = { result -> perfOutcome(result) },
            ) {
                gitMutex.withLock {
                    withContext(ioDispatcher) {
                        val history = (historyForCurrentRoot() as? HistoryLookup.Open)?.history
                            ?: return@withContext ContentResult.Failed(UNAVAILABLE_MESSAGE)
                        history.content(relativePath, commitHash).also { logResult(OP_CONTENT, it) }
                    }
                }
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            logError(OP_CONTENT, error.message)
            ContentResult.Failed(error.message ?: UNAVAILABLE_MESSAGE)
        }
    }

    /**
     * Explicit commit with a caller-defined [trigger]/[message] (T-194 uses it
     * for `pre-restore`/`restore`). `null` when the history is unavailable.
     */
    suspend fun commitNowSync(trigger: String, message: String): CommitResult? {
        val rootId = currentRootId() ?: return null
        return runCommit(rootId, trigger, message)
    }

    /**
     * Drops the gitdir of the current root and recreates it with a baseline
     * commit of the current mirror (FR-H "Сбросить историю"). Work-tree files
     * are never touched.
     */
    suspend fun resetHistory(): CommitResult {
        return try {
            // T-346 (m-5): a failed reset is a value too (FR-H).
            AppLog.measureSuspend<CommitResult>(
                PERF_COMMIT,
                mapOf(ATTR_TRIGGER to RESET_TRIGGER),
                outcomeOf = { result -> perfOutcome(result) },
            ) {
                gitMutex.withLock {
                    withContext(ioDispatcher) {
                        val history = (historyForCurrentRoot() as? HistoryLookup.Open)?.history
                            ?: return@withContext CommitResult.Failed(UNAVAILABLE_MESSAGE)
                        val result = try {
                            history.reset()
                        } catch (cancellation: CancellationException) {
                            throw cancellation
                        } catch (error: Exception) {
                            CommitResult.Failed(error.message ?: error.describe())
                        }
                        logResult(OP_RESET, result)
                        result
                    }
                }
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            logError(OP_RESET, error.message)
            CommitResult.Failed(error.message ?: UNAVAILABLE_MESSAGE)
        }
    }

    // --- internals ---------------------------------------------------------

    /**
     * What a commit attempt came to; the public value is [result] (`null` =
     * history unavailable, as before T-346).
     */
    private sealed interface CommitAttempt {
        data class Done(val value: CommitResult) : CommitAttempt

        /**
         * Nothing was committed because the history is unavailable. [failed]
         * separates a no-op by design (history off, no folder or mirror) from
         * a settings/open error — the latter is a failure of the requested
         * commit and already has its own `git.error` line.
         */
        data class Unavailable(val failed: Boolean) : CommitAttempt

        val result: CommitResult? get() = (this as? Done)?.value
    }

    /** Outcome of resolving the [GitHistory] of a root. */
    private sealed interface HistoryLookup {
        class Open(val history: GitHistory) : HistoryLookup

        /** History is off or there is nothing to version (no folder or mirror). */
        data object Off : HistoryLookup

        /** Settings could not be read or the repository could not be opened. */
        data object Broken : HistoryLookup
    }

    private data class PendingCommit(val rootId: String, val paths: List<String>)

    /** Takes and clears the pending batch; the caller holds [stateLock]. */
    private fun snapshotPending(): PendingCommit? {
        val rootId = pendingRootId
        if (rootId == null || pendingPaths.isEmpty()) {
            pendingPaths.clear()
            pendingRootId = null
            return null
        }
        val request = PendingCommit(rootId, pendingPaths.toList())
        pendingPaths.clear()
        pendingRootId = null
        return request
    }

    /**
     * Commits everything staged in the work tree of [rootId]. Returns `null`
     * when the history is unavailable; `NothingToCommit` is silent.
     */
    private suspend fun runCommit(rootId: String, trigger: String, message: String): CommitResult? {
        return try {
            AppLog.measureSuspend<CommitAttempt>(
                PERF_COMMIT,
                mapOf(ATTR_TRIGGER to trigger),
                // T-345/T-346: commitAll reports failure as a value (FR-H: never
                // throws upstream) — the perf outcome must reflect the result,
                // not just the absence of an exception.
                outcomeOf = { attempt -> perfOutcome(attempt) },
            ) {
                gitMutex.withLock {
                    withContext(ioDispatcher) {
                        val settings = readSettings()
                            ?: return@withContext CommitAttempt.Unavailable(failed = true)
                        when (val lookup = historyFor(settings, rootId)) {
                            is HistoryLookup.Open ->
                                CommitAttempt.Done(commitAll(lookup.history, message))

                            HistoryLookup.Off -> CommitAttempt.Unavailable(failed = false)
                            HistoryLookup.Broken -> CommitAttempt.Unavailable(failed = true)
                        }
                    }
                }
            }.result
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            // FR-H: a git failure is a journal line, never an exception upstream.
            logError(OP_COMMIT, error.message)
            CommitResult.Failed(error.message ?: UNAVAILABLE_MESSAGE)
        }
    }

    /** [GitHistory.commitAll] under the FR-H guard: an exception becomes [CommitResult.Failed]. */
    private fun commitAll(history: GitHistory, message: String): CommitResult =
        try {
            history.commitAll(message)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            CommitResult.Failed(error.message ?: error.describe())
        }.also { logResult(OP_COMMIT, it) }

    /**
     * The [GitHistory] for the current root, opened lazily and re-opened when
     * the root changes (ADR-0022 §8: another root keeps its own repository).
     */
    private suspend fun historyForCurrentRoot(): HistoryLookup {
        val settings = readSettings() ?: return HistoryLookup.Broken
        val rootId = settings.folderRootId?.takeUnless { it.isBlank() }
            ?: return HistoryLookup.Off
        return historyFor(settings, rootId)
    }

    private suspend fun historyFor(settings: FolderSettings, rootId: String): HistoryLookup {
        if (!settings.mirrorEnabled || !settings.gitHistoryEnabled) return HistoryLookup.Off
        val dirName = rootIdToDirName(rootId) ?: return HistoryLookup.Off
        val workTree = File(mirrorBaseDir, dirName)
        // No mirror → nothing to version (and no directory to create here).
        if (!workTree.isDirectory) return HistoryLookup.Off

        synchronized(stateLock) {
            cachedHistory?.let { if (cachedRootId == rootId) return HistoryLookup.Open(it) }
        }

        val gitDir = File(gitBaseDir, dirName)
        val history = try {
            historyFactory(gitDir.toPath(), workTree.toPath())
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            logError(OP_OPEN, error.message)
            return HistoryLookup.Broken
        }

        synchronized(stateLock) {
            if (cachedHistory !== history) cachedHistory?.close()
            cachedHistory = history
            cachedRootId = rootId
        }
        return HistoryLookup.Open(history)
    }

    private suspend fun currentRootId(): String? {
        val settings = readSettings() ?: return null
        if (!settings.mirrorEnabled || !settings.gitHistoryEnabled) return null
        return settings.folderRootId?.takeUnless { it.isBlank() }
    }

    /**
     * Settings are re-read for every operation: switching `git_history_enabled`
     * off must stop commits immediately, without an app restart (FR-D).
     */
    private suspend fun readSettings(): FolderSettings? = try {
        settingsRepository.readFolderSettings()
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (error: Exception) {
        logError(OP_SETTINGS, error.message)
        null
    }

    private fun logResult(operation: String, result: CommitResult) {
        when (result) {
            is CommitResult.Committed, CommitResult.NothingToCommit -> Unit
            is CommitResult.Corrupt -> logError(operation, result.message)
            is CommitResult.Failed -> logError(operation, result.message)
        }
    }

    private fun logResult(operation: String, result: HistoryResult) {
        when (result) {
            is HistoryResult.Success -> Unit
            is HistoryResult.Corrupt -> logError(operation, result.message)
            is HistoryResult.Failed -> logError(operation, result.message)
        }
    }

    private fun logResult(operation: String, result: ContentResult) {
        when (result) {
            is ContentResult.Success, ContentResult.Missing -> Unit
            is ContentResult.Corrupt -> logError(operation, result.message)
            is ContentResult.Failed -> logError(operation, result.message)
        }
    }

    private fun logError(operation: String, reason: String?) {
        AppLog.event(
            EVENT_ERROR,
            EventKind.ERROR,
            mapOf(ATTR_OPERATION to operation, ATTR_REASON to (reason ?: "unknown")),
        )
    }

    private fun Throwable.describe(): String =
        message ?: javaClass.simpleName

    companion object {
        const val GIT_DIR_NAME: String = "git"

        /** Debounce before a save batch is committed (S-035 FR-B). */
        const val DEFAULT_DEBOUNCE_MILLIS: Long = 30_000L

        private const val MAX_MESSAGE_PATHS = 3
        private const val SAVE_PREFIX = "save: "
        private const val SYNC_TRIGGER = "sync"
        private const val SYNC_MESSAGE = "sync"
        private const val SAVE_TRIGGER = "save"
        private const val FLUSH_TRIGGER = "flush"
        private const val RESET_TRIGGER = "reset"

        private const val PERF_COMMIT = "perf.git.commit"
        private const val PERF_HISTORY = "perf.git.history"
        private const val PERF_CONTENT = "perf.git.content"
        private const val EVENT_ERROR = "git.error"

        private const val OP_OPEN = "open"
        private const val OP_COMMIT = "commit"
        private const val OP_HISTORY = "history"
        private const val OP_CONTENT = "content"
        private const val OP_RESET = "reset"
        private const val OP_SETTINGS = "settings"

        private const val ATTR_TRIGGER = "trigger"
        private const val ATTR_OPERATION = "operation"
        private const val ATTR_REASON = "reason"

        private const val UNAVAILABLE_MESSAGE = "git history is unavailable"

        /**
         * Perf outcome of an operation that reports failure as a value
         * (T-345/T-346; FR-H: nothing throws upstream, so the absence of an
         * exception says nothing about the result).
         */
        private fun perfOutcome(result: CommitResult): TimingOutcome = when (result) {
            is CommitResult.Committed, CommitResult.NothingToCommit -> TimingOutcome.SUCCESS
            is CommitResult.Failed, is CommitResult.Corrupt -> TimingOutcome.FAILURE
        }

        private fun perfOutcome(result: HistoryResult): TimingOutcome = when (result) {
            is HistoryResult.Success -> TimingOutcome.SUCCESS
            is HistoryResult.Corrupt, is HistoryResult.Failed -> TimingOutcome.FAILURE
        }

        /** `Missing` is an answer (the path did not exist in that commit), not an error. */
        private fun perfOutcome(result: ContentResult): TimingOutcome = when (result) {
            is ContentResult.Success, ContentResult.Missing -> TimingOutcome.SUCCESS
            is ContentResult.Corrupt, is ContentResult.Failed -> TimingOutcome.FAILURE
        }

        /**
         * A commit that was skipped because the history is off is a no-op by
         * design (success, no error); a settings/open error is a failure of
         * the requested commit (T-346, AC-2).
         */
        private fun perfOutcome(attempt: CommitAttempt): TimingOutcome = when (attempt) {
            is CommitAttempt.Done -> perfOutcome(attempt.value)
            is CommitAttempt.Unavailable ->
                if (attempt.failed) TimingOutcome.FAILURE else TimingOutcome.SUCCESS
        }

        /**
         * `save: a, b, c` for up to three paths, `save: a, b, c … +N` beyond
         * that (S-035 FR-B).
         */
        fun saveMessage(paths: Collection<String>): String {
            val all = paths.toList()
            val shown = all.take(MAX_MESSAGE_PATHS).joinToString(separator = ", ")
            val rest = all.size - MAX_MESSAGE_PATHS
            return if (rest > 0) {
                "$SAVE_PREFIX$shown … +$rest"
            } else {
                SAVE_PREFIX + shown
            }
        }
    }
}
