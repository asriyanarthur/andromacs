package com.example.andromacs.core.index

import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.logging.EventKind
import com.example.andromacs.core.parser.IndexResult
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** What asked for an index pass (S-025 FR-2); diagnostics/tests only. */
enum class IndexInvalidateReason(val wire: String) {
    /** An in-app save (editor, capture, refile, clock, properties — T-129/M27). */
    SAVE("save"),
    CAPTURE("capture"),
    /** A mirror sync finished (`MirrorSyncWorker`, `FolderSetupViewModel`). */
    SYNC("sync"),
    /** The TODO keyword set changed (S-021 FR-10, T-120). */
    KEYWORDS("keywords"),
    /** The user asked for a reindex from the UI. */
    MANUAL("manual"),
    /** `IndexWorker` (WorkManager). */
    WORKER("worker"),
}

/** Summary of one pass as the coordinator needs it for the status/journal. */
data class IndexPassReport(
    val result: IndexResult,
    val files: Int,
    val headlines: Int = 0,
    val withDate: Int = 0,
    val nullDate: Int = 0,
    val finishedAtMillis: Long,
)

/** The single pass implementation ([SafOrgIndexer]) behind the coordinator. */
interface IndexPassRunner {
    suspend fun run(onStatus: (IndexStatus) -> Unit): IndexPassReport
}

/** Outcome of a pass requested through [IndexCoordinator]. */
sealed interface IndexPassOutcome {
    data class Success(val report: IndexPassReport) : IndexPassOutcome

    data class Failure(val error: Exception) : IndexPassOutcome
}

/**
 * The single execution point of the Org index pass (S-025 FR-2…FR-5).
 *
 * Every trigger — an in-app save, a finished sync, a changed TODO keyword set,
 * `IndexWorker` — goes through [invalidate]/[run]; [SafOrgIndexer] (via
 * [IndexPassRunner]) only contains the pass body. The coordinator:
 *
 * - serializes passes with the shared `mirrorMutex` (the same mutex
 *   sync/save-back use, T-029);
 * - coalesces a burst: while a pass runs, **any** number of invalidations
 *   collapse into at most **one** pending pass (FR-3);
 * - publishes [IndexStatus] and the `perf.index.pass` journal record — no one
 *   else does (FR-2/FR-6);
 * - keeps the M27 immediacy: [invalidate] starts the pass right away on the
 *   application scope instead of waiting for WorkManager (FR-5).
 *
 * Failures are published as an error status (as before) and reported through
 * [IndexPassOutcome.Failure], so `IndexWorker` can still return `retry`
 * (FR-7).
 */
class IndexCoordinator(
    private val scope: CoroutineScope,
    private val statusStore: IndexStatusStore,
    private val mirrorMutex: Mutex,
    private val pass: IndexPassRunner,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {

    /** Guards [running]/[pending] only; the pass itself is under [mirrorMutex]. */
    private val stateLock = Mutex()

    private var running = false
    private var pending: PassRequest? = null

    private class PassRequest(val reason: IndexInvalidateReason) {
        val waiters = mutableListOf<CompletableDeferred<IndexPassOutcome>>()
    }

    /**
     * Fire-and-forget invalidation: the pass starts immediately on [scope] and
     * does not delay the caller (the save pipeline holds `mirrorMutex`, so the
     * pass waits for it just like before, T-129).
     */
    fun invalidate(reason: IndexInvalidateReason) {
        scope.launch {
            val request = PassRequest(reason)
            if (submit(request)) drain(request)
        }
    }

    /**
     * Requests a pass and waits for the coalesced outcome (`IndexWorker`).
     * Returns the result of the pass this request was merged into.
     */
    suspend fun run(reason: IndexInvalidateReason): IndexPassOutcome = coroutineScope {
        val request = PassRequest(reason)
        val outcome = CompletableDeferred<IndexPassOutcome>()
        request.waiters += outcome
        if (submit(request)) launch { drain(request) }
        outcome.await()
    }

    /** @return `true` when the caller must run [drain] for [request]. */
    private suspend fun submit(request: PassRequest): Boolean = stateLock.withLock {
        if (!running) {
            running = true
            true
        } else {
            val queued = pending
            if (queued == null) {
                pending = request
            } else {
                // A pending pass already exists: the caller rides on it.
                queued.waiters += request.waiters
            }
            false
        }
    }

    private suspend fun drain(first: PassRequest) {
        var current: PassRequest? = first
        try {
            while (current != null) {
                val outcome = execute(current.reason)
                current.waiters.forEach { it.complete(outcome) }
                current = nextRequest()
            }
        } catch (cancellation: CancellationException) {
            withContext(NonCancellable) { failAfterCancellation(current, cancellation) }
            throw cancellation
        }
    }

    /** Takes the single pending pass, or marks the coordinator idle. */
    private suspend fun nextRequest(): PassRequest? = stateLock.withLock {
        val next = pending
        pending = null
        if (next == null) running = false
        next
    }

    private suspend fun failAfterCancellation(
        current: PassRequest?,
        cancellation: CancellationException,
    ) {
        val queued = stateLock.withLock {
            val request = pending
            pending = null
            running = false
            request
        }
        current?.waiters?.forEach { it.completeExceptionally(cancellation) }
        queued?.waiters?.forEach { it.completeExceptionally(cancellation) }
    }

    private suspend fun execute(reason: IndexInvalidateReason): IndexPassOutcome =
        mirrorMutex.withLock {
            try {
                val report = AppLog.measureSuspend(PERF_INDEX_PASS) {
                    pass.run { status -> statusStore.publish(status) }
                }
                logPass(report)
                statusStore.publish(report.toStatus())
                IndexPassOutcome.Success(report)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                val message = error.message ?: error.javaClass.simpleName
                statusStore.publish(
                    IndexStatus(
                        running = false,
                        errorMessage = message,
                        finishedAtMillis = clock(),
                    ),
                )
                AppLog.event(
                    "error.index.pass",
                    EventKind.ERROR,
                    attributes = mapOf("message" to message),
                )
                IndexPassOutcome.Failure(error)
            }
        }

    private fun logPass(report: IndexPassReport) {
        AppLog.event(
            PERF_INDEX_PASS,
            attributes = mapOf(
                "files" to report.files.toString(),
                "indexed" to report.result.indexed.toString(),
                "skipped" to report.result.skipped.toString(),
                "headlines" to report.headlines.toString(),
                "with_date" to report.withDate.toString(),
                "null_date" to report.nullDate.toString(),
            ),
        )
    }

    private companion object {
        const val PERF_INDEX_PASS = "perf.index.pass"
    }
}

/** The final status of a completed pass (published by [IndexCoordinator]). */
internal fun IndexPassReport.toStatus(): IndexStatus = IndexStatus(
    running = false,
    processed = files,
    total = files,
    indexed = result.indexed,
    skipped = result.skipped,
    removed = result.removed,
    errors = result.errors.size,
    errorMessage = result.errors.firstOrNull()?.message,
    finishedAtMillis = finishedAtMillis,
)
