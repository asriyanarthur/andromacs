package com.example.andromacs.core.editor

/**
 * Generation of a buffer projection a command was issued against
 * (ADR-0027 §3). A candidate is only compiled when its token is the current
 * one, so a late result can never write into a newer source.
 */
data class ProjectionToken(
    val bufferIdentity: String,
    val editCount: Long,
    val projectionVersion: Long,
)

/** Value of the text field: the visible text and its selection. */
data class ProjectedValue(
    val text: String,
    val selection: ProjectionSelection,
)

/** A proposed change of the field value together with the token its issuer held. */
data class ProjectionCandidate(
    val issued: ProjectionToken,
    val base: ProjectedValue,
    val candidate: ProjectedValue,
)

enum class ProjectionDecision {
    /** The command was applied (or queued to be applied) without touching hidden bytes. */
    ACCEPT,

    /** The command does not belong to the current generation; the source is untouched. */
    REJECT_STALE,

    /**
     * The command would have been ambiguous at hidden bytes: what the
     * [ProjectionRevealPolicy] names is revealed, the source is untouched.
     */
    REVEAL_REJECT,
}

/** Why an edit has to be revealed before the user can retry it. */
enum class ProjectionRevealReason {
    /** The previous visibility change moved the caret; editing there would redirect the input. */
    CARET_CLAMPED,

    /** The active selection covers hidden bytes. */
    SELECTION_CROSSES_HIDDEN,

    /** The changed range leaves its run. */
    DIFF_CROSSES_RUNS,

    /** A collapsed caret sits on a joint; Backspace/Delete cannot choose a side. */
    CARET_AT_JOINT,

    /** A replaced selection starts or ends on a joint. */
    DIFF_TOUCHES_JOINT,

    /**
     * An insertion sits on a joint that the active selection does not touch:
     * with a selection the side is the side of the selection, and there is none.
     */
    INSERTION_AWAY_FROM_SELECTION,
}

/**
 * One compiled edit, fully resolved and checked: [edit] replaces a range of
 * the source inside a single run and [projection] is the visibility that
 * follows. Constructing the plan validates the chain (identity, generation,
 * lengths, hidden bytes), so an inconsistent plan cannot exist — and what
 * cannot exist cannot be published (T-386 AC-5).
 */
class ProjectedEditPlan internal constructor(
    /** Projection the edit was compiled against. */
    val base: VisibleProjection,
    /** Index of the run containing the edit, in [base]. */
    val editedRunIndex: Int,
    /** The source edit, in absolute LF offsets, for [EditorBuffer.replaceRanges]. */
    val edit: EditorBuffer.RangeEdit,
    /** Projection of the source after the edit. */
    val projection: VisibleProjection,
) {
    init {
        val run = base.runs.getOrNull(editedRunIndex)
            ?: throw IllegalArgumentException("editedRunIndex $editedRunIndex is outside ${base.runs.size} runs")
        require(edit.start in run.sourceStart..run.sourceEnd && edit.end in edit.start..run.sourceEnd) {
            "edit $edit leaves its run $run"
        }
        require(projection.bufferIdentity == base.bufferIdentity) {
            "projection belongs to ${projection.bufferIdentity}, edit to ${base.bufferIdentity}"
        }
        check(projection.editCount == base.editCount + 1 && projection.projectionVersion == base.projectionVersion + 1) {
            "projection must be the next generation: $projection after $base"
        }
        // One extra character is allowed: the final newline `replaceRanges`
        // keeps when text is inserted at the end of a document that has one.
        val expectedLength = base.sourceLength + edit.replacement.length - (edit.end - edit.start)
        check(projection.sourceLength == expectedLength || projection.sourceLength == expectedLength + 1) {
            "source length ${projection.sourceLength} does not follow $edit over $base"
        }
        check(projection.hiddenLength == base.hiddenLength) {
            "an edit inside a run must not change hidden bytes: $projection after $base"
        }
    }
}

