package com.example.andromacs.feature.editor

import androidx.compose.ui.text.TextRange
import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.editor.ProjectionSelection
import com.example.andromacs.core.editor.ProjectedValue
import com.example.andromacs.core.editor.SourceRange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * T-387: [StateVisibleProjectionAdapter] against a stand-in for the owner of
 * the buffer, on the public [androidx.compose.foundation.text.input.TextFieldState]
 * (plain JVM). The commands do what the IME does through the input
 * transformation: the candidate is admitted, the field shows it, the adapter
 * observes the field. Composition needs a real IME and is covered by the
 * instrumented classes.
 */
class StateVisibleProjectionAdapterTest {

    private class FakeHost(initial: String, editCount: Long = 0L) : StateProjectionHost {
        var buffer = EditorBuffer.fromText(initial)

        /** `null` — the whole source, as the view model's ranges follow the buffer. */
        var window: List<SourceRange>? = null
        var fanOut = false
        val applied = mutableListOf<EditorBuffer.RangeEdit>()
        val fanOuts = mutableListOf<Pair<EditorBuffer.RangeEdit, ProjectionSelection>>()
        val reported = mutableListOf<ProjectionSelection>()
        val revealed = mutableListOf<ProjectionSelection>()

        /** `true`: the owner hands out the lazy view, as the view model does for a large file. */
        var lazySource: Boolean = false

        override val source: CharSequence
            get() = if (lazySource) buffer.editableTextView() else buffer.editableText()
        override var editCount: Long = editCount
        override val visibleRanges: List<SourceRange>
            get() = window ?: listOf(SourceRange(0, source.length))
        override var selection: ProjectionSelection = ProjectionSelection.point(0)

        override val lineCount: Int get() = buffer.lineCount

        override fun applySourceEdit(edit: EditorBuffer.RangeEdit) {
            buffer = buffer.replaceRanges(listOf(edit))
            editCount++
            applied += edit
        }

        override val fanOutActive: Boolean get() = fanOut

        override fun applyFanOut(edit: EditorBuffer.RangeEdit, selectionBefore: ProjectionSelection) {
            fanOuts += edit to selectionBefore
            // The batch of a second cursor in front of the master: the source
            // changes where the session cannot know it.
            buffer = buffer.replaceRanges(listOf(EditorBuffer.RangeEdit(0, 0, "!"), edit))
            editCount++
            selection = ProjectionSelection.point(edit.start + edit.replacement.length + 1)
        }

        override fun rangesToReveal(visible: List<SourceRange>, selection: ProjectionSelection): List<SourceRange> {
            revealed += selection
            window = null
            return visibleRanges
        }

        override fun onSelectionChanged(start: Int, end: Int) {
            // As the view model's host: the owner holds what the field reports.
            selection = ProjectionSelection(start, end)
            reported += selection
        }
    }

    private fun point(offset: Int) = ProjectionSelection.point(offset)

    private fun textRange(selection: ProjectionSelection) = TextRange(selection.start, selection.end)

    /** The IME command [transform] builds from what the field shows. */
    private fun StateVisibleProjectionAdapter.command(transform: (ProjectedValue) -> ProjectedValue): Boolean {
        val base = ProjectedValue(text, ProjectionSelection(selection.start, selection.end))
        val candidate = transform(base)
        val admitted = admitCommand(base, candidate)
        if (admitted) {
            state.edit {
                replace(0, length, candidate.text)
                selection = textRange(candidate.selection)
            }
        }
        sync()
        return admitted
    }

    private fun StateVisibleProjectionAdapter.type(inserted: String): Boolean = command { base ->
        ProjectedValue(
            base.text.replaceRange(base.selection.min, base.selection.max, inserted),
            point(base.selection.min + inserted.length),
        )
    }

    /** The IME writes a selection without the transformation (handle drag, `setSelection`). */
    private fun StateVisibleProjectionAdapter.fieldSelects(selection: ProjectionSelection) {
        state.edit { this.selection = textRange(selection) }
        sync()
    }

    // --- input --------------------------------------------------------------

