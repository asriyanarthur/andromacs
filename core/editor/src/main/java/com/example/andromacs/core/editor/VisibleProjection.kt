package com.example.andromacs.core.editor

/**
 * Side of a visibility joint an offset is attached to (ADR-0027 §1, T-386).
 *
 * A joint is where visible text touches hidden text. Two offsets coincide
 * there: the end of one visible run and the start of the next share one
 * *visible* offset, and the end of a hidden gap shares one *source* offset
 * with the next run's start. [START] attaches the offset to what follows
 * (the next run / the text after the gap), [END] to what precedes it.
 *
 * Everywhere else the affinity is irrelevant: the offset lies inside a run.
 */
enum class ProjectionAffinity { START, END }

/**
 * Half-open range of absolute LF offsets `[start, endExclusive)` in the source
 * text (`EditorBuffer.editableText` coordinates: no BOM, `\n` separators).
 */
data class SourceRange(val start: Int, val endExclusive: Int) {
    val length: Int get() = endExclusive - start
    val isEmpty: Boolean get() = endExclusive == start

    companion object {
        fun point(offset: Int): SourceRange = SourceRange(offset, offset)
    }
}

/**
 * Selection in one coordinate space, with the same convention as the text
 * field: [start] is the anchor (the Emacs mark side), [end] the caret (the
 * Emacs point). A reversed selection has `start > end`; both endpoints are
 * kept, so the direction survives a projection round trip.
 */
data class ProjectionSelection(val start: Int, val end: Int) {
    val collapsed: Boolean get() = start == end
    val reversed: Boolean get() = start > end
    val min: Int get() = minOf(start, end)
    val max: Int get() = maxOf(start, end)

    /** Both endpoints clamped into `[0, maxExclusive]`. */
    fun coerced(maxExclusive: Int): ProjectionSelection =
        ProjectionSelection(start.coerceIn(0, maxExclusive), end.coerceIn(0, maxExclusive))

    /** `true` when both endpoints lie inside `[0, textLength]`. */
    fun fits(textLength: Int): Boolean =
        start in 0..textLength && end in 0..textLength

    companion object {
        fun point(offset: Int): ProjectionSelection = ProjectionSelection(offset, offset)
    }
}

/**
 * One visible stretch of the source: `[sourceStart, sourceEnd)` is displayed
 * starting at [visibleStart] in the field text. Runs never overlap, never
 * touch each other in the source (hidden bytes separate them) and are
 * contiguous in the visible text.
 *
 * A run is empty only when it is the single run of a projection that shows
 * nothing (an empty or fully hidden source): it is the one caret position the
 * field still has, and typing there inserts at exactly that source offset.
 */
data class ProjectionRun(
    val sourceStart: Int,
    val sourceEnd: Int,
    val visibleStart: Int,
) {
    val sourceLength: Int get() = sourceEnd - sourceStart
    val isEmpty: Boolean get() = sourceEnd == sourceStart
    val visibleEnd: Int get() = visibleStart + sourceLength

    fun containsVisible(start: Int, end: Int): Boolean =
        start >= visibleStart && end <= visibleEnd

    fun containsSource(start: Int, end: Int): Boolean =
        start >= sourceStart && end <= sourceEnd
}

/** A caret position on the edge of a visible run, in both coordinate spaces. */
data class VisibleBoundary(val source: Int, val visible: Int)

/**
 * Pure mapping between the source text and the text the field shows
 * (ADR-0027 §1, S-066 FR-10, T-386). No Compose, no Android, no I/O.
 *
 * The projection combines everything that hides source bytes — narrowing,
 * folding, a sparse tree and the visible window — into one ordered list of
 * visible [ProjectionRun]s. It is a derived value: the source text stays in
 * [EditorBuffer], which is never copied here; every method that needs text
 * takes the source as a parameter and only reads the visible ranges.
 *
 * The class is immutable and always in canonical form (validated in the
 * constructor): runs are sorted and separated by at least one hidden byte,
 * and there is at least one run — an empty one for an empty or fully hidden
 * document, so the field still has a well-defined caret. The form makes the
 * mapping one-to-one: every visible position belongs to exactly one run per
 * affinity, and every visible source position maps back to itself.
 *
 * A document with nothing hidden is a single run covering the whole source;
 * with a window it degenerates into the mapping of [EditWindowController]
 * (without folding/sparse behaviour is exactly the current editor window,
 * S-066 FR-10).
 *
 * All offsets are UTF-16 code units, as in the text field.
 */