/**
 * How the text an edit inserted was normalized for the source: line breaks
 * as the buffer stores them. It maps offsets of the field from the text the
 * IME produced to the published one — for the selection of the candidate
 * and for any other one the field shows before it is rewritten.
 */
class TextNormalization internal constructor(
    /** Offset where the inserted text begins, in both texts. */
    val oldStart: Int,
    /** The inserted text as the IME produced it. */
    val rawReplacement: String,
    /** The same text as the source receives it (without the final newline a
     * virtual-EOF insertion keeps: it is appended after everything). */
    val replacement: String,
) {
    /** Offset [offset] of the raw text in the published text. */
    fun toPublished(offset: Int): Int = when {
        offset <= oldStart -> offset
        offset >= oldStart + rawReplacement.length -> offset - (rawReplacement.length - replacement.length)
        else -> oldStart + LfSourceEdit.normalizeLineBreaks(rawReplacement.substring(0, offset - oldStart)).length
    }

    /** Selection [selection] of the raw text in the published text. */
    fun toPublished(selection: ProjectionSelection): ProjectionSelection =
        ProjectionSelection(toPublished(selection.start), toPublished(selection.end))
}

/** Result of compiling one proposed field value. */
sealed interface ProjectionCompileResult {
    /** The text did not change; only the selection moved (absolute [selection]). */
    data class SelectionOnly(val selection: ProjectionSelection) : ProjectionCompileResult

    /**
     * One source edit inside a single run.
     *
     * @property plan the resolved edit and the projection that follows
     * @property value what the field must show afterwards
     * @property selection canonical selection after the edit
     * @property sourceReplacement text the source receives — the replacement
     *   as [EditorBuffer.replaceRanges] stores it (line breaks normalized,
     *   final newline of a virtual-EOF insertion included)
     * @property rewriteField `true` when [value] differs from the candidate
     *   the IME produced, so the field has to be rewritten to stay equal to
     *   the projection
     * @property normalization how the inserted text was normalized, when a
     *   line break of it was — also one that keeps the length, `\r` alone
     *   (the field still shows the text as the IME produced it until it is
     *   rewritten); `null` when none was — the texts then differ by an
     *   appended tail at most, which moves no offset
     */
    data class Edited(
        val plan: ProjectedEditPlan,
        val value: ProjectedValue,
        val selection: ProjectionSelection,
        val sourceReplacement: String,
        val rewriteField: Boolean,
        val normalization: TextNormalization? = null,
    ) : ProjectionCompileResult

    /** The edit is ambiguous at hidden bytes and must not be applied. */
    data class Reveal(val reason: ProjectionRevealReason) : ProjectionCompileResult
}

/**
 * Compiles a change of the field value into at most one [EditorBuffer.RangeEdit]
 * of the source (ADR-0027 §5, T-386 AC-2). Pure and stateless.
 *
 * The rules, all checked before anything is returned that could mutate:
 *
 * - an insertion inside a run is one edit; on a joint a collapsed insertion
 *   uses the explicit caret affinity to choose its side, and with a selection
 *   the side is the one the selection lies on;
 * - a non-empty change must lie inside the one run that contains it; both
 *   source offsets are computed from that run and keep the visible length;
 * - a change that leaves its run, starts or ends on a joint, comes from a
 *   caret on a joint (Backspace/Delete), from a selection covering hidden
 *   bytes, from a caret that a visibility change has moved, or is an insertion
 *   on a joint away from the selection, is a [ProjectionCompileResult.Reveal];
 * - hidden bytes are never part of the edit; the projection that follows is
 *   verified against the source the edit will produce before it is returned.
 *
 * Offsets are UTF-16 code units. The class is not thread-safe; it has no state.
 */
class VisibleProjectionEditCompiler {

