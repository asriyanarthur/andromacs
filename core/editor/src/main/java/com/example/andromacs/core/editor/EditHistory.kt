package com.example.andromacs.core.editor

/**
 * Snapshot undo/redo history for [EditorBuffer] (S-005 FR-6, T-031).
 *
 * The buffer is immutable, so a history entry is a reference to a previous
 * state. Two limits keep memory bounded:
 * - [DEFAULT_CAPACITY] = 100 edits (a comfortable session depth);
 * - [DEFAULT_MAX_BYTES] = 16 MiB of referenced serialized content. For large
 *   files this keeps fewer snapshots than 100; the current buffer is never
 *   evicted, and at least one undo step is retained even if it exceeds the
 *   budget.
 *
 * Semantics:
 * - [record] stores the **previous** current buffer, so [undo] returns it;
 * - a new edit clears redo (linear history, no branches);
 * - [markSaved] rebases dirty state of every snapshot to the newly saved
 *   bytes, so undoing back to the saved content is clean and undoing past it
 *   is dirty;
 * - [reset] is used on load / external reload;
 * - each retained snapshot contributes its serialized size to [totalBytes]
 *   exactly once, wherever it lives (current, undo or redo) — T-151.
 *
 * Not thread-safe; owned by the editor ViewModel. Selection/cursor positions
 * are not part of the snapshot (documented M4 limitation).
 */
class EditHistory(
    initial: EditorBuffer,
    private val capacity: Int = DEFAULT_CAPACITY,
    private val maxBytes: Int = DEFAULT_MAX_BYTES,
) {

    init {
        require(capacity > 0) { "capacity must be > 0: $capacity" }
        require(maxBytes > 0) { "maxBytes must be > 0: $maxBytes" }
    }

    private val undoStack = ArrayDeque<Snapshot>()
    private val redoStack = ArrayDeque<Snapshot>()
    private var current = Snapshot(initial, initial.serializedSize)

    /**
     * Serialized bytes referenced by every retained snapshot (current + undo +
     * redo), each snapshot counted **once** (T-151).
     *
     * Accumulated as [Long] so a sum of snapshot sizes can never overflow while
     * snapshots are being added before [trim] runs (`maxBytes` itself is an Int,
     * so the retained total is bounded by it once trimming has happened).
     * Public read-only: test/diagnostic aid, not part of the editor contract.
     */
    var totalBytes: Long = current.bytes.toLong()
        private set

    /** Current buffer; always the same object the owner put in [record]. */
    val buffer: EditorBuffer get() = current.buffer

    val canUndo: Boolean get() = undoStack.isNotEmpty()

    val canRedo: Boolean get() = redoStack.isNotEmpty()

    /** Number of retained undo steps (test/diagnostic aid). */
    val undoCount: Int get() = undoStack.size

    /** Number of retained redo steps (test/diagnostic aid). */
    val redoCount: Int get() = redoStack.size

    /**
     * Records [next] as the new current buffer and returns it.
     *
     * Passing the same instance is a no-op. The previous current state becomes
     * one undo step; redo is discarded.
     */
    fun record(next: EditorBuffer): EditorBuffer {
        if (next === current.buffer) return current.buffer

        // `current` already contributes its bytes to [totalBytes]; moving it to
        // the undo stack is byte-neutral (T-151: it used to be added a second
        // time here, halving the effective undo depth on large files).
        undoStack.addLast(current)
        clearRedo()

        current = Snapshot(next, next.serializedSize)
        totalBytes += current.bytes
        trim()
        return current.buffer
    }

    /** Restores the previous snapshot, or returns `null` when there is none. */
    fun undo(): EditorBuffer? {
        val previous = undoStack.removeLastOrNull() ?: return null
        redoStack.addLast(current)
        current = previous
        trim()
        return current.buffer
    }

    /** Re-applies an undone snapshot, or returns `null` when there is none. */
    fun redo(): EditorBuffer? {
        val next = redoStack.removeLastOrNull() ?: return null
        undoStack.addLast(current)
        current = next
        trim()
        return current.buffer
    }

    /**
     * Marks the current content as saved and rebases all snapshots to it.
     *
     * @return the current buffer with `isDirty == false`
     */
    fun markSaved(): EditorBuffer {
        val savedBytes = current.buffer.toBytes()
        current = current.copy(buffer = current.buffer.markSaved())
        rebase(undoStack, savedBytes)
        rebase(redoStack, savedBytes)
        return current.buffer
    }

    /** Clears history and starts from [buffer] (load / external reload). */
    fun reset(buffer: EditorBuffer) {
        undoStack.clear()
        redoStack.clear()
        current = Snapshot(buffer, buffer.serializedSize)
        totalBytes = current.bytes.toLong()
    }

    private fun clearRedo() {
        for (snapshot in redoStack) {
            totalBytes -= snapshot.bytes
        }
        redoStack.clear()
    }

    private fun rebase(stack: ArrayDeque<Snapshot>, savedBytes: ByteArray) {
        if (stack.isEmpty()) return
        val rebased = stack.map { snapshot ->
            snapshot.copy(buffer = snapshot.buffer.withSavedBaseline(savedBytes))
        }
        stack.clear()
        stack.addAll(rebased)
    }

    private fun trim() {
        while (undoStack.size > capacity) {
            totalBytes -= undoStack.removeFirst().bytes
        }
        while (redoStack.size > capacity) {
            totalBytes -= redoStack.removeFirst().bytes
        }
        // Prefer dropping the oldest undo step; if only the current state and
        // one undo step remain, keep them even when over budget (a single
        // large snapshot cannot be made smaller).
        while (totalBytes > maxBytes && (undoStack.size > 1 || redoStack.isNotEmpty())) {
            totalBytes -= if (undoStack.size > 1) {
                undoStack.removeFirst().bytes
            } else {
                redoStack.removeFirst().bytes
            }
        }
    }

    private data class Snapshot(
        val buffer: EditorBuffer,
        val bytes: Int,
    )

    companion object {
        const val DEFAULT_CAPACITY: Int = 100
        const val DEFAULT_MAX_BYTES: Int = 16 * 1024 * 1024
    }
}
