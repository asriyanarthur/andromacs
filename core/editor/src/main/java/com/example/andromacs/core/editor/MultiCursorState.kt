package com.example.andromacs.core.editor

/**
 * Multiple-cursors core (S-064 FR-1/FR-2, ADR-0025, T-362). Pure JVM.
 *
 * Master cursor lives in the ViewModel (point/mark); this state holds the
 * fake cursors. One command = one fan-out operation over all cursors: edits
 * are applied end→start in a single [EditorBuffer.replaceRanges] pass, cursor
 * offsets are remapped under the shifts, coincident points merge (master
 * wins). Semantics canon — P-009 §1 (magnars/multiple-cursors.el).
 */

/** Fake cursor: absolute LF offsets; [mark] `null` — no region. */
data class FakeCursor(val point: Int, val mark: Int? = null) {
    /** Normalized region start (min of point/mark); point when no mark. */
    val regionStart: Int get() = if (mark == null) point else minOf(point, mark)

    /** Normalized region end exclusive (max of point/mark); point when no mark. */
    val regionEnd: Int get() = if (mark == null) point else maxOf(point, mark)
}

/** Master cursor snapshot passed by the ViewModel (S-064 FR-2). */
data class MasterCursor(val point: Int, val mark: Int? = null) {
    val regionStart: Int get() = if (mark == null) point else minOf(point, mark)
    val regionEnd: Int get() = if (mark == null) point else maxOf(point, mark)
}

/** Result of a fan-out command: new buffer + remapped master/fake cursors. */
data class FanOutResult(
    val buffer: EditorBuffer,
    val masterPoint: Int,
    val masterMark: Int?,
    val cursors: List<FakeCursor>,
)

/** Marking command outcome: errors are values, not exceptions (S-064 FR-1). */
sealed interface MarkOutcome {
    data class Ok(val cursors: List<FakeCursor>) : MarkOutcome
    data class Err(val message: String) : MarkOutcome
}

/**
 * Fake-cursor set with fan-out operations. Immutable; every operation returns
 * a [FanOutResult] (buffer unchanged for motions/set-mark).
 */
class MultiCursorState(val cursors: List<FakeCursor> = emptyList()) {

    /** Total cursor count including master (limit applies to it, m-5 review). */
    val totalCount: Int get() = cursors.size + 1

    // ------------------------------------------------------------------
    // Editing fan-out
    // ------------------------------------------------------------------

    /**
     * Inserts [text] at every cursor: with an active mark the cursor's region
     * is replaced (transient-mark, S-064 FR-4), without — insertion at point.
     * Consumed regions deactivate their mark. Newline inside [text] fans out
     * as part of the string (C-j semantics without auto-indent, m-3 review).
     */
    fun insert(buffer: EditorBuffer, master: MasterCursor, text: String): FanOutResult =
        applyEdits(buffer, master, clearMarks = true) { point, mark ->
            if (mark != null) {
                EditorBuffer.RangeEdit(minOf(point, mark), maxOf(point, mark), text)
            } else {
                EditorBuffer.RangeEdit(point, point, text)
            }
        }

    /** Newline fan-out (S-064 FR-3 `C-j`): insertion of "\n" at all cursors. */
    fun newline(buffer: EditorBuffer, master: MasterCursor): FanOutResult =
        insert(buffer, master, "\n")

    /**
     * Deletes [n] chars before every cursor (DEL fan-out); an active mark
     * deletes the cursor's region instead (Emacs delete-active-region).
     * [pointMin] (T-373 D4) clamps the ranges — DEL at the accessible start
     * is inert (Emacs beginning-of-buffer); the default keeps the old behaviour.
     */
    fun deleteBackward(
        buffer: EditorBuffer,
        master: MasterCursor,
        n: Int = 1,
        pointMin: Int = 0,
    ): FanOutResult =
        applyEdits(buffer, master, clearMarks = true) { point, mark ->
            if (mark != null) {
                EditorBuffer.RangeEdit(minOf(point, mark), maxOf(point, mark), "")
            } else {
                // coerceAtMost: курсор за pointMin (defensive) — zero-width, не инверсия.
                EditorBuffer.RangeEdit(maxOf(pointMin, point - n).coerceAtMost(point), point, "")
            }
        }

    /**
     * Deletes [n] chars after every cursor (`C-d` fan-out); region-aware.
     * [pointMax] (T-373 D4) clamps the ranges — C-d at the accessible end is
     * inert (Emacs end-of-buffer); the default keeps the old behaviour.
     */
    fun deleteForward(
        buffer: EditorBuffer,
        master: MasterCursor,
        n: Int = 1,
        pointMax: Int = editableLength(buffer),
    ): FanOutResult =
        applyEdits(buffer, master, clearMarks = true) { point, mark ->
            if (mark != null) {
                EditorBuffer.RangeEdit(minOf(point, mark), maxOf(point, mark), "")
            } else {
                // coerceAtLeast: курсор за pointMax (defensive) — zero-width, не инверсия.
                EditorBuffer.RangeEdit(point, minOf(pointMax, point + n).coerceAtLeast(point), "")
            }
        }