    @Test
    fun `a typed character is one exact source edit`() {
        val host = FakeHost("ab\ncd\n")
        val adapter = StateVisibleProjectionAdapter(host, "buf", host.visibleRanges, point(2))
        assertEquals("ab\ncd\n", adapter.text)
        assertEquals(TextRange(2), adapter.selection)
        assertNull(adapter.composition)

        assertTrue(adapter.type("X"))

        assertEquals("abX\ncd\n", host.source.toString())
        assertEquals(listOf(EditorBuffer.RangeEdit(2, 2, "X")), host.applied)
        assertEquals(1L, host.editCount)
        assertEquals(listOf(point(3)), host.reported)
        assertEquals("abX\ncd\n", adapter.text)
        assertEquals(TextRange(3), adapter.selection)
        assertEquals(point(3), adapter.absoluteSelection)
        assertEquals(0, adapter.reissueCount)
    }

    @Test
    fun `a replacement of the selection and a deletion are exact edits`() {
        val host = FakeHost("ab\ncd\n")
        val adapter = StateVisibleProjectionAdapter(host, "buf", host.visibleRanges, point(1))
        // A drag selects "b\nc".
        assertTrue(adapter.command { ProjectedValue(it.text, ProjectionSelection(1, 4)) })
        assertEquals(listOf(ProjectionSelection(1, 4)), host.reported)
        // Typing replaces the region; Backspace deletes before the caret.
        assertTrue(adapter.command { base -> ProjectedValue(base.text.replaceRange(1, 4, "Q"), point(2)) })
        assertTrue(adapter.command { base -> ProjectedValue(base.text.removeRange(1, 2), point(1)) })
        assertEquals(
            listOf(EditorBuffer.RangeEdit(1, 4, "Q"), EditorBuffer.RangeEdit(1, 2, "")),
            host.applied,
        )
        assertEquals("ad\n", host.source.toString())
    }

    @Test
    fun `a tap moves the selection, is reported and edits nothing`() {
        val host = FakeHost("ab\ncd\n")
        val adapter = StateVisibleProjectionAdapter(host, "buf", host.visibleRanges, point(2))
        assertTrue(adapter.command { ProjectedValue(it.text, point(1)) })
        assertEquals(TextRange(1), adapter.selection)
        assertEquals(point(1), adapter.absoluteSelection)
        assertEquals(listOf(point(1)), host.reported)
        assertTrue(host.applied.isEmpty())
        assertEquals(0L, host.editCount)
    }

    @Test
    fun `the session and the owner keep one edit counter`() {
        val host = FakeHost("ab\ncd\n", editCount = 5L)
        val adapter = StateVisibleProjectionAdapter(host, "buf", host.visibleRanges, point(0))
        adapter.type("x")
        adapter.type("y")
        assertEquals(7L, host.editCount)
        // Equal counters: re-syncing with the owner rebases nothing.
        adapter.syncVm()
        assertEquals(0, adapter.reissueCount)
    }

    @Test
    fun `opening publishes the real canonical selection to the owner`() {
        val host = FakeHost("ab\ncd\n")
        val adapter = StateVisibleProjectionAdapter(host, "buf", host.visibleRanges, point(6))

        adapter.reportSelectionToOwner()

        assertEquals(point(6), adapter.absoluteSelection)
        assertEquals(point(6), host.selection)
        assertEquals(listOf(point(6)), host.reported)
    }

    @Test
    fun `a command consumed by the screen is not admitted`() {
        val host = FakeHost("ab\n")
        val adapter = StateVisibleProjectionAdapter(host, "buf", host.visibleRanges, point(1))
        adapter.commandInterceptor = { base, _ -> base.text == "ab\n" }
        assertFalse(adapter.type("X"))
        assertEquals("ab\n", adapter.text)
        assertTrue(host.applied.isEmpty())
        assertEquals(0, adapter.staleCount)
    }

    // --- journal samples (T-393) --------------------------------------------

    @Test
    fun `one sync in five that applied an edit is sampled`() {
        val host = FakeHost("ab\ncd\n")
        val adapter = StateVisibleProjectionAdapter(host, "buf", host.visibleRanges, point(0))
        val samples = mutableListOf<SyncSample>()
        adapter.syncSampler = { samples += it }

        repeat(7) { adapter.type("x") }

        assertEquals(2, samples.size)
        val first = samples[0]
        assertTrue(first.edited)
        assertFalse(first.composing)
        assertEquals(2, first.documentLines)
        assertEquals(3, first.windowLines)
        assertTrue(first.editNanos >= 0)
        assertTrue(first.durationNanos >= first.editNanos)
    }

