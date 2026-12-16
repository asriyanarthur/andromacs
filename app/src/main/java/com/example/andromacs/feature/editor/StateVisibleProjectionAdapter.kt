package com.example.andromacs.feature.editor

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.editor.ProjectionAffinity
import com.example.andromacs.core.editor.ProjectionDecision
import com.example.andromacs.core.editor.ProjectionEffect
import com.example.andromacs.core.editor.ProjectionRevealPolicy
import com.example.andromacs.core.editor.ProjectionSelection
import com.example.andromacs.core.editor.ProjectedEditSession
import com.example.andromacs.core.editor.ProjectedValue
import com.example.andromacs.core.editor.SourceRange
import com.example.andromacs.core.editor.VisibleProjection

/**
 * Owner of the buffer, as the adapter sees it: the editor view model. Every
 * member is called synchronously on the main thread, by the adapter, while it
 * applies what [ProjectedEditSession] returned.
 */
interface StateProjectionHost {

    /** LF text of the buffer (`EditorBuffer.editableText`). */
    val source: CharSequence

    /** Content edit counter of the buffer. */
    val editCount: Long

    /** Ranges of the buffer the owner wants the field to show now (the window inside the narrowing). */
    val visibleRanges: List<SourceRange>

    /** Canonical selection the owner holds — shown after the buffer changed outside the field. */
    val selection: ProjectionSelection

    /** Applies one compiled edit to the buffer: one write, one undo step ([EditorViewModel.onProjectionEdit]). */
    fun applySourceEdit(edit: EditorBuffer.RangeEdit)

    /** `true` while the edit of the master cursor is repeated at every cursor (S-064). */
    val fanOutActive: Boolean

    /**
     * Repeats the master [edit] at every cursor as one batch (S-064 FR-4).
     * [selectionBefore] is the canonical selection the command was based on.
     */
    fun applyFanOut(edit: EditorBuffer.RangeEdit, selectionBefore: ProjectionSelection)

    /**
     * What becomes visible when an ambiguous edit is rejected; it has to show
     * [selection]. [visible] are the ranges the field shows now. The owner
     * adopts the answer as its window, so the next [syncVm] asks for what the
     * field already shows.
     */
    fun rangesToReveal(visible: List<SourceRange>, selection: ProjectionSelection): List<SourceRange>

    /** The canonical selection changed through the field: typing, tap, drag. */
    fun onSelectionChanged(start: Int, end: Int)

    /**
     * Lines of the buffer (T-393). Diagnostics only: the journal record of a
     * sampled sync says how large the document is. `0` when the owner does not
     * know.
     */
    val lineCount: Int get() = 0
}

/** Key of the observation of the field; equal keys mean there is nothing to observe. */
data class FieldObservation(
    val selection: TextRange,
    val composition: TextRange?,
    val textLength: Int,
    val changes: Int,
)

/**
 * One sync of the field, sampled for the journal (T-393): what it cost and
 * where it happened. Numbers are for diagnostics only.
 *
 * @property edited `true`: the sync applied a source edit; `false`: it only
 *   observed a composition in progress
 * @property composing a composition was involved: open when the sync started
 *   or begun by a command of this very sync — an edit with `edited == true`
 *   ended it
 * @property durationNanos the whole sync
 * @property editNanos the part spent inside the host applying source edits
 * @property windowLines lines of the text the field shows after the sync
 * @property documentLines lines of the buffer after the sync
 * @property totals where the typed characters went since the field was opened
 *   (T-393, circle 3) — cumulative, so one record tells the whole session
 */
data class SyncSample(
    val edited: Boolean,
    val composing: Boolean,
    val durationNanos: Long,
    val editNanos: Long,
    val windowLines: Int,
    val documentLines: Int,
    val totals: InputTotals = InputTotals.NONE,
)

/**
 * Where the typed characters went since the field was opened (T-393, circle
 * 3: «половина символов при быстрой печати пропадает»). Cumulative counts;
 * compared with what the owner typed they say which step lost a character:
 *
 * - [keys]: typing keys of a hardware keyboard that reached the editor and
 *   were handed to the field (a letter, digit, space, Enter, Backspace). Keys
 *   the IME translated into commits are not here — they are [commands];
 * - [commands]: everything the input transformation brought, from any source;
 * - [stale]: commands the session refused as stale (and later reissued);
 * - [rewrites]: how often the field was rewritten from the buffer — the text
 *   the field held that nobody had applied to the buffer is gone with it.
 *
 * Typed ≈ keys + commands and stale = rewrites = 0: nothing was lost in the
 * editor. Typed > keys + commands: the characters never reached the field
 * (the IME, the system). stale or rewrites > 0: the session refused or took
 * back what the field had shown.
 */
