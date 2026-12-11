package com.example.andromacs.feature.buffer

import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import com.example.andromacs.core.parser.FoldingState
import com.example.andromacs.core.parser.OccurMatch
import com.example.andromacs.feature.editor.EditorViewModel
import com.example.andromacs.feature.outline.NarrowingSession
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Per-buffer outline UI state cached by the session registry (S-041 FR-B5,
 * T-238): the folding snapshot and the scroll position taken when the outline
 * leaves composition, plus the mirror revision the document was loaded at
 * (the reload-skip probe of [com.example.andromacs.feature.outline.OutlineViewModel]).
 *
 * In memory only — process death restores the buffer LIST, not this cache
 * (FR-B8, best-effort through the existing saveable mechanisms).
 */
data class OutlineBufferState(
    val folding: FoldingState? = null,
    val scrollIndex: Int = 0,
    val scrollOffset: Int = 0,
    val mirrorRevision: Long? = null,
)

/**
 * Static snapshot of one `M-x occur` run — the content of the special
 * `*Occur*` buffer slot (S-041 FR-O2/O5/O6, T-238 defines the type, T-239
 * fills it). Never persisted: after process death `*Occur*` is gone (FR-B8).
 *
 * @property sourcePath file the scan ran over
 * @property sourceView which screen ran the scan (jump target, FR-O4)
 * @property query the regex text (kept in memory only, never journalled)
 * @property matches matching lines with absolute 0-based numbers
 * @property truncated more than the scan limit matched (FR-O2)
 * @property sourceRevision mirror revision at scan time — the stale banner
 *   compares it against the current one (FR-O6); `null` for an editor scan
 *   of unsaved content (always potentially stale after a save)
 * @property sourceEditCount occur-edit stale token of the BUFFER path
 *   (S-065 FR-5, T-368): the editor's edit counter at scan time — the apply
 *   refuses the whole package when it moved. `null` — not an editor scan
 * @property scanStart first scanned line, [scanEndExclusive] — exclusive end
 *   (T-368): the narrowing range. A live-editor rescan uses CURRENT bounds;
 *   a file-only fallback keeps these scan-time bounds (T-376)
 * @property scanEndOffset optional absolute UTF-16/LF narrowing end inside the
 *   last line (T-376); retained for the partial-prefix file fallback and
 *   replaced by the current EGV after a live rescan/apply
 * @property stale the post-refusal rescan could not read the source
 *   (S-065 FR-5: «источник недоступен — снапшот помечается stale»); shows
 *   the FR-O6 banner until the next occur run
 */
data class OccurSnapshot(
    val sourcePath: String,
    val sourceView: BufferView,
    val query: String,
    val matches: List<OccurMatch>,
    val truncated: Boolean,
    val sourceRevision: Long? = null,
    val sourceEditCount: Long? = null,
    val scanStart: Int = 0,
    val scanEndExclusive: Int = Int.MAX_VALUE,
    val stale: Boolean = false,
    val scanEndOffset: Int? = null,
)

/**
 * Static snapshot of one `M-x org-clocktable` run — the content of the special
 * `*Clocktable*` buffer slot (S-045 FR-C2.2, T-258; the [OccurSnapshot]
 * pattern). Never persisted: after process death `*Clocktable*` is gone
 * (FR-B8); a new run replaces the report (US-88).
 *
 * @property scope wire scope: a mirror file path or `"all"`
 * @property block wire block: `today` / `thisweek`
 * @property table the ASCII org-clocktable text (read-only render)
 * @property truncated the engine hit its byte budget (S-045 FR-C1.3)
 */
data class ClocktableSnapshot(
    val scope: String,
    val block: String,
    val table: String,
    val truncated: Boolean = false,
)

/** Immutable UI projection of the registry (MRU order, current first). */
data class BufferListSnapshot(
    val entries: List<BufferEntry> = emptyList(),
    val dirtyPaths: Set<String> = emptySet(),
) {
    /** The special `*Occur*` row is shown only while the slot is filled. */
    val hasOccur: Boolean get() = entries.any { it.path == BufferListModel.OCCUR_PATH }
}

