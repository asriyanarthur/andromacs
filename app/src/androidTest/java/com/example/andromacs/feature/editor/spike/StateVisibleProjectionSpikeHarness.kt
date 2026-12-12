package com.example.andromacs.feature.editor.spike

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp

internal const val STATE_PROJECTION_SPIKE_TAG = "state-visible-projection-spike-field"

private data class StateObservedValue(
    val value: StateSpikeValue,
    val composition: TextRange?,
)

private data class PendingStateTransformation(
    val issued: StateSpikeToken,
    val base: StateSpikeValue,
    val candidate: StateSpikeValue,
    val originalComposition: TextRange?,
)

/**
 * Full test-only State projection adapter. InputTransformation proves live public origin;
 * source compilation happens in the public-state observer where composition is readable.
 */
internal class StateVisibleProjectionSpikeController(
    initialSource: String,
    initialRanges: List<Pair<Int, Int>> = listOf(0 to initialSource.length),
) {
    var source: String = initialSource
        private set
    var editCount: Int = 0
        private set
    var dirty: Boolean = false
        private set
    var undoCount: Int = 0
        private set
    var rejectCount: Int = 0
        private set
    var revealCount: Int = 0
        private set
    var staleCount: Int = 0
        private set
    var contentReissueCount: Int = 0
        private set
    var pendingVisibility: List<Pair<Int, Int>>? = null
        private set
    var jointAffinity: SpikeAffinity = SpikeAffinity.START

    var projection: SpikeProjection by mutableStateOf(projectionFor(source, initialRanges))
        private set
    val state = TextFieldState(projection.visibleText, TextRange.Zero)
    val scrollState = ScrollState(0)
    var absoluteSelection: TextRange by mutableStateOf(TextRange.Zero)
        private set
    var layoutResult: TextLayoutResult? by mutableStateOf(null)

    private var currentToken = StateSpikeToken(editCount = 0, projectionVersion = 0)
    private var publicValue = StateSpikeValue(state.text.toString(), state.selection)
    private var queuedValue = publicValue
    private var previousComposition: TextRange? = null
    private var compositionBase: SpikeProjection? = null
    private var compositionBaseValue: StateSpikeValue? = null
    private var compositionToken: StateSpikeToken? = null
    private var selectionClampedByVisibility = false
    private val pendingTransformations = mutableListOf<PendingStateTransformation>()

    val traces = mutableListOf<StateSpikeTrace>()
    val callbackLog = mutableListOf<String>()
    val compositionObservationLog = mutableListOf<TextRange?>()

    val inputTransformation = InputTransformation {
        val base = StateSpikeValue(originalText.toString(), originalSelection)
        val candidate = StateSpikeValue(asCharSequence().toString(), selection)
        callbackLog += "baseLen=${base.text.length} candidateLen=${candidate.text.length} selection=${candidate.selection}"
        // The actual previous value chains same-frame commands without a captured Compose lambda.
        if (base != queuedValue) {
            record(
                StateSpikeCandidate(INVALID_STATE_TOKEN, base, candidate),
                StateSpikeDecision.RejectStale,
                StateSpikePublicOrigin.INPUT_TRANSFORMATION,
            )
            revertAllChanges()
        } else {
            pendingTransformations += PendingStateTransformation(
                currentToken,
                base,
                candidate,
                state.composition,
            )
            queuedValue = candidate
        }
    }

    val visibleText: String get() = projection.visibleText
    val projectionVersion: Int get() = currentToken.projectionVersion

    fun selectVisible(selection: TextRange, affinity: SpikeAffinity = jointAffinity) {
        selectionClampedByVisibility = false
        jointAffinity = affinity
        state.edit { this.selection = selection }
        syncPublicState()
    }

    fun precomputeCandidate(replacement: String): StateSpikeCandidate {
        val value = StateSpikeValue(state.text.toString(), state.selection)
        val selection = value.selection
        val text = value.text.replaceRange(selection.min, selection.max, replacement)
        return StateSpikeCandidate(
            issued = currentToken,
            base = value,
            candidate = StateSpikeValue(text, TextRange(selection.min + replacement.length)),
        )
    }

    fun deliverPrecomputed(precomputed: StateSpikeCandidate): StateSpikeDecision {
        // Only InputTransformation is a live user origin. An externally delivered value is stale
        // even when its text/token shape is identical to a legitimate candidate.
        return record(precomputed, StateSpikeDecision.RejectStale)
    }

    /** Observer for public State; safe after each IME command and under snapshotFlow conflation. */
    fun syncPublicState() {
        val observed = StateObservedValue(
            StateSpikeValue(state.text.toString(), state.selection),
            state.composition,
        )
        if (observed.composition != previousComposition) {
            compositionObservationLog += observed.composition
        }
        val pending = pendingTransformations.toList()
        pendingTransformations.clear()
        if (pending.isNotEmpty() && observed.value.text != queuedValue.text) {
            staleCount++
            reissueCurrentProjection()
            previousComposition = observed.composition
            return
        }

        if (observed.composition != null) {
            observeComposition(pending, observed.value)
        } else {
            observeWithoutComposition(pending, observed.value)
        }
        previousComposition = observed.composition
    }

    private fun observeComposition(pending: List<PendingStateTransformation>, observed: StateSpikeValue) {
        if (!prepareCompositionBase(pending)) return
        if (compositionToken != currentToken) {
            reissueCurrentProjection()
            return
        }
        publicValue = observed
        queuedValue = observed
        // Composition is deliberately tentative: no source/dirty/undo/projection reissue.
    }

    /** Compiles ordinary prefix commands, then anchors one atomic composing suffix. */
    private fun prepareCompositionBase(pending: List<PendingStateTransformation>): Boolean {
        if (compositionBase != null) return true
        if (pending.isEmpty()) {
            if (publicValue.text != projection.visibleText) {
                reissueCurrentProjection()
                return false
            }
            compositionBase = projection
            compositionBaseValue = publicValue
            compositionToken = currentToken
            return true
        }
        val firstComposingOriginal = pending.indexOfFirst { it.originalComposition != null }
        val sessionStart = when {
            firstComposingOriginal > 0 -> firstComposingOriginal - 1
            firstComposingOriginal == 0 -> -1
            else -> pending.lastIndex // observer sees composition after this candidate
        }
        val first = pending.first()
        if (sessionStart < 0 || first.issued != currentToken) {
            rejectPendingAsStale(first)
            return false
        }
        for (index in 0 until sessionStart) {
            val item = pending[index]
            if (item.base != publicValue || item.base.text != projection.visibleText) {
                rejectPendingAsStale(item)
                return false
            }
            val decision = compileVisibleEdit(projection, item.base, item.candidate, item.issued)
            if (decision == StateSpikeDecision.RevealReject) return false
            if (decision != StateSpikeDecision.Accept) {
                reissueCurrentProjection()
                return false
            }
            publicValue = item.candidate
            absoluteSelection = toAbsoluteSelection(item.candidate.selection, projection)
        }
        val sessionBase = if (sessionStart == 0) {
            pending[0].base
        } else {
            pending[sessionStart - 1].candidate
        }
        if (sessionBase != pending[sessionStart].base || sessionBase.text != projection.visibleText) {
            rejectPendingAsStale(first)
            return false
        }
        compositionBase = projection
        compositionBaseValue = sessionBase
        compositionToken = currentToken
        return true
    }

    private fun rejectPendingAsStale(item: PendingStateTransformation) {
        record(
            StateSpikeCandidate(item.issued, item.base, item.candidate),
            StateSpikeDecision.RejectStale,
            StateSpikePublicOrigin.INPUT_TRANSFORMATION,
        )
        reissueCurrentProjection()
    }

    private fun observeWithoutComposition(pending: List<PendingStateTransformation>, observed: StateSpikeValue) {
        if (compositionBase == null && pending.any { it.originalComposition != null } &&
            !prepareCompositionBase(pending)
        ) {
            return
        }
        val composingBase = compositionBase
        if (composingBase != null) {
            val baseValue = compositionBaseValue!!
            val issued = compositionToken!!
            val versionBefore = currentToken.projectionVersion
            compositionBase = null
            compositionBaseValue = null
            compositionToken = null
            val decision = compileVisibleEdit(composingBase, baseValue, observed, issued)
            if (decision == StateSpikeDecision.Accept && currentToken.projectionVersion == versionBefore) {
                // finish/cancel with no net text is still a terminal projection generation.
                bumpProjectionVersion()
                publicValue = observed
                absoluteSelection = toAbsoluteSelection(observed.selection, projection)
            }
            if (decision != StateSpikeDecision.RevealReject) {
                publicValue = observed
                queuedValue = observed
                absoluteSelection = toAbsoluteSelection(observed.selection, projection)
            }
            applyPendingVisibility()
            return
        }

        var rejected = false
        if (pending.isEmpty()) {
            if (observed.text != projection.visibleText) {
                staleCount++
                reissueCurrentProjection()
                return
            }
            publicValue = observed
            queuedValue = observed
            absoluteSelection = toAbsoluteSelection(observed.selection, projection)
            return
        }

        // Only the first queued token is compared to the external generation. Later live
        // commands legitimately carry the first token after an accepted same-frame edit;
        // their base/projection equality below chains them to that accepted value.
        val first = pending.first()
        if (first.issued != currentToken) {
            record(
                StateSpikeCandidate(first.issued, first.base, first.candidate),
                StateSpikeDecision.RejectStale,
                StateSpikePublicOrigin.INPUT_TRANSFORMATION,
            )
            reissueCurrentProjection()
            return
        }

        for (item in pending) {
            if (item.base != publicValue || item.base.text != projection.visibleText) {
                record(
                    StateSpikeCandidate(item.issued, item.base, item.candidate),
                    StateSpikeDecision.RejectStale,
                    StateSpikePublicOrigin.INPUT_TRANSFORMATION,
                )
                rejected = true
                break
            }
            val decision = compileVisibleEdit(projection, item.base, item.candidate, item.issued)
            if (decision != StateSpikeDecision.Accept) {
                rejected = true
                break
            }
            publicValue = item.candidate
            absoluteSelection = toAbsoluteSelection(item.candidate.selection, projection)
        }
        if (!rejected) {
            check(observed.text == projection.visibleText) {
                "Accepted State value diverged from projection"
            }
            publicValue = observed
            queuedValue = observed
            absoluteSelection = toAbsoluteSelection(observed.selection, projection)
        }
    }

    private fun compileVisibleEdit(
        base: SpikeProjection,
        baseValue: StateSpikeValue,
        candidate: StateSpikeValue,
        issued: StateSpikeToken,
    ): StateSpikeDecision {
        val candidateData = StateSpikeCandidate(issued, baseValue, candidate)
        if (base != projection || baseValue.text != base.visibleText || source != base.source) {
            return record(
                candidateData,
                StateSpikeDecision.RejectStale,
                StateSpikePublicOrigin.INPUT_TRANSFORMATION,
            )
        }
        val oldText = base.visibleText
        val newText = candidate.text
        if (oldText == newText) {
            selectionClampedByVisibility = false
            absoluteSelection = toAbsoluteSelection(candidate.selection, base)
            return record(candidateData, StateSpikeDecision.Accept, StateSpikePublicOrigin.INPUT_TRANSFORMATION)
        }
        if (selectionClampedByVisibility && baseValue.selection.collapsed) {
            // The previous view-only reissue hid the logical caret. Do not redirect the next
            // IME command to an unrelated fold edge: reveal and require an explicit retry.
            return revealAndReject(candidateData)
        }
        val previousSelection = baseValue.selection
        if (!previousSelection.collapsed) {
            val selected = toAbsoluteSelection(previousSelection, base)
            if (selectionCrossesHidden(base, selected)) return revealAndReject(candidateData)
        }
        val prefix = oldText.commonPrefixWith(newText).length
        val maxSuffix = minOf(oldText.length, newText.length) - prefix
        val suffix = oldText.commonSuffixWith(newText).length.coerceAtMost(maxSuffix)
        val oldStart = prefix
        val oldEnd = oldText.length - suffix
        val replacement = newText.substring(prefix, newText.length - suffix)
        val crossesRuns = oldStart != oldEnd && base.runs.none { run ->
            oldStart >= run.visibleStart && oldEnd <= run.visibleEndExclusive
        }
        val collapsedAtJoint = previousSelection.collapsed &&
            base.containsInternalVisibleJoint(previousSelection.start)
        val selectedJoint = !previousSelection.collapsed && (
            base.containsInternalVisibleJoint(oldStart) || base.containsInternalVisibleJoint(oldEnd)
            )
        if (oldStart != oldEnd && (crossesRuns || collapsedAtJoint || selectedJoint)) {
            return revealAndReject(candidateData)
        }
        val editedRun: SpikeSourceRun
        val sourceStart: Int
        val sourceEnd: Int
        if (oldStart == oldEnd) {
            // Only insertion uses explicit joint affinity to choose a side.
            editedRun = base.sourceRunAtVisible(oldStart, jointAffinity)
                ?: return revealAndReject(candidateData)
            sourceStart = base.visibleToSource(oldStart, jointAffinity)
                ?: return revealAndReject(candidateData)
            sourceEnd = sourceStart
        } else {
            // A non-empty diff belongs to its containing run. Insertion-only END affinity
            // must never redirect Backspace at the next run's start into hidden source.
            editedRun = base.runs.singleOrNull { run ->
                oldStart >= run.visibleStart && oldEnd <= run.visibleEndExclusive
            } ?: return revealAndReject(candidateData)
            sourceStart = editedRun.sourceStart + (oldStart - editedRun.visibleStart)
            sourceEnd = editedRun.sourceStart + (oldEnd - editedRun.visibleStart)
            if (sourceEnd < sourceStart || sourceEnd - sourceStart != oldEnd - oldStart) {
                return revealAndReject(candidateData)
            }
        }
        val newSource = source.replaceRange(sourceStart, sourceEnd, replacement)
        val delta = replacement.length - (oldEnd - oldStart)
        val newRanges = base.runs.map { run ->
            when {
                run.sourceStart == editedRun.sourceStart ->
                    run.sourceStart to run.sourceEndExclusive + delta
                run.sourceStart >= editedRun.sourceEndExclusive ->
                    run.sourceStart + delta to run.sourceEndExclusive + delta
                else -> run.sourceStart to run.sourceEndExclusive
            }
        }
        val nextToken = StateSpikeToken(
            editCount = editCount + 1,
            projectionVersion = currentToken.projectionVersion + 1,
        )
        val nextProjection = projectionFor(
            newSource,
            newRanges,
            editCount = nextToken.editCount,
            version = nextToken.projectionVersion,
        )
        check(candidate.text == nextProjection.visibleText)
        // No source/dirty/undo mutation is allowed before every mapping/projection guard passes.
        source = newSource
        editCount = nextToken.editCount
        dirty = true
        undoCount++
        currentToken = nextToken
        projection = nextProjection
        absoluteSelection = toAbsoluteSelection(candidate.selection, projection)
        contentReissueCount++
        pendingVisibility = pendingVisibility?.map { range ->
            remapPendingBoundary(range.first, SpikeAffinity.START, sourceStart, sourceEnd, delta) to
                remapPendingBoundary(range.second, SpikeAffinity.END, sourceStart, sourceEnd, delta)
        }
        return record(candidateData, StateSpikeDecision.Accept, StateSpikePublicOrigin.INPUT_TRANSFORMATION)
    }

    private fun revealAndReject(candidate: StateSpikeCandidate): StateSpikeDecision {
        rejectCount++
        revealCount++
        compositionBase = null
        compositionBaseValue = null
        compositionToken = null
        pendingTransformations.clear()
        pendingVisibility = null
        selectionClampedByVisibility = false
        val nextVersion = currentToken.projectionVersion + 1
        currentToken = currentToken.copy(projectionVersion = nextVersion)
        projection = projectionFor(source, listOf(0 to source.length), version = nextVersion)
        val selection = TextRange(
            absoluteSelection.start.coerceIn(0, source.length),
            absoluteSelection.end.coerceIn(0, source.length),
        )
        state.edit {
            replace(0, length, source)
            this.selection = selection
        }
        publicValue = StateSpikeValue(source, selection)
        queuedValue = publicValue
        absoluteSelection = selection
        return record(candidate, StateSpikeDecision.RevealReject, StateSpikePublicOrigin.INPUT_TRANSFORMATION)
    }

    fun requestVisibility(ranges: List<Pair<Int, Int>>) {
        if (state.composition != null || compositionBase != null) {
            pendingVisibility = ranges
            return
        }
        replaceVisibility(ranges)
    }

    fun revealRangeForTest(range: Pair<Int, Int>) {
        val merged = (projection.runs.map { it.sourceStart to it.sourceEndExclusive } + range)
            .sortedBy { it.first }
            .fold(mutableListOf<Pair<Int, Int>>()) { acc, next ->
                val previous = acc.lastOrNull()
                if (previous != null && next.first <= previous.second) {
                    acc[acc.lastIndex] = previous.first to maxOf(previous.second, next.second)
                } else {
                    acc += next
                }
                acc
            }
        replaceVisibility(merged)
    }

    fun revealAllForTest() = replaceVisibility(listOf(0 to source.length))

    fun cancelComposition() {
        if (compositionBase == null && state.composition != null) syncPublicState()
        val base = compositionBase ?: return
        val baseValue = compositionBaseValue ?: return
        pendingTransformations.clear()
        compositionBase = null
        compositionBaseValue = null
        compositionToken = null
        currentToken = currentToken.copy(projectionVersion = currentToken.projectionVersion + 1)
        projection = base.copy(version = currentToken.projectionVersion)
        state.edit {
            replace(0, length, baseValue.text)
            selection = baseValue.selection
        }
        publicValue = baseValue
        queuedValue = baseValue
        absoluteSelection = toAbsoluteSelection(baseValue.selection, projection)
        previousComposition = null
        applyPendingVisibility()
    }

    private fun replaceVisibility(ranges: List<Pair<Int, Int>>) {
        check(state.composition == null && compositionBase == null) {
            "Visibility reissue during composition must be deferred"
        }
        val absolute = absoluteSelection
        currentToken = currentToken.copy(projectionVersion = currentToken.projectionVersion + 1)
        projection = projectionFor(source, ranges, version = currentToken.projectionVersion)
        val reversed = absolute.start > absolute.end
        val startAffinity = when {
            absolute.collapsed -> jointAffinity
            reversed -> SpikeAffinity.END
            else -> SpikeAffinity.START
        }
        val endAffinity = when {
            absolute.collapsed -> jointAffinity
            reversed -> SpikeAffinity.START
            else -> SpikeAffinity.END
        }
        val visibleStart = projection.sourceToVisible(absolute.start, startAffinity)
        val visibleEnd = projection.sourceToVisible(absolute.end, endAffinity)
        val selection = if (visibleStart != null && visibleEnd != null) {
            selectionClampedByVisibility = false
            TextRange(visibleStart, visibleEnd)
        } else {
            var nearestSource = projection.runs.firstOrNull()?.sourceStart ?: 0
            var nearestVisible = 0
            var nearestDistance = Int.MAX_VALUE
            projection.runs.forEach { run ->
                listOf(
                    Triple(run.sourceStart, run.visibleStart, kotlin.math.abs(run.sourceStart - absolute.start)),
                    Triple(
                        run.sourceEndExclusive,
                        run.visibleEndExclusive,
                        kotlin.math.abs(run.sourceEndExclusive - absolute.start),
                    ),
                ).forEach { candidate ->
                    if (candidate.third < nearestDistance) {
                        nearestSource = candidate.first
                        nearestVisible = candidate.second
                        nearestDistance = candidate.third
                    }
                }
            }
            absoluteSelection = TextRange(nearestSource)
            selectionClampedByVisibility = true
            TextRange(nearestVisible)
        }
        state.edit {
            replace(0, length, projection.visibleText)
            this.selection = selection
        }
        publicValue = StateSpikeValue(state.text.toString(), state.selection)
        queuedValue = publicValue
        absoluteSelection = toAbsoluteSelection(selection, projection)
        previousComposition = null
    }

    private fun reissueCurrentProjection() {
        val absolute = absoluteSelection
        val previousFieldSelection = state.selection
        val reversed = absolute.start > absolute.end
        val startAffinity = when {
            absolute.collapsed -> jointAffinity
            reversed -> SpikeAffinity.END
            else -> SpikeAffinity.START
        }
        val endAffinity = when {
            absolute.collapsed -> jointAffinity
            reversed -> SpikeAffinity.START
            else -> SpikeAffinity.END
        }
        state.edit {
            replace(0, length, projection.visibleText)
            val start = projection.sourceToVisible(absolute.start, startAffinity)
                ?: previousFieldSelection.start.coerceIn(0, length)
            val end = projection.sourceToVisible(absolute.end, endAffinity)
                ?: previousFieldSelection.end.coerceIn(0, length)
            this.selection = TextRange(start, end)
        }
        publicValue = StateSpikeValue(state.text.toString(), state.selection)
        queuedValue = publicValue
        absoluteSelection = toAbsoluteSelection(state.selection, projection)
        previousComposition = null
    }

    private fun applyPendingVisibility() {
        val pending = pendingVisibility ?: return
        pendingVisibility = null
        replaceVisibility(pending)
    }

    private fun bumpProjectionVersion() {
        currentToken = currentToken.copy(projectionVersion = currentToken.projectionVersion + 1)
        projection = projection.copy(version = currentToken.projectionVersion)
    }

    private fun record(
        candidate: StateSpikeCandidate,
        decision: StateSpikeDecision,
        origin: StateSpikePublicOrigin = StateSpikePublicOrigin.EXTERNAL_OBSERVER,
    ): StateSpikeDecision {
        traces += StateSpikeTrace(
            issued = candidate.issued,
            current = currentToken,
            origin = origin,
            base = candidate.base,
            candidate = candidate.candidate,
            decision = decision,
        )
        when (decision) {
            StateSpikeDecision.Accept -> Unit
            StateSpikeDecision.RejectStale -> staleCount++
            StateSpikeDecision.RevealReject -> Unit
        }
        return decision
    }

    private fun toAbsoluteSelection(
        selection: TextRange,
        from: SpikeProjection,
    ): TextRange {
        if (!selection.collapsed) {
            val min = from.visibleToSource(selection.min, SpikeAffinity.START) ?: absoluteSelection.min
            val max = from.visibleToSource(selection.max, SpikeAffinity.END) ?: absoluteSelection.max
            return if (selection.start > selection.end) TextRange(max, min) else TextRange(min, max)
        }
        val point = from.visibleToSource(selection.start, jointAffinity) ?: absoluteSelection.start
        return TextRange(point)
    }

    private fun selectionCrossesHidden(base: SpikeProjection, selection: TextRange): Boolean {
        val min = minOf(selection.start, selection.end)
        val max = maxOf(selection.start, selection.end)
        return base.runs.none { min >= it.sourceStart && max <= it.sourceEndExclusive }
    }

    private fun remapPendingBoundary(
        offset: Int,
        affinity: SpikeAffinity,
        editStart: Int,
        oldEditEnd: Int,
        delta: Int,
    ): Int = when {
        offset < editStart -> offset
        offset > oldEditEnd -> offset + delta
        editStart == oldEditEnd -> if (affinity == SpikeAffinity.START) offset else offset + delta
        offset == editStart -> editStart
        offset == oldEditEnd -> oldEditEnd + delta
        affinity == SpikeAffinity.END -> oldEditEnd + delta
        else -> editStart
    }

    private fun projectionFor(
        text: String,
        ranges: List<Pair<Int, Int>>,
        editCount: Int = this.editCount,
        version: Int = 0,
    ): SpikeProjection {
        var visible = 0
        val runs = ranges.sortedBy { it.first }.map { range ->
            require(range.first >= 0 && range.second >= range.first && range.second <= text.length)
            SpikeSourceRun(range.first, range.second, visible).also {
                visible += range.second - range.first
            }
        }
        return SpikeProjection("state-spike-buffer", editCount, version, text, runs)
    }

    private companion object {
        val INVALID_STATE_TOKEN = StateSpikeToken("invalid", -1, -1)
    }
}