    @Test
    fun `a sync that only moved the selection or followed an external edit is not sampled`() {
        val host = FakeHost("ab\ncd\n")
        val adapter = StateVisibleProjectionAdapter(host, "buf", host.visibleRanges, point(0))
        val samples = mutableListOf<SyncSample>()
        adapter.syncSampler = { samples += it }

        repeat(6) { index -> adapter.fieldSelects(point(index)) }
        // An edit outside the field (M-x, undo): the session rebases, no sync runs.
        host.buffer = host.buffer.replaceRanges(listOf(EditorBuffer.RangeEdit(0, 0, "Z")))
        host.editCount++
        adapter.syncVm()

        assertEquals("Zab\ncd\n", adapter.text)
        assertTrue(samples.isEmpty())
    }

    @Test
    fun `a refused command and an echo are not sampled`() {
        val host = FakeHost("abcdef\n")
        val adapter = StateVisibleProjectionAdapter(host, "buf", host.visibleRanges, point(2))
        val samples = mutableListOf<SyncSample>()
        adapter.syncSampler = { samples += it }

        // The echo of a selection the editor has just left.
        adapter.syncVm(point(3))
        assertFalse(adapter.command { ProjectedValue(it.text, point(2)) })
        // A command the screen consumed before admission.
        adapter.commandInterceptor = { base, _ -> base.text.isNotEmpty() }
        assertFalse(adapter.type("X"))
        // A candidate with no live origin is stale; the field did not change.
        assertFalse(adapter.admit(ProjectedValue("abcdef\n", point(3)), ProjectedValue("Xabcdef\n", point(1))))
        adapter.sync()

        assertEquals(0L, host.editCount)
        assertTrue(samples.isEmpty())
    }

    @Test
    fun `the journal sample counts keys and commands since the field was opened`() {
        val host = FakeHost("ab\ncd\n")
        val adapter = StateVisibleProjectionAdapter(host, "buf", host.visibleRanges, point(0))
        val samples = mutableListOf<SyncSample>()
        adapter.syncSampler = { samples += it }

        // Two typing keys reached the field; the screen consumed one command
        // before admission; three were admitted and applied.
        adapter.noteHardwareKey()
        adapter.noteHardwareKey()
        adapter.commandInterceptor = { _, candidate -> candidate.text.startsWith("X") }
        assertFalse(adapter.type("X"))
        adapter.commandInterceptor = null
        repeat(3) { adapter.type("y") }
        // A command based on a value the field does not show: stale.
        assertFalse(adapter.admit(ProjectedValue("yyyab\ncd\n", point(2)), ProjectedValue("Xyyyab\ncd\n", point(1))))
        // An external edit rewrites the field from the buffer.
        host.buffer = host.buffer.replaceRanges(listOf(EditorBuffer.RangeEdit(0, 0, "Z")))
        host.editCount++
        adapter.syncVm()

        assertEquals(InputTotals(keys = 2, commands = 5, stale = 1, rewrites = 1), adapter.inputTotals)
        // The sample is one edit sync in five: the first, with the totals of that moment.
        assertEquals(listOf(InputTotals(keys = 2, commands = 2, stale = 0, rewrites = 0)), samples.map { it.totals })
    }

    @Test
    fun `a command on a lazy source of a packed buffer reads it by lines, never char by char`() {
        val host = FakeHost((0 until 1_100).joinToString("") { "line %04d of a packed buffer\n".format(it) })
        host.lazySource = true
        val adapter = StateVisibleProjectionAdapter(host, "buf", host.visibleRanges, point(5_400))
        val lookupsBefore = EditorBuffer.packedLineLookups.get()

        assertTrue(adapter.type("X"))

        // T-393: the candidate check reads the visible text twice (refusal and
        // proof), a few line lookups per line; char by char it was one lookup
        // per character of the window.
        val lookups = EditorBuffer.packedLineLookups.get() - lookupsBefore
        assertTrue("one command made $lookups line lookups", lookups <= 20_000)
        assertEquals('X', host.buffer.editableTextView()[5_400])
    }

    // --- echo of the IME ----------------------------------------------------