/**
 * Activity-scoped session buffer registry (S-041 FR-B1/B6/B8, T-238) — the
 * `NarrowingSession` precedent: one instance in
 * [com.example.andromacs.app.AppContainer], plain class, JVM-tested.
 *
 * Wraps the pure [BufferListModel] (T-237) in a [StateFlow] and owns the
 * state that must be RELEASED on kill/eviction (FR-B1, NFR-4):
 * - the editor ViewModel reference — [EditorViewModel.releaseBuffer] drops
 *   the buffer/undo/dirty without touching the file on disk;
 * - the per-buffer outline UI cache (folding/scroll/revision);
 * - the per-path narrowing of the buffer (buffer-local, S-012/S-017 amend).
 *
 * The `*Occur*` slot holds an [OccurSnapshot] (T-239 fills it) and the
 * `*Clocktable*` slot a [ClocktableSnapshot] (T-258); they are part of the MRU
 * order but never persisted and never counted against the capacity.
 *
 * All calls happen on the main thread (UI dispatch + ViewModel scopes).
 */
class BufferRegistry(
    private val narrowingSession: NarrowingSession? = null,
    capacity: Int = BufferListModel.DEFAULT_CAPACITY,
) {

    private val model = BufferListModel(capacity)

    private val _state = MutableStateFlow(BufferListSnapshot())

    /** MRU list + dirty markers for the drawer/switch-to-buffer UI. */
    val state: StateFlow<BufferListSnapshot> = _state.asStateFlow()

    private val _occur = MutableStateFlow<OccurSnapshot?>(null)

    /** Content of the `*Occur*` slot (`null` — the buffer is not alive). */
    val occur: StateFlow<OccurSnapshot?> = _occur.asStateFlow()

    private val _clocktable = MutableStateFlow<ClocktableSnapshot?>(null)

    /** Content of the `*Clocktable*` slot (`null` — the buffer is not alive). */
    val clocktable: StateFlow<ClocktableSnapshot?> = _clocktable.asStateFlow()

    /**
     * Last successful occur query of the session (S-041 FR-O1, T-239): the
     * regex dialog pre-fills it. In memory only — never persisted, never
     * journalled; killing `*Occur*` keeps it (the next occur re-uses it).
     */
    var lastOccurQuery: String? = null

    private val outlineStates = mutableMapOf<String, OutlineBufferState>()
    private val editorViewModels = mutableMapOf<String, EditorViewModel>()

    /**
     * Registers/switches a buffer (FR-B1): [path] moves to the MRU front with
     * [view] as its last view. Returns `true` when the buffer is NEW (the
     * journal writes `ui.buffer.open`, otherwise `ui.buffer.switch`, FR-B9).
     * Overflow eviction releases the state of the evicted clean buffers.
     */
    fun touch(path: String, view: BufferView): Boolean {
        val before = model.entries.mapTo(mutableSetOf()) { it.path }
        val isNew = path !in before
        model.touch(path, view)
        val after = model.entries.mapTo(mutableSetOf()) { it.path }
        (before - after).forEach { releaseState(it) }
        publish()
        return isNew
    }

    /** Publishes/clears the unsaved-changes marker (FR-B6, editor VM calls). */
    fun setDirty(path: String, dirty: Boolean) {
        model.setDirty(path, dirty)
        publish()
    }

    /**
     * Kills the buffer (FR-B4): releases its state (editor VM buffer/undo,
     * outline cache, narrowing) and removes the entry. The dirty decision
     * (save/discard dialog) belongs to the UI — the registry always kills.
     * NEVER touches the file on disk (docs/15 rule 8). Returns `false` when
     * the buffer was not open.
     */
    fun kill(path: String): Boolean {
        releaseState(path)
        if (path == BufferListModel.OCCUR_PATH) _occur.value = null
        if (path == BufferListModel.CLOCKTABLE_PATH) _clocktable.value = null
        val removed = model.kill(path)
        publish()
        return removed
    }

    /**
     * Replaces the `*Occur*` slot (FR-O5): a new occur replaces the results
     * and touches the MRU front; `null` kills the buffer. T-239 supplies the
     * snapshots; until then the slot stays empty and the row is hidden.
     */
    fun setOccur(snapshot: OccurSnapshot?) {
        if (snapshot == null) {
            kill(BufferListModel.OCCUR_PATH)
            return
        }
        _occur.value = snapshot
        model.setOccur(true)
        publish()
    }

    /**
     * Replaces the `*Clocktable*` slot (S-045 FR-C2.2, US-88): a new report
     * replaces the table and touches the MRU front; `null` kills the buffer.
     * The [setOccur] pattern.
     */
    fun setClocktable(snapshot: ClocktableSnapshot?) {
        if (snapshot == null) {
            kill(BufferListModel.CLOCKTABLE_PATH)
            return
        }
        _clocktable.value = snapshot
        model.setClocktable(true)
        publish()
    }

    // --- per-buffer outline UI cache (FR-B5) --------------------------------

    /** Cached outline state of [path], or `null` when nothing was cached. */
    fun outlineState(path: String): OutlineBufferState? = outlineStates[path]

    /** Snapshot taken when the outline leaves composition (folding + scroll). */
    fun saveOutlineView(path: String, folding: FoldingState, scrollIndex: Int, scrollOffset: Int) {
        val current = outlineStates[path] ?: OutlineBufferState()
        outlineStates[path] = current.copy(
            folding = folding,
            scrollIndex = scrollIndex,
            scrollOffset = scrollOffset,
        )
    }

    /** Mirror revision the outline document was loaded at (reload-skip probe). */
    fun saveOutlineRevision(path: String, revision: Long?) {
        val current = outlineStates[path] ?: OutlineBufferState()
        outlineStates[path] = current.copy(mirrorRevision = revision)
    }

    // --- editor ViewModel references (FR-B1/B4, NFR-4) ----------------------

    /**
     * Registers the live editor VM of [path] (the route calls this on
     * composition). The reference is kept until kill/eviction releases the
     * buffer — individual `ViewModelStore.clear` is not available for
     * activity-scoped keys (task risk note), so release is explicit.
     */
    fun attachEditor(path: String, viewModel: EditorViewModel) {
        editorViewModels[path] = viewModel
    }

    /** The live editor VM of [path] (kill-save pipeline), or `null`. */
    fun editor(path: String): EditorViewModel? = editorViewModels[path]

    // --- process-death restore (FR-B8) --------------------------------------

    /** Entries worth persisting: the file buffers in MRU order, no special slots. */
    fun persistableEntries(): List<BufferEntry> =
        model.entries.filter { !BufferListModel.isSpecial(it.path) }

    /**
     * Restores the saved list after process death — ONLY into an empty
     * registry (a rotation finds the live registry and keeps it). Dirty
     * flags, caches and the special slots are not restored (FR-B8); the
     * restored buffers open fresh from the mirror when switched to.
     */
    fun restore(entries: List<BufferEntry>) {
        if (model.entries.isNotEmpty()) return
        // Touch oldest-first so the saved MRU order comes out right; the
        // model evicts overflow (nothing is attached yet, so nothing leaks).
        entries.filter { !BufferListModel.isSpecial(it.path) }
            .asReversed()
            .forEach { model.touch(it.path, it.lastView) }
        publish()
    }

    /** Drops every piece of buffer state owned by the registry (FR-B1). */
    private fun releaseState(path: String) {
        editorViewModels.remove(path)?.releaseBuffer()
        outlineStates.remove(path)
        narrowingSession?.clear(path)
    }

    private fun publish() {
        _state.value = BufferListSnapshot(
            entries = model.entries,
            dirtyPaths = model.dirtyPaths,
        )
    }
}

