package com.example.andromacs.feature.editor

import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.editor.ProjectionSelection
import com.example.andromacs.core.editor.SourceRange

/**
 * The [StateProjectionHost] of an [EditorViewModel] (T-387): everything the
 * [StateVisibleProjectionAdapter] needs from the owner of the buffer, with no
 * logic of its own. The view model keeps the buffer, the window, the narrowing
 * and the cursors; the adapter keeps the text field.
 */
class EditorProjectionHost(private val viewModel: EditorViewModel) : StateProjectionHost {

    private val buffer: EditorBuffer?
        get() = (viewModel.state.value as? EditorState.Loaded)?.buffer

    override val source: CharSequence
        get() = buffer?.editableTextView() ?: ""

    override val editCount: Long
        get() = viewModel.editCount

    override val visibleRanges: List<SourceRange>
        get() = viewModel.projectionVisibleRanges()

    override val selection: ProjectionSelection
        get() = viewModel.projectionSelection()

    override val lineCount: Int
        get() = buffer?.lineCount ?: 0

    override fun applySourceEdit(edit: EditorBuffer.RangeEdit) {
        viewModel.onProjectionEdit(edit)
    }

    override val fanOutActive: Boolean
        get() = viewModel.mcState.value.active

    override fun applyFanOut(edit: EditorBuffer.RangeEdit, selectionBefore: ProjectionSelection) {
        viewModel.projectionFanOut(edit, selectionBefore)
    }

    override fun rangesToReveal(visible: List<SourceRange>, selection: ProjectionSelection): List<SourceRange> =
        viewModel.projectionReveal(visible, selection)

    override fun onSelectionChanged(start: Int, end: Int) {
        viewModel.onSelectionChanged(start, end)
    }
}