    /**
     * Compiles the change from [baseValue] to [candidate], both values of the
     * field showing [base].
     *
     * @param source the source text [base] is derived from (`EditorBuffer.editableText`)
     * @param caretAffinity side of a joint a collapsed caret is attached to
     * @param caretClamped `true` when a visibility change has moved the caret
     * @param fallback selection used for endpoints that cannot be mapped
     */
    fun compile(
        base: VisibleProjection,
        baseValue: ProjectedValue,
        candidate: ProjectedValue,
        source: CharSequence,
        caretAffinity: ProjectionAffinity,
        caretClamped: Boolean,
        fallback: ProjectionSelection,
    ): ProjectionCompileResult {
        require(source.length == base.sourceLength) {
            "source length ${source.length} does not match projection ($base.sourceLength)"
        }
        check(candidate.selection.fits(candidate.text.length)) { "candidate selection outside its text: $candidate" }
        val oldText = baseValue.text
        val newText = candidate.text
        if (oldText == newText) {
            return ProjectionCompileResult.SelectionOnly(
                base.toAbsoluteSelection(candidate.selection, caretAffinity, fallback),
            )
        }

        val previousSelection = baseValue.selection
        if (caretClamped && previousSelection.collapsed) {
            // Do not redirect the next command to an unrelated fold edge.
            return ProjectionCompileResult.Reveal(ProjectionRevealReason.CARET_CLAMPED)
        }
        // The one run the active selection lies in: `null` when it is collapsed
        // or covers hidden bytes.
        val selectionRun = if (previousSelection.collapsed) null else base.containingRun(previousSelection.min, previousSelection.max)
        if (!previousSelection.collapsed && selectionRun == null) {
            return ProjectionCompileResult.Reveal(ProjectionRevealReason.SELECTION_CROSSES_HIDDEN)
        }

        val prefix = oldText.commonPrefixWith(newText).length
        val maxSuffix = minOf(oldText.length, newText.length) - prefix
        val suffix = oldText.commonSuffixWith(newText).length.coerceAtMost(maxSuffix)
        val oldStart = prefix
        val oldEnd = oldText.length - suffix
        val rawReplacement = newText.substring(prefix, newText.length - suffix)
        val replacement = LfSourceEdit.normalizeLineBreaks(rawReplacement)

        val editedRunIndex: Int
        val sourceStart: Int
        val sourceEnd: Int
        if (oldStart == oldEnd) {
            // Where an insertion goes is a question only on a joint; everywhere
            // else a single run contains the position. On a joint a collapsed
            // caret uses its explicit affinity. With a selection the side is the
            // run the selection lies in — the affinity is for collapsed
            // insertions only (ADR-0027 §5) — and a joint the selection does
            // not touch has no side at all.
            val run = when {
                previousSelection.collapsed -> base.runAtVisible(oldStart, caretAffinity)
                !base.isInternalVisibleJoint(oldStart) -> base.runAtVisible(oldStart, ProjectionAffinity.START)
                oldStart == selectionRun!!.visibleStart || oldStart == selectionRun.visibleEnd -> selectionRun
                else -> return ProjectionCompileResult.Reveal(ProjectionRevealReason.INSERTION_AWAY_FROM_SELECTION)
            }
            checkNotNull(run) { "no run owns the visible position $oldStart of $base" }
            editedRunIndex = base.runs.indexOf(run)
            sourceStart = run.sourceStart + (oldStart - run.visibleStart)
            sourceEnd = sourceStart
        } else {
            // Insertion-only affinity must never redirect Backspace at the next
            // run's start into hidden source: a deletion belongs to its run.
            val run = base.containingRun(oldStart, oldEnd)
                ?: return ProjectionCompileResult.Reveal(ProjectionRevealReason.DIFF_CROSSES_RUNS)
            if (previousSelection.collapsed && base.isInternalVisibleJoint(previousSelection.start)) {
                return ProjectionCompileResult.Reveal(ProjectionRevealReason.CARET_AT_JOINT)
            }
            if (!previousSelection.collapsed &&
                (base.isInternalVisibleJoint(oldStart) || base.isInternalVisibleJoint(oldEnd))
            ) {
                return ProjectionCompileResult.Reveal(ProjectionRevealReason.DIFF_TOUCHES_JOINT)
            }
            editedRunIndex = base.runs.indexOf(run)
            sourceStart = run.sourceStart + (oldStart - run.visibleStart)
            sourceEnd = run.sourceStart + (oldEnd - run.visibleStart)
            check(sourceEnd - sourceStart == oldEnd - oldStart) { "a range of one run keeps its length" }
        }

        // The field and the source must agree where the edit happens.
        for (offset in 0 until oldEnd - oldStart) {
            check(source[sourceStart + offset] == oldText[oldStart + offset]) {
                "visible text and source disagree at source offset ${sourceStart + offset}"
            }
        }

        val sourceReplacement = if (LfSourceEdit.keepsFinalNewline(source, sourceStart, sourceEnd, replacement)) {
            "$replacement\n"
        } else {
            replacement
        }
        val delta = sourceReplacement.length - (sourceEnd - sourceStart)
        val nextRanges = base.runs.mapIndexed { index, run ->
            when {
                index == editedRunIndex -> SourceRange(run.sourceStart, run.sourceEnd + delta)
                index > editedRunIndex -> SourceRange(run.sourceStart + delta, run.sourceEnd + delta)
                else -> SourceRange(run.sourceStart, run.sourceEnd)
            }
        }
        val plan = ProjectedEditPlan(
            base = base,
            editedRunIndex = editedRunIndex,
            edit = EditorBuffer.RangeEdit(sourceStart, sourceEnd, replacement),
            projection = VisibleProjection.of(
                base.bufferIdentity,
                base.editCount + 1,
                base.projectionVersion + 1,
                base.sourceLength + delta,
                nextRanges,
            ),
        )

        // Candidate consistency against the source the edit will produce: the
        // projection that follows must show exactly the candidate's text.
        val expectedField = oldText.substring(0, oldStart) + sourceReplacement + oldText.substring(oldEnd)
        check(plan.projection.visibleText(EditedSource(source, sourceStart, sourceEnd, sourceReplacement)) == expectedField) {
            "projection after ${plan.edit} does not show the candidate text"
        }
        // Any normalized line break moves offsets or not: a lone `\r` keeps
        // the length, and the field is rewritten all the same.
        val normalization = if (rawReplacement == replacement) null else TextNormalization(oldStart, rawReplacement, replacement)
        val value = ProjectedValue(expectedField, normalization?.toPublished(candidate.selection) ?: candidate.selection)
        return ProjectionCompileResult.Edited(
            plan = plan,
            value = value,
            selection = plan.projection.toAbsoluteSelection(value.selection, caretAffinity, fallback),
            sourceReplacement = sourceReplacement,
            rewriteField = expectedField != newText,
            normalization = normalization,
        )
    }
}

