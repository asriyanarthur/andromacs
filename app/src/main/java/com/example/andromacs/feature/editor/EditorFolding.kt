package com.example.andromacs.feature.editor

import com.example.andromacs.core.editor.SourceRange
import com.example.andromacs.core.parser.FoldingKey
import com.example.andromacs.core.parser.FoldingState
import com.example.andromacs.core.parser.Headline
import com.example.andromacs.core.parser.OrgDocument
import com.example.andromacs.core.parser.OutlineFilter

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
     * A headline with no content after its own line. There is no hidden
     * range, so the key is consumed but visibility does not change.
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

    /** Anchors of every headline with content after its own line, in source order. */
    fun anchorsOf(document: OrgDocument): List<EditorFoldAnchor> = buildList {
        fun visit(headline: Headline) {
            if (headline.endLine > headline.startLine + 1) {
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

    /** The folding state moved with one content edit (see [applyEdit]). */
    data class Shifted(
        val anchors: List<EditorFoldAnchor>,
        val collapsed: Set<FoldingKey>,
        val titles: Map<FoldingKey, String>,
    )

    /**
     * Moves anchors AND collapsed keys with ONE content edit, before the
     * next parse (AC-4: anchors follow edit deltas, typing never waits for
     * the parser). The projection reads the anchors at once, so a fold never
     * flickers or hides the wrong lines between the edit and the parse.
     *
     * [editedLine] is the first NEW-buffer line the edit touched,
     * [editedEndLineExclusive] the line past the last one. A position at or
     * below the edit moves by the line delta. A headline line inside the
     * touched range is revealed — except when the edit stayed inside that
     * one line (no line added or removed): a title typed on a folded
     * headline moves no anchor, so the fold stays and the parse re-checks
     * its level and title (FR-15). A subtree END strictly inside the touched
     * range means the edit crossed that boundary: ambiguous → revealed.
     * `editedEndLineExclusive <= 0` — the caller does not know the span:
     * nothing moves, the debounced parse reconciles.
     */
    fun applyEdit(
        anchors: List<EditorFoldAnchor>,
        collapsed: Set<FoldingKey>,
        titles: Map<FoldingKey, String>,
        oldLineCount: Int,
        newLineCount: Int,
        editedLine: Int,
        editedEndLineExclusive: Int,
        insertedAtLineStart: Boolean = false,
        /** Exclusive end in OLD coordinates; null only for legacy direct calls. */
        oldEditedEndLineExclusive: Int? = null,
    ): Shifted {
        if ((anchors.isEmpty() && collapsed.isEmpty()) || editedEndLineExclusive <= 0) {
            return Shifted(anchors, collapsed, titles)
        }
        val delta = newLineCount - oldLineCount
        val oldEnd = oldEditedEndLineExclusive ?: editedEndLineExclusive
        val touched = editedLine until oldEnd
        val currentTouched = editedLine until editedEndLineExclusive
        val inLine = delta == 0 && (editedEndLineExclusive - editedLine) == 1

        /**
         * A headline start line under the edit; `null` — revealed. An
         * insertion of whole lines before the first byte of that line moves
         * the headline down intact: it shifts like a line below the edit.
         */
        fun startLine(line: Int): Int? = when {
            // A newline inserted INSIDE an existing folded headline splits that
            // headline: reveal it instead of shifting the key onto the new body
            // line. Only a deliberate insertion at line start moves the node.
            delta > 0 && !insertedAtLineStart && line == editedLine -> null
            line >= oldEnd || (insertedAtLineStart && line == editedLine) ->
                (line + delta).takeIf { it in 0 until maxOf(1, newLineCount) }

            line in touched -> if (inLine) line else null
            else -> line
        }

        /** An exclusive subtree end under the edit; `null` — the edit crossed it. */
        fun endLine(line: Int): Int? = when {
            line >= oldEnd || (insertedAtLineStart && line > editedLine) ->
                (line + delta).takeIf { it in 1..newLineCount }

            line <= editedLine -> line
            else -> null
        }

        val nextAnchors = mutableListOf<EditorFoldAnchor>()
        for (anchor in anchors) {
            val start = startLine(anchor.key.startLine) ?: continue
            val end = endLine(anchor.subtreeEndLine) ?: continue
            if (end <= start) continue
            nextAnchors += EditorFoldAnchor(FoldingKey(start, anchor.key.level), anchor.title, end)
        }
        val nextCollapsed = mutableSetOf<FoldingKey>()
        val nextTitles = mutableMapOf<FoldingKey, String>()
        for (key in collapsed) {
            val start = startLine(key.startLine) ?: continue
            val shifted = FoldingKey(start, key.level)
            nextCollapsed += shifted
            // The recorded title is the reference of the parse's check. An
            // in-line edit may have rewritten it: forget it, the parse that
            // keeps the fold records the verified title again.
            val titleKept = !(inLine && key.startLine in currentTouched)
            if (titleKept) titles[key]?.let { title -> nextTitles[shifted] = title }
        }
        return Shifted(nextAnchors, nextCollapsed, nextTitles)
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
    fun visibleRuns(
        base: SourceRange,
        hidden: List<SourceRange>,
        emptyProjection: SourceRange? = null,
    ): List<SourceRange> {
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
        // A projection always needs at least one run. Folding alone cannot hide
        // its base (a headline always stays visible); sparse can. Folding keeps
        // the historical fail-open answer, sparse passes a caret-only range.
        return out.ifEmpty { listOfNotNull(emptyProjection ?: base) }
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

    /**
     * Collapsed keys whose hidden subtree meets the canonical range
     * `[start, endExclusive)` (S-066 FR-12/FR-4). A non-empty range reveals
     * every subtree it overlaps; a collapsed point reveals only what strictly
     * contains it — a joint is a visible position and unfolds nothing.
     */
    fun foldedInto(
        anchors: List<EditorFoldAnchor>,
        collapsed: Set<FoldingKey>,
        lineCount: Int,
        lineStartOffset: (Int) -> Int,
        start: Int,
        endExclusive: Int,
    ): Set<FoldingKey> {
        if (collapsed.isEmpty()) return emptySet()
        return anchors.asSequence()
            .filter { it.key in collapsed }
            .filter { anchor ->
                val hiddenStart = lineStartOffset((anchor.key.startLine + 1).coerceAtMost(lineCount))
                val hiddenEnd = lineStartOffset(anchor.subtreeEndLine.coerceAtMost(lineCount))
                hiddenEnd > hiddenStart && if (start == endExclusive) {
                    hiddenStart < start && start < hiddenEnd
                } else {
                    hiddenStart < endExclusive && start < hiddenEnd
                }
            }
            .map { it.key }
            .toSet()
    }
}

/**
 * Result of one `org-match-sparse-tree` request (T-388, S-066 FR-4).
 *
 * [matchCount] counts headline matches before ancestors were added to the
 * projection. A blank query clears the sparse tree, so a clear result is
 * [matchCount] = 0 and [changed] tells whether visibility actually moved.
 */
internal data class EditorSparseOutcome(
    val query: String?,
    val matchCount: Int,
    val changed: Boolean,
)

/**
 * One-shot UI notice derived from [EditorSparseOutcome] (token makes every
 * repeat of the same query observable).
 */
data class EditorSparseNotice(
    val noMatches: Boolean,
    val token: Long,
)

/**
 * Sparse-tree state of the editor projection (T-388, S-066 FR-4).
 *
 * This is deliberately NOT a second outline model. The parser tree is only
 * consulted to decide which source lines stay visible; every answer is a
 * `SourceRange` of the one EditorBuffer. The pure helpers are testable on the
 * JVM and the VM owns the parse.
 */
internal class EditorSparseController {

    /** Active query, trimmed by [apply]; `null`/blank means "no sparse tree". */
    var query: String? = null
        private set

    /** Native substring queries gain new matches on a dirty parse; engine answers do not. */
    private var refreshMatchesOnParse: Boolean = true

    /** Headline lines retained by the current query (matches + ancestors). */
    private var retainedLines: Set<Int> = emptySet()

    /**
     * Lines explicitly revealed by navigation to a hidden target. They are in
     * addition to [retainedLines], never a wholesale widening of the file.
     */
    private var revealedLines: Set<Int> = emptySet()

    /**
     * The parse the current lines describe. Kept so that a synchronous
     * targeted reveal ([revealLines]) can walk the ancestor chain without a
     * parser call — the view model already holds this very instance.
     */
    private var lastDocument: OrgDocument? = null

    val isActive: Boolean get() = !query.isNullOrBlank()

    fun reset() {
        query = null
        refreshMatchesOnParse = true
        retainedLines = emptySet()
        revealedLines = emptySet()
        lastDocument = null
    }

    /**
     * Applies [rawQuery]. A blank value clears sparse. A non-blank query uses
     * the former Outline semantics: a case-insensitive substring of the
     * headline title; matches and their ancestor chain remain visible, other
     * headlines and body lines are hidden.
     */
    fun apply(document: OrgDocument, rawQuery: String): EditorSparseOutcome {
        val query = rawQuery.trim().takeUnless { it.isEmpty() }
        val matches = query?.let { matchingHeadlineLines(document, it) }.orEmpty()
        return applyMatchedLines(document, rawQuery, matches, refreshMatchesOnParse = true)
    }

    /**
     * Applies the headlines returned by `outline/query` (T-388). The VM has
     * already resolved every item against this exact parse. Unlike the native
     * substring query, an engine MATCH is not reinterpreted on later parses:
     * the tree is fixed by this explicit command, as in Emacs.
     */
    fun applyEngineMatches(
        document: OrgDocument,
        rawQuery: String,
        matchedLines: Set<Int>,
    ): EditorSparseOutcome =
        applyMatchedLines(document, rawQuery, matchedLines, refreshMatchesOnParse = false)

    private fun applyMatchedLines(
        document: OrgDocument,
        rawQuery: String,
        matchedLines: Set<Int>,
        refreshMatchesOnParse: Boolean,
    ): EditorSparseOutcome {
        val nextQuery = rawQuery.trim().takeUnless { it.isEmpty() }
        // "No sparse tree" and "a sparse tree with no visible line" are both
        // an empty line set: the activity itself is part of the change.
        val wasActive = isActive
        val before = visibleLines()
        query = nextQuery
        this.refreshMatchesOnParse = refreshMatchesOnParse
        lastDocument = document
        retainedLines = retainedHeadlineLines(document, matchedLines)
        // A new query replaces the old targeted reveals: they belonged to the
        // old sparse tree and must not leak into the new projection.
        revealedLines = emptySet()
        val after = visibleLines()
        return EditorSparseOutcome(
            query = nextQuery,
            matchCount = if (nextQuery == null) 0 else matchedLines.size,
            changed = wasActive != isActive || before != after,
        )
    }

    /** Re-applies the active query to a fresh parse after an edit. */
    fun onParsed(document: OrgDocument) {
        lastDocument = document
        if (!isActive) {
            retainedLines = emptySet()
            revealedLines = emptySet()
            return
        }
        // Emacs parity: the tree is set once by the command, typing does not
        // re-run it. A headline that stops matching stays visible — a line
        // must never vanish under the caret. Native substring queries retain
        // their historical addition of new matches; an engine MATCH answer is
        // never evaluated as if its operators were title text.
        if (refreshMatchesOnParse) {
            val matches = query?.let { matchingHeadlineLines(document, it) }.orEmpty()
            retainedLines = retainedLines + retainedHeadlineLines(document, matches)
        }
        // Keep the explicitly revealed lines: an edit above them did not make
        // them stale, and dropping the reveal on a dirty parse would widen or
        // hide a target the user just navigated to. A line past the new end
        // is ignored by `hiddenRanges`.
        revealedLines = revealedLines.filter { it in 0 until document.lines }.toSet()
    }

    /**
     * Moves the sparse lines with ONE content edit before the next parse
     * (T-388 AC-4): lines at or below the edit shift by the line delta; a
     * line the edit touched stays visible whatever it now reads — the user
     * is typing on it.
     */
    fun onLineEdit(
        oldLineCount: Int,
        newLineCount: Int,
        editedLine: Int,
        editedEndLineExclusive: Int,
        insertedAtLineStart: Boolean = false,
        oldEditedEndLineExclusive: Int? = null,
        revealTouched: Boolean = true,
    ) {
        if (!isActive || editedEndLineExclusive <= 0) return
        val delta = newLineCount - oldLineCount
        // Shift OLD line identities by the OLD exclusive end. In particular an
        // insertion has an empty old span: an old match below it is not touched
        // merely because it falls inside the widened NEW range.
        val oldEnd = oldEditedEndLineExclusive ?: if (insertedAtLineStart && delta > 0) {
            editedLine
        } else {
            editedEndLineExclusive
        }
        val firstMoved = if (insertedAtLineStart) editedLine else oldEnd
        val removed = editedLine until oldEnd
        fun shift(lines: Set<Int>): Set<Int> = lines.mapNotNullTo(mutableSetOf()) { line ->
            when {
                // A deleted OLD line has no identity in the new document. Never
                // leave its index behind to reveal whichever survivor moves in.
                line in removed -> null
                line >= firstMoved -> line + delta
                else -> line
            }
        }
        retainedLines = shift(retainedLines)
        revealedLines = shift(revealedLines)
        val touched = editedLine until minOf(editedEndLineExclusive.coerceAtLeast(editedLine), newLineCount)
        // Typing keeps the line under the caret visible. A command inserting a
        // hidden drawer above a match does not type on those NEW lines, so it
        // shifts old identities without revealing the inserted range. Cut/move
        // skip this generic edit entirely and remap exact subtree identities.
        if (revealTouched) retainedLines = retainedLines + touched.filter { it >= 0 }
    }

    /** Drops lines removed by a subtree cut and shifts only lines below it. */
    fun onSubtreeCut(startLine: Int, endLineExclusive: Int) {
        if (!isActive || endLineExclusive <= startLine) return
        val removed = endLineExclusive - startLine
        fun remap(lines: Set<Int>): Set<Int> = lines.mapNotNullTo(mutableSetOf()) { line ->
            when {
                line in startLine until endLineExclusive -> null
                line >= endLineExclusive -> line - removed
                else -> line
            }
        }
        retainedLines = remap(retainedLines)
        revealedLines = remap(revealedLines)
    }

    /** Moves every retained/revealed line WITH its subtree in an adjacent sibling swap. */
    fun onSubtreeMove(moved: Headline, sibling: Headline) {
        if (!isActive) return
        val down = moved.startLine < sibling.startLine
        val movedSize = moved.endLine - moved.startLine
        val siblingSize = sibling.endLine - sibling.startLine
        val movedNewStart = if (down) moved.startLine + siblingSize else sibling.startLine
        val siblingNewStart = if (down) moved.startLine else sibling.startLine + movedSize
        fun remap(lines: Set<Int>): Set<Int> = lines.mapTo(mutableSetOf()) { line ->
            when {
                line in moved.startLine until moved.endLine ->
                    movedNewStart + (line - moved.startLine)
                line in sibling.startLine until sibling.endLine ->
                    siblingNewStart + (line - sibling.startLine)
                else -> line
            }
        }
        retainedLines = remap(retainedLines)
        revealedLines = remap(revealedLines)
    }

    /**
     * Targeted reveal of [line] (S-066 FR-4): add that one line and, when it is
     * inside a subtree, the headline lines of its ancestors. No other range is
     * opened, and the source text is not touched.
     */
    fun reveal(document: OrgDocument, line: Int): Boolean {
        if (!isActive || line !in 0 until document.lines) return false
        val ancestors = ancestorsOfLine(document, line).map { it.startLine }
        val additions = if (ancestors.lastOrNull() == line) ancestors else ancestors + line
        if (additions.isEmpty()) return false
        if (additions.all { it in visibleLines() }) return false
        revealedLines = revealedLines + additions
        return true
    }

    /**
     * Targeted reveal of every line of `[fromLine, toLine]` with its
     * ancestors (S-066 FR-12): what an ambiguous edit met becomes visible,
     * nothing else. One pass over the range, no per-line set copies.
     */
    fun revealLines(fromLine: Int, toLine: Int): Boolean {
        val document = lastDocument ?: return false
        if (!isActive || toLine < fromLine) return false
        val known = visibleLines().toMutableSet()
        var changed = false
        for (line in fromLine.coerceAtLeast(0)..minOf(toLine, document.lines - 1)) {
            for (ancestor in ancestorsOfLine(document, line)) {
                if (known.add(ancestor.startLine)) changed = true
            }
            if (known.add(line)) changed = true
        }
        if (changed) revealedLines = known - retainedLines
        return changed
    }

    /**
     * Whether any body line of the subtree is hidden by the sparse projection.
     * `org-cycle` uses the actual visibility, not only the ordinary folding
     * state: a sparse-hidden subtree must EXPAND on the first Tab (Emacs parity).
     */
    fun hasHiddenSubtreeLines(startLine: Int, subtreeEndLine: Int): Boolean {
        if (!isActive) return false
        val visible = visibleLines()
        return (startLine + 1 until subtreeEndLine).any { line -> line !in visible }
    }

    /**
     * Returns a locally expanded subtree to its sparse visibility on repeat
     * fold. The headline itself stays revealed; retained matches/ancestors are
     * independent and remain visible. Other targeted reveals outside the range
     * are untouched.
     */
    fun hideSubtreeLines(startLine: Int, subtreeEndLine: Int): Boolean {
        if (!isActive) return false
        val next = revealedLines.filterNot { line -> line > startLine && line < subtreeEndLine }.toSet()
        if (next == revealedLines) return false
        revealedLines = next
        return true
    }

    /** Visible source lines of the sparse projection, in source order. */
    fun visibleLines(): Set<Int> = retainedLines + revealedLines

    /**
     * Hidden ranges of the sparse projection. This is a complement of the
     * visible lines, not a tree copy: the parser is never handed back to the
     * field and the visible bytes still come from EditorBuffer.
     */
    fun hiddenRanges(
        lineCount: Int,
        lineStartOffset: (Int) -> Int,
    ): List<SourceRange> {
        if (!isActive || lineCount <= 0) return emptyList()
        val visible = visibleLines()
        val out = mutableListOf<SourceRange>()
        var start: Int? = null
        for (line in 0 until lineCount) {
            if (line in visible) {
                start?.let { from ->
                    out += SourceRange(lineStartOffset(from), lineStartOffset(line))
                }
                start = null
            } else if (start == null) {
                start = line
            }
        }
        start?.let { from ->
            out += SourceRange(lineStartOffset(from), lineStartOffset(lineCount))
        }
        return out
    }

    private fun matchingHeadlineLines(document: OrgDocument, query: String): Set<Int> {
        val filter = OutlineFilter(text = query)
        val out = mutableSetOf<Int>()

        fun visit(headline: Headline) {
            if (filter.matches(headline)) out += headline.startLine
            headline.children.forEach(::visit)
        }

        document.roots.forEach(::visit)
        return out
    }

    /** Matches plus every ancestor chain, in one traversal of the parser tree. */
    private fun retainedHeadlineLines(document: OrgDocument, matchedLines: Set<Int>): Set<Int> {
        if (matchedLines.isEmpty()) return emptySet()
        val out = mutableSetOf<Int>()

        fun visit(headline: Headline): Boolean {
            var retained = headline.startLine in matchedLines
            headline.children.forEach { child ->
                if (visit(child)) retained = true
            }
            if (retained) out += headline.startLine
            return retained
        }

        document.roots.forEach { visit(it) }
        return out
    }

    /** Headlines whose subtree contains [line], outermost first. */
    private fun ancestorsOfLine(document: OrgDocument, line: Int): List<Headline> {
        fun visit(headline: Headline): List<Headline>? {
            val inSubtree = line >= headline.startLine && line < headline.endLine
            if (!inSubtree) return null
            val path = headline.children
                .filter { child -> line >= child.startLine && line < child.endLine }
                .firstNotNullOfOrNull { child -> visit(child) }
            return if (path == null) listOf(headline) else listOf(headline) + path
        }
        return document.roots.firstNotNullOfOrNull { visit(it) } ?: emptyList()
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

    /** Title each collapsed node had at its last verified parse (FR-15 guard). */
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

    /**
     * The title every collapsed node has in the current anchors — the
     * reference the next parse compares it with. Called when the anchors
     * are known to describe the collapsed nodes: after a parse, a load or
     * a hide-all.
     */
    private fun recordTitles() {
        val byKey = anchors.associateBy { it.key }
        titles = state.collapsed.mapNotNull { key -> byKey[key]?.let { key to it.title } }.toMap()
    }

    /** Reconciles the state with a fresh parse of the current buffer. */
    fun onParsed(document: OrgDocument) {
        anchors = EditorFolding.anchorsOf(document)
        headlineLines = EditorFolding.headlineLines(document)
        state = EditorFolding.reconcile(state.collapsed, titles, anchors)
        recordTitles()
    }

    /** Edit-delta shift (AC-4): anchors and keys move at once; the debounced parse validates the result. */
    fun onLineEdit(
        oldLineCount: Int,
        newLineCount: Int,
        editedLine: Int,
        editedEndLineExclusive: Int,
        insertedAtLineStart: Boolean = false,
        oldEditedEndLineExclusive: Int? = null,
    ) {
        val shifted = EditorFolding.applyEdit(
            anchors = anchors,
            collapsed = state.collapsed,
            titles = titles,
            oldLineCount = oldLineCount,
            newLineCount = newLineCount,
            editedLine = editedLine,
            editedEndLineExclusive = editedEndLineExclusive,
            insertedAtLineStart = insertedAtLineStart,
            oldEditedEndLineExclusive = oldEditedEndLineExclusive,
        )
        anchors = shifted.anchors
        state = FoldingState(collapsed = shifted.collapsed)
        titles = shifted.titles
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
        val requested = persisted ?: startup
        // A legacy/partial persisted record without its title is ambiguous:
        // fail OPEN instead of folding a different headline at the same key.
        val verified = if (persisted == null) {
            requested.collapsed
        } else {
            requested.collapsed.filterTo(mutableSetOf()) { it in requested.titles }
        }
        state = EditorFolding.reconcile(verified, requested.titles, anchors)
        recordTitles()
        return state
    }

    fun showAll(): Boolean {
        if (state.collapsed.isEmpty()) return false
        state = FoldingState()
        titles = emptyMap()
        return true
    }

    /** Collapse every foldable headline of the current parse. */
    fun hideAll(): Boolean {
        if (anchors.isEmpty()) return false
        val target = anchors.map { it.key }.toSet()
        if (target == state.collapsed) return false
        state = FoldingState(collapsed = target)
        recordTitles()
        return true
    }

    /**
     * Targeted reveal (S-066 FR-12/FR-4): unfolds exactly [keys] and
     * nothing else. A key that is not collapsed changes nothing.
     */
    fun reveal(keys: Collection<FoldingKey>): Boolean {
        if (keys.isEmpty()) return false
        val kept = state.collapsed - keys.toSet()
        if (kept.size == state.collapsed.size) return false
        state = FoldingState(collapsed = kept)
        titles = titles.filterKeys { it in kept }
        return true
    }

    /** Unfolds every collapsed subtree meeting the canonical range. */
    fun reveal(
        start: Int,
        endExclusive: Int,
        lineCount: Int,
        lineStartOffset: (Int) -> Int,
    ): Boolean = reveal(
        EditorFolding.foldedInto(anchors, state.collapsed, lineCount, lineStartOffset, start, endExclusive),
    )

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
