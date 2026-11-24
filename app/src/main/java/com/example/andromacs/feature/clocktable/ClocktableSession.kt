package com.example.andromacs.feature.clocktable

import com.example.andromacs.core.emacs.ClockTableParams
import com.example.andromacs.core.emacs.EmacsClocktableLoad
import com.example.andromacs.core.emacs.EmacsClocktableSource
import com.example.andromacs.core.emacs.EmacsEngine
import com.example.andromacs.core.emacs.NoopEmacsEngine
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.feature.buffer.BufferRegistry
import com.example.andromacs.feature.buffer.ClocktableSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Phase of one clocktable session (S-045 FR-C2, T-258). */
enum class ClocktablePhase { IDLE, INPUT, RUNNING }

/** Scope selection of the dialog (FR-C2.1): the current file or the mirror. */
enum class ClocktableScope { FILE, ALL }

/** Block selection of the dialog (FR-C2.1): org's today / thisweek. */
enum class ClocktableBlock {
    TODAY,
    THISWEEK,
    ;

    fun wire(): String = when (this) {
        TODAY -> ClockTableParams.BLOCK_TODAY
        THISWEEK -> ClockTableParams.BLOCK_THISWEEK
    }
}

/**
 * Why a report could not be built (the [com.example.andromacs.feature.agenda
 * .AgendaQueryProblem] pattern, T-055). Codes only — the wire message may echo
 * user input and never reaches the UI/journal (S-016 §9, ADR-0013).
 */
enum class ClocktableProblem {
    /** No engine configured — the request is NOT sent (FR-C2.4). */
    ENGINE_REQUIRED,

    /** Engine configured but not AVAILABLE — the request is NOT sent. */
    ENGINE_UNAVAILABLE,

    /** The engine did not answer within the budget (FR-C2.3). */
    TIMEOUT,

    /** Protocol/engine failure (bad scope file, engine error, …). */
    FAILED,
}

/**
 * Published state of the clocktable session (T-258). The dialog reads
 * [scope]/[block]/[currentPath]/[problem]; [ClocktablePhase.RUNNING] disables
 * the run button. The report itself lives in the registry's `*Clocktable*`
 * slot, NOT here (the buffer-model pattern of `*Occur*`, S-041).
 */
data class ClocktableState(
    val phase: ClocktablePhase = ClocktablePhase.IDLE,
    /** File of the FILE scope (`null` — no current file, FILE is disabled). */
    val currentPath: String? = null,
    val scope: ClocktableScope = ClocktableScope.ALL,
    val block: ClocktableBlock = ClocktableBlock.TODAY,
    val problem: ClocktableProblem? = null,
)

/**
 * Activity-scoped clocktable session (S-045 FR-C2, T-258) — the
 * [com.example.andromacs.feature.projectreplace.ProjectReplaceSession]
 * precedent: one instance in `AppContainer`, plain class, JVM-tested with
 * fakes. The M-x `org-clocktable` dispatcher of agenda/outline/editor calls
 * [openInput]; the hoisted dialog (AppRoot) selects scope/block and calls
 * [run]; a successful report replaces the `*Clocktable*` slot of the registry
 * (US-88) and [navigate] pushes the buffer screen.
 *
 * Without an engine the problem is shown BEFORE any request (FR-C2.4, the
 * T-055 pattern); engine errors keep the dialog open with an honest message
 * (FR-C2.3). All public calls happen on the main thread (UI dispatch); the
 * engine call runs on [scope] (Main.immediate in production — the source
 * suspends on the transport, the UI stays responsive).
 */