/**
 * Model of the LF text [EditorBuffer.replaceRanges] produces for one edit —
 * the only write path compiled edits go through. Kept next to its proof:
 * the tests compare it with the real buffer over exhaustive and random edits.
 */
internal object LfSourceEdit {

    /** Line breaks of a replacement as the buffer stores them (`\r\n` and `\r` become `\n`). */
    fun normalizeLineBreaks(text: String): String =
        if (text.indexOf('\r') < 0) text else text.replace("\r\n", "\n").replace('\r', '\n')

    /**
     * `true` for an insertion at the end of a document that ends with a line
     * break: the text opens a new last line and the final line break stays
     * after it (`"a\n"` + `X` → `"a\nX\n"`), as in Emacs.
     */
    fun keepsFinalNewline(source: CharSequence, start: Int, end: Int, replacement: String): Boolean =
        start == end && start == source.length && source.length > 0 &&
            source[source.length - 1] == '\n' &&
            replacement.isNotEmpty() && !replacement.endsWith('\n')
}

/**
 * Read-only view of [base] with `[start, oldEnd)` replaced by [replacement].
 * Nothing is copied; views chain for several edits of one frame. Only the
 * ranges a caller reads are ever resolved, so verifying an edit of a huge
 * source costs O(visible), not O(document).
 */