class VisibleProjection(
    val bufferIdentity: String,
    val editCount: Long,
    val projectionVersion: Long,
    val sourceLength: Int,
    val runs: List<ProjectionRun>,
) {
    init {
        require(sourceLength >= 0) { "sourceLength must be >= 0: $sourceLength" }
        require(runs.isNotEmpty()) { "a projection always has at least one run" }
        require(runs.size == 1 || runs.none { it.isEmpty }) {
            "an empty run is only allowed as the single run of a projection that shows nothing"
        }
        var visible = 0
        runs.forEachIndexed { index, run ->
            require(run.sourceStart in 0..sourceLength && run.sourceEnd in run.sourceStart..sourceLength) {
                "run outside the source: $run (length $sourceLength)"
            }
            require(run.visibleStart == visible) {
                "visible runs must start at 0 and be contiguous: $run (expected visibleStart $visible)"
            }
            visible = run.visibleEnd
            if (index > 0) {
                val previous = runs[index - 1]
                require(run.sourceStart > previous.sourceEnd) {
                    "runs must be sorted and separated by hidden bytes: $previous then $run"
                }
            }
        }
    }

    /** Length of the text the field shows. */
    val visibleLength: Int get() = runs.last().visibleEnd

    /** Number of source bytes the field does not show. */
    val hiddenLength: Int get() = sourceLength - visibleLength

    /** Generation this projection belongs to; a candidate must carry it (ADR-0027 §3). */
    val token: ProjectionToken
        get() = ProjectionToken(bufferIdentity, editCount, projectionVersion)

    /** `true` when nothing is hidden: one run covering the whole source. */
    val isFullyVisible: Boolean
        get() = runs.size == 1 && runs[0].sourceStart == 0 && runs[0].sourceLength == sourceLength

    /** `true` when the field is empty (empty or fully hidden source). */
    val isEmpty: Boolean get() = visibleLength == 0

    // ------------------------------------------------------------------
    // Text
    // ------------------------------------------------------------------

    /**
     * Text the field shows: the visible runs joined in order. Hidden bytes and
     * fold decorations (ellipsis) never appear. Reads only the visible ranges
     * of [source] — O(visible), never O(document).
     */
    fun visibleText(source: CharSequence): String {
        require(source.length == sourceLength) {
            "source length ${source.length} does not match projection ($sourceLength)"
        }
        if (isFullyVisible && source is String) return source
        // A lazy source is materialized per visible run: `append(CharSequence, …)`
        // of the JDK would materialize the whole sequence through `toString()`.
        return buildString(visibleLength) {
            for (run in runs) {
                if (source is String) {
                    append(source, run.sourceStart, run.sourceEnd)
                } else {
                    // Only this visible run is materialized; JDK append of the
                    // lazy sequence itself would call toString() on the whole document.
                    append(source.subSequence(run.sourceStart, run.sourceEnd).toString())
                }
            }
        }
    }

    /**
     * Canonical text of an absolute [selection]: the whole source range between
     * its endpoints, byte for byte, including hidden bytes (ADR-0027 §5). This
     * is what copy/kill operate on — never the concatenation of visible runs.
     */
    fun canonicalText(source: CharSequence, selection: ProjectionSelection): String {
        require(selection.fits(sourceLength)) { "selection outside the source: $selection" }
        return source.subSequence(selection.min, selection.max).toString()
    }

    // ------------------------------------------------------------------
    // Visible -> source
    // ------------------------------------------------------------------

    /**
     * Source run that owns the visible [offset] under [affinity], or `null`
     * when the offset is outside the visible text.
     *
     * At a joint, [START] selects the run that begins there and [END] the run
     * that ends there; everywhere else there is only one candidate.
     */
    fun runAtVisible(offset: Int, affinity: ProjectionAffinity): ProjectionRun? {
        if (offset !in 0..visibleLength) return null
        val candidate = firstVisibleStartAtLeast(offset)
        val index = if (candidate < runs.size && runs[candidate].visibleStart == offset) candidate else candidate - 1
        if (index < 0) return null
        if (offset == runs[index].visibleStart && index > 0 && affinity == ProjectionAffinity.END) {
            return runs[index - 1]
        }
        return runs[index]
    }

    /**
     * Source offset of the visible [offset], or `null` when it is outside the
     * visible text. Inverse of [sourceToVisible] for offsets that are visible.
     */
    fun visibleToSource(offset: Int, affinity: ProjectionAffinity): Int? =
        runAtVisible(offset, affinity)?.let { it.sourceStart + (offset - it.visibleStart) }

    /**
     * The one run that completely contains the non-empty visible range
     * `[start, end)`, or `null` when the range touches a joint or leaves the
     * visible text. An edit may only delete/replace inside such a run.
     */
    fun containingRun(start: Int, end: Int): ProjectionRun? {
        if (end <= start) return null
        return runs.firstOrNull { it.containsVisible(start, end) }
    }

    /**
     * `true` when [offset] is the boundary between two runs: a non-last run
     * ends here and hidden bytes follow it in the source. Deleting across or
     * at such a position is ambiguous and must be revealed first.
     */
    fun isInternalVisibleJoint(offset: Int): Boolean {
        val index = firstVisibleStartAtLeast(offset)
        return index in 1 until runs.size && runs[index].visibleStart == offset
    }

    /**
     * Absolute selection for a visible one. A region keeps its direction and
     * maps its first endpoint with [ProjectionAffinity.START] and its last
     * with [ProjectionAffinity.END], so it never grows over hidden bytes; a
     * collapsed selection uses [collapsedAffinity].
     *
     * Endpoints that cannot be mapped keep the corresponding endpoint of
     * [fallback].
     */
    fun toAbsoluteSelection(
        visible: ProjectionSelection,
        collapsedAffinity: ProjectionAffinity,
        fallback: ProjectionSelection,
    ): ProjectionSelection {
        if (!visible.collapsed) {
            val min = visibleToSource(visible.min, ProjectionAffinity.START) ?: fallback.min
            val max = visibleToSource(visible.max, ProjectionAffinity.END) ?: fallback.max
            return if (visible.reversed) ProjectionSelection(max, min) else ProjectionSelection(min, max)
        }
        val point = visibleToSource(visible.start, collapsedAffinity) ?: fallback.start
        return ProjectionSelection.point(point)
    }

    /**
     * `true` when the canonical [selection] does not lie inside a single run,
     * i.e. it covers hidden bytes. Non-mutating copy of such a region is
     * allowed; an ordinary edit of it is not.
     */
    fun selectionCrossesHidden(selection: ProjectionSelection): Boolean =
        runs.none { selection.min >= it.sourceStart && selection.max <= it.sourceEnd }

    // ------------------------------------------------------------------
    // Source -> visible
    // ------------------------------------------------------------------

    /**
     * Visible offset of the source [offset], or `null` when it is not visible:
     * outside the source, or strictly inside hidden bytes.
     *
     * The end of a hidden gap is visible with [END] as the end of the
     * preceding run; the start of the following run is the same field position
     * and is shown with either affinity, but it is exactly that start only for
     * [START] ([toAbsoluteSelection] is the precise inverse of a shown caret).
     */
    fun sourceToVisible(offset: Int, affinity: ProjectionAffinity): Int? {
        if (offset !in 0..sourceLength) return null
        val index = lastSourceStartAtMost(offset)
        if (index < 0) return null
        val run = runs[index]
        if (offset == run.sourceStart) return run.visibleStart
        if (offset < run.sourceEnd) return run.visibleStart + (offset - run.sourceStart)
        if (offset == run.sourceEnd && (affinity == ProjectionAffinity.END || index == runs.lastIndex)) {
            return run.visibleEnd
        }
        return null
    }

    /**
     * Visible selection for an absolute one, or `null` when an endpoint is not
     * visible. Direction is kept; a collapsed selection uses [caretAffinity],
     * a region maps its first endpoint with [ProjectionAffinity.START] and its
     * last with [ProjectionAffinity.END]. Inverse of [toAbsoluteSelection].
     */
    fun toVisibleSelection(
        selection: ProjectionSelection,
        caretAffinity: ProjectionAffinity,
    ): ProjectionSelection? {
        if (!selection.fits(sourceLength)) return null
        val start = sourceToVisible(selection.start, anchorAffinityOf(selection, caretAffinity)) ?: return null
        val end = sourceToVisible(selection.end, caretAffinityOf(selection, caretAffinity)) ?: return null
        return ProjectionSelection(start, end)
    }

    /**
     * Affinity of the anchor (`start`) when an absolute [selection] is shown:
     * the first endpoint of a region attaches to what follows, the last one
     * to what precedes — whichever is the anchor — and a collapsed caret uses
     * [caretAffinity].
     */
    fun anchorAffinityOf(selection: ProjectionSelection, caretAffinity: ProjectionAffinity): ProjectionAffinity =
        if (selection.collapsed) caretAffinity else if (selection.reversed) ProjectionAffinity.END else ProjectionAffinity.START

    /** Affinity of the caret (`end`) when an absolute [selection] is shown. */
    fun caretAffinityOf(selection: ProjectionSelection, caretAffinity: ProjectionAffinity): ProjectionAffinity =
        if (selection.collapsed) caretAffinity else if (selection.reversed) ProjectionAffinity.START else ProjectionAffinity.END

    /**
     * Run boundary nearest to the source [point] — where a caret is put when a
     * visibility change hides its position. Ties are resolved towards the
     * earliest boundary in the source.
     */
    fun nearestBoundary(point: Int): VisibleBoundary {
        var bestSource = runs[0].sourceStart
        var bestVisible = runs[0].visibleStart
        var bestDistance = Int.MAX_VALUE
        for (run in runs) {
            var source = run.sourceStart
            var visible = run.visibleStart
            for (side in 0..1) {
                val distance = kotlin.math.abs(source - point)
                if (distance < bestDistance) {
                    bestSource = source
                    bestVisible = visible
                    bestDistance = distance
                }
                if (side == 0 && !run.isEmpty) {
                    source = run.sourceEnd
                    visible = run.visibleEnd
                } else {
                    break
                }
            }
        }
        return VisibleBoundary(bestSource, bestVisible)
    }

    // ------------------------------------------------------------------
    // Hidden bytes
    // ------------------------------------------------------------------

    /**
     * Hidden ranges of the source, in order. An empty run splits nothing: it
     * sits inside one gap.
     */
    fun hiddenRanges(): List<SourceRange> {
        val result = mutableListOf<SourceRange>()
        var previousEnd = 0
        for (run in runs) {
            if (run.isEmpty) continue
            if (run.sourceStart > previousEnd) result += SourceRange(previousEnd, run.sourceStart)
            previousEnd = run.sourceEnd
        }
        if (previousEnd < sourceLength) result += SourceRange(previousEnd, sourceLength)
        return result
    }

    /**
     * `true` when an edit of the canonical range `[start, endExclusive)` would
     * create, change or delete hidden bytes — the shared guard for every
     * write path other than the field (MC fan-out, Org commands, ADR-0027 §4/§5).
     *
     * A non-empty range must lie inside one run. An insertion must be on a
     * visible position: strictly inside hidden bytes is forbidden, a joint is
     * fine (the text goes before or after the hidden gap).
     */
    fun touchesHidden(start: Int, endExclusive: Int): Boolean {
        if (start < 0 || endExclusive < start || endExclusive > sourceLength) return true
        if (start == endExclusive) {
            return sourceToVisible(start, ProjectionAffinity.START) == null &&
                sourceToVisible(start, ProjectionAffinity.END) == null
        }
        return runs.none { it.containsSource(start, endExclusive) }
    }

    // ------------------------------------------------------------------
    // Derived projections
    // ------------------------------------------------------------------

    /** The same visibility at another generation; view-only, never an edit. */
    fun withVersions(editCount: Long = this.editCount, projectionVersion: Long = this.projectionVersion): VisibleProjection =
        if (editCount == this.editCount && projectionVersion == this.projectionVersion) this
        else VisibleProjection(bufferIdentity, editCount, projectionVersion, sourceLength, runs)

    /** Ranges of the source that are currently visible. */
    fun visibleRanges(): List<SourceRange> = runs.map { SourceRange(it.sourceStart, it.sourceEnd) }

    override fun equals(other: Any?): Boolean = other is VisibleProjection &&
        other.bufferIdentity == bufferIdentity &&
        other.editCount == editCount &&
        other.projectionVersion == projectionVersion &&
        other.sourceLength == sourceLength &&
        other.runs == runs

    override fun hashCode(): Int {
        var result = bufferIdentity.hashCode()
        result = 31 * result + editCount.hashCode()
        result = 31 * result + projectionVersion.hashCode()
        result = 31 * result + sourceLength
        result = 31 * result + runs.hashCode()
        return result
    }

    override fun toString(): String =
        "VisibleProjection(identity=$bufferIdentity, editCount=$editCount, version=$projectionVersion, " +
            "sourceLength=$sourceLength, runs=$runs)"

    // ------------------------------------------------------------------
    // Lookup helpers
    // ------------------------------------------------------------------

    /** Index of the first run whose visible start is `>= [visibleOffset]`, or `runs.size`. */
    private fun firstVisibleStartAtLeast(visibleOffset: Int): Int {
        var low = 0
        var high = runs.size
        while (low < high) {
            val mid = (low + high) ushr 1
            if (runs[mid].visibleStart < visibleOffset) low = mid + 1 else high = mid
        }
        return low
    }

    /** Index of the last run whose source start is `<= [sourceOffset]`, or `-1` before the first. */
    private fun lastSourceStartAtMost(sourceOffset: Int): Int {
        var low = 0
        var high = runs.size - 1
        var result = -1
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (runs[mid].sourceStart <= sourceOffset) {
                result = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return result
    }

    companion object {

        /**
         * Builds the projection for [visibleRanges] of a source of [sourceLength]
         * characters, normalizing them into canonical runs:
         *
         * - ranges are clamped to the source; what is left empty is dropped;
         * - overlapping and adjacent ranges are merged (no joint without hidden
         *   bytes between runs);
         * - when nothing is visible the projection is a single empty run — the
         *   one caret position — where the first empty range puts it, else at `0`.
         *
         * An inverted range (`endExclusive < start`) is a programming error.
         */
        fun of(
            bufferIdentity: String,
            editCount: Long,
            projectionVersion: Long,
            sourceLength: Int,
            visibleRanges: List<SourceRange>,
        ): VisibleProjection {
            require(sourceLength >= 0) { "sourceLength must be >= 0: $sourceLength" }
            for (range in visibleRanges) {
                require(range.endExclusive >= range.start) { "inverted visible range: $range" }
            }

            val nonEmpty = ArrayList<SourceRange>()
            for (range in visibleRanges.sortedBy { it.start }) {
                if (range.isEmpty) continue
                val start = maxOf(0, range.start)
                val end = minOf(sourceLength, range.endExclusive)
                if (end <= start) continue
                val last = nonEmpty.lastOrNull()
                if (last != null && start <= last.endExclusive) {
                    nonEmpty[nonEmpty.lastIndex] = SourceRange(last.start, maxOf(last.endExclusive, end))
                } else {
                    nonEmpty += SourceRange(start, end)
                }
            }
            if (nonEmpty.isEmpty()) {
                // Nothing is visible: one caret position, where the first empty
                // range puts it, or at the start of the source.
                val caret = visibleRanges.filter { it.isEmpty && it.start in 0..sourceLength }.minOfOrNull { it.start } ?: 0
                return VisibleProjection(
                    bufferIdentity,
                    editCount,
                    projectionVersion,
                    sourceLength,
                    listOf(ProjectionRun(caret, caret, 0)),
                )
            }
            var visible = 0
            val runs = nonEmpty.map { range ->
                ProjectionRun(range.start, range.endExclusive, visible).also { visible += range.length }
            }
            return VisibleProjection(bufferIdentity, editCount, projectionVersion, sourceLength, runs)
        }

        /** Projection without hidden bytes: the whole source in one run. */
        fun whole(
            bufferIdentity: String,
            editCount: Long,
            projectionVersion: Long,
            sourceLength: Int,
        ): VisibleProjection = of(bufferIdentity, editCount, projectionVersion, sourceLength, listOf(SourceRange(0, sourceLength)))

        /**
         * Union of [ranges]: sorted, overlapping and adjacent ranges merged,
         * empty ones dropped. The visibility that shows everything any of the
         * ranges shows — a targeted reveal adds a range this way.
         */
        fun union(ranges: List<SourceRange>): List<SourceRange> {
            val result = ArrayList<SourceRange>()
            for (range in ranges.sortedBy { it.start }) {
                if (range.isEmpty) continue
                val last = result.lastOrNull()
                if (last != null && range.start <= last.endExclusive) {
                    result[result.lastIndex] = SourceRange(last.start, maxOf(last.endExclusive, range.endExclusive))
                } else {
                    result += range
                }
            }
            return result
        }

        /**
         * Moves [ranges] over a source edit that replaced `[editStart, oldEditEnd)`
         * with text of a different length ([delta] = new length − old length).
         * Boundaries keep their relation to the edit: a range starting at the
         * insertion point stays before the inserted text, one ending there
         * grows with it; a boundary inside a deleted range collapses to its start.
         */
        fun remapRanges(
            ranges: List<SourceRange>,
            editStart: Int,
            oldEditEnd: Int,
            delta: Int,
        ): List<SourceRange> = ranges.map { range ->
            SourceRange(
                remapBoundary(range.start, ProjectionAffinity.START, editStart, oldEditEnd, delta),
                remapBoundary(range.endExclusive, ProjectionAffinity.END, editStart, oldEditEnd, delta),
            )
        }

        /** Boundary rule of [remapRanges] for a single source offset. */
        fun remapBoundary(
            offset: Int,
            affinity: ProjectionAffinity,
            editStart: Int,
            oldEditEnd: Int,
            delta: Int,
        ): Int = when {
            offset < editStart -> offset
            offset > oldEditEnd -> offset + delta
            editStart == oldEditEnd -> if (affinity == ProjectionAffinity.START) offset else offset + delta
            offset == editStart -> editStart
            offset == oldEditEnd -> oldEditEnd + delta
            affinity == ProjectionAffinity.END -> oldEditEnd + delta
            else -> editStart
        }
    }
}
