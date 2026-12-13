package com.example.andromacs.core.editor

/*
 * Session between the text field and the source (ADR-0027 §3–§5, T-386): the
 * live-command chain, tokens, tentative composition, deferred visibility and
 * the view-only operations. The mapping lives in [VisibleProjection], the
 * edit itself is compiled by [VisibleProjectionEditCompiler]; this file only
 * decides what a command is allowed to do and publishes the effects.
 */

/** A command admitted by the live input transformation, waiting for the observer. */
internal data class PendingProjectionTransformation(
    val issued: ProjectionToken,
    val base: ProjectedValue,
    val candidate: ProjectedValue,
    /** Whether the field was already composing when the command was issued. */
    val composingBefore: Boolean,
)

/** Field value and generation a composing session started from. */
internal data class ProjectionCompositionBase(
    val projection: VisibleProjection,
    val value: ProjectedValue,
    val issued: ProjectionToken,
)

/**
 * Complete state of a [ProjectedEditSession]. It is replaced as a value and
 * never mutated, which is what makes a failed call leave no partial edit.
 */
internal data class ProjectionSessionState(
    val projection: VisibleProjection,
    /** Text of [projection]: what the field shows whenever nothing is composing. */
    val projectedText: String,
    val caretAffinity: ProjectionAffinity,
    val caretClamped: Boolean,
    val absoluteSelection: ProjectionSelection,
    /** Last value published to the field; while composing, the tentative value. */
    val publicValue: ProjectedValue,
    /** Value the next live command must be based on. */
    val queuedValue: ProjectedValue,
    val composing: Boolean,
    val compositionBase: ProjectionCompositionBase?,
    val pendingTransformations: List<PendingProjectionTransformation>,
    val pendingVisibility: List<SourceRange>?,
    val staleCount: Int,
    val revealRejectCount: Int,
    val reissueCount: Int,
)

/** Source view and effects of one session call. */
private class Workspace(var source: CharSequence) {
    val effects = mutableListOf<ProjectionEffect>()

    /** Whether these effects rewrite the field, which ends its composition. */
    var rewroteField: Boolean = false
        private set

    /** The source after an accepted edit: a chained view, nothing is copied. */
    fun apply(edit: EditorBuffer.RangeEdit, sourceReplacement: String) {
        source = EditedSource(source, edit.start, edit.end, sourceReplacement)
    }

    /**
     * The field is rewritten. It replaces the whole text and the selection,
     * so every earlier instruction for the field of this call is superseded —
     * wherever it is in the list, also before a source edit.
     */
    fun rewrite(text: String, selection: ProjectionSelection) {
        effects.removeAll { it is ProjectionEffect.RewriteField || it is ProjectionEffect.MoveSelection }
        effects += ProjectionEffect.RewriteField(text, selection)
        rewroteField = true
    }
}

private class Step(
    val state: ProjectionSessionState,
    val decision: ProjectionDecision,
    /** Whether an accepted edit had to normalize the field text. */
    val rewroteField: Boolean = false,
    /** How an accepted edit normalized the text it inserted, when it did. */
    val normalization: TextNormalization? = null,
)

private class Prepared(val state: ProjectionSessionState, val ok: Boolean)

/**
 * Pure state machine between a text field showing a [VisibleProjection] and
 * the source in [EditorBuffer] (ADR-0027 §3–§5, T-386 AC-3…AC-5). No Compose,
 * no Android, no I/O; not thread-safe — one session belongs to one field on
 * one thread.
 *
 * The session owns neither the source nor the field. Every call reads the
 * current values, computes a complete transition and only then replaces its
 * state; [ProjectionEffect]s tell the owner what to apply, in order. A call
 * that throws leaves the state exactly as it was.
 *
 * The protocol mirrors the public `TextFieldState` API:
 *
 * 1. [requestLive], from `InputTransformation`: the command is chained to the
 *    value the previous live command produced or refused as stale.
 * 2. [observe], from the public-state observer, with the real source text:
 *    the admitted commands are compiled and returned as effects. A
 *    composition is tentative — nothing reaches the source before it ends,
 *    and a whole session is at most one edit.
 * 3. [select], [requestVisibility], [reveal], [cancelComposition] and
 *    [rebase] for everything that is not field input. They never produce a
 *    source edit themselves; [cancelComposition] observes the field first
 *    and therefore commits what is not tentative anymore.
 *
 * `source` is always the LF text of the buffer (`EditorBuffer.editableText`).
 * Per call the session reads only the visible text and the edited range —
 * O(visible), never the whole document.
 *
 * @param bufferIdentity identifies the buffer; a token of another buffer is stale
 * @param source initial LF source text
 * @param visibleRanges initially visible source ranges
 * @param initialSelection canonical selection to open with; when its position
 *   is not visible the caret goes to the nearest run boundary
 * @param revealPolicy visibility after a reveal+reject. There is no default:
 *   a windowed editor has to keep its byte cap (ADR-0020), and revealing
 *   everything would hand the whole source to the field
 * @param initialEditCount content edit counter the buffer is at when the
 *   session opens (T-387): the owner of the buffer that already counts its
 *   edits passes its own value, so the generation of the session and the
 *   generation of the buffer stay the same number
 */
