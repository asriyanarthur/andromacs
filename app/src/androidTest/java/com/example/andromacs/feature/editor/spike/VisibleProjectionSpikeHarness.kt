package com.example.andromacs.feature.editor.spike

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp

internal const val PROJECTION_SPIKE_TAG = "visible-projection-spike-field"

internal enum class SpikeAffinity { START, END }

internal data class SpikeSourceRun(
    val sourceStart: Int,
    val sourceEndExclusive: Int,
    val visibleStart: Int,
) {
    val sourceLength: Int get() = sourceEndExclusive - sourceStart
    val visibleEndExclusive: Int get() = visibleStart + sourceLength
}

internal data class SpikeProjection(
    val bufferIdentity: String = "spike-buffer",
    val editCount: Int,
    val version: Int,
    val source: String,
    val runs: List<SpikeSourceRun>,
) {
    val visibleText: String = buildString {
        runs.forEach { append(source.substring(it.sourceStart, it.sourceEndExclusive)) }
    }

    fun sourceRunAtVisible(offset: Int, affinity: SpikeAffinity): SpikeSourceRun? {
        runs.forEachIndexed { index, run ->
            if (offset == run.visibleStart) {
                if (index == 0 || affinity == SpikeAffinity.START) return run
                return runs[index - 1]
            }
            if (offset in run.visibleStart until run.visibleEndExclusive) return run
        }
        return runs.lastOrNull()?.takeIf { offset == it.visibleEndExclusive }
    }

    fun visibleToSource(offset: Int, affinity: SpikeAffinity): Int? {
        if (offset !in 0..visibleText.length) return null
        val run = sourceRunAtVisible(offset, affinity) ?: return null
        return run.sourceStart + (offset - run.visibleStart)
    }

    fun sourceToVisible(offset: Int, affinity: SpikeAffinity): Int? {
        if (offset !in 0..source.length) return null
        runs.forEachIndexed { index, run ->
            if (offset == run.sourceStart) {
                if (index == 0 || affinity == SpikeAffinity.START) return run.visibleStart
                return runs[index - 1].visibleEndExclusive
            }
            if (offset == run.sourceEndExclusive) {
                if (affinity == SpikeAffinity.END || index == runs.lastIndex) {
                    return run.visibleEndExclusive
                }
            }
            if (offset in run.sourceStart until run.sourceEndExclusive) {
                return run.visibleStart + offset - run.sourceStart
            }
        }
        return runs.lastOrNull()?.takeIf { offset == it.sourceEndExclusive }?.visibleEndExclusive
    }

    fun containsInternalVisibleJoint(offset: Int): Boolean =
        runs.dropLast(1).any { offset == it.visibleEndExclusive }
}

