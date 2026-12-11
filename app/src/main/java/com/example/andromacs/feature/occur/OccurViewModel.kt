package com.example.andromacs.feature.occur

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.andromacs.core.editor.OccurEditState
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.parser.OccurMatch
import com.example.andromacs.core.parser.OccurScan
import com.example.andromacs.core.parser.OccurScanResult
import com.example.andromacs.feature.buffer.BufferRegistry
import com.example.andromacs.feature.buffer.BufferView
import com.example.andromacs.feature.buffer.OccurSnapshot
import com.example.andromacs.feature.editor.EditorState
import com.example.andromacs.feature.outline.OutlineDocumentRepository
import com.example.andromacs.feature.outline.OutlineLoadResult
import com.example.andromacs.ui.navigation.Screen
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Result of one `occur-cease-edit`, shown by the screen as an Emacs-style
 * message (S-065 §7, T-368): applied count, or the refusal cause.
 */
sealed interface OccurEditEvent {
    data class Applied(val count: Int, val toBuffer: Boolean) : OccurEditEvent
    data class Refused(val reason: OccurApplyRefusal) : OccurEditEvent
}

/**
 * One-shot cease-edit result of the ViewModel ([token] keeps two equal events
 * distinct for a `StateFlow` collector — the `EditorViewModel.replaceDone`
 * pattern).
 */
data class OccurEditNotice(val event: OccurEditEvent, val token: Long)

/** UI state of the `*Occur*` screen (S-041 FR-O3, T-239). */
sealed interface OccurUiState {

    /** The freshness probe is running («Ищем…»). */
    data object Loading : OccurUiState

    /** A live snapshot; [stale] shows the FR-O6 banner. */
    data class Ready(val snapshot: OccurSnapshot, val stale: Boolean) : OccurUiState

    /** The scan ran but nothing matched («Совпадений нет»). */
    data object Empty : OccurUiState

    /**
     * The slot is empty — `*Occur*` was killed or the process died (the
     * snapshot is never persisted, FR-O5/B8): «результаты недоступны»,
     * the screen does not crash (AC-D1).
     */
    data object Unavailable : OccurUiState
}

/**
 * The `*Occur*` screen ViewModel (S-041 FR-O3/O4/O6/O7, T-239): reads the
 * snapshot from the registry slot (results live in the registry, NOT in the
 * navigation stack), probes freshness against the current mirror revision
 * and the live source buffer, and maps a match tap to the jump target.
 *
 * One instance per activity (key `occur`): the single slot means a single
 * screen identity; jumping away and back finds the same state.
 */