class ProjectedEditSession(
    bufferIdentity: String,
    source: CharSequence,
    visibleRanges: List<SourceRange>,
    initialSelection: ProjectionSelection = ProjectionSelection.point(0),
    private val revealPolicy: ProjectionRevealPolicy,
    initialEditCount: Long = 0L,
) {
    private val compiler = VisibleProjectionEditCompiler()

    internal var state: ProjectionSessionState
        private set

    init {
        require(initialEditCount >= 0L) { "initialEditCount must be >= 0: $initialEditCount" }
        val projection = VisibleProjection.of(bufferIdentity, initialEditCount, 0L, source.length, visibleRanges)
        val canonical = initialSelection.coerced(projection.sourceLength)
        val text = projection.visibleText(source)
        val mapped = projection.toVisibleSelection(canonical, ProjectionAffinity.START)
        val value: ProjectedValue
        val absolute: ProjectionSelection
        if (mapped != null) {
            value = ProjectedValue(text, mapped)
            absolute = canonical
        } else {
            // As after a visibility change (applyVisibility): the caret goes to
            // the nearest run boundary, which stays its canonical position.
            val nearest = projection.nearestBoundary(canonical.end)
            value = ProjectedValue(text, ProjectionSelection.point(nearest.visible))
            absolute = ProjectionSelection.point(nearest.source)
        }
        state = ProjectionSessionState(
            projection = projection,
            projectedText = text,
            caretAffinity = ProjectionAffinity.START,
            caretClamped = mapped == null,
            absoluteSelection = absolute,
            publicValue = value,
            queuedValue = value,
            composing = false,
            compositionBase = null,
            pendingTransformations = emptyList(),
            pendingVisibility = null,
            staleCount = 0,
            revealRejectCount = 0,
            reissueCount = 0,
        )
    }

    // ------------------------------------------------------------------
    // Read-only views
    // ------------------------------------------------------------------

    /** Current generation; a live command is issued with it. */
    val token: ProjectionToken get() = state.projection.token

    val projection: VisibleProjection get() = state.projection

    /** Canonical selection in absolute LF offsets; `end` is the point. */
    val absoluteSelection: ProjectionSelection get() = state.absoluteSelection

    /** Text the projection shows (without a composition in progress). */
    val visibleText: String get() = state.projectedText

    /** Value last published to the field; tentative while [hasCompositionBase]. */
    val fieldValue: ProjectedValue get() = state.publicValue

    /**
     * `true` when a visibility change moved the caret: the next edit reveals
     * instead of typing at a position the user did not choose.
     */
    val caretClamped: Boolean get() = state.caretClamped

    /** `true` while a composing session is open. */
    val hasCompositionBase: Boolean get() = state.compositionBase != null

    /** `true` when the last observed field state was composing. */
    val composing: Boolean get() = state.composing

    /** Visibility requested during a composition, applied once it ends. */
    val pendingVisibility: List<SourceRange>? get() = state.pendingVisibility

    /** Number of refused commands. */
    val staleCount: Int get() = state.staleCount

    /** Number of edits refused until revealed. */
    val revealRejectCount: Int get() = state.revealRejectCount

    /** Number of view-only rewrites of the field. */
    val reissueCount: Int get() = state.reissueCount

    // ------------------------------------------------------------------
    // Input
    // ------------------------------------------------------------------

    /**
     * Admits a command of the live input transformation.
     *
     * [original] is the actual `originalText`/`originalSelection` of the
     * transformation and [candidate] its result. The command is chained to
     * the value the previous live command produced — never to a token held by
     * a composition — so several commands of one frame are accepted in order
     * while anything from outside is refused. A refused command changes
     * nothing; the caller reverts the field.
     *
     * @param composing whether the field was composing when the command was issued
     */
    fun requestLive(
        original: ProjectedValue,
        candidate: ProjectedValue,
        composing: Boolean,
    ): ProjectionDecision {
        val current = state
        if (original != current.queuedValue || !candidate.selection.fits(candidate.text.length)) {
            state = current.copy(staleCount = current.staleCount + 1)
            return ProjectionDecision.REJECT_STALE
        }
        state = current.copy(
            pendingTransformations = current.pendingTransformations +
                PendingProjectionTransformation(current.projection.token, original, candidate, composing),
            queuedValue = candidate,
        )
        return ProjectionDecision.ACCEPT
    }

    /**
     * A candidate that did not come through the live input transformation —
     * precomputed earlier or delivered from outside — has no live origin and
     * is always stale, even when its token and value look current.
     */
    fun deliverExternal(candidate: ProjectionCandidate): ProjectionDecision {
        state = state.copy(staleCount = state.staleCount + 1)
        return ProjectionDecision.REJECT_STALE
    }

    /**
     * Observes the public state of the field: compiles the commands admitted
     * since the previous call, or only follows the selection when there are
     * none. Returns the effects to apply, in order.
     *
     * Refused before anything is written to the source: a source that does
     * not match the published projection, a public text nobody projected and
     * a command of another generation. In each case the field is put back
     * onto the current projection.
     *
     * One exception to «a public text nobody projected is refused», on
     * purpose: the end of an open session that no command announced (the IME
     * finished the composition). The text the field shows then is the
     * session's one edit; it is not compared with the tentative text, or a
     * commit that differs from it would be lost (ADR-0027 §4). It still goes
     * through every guard of the compiler before anything reaches the source.
     *
     * @param observed current text and selection of the field
     * @param composing whether the field has an active composition
     * @param source current LF text of the buffer; the caller applies the
     *   returned effects afterwards and passes the new source to the next call
     */
    fun observe(
        observed: ProjectedValue,
        composing: Boolean,
        source: CharSequence,
    ): List<ProjectionEffect> {
        val work = Workspace(source)
        publish(observeInto(observed, composing, work), work)
        return work.effects
    }

    /**
     * One observation of the field: [observe] itself, and the first half of
     * [cancelComposition], which ends the composition the field is in now —
     * also one the observer has not seen yet. Returns the state to publish;
     * the effects go to [work].
     */
    private fun observeInto(
        observed: ProjectedValue,
        composing: Boolean,
        work: Workspace,
    ): ProjectionSessionState {
        var current = state.copy(pendingTransformations = emptyList())
        val pending = state.pendingTransformations

        // Pre-guards (ADR-0027 §3): stale, changed projection and un-projected
        // text are refused before any source/dirty/undo mutation.
        val refusal = refusal(current, pending, observed, composing, work)
        current = if (refusal != null) {
            refusal.copy(staleCount = refusal.staleCount + 1)
        } else {
            if (composing) observeComposition(current, pending, observed, work)
            else observeWithoutComposition(current, pending, observed, work)
        }
        // A refusal that rewrote the field ended the composition.
        var result = published(current.copy(composing = composing), work)
        // No composition is open once the field has been observed: a
        // visibility that waited for one is applied now, exactly once. The
        // caller publishes the result after it: that rewrite counts as well.
        if (result.compositionBase == null) result = applyPendingVisibility(result, work)
        return result
    }

    /**
     * State to publish after a call whose effects are in [work]. The owner
     * applies them right after the call, and a field whose text was rewritten
     * has no composition anymore: the session must not keep reporting one, or
     * the next visibility request would wait for a session that no longer
     * exists and an explicit selection would be refused.
     */
    private fun published(current: ProjectionSessionState, work: Workspace): ProjectionSessionState =
        if (work.rewroteField) current.copy(composing = false, compositionBase = null) else current

    /** Publishes the state of a finished call; a rewrite of the field counts once per instruction. */
    private fun publish(current: ProjectionSessionState, work: Workspace) {
        val rewrites = work.effects.count { it is ProjectionEffect.RewriteField }
        val result = published(current, work)
        state = if (rewrites == 0) result else result.copy(reissueCount = result.reissueCount + rewrites)
    }

    /** State to commit when [observe] is refused, or `null` to go on. */
    private fun refusal(
        current: ProjectionSessionState,
        pending: List<PendingProjectionTransformation>,
        observed: ProjectedValue,
        composing: Boolean,
        work: Workspace,
    ): ProjectionSessionState? = when {
        // The buffer changed without the session being told.
        work.source.length != current.projection.sourceLength -> recover(current, work)

        !observed.selection.fits(observed.text.length) -> reissueCurrent(current, observed, work)

        (pending.isNotEmpty() || composing) &&
            current.projection.visibleText(work.source) != current.projectedText -> recover(current, work)

        // The public text is not what the admitted commands produced.
        pending.isNotEmpty() && observed.text != current.queuedValue.text -> reissueCurrent(current, observed, work)

        // Text nobody projected while the field composes: an open session
        // shows its own tentative text, never a value no command produced.
        pending.isEmpty() && composing && observed.text != current.queuedValue.text ->
            reissueCurrent(current, observed, work)

        // Text nobody projected: not admitted by the input transformation.
        // The tentative text of an open session is not such a text: once the
        // field stops composing it is the edit that ends the session.
        pending.isEmpty() && !composing && current.compositionBase == null && observed.text != current.projectedText ->
            reissueCurrent(current, observed, work)

        else -> null
    }

    // ------------------------------------------------------------------
    // Everything that is not field input: view-only
    // ------------------------------------------------------------------

    /**
     * Moves the selection explicitly (tap, motion command, IME
     * `setSelection`). The caret stops being clamped: the user chose it.
     *
     * Not allowed while a composing session is open — its text is tentative
     * and has no source coordinates; finish or cancel it first, as for every
     * other command of ADR-0027 §4.
     *
     * @param affinity side of a joint the caret is attached to, when it is on one
     */
    fun select(
        selection: ProjectionSelection,
        affinity: ProjectionAffinity = state.caretAffinity,
    ): List<ProjectionEffect> {
        val current = state
        require(current.compositionBase == null) {
            "the selection cannot be moved while a composing session is open: finish or cancel it first"
        }
        require(selection.fits(current.projectedText.length)) {
            "selection $selection is outside the visible text (length ${current.projectedText.length})"
        }
        val effects = mutableListOf<ProjectionEffect>()
        if (selection != current.publicValue.selection) effects += ProjectionEffect.MoveSelection(selection)
        state = current.copy(
            caretAffinity = affinity,
            caretClamped = false,
            absoluteSelection = current.projection.toAbsoluteSelection(selection, affinity, current.absoluteSelection),
            publicValue = ProjectedValue(current.publicValue.text, selection),
            // The next live command is based on what the field shows now.
            queuedValue = if (current.pendingTransformations.isEmpty()) {
                ProjectedValue(current.publicValue.text, selection)
            } else {
                current.queuedValue
            },
        )
        return effects
    }

    /**
     * Changes what is visible — folding, sparse tree, narrowing, window
     * shift — without touching the source. The canonical selection is kept;
     * when its position becomes invisible the caret goes to the nearest run
     * boundary and the next edit reveals instead of typing there.
     *
     * During a composition the request is deferred until the session ends and
     * applied once then (ADR-0027 §4); a newer request replaces it.
     * It is deferred only while the composition exists: not when these
     * effects rewrite the field (the source had changed behind the session),
     * which ends it.
     *
     * A request for the visibility that is already published changes nothing
     * — no new generation, no rewrite —, deferred or not, so a redundant
     * request does not make commands in flight stale. Visibility is compared
     * in canonical form: what the runs show, including the one caret position
     * of a projection that shows nothing.
     *
     * @param composing whether the field has an active composition
     */
    fun requestVisibility(
        ranges: List<SourceRange>,
        source: CharSequence,
        composing: Boolean = state.composing,
    ): List<ProjectionEffect> {
        val work = Workspace(source)
        val current = recoverIfSourceChanged(state, work)
        // Validated and canonical once (sorted, merged, clamped): a deferred
        // request must not fail later, inside an observation.
        val requested = VisibleProjection.of(current.projection.bufferIdentity, 0L, 0L, work.source.length, ranges)
        val compositionOpen = current.compositionBase != null || (composing && !work.rewroteField)
        if (compositionOpen) {
            publish(current.copy(pendingVisibility = requested.visibleRanges()), work)
            return work.effects
        }
        if (!work.rewroteField && requested.runs == current.projection.runs) {
            // Nothing to switch to; an older deferred request is replaced nonetheless.
            if (current.pendingVisibility != null) publish(current.copy(pendingVisibility = null), work)
            return work.effects
        }
        publish(applyVisibility(current.copy(pendingVisibility = null), requested.visibleRanges(), work), work)
        return work.effects
    }

    /**
     * Makes [ranges] visible in addition to the visibility that is current or
     * already deferred — a targeted reveal that unfolds nothing else.
     */
    fun reveal(
        ranges: List<SourceRange>,
        source: CharSequence,
        composing: Boolean = state.composing,
    ): List<ProjectionEffect> {
        val base = state.pendingVisibility ?: state.projection.visibleRanges()
        return requestVisibility(base + ranges, source, composing)
    }

    /** Reveals everything that is hidden. */
    fun revealAll(
        source: CharSequence,
        composing: Boolean = state.composing,
    ): List<ProjectionEffect> = requestVisibility(listOf(SourceRange(0, source.length)), source, composing)

    /**
     * Ends a composing session without committing. The field returns to the
     * value the session started from — ordinary commands typed before it stay
     * committed —, the generation moves on so that candidates issued during
     * the session are refused, and a deferred visibility is applied once.
     * The composition itself never reaches the source.
     *
     * The field is observed first, exactly as [observe] does, so the result
     * does not depend on whether the observer has already seen the
     * composition: one that is still composing is anchored here and
     * cancelled; one the field no longer reports as composing is over — the
     * IME committed it — and is compiled like any other observation, never
     * discarded. Call it before touching the composition of the field.
     *
     * @param observed current text and selection of the field
     * @param composing whether the field has an active composition
     * @param source current LF text of the buffer
     */
    fun cancelComposition(
        observed: ProjectedValue,
        composing: Boolean,
        source: CharSequence,
    ): List<ProjectionEffect> {
        val work = Workspace(source)
        var current = observeInto(observed, composing, work)
        val base = current.compositionBase
        if (base == null) {
            publish(current, work)
            return work.effects
        }
        current = current.copy(
            pendingTransformations = emptyList(),
            compositionBase = null,
            projection = current.projection.withVersions(projectionVersion = current.projection.projectionVersion + 1),
            publicValue = base.value,
            queuedValue = base.value,
            absoluteSelection = canonical(current, base.value.selection),
        )
        work.rewrite(base.value.text, base.value.selection)
        publish(applyPendingVisibility(current, work), work)
        return work.effects
    }

    /**
     * Re-derives the projection after the buffer changed outside the field —
     * Emacs command, undo/redo, M-x, reload — and brings the field to
     * [selection]. Everything in flight (queued commands, a composing session,
     * a deferred visibility) belonged to the previous content and is dropped.
     *
     * @param editCount the buffer's edit counter after the change
     */
    fun rebase(
        editCount: Long,
        source: CharSequence,
        visibleRanges: List<SourceRange>,
        selection: ProjectionSelection,
    ): List<ProjectionEffect> {
        val work = Workspace(source)
        val current = state.copy(
            compositionBase = null,
            pendingTransformations = emptyList(),
            pendingVisibility = null,
        )
        publish(applyVisibility(current, visibleRanges, work, selection, editCount), work)
        return work.effects
    }

    // ------------------------------------------------------------------
    // Observer
    // ------------------------------------------------------------------

    /** A composition is tentative: anchor one session, never write the source. */
    private fun observeComposition(
        current: ProjectionSessionState,
        pending: List<PendingProjectionTransformation>,
        observed: ProjectedValue,
        work: Workspace,
    ): ProjectionSessionState {
        val prepared = prepareCompositionBase(current, pending, observed, work)
        if (!prepared.ok) return prepared.state
        val anchored = prepared.state
        val base = checkNotNull(anchored.compositionBase)
        if (base.issued != anchored.projection.token) return reissueCurrent(anchored, observed, work)
        return anchored.copy(publicValue = observed, queuedValue = observed)
    }

    /**
     * Ordinary commands typed before the composition are compiled separately;
     * then the session is anchored on their result. The same helper runs
     * whether the observer sees the composition itself or only its end in the
     * same frame, so the result does not depend on when the observer runs.
     */
    private fun prepareCompositionBase(
        current: ProjectionSessionState,
        pending: List<PendingProjectionTransformation>,
        observed: ProjectedValue,
        work: Workspace,
    ): Prepared {
        if (current.compositionBase != null) return Prepared(current, true)
        if (pending.isEmpty()) {
            return Prepared(
                current.copy(
                    compositionBase = ProjectionCompositionBase(current.projection, current.publicValue, current.projection.token),
                ),
                true,
            )
        }
        val firstComposing = pending.indexOfFirst { it.composingBefore }
        // The command whose result is the composing state: the one before the
        // first that already saw a composition, or the last one when the
        // observer sees the composition only afterwards.
        val sessionStart = when {
            firstComposing > 0 -> firstComposing - 1
            firstComposing == 0 -> -1
            else -> pending.lastIndex
        }
        val first = pending.first()
        // Only the first command is compared with the current generation; the
        // following ones are chained by their base value.
        if (sessionStart < 0 || first.issued != current.projection.token) {
            return Prepared(refusePending(current, observed, work), false)
        }
        var after = current
        var normalized = false
        for (index in 0 until sessionStart) {
            val item = pending[index]
            val coordinates = chained(after, pending, index, item)
            if (coordinates == null) return Prepared(refusePending(after, observed, work), false)
            val (base, candidate) = coordinates
            val step = applyLive(after, requireCurrentToken = false, item.issued, base, candidate, work)
            after = step.state
            if (step.decision == ProjectionDecision.REVEAL_REJECT) return Prepared(after, false)
            if (step.decision != ProjectionDecision.ACCEPT) return Prepared(reissueCurrent(after, observed, work), false)
            normalized = normalized || step.rewroteField
        }
        if (normalized) {
            // A direct command of this frame rewrote the field (its text was
            // normalized), but the field has not been rewritten yet: the IME
            // started the composition on the text as it knows it. That
            // composition cannot survive the rewrite and is stale; the direct
            // prefix stays.
            return Prepared(refusePending(after, observed, work), false)
        }
        // As for every command of a frame: the first is based on the value the
        // session published, a later one on the candidate before it.
        val sessionBase = if (sessionStart == 0) current.publicValue else pending[sessionStart - 1].candidate
        if (sessionBase != pending[sessionStart].base) return Prepared(refusePending(after, observed, work), false)
        return Prepared(
            after.copy(
                compositionBase = ProjectionCompositionBase(after.projection, sessionBase, after.projection.token),
            ),
            true,
        )
    }

    private fun observeWithoutComposition(
        current: ProjectionSessionState,
        pending: List<PendingProjectionTransformation>,
        observed: ProjectedValue,
        work: Workspace,
    ): ProjectionSessionState {
        var after = current
        if (after.compositionBase == null && pending.any { it.composingBefore }) {
            // A session that began and ended between two observations is
            // anchored by the same helper and committed below as one edit.
            val prepared = prepareCompositionBase(after, pending, observed, work)
            if (!prepared.ok) return prepared.state
            after = prepared.state
        }

        val base = after.compositionBase
        if (base != null) {
            // The session ends: base -> observed is one logical edit, whatever
            // the IME did in between.
            val versionBefore = after.projection.projectionVersion
            after = after.copy(compositionBase = null)
            val step = applyLive(after, requireCurrentToken = true, base.issued, base.value, observed, work)
            after = step.state
            when (step.decision) {
                ProjectionDecision.ACCEPT -> {
                    if (after.projection.projectionVersion == versionBefore) {
                        // Finish or cancel with no net text still ends a generation.
                        after = after.copy(
                            projection = after.projection.withVersions(projectionVersion = versionBefore + 1),
                        )
                    }
                    after = publish(after, if (step.rewroteField) after.publicValue else observed)
                }

                ProjectionDecision.REJECT_STALE -> after = reissueCurrent(after, observed, work)

                ProjectionDecision.REVEAL_REJECT -> Unit
            }
            return applyPendingVisibility(after, work)
        }

        if (pending.isEmpty()) {
            // Selection only.
            return followSelection(after, after.publicValue.selection, observed.selection).copy(
                publicValue = observed,
                queuedValue = observed,
            )
        }

        var index = 0
        var normalized = false
        // How the latest command that normalized line breaks maps the text
        // the IME produced onto the published one.
        var normalization: TextNormalization? = null
        while (index < pending.size) {
            val item = pending[index]
            val coordinates = chained(after, pending, index, item)
            if (coordinates == null) {
                after = refusePending(after, observed, work)
                break
            }
            val (base, candidate) = coordinates
            val step = applyLive(after, requireCurrentToken = false, item.issued, base, candidate, work)
            after = step.state
            if (step.decision != ProjectionDecision.ACCEPT) {
                if (step.decision == ProjectionDecision.REJECT_STALE) after = reissueCurrent(after, observed, work)
                break
            }
            normalized = normalized || step.rewroteField
            if (step.normalization != null) normalization = step.normalization
            index++
        }
        if (index == pending.size) {
            // Every command was accepted: the field shows what they produced
            // (or the normalized text a rewrite just ordered).
            if (normalized) {
                // The text is the published one. The selection is the one the
                // last command or the field chose: its offsets mean the same
                // in the published text when the normalization only appended
                // a tail. Line breaks a command normalized are mapped by that
                // command — for the candidate's selection as for one the field
                // shows without a command. Such a command is always the last
                // of the frame: the next one is based on the text the IME
                // saw, which is not a prefix of the published one, and is
                // stale. Should no command report a map, no line break was
                // normalized — the published text then extends the observed
                // one, which is the branch above; the selection of the last
                // edit is a fallback that no accepted frame reaches.
                val selection = when {
                    after.projectedText.startsWith(observed.text) -> observed.selection
                    else -> normalization?.toPublished(observed.selection) ?: after.publicValue.selection
                }
                after = publish(after, ProjectedValue(after.publicValue.text, selection))
                // One instruction for the field: the final text, tail included.
                work.rewrite(after.publicValue.text, after.publicValue.selection)
            } else {
                after = publish(after, observed)
            }
        }
        return after
    }

    /**
     * The command [pending]\[[index]] of a frame as it may be compiled, or
     * `null` when it is stale.
     *
     * Commands of one frame are chained as the IME saw them: the first must
     * be based on the value the session published, each following one on the
     * candidate of the one before. What is compiled is the same command in
     * the coordinates of the text the session published meanwhile — they
     * differ when an earlier command of the frame had its text normalized.
     */
    private fun chained(
        after: ProjectionSessionState,
        pending: List<PendingProjectionTransformation>,
        index: Int,
        item: PendingProjectionTransformation,
    ): Pair<ProjectedValue, ProjectedValue>? {
        val firstIsStale = index == 0 && item.issued != after.projection.token
        val asTheImeSawIt = if (index == 0) after.publicValue else pending[index - 1].candidate
        if (firstIsStale || item.base != asTheImeSawIt) return null
        return inPublishedCoordinates(after.projectedText, asTheImeSawIt.text, item.base, item.candidate)
    }

    /**
     * A command in the coordinates of [published], the text the session
     * published after the previous command of the frame. The two differ only
     * when that command had its text normalized — the final line break of an
     * insertion at the virtual end is appended after it — while the field
     * still shows the text as the IME produced it: the next command is based
     * on that text.
     *
     * @return `null` when the normalization is not an appended tail: an edit
     *   inside normalized line breaks has no exact counterpart and is stale
     */
    private fun inPublishedCoordinates(
        published: String,
        raw: String,
        base: ProjectedValue,
        candidate: ProjectedValue,
    ): Pair<ProjectedValue, ProjectedValue>? {
        if (published == raw) return base to candidate
        if (!published.startsWith(raw)) return null
        // Everything the IME saw is still where it was, the tail comes after it.
        val tail = published.substring(raw.length)
        return ProjectedValue(published, base.selection) to ProjectedValue(candidate.text + tail, candidate.selection)
    }

    /** The field now shows [value]; the next live command must be based on it. */
    private fun publish(current: ProjectionSessionState, value: ProjectedValue): ProjectionSessionState =
        current.copy(
            publicValue = value,
            queuedValue = value,
            absoluteSelection = canonical(current, value.selection),
        )

    /**
     * Follows a selection that came without a text change. A selection that
     * moved is an explicitly chosen position: it ends the clamp of the caret,
     * which a visibility change had put somewhere. One that stayed where it
     * was chose nothing, and the clamp stays.
     */
    private fun followSelection(
        current: ProjectionSessionState,
        previous: ProjectionSelection,
        selection: ProjectionSelection,
    ): ProjectionSessionState {
        val clamped = current.caretClamped && selection == previous
        return current.copy(
            caretClamped = clamped,
            absoluteSelection = canonical(current.copy(caretClamped = clamped), selection),
        )
    }

    /**
     * Canonical selection for a field [selection] the session publishes. While
     * the caret is clamped it is the run boundary the visibility change
     * chose: that boundary maps to either side of the hidden bytes, and it is
     * the next edit — a reveal — that decides, not a re-map.
     */
    private fun canonical(current: ProjectionSessionState, selection: ProjectionSelection): ProjectionSelection =
        if (current.caretClamped) current.absoluteSelection
        else current.projection.toAbsoluteSelection(selection, current.caretAffinity, current.absoluteSelection)

    // ------------------------------------------------------------------
    // One command
    // ------------------------------------------------------------------

    /**
     * Compiles one command against the current projection. Only the first
     * command of a frame and the end of a composing session have to carry the
     * current token; later commands of the same frame legitimately carry the
     * token an accepted edit has just replaced and are chained by their base.
     */
    private fun applyLive(
        current: ProjectionSessionState,
        requireCurrentToken: Boolean,
        issued: ProjectionToken,
        baseValue: ProjectedValue,
        candidate: ProjectedValue,
        work: Workspace,
    ): Step {
        if ((requireCurrentToken && issued != current.projection.token) || baseValue.text != current.projectedText) {
            return Step(current.copy(staleCount = current.staleCount + 1), ProjectionDecision.REJECT_STALE)
        }
        val result = compiler.compile(
            base = current.projection,
            baseValue = baseValue,
            candidate = candidate,
            source = work.source,
            caretAffinity = current.caretAffinity,
            caretClamped = current.caretClamped,
            fallback = current.absoluteSelection,
        )
        return when (result) {
            is ProjectionCompileResult.SelectionOnly -> Step(
                followSelection(current, baseValue.selection, candidate.selection),
                ProjectionDecision.ACCEPT,
            )

            is ProjectionCompileResult.Edited -> {
                val edit = result.plan.edit
                // The plan is complete and verified: only now is anything emitted or assigned.
                work.effects += ProjectionEffect.ApplySourceEdit(edit, current.absoluteSelection)
                work.apply(edit, result.sourceReplacement)
                if (result.rewriteField) work.rewrite(result.value.text, result.value.selection)
                val delta = result.plan.projection.sourceLength - current.projection.sourceLength
                Step(
                    current.copy(
                        projection = result.plan.projection,
                        projectedText = result.value.text,
                        absoluteSelection = result.selection,
                        caretClamped = false,
                        publicValue = result.value,
                        // A deferred visibility follows the edit like every other position.
                        pendingVisibility = current.pendingVisibility?.let {
                            VisibleProjection.remapRanges(it, edit.start, edit.end, delta)
                        },
                    ),
                    ProjectionDecision.ACCEPT,
                    rewroteField = result.rewriteField,
                    normalization = result.normalization,
                )
            }

            is ProjectionCompileResult.Reveal -> Step(
                revealAndReject(current, work),
                ProjectionDecision.REVEAL_REJECT,
            )
        }
    }

    // ------------------------------------------------------------------
    // Visibility
    // ------------------------------------------------------------------

    /** Refuses the commands in flight as stale and puts the field back onto the projection. */
    private fun refusePending(
        current: ProjectionSessionState,
        observed: ProjectedValue,
        work: Workspace,
    ): ProjectionSessionState = reissueCurrent(
        current.copy(staleCount = current.staleCount + 1),
        observed,
        work,
    )

    /**
     * Writes the current projection into the field. A canonical endpoint that
     * is no longer visible keeps the field selection, clamped to the text.
     */
    private fun reissueCurrent(
        current: ProjectionSessionState,
        observed: ProjectedValue,
        work: Workspace,
    ): ProjectionSessionState {
        val projection = current.projection
        val text = projection.visibleText(work.source)
        val absolute = current.absoluteSelection
        val selection = projection.toVisibleSelection(absolute, current.caretAffinity) ?: run {
            val start = projection.sourceToVisible(absolute.start, projection.anchorAffinityOf(absolute, current.caretAffinity))
                ?: observed.selection.start.coerceIn(0, text.length)
            val end = projection.sourceToVisible(absolute.end, projection.caretAffinityOf(absolute, current.caretAffinity))
                ?: observed.selection.end.coerceIn(0, text.length)
            ProjectionSelection(start, end)
        }
        when {
            text != observed.text -> work.rewrite(text, selection)
            selection != observed.selection -> work.effects += ProjectionEffect.MoveSelection(selection)
        }
        return current.copy(
            absoluteSelection = canonical(current, selection),
            publicValue = ProjectedValue(text, selection),
            queuedValue = ProjectedValue(text, selection),
        )
    }

    /**
     * Switches to [ranges] at the next projection version and shows
     * [selection] — the current canonical selection by default. An invisible
     * selection is replaced by the run boundary nearest to its point, and the
     * caret is marked clamped.
     */
    private fun applyVisibility(
        current: ProjectionSessionState,
        ranges: List<SourceRange>,
        work: Workspace,
        selection: ProjectionSelection? = null,
        editCount: Long = current.projection.editCount,
    ): ProjectionSessionState {
        val previous = current.projection
        val next = VisibleProjection.of(
            previous.bufferIdentity,
            editCount,
            previous.projectionVersion + 1,
            work.source.length,
            ranges,
        )
        val text = next.visibleText(work.source)
        val wanted = (selection ?: current.absoluteSelection).coerced(next.sourceLength)
        val mapped = next.toVisibleSelection(wanted, current.caretAffinity)
        val value: ProjectedValue
        val canonical: ProjectionSelection
        val clamped: Boolean
        if (mapped != null) {
            value = ProjectedValue(text, mapped)
            canonical = wanted
            clamped = false
        } else {
            val nearest = next.nearestBoundary(wanted.end)
            value = ProjectedValue(text, ProjectionSelection.point(nearest.visible))
            canonical = ProjectionSelection.point(nearest.source)
            clamped = true
        }
        work.rewrite(text, value.selection)
        return current.copy(
            projection = next,
            projectedText = text,
            absoluteSelection = canonical,
            caretClamped = clamped,
            publicValue = value,
            queuedValue = value,
        )
    }

    /**
     * Applies a visibility that was deferred during a composition — once. By
     * then it may be the published visibility already (the request was
     * redundant): then, as for any redundant request, nothing changes.
     */
    private fun applyPendingVisibility(
        current: ProjectionSessionState,
        work: Workspace,
    ): ProjectionSessionState {
        val pending = current.pendingVisibility ?: return current
        val requested = VisibleProjection.of(current.projection.bufferIdentity, 0L, 0L, work.source.length, pending)
        if (requested.runs == current.projection.runs) return current.copy(pendingVisibility = null)
        return applyVisibility(current.copy(pendingVisibility = null), requested.visibleRanges(), work)
    }

    /**
     * Ambiguous edit: what the [ProjectionRevealPolicy] names becomes visible,
     * the canonical selection is kept and the command is dropped — the user
     * retries on visible text. No source edit. A policy that would leave the
     * selection hidden is overridden with a full reveal, otherwise the retry
     * could never be accepted.
     */
    private fun revealAndReject(
        current: ProjectionSessionState,
        work: Workspace,
    ): ProjectionSessionState {
        val cleared = current.copy(
            compositionBase = null,
            pendingTransformations = emptyList(),
            pendingVisibility = null,
            revealRejectCount = current.revealRejectCount + 1,
        )
        val selection = cleared.absoluteSelection.coerced(work.source.length)
        val ranges = revealPolicy.rangesToReveal(cleared.projection, selection)
        val revealed = VisibleProjection.of(cleared.projection.bufferIdentity, 0L, 0L, work.source.length, ranges)
        val showsSelection = revealed.toVisibleSelection(selection, cleared.caretAffinity) != null
        return applyVisibility(
            cleared,
            if (showsSelection) ranges else ProjectionRevealPolicy.ALL.rangesToReveal(cleared.projection, selection),
            work,
            selection,
        )
    }

    // ------------------------------------------------------------------
    // Consistency
    // ------------------------------------------------------------------

    /**
     * The source does not match the published projection: the buffer changed
     * without the session being told. Fail closed — drop everything in flight
     * and rebuild the projection from the source of truth, so that no command
     * is ever compiled against text it was not issued for. A deferred
     * visibility is in flight too: its ranges belong to the previous content.
     */
    private fun recover(
        current: ProjectionSessionState,
        work: Workspace,
    ): ProjectionSessionState = applyVisibility(
        current.copy(compositionBase = null, pendingTransformations = emptyList(), pendingVisibility = null),
        current.projection.visibleRanges(),
        work,
        current.absoluteSelection,
    )

    private fun recoverIfSourceChanged(
        current: ProjectionSessionState,
        work: Workspace,
    ): ProjectionSessionState =
        if (work.source.length == current.projection.sourceLength) current else recover(current, work)
}