internal class VisibleProjectionSpikeController(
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
    val callbackLog = mutableListOf<String>()

    private var compositionBase: SpikeProjection? = null
    private var compositionBaseField: TextFieldValue? = null

    var projection: SpikeProjection by mutableStateOf(projectionFor(source, initialRanges))
        private set
    var field: TextFieldValue by mutableStateOf(TextFieldValue(projection.visibleText, TextRange.Zero))
        private set
    var absoluteSelection: TextRange by mutableStateOf(TextRange.Zero)
        private set
    var layoutResult: TextLayoutResult? by mutableStateOf(null)

    fun selectVisible(selection: TextRange, affinity: SpikeAffinity = jointAffinity) {
        jointAffinity = affinity
        field = TextFieldValue(field.text, selection, field.composition)
        absoluteSelection = toAbsoluteSelection(selection, affinity)
    }

    fun onFieldChange(candidate: TextFieldValue) =
        onVersionedFieldChange(projection.bufferIdentity, editCount, projection.version, candidate)

    fun onVersionedFieldChange(
        identity: String,
        expectedEditCount: Int,
        expectedProjectionVersion: Int,
        candidate: TextFieldValue,
    ) {
        callbackLog += "edit=$expectedEditCount/version=$expectedProjectionVersion len=${candidate.text.length} selection=${candidate.selection} composition=${candidate.composition}"
        if (identity != projection.bufferIdentity || expectedEditCount != editCount ||
            expectedProjectionVersion != projection.version
        ) {
            staleCount++
            return
        }
        if (candidate.selection.start !in 0..candidate.text.length ||
            candidate.selection.end !in 0..candidate.text.length
        ) return

        val composingBase = compositionBase
        if (candidate.composition != null) {
            if (composingBase == null) {
                compositionBase = projection
                compositionBaseField = field
            }
            field = candidate
            return
        }
        if (candidate.text == field.text && composingBase == null) {
            field = candidate
            absoluteSelection = toAbsoluteSelection(candidate.selection, jointAffinity)
            return
        }

        val base = composingBase ?: projection
        val previousSelection = compositionBaseField?.selection ?: field.selection
        if (!previousSelection.collapsed) {
            val selected = toAbsoluteSelection(previousSelection, jointAffinity, base)
            if (selectionCrossesHidden(base, selected)) {
                revealAndReject(candidate.selection)
                return
            }
        }
        compileEdit(base, candidate, previousSelection)
    }

    fun cancelComposition() {
        val base = compositionBase ?: return
        val baseField = compositionBaseField ?: return
        val nextVersion = projection.version + 1
        projection = base.copy(version = nextVersion)
        source = base.source
        editCount = base.editCount
        field = TextFieldValue(baseField.text, baseField.selection)
        absoluteSelection = toAbsoluteSelection(baseField.selection, jointAffinity)
        compositionBase = null
        compositionBaseField = null
        applyPendingVisibility()
    }

    fun requestVisibility(ranges: List<Pair<Int, Int>>) {
        if (field.composition != null) {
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

    fun revealAllForTest() {
        compositionBase = null
        compositionBaseField = null
        pendingVisibility = null
        val nextVersion = projection.version + 1
        projection = projectionFor(source, listOf(0 to source.length), version = nextVersion)
        field = TextFieldValue(source, absoluteSelection)
    }

    private fun compileEdit(base: SpikeProjection, candidate: TextFieldValue, previousSelection: TextRange) {
        val oldText = base.visibleText
        val newText = candidate.text
        if (oldText == newText) {
            // Terminal finish/cancel invalidates this IME projection even without text edit.
            projection = projection.copy(version = projection.version + 1)
            field = TextFieldValue(newText, candidate.selection)
            absoluteSelection = toAbsoluteSelection(candidate.selection, jointAffinity, base)
            compositionBase = null
            compositionBaseField = null
            applyPendingVisibility()
            return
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
        val touchesJoint = oldStart != oldEnd && (crossesRuns || collapsedAtJoint || selectedJoint)
        if (touchesJoint) {
            revealAndReject(candidate.selection)
            return
        }
        val editedRun: SpikeSourceRun
        val sourceStart: Int
        val sourceEnd: Int
        if (oldStart == oldEnd) {
            editedRun = base.sourceRunAtVisible(oldStart, jointAffinity) ?: run {
                revealAndReject(candidate.selection)
                return
            }
            val insertionOffset = base.visibleToSource(oldStart, jointAffinity)
            if (insertionOffset == null) {
                revealAndReject(candidate.selection)
                return
            }
            sourceStart = insertionOffset
            sourceEnd = insertionOffset
        } else {
            editedRun = base.runs.singleOrNull { run ->
                oldStart >= run.visibleStart && oldEnd <= run.visibleEndExclusive
            } ?: run {
                revealAndReject(candidate.selection)
                return
            }
            sourceStart = editedRun.sourceStart + (oldStart - editedRun.visibleStart)
            sourceEnd = editedRun.sourceStart + (oldEnd - editedRun.visibleStart)
            if (sourceEnd < sourceStart || sourceEnd - sourceStart != oldEnd - oldStart) {
                revealAndReject(candidate.selection)
                return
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
        val nextProjection = projectionFor(
            newSource,
            newRanges,
            editCount = editCount + 1,
            version = projection.version + 1,
        )
        check(candidate.text == nextProjection.visibleText)
        source = newSource
        editCount++
        dirty = true
        undoCount++
        compositionBase = null
        compositionBaseField = null
        projection = nextProjection
        field = TextFieldValue(projection.visibleText, candidate.selection)
        absoluteSelection = toAbsoluteSelection(candidate.selection, jointAffinity)
        contentReissueCount++
        pendingVisibility = pendingVisibility?.map { range ->
            remapPendingBoundary(range.first, SpikeAffinity.START, sourceStart, sourceEnd, delta) to
                remapPendingBoundary(range.second, SpikeAffinity.END, sourceStart, sourceEnd, delta)
        }
        applyPendingVisibility()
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

    private fun revealAndReject(requestedSelection: TextRange) {
        rejectCount++
        revealCount++
        compositionBase = null
        compositionBaseField = null
        pendingVisibility = null
        val nextVersion = projection.version + 1
        projection = projectionFor(source, listOf(0 to source.length), version = nextVersion)
        val selection = TextRange(
            absoluteSelection.start.coerceIn(0, source.length),
            absoluteSelection.end.coerceIn(0, source.length),
        )
        field = TextFieldValue(source, selection)
        absoluteSelection = selection
        // requestedSelection belongs to the old projection and is deliberately not reused.
    }

    private fun replaceVisibility(ranges: List<Pair<Int, Int>>) {
        val absolute = absoluteSelection
        val nextVersion = projection.version + 1
        projection = projectionFor(source, ranges, version = nextVersion)
        val visibleStart = projection.sourceToVisible(absolute.start, SpikeAffinity.START)
        val visibleEnd = projection.sourceToVisible(absolute.end, SpikeAffinity.END)
        field = if (visibleStart != null && visibleEnd != null) {
            TextFieldValue(projection.visibleText, TextRange(visibleStart, visibleEnd))
        } else {
            val revealOffset = projection.runs.firstOrNull()?.sourceStart ?: 0
            val visible = projection.sourceToVisible(revealOffset, SpikeAffinity.START) ?: 0
            absoluteSelection = TextRange(revealOffset)
            TextFieldValue(projection.visibleText, TextRange(visible))
        }
    }

    private fun applyPendingVisibility() {
        val pending = pendingVisibility ?: return
        pendingVisibility = null
        replaceVisibility(pending)
    }

    private fun toAbsoluteSelection(
        selection: TextRange,
        affinity: SpikeAffinity,
        from: SpikeProjection = projection,
    ): TextRange {
        if (!selection.collapsed) {
            val min = from.visibleToSource(selection.min, SpikeAffinity.START) ?: absoluteSelection.min
            val max = from.visibleToSource(selection.max, SpikeAffinity.END) ?: absoluteSelection.max
            return if (selection.start > selection.end) TextRange(max, min) else TextRange(min, max)
        }
        val point = from.visibleToSource(selection.start, affinity) ?: absoluteSelection.start
        return TextRange(point)
    }

    private fun selectionCrossesHidden(base: SpikeProjection, selection: TextRange): Boolean {
        val min = minOf(selection.start, selection.end)
        val max = maxOf(selection.start, selection.end)
        return base.runs.none { min >= it.sourceStart && max <= it.sourceEndExclusive }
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
            SpikeSourceRun(range.first, range.second, visible).also { visible += range.second - range.first }
        }
        return SpikeProjection("spike-buffer", editCount, version, text, runs)
    }
}

@Composable
internal fun VisibleProjectionSpikeContent(controller: VisibleProjectionSpikeController) {
    Box(modifier = Modifier.fillMaxWidth().height(240.dp)) {
        val issued = controller.projection
        BasicTextField(
            value = controller.field,
            onValueChange = { candidate ->
                controller.onVersionedFieldChange(
                    issued.bufferIdentity,
                    issued.editCount,
                    issued.version,
                    candidate,
                )
            },
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = true),
            modifier = Modifier
                .fillMaxWidth()
                .height(220.dp)
                .testTag(PROJECTION_SPIKE_TAG),
            onTextLayout = { controller.layoutResult = it },
        )
        if (controller.projection.runs.size > 1 || controller.projection.visibleText.length < controller.source.length) {
            // Decoration only: no semantics and no field/clipboard/IME character.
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
