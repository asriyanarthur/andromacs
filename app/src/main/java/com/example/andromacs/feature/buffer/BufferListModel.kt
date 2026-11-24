package com.example.andromacs.feature.buffer

/** Where a file buffer opens when it is switched to (S-041 FR-B1). */
enum class BufferView {
    OUTLINE,
    EDITOR,
}

/**
 * One buffer of the session registry (S-041 FR-B1).
 *
 * @property path registry path; [BufferListModel.OCCUR_PATH] for the special
 *   `*Occur*` buffer (its [lastView] is irrelevant — the row opens
 *   `Screen.Occur`), [BufferListModel.CLOCKTABLE_PATH] for `*Clocktable*`
 *   (opens `Screen.Clocktable`, S-045 FR-C2.2).
 * @property lastView view to restore on `switch-to-buffer` (FR-B3).
 */
data class BufferEntry(val path: String, val lastView: BufferView)

/**
 * Pure MRU model of the buffer list (S-041 FR-B1, TC-2, T-237).
 *
 * No Android dependencies: the session registry (T-238) wraps it in a
 * `StateFlow`, publishes dirty flags from the editor and releases buffer state
 * on kill/eviction. The model keeps only the order, the last view and the dirty
 * markers — no UI state (folding/scroll), see S-041 §11.
 *
 * The list is most-recently-used first (the current buffer is [entries] first).
 * The special `*Occur*` buffer is part of the order (a new `occur` touches it to
 * the front, FR-O5) but is NOT counted against [capacity] (FR-B1: `*Occur*`
 * lives above the 20-buffer limit). `*Clocktable*` (S-045 FR-C2.2, T-258) is
 * the same kind of special slot: MRU/kill/switch parity, never evicted, never
 * persisted.
 */
class BufferListModel(private val capacity: Int = DEFAULT_CAPACITY) {

    init {
        require(capacity > 0) { "capacity must be > 0: $capacity" }
    }

    private val mru = mutableListOf<BufferEntry>()
    private val dirty = linkedSetOf<String>()

    /** Buffers in MRU order (current first), including `*Occur*` when present. */
    val entries: List<BufferEntry> get() = mru.toList()

    /** Paths with unsaved editor changes (S-041 FR-B6). */
    val dirtyPaths: Set<String> get() = dirty.toSet()

    /** True while the special `*Occur*` buffer is alive (FR-O5). */
    val hasOccur: Boolean get() = mru.any { it.path == OCCUR_PATH }

    /** True while the special `*Clocktable*` buffer is alive (S-045 FR-C2.2). */
    val hasClocktable: Boolean get() = mru.any { it.path == CLOCKTABLE_PATH }

    /**
     * Opens [path] in [view]: an existing buffer moves to the front and updates
     * its [BufferEntry.lastView], a new one is added to the front and then
     * [evictOverflow] runs (FR-B1).
     */
    fun touch(path: String, view: BufferView) {
        val index = mru.indexOfFirst { it.path == path }
        if (index >= 0) mru.removeAt(index)
        mru.add(0, BufferEntry(path, view))
        if (index < 0) evictOverflow()
    }

    /** Publishes/clears the unsaved-changes marker of [path] (FR-B6). */
    fun setDirty(path: String, dirty: Boolean) {
        if (dirty) {
            this.dirty += path
        } else {
            this.dirty -= path
        }
    }

    /**
     * Removes the buffer [path] and forgets its dirty flag (FR-B4). Returns
     * `false` when the buffer was not open. Never touches the file on disk.
     */
    fun kill(path: String): Boolean {
        dirty -= path
        val index = mru.indexOfFirst { it.path == path }
        if (index < 0) return false
        mru.removeAt(index)
        return true
    }

    /**
     * Sets the `*Occur*` slot (FR-O5): always exactly one entry, replaced and
     * moved to the front on every new occur (`present = true`); `false` kills it.
     */
    fun setOccur(present: Boolean) = setSpecial(OCCUR_PATH, present)

    /** Kills the `*Occur*` buffer; no-op when it is not present (FR-O5). */
    fun killOccur() {
        kill(OCCUR_PATH)
    }

    /**
     * Sets the `*Clocktable*` slot (S-045 FR-C2.2, T-258): the `*Occur*` rule —
     * one entry, replaced and touched to the front on every new report.
     */
    fun setClocktable(present: Boolean) = setSpecial(CLOCKTABLE_PATH, present)

    /** Kills the `*Clocktable*` buffer; no-op when it is not present. */
    fun killClocktable() {
        kill(CLOCKTABLE_PATH)
    }

    private fun setSpecial(path: String, present: Boolean) {
        if (!present) {
            kill(path)
            return
        }
        val index = mru.indexOfFirst { it.path == path }
        if (index >= 0) mru.removeAt(index)
        mru.add(0, BufferEntry(path, BufferView.OUTLINE))
    }

    /**
     * LRU eviction of clean file buffers while more than [capacity] are open
     * (FR-B1). Dirty buffers are never evicted, so the list may stay above
     * [capacity] when everything is dirty; the current buffer (the first one)
     * and the special slots (`*Occur*`/`*Clocktable*`) are never evicted.
     * Returns the evicted paths, oldest first, so the caller can release their
     * state.
     */
    fun evictOverflow(): List<String> {
        var fileBuffers = mru.count { !isSpecial(it.path) }
        if (fileBuffers <= capacity) return emptyList()

        val evicted = mutableListOf<String>()
        var index = mru.lastIndex
        while (fileBuffers > capacity && index > 0) {
            val entry = mru[index]
            if (!isSpecial(entry.path) && entry.path !in dirty) {
                mru.removeAt(index)
                evicted += entry.path
                fileBuffers--
            }
            index--
        }
        return evicted
    }

    companion object {
        /** Buffer limit of the session registry (FR-B1, OQ-S041-5). */
        const val DEFAULT_CAPACITY: Int = 20

        /** Path of the special occur-results buffer (FR-O5). */
        const val OCCUR_PATH: String = "*Occur*"

        /** Path of the special clocktable-report buffer (S-045 FR-C2.2). */
        const val CLOCKTABLE_PATH: String = "*Clocktable*"

        /** Special (non-file) buffer slots: MRU members, never evicted/persisted. */
        fun isSpecial(path: String): Boolean = path == OCCUR_PATH || path == CLOCKTABLE_PATH
    }
}