    /**
     * `M-y` fan-out (S-064 FR-7, T-364): replaces the last yank at EVERY
     * cursor — anchor = point − [lastLength] (the shared length of the previous
     * `C-y`/`M-y` insertion), clamped to the buffer start. Marks deactivate.
     */
    fun replaceLastYank(
        buffer: EditorBuffer,
        master: MasterCursor,
        lastLength: Int,
        text: String,
    ): FanOutResult = applyEdits(buffer, master, clearMarks = true) { point, _ ->
        EditorBuffer.RangeEdit(maxOf(0, point - lastLength), point, text)
    }

    // ------------------------------------------------------------------
    // Motion / mark fan-out (buffer unchanged)
    // ------------------------------------------------------------------

    /**
     * Motion fan-out over the FR-7 whitelist (`C-f/b/n/p`, `M-f/b`, `C-a/e`);
     * `M-<`/`M->` are run-once and never reach here (M-2 review). Marks stay
     * (regions extend); coincident points merge.
     */
    fun move(
        buffer: EditorBuffer,
        master: MasterCursor,
        command: EmacsMotion.Command,
        pointMin: Int = 0,
        pointMax: Int = editableLength(buffer),
    ): FanOutResult {
        require(command in FANOUT_MOTIONS) {
            "motion $command is not fan-out (S-064 FR-7)"
        }
        val document = ListMotionDocument(buffer.lines, buffer.endsWithNewline)
        val newMaster = EmacsMotion.move(document, master.point, command, pointMin, pointMax)
        val moved = cursors.map { cursor ->
            val motion = EmacsMotion.move(document, cursor.point, command, pointMin, pointMax)
            cursor.copy(point = motion.offset)
        }
        val merged = mergeCollisions(newMaster.offset, master.mark, moved)
        return FanOutResult(buffer, newMaster.offset, master.mark, merged)
    }

    /**
     * `C-SPC` fan-out: set-mark independently per cursor by S-059 FR-2 —
     * active mark deactivates, otherwise mark = point (m-4 review).
     * Buffer unchanged.
     */
    fun setMark(buffer: EditorBuffer, master: MasterCursor): FanOutResult {
        val newMasterMark = if (master.mark != null) null else master.point
        val toggled = cursors.map { cursor ->
            if (cursor.mark != null) cursor.copy(mark = null) else cursor.copy(mark = cursor.point)
        }
        // Coincident points merge even without a buffer change (M-3 review).
        val merged = mergeCollisions(master.point, newMasterMark, toggled)
        return FanOutResult(buffer, master.point, newMasterMark, merged)
    }

    // ------------------------------------------------------------------
    // Internals
    // ------------------------------------------------------------------

    private fun applyEdits(
        buffer: EditorBuffer,
        master: MasterCursor,
        clearMarks: Boolean,
        editFor: (point: Int, mark: Int?) -> EditorBuffer.RangeEdit,
    ): FanOutResult {
        val edits = ArrayList<EditorBuffer.RangeEdit>(cursors.size + 1)
        edits += editFor(master.point, master.mark)
        cursors.forEach { cursor -> edits += editFor(cursor.point, cursor.mark) }
        // Caller-side dedup + sort (replaceRanges precondition, M-3 review).
        val prepared = edits.distinct().sortedBy { it.start }
        val newBuffer = buffer.replaceRanges(prepared)

        // Remap offsets end→start; consumed regions deactivate their mark.
        var masterPoint = master.point
        var masterMark = master.mark
        val remapped = ArrayList<FakeCursor>(cursors.size)
        for (cursor in cursors) {
            var point = cursor.point
            var mark = cursor.mark
            for (edit in prepared.asReversed()) {
                point = remap(point, edit)
                if (mark != null) mark = remap(mark, edit)
            }
            remapped += FakeCursor(point, if (clearMarks && cursor.mark != null) null else mark)
        }
        for (edit in prepared.asReversed()) {
            masterPoint = remap(masterPoint, edit)
            if (masterMark != null) masterMark = remap(masterMark, edit)
        }
        if (clearMarks && master.mark != null) masterMark = null
        val merged = mergeCollisions(masterPoint, masterMark, remapped)
        return FanOutResult(newBuffer, masterPoint, masterMark, merged)
    }

    private fun remap(offset: Int, edit: EditorBuffer.RangeEdit): Int =
        remapOffset(offset, edit)