    @Test
    fun `an echo of a selection the editor just left is dropped`() {
        val host = FakeHost("abcdef\n")
        val adapter = StateVisibleProjectionAdapter(host, "buf", host.visibleRanges, point(2))
        adapter.syncVm(point(3))
        assertEquals(TextRange(3), adapter.selection)
        // The IME reconciles with the position before the editor moved it.
        assertFalse(adapter.command { ProjectedValue(it.text, point(2)) })
        assertEquals(TextRange(3), adapter.selection)
        // … or with the position a commit shifted by one.
        adapter.syncVm(point(4))
        assertFalse(adapter.command { ProjectedValue(it.text, point(5)) })
        assertEquals(TextRange(4), adapter.selection)
    }

    @Test
    fun `an echo that bypassed the transformation is put back`() {
        val host = FakeHost("abcdef\n")
        val adapter = StateVisibleProjectionAdapter(host, "buf", host.visibleRanges, point(2))
        adapter.syncVm(point(3))
        adapter.fieldSelects(point(2))
        assertEquals(TextRange(3), adapter.selection)
        assertTrue(host.reported.isEmpty())
    }

    @Test
    fun `a touch forgets the echoes`() {
        val host = FakeHost("abcdef\n")
        val adapter = StateVisibleProjectionAdapter(host, "buf", host.visibleRanges, point(2))
        adapter.syncVm(point(3))
        adapter.forgetEchoes()
        assertTrue(adapter.command { ProjectedValue(it.text, point(2)) })
        assertEquals(TextRange(2), adapter.selection)
        assertEquals(point(2), host.reported.last())
    }

    // --- the owner ----------------------------------------------------------

    @Test
    fun `a programmatic selection is shown and not reported as a user selection`() {
        val host = FakeHost("abcdef\n")
        val adapter = StateVisibleProjectionAdapter(host, "buf", host.visibleRanges, point(2))
        adapter.syncVm(point(4))
        adapter.sync()
        assertEquals(TextRange(4), adapter.selection)
        assertEquals(point(4), adapter.absoluteSelection)
        assertTrue(host.reported.isEmpty())
        assertTrue(host.applied.isEmpty())
    }

    @Test
    fun `an edit inside the window is not followed by a rewrite`() {
        val host = FakeHost("ab\ncd\nef\n")
        val adapter = StateVisibleProjectionAdapter(host, "buf", listOf(SourceRange(0, 3)), point(2))
        adapter.type("X")
        // The owner's window grew with the typed character, as the view model's does.
        host.window = listOf(SourceRange(0, 4))
        adapter.syncVm()
        assertEquals("abX\n", adapter.text)
        assertEquals(0, adapter.reissueCount)
        assertEquals(1, host.applied.size)
    }

    @Test
    fun `a moved window is shown once and the same window again changes nothing`() {
        val host = FakeHost("ab\ncd\nef\n")
        val adapter = StateVisibleProjectionAdapter(host, "buf", listOf(SourceRange(0, 3)), point(1))
        host.window = listOf(SourceRange(3, 6))
        adapter.syncVm()
        assertEquals("cd\n", adapter.text)
        assertEquals(1, adapter.reissueCount)
        adapter.syncVm()
        adapter.sync()
        assertEquals(1, adapter.reissueCount)
        assertTrue(host.applied.isEmpty())
    }

    @Test
    fun `a buffer changed outside the field rebases the field and stales what was in flight`() {
        val host = FakeHost("ab\ncd\n")
        val adapter = StateVisibleProjectionAdapter(host, "buf", host.visibleRanges, point(2))
        val staleBase = ProjectedValue(adapter.text, point(2))
        host.applySourceEdit(EditorBuffer.RangeEdit(0, 0, "new "))
        adapter.syncVm(point(2))
        assertEquals("new ab\ncd\n", adapter.text)
        assertEquals(TextRange(2), adapter.selection)
        // A command issued against the text before the change has no live origin anymore.
        assertFalse(adapter.admitCommand(staleBase, ProjectedValue("abX\ncd\n", point(3))))
        assertTrue(host.applied.size == 1)
    }