/**
 * `Saver` of the persistable buffer list (S-041 FR-B8, TC-3; the
 * [com.example.andromacs.ui.navigation.NavStateSaver] pattern): a flat
 * `ArrayList` of `path, lastView.name` string pairs — Bundle primitives
 * only, so the list survives process death. Special slots (`*Occur*`,
 * `*Clocktable*`) are never saved; corrupted data restores as `null`
 * (Compose falls back to the initial value instead of crashing).
 */
val BufferListSaver: Saver<List<BufferEntry>, Any> = listSaver(
    save = { entries ->
        entries.filter { !BufferListModel.isSpecial(it.path) }
            .flatMap { listOf(it.path, it.lastView.name) }
    },
    restore = { saved ->
        if (saved.size % 2 != 0) {
            null
        } else {
            val entries = ArrayList<BufferEntry>(saved.size / 2)
            var valid = true
            var index = 0
            while (index < saved.size) {
                val path = saved[index] as? String
                val viewName = saved[index + 1] as? String
                val view = viewName?.let { name ->
                    BufferView.entries.firstOrNull { it.name == name }
                }
                if (path == null || view == null || BufferListModel.isSpecial(path)) {
                    valid = false
                    break
                }
                entries += BufferEntry(path, view)
                index += 2
            }
            if (valid) entries else null
        }
    },
)