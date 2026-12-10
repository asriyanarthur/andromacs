package com.example.andromacs.feature.occur

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.andromacs.core.editor.OccurEditState
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.parser.OccurMatch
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
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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

    init {
        // FR-7: a NEW occur run / kill of the slot discards the edits — the
        // snapshot instance is replaced (referential identity, not content:
        // a rescan of the same query is still a new snapshot). Нюанс T-367:
        // StateFlow сливает равные значения — идентичное содержимое не
        // эмиссит; через UI это недостижимо (новый запуск — с другого экрана,
        // уход отбрасывает правки discardEditsOnLeave; kill эмиссит null).
        viewModelScope.launch {
            registry.occur.collect { snapshot ->
                if (_editState.value != null && snapshot !== editSnapshot) {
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
        if (_editState.value != null) return false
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
        if (_editState.value == null) return
        _editState.value = state
    }

    /**
     * `C-c C-k` (FR-6): discards every edit, exits to read-only, journals
     * `ui.occur.edit_abort discarded=N`; the source is never touched.
     * Returns the discarded dirty-line count.
     */
    fun abortEdit(): Int {
        val state = _editState.value ?: return 0
        val discarded = state.dirtyLines.size
        discardEdits()
        AppLog.event(
            "ui.occur.edit_abort",
            attributes = mapOf("discarded" to discarded.toString()),
        )
        return discarded
    }

    /**
     * `C-c C-c` (FR-5) — T-368 seam: the apply (target resolve / stale token /
     * write) is NOT wired yet, so the mode stays alive and the edits are kept
     * (no silent loss); the screen shows the pending hint. T-368 replaces
     * this body with apply+exit and returns `true` on exit.
     */
    fun ceaseEdit(): Boolean = false

    /**
     * FR-7 lifecycle: leaving the screen discards the edits silently (no
     * confirmation — the S-041 FR-B8 safe default). Rotation does NOT call
     * this (the route checks `isChangingConfigurations`).
     */
    fun discardEditsOnLeave() {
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
        /** Manual DI (OQ-009): the route supplies the registry/repository. */
        fun factory(
            registry: BufferRegistry,
            repository: OutlineDocumentRepository? = null,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                require(modelClass.isAssignableFrom(OccurViewModel::class.java)) {
                    "Unknown ViewModel class: ${modelClass.name}"
                }
                return OccurViewModel(registry = registry, repository = repository) as T
            }
        }
    }
}