class OccurViewModel(
    private val registry: BufferRegistry,
    private val repository: OutlineDocumentRepository? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    /**
     * S-065 FR-5 (T-368): file-path source of the occur-edit apply (mirror
     * bytes + one save-pipeline write). `null` (direct calls/tests) — the
     * FILE path is unavailable: a package without a live editor buffer is
     * refused as «источник недоступен».
     */
    fileStore: OccurEditFileStore? = null,
) : ViewModel() {

    private val refreshTrigger = MutableStateFlow(0)

    /**
     * Re-probe on entering the screen: the source may have changed while
     * another screen was on top (a save completing, a mirror sync). The
     * registry flows already cover changes while the screen is visible.
     */
    fun refresh() {
        refreshTrigger.value++
    }

    val state: StateFlow<OccurUiState> =
        combine(registry.occur, registry.state, refreshTrigger) { snapshot, _, _ -> snapshot }
            .mapLatest { snapshot -> probe(snapshot) }
            .stateIn(viewModelScope, SharingStarted.Eagerly, OccurUiState.Loading)

    private suspend fun probe(snapshot: OccurSnapshot?): OccurUiState {
        if (snapshot == null) return OccurUiState.Unavailable
        if (snapshot.matches.isEmpty()) return OccurUiState.Empty
        val revision = try {
            withContext(ioDispatcher) { repository?.revision(snapshot.sourcePath) }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            null
        }
        val editorBuffer = if (snapshot.sourceView == BufferView.EDITOR) {
            (registry.editor(snapshot.sourcePath)?.state?.value as? EditorState.Loaded)?.buffer
        } else {
            null
        }
        return OccurUiState.Ready(
            snapshot = snapshot,
            stale = OccurFreshness.isStale(snapshot, revision, editorBuffer),
        )
    }

    // ------------------------------------------------------------------
    // occur-edit (S-065 FR-1/FR-2/FR-6/FR-7, T-367): the VM is the single
    // owner of the edited texts — rotation keeps the edits (ред. F-9), the
    // screen rebuilds its ListBuffer from [OccurEditState.texts].
    // ------------------------------------------------------------------

    private val _editState = MutableStateFlow<OccurEditState?>(null)

    /** Live edit state; `null` — read-only occur. */
    val editState: StateFlow<OccurEditState?> = _editState.asStateFlow()

    /** Identity of the snapshot the edit session entered over (FR-7). */
    private var editSnapshot: OccurSnapshot? = null

    /** Apply в полёте: ввод, abort и повторный `C-c C-c` не принимаются. */
    private var applying = false

    init {
        // FR-7: a NEW occur run / kill of the slot discards the edits — the
        // snapshot instance is replaced (referential identity, not content:
        // a rescan of the same query is still a new snapshot). Нюанс T-367:
        // StateFlow сливает равные значения — идентичное содержимое не
        // эмиссит; через UI это недостижимо (новый запуск — с другого экрана,
        // уход отбрасывает правки discardEditsOnLeave; kill эмиссит null).
        // T-368: собственная замена снапшота apply (finishApply) правки не
        // отбрасывает — режим закрывается там, когда экран уже держит новые
        // строки (иначе кадр с прежними текстами — мигание).
        viewModelScope.launch {
            registry.occur.collect { snapshot ->
                if (_editState.value != null && !applying && snapshot !== editSnapshot) {
                    discardEdits()
                }
            }
        }
    }

    /**
     * Enters the edit mode over the CURRENT registry snapshot (FR-1 `e`):
     * point lands on ([pointLine], [pointColumn]) — the screen passes its
     * buffer position. `false` — no snapshot / empty matches (the screen
     * shows the inert hint, S-065 §8).
     */
    fun enterEdit(pointLine: Int?, pointColumn: Int): Boolean {
        if (_editState.value != null || applying) return false
        val snapshot = registry.occur.value ?: return false
        if (snapshot.matches.isEmpty()) return false
        val entered = OccurEditState.enter(snapshot.matches, pointLine)
        _editState.value = entered.withPoint(entered.pointLine, pointColumn)
        editSnapshot = snapshot
        return true
    }

    /**
     * Publishes a pure core operation result (withPoint/insert/deleteBackward
     * — the screen syncs point BEFORE the op and reads the state after it).
     */
    fun updateEdit(state: OccurEditState) {
        if (_editState.value == null || applying) return
        _editState.value = state
    }

    /**
     * `C-c C-k` (FR-6): discards every edit, exits to read-only, journals
     * `ui.occur.edit_abort discarded=N`; the source is never touched.
     * Returns the discarded dirty-line count; `null` — the command was
     * INERT (no edit session, or an apply is in flight: nothing is discarded,
     * the screen must not claim «правки отброшены» — ревью M86, находка 5).
     */
    fun abortEdit(): Int? {
        val state = _editState.value ?: return null
        if (applying) return null
        val discarded = state.dirtyLines.size
        discardEdits()
        AppLog.event(
            "ui.occur.edit_abort",
            attributes = mapOf("discarded" to discarded.toString()),
        )
        return discarded
    }

    // ------------------------------------------------------------------
    // occur-edit apply (S-065 FR-5, ADR-0026 п.2/3/7, T-368)
    // ------------------------------------------------------------------

    /** Резолв цели, stale-токены, guard и запись пакета (см. класс). */
    private val applier = OccurEditApplier(registry, fileStore, ioDispatcher)

    private val _notice = MutableStateFlow<OccurEditNotice?>(null)

    /** One-shot результат `occur-cease-edit` для сообщения экрана. */
    val notice: StateFlow<OccurEditNotice?> = _notice.asStateFlow()

    private var noticeToken = 0L

    /** Экран показал уведомление (гасит one-shot). */
    fun dismissNotice() {
        _notice.value = null
    }

    private fun publishNotice(event: OccurEditEvent) {
        noticeToken++
        _notice.value = OccurEditNotice(event, noticeToken)
    }

    /**
     * `C-c C-c` (FR-5): applies EVERY dirty line to the source and returns
     * to read-only occur. The target is resolved at apply time (live editor
     * buffer or mirror file — [OccurEditApplier]); the outcome arrives
     * asynchronously as [notice] and the snapshot of the slot is replaced
     * (updated texts/spans after success, the rescan of the same query after
     * a refusal). Journal: `ui.occur.edit_apply applied=N` / `refused=<cause>`.
     *
     * Without dirty lines the command just exits (S-065 §8). While an apply
     * is in flight the command is inert.
     */
    fun ceaseEdit() {
        val state = _editState.value ?: return
        if (applying) return
        val snapshot = registry.occur.value ?: return
        if (!state.isDirty) {
            discardEdits()
            AppLog.event(APPLY_EVENT, attributes = mapOf("applied" to "0"))
            return
        }
        applying = true
        viewModelScope.launch {
            finishApply(snapshot, runApply(snapshot, state.editedTexts))
        }
    }

    private suspend fun runApply(
        snapshot: OccurSnapshot,
        edits: Map<Int, String>,
    ): OccurApplyOutcome = try {
        // The stale token and the target resolution read the revision ONCE,
        // off the main thread (the probe pattern above).
        val revision = withContext(ioDispatcher) { repository?.revision(snapshot.sourcePath) }
        applier.apply(snapshot, edits, revision)
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (_: Exception) {
        // A structural failure of the apply is an honest refusal of the whole
        // package (the buffer path publishes only after its own guard). It
        // happened BEFORE any write — the write path classifies its own
        // failures as SAVE_ERROR (ревью M86, находка 14): nothing was written,
        // so the reason is «the source is unavailable, try again».
        OccurApplyOutcome.Refused(OccurApplyRefusal.SOURCE_UNAVAILABLE)
    }

    /**
     * Исход apply: журнал → замена снапшота слота → уведомление → выход в
     * read-only. Снапшот обновляется и при уходе с экрана в полёте (источник
     * уже изменён — слот обязан это показать); уведомление — только живой
     * edit-сессии.
     */
    private suspend fun finishApply(scan: OccurSnapshot, outcome: OccurApplyOutcome) {
        // Слот мог убить kill-buffer из панели во время apply — не воскрешаем
        // `*Occur*` (источник уже изменён; показывать результаты некому).
        val slotAlive = registry.occur.value === scan
        when (outcome) {
            is OccurApplyOutcome.Applied -> {
                AppLog.event(
                    APPLY_EVENT,
                    attributes = mapOf("applied" to outcome.count.toString()),
                )
                if (slotAlive) {
                    registry.setOccur(outcome.snapshot)
                    awaitShown(outcome.snapshot)
                }
                if (sessionAlive()) publishNotice(OccurEditEvent.Applied(outcome.count, outcome.toBuffer))
            }

            is OccurApplyOutcome.Refused -> {
                AppLog.event(
                    APPLY_EVENT,
                    attributes = mapOf("refused" to outcome.reason.token),
                )
                // FR-5 (ред. F-4): после отказа — read-only с пересканированным
                // снапшотом (источник недоступен — помеченный stale прежний).
                if (slotAlive) {
                    val refreshed = rescan(scan)
                    // A NEW occur could replace the slot while the rescan ran —
                    // its results are not overwritten by the old query.
                    if (registry.occur.value === scan) {
                        registry.setOccur(refreshed)
                        awaitShown(refreshed)
                    }
                }
                if (sessionAlive()) publishNotice(OccurEditEvent.Refused(outcome.reason))
            }
        }
        discardEdits()
        applying = false
    }

    /**
     * Edit-сессия ещё жива В ЭТОТ МОМЕНТ (читается после каждой suspending
     * точки — rescan/awaitShown могут висеть, пока пользователь ушёл с экрана:
     * ревью M86, находка 6): уведомление показывают только живой сессии.
     */
    private fun sessionAlive(): Boolean = _editState.value != null

    /**
     * Экран уже держит [snapshot] (probe [state] опубликовал его) — режим
     * закрывается только после этого: между отредактированными и новыми
     * текстами строк нет кадра с прежними. Сравнение по значению: равный
     * снапшот StateFlow не переиздаёт, а экран с равным содержимым уже верен.
     */
    private suspend fun awaitShown(snapshot: OccurSnapshot) {
        state.first { ui ->
            when (ui) {
                is OccurUiState.Ready -> ui.snapshot == snapshot
                else -> true
            }
        }
    }

    /**
     * Перескан тем же запросом после отказа: корпус — живой буфер
     * редактора (источник EDITOR) либо зеркало через `repository.load` (тот
     * же путь, что скан outline). Live editor — ТЕКУЩИЕ narrowing bounds/EGV;
     * file-only fallback — диапазон/EGV исходного скана (T-376). Источник
     * недоступен — снапшот помечается [OccurSnapshot.stale], строки прежние.
     */
    private suspend fun rescan(snapshot: OccurSnapshot): OccurSnapshot {
        val editor = if (snapshot.sourceView == BufferView.EDITOR) {
            registry.editor(snapshot.sourcePath)
        } else {
            null
        }
        val live = editor?.state?.value as? EditorState.Loaded
        val lines: List<String> = when {
            live != null -> live.buffer.lines
            else -> mirrorLines(snapshot.sourcePath) ?: return snapshot.copy(stale = true)
        }
        // T-376 AC-3: a LIVE editor may have moved/shrunk narrowing before the
        // refused apply. Rescan the CURRENT accessible bounds in the SAME
        // coordinates as the lines just read — never the stale absolute EGV.
        // A file-only fallback keeps the snapshot's original scan bounds.
        val narrowing = if (live != null) editor?.narrowingState?.value else null
        val currentWindow = narrowing?.window?.takeIf {
            it.startLine >= 0 && it.endExclusive >= it.startLine && it.endExclusive <= lines.size
        }
        val scanStart = if (live != null) currentWindow?.startLine ?: 0 else snapshot.scanStart
        val scanEnd = if (live != null) currentWindow?.endExclusive ?: lines.size else snapshot.scanEndExclusive
        val scanEndOffset = when {
            live == null -> snapshot.scanEndOffset
            currentWindow == null -> null
            else -> narrowing?.endOffset
        }
        val result = try {
            withContext(ioDispatcher) {
                OccurScan.scan(
                    lines = lines,
                    query = snapshot.query,
                    startIndex = scanStart,
                    endIndex = scanEnd,
                    accessibleEndOffset = scanEndOffset,
                )
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            return snapshot.copy(stale = true)
        }
        if (result !is OccurScanResult.Success) return snapshot.copy(stale = true)
        val revision = if (live != null && live.buffer.isDirty) {
            null
        } else {
            try {
                withContext(ioDispatcher) { repository?.revision(snapshot.sourcePath) }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                null
            }
        }
        return snapshot.copy(
            matches = result.matches,
            truncated = result.truncated,
            sourceRevision = revision,
            sourceEditCount = if (live != null) editor?.editCount else null,
            scanStart = scanStart,
            scanEndExclusive = scanEnd,
            scanEndOffset = scanEndOffset,
            stale = false,
        )
    }

    /** Строки зеркала — корпус скана outline (`rawText.lines()`). */
    private suspend fun mirrorLines(path: String): List<String>? = try {
        withContext(ioDispatcher) {
            (repository?.load(path) as? OutlineLoadResult.Loaded)?.rawText?.lines()
        }
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (_: Exception) {
        null
    }

    /**
     * FR-7 lifecycle: leaving the screen discards the edits silently (no
     * confirmation — the S-041 FR-B8 safe default). Rotation does NOT call
     * this (the route checks `isChangingConfigurations`). A notice of a
     * finished apply is dropped with the screen (no stale message on return).
     */
    fun discardEditsOnLeave() {
        _notice.value = null
        discardEdits()
    }

    private fun discardEdits() {
        _editState.value = null
        editSnapshot = null
    }

    /**
     * Jump to the source line of [match] (FR-O4): journalled as
     * `ui.occur.jump` (`line` only — the query/match text never reaches the
     * journal, FR-O7), then [onNavigate] receives the target screen (the
     * route pushes it; «Назад» returns to `*Occur*`).
     *
     * The outline owner is resolved against the CURRENT document read
     * through the repository (the source outline VM is not reachable from
     * here); an unreadable source falls back to opening the file without a
     * position — best-effort jump of a stale snapshot (FR-O6). A killed
     * source buffer is reopened by the target route itself (FR-O6 default).
     */
    fun jumpTo(match: OccurMatch, onNavigate: (Screen) -> Unit) {
        val snapshot = registry.occur.value ?: return
        AppLog.event(
            "ui.occur.jump",
            attributes = mapOf("line" to match.line.toString()),
        )
        viewModelScope.launch {
            val document = if (snapshot.sourceView == BufferView.OUTLINE) {
                try {
                    withContext(ioDispatcher) {
                        (repository?.load(snapshot.sourcePath) as? OutlineLoadResult.Loaded)?.document
                    }
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Exception) {
                    null
                }
            } else {
                null
            }
            onNavigate(OccurNavigation.jumpTarget(snapshot, match.line, document))
        }
    }

    companion object {
        /** S-065 FR-5 (T-368): журнал apply — `applied=N` или `refused=<cause>`. */
        private const val APPLY_EVENT = "ui.occur.edit_apply"

        /** Manual DI (OQ-009): the route supplies the registry/repository. */
        fun factory(
            registry: BufferRegistry,
            repository: OutlineDocumentRepository? = null,
            fileStore: OccurEditFileStore? = null,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                require(modelClass.isAssignableFrom(OccurViewModel::class.java)) {
                    "Unknown ViewModel class: ${modelClass.name}"
                }
                return OccurViewModel(
                    registry = registry,
                    repository = repository,
                    fileStore = fileStore,
                ) as T
            }
        }
    }
}