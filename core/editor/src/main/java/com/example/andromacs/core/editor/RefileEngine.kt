package com.example.andromacs.core.editor

/**
 * Line-based request to move a headline subtree (T-050).
 *
 * Coordinates come from the parser: [sourceStartLine]/[sourceEndLine] are the
 * half-open range of the moved headline (headline + planning/properties +
 * children), [targetStartLine] is the target headline line (`-1` for the file
 * root) and [targetInsertLine] is its `endLine` (one past the target subtree).
 * [targetLevel] is the target headline's level; `0` means "top level": the
 * moved root becomes level 1.
 */
data class RefileRequest(
    val sourceStartLine: Int,
    val sourceEndLine: Int,
    val sourceLevel: Int,
    val targetInsertLine: Int,
    val targetStartLine: Int = -1,
    val targetLevel: Int = 0,
)

sealed interface RefileResult {

    /**
     * [origin] is the source after removal; [target] is the destination after
     * insertion. For a same-file move both references are the same buffer.
     */
    data class Success(
        val origin: EditorBuffer,
        val target: EditorBuffer,
        val insertedLine: Int,
    ) : RefileResult

    data class Rejected(val reason: Reason) : RefileResult

    enum class Reason {
        INVALID_SOURCE_RANGE,

        /** The first moved line is not a headline of the expected level. */
        NOT_A_HEADLINE,

        INVALID_TARGET_LINE,

        /** A headline cannot be moved under itself. */
        TARGET_IS_SOURCE,

        /** The target is inside the moved subtree (would duplicate/loop). */
        TARGET_INSIDE_SOURCE,

        /** Level arithmetic would produce a level < 1. */
        INVALID_LEVEL,
    }
}

/**
 * Pure refile transformation over [EditorBuffer]s (S-009 FR-1, T-050).
 *
 * Rules (fixated here and pinned by tests):
 * - the moved range is `[sourceStartLine, sourceEndLine)` exactly as the parser
 *   computed it (planning, properties and drawers are inside the range); only
 *   trailing blank lines are dropped so the block does not carry separators;
 * - every headline inside the subtree is shifted by
 *   `(targetLevel + 1) - sourceLevel`, so the moved root becomes a **child** of
 *   the target (top level for [RefileRequest.targetLevel] `0`);
 * - insertion point is the end of the target subtree, before its trailing blank
 *   lines; exactly one blank line is added before/after only when the adjacent
 *   existing line is non-blank (no extra empty lines are produced);
 * - line endings/BOM/final newline of **both** documents are preserved by
 *   [EditorBuffer]. A same-file move recalcs the insertion index after removal.
 */
object RefileEngine {

    fun refileBetween(
        source: EditorBuffer,
        target: EditorBuffer,
        request: RefileRequest,
    ): RefileResult {
        if (!isValidTargetRange(request)) {
            return RefileResult.Rejected(RefileResult.Reason.INVALID_TARGET_LINE)
        }
        val moved = extract(source, request) ?: return rejectFrom(source, request)
        val shifted = shiftLevels(moved.lines, targetLevelFor(request) - request.sourceLevel)
            ?: return RefileResult.Rejected(RefileResult.Reason.INVALID_LEVEL)

        val origin = source.replaceRange(
            start = request.sourceStartLine,
            endExclusive = request.sourceEndLine,
            newLines = emptyList(),
        )
        val insertion = insertionLines(target, request.targetInsertLine, shifted)
            ?: return RefileResult.Rejected(RefileResult.Reason.INVALID_TARGET_LINE)
        val result = target.replaceRange(
            start = insertion.index,
            endExclusive = insertion.index,
            newLines = insertion.lines,
        )
        return RefileResult.Success(
            origin = origin,
            target = result,
            insertedLine = insertion.index + insertion.movedOffset,
        )
    }

