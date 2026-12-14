package com.example.andromacs.feature.editor

import com.example.andromacs.core.editor.SourceRange
import com.example.andromacs.core.parser.FoldingKey
import com.example.andromacs.core.parser.FoldingState
import com.example.andromacs.core.parser.Headline
import com.example.andromacs.core.parser.OrgDocument

/**
 * One foldable headline of the current parse (T-388, S-066 FR-15).
 *
 * [subtreeEndLine] is the parser's exclusive section end: the whole subtree
 * covers `[key.startLine, subtreeEndLine)` (see `Headline.endLine`, S-004
 * FR-5), so the hidden range of a collapsed node is
 * `[startLine + 1, subtreeEndLine)` — the headline line stays visible.
 */
internal data class EditorFoldAnchor(
    val key: FoldingKey,
    val title: String,
    val subtreeEndLine: Int,
)

/** What one `org-cycle` did (S-066 FR-3, T-388 AC-1). */
internal sealed interface OrgCycleOutcome {

    /**
     * The fold toggled. [point] is where the caret must be after it: the old
     * point when it is still visible, else the end of the headline line —
     * folding never leaves the caret inside a hidden range.
     */
    data class Toggled(val key: FoldingKey, val collapsed: Boolean, val point: Int) : OrgCycleOutcome

    /** No headline at the point: the caller keeps its ordinary binding. */
    data object NoHeadline : OrgCycleOutcome

    /**
     * A headline without children. The app has no body-only hiding
     * (S-040 §3), so the key is consumed but nothing folds.
     */
    data object LeafHeadline : OrgCycleOutcome
}

/**
 * Pure folding logic of the editor-only projection (T-388, circle 1).
 *
 * Everything here is a pure function of its inputs, so the JVM tests pin the
 * anchor, edit-delta and projection semantics without Android. The
 * [EditorFoldingController] owns the state; the view model owns the parse.
 */
internal object EditorFolding {

    /** Anchors of every parent headline, in source order. */
    fun anchorsOf(document: OrgDocument): List<EditorFoldAnchor> = buildList {
        fun visit(headline: Headline) {
            if (headline.children.isNotEmpty()) {
                add(
                    EditorFoldAnchor(
                        key = FoldingKey.of(headline),
                        title = headline.title,
                        subtreeEndLine = headline.endLine,
                    ),
                )
            }
            headline.children.forEach(::visit)
        }
        document.roots.forEach(::visit)
    }

    /** Start lines of every headline (parents and leaves), for Tab routing. */
    fun headlineLines(document: OrgDocument): Set<Int> = buildSet {
        fun visit(headline: Headline) {
            add(headline.startLine)
            headline.children.forEach(::visit)
        }
        document.roots.forEach(::visit)
    }

    /**
     * Keeps only the collapsed keys a fresh parse can still justify
     * (S-066 FR-15): the anchor must exist with the same `startLine + level`,
     * and when [titles] knows the title the node had when it was collapsed,
     * the current title must match — an edit that rewrote the headline
     * unfolds it instead of silently re-anchoring the fold.
     */
    fun reconcile(
        collapsed: Set<FoldingKey>,
        titles: Map<FoldingKey, String>,
        anchors: List<EditorFoldAnchor>,
    ): FoldingState {
        if (collapsed.isEmpty()) return FoldingState()
        val byKey = anchors.associateBy { it.key }
        val kept = collapsed.filter { key ->
            val anchor = byKey[key] ?: return@filter false
            val titleAtCollapse = titles[key] ?: return@filter true
            titleAtCollapse == anchor.title
        }
        return FoldingState(collapsed = kept.toSet())
    }