class ClocktableSession(
    private val scope: CoroutineScope,
    private val registry: BufferRegistry,
    private val source: EmacsClocktableSource?,
    private val engine: () -> EmacsEngine,
) {

    private val _state = MutableStateFlow(ClocktableState())
    val state: StateFlow<ClocktableState> = _state.asStateFlow()

    /** Typed navigation wired by AppRoot: push `Screen.Clocktable`. */
    var navigate: (() -> Unit)? = null

    private var job: Job? = null

    /**
     * M-x entry: opens the scope/block dialog. [currentPath] is the open file
     * of the calling screen (`null` on the agenda without a file buffer) —
     * the FILE scope is available only with it; the default scope follows.
     */
    fun openInput(currentPath: String?) {
        if (_state.value.phase == ClocktablePhase.RUNNING) return
        job?.cancel()
        _state.value = ClocktableState(
            phase = ClocktablePhase.INPUT,
            currentPath = currentPath,
            scope = if (currentPath != null) ClocktableScope.FILE else ClocktableScope.ALL,
            block = _state.value.block,
        )
        AppLog.event(
            "ui.clocktable.open",
            attributes = mapOf("file" to (currentPath != null).toString()),
        )
    }

    /** Scope chip of the dialog (FILE is a no-op without a current file). */
    fun selectScope(scope: ClocktableScope) {
        val current = _state.value
        if (current.phase != ClocktablePhase.INPUT) return
        if (scope == ClocktableScope.FILE && current.currentPath == null) return
        _state.update { it.copy(scope = scope, problem = null) }
    }

    /** Block chip of the dialog. */
    fun selectBlock(block: ClocktableBlock) {
        if (_state.value.phase != ClocktablePhase.INPUT) return
        _state.update { it.copy(block = block, problem = null) }
    }

    /** «Отмена» of the dialog. */
    fun dismissInput() {
        if (_state.value.phase != ClocktablePhase.INPUT) return
        job?.cancel()
        _state.value = ClocktableState()
    }

    /**
     * «Построить» of the dialog: checks the engine BEFORE the request
     * (FR-C2.4), then builds the report through [EmacsClocktableSource].
     * Success replaces the `*Clocktable*` slot and navigates; a failure keeps
     * the dialog open with the problem code (FR-C2.3, T-055 pattern).
     */
    fun run() {
        val current = _state.value
        if (current.phase != ClocktablePhase.INPUT) return
        val wireScope = when (current.scope) {
            ClocktableScope.FILE -> current.currentPath ?: return
            ClocktableScope.ALL -> ClockTableParams.SCOPE_ALL
        }
        val src = source
        if (src == null || engine() is NoopEmacsEngine) {
            _state.update { it.copy(problem = ClocktableProblem.ENGINE_REQUIRED) }
            return
        }
        _state.update { it.copy(phase = ClocktablePhase.RUNNING, problem = null) }
        job?.cancel()
        job = scope.launch {
            val result = try {
                src.load(ClockTableParams(wireScope, current.block.wire()))
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                EmacsClocktableLoad.Failed("clocktable failed")
            }
            when (result) {
                is EmacsClocktableLoad.Loaded -> {
                    registry.setClocktable(
                        ClocktableSnapshot(
                            scope = wireScope,
                            block = current.block.wire(),
                            table = result.table,
                            truncated = result.truncated,
                        ),
                    )
                    AppLog.event(
                        "ui.clocktable.run",
                        attributes = mapOf(
                            "scope" to if (current.scope == ClocktableScope.ALL) "all" else "file",
                            "block" to current.block.wire(),
                            "truncated" to result.truncated.toString(),
                            "bytes" to result.table.toByteArray(Charsets.UTF_8).size.toString(),
                        ),
                    )
                    _state.value = ClocktableState()
                    navigate?.invoke()
                }

                EmacsClocktableLoad.Unavailable ->
                    _state.update {
                        it.copy(
                            phase = ClocktablePhase.INPUT,
                            problem = ClocktableProblem.ENGINE_UNAVAILABLE,
                        )
                    }

                EmacsClocktableLoad.Timeout ->
                    _state.update {
                        it.copy(phase = ClocktablePhase.INPUT, problem = ClocktableProblem.TIMEOUT)
                    }

                is EmacsClocktableLoad.Failed ->
                    _state.update {
                        it.copy(phase = ClocktablePhase.INPUT, problem = ClocktableProblem.FAILED)
                    }
            }
        }
    }
}