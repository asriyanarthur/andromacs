package com.example.andromacs.feature.occur

import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.parser.OccurMatch
import com.example.andromacs.core.parser.SearchHighlightSpan
import com.example.andromacs.feature.buffer.BufferView
import com.example.andromacs.feature.buffer.OccurSnapshot
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM tests of the occur freshness probe (S-041 FR-O6, T-239): a moved
 * mirror revision is legitimate staleness (a save moves it); a mere outline
 * refresh without a revision change must NOT raise the banner; editor
 * edits/save/discard/kill are detected through the dirty flag and the
 * matched-line texts.
 */
class OccurFreshnessTest {

    private fun snapshot(
        view: BufferView,
        revision: Long?,
        line: Int = 1,
        text: String = "body",
    ) = OccurSnapshot(
        sourcePath = "home.org",
        sourceView = view,
        query = "body",
        matches = listOf(OccurMatch(line, text, listOf(SearchHighlightSpan(0, 4)))),
        truncated = false,
        sourceRevision = revision,
    )

    private val cleanBuffer = EditorBuffer.fromText("* Task\nbody\n")
    private val dirtyBuffer = cleanBuffer.withEditableText("* Task\nbody EDIT\n")

    /** Dirty, but the matched line 1 reads exactly as at scan time. */
    private val dirtyElsewhere = cleanBuffer.withEditableText("* Task EDIT\nbody\n")

    // --- outline source: the revision is the truth ---------------------------

    @Test
    fun outline_revisionMoved_isStale() {
        assertTrue(OccurFreshness.isStale(snapshot(BufferView.EDITOR, 5L), currentRevision = 6L, editorBuffer = null))
    }

    @Test
    fun outline_revisionUnchanged_isFresh() {
        // A refreshKey bump without a content change keeps the revision —
        // no false positive (task risk note).
        assertFalse(OccurFreshness.isStale(snapshot(BufferView.EDITOR, 5L), currentRevision = 5L, editorBuffer = null))
    }

    @Test
    fun missingEditor_revisionUnknown_isStale() {
        assertTrue(OccurFreshness.isStale(snapshot(BufferView.EDITOR, 5L), currentRevision = null, editorBuffer = null))
    }

    // --- editor source: clean scan -------------------------------------------

    @Test
    fun editorCleanScan_saveMovesRevision_isStale() {
        assertTrue(OccurFreshness.isStale(snapshot(BufferView.EDITOR, 5L), currentRevision = 6L, editorBuffer = cleanBuffer))
    }

    @Test
    fun editorCleanScan_newEdits_isStale() {
        assertTrue(OccurFreshness.isStale(snapshot(BufferView.EDITOR, 5L), currentRevision = 5L, editorBuffer = dirtyBuffer))
    }

    @Test
    fun editorCleanScan_unchanged_isFresh() {
        assertFalse(OccurFreshness.isStale(snapshot(BufferView.EDITOR, 5L), currentRevision = 5L, editorBuffer = cleanBuffer))
    }

    @Test
    fun editorCleanScan_bufferKilled_sameRevision_isFresh() {
        // A clean kill does not change the file — the results stay valid.
        assertFalse(OccurFreshness.isStale(snapshot(BufferView.EDITOR, 5L), currentRevision = 5L, editorBuffer = null))
    }

    @Test
    fun editorCleanScan_bufferKilled_revisionUnknown_isStale() {
        assertTrue(OccurFreshness.isStale(snapshot(BufferView.EDITOR, 5L), currentRevision = null, editorBuffer = null))
    }

    // --- editor source: dirty scan (revision null) ----------------------------

    @Test
    fun editorDirtyScan_stillDirty_sameLines_isFresh() {
        assertFalse(OccurFreshness.isStale(snapshot(BufferView.EDITOR, null), currentRevision = 5L, editorBuffer = dirtyElsewhere))
    }

    @Test
    fun editorDirtyScan_matchedLineEdited_isStale() {
        val edited = cleanBuffer.withEditableText("* Task\nbody CHANGED\n")
        assertTrue(OccurFreshness.isStale(snapshot(BufferView.EDITOR, null), currentRevision = 5L, editorBuffer = edited))
    }

    @Test
    fun editorDirtyScan_lineShiftedByInsert_isStale() {
        val shifted = cleanBuffer.withEditableText("* Task\ninserted\nbody EDIT\n")
        assertTrue(OccurFreshness.isStale(snapshot(BufferView.EDITOR, null), currentRevision = 5L, editorBuffer = shifted))
    }

    @Test
    fun editorDirtyScan_saved_bufferClean_isStale() {
        assertTrue(OccurFreshness.isStale(snapshot(BufferView.EDITOR, null), currentRevision = 6L, editorBuffer = cleanBuffer))
    }

    @Test
    fun editorDirtyScan_discarded_bufferClean_isStale() {
        // Discard may not move the mirror revision — the dirty flip catches it.
        assertTrue(OccurFreshness.isStale(snapshot(BufferView.EDITOR, null), currentRevision = 5L, editorBuffer = cleanBuffer))
    }

    @Test
    fun editorDirtyScan_bufferKilled_isStale() {
        assertTrue(OccurFreshness.isStale(snapshot(BufferView.EDITOR, null), currentRevision = 5L, editorBuffer = null))
    }

    @Test
    fun editorDirtyScan_partialNarrowing_sameCompleteLine_isFresh() {
        val clean = EditorBuffer.fromText("saved\n")
        val unchanged = clean.withEditableText("rowA* C HIDDEN\n")
        val snapshot = OccurSnapshot(
            sourcePath = "home.org",
            sourceView = BufferView.EDITOR,
            query = "rowA",
            matches = listOf(OccurMatch(0, "rowA", emptyList(), "rowA* C HIDDEN")),
            truncated = false,
            sourceRevision = null,
        )

        assertFalse(OccurFreshness.isStale(snapshot, currentRevision = 5L, editorBuffer = unchanged))

        val hiddenChanged = clean.withEditableText("rowA* C CHANGED\n")
        assertTrue(OccurFreshness.isStale(snapshot, currentRevision = 5L, editorBuffer = hiddenChanged))
    }

    // --- explicit stale flag (S-065 FR-5, T-368) -------------------------------
    //
    // Отказ apply, когда источник недоступен и для перескана: снапшот помечен
    // явным флагом — баннер показывают прежние строки.

    @Test
    fun snapshotMarkedStale_isStale_evenWhenTheRevisionAgrees() {
        val marked = snapshot(BufferView.EDITOR, 5L).copy(stale = true)
        assertTrue(OccurFreshness.isStale(marked, currentRevision = 5L, editorBuffer = null))
        assertTrue(OccurFreshness.isStale(marked, currentRevision = null, editorBuffer = null))
    }

    @Test
    fun snapshotMarkedStale_isStale_evenWhenTheBufferStillReadsTheSame() {
        val marked = snapshot(BufferView.EDITOR, null).copy(stale = true)
        assertTrue(OccurFreshness.isStale(marked, currentRevision = 5L, editorBuffer = dirtyElsewhere))
    }
}