data class InputTotals(
    val keys: Long,
    val commands: Long,
    val stale: Long,
    val rewrites: Long,
) {
    companion object {
        val NONE = InputTotals(0L, 0L, 0L, 0L)
    }
}

/**
 * Which syncs are worth a journal record (T-393): one in [every] that applied
 * an edit and one in [every] that observed a composition — counted apart, so a
 * session of commits is sampled at the same rate as one of composing updates.
 */
internal class SyncSampler(private val every: Int = SYNC_MEASURE_EVERY) {
    private var edits = 0
    private var compositions = 0

    /** The sync applied an edit: `true` for the 1st, the (every+1)th, … */
    fun edited(): Boolean {
        edits++
        return edits % every == 1
    }

    /** The sync observed a composition and applied nothing: same rule, its own count. */
    fun composed(): Boolean {
        compositions++
        return compositions % every == 1
    }

    companion object {
        /** One journal record per this many syncs of a kind (precedent: the highlight scan). */
        const val SYNC_MEASURE_EVERY = 5
    }
}

/**
 * The text field of the editor and its [ProjectedEditSession] with the buffer
 * (ADR-0027, T-387). One adapter belongs to one loaded buffer; the owner
 * observes [observation] and calls [sync], and re-syncs with [syncVm] after
 * the buffer or the window changed outside the field.
 *
 * The adapter owns the public [state] of the field and nothing else: the
 * text stays in `EditorBuffer`, the decisions are made by the session, the
 * edits are applied by the [host]. It compiles no edit itself.
 *
 * Main thread only. Not a Composable: the owner keeps the instance in
 * `remember` and passes [state], [scrollState] and [inputTransformation] to
 * `BasicTextField`.
 */