internal class EditedSource(
    private val base: CharSequence,
    private val start: Int,
    private val oldEnd: Int,
    private val replacement: String,
) : CharSequence {
    override val length: Int get() = base.length - (oldEnd - start) + replacement.length

    override fun get(index: Int): Char {
        if (index < start) return base[index]
        val insertedEnd = start + replacement.length
        if (index < insertedEnd) return replacement[index - start]
        return base[index - replacement.length + (oldEnd - start)]
    }

    /**
     * The range as at most three pieces, each read from the base or the
     * replacement in one piece (T-393). Char by char it cost a line lookup of
     * the buffer per character: the candidate check of one keystroke read the
     * whole window through this view.
     */
    override fun subSequence(startIndex: Int, endIndex: Int): CharSequence {
        if (startIndex < 0 || endIndex < startIndex || endIndex > length) {
            throw IndexOutOfBoundsException("range=$startIndex..$endIndex length=$length")
        }
        val insertedEnd = start + replacement.length
        if (endIndex <= start) return base.subSequence(startIndex, endIndex)
        if (startIndex >= start && endIndex <= insertedEnd) {
            return replacement.subSequence(startIndex - start, endIndex - start)
        }
        val head = if (startIndex < start) base.subSequence(startIndex, start) else ""
        val inserted = if (startIndex < insertedEnd && endIndex > start) {
            replacement.subSequence((startIndex - start).coerceAtLeast(0), (endIndex - start).coerceAtMost(replacement.length))
        } else {
            ""
        }
        // Past the replacement the view is the base after the replaced range.
        val shift = oldEnd - insertedEnd
        val tailFrom = maxOf(startIndex, insertedEnd) + shift
        val tailTo = endIndex + shift
        val rest = if (tailTo > tailFrom) base.subSequence(tailFrom, tailTo) else ""
        return when {
            inserted.isEmpty() && rest.isEmpty() -> head
            head.isEmpty() && rest.isEmpty() -> inserted
            else -> StringBuilder(endIndex - startIndex).append(head).append(inserted).append(rest)
        }
    }

    override fun toString(): String = subSequence(0, length).toString()
}

/**
 * What the owner of the buffer and of the field has to do after a session
 * call. Effects are returned, never applied by the session: it owns neither
 * the source nor the field, so a failed call cannot leave a partial edit.
 */
sealed interface ProjectionEffect {
    /**
     * Apply [edit] to the source with [EditorBuffer.replaceRanges] — exactly
     * one per logical edit, hence one undo step. Effects are ordered; apply
     * them in order.
     *
     * @property selectionBefore canonical selection the command was based on,
     *   in the coordinates of the source before the edit. It lets the owner
     *   of several cursors tell an edit at the caret from one elsewhere
     *   (T-387)
     */
    data class ApplySourceEdit(
        val edit: EditorBuffer.RangeEdit,
        val selectionBefore: ProjectionSelection,
    ) : ProjectionEffect

    /**
     * Replace the whole text of the field and set its selection (view-only:
     * no source edit). The rewritten field has no composition anymore — the
     * owner has to make sure of that —, and the session publishes the state
     * of a call that returns this effect on that assumption.
     */
    data class RewriteField(val text: String, val selection: ProjectionSelection) : ProjectionEffect

    /** Move the selection of the field, text unchanged (view-only). */
    data class MoveSelection(val selection: ProjectionSelection) : ProjectionEffect
}

/**
 * Visibility a reveal+reject switches to. [ALL] unfolds everything, which is
 * right for a document shown whole; a windowed editor supplies a policy that
 * keeps the byte cap of ADR-0020 and shows the selection. The session takes
 * the policy as a required constructor argument — there is no default.
 */
fun interface ProjectionRevealPolicy {
    /** Visible ranges after a reveal for the [selection] that was active. */
    fun rangesToReveal(projection: VisibleProjection, selection: ProjectionSelection): List<SourceRange>

    companion object {
        /** The whole source becomes visible. */
        val ALL = ProjectionRevealPolicy { projection, _ -> listOf(SourceRange(0, projection.sourceLength)) }
    }
}