    fun refileWithin(buffer: EditorBuffer, request: RefileRequest): RefileResult {
        if (!isValidTargetRange(request)) {
            return RefileResult.Rejected(RefileResult.Reason.INVALID_TARGET_LINE)
        }
        val moved = extract(buffer, request) ?: return rejectFrom(buffer, request)
        if (request.targetLevel >= 1) {
            when {
                request.targetStartLine == request.sourceStartLine ->
                    return RefileResult.Rejected(RefileResult.Reason.TARGET_IS_SOURCE)

                request.targetStartLine > request.sourceStartLine &&
                    request.targetInsertLine <= request.sourceEndLine ->
                    return RefileResult.Rejected(RefileResult.Reason.TARGET_INSIDE_SOURCE)
            }
        }
        val shifted = shiftLevels(moved.lines, targetLevelFor(request) - request.sourceLevel)
            ?: return RefileResult.Rejected(RefileResult.Reason.INVALID_LEVEL)

        val removed = request.sourceEndLine - request.sourceStartLine
        val origin = buffer.replaceRange(
            start = request.sourceStartLine,
            endExclusive = request.sourceEndLine,
            newLines = emptyList(),
        )
        val adjusted = if (request.targetInsertLine > request.sourceEndLine) {
            request.targetInsertLine - removed
        } else {
            request.targetInsertLine
        }

        val insertion = insertionLines(origin, adjusted, shifted)
            ?: return RefileResult.Rejected(RefileResult.Reason.INVALID_TARGET_LINE)
        val result = origin.replaceRange(
            start = insertion.index,
            endExclusive = insertion.index,
            newLines = insertion.lines,
        )
        return RefileResult.Success(
            origin = result,
            target = result,
            insertedLine = insertion.index + insertion.movedOffset,
        )
    }

    private fun isValidTargetRange(request: RefileRequest): Boolean =
        request.targetLevel <= 0 || request.targetInsertLine > request.targetStartLine

    private fun targetLevelFor(request: RefileRequest): Int =
        if (request.targetLevel <= 0) 1 else request.targetLevel + 1

    private data class Moved(val lines: List<String>)

    private fun extract(buffer: EditorBuffer, request: RefileRequest): Moved? {
        val start = request.sourceStartLine
        val end = request.sourceEndLine
        if (start < 0 || end > buffer.lineCount || end <= start) return null
        if (request.sourceLevel < 1) return null
        if (headlineLevel(buffer[start]) != request.sourceLevel) return null

        val range = buffer.range(start, end).toMutableList()
        while (range.size > 1 && range.last().isBlank()) {
            range.removeAt(range.lastIndex)
        }
        return Moved(range)
    }

    private fun rejectFrom(buffer: EditorBuffer, request: RefileRequest): RefileResult {
        val start = request.sourceStartLine
        val end = request.sourceEndLine
        val rangeInvalid = start < 0 || end > buffer.lineCount || end <= start
        return RefileResult.Rejected(
            if (rangeInvalid) {
                RefileResult.Reason.INVALID_SOURCE_RANGE
            } else {
                RefileResult.Reason.NOT_A_HEADLINE
            },
        )
    }

    private fun shiftLevels(lines: List<String>, delta: Int): List<String>? {
        if (delta == 0) return lines
        val shifted = ArrayList<String>(lines.size)
        for (line in lines) {
            val level = headlineLevel(line) ?: run {
                shifted += line
                continue
            }
            val newLevel = level + delta
            if (newLevel < 1) return null
            shifted += "*".repeat(newLevel) + line.substring(level)
        }
        return shifted
    }

    private data class Insertion(
        val index: Int,
        val lines: List<String>,
        val movedOffset: Int,
    )

    /**
     * Inserts [moved] at the end of the target subtree (its `endLine`).
     *
     * The target's own trailing blank separator (if any) stays before the moved
     * block, so no `<blank><blank>` is produced; a blank line is added only when
     * the neighbouring line is non-blank — that also separates the moved block
     * from the next headline. Repeated refiles therefore do not pile up empty
     * lines.
     */
    private fun insertionLines(
        target: EditorBuffer,
        insertLine: Int,
        moved: List<String>,
    ): Insertion? {
        if (insertLine < 0 || insertLine > target.lineCount) return null
        val index = insertLine
        val blankBefore = index > 0 && target[index - 1].isNotBlank()
        val blankAfter = index < target.lineCount && target[index].isNotBlank()
        val lines = buildList {
            if (blankBefore) add("")
            addAll(moved)
            if (blankAfter) add("")
        }
        return Insertion(index = index, lines = lines, movedOffset = if (blankBefore) 1 else 0)
    }

    /** Org headline level or `null` for a non-headline line (`^\\*+ `). */
    private fun headlineLevel(line: String): Int? {
        var stars = 0
        while (stars < line.length && line[stars] == '*') stars++
        if (stars == 0) return null
        if (stars == line.length) return stars
        return if (line[stars] == ' ') stars else null
    }
}