    companion object {
        /** Product cursor limit — total count including master (S-064 FR-2). */
        const val MAX_CURSORS = 1000

        /**
         * Offset remap under one range edit (S-064 FR-2): after the edit —
         * shift by the delta; inside/at the start — follow the replacement
         * end; before — unchanged. Shared with the ViewModel's master-only
         * fallback (S-064 FR-4, M-4 review), where fake cursors survive an
         * unclassifiable IME diff with shift/clamp.
         */
        fun remapOffset(offset: Int, edit: EditorBuffer.RangeEdit): Int {
            val delta = edit.replacement.length - (edit.end - edit.start)
            return when {
                offset >= edit.end -> offset + delta
                // A point at the edit start follows the inserted text (region
                // replace puts point after the replacement, either orientation).
                offset >= edit.start -> edit.start + edit.replacement.length
                else -> offset
            }
        }

        /** FR-7 fan-out motion whitelist (canon P-009 §1; M-2 review). */
        val FANOUT_MOTIONS: Set<EmacsMotion.Command> = setOf(
            EmacsMotion.Command.FORWARD_CHAR,
            EmacsMotion.Command.BACKWARD_CHAR,
            EmacsMotion.Command.NEXT_LINE,
            EmacsMotion.Command.PREVIOUS_LINE,
            EmacsMotion.Command.FORWARD_WORD,
            EmacsMotion.Command.BACKWARD_WORD,
            EmacsMotion.Command.BEGINNING_OF_LINE,
            EmacsMotion.Command.END_OF_LINE,
        )

        /** Absolute LF length without building the document string. */
        fun editableLength(buffer: EditorBuffer): Int {
            if (buffer.lineCount == 0) return 0
            var total = 0
            for (line in buffer.lines) total += line.length
            return total + buffer.lineCount - 1 + if (buffer.endsWithNewline) 1 else 0
        }

        /**
         * Coincident-point merge (M-3 review): a fake equal to master drops
         * (master wins); among fakes the first in buffer order survives.
         * Result sorted by point.
         */
        fun mergeCollisions(
            masterPoint: Int,
            masterMark: Int?,
            fakes: List<FakeCursor>,
        ): List<FakeCursor> {
            val sorted = fakes.sortedBy { it.point }
            val out = ArrayList<FakeCursor>(sorted.size)
            var lastPoint = -1
            for (cursor in sorted) {
                if (cursor.point == masterPoint) continue
                if (cursor.point == lastPoint) continue
                out += cursor
                lastPoint = cursor.point
            }
            return out
        }

        // ------------------------------------------------------------------
        // Marking algorithms (S-064 FR-1, canon P-009 §1)
        // ------------------------------------------------------------------

        /**
         * Emacs `current-column` at [point]: offset within the line clamped to
         * the line length — at point-max of a trailing-newline buffer the
         * final `\n` is not a line character (T-365 gate defect: the raw
         * difference gave length+1 and shifted mark-lines/edit-lines columns).
         */
        private fun pointColumn(document: ListMotionDocument, point: Int): Int {
            val line = document.lineOfOffset(point)
            return minOf(point - document.lineStartOffset(line), document.line(line).length)
        }

        /**
         * `mc/edit-lines`: a cursor on every line of the mark..point region at
         * the POINT column; short lines — cursor at their end; master stays at
         * point (its position is excluded). Active mark required; the caller
         * clears master mark afterwards. Errors are values.
         */
        fun editLines(
            buffer: EditorBuffer,
            mark: Int?,
            point: Int,
            pointMin: Int = 0,
            pointMax: Int = editableLength(buffer),
        ): MarkOutcome {
            if (mark == null) return MarkOutcome.Err("Mark a set of lines first")
            val document = ListMotionDocument(buffer.lines, buffer.endsWithNewline)
            val column = pointColumn(document, point)
            val fromLine = document.lineOfOffset(minOf(mark, point).coerceIn(pointMin, pointMax))
            val toLine = document.lineOfOffset(maxOf(mark, point).coerceIn(pointMin, pointMax))
            val out = ArrayList<FakeCursor>()
            for (line in fromLine..toLine) {
                val start = document.lineStartOffset(line)
                val length = document.line(line).length
                val pos = (start + minOf(column, length)).coerceIn(pointMin, pointMax)
                if (pos != point) out += FakeCursor(pos)
            }
            return limited(out.distinctBy { it.point }.sortedBy { it.point })
        }

        /**
         * `mc/mark-next-like-this`: with a non-empty [region] — case-sensitive
         * substring search FORWARD from the farthest (last) cursor, no wrap;
         * the new cursor keeps the region's point/mark orientation. Without a
         * region — a cursor on the next line at the same column (mc/mark-lines).
         */
        fun markNextLikeThis(
            buffer: EditorBuffer,
            master: MasterCursor,
            cursors: List<FakeCursor>,
            region: String?,
            pointMin: Int = 0,
            pointMax: Int = editableLength(buffer),
        ): MarkOutcome = markLikeThis(buffer, master, cursors, region, forward = true, pointMin, pointMax)

        /** `mc/mark-previous-like-this`: mirror — BACKWARD from the earliest cursor. */
        fun markPreviousLikeThis(
            buffer: EditorBuffer,
            master: MasterCursor,
            cursors: List<FakeCursor>,
            region: String?,
            pointMin: Int = 0,
            pointMax: Int = editableLength(buffer),
        ): MarkOutcome = markLikeThis(buffer, master, cursors, region, forward = false, pointMin, pointMax)

        private fun markLikeThis(
            buffer: EditorBuffer,
            master: MasterCursor,
            cursors: List<FakeCursor>,
            region: String?,
            forward: Boolean,
            pointMin: Int,
            pointMax: Int,
        ): MarkOutcome {
            val all = cursors + FakeCursor(master.point, master.mark)
            if (region.isNullOrEmpty()) {
                // No-region path: next/previous line at the anchor's column.
                val anchor = if (forward) all.maxByOrNull { it.point }!! else all.minByOrNull { it.point }!!
                val document = ListMotionDocument(buffer.lines, buffer.endsWithNewline)
                val line = document.lineOfOffset(anchor.point)
                val column = pointColumn(document, anchor.point)
                val targetLine = line + if (forward) 1 else -1
                if (targetLine < 0 || targetLine >= document.lineCount) {
                    return MarkOutcome.Err("no more matches found.")
                }
                val start = document.lineStartOffset(targetLine)
                val pos = start + minOf(column, document.line(targetLine).length)
                if (pos < pointMin || pos > pointMax) return MarkOutcome.Err("no more matches found.")
                return limited(mergeCollisions(master.point, master.mark, cursors + FakeCursor(pos)))
            }
            val text = buffer.editableText()
            // Orientation from master's region (forward when master unmarked).
            val backward = master.mark != null && master.point < master.mark
            val newCursor: (Int) -> FakeCursor = { matchStart ->
                if (backward) FakeCursor(matchStart, matchStart + region.length)
                else FakeCursor(matchStart + region.length, matchStart)
            }
            val matchStart: Int = if (forward) {
                val from = all.maxOf { it.regionEnd }.coerceAtLeast(pointMin)
                val found = text.indexOf(region, from)
                if (found < 0 || found + region.length > pointMax) -1 else found
            } else {
                val before = all.minOf { it.regionStart }.coerceAtMost(pointMax)
                // Канон search-backward (M-1 ревью M85): конец совпадения ≤
                // границы поиска — старт не дальше before - region.length,
                // иначе совпадение залезает в регион самого раннего курсора.
                val found = text.lastIndexOf(region, before - region.length)
                if (found < pointMin) -1 else found
            }
            if (matchStart < 0) return MarkOutcome.Err("no more matches found.")
            val cursor = newCursor(matchStart)
            return limited(mergeCollisions(master.point, master.mark, cursors + cursor))
        }

        /**
         * `mc/mark-all-like-this`: every occurrence of the non-empty [region]
         * from the buffer start except the master's own position; previous
         * fakes are dropped. Orientation follows master's region.
         */
        fun markAllLikeThis(
            buffer: EditorBuffer,
            master: MasterCursor,
            region: String,
            pointMin: Int = 0,
            pointMax: Int = editableLength(buffer),
        ): MarkOutcome {
            if (region.isEmpty()) return MarkOutcome.Err("Mark a region to match first.")
            val text = buffer.editableText()
            val backward = master.mark != null && master.point < master.mark
            val masterStart = master.regionStart
            val masterEnd = master.regionEnd
            val out = ArrayList<FakeCursor>()
            // Канон search-forward (M-1 ревью M85): шаг от КОНЦА совпадения —
            // перекрывающиеся вхождения не маркируются; совпадения,
            // пересекающие регион master, пропускаются (предусловие
            // непересечения replaceRanges, FR-2).
            var found = text.indexOf(region, pointMin)
            while (found >= 0 && found + region.length <= pointMax) {
                val end = found + region.length
                val overlapsMaster = found < masterEnd && masterStart < end
                if (found != masterStart && !overlapsMaster) {
                    out += if (backward) FakeCursor(found, end) else FakeCursor(end, found)
                }
                found = text.indexOf(region, end)
            }
            return limited(out)
        }

        /** Limit gate: total (fakes + master) over MAX_CURSORS — value, not throw. */
        private fun limited(cursors: List<FakeCursor>): MarkOutcome =
            if (cursors.size + 1 > MAX_CURSORS) {
                MarkOutcome.Err("cursor limit $MAX_CURSORS exceeded")
            } else {
                MarkOutcome.Ok(cursors)
            }
    }
}