    /**
     * Shifts collapsed keys with ONE content edit, before the next parse
     * (AC-4: anchors follow edit deltas, typing never waits for the parser).
     *
     * A key below the edit range moves by the line delta; a key whose own
     * headline line the edit touched is dropped — ambiguous → revealed
     * (FR-15). `editedEndLineExclusive == 0` means the caller does not know
     * the exact span: nothing is shifted then, the debounced parse reconciles.
     */
    fun applyLineEdit(
        collapsed: Set<FoldingKey>,
        titles: Map<FoldingKey, String>,
        oldLineCount: Int,
        newLineCount: Int,
        editedLine: Int,
        editedEndLineExclusive: Int,
    ): Pair<Set<FoldingKey>, Map<FoldingKey, String>> {
        if (collapsed.isEmpty() || editedEndLineExclusive <= 0) return collapsed to titles
        val delta = newLineCount - oldLineCount
        val touched = editedLine until editedEndLineExclusive
        val nextCollapsed = mutableSetOf<FoldingKey>()
        val nextTitles = mutableMapOf<FoldingKey, String>()
        for (key in collapsed) {
            when {
                key.startLine in touched -> Unit // the headline itself changed → reveal

                delta != 0 && key.startLine >= editedEndLineExclusive -> {
                    val shiftedLine = key.startLine + delta
                    if (shiftedLine < 0) continue
                    val shifted = FoldingKey(startLine = shiftedLine, level = key.level)
                    nextCollapsed += shifted
                    titles[key]?.let { title -> nextTitles[shifted] = title }
                }

                else -> {
                    nextCollapsed += key
                    titles[key]?.let { title -> nextTitles[key] = title }
                }
            }
        }
        return nextCollapsed.toSet() to nextTitles
    }

    /**
     * Hidden source ranges of the collapsed subtrees, sorted and merged.
     * [lineStartOffset] maps a line to its first source offset and must answer
     * `lineCount` with the document length (the start of the phantom tail).
     */
    fun hiddenRanges(
        anchors: List<EditorFoldAnchor>,
        collapsed: Set<FoldingKey>,
        lineCount: Int,
        lineStartOffset: (Int) -> Int,
    ): List<SourceRange> {
        if (collapsed.isEmpty()) return emptyList()
        val byKey = anchors.associateBy { it.key }
        val raw = mutableListOf<SourceRange>()
        for (key in collapsed) {
            val anchor = byKey[key] ?: continue
            val startLine = key.startLine + 1
            val endLine = anchor.subtreeEndLine.coerceAtMost(lineCount)
            if (endLine <= startLine) continue
            raw += SourceRange(lineStartOffset(startLine), lineStartOffset(endLine))
        }
        return merge(raw)
    }

    /** `base` minus `hidden`: the visible runs of one projection. */
    fun visibleRuns(base: SourceRange, hidden: List<SourceRange>): List<SourceRange> {
        if (hidden.isEmpty()) return listOf(base)
        val out = mutableListOf<SourceRange>()
        var start = base.start
        for (range in hidden.sortedBy { it.start }) {
            if (range.endExclusive <= start) continue
            if (range.start >= base.endExclusive) break
            val gapEnd = minOf(range.start, base.endExclusive)
            if (gapEnd > start) out += SourceRange(start, gapEnd)
            start = maxOf(start, range.endExclusive)
            if (start >= base.endExclusive) break
        }
        if (start < base.endExclusive) out += SourceRange(start, base.endExclusive)
        // A projection always needs at least one run; a base fully covered by
        // hidden ranges cannot happen with headline-first hiding, but the
        // fail-open answer is the base itself, never an empty projection.
        return if (out.isEmpty()) listOf(base) else out
    }

    /**
     * Field-local offset of [absolute] inside the visible [ranges], or `null`
     * when it is hidden. The runs are joined without their hidden bytes, so
     * the answer is the offset minus every hidden byte before it. The end of
     * the last run (== the field length) is a valid boundary answer.
     */
    fun fieldLocalOffset(absolute: Int, ranges: List<SourceRange>): Int? {
        var visible = 0
        ranges.forEachIndexed { index, range ->
            if (absolute >= range.start && absolute < range.endExclusive) {
                return visible + (absolute - range.start)
            }
            if (index == ranges.lastIndex && absolute == range.endExclusive) {
                return visible + range.length
            }
            visible += range.length
        }
        return null
    }

    private fun merge(ranges: List<SourceRange>): List<SourceRange> {
        if (ranges.isEmpty()) return emptyList()
        val sorted = ranges.sortedBy { it.start }
        val out = mutableListOf<SourceRange>()
        for (range in sorted) {
            val last = out.lastOrNull()
            if (last != null && range.start <= last.endExclusive) {
                if (range.endExclusive > last.endExclusive) {
                    out[out.size - 1] = SourceRange(last.start, range.endExclusive)
                }
            } else {
                out += range
            }
        }
        return out
    }
}

