package com.example.andromacs.app

import com.example.andromacs.core.logging.EventKind
import com.example.andromacs.core.logging.EventLog
import com.example.andromacs.core.parser.NativeOrgParser
import com.example.andromacs.core.parser.OrgDocumentReader
import com.example.andromacs.core.parser.ParserWarmUp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Starts the parser warm-up in the background (S-014 variant F, T-079).
 *
 * The first parse in a process is far slower than the following ones — the
 * difference is class loading and JIT warm-up of ART, not the algorithm
 * (S-014 §1.2). Parsing a small synthetic document at app start loads the
 * parser classes before the user opens their own file.
 *
 * The warm-up runs on the given [scope] — off the main thread and off the UI
 * path — and touches no user data: the document is synthetic and in-memory.
 *
 * The duration is recorded in [log] (the application journal) as
 * `perf.parser.warmup`, so it is visible on the «Диагностика» screen and in
 * the log file. The journal is passed in explicitly rather than read from the
 * process-wide [com.example.andromacs.core.logging.AppLog] facade: the
 * background job must not write into whatever journal happens to be installed
 * when it happens to finish.
 */
class ParserWarmUpRunner(
    private val scope: CoroutineScope,
    private val log: EventLog,
    private val warmUp: () -> Int = { ParserWarmUp.warmUp() },
) {

    /**
     * Launches the warm-up and returns its [Job].
     *
     * The call returns immediately — the app start must not wait for the
     * warm-up to finish. The chosen parser engine and a missing native library
     * are recorded in the journal (`lifecycle.parser.engine`,
     * `error.parser.native`) so the «Диагностика» screen shows which core the
     * app runs on (ADR-0016).
     */
    fun start(): Job = scope.launch {
        recordEngineState()
        log.measure(PERF_PARSER_WARMUP) { warmUp() }
    }

    private fun recordEngineState() {
        val engine = OrgDocumentReader.engine
        log.event(
            name = ENGINE_EVENT,
            kind = EventKind.LIFECYCLE,
            attributes = mapOf("engine" to engine.name),
        )
        val failure = NativeOrgParser.loadFailure
        if (!engine.isAvailable || failure != null) {
            // Ядро разбора недоступно (ADR-0017): приложение работает, но Org-
            // функции отключены — причина должна быть видна в журнале.
            val reason = failure ?: "the native parser core did not answer the probe"
            log.event(
                name = NATIVE_ERROR_EVENT,
                kind = EventKind.ERROR,
                attributes = mapOf("reason" to reason.take(200)),
            )
        }
    }

    companion object {
        /** Name of the journal metric with the warm-up duration. */
        const val PERF_PARSER_WARMUP = "perf.parser.warmup"

        /** The journal event that names the active parser engine. */
        const val ENGINE_EVENT = "lifecycle.parser.engine"

        /** The journal event for a native library that could not be used. */
        const val NATIVE_ERROR_EVENT = "error.parser.native"
    }
}