@Composable
internal fun StateVisibleProjectionSpikeContent(controller: StateVisibleProjectionSpikeController) {
    LaunchedEffect(controller) {
        snapshotFlow {
            StateObservedValue(
                StateSpikeValue(controller.state.text.toString(), controller.state.selection),
                controller.state.composition,
            )
        }.collect { controller.syncPublicState() }
    }
    Box(modifier = Modifier.fillMaxWidth().height(240.dp)) {
        BasicTextField(
            state = controller.state,
            inputTransformation = controller.inputTransformation,
            scrollState = controller.scrollState,
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = true),
            modifier = Modifier
                .fillMaxWidth()
                .height(220.dp)
                .testTag(STATE_PROJECTION_SPIKE_TAG),
            onTextLayout = { layout -> layout()?.let { controller.layoutResult = it } },
        )
        if (controller.projection.runs.size > 1 || controller.projection.visibleText.length < controller.source.length) {
            Box(
                modifier = Modifier.drawBehind {
                    drawCircle(Color.Gray, radius = 2.dp.toPx(), center = Offset(8.dp.toPx(), 8.dp.toPx()))
                    drawCircle(Color.Gray, radius = 2.dp.toPx(), center = Offset(14.dp.toPx(), 8.dp.toPx()))
                    drawCircle(Color.Gray, radius = 2.dp.toPx(), center = Offset(20.dp.toPx(), 8.dp.toPx()))
                },
            )
        }
    }
}