class StateVisibleProjectionAdapter(
    private val host: StateProjectionHost,
    bufferIdentity: String,
    initialRanges: List<SourceRange>,
    initialSelection: ProjectionSelection = ProjectionSelection.point(0),
) {
    private val session = ProjectedEditSession(
        bufferIdentity = bufferIdentity,
        source = host.source,
        visibleRanges = initialRanges,
        initialSelection = initialSelection,
        revealPolicy = ProjectionRevealPolicy { projection, selection ->
            revealed = true
            host.rangesToReveal(projection.visibleRanges(), selection)
        },
        initialEditCount = host.editCount,
    )

    val state = TextFieldState(session.visibleText, session.fieldValue.selection.toTextRange())

    /** The field scrolls itself; this is its public scroll state (ADR-0027 §2). */
    val scrollState = ScrollState(0)

    /**
     * Screen-level handling of a command before it is admitted: return `true`
     * when the command is not text input and was consumed (the adapter then
     * reverts it); `null` — every command goes to the session.
     */
    var commandInterceptor: ((base: ProjectedValue, candidate: ProjectedValue) -> Boolean)? = null

    /**
     * Receives the sampled syncs of the field (T-393), most of them are not
     * reported: one in five that applied an edit, one in five that observed a
     * composition. `null` — nothing is timed. Main thread only.
     */
    var syncSampler: ((SyncSample) -> Unit)? = null

    private val sampler = SyncSampler()

    /** An admitted command was issued while the field was composing; read by the next [sync]. */
    private var composedCommand = false

    /** T-393, circle 3: typing keys of the hardware keyboard that reached the field. */
    private var hardwareKeys = 0L

    /** T-393, circle 3: commands the input transformation brought, admitted or not. */
    private var inputCommands = 0L

    /** Bumped by every command of the input transformation, applied or reverted. */
    private var changeCounter by mutableIntStateOf(0)

    /** A command was admitted (or reverted) since the last observation. */
    private var commandSinceObservation = false

    /** The reveal policy answered in the session call being applied: the caret is the owner's again (see [anchorToOwner]). */
    private var revealed = false

    /**
     * Selections written to the field by the editor, most recent last: what
     * the IME may echo back (T-272, T-371).
     */
    private val echoSelections = ArrayDeque<ProjectionSelection>()

    /** Reads of the field that decide whether it has to be observed. */
    val observation: FieldObservation
        get() = FieldObservation(state.selection, state.composition, state.text.length, changeCounter)

    /** Text the field shows. Materializes the field buffer: O(visible). */
    val text: String get() = state.text.toString()

    /**
     * The text the field shows as a sequence of characters (T-395): a view of
     * the field buffer, nothing is copied — for the passes that only read
     * (the band of the faces). It is the live buffer: it changes with the
     * next edit of the field, so read it and let it go.
     */
    val charSequence: CharSequence get() = state.text

    val textLength: Int get() = state.text.length

    val selection: TextRange get() = state.selection

    val composition: TextRange? get() = state.composition

    /** Canonical selection in absolute LF offsets; `end` is the point. */
    val absoluteSelection: ProjectionSelection get() = session.absoluteSelection

    /** Absolute offset of the first character the field shows. */
    val origin: Int get() = session.projection.runs.first().sourceStart

    /** Source ranges the field shows now. */
    val visibleRanges: List<SourceRange> get() = session.projection.visibleRanges()

    /** Immutable projection that owns the current field text (scroll mapping, T-398). */
    val projectionSnapshot: VisibleProjection get() = session.projection

    /**
     * Absolute LF offset of the visible field [offset] (T-388): the inverse
     * of [visibleOffset] through the runs the field shows — at a joint
     * [affinity] picks the side. `null` outside the visible text. The screen
     * must go through this wherever it used to add an origin: a projection
     * with folds or a sparse tree is not one contiguous window.
     */
    fun absoluteOffset(offset: Int, affinity: ProjectionAffinity = ProjectionAffinity.START): Int? =
        session.projection.visibleToSource(offset, affinity)

    /** Visible field offset of the absolute [offset]; `null` when it is hidden (T-388). */
    fun visibleOffset(offset: Int, affinity: ProjectionAffinity = ProjectionAffinity.START): Int? =
        session.projection.sourceToVisible(offset, affinity)

    /**
     * The part of the absolute range `[start, end)` the field shows, as an
     * inclusive range of field offsets (T-388): what a highlight or a
     * fake-cursor region can paint. A range that crosses a joint is cut at
     * it; `null` when nothing of it is visible.
     */
    fun visibleRange(start: Int, end: Int): IntRange? {
        val projection = session.projection
        val run = projection.runs.firstOrNull { it.sourceEnd > start && it.sourceStart < end } ?: return null
        val from = maxOf(start, run.sourceStart)
        val to = minOf(end, run.sourceEnd)
        if (to <= from) return null
        val visibleFrom = projection.sourceToVisible(from, ProjectionAffinity.START) ?: return null
        val visibleTo = projection.sourceToVisible(to, ProjectionAffinity.END) ?: return null
        return if (visibleTo > visibleFrom) visibleFrom..(visibleTo - 1) else null
    }

    /**
     * `true` when a visibility change moved the caret to a run boundary: the
     * caret the field shows is not where the canonical one is.
     */
    val caretClamped: Boolean get() = session.caretClamped

    val staleCount: Int get() = session.staleCount

    val revealRejectCount: Int get() = session.revealRejectCount

    val reissueCount: Int get() = session.reissueCount

    /** `true` while a composition is tentative: nothing of it has reached the buffer yet. */
    val composing: Boolean get() = state.composition != null || session.hasCompositionBase

    /**
     * Live origin of every edit of the IME, the semantics and the clipboard
     * (ADR-0027 §3). A command that is not admitted is reverted; a refused
     * command changes nothing.
     */
    val inputTransformation = InputTransformation {
        val base = ProjectedValue(originalText.toString(), originalSelection.toProjection())
        val candidate = ProjectedValue(asCharSequence().toString(), selection.toProjection())
        if (!admitCommand(base, candidate)) revertAllChanges()
    }

    // ------------------------------------------------------------------
    // Commands
    // ------------------------------------------------------------------

    /**
     * A command of the input transformation, from admission to the observation
     * it makes necessary. Same text and same selection can still be a command:
     * one that replaced text. Returns `false` when the caller has to revert.
     */
    internal fun admitCommand(base: ProjectedValue, candidate: ProjectedValue): Boolean {
        changeCounter++
        commandSinceObservation = true
        return admit(base, candidate)
    }

    /**
     * Admits a command of the field. A selection that only repeats one the
     * editor has just left is the echo of the IME and is dropped; a command
     * consumed by [commandInterceptor] is not text input.
     */
    fun admit(base: ProjectedValue, candidate: ProjectedValue): Boolean {
        inputCommands++
        if (commandInterceptor?.invoke(base, candidate) == true) return false
        if (candidate.text == base.text && isEcho(candidate.selection)) return false
        val composing = state.composition != null
        val accepted = session.requestLive(base, candidate, composing) == ProjectionDecision.ACCEPT
        // T-393: a composition that begins and ends before the next observation
        // is committed as one edit; the journal still calls it what it ended.
        if (accepted && composing) composedCommand = true
        return accepted
    }

    /**
     * A typing key of the hardware keyboard is handed to the field (T-393,
     * circle 3): the screen counts what it lets through, so the journal can
     * tell keys lost before the field from characters lost inside the editor.
     */
    fun noteHardwareKey() {
        hardwareKeys++
    }

    /** Where the typed characters went since the field was opened (T-393, circle 3). */
    val inputTotals: InputTotals
        get() = InputTotals(hardwareKeys, inputCommands, session.staleCount.toLong(), session.reissueCount.toLong())

    /**
     * Observes the field and applies what the session returns, in order:
     * `ApplySourceEdit` to the buffer, `RewriteField`/`MoveSelection` to the
     * field. Call it after every change of [observation] and synchronously
     * before an Emacs command reads the point — the buffer is then never
     * behind the field.
     *
     * With nothing to observe — same text and selection, no command since the
     * last observation, no composition — it does nothing.
     */
    fun sync() {
        // T-393: the journal samples one sync in five; the clock runs for a sampler only.
        val startedAt = if (syncSampler != null) System.nanoTime() else 0L
        var editNanos = 0L
        val composingCommand = composedCommand
        composedCommand = false
        val before = session.fieldValue
        val selection = state.selection.toProjection()
        val composition = state.composition
        val commanded = commandSinceObservation
        commandSinceObservation = false
        val textUnchanged = state.text.length == before.text.length && sameText(state.text, before.text)
        val open = composition != null || session.composing || session.hasCompositionBase
        if (!commanded && textUnchanged && selection == before.selection && !open) return
        if (!commanded && textUnchanged && selection != before.selection && isEcho(selection)) {
            // The IME repeats a selection the field has just left: put it back.
            state.edit { this.selection = before.selection.toTextRange() }
            return
        }
        val observed = ProjectedValue(if (textUnchanged) before.text else text, selection)
        val effects = session.observe(observed, composition != null, host.source)
        var edited = false
        var fannedOut = false
        for (effect in effects) {
            when (effect) {
                is ProjectionEffect.ApplySourceEdit -> {
                    edited = true
                    if (host.fanOutActive) {
                        val editStartedAt = System.nanoTime()
                        host.applyFanOut(effect.edit, effect.selectionBefore)
                        editNanos += System.nanoTime() - editStartedAt
                        // The other cursors changed the source too: the session
                        // cannot know it, the field is rebuilt from the buffer.
                        fannedOut = true
                    } else {
                        val editStartedAt = System.nanoTime()
                        host.applySourceEdit(effect.edit)
                        editNanos += System.nanoTime() - editStartedAt
                    }
                }

                is ProjectionEffect.RewriteField -> if (!fannedOut) rewrite(effect.text, effect.selection, before.selection)

                is ProjectionEffect.MoveSelection -> if (!fannedOut) move(effect.selection, before.selection)
            }
        }
        if (revealed) {
            revealed = false
            anchorToOwner(before.selection)
        }
        if (fannedOut) {
            apply(session.rebase(host.editCount, host.source, host.visibleRanges, host.selection), selection)
        } else if (edited || (textUnchanged && selection != before.selection)) {
            // Reported: an edit, or a selection the field chose on its own (tap,
            // drag, the IME moving the caret). Not reported: selections the
            // editor wrote itself — they equal the published one —, and a text
            // command that was refused: nothing happened, and the view model
            // must not follow the caret a refusal left at a window edge.
            val now = session.absoluteSelection
            host.onSelectionChanged(now.start, now.end)
        }
        reportSync(startedAt, editNanos, edited || fannedOut, open || composingCommand)
    }

    /**
     * Hands the sampler what this sync cost (T-393): the 1st, 6th, 11th… sync
     * that applied an edit, and the 1st, 6th, 11th… that observed a composition
     * without applying one. Nothing without a sampler, and nothing for a sync
     * that neither edited nor composed.
     */
    private fun reportSync(startedAt: Long, editNanos: Long, edited: Boolean, composing: Boolean) {
        val listener = syncSampler ?: return
        val sample = SyncSample(
            edited = edited,
            composing = composing,
            durationNanos = System.nanoTime() - startedAt,
            editNanos = editNanos,
            windowLines = state.text.count { it == '\n' } + 1,
            documentLines = host.lineCount,
            totals = inputTotals,
        )
        if (edited) {
            if (sampler.edited()) listener(sample)
        } else if (composing) {
            if (sampler.composed()) listener(sample)
        }
    }

    /**
     * Brings the session up to date with the buffer after it changed outside
     * the field (Emacs command, undo/redo, M-x, reload) or after the window
     * moved, and shows [selection] when one is given.
     *
     * A changed buffer rebases: everything in flight is dropped and the field
     * shows the owner's ranges. Otherwise the ranges are only requested — the
     * same visibility is a no-op, so an edit inside the window is never
     * followed by a rewrite; during a composition the request waits for it.
     * [selection] — canonical, in absolute LF offsets, as the owner publishes
     * it — is shown when it is visible; one that has to wait for a deferred
     * window is shown by the next call.
     */
    fun syncVm(selection: ProjectionSelection? = null) {
        val previous = session.fieldValue.selection
        if (host.editCount != session.projection.editCount) {
            // Everything in flight is dropped with the rebase, composing commands too.
            composedCommand = false
            apply(session.rebase(host.editCount, host.source, host.visibleRanges, selection ?: host.selection), previous)
            return
        }
        val clampedBefore = session.caretClamped
        val shown = session.requestVisibility(host.visibleRanges, host.source, composing = state.composition != null)
        apply(shown, previous)
        // A visibility change that waited for a composition changed nothing yet.
        // The caret that was already clamped is a boundary, not the point: a
        // further shift is anchored to the owner's selection again.
        if (clampedBefore && shown.any { it is ProjectionEffect.RewriteField }) anchorToOwner(previous)
        if (selection != null) {
            finishComposition()
            // A terminal commit may apply deferred visibility. Map the canonical
            // selection through THAT projection, not the one it replaced.
            var visible = session.projection.toVisibleSelection(selection, ProjectionAffinity.START)
            if (visible == null) {
                // Explicit selection must become visible through the owner's
                // reveal policy, never by applying a stale visible offset.
                val ranges = host.rangesToReveal(session.projection.visibleRanges(), selection)
                apply(session.requestVisibility(ranges, host.source), session.fieldValue.selection)
                visible = session.projection.toVisibleSelection(selection, ProjectionAffinity.START)
            }
            if (visible != null) {
                // Read before the session moves the selection: what it shows now.
                val shown = session.fieldValue.selection
                apply(session.select(visible), shown)
            }
        }
    }

    /**
     * Ends a composition by committing it: the field stops composing and the
     * session applies its one edit. The mandatory first step before an
     * explicit selection, a visibility change or leaving multiple cursors
     * (ADR-0027 §4). Does nothing when nothing composes.
     */
    fun finishComposition() {
        if (state.composition == null && !session.hasCompositionBase && !session.composing) return
        if (state.composition != null) {
            // Public API only, and nothing else is needed: `TextFieldBuffer.replace`
            // commits the composition of the field (Compose 1.10.2, verified by
            // javap and pinned by EditorStateProjectionImeTest), so a zero-width
            // replace ends the composition without touching a character.
            state.edit { replace(selection.end, selection.end, "") }
        }
        sync()
    }

    /**
     * Replaces a range of the source on the editor's own behalf — not input
     * of the field, but a command with its own dialog that edits the text it
     * shows (the planning-date picker, S-024 FR-D) — and shows [selection].
     * One edit through the host, exactly as a keystroke: one undo step. The
     * selection is reported to the owner as the field reports one.
     *
     * [edit] is in the coordinates of the text the field shows now: the caller
     * ends a composition first ([finishComposition]) and reads the text after
     * that.
     */
    fun editSource(edit: EditorBuffer.RangeEdit, selection: ProjectionSelection) {
        host.applySourceEdit(edit)
        syncVm(selection)
        host.onSelectionChanged(selection.start, selection.end)
    }

    /** Ends a composition without committing it; the field returns to the value it started from. */
    fun cancelComposition() {
        val observed = ProjectedValue(text, state.selection.toProjection())
        apply(session.cancelComposition(observed, state.composition != null, host.source), observed.selection)
        composedCommand = false
    }

    /**
     * Publishes the canonical selection when the field is opened. The screen
     * calls this once from its launched observer: before that handshake the
     * owner may still hold the default zero, and an external M-x rebase would
     * otherwise replace the real initial caret with that stale value.
     */
    fun reportSelectionToOwner() {
        val selection = session.absoluteSelection
        host.onSelectionChanged(selection.start, selection.end)
    }

    /** The user touched the field: what follows is the user's selection, never an echo (T-372). */
    fun forgetEchoes() {
        echoSelections.clear()
    }

    // ------------------------------------------------------------------
    // Effects
    // ------------------------------------------------------------------

    /**
     * Applies what the session returned, in order. [previous] is the selection
     * the field showed before the session was called: with the new one it is
     * what the echo of the IME may repeat.
     */
    private fun apply(effects: List<ProjectionEffect>, previous: ProjectionSelection) {
        for (effect in effects) {
            when (effect) {
                is ProjectionEffect.ApplySourceEdit -> host.applySourceEdit(effect.edit)
                is ProjectionEffect.RewriteField -> rewrite(effect.text, effect.selection, previous)
                is ProjectionEffect.MoveSelection -> move(effect.selection, previous)
            }
        }
    }

    /**
     * The canonical selection is the owner's again (ADR-0027 §6, retained
     * selection). A visibility change that hides the caret leaves the session
     * a run boundary as its canonical selection; the owner is not told of it —
     * a clamped caret is never reported — and still holds the true one. After
     * a reveal that one is visible, so it is shown: the caret is where it was
     * before the window moved, not on the edge it was clamped to. When the
     * caret was already clamped and the window moves again, the boundary is
     * anchored to the true point again — the boundary nearest to it —, so a
     * window that comes back over the caret shows the caret, not the edge of
     * an earlier window.
     *
     * [previous] is the selection the field showed before, for the echo memory.
     */
    private fun anchorToOwner(previous: ProjectionSelection) {
        val owner = host.selection
        if (owner == session.absoluteSelection) return
        apply(session.rebase(host.editCount, host.source, host.visibleRanges, owner), previous)
    }

    /**
     * Replaces the whole text of the field. The replaced field has no
     * composition anymore (`TextFieldBuffer.replace` commits it), which the
     * session counts on.
     */
    private fun rewrite(text: String, selection: ProjectionSelection, previous: ProjectionSelection) {
        rememberEchoes(previous, selection)
        state.edit {
            replace(0, length, text)
            this.selection = selection.toTextRange()
        }
    }

    private fun move(selection: ProjectionSelection, previous: ProjectionSelection) {
        rememberEchoes(previous, selection)
        state.edit { this.selection = selection.toTextRange() }
    }

    private fun rememberEchoes(previous: ProjectionSelection, next: ProjectionSelection) {
        echoSelections.addLast(previous)
        echoSelections.addLast(next)
        while (echoSelections.size > ECHO_MEMORY) echoSelections.removeFirst()
    }

    /**
     * `true` for a selection that repeats one the editor wrote recently, or
     * the same one shifted by the character a commit inserted: the IME
     * reconciling after a `commitText` (T-272).
     */
    private fun isEcho(selection: ProjectionSelection): Boolean =
        echoSelections.any {
            it == selection || ProjectionSelection(it.start + 1, it.end + 1) == selection
        }

    private fun TextRange.toProjection() = ProjectionSelection(start, end)

    private fun ProjectionSelection.toTextRange() = TextRange(start, end)

    private companion object {
        const val ECHO_MEMORY = 16

        /** Content equality of two char sequences of equal length. */
        fun sameText(a: CharSequence, b: CharSequence): Boolean {
            for (index in a.indices) {
                if (a[index] != b[index]) return false
            }
            return true
        }
    }
}