/**
 * Stateful folding owner of one open buffer (main thread only, T-388).
 * The view model feeds it parses and edit deltas; it never parses, never
 * touches the buffer and never runs coroutines — that stays testable.
 */
internal class EditorFoldingController {

    var state: FoldingState = FoldingState()
        private set

    /** Title each collapsed node had when it was folded (FR-15 guard). */
    var titles: Map<FoldingKey, String> = emptyMap()
        private set

    var anchors: List<EditorFoldAnchor> = emptyList()
        private set

    /** Start lines of every headline of the last parse, parents and leaves. */
    var headlineLines: Set<Int> = emptySet()
        private set

    val collapsed: Set<FoldingKey> get() = state.collapsed

    fun reset() {
        state = FoldingState()
        titles = emptyMap()
        anchors = emptyList()
        headlineLines = emptySet()
    }

    /** Reconciles the state with a fresh parse of the current buffer. */
    fun onParsed(document: OrgDocument) {
        anchors = EditorFolding.anchorsOf(document)
        headlineLines = EditorFolding.headlineLines(document)
        state = EditorFolding.reconcile(state.collapsed, titles, anchors)
        titles = titles.filterKeys { it in state.collapsed }
    }

    /** Edit-delta shift (AC-4); the debounced parse validates the result. */
    fun onLineEdit(
        oldLineCount: Int,
        newLineCount: Int,
        editedLine: Int,
        editedEndLineExclusive: Int,
    ) {
        val (collapsed, titles) = EditorFolding.applyLineEdit(
            collapsed = state.collapsed,
            titles = this.titles,
            oldLineCount = oldLineCount,
            newLineCount = newLineCount,
            editedLine = editedLine,
            editedEndLineExclusive = editedEndLineExclusive,
        )
        state = FoldingState(collapsed = collapsed)
        this.titles = titles
    }

    /**
     * The state of a clean load (FR-8): `#+STARTUP` first, then the persisted
     * state — an entry, even an empty one, means the user touched folding and
     * beats the directive (S-046 FR-4).
     */
    fun applyLoaded(
        document: OrgDocument,
        startup: FoldingState,
        persisted: FoldingState?,
    ): FoldingState {
        anchors = EditorFolding.anchorsOf(document)
        headlineLines = EditorFolding.headlineLines(document)
        state = EditorFolding.reconcile((persisted ?: startup).collapsed, emptyMap(), anchors)
        titles = emptyMap()
        return state
    }

    fun showAll(): Boolean {
        if (state.collapsed.isEmpty()) return false
        state = FoldingState()
        titles = emptyMap()
        return true
    }

    /** Collapse every parent of the current parse. */
    fun hideAll(): Boolean {
        if (anchors.isEmpty()) return false
        val target = anchors.map { it.key }.toSet()
        if (target == state.collapsed) return false
        state = FoldingState(collapsed = target)
        titles = emptyMap()
        return true
    }

    /** `true` when the current point line is a headline (Tab routing). */
    fun isHeadlineLine(line: Int): Boolean = line in headlineLines

    /**
     * `org-cycle` on the headline at [line]. [point] is the absolute caret;
     * [lineStartOffset] maps a line to its first source offset. Folding a
     * node records its title; expanding forgets it.
     */
    fun cycle(
        line: Int,
        point: Int,
        lineStartOffset: (Int) -> Int,
    ): OrgCycleOutcome {
        if (line !in headlineLines) return OrgCycleOutcome.NoHeadline
        val anchor = anchors.firstOrNull { it.key.startLine == line }
            ?: return OrgCycleOutcome.LeafHeadline
        val key = anchor.key
        val collapsing = key !in state.collapsed
        state = state.toggle(key)
        if (collapsing) {
            titles = titles + (key to anchor.title)
            val bodyStart = lineStartOffset(key.startLine + 1)
            val nextPoint = if (point >= bodyStart) bodyStart - 1 else point
            return OrgCycleOutcome.Toggled(key, collapsed = true, point = nextPoint)
        }
        titles = titles - key
        return OrgCycleOutcome.Toggled(key, collapsed = false, point = point)
    }
}