    @Test
    fun `a typed edit after a clamped caret is revealed first and dropped`() {
        val host = FakeHost("ab\ncd\nef\n")
        val adapter = StateVisibleProjectionAdapter(host, "buf", listOf(SourceRange(0, 3)), point(1))
        // The owner holds the caret the field opened with.
        host.selection = point(1)
        // The window moves away from the caret: it is clamped to the window edge.
        host.window = listOf(SourceRange(3, 6))
        adapter.syncVm()
        assertEquals("cd\n", adapter.text)
        assertEquals(point(3), adapter.absoluteSelection)
        // Admitted as a live command, refused when it is compiled.
        assertTrue(adapter.type("X"))
        assertEquals(listOf(point(3)), host.revealed)
        assertTrue(host.applied.isEmpty())
        assertEquals(1, adapter.revealRejectCount)
        // The canonical selection was retained (ADR-0027 §6): the reveal
        // shows the caret where it was before the window moved, not the edge
        // it was clamped to.
        assertEquals("ab\ncd\nef\n", adapter.text)
        assertEquals(TextRange(1), adapter.selection)
        assertEquals(point(1), adapter.absoluteSelection)
        assertFalse(adapter.caretClamped)
        // The retry edits the visible text, at that caret.
        assertTrue(adapter.type("X"))
        assertEquals(listOf(EditorBuffer.RangeEdit(1, 1, "X")), host.applied)
    }

    @Test
    fun `a window that comes back over a clamped caret shows the caret, not the edge it was clamped to`() {
        val host = FakeHost("ab\ncd\nef\n")
        val adapter = StateVisibleProjectionAdapter(host, "buf", listOf(SourceRange(0, 3)), point(1))
        host.selection = point(1)
        // The caret at 1 is hidden twice: the canonical selection stays the
        // boundary nearest to it, never drifts to the far edge of a window.
        host.window = listOf(SourceRange(3, 6))
        adapter.syncVm()
        assertEquals(point(3), adapter.absoluteSelection)
        host.window = listOf(SourceRange(6, 9))
        adapter.syncVm()
        assertEquals(point(6), adapter.absoluteSelection)
        assertTrue(adapter.caretClamped)
        host.window = listOf(SourceRange(3, 6))
        adapter.syncVm()
        assertEquals("cd\n", adapter.text)
        assertEquals(point(3), adapter.absoluteSelection)
        // Back over the caret: it is the caret again.
        host.window = listOf(SourceRange(0, 3))
        adapter.syncVm()
        assertEquals("ab\n", adapter.text)
        assertEquals(TextRange(1), adapter.selection)
        assertEquals(point(1), adapter.absoluteSelection)
        assertFalse(adapter.caretClamped)
        assertTrue(host.applied.isEmpty())
    }

    // --- multiple cursors ---------------------------------------------------

    @Test
    fun `with several cursors the edit is fanned out and the field is rebuilt from the buffer`() {
        val host = FakeHost("ab\ncd\n")
        val adapter = StateVisibleProjectionAdapter(host, "buf", host.visibleRanges, point(2))
        host.fanOut = true
        assertTrue(adapter.type("X"))
        assertEquals(listOf(EditorBuffer.RangeEdit(2, 2, "X") to point(2)), host.fanOuts)
        assertTrue(host.applied.isEmpty())
        // The second cursor's character is in the field too.
        assertEquals("!abX\ncd\n", adapter.text)
        assertEquals(TextRange(4), adapter.selection)
        assertTrue(host.reported.isEmpty())
        // Without the other cursors the next character is an ordinary edit.
        host.fanOut = false
        assertTrue(adapter.type("Y"))
        assertEquals(listOf(EditorBuffer.RangeEdit(4, 4, "Y")), host.applied)
        assertEquals("!abXY\ncd\n", host.source.toString())
    }

    // --- nothing to do ------------------------------------------------------

    @Test
    fun `observing an unchanged field does nothing`() {
        val host = FakeHost("ab\n")
        val adapter = StateVisibleProjectionAdapter(host, "buf", host.visibleRanges, point(1))
        repeat(5) { adapter.sync() }
        assertEquals(0, adapter.reissueCount)
        assertTrue(host.reported.isEmpty())
    }

    @Test
    fun `finishing or cancelling without a composition leaves the field alone`() {
        val host = FakeHost("ab\n")
        val adapter = StateVisibleProjectionAdapter(host, "buf", host.visibleRanges, point(1))
        adapter.finishComposition()
        adapter.cancelComposition()
        assertEquals("ab\n", adapter.text)
        assertEquals(TextRange(1), adapter.selection)
        assertEquals(0, adapter.reissueCount)
    }
}
