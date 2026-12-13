package com.example.andromacs.core.editor

import java.nio.file.Files
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * T-386 AC-2…AC-5 (ADR-0027 §3–§5): the projected-edit compiler and the
 * session between field and source.
 *
 * [Editor] stands in for the owners — the buffer and the field: it applies
 * the effects the session returns, in order, exactly as the adapter of
 * T-387 has to. The scenarios are the JVM-reproducible ones of the T-385
 * spike (the behavioural oracle) with its expected sources, edit counts and
 * selections; the property tests compare every compiled edit with the real
 * [EditorBuffer].
 *
 * Mutation control: exact source strings, `applied` counts and selection
 * offsets catch a deleted hidden byte, an edit that skips a joint, a stale
 * write and a selection that collapses or turns around on a reissue.
 */
class VisibleProjectionEditCompilerTest {

    // ------------------------------------------------------------------
    // Owner double
    // ------------------------------------------------------------------

    /**
     * The buffer and the field. Whatever the session returns is applied in
     * order — [EditorBuffer.replaceRanges] for a source edit, a new value for
     * the field — the way the production adapter does it.
     */
    private class Editor(
        source: String,
        ranges: List<SourceRange>,
        initialSelection: ProjectionSelection = ProjectionSelection.point(0),
        revealPolicy: ProjectionRevealPolicy = ProjectionRevealPolicy.ALL,
        bytes: ByteArray? = null,
    ) {
        var buffer = if (bytes != null) EditorBuffer.fromBytes(bytes) else EditorBuffer.fromText(source)
        val session = ProjectedEditSession("buf", buffer.editableText(), ranges, initialSelection, revealPolicy)

        /** What the field shows; tests may set it directly (tap, `setSelection`). */
        var field = session.fieldValue
        var composing = false

        /** Source edits the session produced, in order — one per undo step. */
        val applied = mutableListOf<EditorBuffer.RangeEdit>()
        val rewrites = mutableListOf<ProjectionEffect.RewriteField>()
        /** How often a source edit serialized the buffer it was called on. */
        var serializedByEdits = 0
            private set
        val source: String get() = buffer.editableText()

        fun apply(effects: List<ProjectionEffect>) {
            for (effect in effects) {
                when (effect) {
                    is ProjectionEffect.ApplySourceEdit -> {
                        val edited = buffer
                        val builds = edited.textBuildCount
                        buffer = edited.replaceRanges(listOf(effect.edit))
                        serializedByEdits += edited.textBuildCount - builds
                        applied += effect.edit
                    }

                    is ProjectionEffect.RewriteField -> {
                        field = ProjectedValue(effect.text, effect.selection)
                        // The rewritten field has no composition anymore.
                        composing = false
                        rewrites += effect
                    }

                    is ProjectionEffect.MoveSelection -> field = ProjectedValue(field.text, effect.selection)
                }
            }
        }

        fun sync() {
            apply(session.observe(field, composing, source))
        }

        /** A command cancels the composition: the field is still composing when the session is told. */
        fun cancelComposition() {
            apply(session.cancelComposition(field, composing, source))
        }

        /** The decision the session took for what [action] made it do. */
        fun decisionOf(action: () -> Unit): ProjectionDecision {
            val edits = applied.size
            val reveals = session.revealRejectCount
            val stales = session.staleCount
            action()
            return when {
                applied.size > edits -> ProjectionDecision.ACCEPT
                session.revealRejectCount > reveals -> ProjectionDecision.REVEAL_REJECT
                session.staleCount > stales -> ProjectionDecision.REJECT_STALE
                else -> ProjectionDecision.ACCEPT
            }
        }

        /**
         * One command of the IME, without the observer: several of them may
         * run in the same frame. Returns whether it was admitted.
         */
        fun queue(text: String, selection: ProjectionSelection, composingAfter: Boolean = composing): ProjectionDecision {
            val candidate = ProjectedValue(text, selection)
            val decision = session.requestLive(field, candidate, composing)
            if (decision == ProjectionDecision.ACCEPT) field = candidate
            composing = composingAfter
            return decision
        }

        /** An IME command followed by the observer: what the session decided. */
        fun propose(text: String, selection: ProjectionSelection, composingAfter: Boolean = composing): ProjectionDecision {
            val admitted = queue(text, selection, composingAfter)
            if (admitted != ProjectionDecision.ACCEPT) return admitted
            return decisionOf { sync() }
        }

        fun type(text: String): ProjectionDecision {
            val selection = field.selection
            return propose(
                field.text.replaceRange(selection.min, selection.max, text),
                ProjectionSelection.point(selection.min + text.length),
            )
        }

        fun select(selection: ProjectionSelection, affinity: ProjectionAffinity = ProjectionAffinity.START) {
            apply(session.select(selection, affinity))
        }

        fun visibility(vararg ranges: SourceRange) {
            apply(session.requestVisibility(ranges.toList(), source, composing))
        }

        /** A view-only reissue that leaves the text as it is: another visibility and back. */
        fun reissue() {
            visibility(SourceRange(0, 7))
            visibility(SourceRange(0, 7), SourceRange(14, 26))
        }

        /** The same reissue, not told about a composition the field still has. */
        fun reissueUntold() {
            apply(session.requestVisibility(listOf(SourceRange(0, 7)), source, composing = false))
            apply(session.requestVisibility(listOf(SourceRange(0, 7), SourceRange(14, 26)), source, composing = false))
        }

        /** A candidate computed now, to be delivered later from outside the live transformation. */
        fun precomputed(replacement: String): ProjectionCandidate {
            val selection = field.selection
            return ProjectionCandidate(
                session.token,
                field,
                ProjectedValue(
                    field.text.replaceRange(selection.min, selection.max, replacement),
                    ProjectionSelection.point(selection.min + replacement.length),
                ),
            )
        }

        fun assertConsistent() {
            assertEquals(source.length, session.projection.sourceLength, "source length")
            assertEquals(session.visibleText, session.projection.visibleText(source), "projection shows its own text")
            assertEquals(session.fieldValue, field, "field == published value")
        }

        fun checkConsistent() {
            check(source.length == session.projection.sourceLength) { "source length" }
            check(session.visibleText == session.projection.visibleText(source)) { "projection shows its own text" }
            check(session.fieldValue == field) { "field == published value" }
        }
    }

    private val secret = "* Head\nSECRET\nbody\n* Tail\n"
    private val shown = "* Head\nbody\n* Tail\n"
    private val folded = listOf(SourceRange(0, 7), SourceRange(14, 26))
    private val accept = ProjectionDecision.ACCEPT
    private val reveal = ProjectionDecision.REVEAL_REJECT
    private val stale = ProjectionDecision.REJECT_STALE

    private fun foldedEditor(revealPolicy: ProjectionRevealPolicy = ProjectionRevealPolicy.ALL) =
        Editor(secret, folded, revealPolicy = revealPolicy)

    private fun point(offset: Int) = ProjectionSelection.point(offset)

    private fun range(start: Int, end: Int) = ProjectionSelection(start, end)

    private fun assertRejected(editor: Editor, sourceBefore: String) {
        assertEquals(sourceBefore, editor.source, "a rejected command must not touch the source")
        assertTrue(editor.applied.isEmpty())
        assertEquals(sourceBefore, editor.field.text, "everything is revealed")
        editor.assertConsistent()
    }

    // ==================================================================
    // AC-2: an ambiguous edit reveals and rejects before any source mutation
    // ==================================================================

    @Test
    fun `replace across a fold joint reveals and rejects without a source mutation`() {
        val editor = foldedEditor()
        editor.select(range(6, 12))
        assertEquals(reveal, editor.type("X"))
        assertRejected(editor, secret)
        assertEquals(1, editor.session.revealRejectCount)
        assertEquals(0, editor.session.token.editCount)
        // The selection is now the canonical range, hidden bytes included.
        assertEquals(range(6, 19), editor.field.selection)
        assertEquals(range(6, 19), editor.session.absoluteSelection)
        assertFalse(editor.session.caretClamped)
    }

    @Test
    fun `the retry after a reveal edits the now visible text`() {
        val editor = foldedEditor()
        editor.select(range(6, 12))
        assertEquals(reveal, editor.type("X"))
        assertEquals(accept, editor.type("Y"))
        assertEquals("* HeadY* Tail\n", editor.source)
        assertEquals(listOf(EditorBuffer.RangeEdit(6, 19, "Y")), editor.applied)
        editor.assertConsistent()
    }

    @Test
    fun `Backspace on a fold joint reveals and rejects before a hidden mutation`() {
        val editor = foldedEditor()
        editor.select(point(7))
        assertEquals(reveal, editor.propose(shown.removeRange(6, 7), point(6)))
        assertRejected(editor, secret)
        assertEquals(1, editor.session.revealRejectCount)
        // START had attached the caret to the next run: the point is 14.
        assertEquals(range(14, 14), editor.field.selection)
    }

    @Test
    fun `Delete on a fold joint reveals and rejects before a hidden mutation`() {
        val editor = foldedEditor()
        editor.select(point(7))
        assertEquals(reveal, editor.propose(shown.removeRange(7, 8), point(7)))
        assertRejected(editor, secret)
        assertEquals(1, editor.session.revealRejectCount)
        assertEquals(range(14, 14), editor.field.selection)
    }

    @Test
    fun `insert on a fold joint uses the explicit START affinity`() {
        val editor = foldedEditor()
        editor.select(point(7), ProjectionAffinity.START)
        assertEquals(accept, editor.type("X"))
        assertEquals("* Head\nSECRET\nXbody\n* Tail\n", editor.source)
        assertEquals(listOf(EditorBuffer.RangeEdit(14, 14, "X")), editor.applied)
        assertEquals("* Head\nXbody\n* Tail\n", editor.field.text)
        assertEquals(range(15, 15), editor.session.absoluteSelection)
        assertEquals(0, editor.session.reissueCount)
        editor.assertConsistent()
    }

    @Test
    fun `insert on a fold joint with END affinity inserts before the hidden run`() {
        val editor = foldedEditor()
        editor.select(point(7), ProjectionAffinity.END)
        assertEquals(accept, editor.type("X"))
        assertEquals("* Head\nXSECRET\nbody\n* Tail\n", editor.source)
        assertEquals(listOf(EditorBuffer.RangeEdit(7, 7, "X")), editor.applied)
        assertEquals("* Head\nXbody\n* Tail\n", editor.field.text)
        assertEquals(range(8, 8), editor.session.absoluteSelection)
        assertEquals(0, editor.session.reissueCount)
        editor.assertConsistent()
    }

    @Test
    fun `a replacement starting on a fold joint is rejected`() {
        val editor = foldedEditor()
        editor.select(range(7, 8))
        assertEquals(reveal, editor.type("X"))
        assertRejected(editor, secret)
        assertEquals(1, editor.session.revealRejectCount)
        assertEquals(range(14, 15), editor.field.selection)
    }

    @Test
    fun `a replacement ending on a fold joint is rejected`() {
        val editor = foldedEditor()
        editor.select(range(6, 7))
        assertEquals(reveal, editor.type("X"))
        assertRejected(editor, secret)
        assertEquals(1, editor.session.revealRejectCount)
        assertEquals(range(6, 7), editor.field.selection)
    }

    @Test
    fun `cut across a fold joint rejects - the paste after the reveal works`() {
        val editor = foldedEditor()
        editor.select(range(6, 12))
        assertEquals(reveal, editor.type(""))
        assertRejected(editor, secret)
        editor.select(point(15))
        assertEquals(accept, editor.type("\nbody\n"))
        assertEquals("* Head\nSECRET\nb\nbody\nody\n* Tail\n", editor.source)
        assertEquals(1, editor.applied.size)
        editor.assertConsistent()
    }

    @Test
    fun `set text across a fold joint is rejected and works after the reveal`() {
        val editor = foldedEditor()
        assertEquals(reveal, editor.propose("replacement", point(11)))
        assertRejected(editor, secret)
        assertEquals(accept, editor.propose("replacement", point(11)))
        assertEquals("replacement", editor.source)
        assertEquals(1, editor.applied.size)
        editor.assertConsistent()
    }

    @Test
    fun `Delete in code points on a fold joint rejects - after an emoji removes only the emoji`() {
        val source = "* Head\nSECRET\n😀body\n"
        val secondRun = source.indexOf("😀")
        val ranges = listOf(SourceRange(0, 7), SourceRange(secondRun, source.length))

        val atJoint = Editor(source, ranges)
        atJoint.select(point(7))
        assertEquals(reveal, atJoint.propose("* Head\nbody\n", point(7)))
        assertRejected(atJoint, source)

        val afterEmoji = Editor(source, ranges)
        afterEmoji.select(point(9))
        assertEquals(accept, afterEmoji.propose("* Head\nbody\n", point(7)))
        assertEquals("* Head\nSECRET\nbody\n", afterEmoji.source)
        assertFalse(afterEmoji.source.contains("😀"))
        assertTrue(afterEmoji.source.contains("SECRET"))
        assertEquals(1, afterEmoji.applied.size)
        afterEmoji.assertConsistent()
    }

    @Test
    fun `each guard names its reason`() {
        val compiler = VisibleProjectionEditCompiler()
        val projection = VisibleProjection.of("buf", 0L, 0L, secret.length, folded)
        fun reason(baseSelection: ProjectionSelection, text: String, caretClamped: Boolean = false): ProjectionRevealReason? {
            val result = compiler.compile(
                projection,
                ProjectedValue(shown, baseSelection),
                ProjectedValue(text, point(0)),
                secret,
                ProjectionAffinity.START,
                caretClamped,
                point(0),
            )
            return (result as? ProjectionCompileResult.Reveal)?.reason
        }
        // The active selection covers hidden bytes.
        assertEquals(ProjectionRevealReason.SELECTION_CROSSES_HIDDEN, reason(range(6, 12), shown.replaceRange(6, 12, "X")))
        // The selection is fine, the changed range is not.
        assertEquals(ProjectionRevealReason.DIFF_CROSSES_RUNS, reason(range(8, 10), shown.replaceRange(6, 12, "X")))
        // A caret on the joint: Backspace cannot choose a side.
        assertEquals(ProjectionRevealReason.CARET_AT_JOINT, reason(point(7), shown.removeRange(6, 7)))
        // A replaced selection that starts or ends on the joint.
        assertEquals(ProjectionRevealReason.DIFF_TOUCHES_JOINT, reason(range(7, 8), shown.removeRange(7, 8)))
        assertEquals(ProjectionRevealReason.DIFF_TOUCHES_JOINT, reason(range(6, 7), shown.removeRange(6, 7)))
        // A caret a visibility change has put somewhere.
        assertEquals(ProjectionRevealReason.CARET_CLAMPED, reason(point(7), shown.removeRange(6, 7), caretClamped = true))
        // An insertion on a joint the selection does not touch (three runs).
        val threeRuns = "aaaa\nHIDDEN\nbbbb\nHIDDEN\ncccc\n"
        val distant = VisibleProjection.of("buf", 0L, 0L, threeRuns.length, listOf(SourceRange(0, 5), SourceRange(12, 17), SourceRange(24, 29)))
        val away = compiler.compile(
            distant,
            ProjectedValue("aaaa\nbbbb\ncccc\n", range(2, 4)),
            ProjectedValue("aaaa\nbbbb\nXcccc\n", point(11)),
            threeRuns,
            ProjectionAffinity.END,
            false,
            point(0),
        )
        assertEquals(ProjectionRevealReason.INSERTION_AWAY_FROM_SELECTION, (away as ProjectionCompileResult.Reveal).reason)
        // The same edits with an unambiguous selection go through.
        assertEquals(null, reason(range(8, 10), shown.removeRange(8, 10)))
        assertEquals(null, reason(point(8), shown.removeRange(7, 8)))
        assertEquals(null, reason(point(7), shown.replaceRange(7, 7, "X")))
    }

    @Test
    fun `deleting a whole run keeps the caret where the run was`() {
        // Last run: its start is the joint, so the first attempt reveals.
        foldedEditor().let { editor ->
            editor.select(range(7, 19))
            assertEquals(reveal, editor.type(""))
            assertEquals(accept, editor.type(""))
            assertEquals("* Head\nSECRET\n", editor.source)
            assertEquals(listOf(EditorBuffer.RangeEdit(14, 26, "")), editor.applied)
            assertEquals("* Head\nSECRET\n", editor.field.text)
            // The caret stays at the end of the heading; after the reveal
            // nothing is hidden, so the next key appends a last line.
            assertEquals(point(14), editor.field.selection)
            assertEquals(ProjectionSelection.point(14), editor.session.absoluteSelection)
            assertEquals(accept, editor.type("Z"))
            assertEquals("* Head\nSECRET\nZ\n", editor.source)
            editor.assertConsistent()
        }
        // First run: it ends on the joint.
        foldedEditor().let { editor ->
            editor.select(range(0, 7))
            assertEquals(reveal, editor.type(""))
            assertEquals(accept, editor.type(""))
            assertEquals("SECRET\nbody\n* Tail\n", editor.source)
            assertEquals(listOf(EditorBuffer.RangeEdit(0, 7, "")), editor.applied)
            assertEquals("SECRET\nbody\n* Tail\n", editor.field.text)
            // After the reveal nothing is hidden: the caret is simply at the start.
            assertEquals(point(0), editor.field.selection)
            assertEquals(ProjectionSelection.point(0), editor.session.absoluteSelection)
            assertEquals(accept, editor.type("Z"))
            assertEquals("ZSECRET\nbody\n* Tail\n", editor.source)
            editor.assertConsistent()
        }
        // The only visible run, between hidden bytes: one caret position is left.
        Editor("hidden\nbody\nhidden\n", listOf(SourceRange(7, 12))).let { editor ->
            editor.select(range(0, 5))
            assertEquals(accept, editor.type(""))
            assertEquals("hidden\nhidden\n", editor.source)
            assertEquals(listOf(EditorBuffer.RangeEdit(7, 12, "")), editor.applied)
            assertEquals("", editor.field.text)
            assertEquals(point(0), editor.field.selection)
            assertEquals(ProjectionSelection.point(7), editor.session.absoluteSelection)
            assertEquals(accept, editor.type("Z"))
            assertEquals("hidden\nZhidden\n", editor.source)
            editor.assertConsistent()
        }
    }

    @Test
    fun `collapsed forward backward selection and Unicode stay inside the run`() {
        val editor = foldedEditor()
        editor.select(point(8))
        assertEquals(accept, editor.type("😀e\u0301א"))
        assertEquals("* Head\nSECRET\nb😀e\u0301אody\n* Tail\n", editor.source)
        assertEquals(1, editor.applied.size)

        editor.select(range(13, 10))
        assertEquals(ProjectionSelection(20, 17), editor.session.absoluteSelection, "a reversed region keeps its direction")
        assertEquals(accept, editor.type("R"))
        assertTrue(editor.source.contains("b😀Rody"), editor.source)
        assertTrue(editor.source.contains("SECRET"))
        assertEquals(2, editor.applied.size)
        editor.assertConsistent()
    }

    @Test
    fun `forward selection inside one run replaces the exact visible source range`() {
        val editor = foldedEditor()
        editor.select(range(8, 11))
        assertEquals(accept, editor.type("R"))
        assertEquals("* Head\nSECRET\nbR\n* Tail\n", editor.source)
        assertEquals("* Head\nbR\n* Tail\n", editor.field.text)
        assertEquals(listOf(EditorBuffer.RangeEdit(15, 18, "R")), editor.applied)
        assertEquals(0, editor.session.revealRejectCount)
        editor.assertConsistent()
    }

    @Test
    fun `Backspace at the second run start after END affinity does not delete hidden source`() {
        val editor = foldedEditor()
        editor.select(point(7), ProjectionAffinity.END)
        editor.select(point(8))
        assertEquals(accept, editor.propose(shown.removeRange(7, 8), point(7)))
        assertEquals("* Head\nSECRET\nody\n* Tail\n", editor.source)
        assertEquals(1, editor.applied.size)
        assertTrue(editor.source.contains("SECRET"))
        editor.assertConsistent()
    }

    @Test
    fun `hardware Backspace inside a run preserves hidden bytes`() {
        val editor = foldedEditor()
        editor.select(point(8))
        assertEquals(accept, editor.propose(shown.removeRange(7, 8), point(7)))
        assertEquals("* Head\nSECRET\nody\n* Tail\n", editor.source)
        assertEquals(1, editor.applied.size)
    }

    @Test
    fun `hardware forward delete inside a run preserves hidden bytes`() {
        val editor = foldedEditor()
        editor.select(point(8))
        assertEquals(accept, editor.propose(shown.removeRange(8, 9), point(8)))
        assertEquals("* Head\nSECRET\nbdy\n* Tail\n", editor.source)
        assertEquals(1, editor.applied.size)
    }

    // ==================================================================
    // Selection
    // ==================================================================

    @Test
    fun `selection mapping forward and backward needs no reissue`() {
        val editor = foldedEditor()
        editor.select(range(7, 12))
        assertEquals(ProjectionSelection(14, 19), editor.session.absoluteSelection)
        editor.select(range(12, 7))
        assertEquals(ProjectionSelection(19, 14), editor.session.absoluteSelection)
        assertEquals(0, editor.session.token.editCount)
        assertEquals(0, editor.session.reissueCount)
        assertTrue(editor.applied.isEmpty())
    }

    @Test
    fun `a visible selection ending on a joint has a canonical range without hidden expansion`() {
        val editor = foldedEditor()
        editor.select(range(0, 7), ProjectionAffinity.START)
        assertEquals(range(0, 7), editor.session.absoluteSelection)
        assertEquals(editor.field.text.substring(0, 7), secret.substring(0, 7))
        editor.select(range(7, 0), ProjectionAffinity.END)
        assertEquals(range(7, 0), editor.session.absoluteSelection)
        assertEquals(editor.field.text.substring(0, 7), secret.substring(0, 7))
    }

    @Test
    fun `canonical copy across a fold joint returns the exact source range and changes nothing`() {
        val editor = foldedEditor()
        editor.select(range(6, 12))
        val token = editor.session.token
        val absolute = editor.session.absoluteSelection
        assertEquals(range(6, 19), absolute)
        // Copy is not an edit: the hidden bytes between the endpoints are included…
        assertEquals("\nSECRET\nbody\n", editor.session.projection.canonicalText(editor.source, absolute))
        // …and nothing changes: not the generation, the selection, the source.
        assertEquals(token, editor.session.token)
        assertEquals(absolute, editor.session.absoluteSelection)
        assertEquals(range(6, 12), editor.field.selection)
        assertTrue(editor.applied.isEmpty())
        assertEquals(0, editor.session.reissueCount)
        assertFalse(editor.field.text.contains("SECRET"))
    }

    @Test
    fun `a same-projection reissue preserves a selection ending at a non-last run end`() {
        val editor = foldedEditor()
        editor.select(range(0, 7), ProjectionAffinity.START)
        editor.reissue()
        assertEquals(2, editor.session.reissueCount)
        assertEquals(range(0, 7), editor.session.absoluteSelection)
        assertEquals(range(0, 7), editor.field.selection)
        assertEquals(0, editor.session.token.editCount)
        editor.select(range(7, 0), ProjectionAffinity.END)
        editor.reissue()
        assertEquals(range(7, 0), editor.session.absoluteSelection)
        assertEquals(range(7, 0), editor.field.selection)
    }

    private fun assertStaleReissuePreservesSelection(selection: ProjectionSelection, affinity: ProjectionAffinity) {
        val editor = foldedEditor()
        editor.select(selection, affinity)
        val beforeAbsolute = editor.session.absoluteSelection
        assertEquals(accept, editor.queue(editor.field.text.replaceRange(selection.min, selection.max, "A"), point(selection.min + 1)))
        // A view-only reissue runs before the observer sees the command.
        editor.reissue()
        assertEquals(stale, editor.decisionOf { editor.sync() })
        assertEquals(secret, editor.source)
        assertTrue(editor.applied.isEmpty())
        assertEquals(selection, editor.field.selection)
        assertEquals(beforeAbsolute, editor.session.absoluteSelection)
        assertEquals(
            editor.field.text.substring(selection.min, selection.max),
            secret.substring(beforeAbsolute.min, beforeAbsolute.max),
        )
        editor.assertConsistent()
    }

    @Test
    fun `a stale reissue preserves a forward selection at a non-last run end`() {
        assertStaleReissuePreservesSelection(range(0, 7), ProjectionAffinity.START)
    }

    @Test
    fun `a stale reissue preserves a reversed selection at a non-last run end`() {
        assertStaleReissuePreservesSelection(range(7, 0), ProjectionAffinity.END)
    }

    @Test
    fun `an edit after a visibility clamp reveals and rejects instead of redirecting the caret`() {
        val editor = foldedEditor()
        editor.select(point(8))
        assertEquals(accept, editor.type("A"))
        val accepted = editor.source
        editor.visibility(SourceRange(0, 7))
        assertEquals("* Head\n", editor.field.text)
        assertEquals(point(7), editor.field.selection)
        assertTrue(editor.session.caretClamped)
        assertEquals(reveal, editor.type("B"))
        assertEquals(accepted, editor.source)
        assertEquals(1, editor.applied.size)
        assertEquals(1, editor.session.revealRejectCount)
        assertFalse(editor.source.contains("AB"))
        editor.assertConsistent()
    }

    @Test
    fun `an explicit selection ends the clamp`() {
        // Chosen by a command…
        val moved = foldedEditor()
        moved.select(point(8))
        moved.visibility(SourceRange(0, 7))
        assertTrue(moved.session.caretClamped)
        moved.select(point(3))
        assertFalse(moved.session.caretClamped)
        assertEquals(accept, moved.type("B"))
        assertEquals("* HBead\nSECRET\nbody\n* Tail\n", moved.source)
        // …or reported by the field itself, as a tap is.
        val tapped = foldedEditor()
        tapped.select(point(8))
        tapped.visibility(SourceRange(0, 7))
        assertTrue(tapped.session.caretClamped)
        tapped.field = ProjectedValue(tapped.field.text, point(3))
        tapped.sync()
        assertFalse(tapped.session.caretClamped)
        assertEquals(accept, tapped.type("B"))
        assertEquals("* HBead\nSECRET\nbody\n* Tail\n", tapped.source)
        // Without one the clamp stays, and the next edit reveals.
        val untouched = foldedEditor()
        untouched.select(point(8))
        untouched.visibility(SourceRange(0, 7))
        untouched.sync()
        assertTrue(untouched.session.caretClamped)
        assertEquals(reveal, untouched.type("B"))
    }

    @Test
    fun `a reveal policy that would hide the selection is overridden`() {
        val hiding = ProjectionRevealPolicy { _, _ -> listOf(SourceRange(0, 1)) }
        val editor = foldedEditor(revealPolicy = hiding)
        editor.select(range(6, 12))
        assertEquals(reveal, editor.type("X"))
        assertEquals(secret, editor.source)
        assertEquals(secret, editor.field.text)
        assertEquals(range(6, 19), editor.field.selection)
        // The retry must be possible.
        assertEquals(accept, editor.type("Y"))
        assertEquals("* HeadY* Tail\n", editor.source)
    }

    @Test
    fun `a reveal policy can keep part of the document hidden`() {
        val upToSelection = ProjectionRevealPolicy { _, selection -> listOf(SourceRange(0, selection.max)) }
        val editor = foldedEditor(revealPolicy = upToSelection)
        editor.select(range(6, 12))
        assertEquals(reveal, editor.type("X"))
        assertEquals(secret, editor.source)
        assertEquals("* Head\nSECRET\nbody\n", editor.field.text)
        assertEquals("* Tail\n", secret.substring(editor.session.projection.runs.last().sourceEnd), "the tail stays hidden")
        assertEquals(range(6, 19), editor.field.selection)
        assertEquals(accept, editor.type("Y"))
        assertEquals("* HeadY* Tail\n", editor.source)
    }

    // ==================================================================
    // AC-3: versions — stale, external, view-only
    // ==================================================================

    @Test
    fun `an externally delivered candidate is always stale`() {
        val editor = foldedEditor()
        editor.select(point(8))
        // Even with the current token and a value that looks live.
        val candidate = editor.precomputed("STALE")
        assertEquals(editor.session.token, candidate.issued)
        assertEquals(stale, editor.session.deliverExternal(candidate))
        assertEquals(secret, editor.source)
        assertEquals(1, editor.session.staleCount)
        assertTrue(editor.applied.isEmpty())
        assertEquals(0, editor.session.token.editCount)
    }

    @Test
    fun `a stale candidate after an accepted edit and a reveal cannot write hidden source`() {
        val editor = foldedEditor()
        editor.select(point(8))
        val late = editor.precomputed("STALE")
        assertEquals(accept, editor.type("A"))
        val accepted = editor.source
        editor.apply(editor.session.revealAll(editor.source))
        assertEquals(stale, editor.session.deliverExternal(late))
        assertEquals(accepted, editor.source)
        assertTrue(editor.source.contains("SECRET"))
        assertEquals(1, editor.session.staleCount)
        assertEquals(1, editor.applied.size)
        editor.assertConsistent()
    }

    @Test
    fun `a pending commit followed by a reissue is rejected before mutation`() {
        val editor = foldedEditor()
        editor.select(point(8))
        assertEquals(accept, editor.queue(shown.replaceRange(8, 8, "A"), point(9)))
        // A view-only reissue runs before the observer.
        editor.reissue()
        assertEquals(stale, editor.decisionOf { editor.sync() })
        assertEquals(secret, editor.source)
        assertTrue(editor.applied.isEmpty())
        assertEquals(shown, editor.field.text)
        assertEquals(0, editor.session.token.editCount)
        editor.assertConsistent()
    }

    @Test
    fun `a queued command of a previous generation is stale even if the field shows its text`() {
        val editor = foldedEditor()
        editor.select(point(8))
        assertEquals(accept, editor.queue(shown.replaceRange(8, 8, "A"), point(9)))
        // View-only reissue before the observer: same text, new generation.
        editor.reissue()
        assertEquals(shown, editor.field.text)
        assertEquals(2L, editor.session.token.projectionVersion)
        // The field shows exactly what the queued command produced…
        editor.field = ProjectedValue(shown.replaceRange(8, 8, "A"), point(9))
        // …but the command was issued for the previous generation.
        assertEquals(stale, editor.decisionOf { editor.sync() })
        assertEquals(secret, editor.source)
        assertTrue(editor.applied.isEmpty())
        assertEquals(shown, editor.field.text)
        editor.assertConsistent()
    }

    @Test
    fun `commands queued around a view-only reissue are stale together`() {
        val editor = foldedEditor()
        editor.select(point(8))
        assertEquals(accept, editor.queue(shown.replaceRange(8, 8, "A"), point(9)))
        // View-only reissue before the observer: the generation moves on…
        editor.reissue()
        // …and a second command, based on the reissued value, is admitted.
        assertEquals(accept, editor.queue(shown.replaceRange(8, 8, "B"), point(9)))
        assertEquals(stale, editor.decisionOf { editor.sync() })
        assertEquals(secret, editor.source)
        assertEquals(shown, editor.field.text)
        assertTrue(editor.applied.isEmpty())
        assertEquals(1, editor.session.staleCount)
        editor.assertConsistent()
    }

    @Test
    fun `text nobody projected is refused and the field is restored`() {
        val editor = foldedEditor()
        editor.field = ProjectedValue(shown + "X", point(shown.length + 1))
        assertEquals(stale, editor.decisionOf { editor.sync() })
        assertEquals(secret, editor.source)
        assertTrue(editor.applied.isEmpty())
        assertEquals(shown, editor.field.text)
        assertEquals(1, editor.rewrites.size)
        editor.assertConsistent()
    }

    @Test
    fun `a malformed live value is refused at admission and changes nothing else`() {
        val editor = foldedEditor()
        editor.select(point(8))
        val before = editor.session.state
        assertEquals(stale, editor.session.requestLive(editor.field, ProjectedValue(shown, point(shown.length + 5)), false))
        assertEquals(before.copy(staleCount = before.staleCount + 1), editor.session.state)
        // Not based on the value the previous live command produced.
        assertEquals(stale, editor.session.requestLive(ProjectedValue(shown, point(3)), ProjectedValue(shown, point(3)), false))
        assertEquals(before.copy(staleCount = before.staleCount + 2), editor.session.state)
        // Nothing was queued: a correct command is still chained.
        assertEquals(accept, editor.type("A"))
        assertEquals("* Head\nSECRET\nbAody\n* Tail\n", editor.source)
    }

    @Test
    fun `fold unfold window shift and hidden reveal are view-only`() {
        val editor = foldedEditor()
        editor.visibility(SourceRange(0, 7))
        editor.visibility(SourceRange(14, 26))
        editor.apply(editor.session.revealAll(editor.source))
        assertEquals(secret, editor.source)
        assertTrue(editor.applied.isEmpty())
        assertEquals(0, editor.session.token.editCount)
        assertTrue(editor.field.text.contains("SECRET"))
        assertEquals(3, editor.session.reissueCount)
        editor.assertConsistent()

        // A selection-only observation follows the caret and writes nothing.
        val moved = foldedEditor()
        moved.select(range(4, 9))
        moved.sync()
        assertEquals(secret, moved.source)
        assertEquals(0, moved.session.token.editCount)
        assertEquals(0, moved.session.reissueCount)
        moved.assertConsistent()
    }

    @Test
    fun `narrowing BEGV and EGV - an edit cannot change the text outside`() {
        val source = "outside\n* N\ninside\noutside\n"
        val begin = source.indexOf("* N")
        val end = source.indexOf("outside\n", begin)
        val narrowed = listOf(SourceRange(begin, end))

        Editor(source, narrowed).let { editor ->
            editor.select(point(4))
            assertEquals(accept, editor.type("X"))
            assertEquals("outside\n* N\nXinside\noutside\n", editor.source)
            assertEquals("* N\nXinside\n", editor.field.text)
            editor.assertConsistent()
        }
        Editor(source, narrowed).let { editor ->
            editor.select(point(0))
            assertEquals(accept, editor.type("X"))
            assertEquals("outside\nX* N\ninside\noutside\n", editor.source)
            editor.select(point(editor.field.text.length), ProjectionAffinity.END)
            assertEquals(accept, editor.type("Y"))
            assertEquals("outside\nX* N\ninside\nYoutside\n", editor.source)
            assertTrue(editor.source.endsWith("outside\n"))
            editor.assertConsistent()
        }
    }

    @Test
    fun `a targeted reveal does not reveal a second hidden range`() {
        val source = "* A\nH1\na\n* B\nH2\nb\n"
        val editor = Editor(source, listOf(SourceRange(0, 4), SourceRange(7, 13), SourceRange(16, 18)))
        assertFalse(editor.field.text.contains("H1"))
        assertFalse(editor.field.text.contains("H2"))
        editor.apply(editor.session.reveal(listOf(SourceRange(4, 7)), editor.source))
        assertEquals(source, editor.source)
        assertTrue(editor.field.text.contains("H1"))
        assertFalse(editor.field.text.contains("H2"))
        assertTrue(editor.applied.isEmpty())
        editor.assertConsistent()
    }

    @Test
    fun `rebase adopts a change made outside the field and drops what was in flight`() {
        val editor = foldedEditor()
        editor.select(point(8))
        assertEquals(accept, editor.queue(shown.replaceRange(8, 8, "A"), point(9)))
        // An Emacs command edited the buffer through the common path: two
        // characters were inserted at the start, the fold moved with them.
        editor.buffer = editor.buffer.replaceRanges(listOf(EditorBuffer.RangeEdit(0, 0, "# ")))
        editor.apply(editor.session.rebase(7L, editor.source, listOf(SourceRange(0, 9), SourceRange(16, 28)), point(16)))
        assertEquals("# " + secret, editor.source)
        assertTrue(editor.applied.isEmpty(), "a rebase is not a source edit")
        assertEquals(7L, editor.session.token.editCount)
        assertEquals(ProjectionSelection.point(16), editor.session.absoluteSelection)
        assertEquals("# * Head\nbody\n* Tail\n", editor.field.text)
        assertEquals(point(9), editor.field.selection)
        // The queued command belonged to the previous content and is gone with it.
        editor.sync()
        assertTrue(editor.applied.isEmpty())
        assertEquals("# " + secret, editor.source)
        assertEquals(0, editor.session.staleCount)
        // Typing continues on the new content: the caret is at the start of `body`.
        assertEquals(accept, editor.type("Z"))
        assertEquals("# * Head\nSECRET\nZbody\n* Tail\n", editor.source)
        assertEquals(1, editor.applied.size)
        editor.assertConsistent()
    }

    // ==================================================================
    // AC-1: bytes — BOM, CRLF, final newline
    // ==================================================================

    @Test
    fun `BOM CRLF and a missing final newline round-trip through the real buffer`() {
        val bytes = "\uFEFF* H\r\nSECRET\r\nbody".toByteArray()
        val lf = EditorBuffer.fromBytes(bytes).editableText()
        val bodyStart = lf.indexOf("body")
        val editor = Editor(lf, listOf(SourceRange(0, 4), SourceRange(bodyStart, lf.length)), bytes = bytes)
        editor.select(point(4), ProjectionAffinity.START)
        assertEquals(accept, editor.type("X"))
        assertEquals(listOf(EditorBuffer.RangeEdit(bodyStart, bodyStart, "X")), editor.applied)
        assertContentEquals("\uFEFF* H\r\nSECRET\r\nXbody".toByteArray(), editor.buffer.toBytes())
        assertTrue(editor.buffer.hadBom)
        assertFalse(editor.buffer.endsWithNewline)
        editor.assertConsistent()
    }

    @Test
    fun `a final newline survives an edit`() {
        val editor = Editor("* H\nS\nb\n", listOf(SourceRange(0, 4), SourceRange(6, 8)))
        editor.select(point(4))
        assertEquals(accept, editor.type("X"))
        assertEquals("* H\nS\nXb\n", editor.source)
        assertContentEquals("* H\nS\nXb\n".toByteArray(), editor.buffer.toBytes())
        assertTrue(editor.buffer.endsWithNewline)
        editor.assertConsistent()
    }

    @Test
    fun `typed CRLF is stored the way the buffer stores it and the field follows`() {
        // LF document: the replacement is normalized like `replaceRanges` does.
        Editor("ab\ncd\n", listOf(SourceRange(0, 6))).let { editor ->
            editor.select(point(2))
            assertEquals(accept, editor.type("X\r\nY"))
            // The edit is in LF coordinates: the replacement is normalized like the buffer stores it.
            assertEquals(listOf(EditorBuffer.RangeEdit(2, 2, "X\nY")), editor.applied)
            assertEquals("abX\nY\ncd\n", editor.source)
            assertContentEquals("abX\nY\ncd\n".toByteArray(), editor.buffer.toBytes())
            // The field is rewritten to the text the projection shows.
            assertEquals("abX\nY\ncd\n", editor.field.text)
            assertEquals(point(5), editor.field.selection)
            assertEquals(1, editor.rewrites.size)
            editor.assertConsistent()
        }
        // CRLF document: new line breaks use the document style, the field stays LF.
        val bytes = "ab\r\ncd\r\n".toByteArray()
        val lf = EditorBuffer.fromBytes(bytes).editableText()
        val editor = Editor(lf, listOf(SourceRange(0, lf.length)), bytes = bytes)
        editor.select(point(2))
        // A line break typed before the break of the first line.
        assertEquals(accept, editor.type("X\n"))
        assertContentEquals("abX\r\n\r\ncd\r\n".toByteArray(), editor.buffer.toBytes())
        assertEquals("abX\n\ncd\n", editor.field.text)
        assertTrue(editor.rewrites.isEmpty())
    }

    @Test
    fun `insert at the end of a document with a final newline opens a new last line`() {
        val editor = Editor("a\n", listOf(SourceRange(0, 2)))
        editor.select(point(2))
        assertEquals(accept, editor.type("X"))
        // `replaceRanges` keeps the final newline after the typed text, as Emacs does.
        assertEquals(listOf(EditorBuffer.RangeEdit(2, 2, "X")), editor.applied)
        assertEquals("a\nX\n", editor.source)
        assertContentEquals("a\nX\n".toByteArray(), editor.buffer.toBytes())
        assertEquals("a\nX\n", editor.field.text)
        assertEquals(point(3), editor.field.selection)
        assertEquals(4, editor.session.projection.sourceLength)
        assertEquals(1, editor.rewrites.size)
        editor.assertConsistent()
    }

    @Test
    fun `deleting the final newline at the virtual end follows the text`() {
        val editor = Editor("a\n", listOf(SourceRange(0, 2)))
        editor.select(point(2))
        assertEquals(accept, editor.propose("a", point(1)))
        assertEquals(listOf(EditorBuffer.RangeEdit(1, 2, "")), editor.applied)
        assertEquals("a", editor.source)
        assertFalse(editor.buffer.endsWithNewline)
        assertTrue(editor.rewrites.isEmpty())
        editor.assertConsistent()
    }

    @Test
    fun `an empty document accepts a visible edit`() {
        val editor = Editor("", listOf(SourceRange.point(0)))
        assertEquals(accept, editor.type("X"))
        assertEquals("X", editor.source)
        assertEquals(listOf(EditorBuffer.RangeEdit(0, 0, "X")), editor.applied)
        editor.assertConsistent()
    }

    @Test
    fun `Enter on an empty document inserts the line break`() {
        val editor = Editor("", listOf(SourceRange.point(0)))
        assertEquals(accept, editor.type("\n"))
        assertEquals("\n", editor.source)
        assertEquals(1, editor.applied.size)
        editor.assertConsistent()
    }

    @Test
    fun `an all-hidden document - an insertion does not skip hidden bytes`() {
        val editor = Editor("SECRET", listOf(SourceRange.point(0)))
        assertEquals(accept, editor.type("X"))
        assertEquals("XSECRET", editor.source)
        assertEquals(listOf(EditorBuffer.RangeEdit(0, 0, "X")), editor.applied)
        editor.assertConsistent()
    }

    // ==================================================================
    // AC-4: composition
    // ==================================================================

    @Test
    fun `composition defers source and visibility until the commit`() {
        val editor = foldedEditor()
        editor.select(point(8))
        editor.propose(shown.replaceRange(8, 8, "e"), point(9), composingAfter = true)
        assertEquals(secret, editor.source)
        assertTrue(editor.session.hasCompositionBase)
        assertEquals("* Head\nbeody\n* Tail\n", editor.field.text)

        editor.visibility(SourceRange(0, 7))
        assertEquals(listOf(SourceRange(0, 7)), editor.session.pendingVisibility)
        assertEquals("* Head\nbeody\n* Tail\n", editor.field.text)

        editor.propose("* Head\nbe\u0301ody\n* Tail\n", point(10), composingAfter = true)
        assertEquals(secret, editor.source)
        assertTrue(editor.applied.isEmpty())

        assertEquals(accept, editor.propose("* Head\nbéody\n* Tail\n", point(9), composingAfter = false))
        assertEquals("* Head\nSECRET\nbéody\n* Tail\n", editor.source)
        assertEquals(1, editor.applied.size)
        assertNull(editor.session.pendingVisibility)
        assertEquals("* Head\n", editor.field.text)
        assertFalse(editor.session.hasCompositionBase)
        editor.assertConsistent()
    }

    @Test
    fun `composition cancel restores the base and applies the deferred visibility without an edit`() {
        val editor = foldedEditor()
        editor.select(point(8))
        editor.propose(shown.replaceRange(8, 8, "draft"), point(13), composingAfter = true)
        assertTrue(editor.session.hasCompositionBase)
        editor.visibility(SourceRange(0, 7))
        assertNotNull(editor.session.pendingVisibility)
        editor.cancelComposition()
        assertEquals(secret, editor.source)
        assertTrue(editor.applied.isEmpty())
        assertNull(editor.session.pendingVisibility)
        assertEquals("* Head\n", editor.field.text)
        assertEquals(0, editor.session.token.editCount)
        editor.assertConsistent()
    }

    @Test
    fun `a cancel without a deferred visibility restores exactly the base value`() {
        val editor = foldedEditor()
        editor.select(point(8))
        val version = editor.session.token.projectionVersion
        editor.propose(shown.replaceRange(8, 8, "draft"), point(13), composingAfter = true)
        editor.cancelComposition()
        assertEquals(ProjectedValue(shown, point(8)), editor.field)
        assertEquals(ProjectionSelection.point(15), editor.session.absoluteSelection)
        assertEquals(version + 1, editor.session.token.projectionVersion)
        assertFalse(editor.composing)
        assertFalse(editor.session.composing)
        assertFalse(editor.session.hasCompositionBase)
        // Cancelling with no session open is a no-op.
        val state = editor.session.state
        assertTrue(editor.session.cancelComposition(editor.field, editor.composing, editor.source).isEmpty())
        assertEquals(state, editor.session.state)
    }

    @Test
    fun `a late candidate after a cancel is rejected without a source mutation`() {
        val editor = foldedEditor()
        editor.select(point(8))
        editor.propose(shown.replaceRange(8, 8, "draft"), point(13), composingAfter = true)
        val late = editor.precomputed("X")
        editor.cancelComposition()
        assertEquals(stale, editor.session.deliverExternal(late))
        assertEquals(secret, editor.source)
        assertTrue(editor.applied.isEmpty())
        assertEquals(1, editor.session.staleCount)
        assertFalse(editor.session.hasCompositionBase)
        // The next live key is accepted.
        assertEquals(accept, editor.type("Z"))
        assertEquals("* Head\nSECRET\nbZody\n* Tail\n", editor.source)
    }

    @Test
    fun `a composing region finished without a net change defers visibility without an edit`() {
        val editor = foldedEditor()
        editor.select(point(8))
        editor.composing = true
        editor.sync()
        assertTrue(editor.session.hasCompositionBase)
        val version = editor.session.token.projectionVersion
        editor.visibility(SourceRange(0, 7))
        assertNotNull(editor.session.pendingVisibility)
        editor.composing = false
        editor.sync()
        assertEquals(secret, editor.source)
        assertTrue(editor.applied.isEmpty())
        assertEquals("* Head\n", editor.field.text)
        assertNull(editor.session.pendingVisibility)
        // No net text is still the end of a generation.
        assertEquals(version + 2, editor.session.token.projectionVersion)
        editor.assertConsistent()
    }

    @Test
    fun `a candidate precomputed before a no-net finish is stale afterwards`() {
        val editor = foldedEditor()
        editor.select(point(8))
        editor.composing = true
        editor.sync()
        val precomputed = editor.precomputed("Z")
        editor.composing = false
        editor.sync()
        assertEquals(stale, editor.session.deliverExternal(precomputed))
        assertEquals(secret, editor.source)
        assertEquals(1, editor.session.staleCount)
        assertTrue(editor.applied.isEmpty())
    }

    @Test
    fun `the next live key after a commit is accepted`() {
        val editor = foldedEditor()
        editor.select(point(8))
        editor.propose(shown.replaceRange(8, 8, "é"), point(10), composingAfter = true)
        assertEquals(accept, editor.propose("* Head\nbéody\n* Tail\n", point(9), composingAfter = false))
        assertEquals("* Head\nSECRET\nbéody\n* Tail\n", editor.source)
        assertEquals(1, editor.applied.size)
        editor.select(point(8))
        assertEquals(accept, editor.type("Z"))
        assertEquals("* Head\nSECRET\nbZéody\n* Tail\n", editor.source)
        assertEquals(2, editor.applied.size)
        assertEquals(0, editor.session.staleCount)
        editor.assertConsistent()
    }

    @Test
    fun `same-frame commits and a selection are both accepted`() {
        val editor = foldedEditor()
        editor.select(point(8))
        assertEquals(accept, editor.queue(shown.replaceRange(8, 8, "A"), point(9)))
        assertEquals(accept, editor.queue(editor.field.text.replaceRange(9, 9, "B"), point(10)))
        // `setSelection` is not a transformation: the field just shows it.
        editor.field = ProjectedValue(editor.field.text, point(8))
        editor.sync()
        assertEquals("* Head\nSECRET\nbABody\n* Tail\n", editor.source)
        assertEquals(point(8), editor.field.selection)
        assertEquals(ProjectionSelection.point(15), editor.session.absoluteSelection)
        assertEquals(2, editor.applied.size)
        assertEquals(0, editor.session.staleCount)
        editor.assertConsistent()
    }

    @Test
    fun `a same-frame composition commit is a single edit and applies the deferred visibility`() {
        val editor = foldedEditor()
        editor.select(point(8))
        editor.queue(shown.replaceRange(8, 8, "e"), point(9), composingAfter = true)
        editor.visibility(SourceRange(0, 7))
        assertNotNull(editor.session.pendingVisibility)
        assertEquals(accept, editor.propose("* Head\nbéody\n* Tail\n", point(9), composingAfter = false))
        assertEquals("* Head\nSECRET\nbéody\n* Tail\n", editor.source)
        assertEquals(1, editor.applied.size)
        assertNull(editor.session.pendingVisibility)
        assertEquals("* Head\n", editor.field.text)

        val bodyStart = editor.source.indexOf("b", 14)
        val tailStart = editor.source.indexOf("* Tail", bodyStart)
        editor.visibility(SourceRange(0, 7), SourceRange(bodyStart, tailStart))
        editor.select(point(8))
        assertEquals(accept, editor.propose("* Head\nbZéody\n", point(9)))
        assertEquals("* Head\nSECRET\nbZéody\n* Tail\n", editor.source)
        assertEquals(2, editor.applied.size)
        editor.assertConsistent()
    }

    @Test
    fun `a direct edit followed in the same frame by a composition commit keeps both logical edits`() {
        val editor = foldedEditor()
        editor.select(point(8))
        assertEquals(accept, editor.queue(shown.replaceRange(8, 8, "A"), point(9)))
        assertEquals(accept, editor.queue("* Head\nbAeody\n* Tail\n", point(10), composingAfter = true))
        assertEquals(accept, editor.propose("* Head\nbAéody\n* Tail\n", point(10), composingAfter = false))
        assertEquals("* Head\nSECRET\nbAéody\n* Tail\n", editor.source)
        assertEquals(2, editor.applied.size)
        assertEquals(0, editor.session.staleCount)
        assertTrue(editor.source.contains("SECRET"))
        editor.assertConsistent()
    }

    @Test
    fun `a direct prefix before an observed composition - the commit keeps two logical edits`() {
        val editor = foldedEditor()
        editor.select(point(8))
        assertEquals(accept, editor.queue(shown.replaceRange(8, 8, "A"), point(9)))
        assertEquals(accept, editor.propose("* Head\nbAeody\n* Tail\n", point(10), composingAfter = true))
        assertEquals("* Head\nSECRET\nbAody\n* Tail\n", editor.source)
        assertEquals(1, editor.applied.size)
        assertTrue(editor.session.hasCompositionBase)
        assertEquals(accept, editor.propose("* Head\nbAéody\n* Tail\n", point(10), composingAfter = false))
        assertEquals("* Head\nSECRET\nbAéody\n* Tail\n", editor.source)
        assertEquals(2, editor.applied.size)
        assertEquals(accept, editor.propose("* Head\nbAéZody\n* Tail\n", point(11)))
        assertEquals("* Head\nSECRET\nbAéZody\n* Tail\n", editor.source)
        assertEquals(3, editor.applied.size)
        assertEquals(0, editor.session.staleCount)
        editor.assertConsistent()
    }

    @Test
    fun `a direct prefix survives the cancel of the composition`() {
        val editor = foldedEditor()
        editor.select(point(8))
        assertEquals(accept, editor.queue(shown.replaceRange(8, 8, "A"), point(9)))
        assertEquals(accept, editor.propose("* Head\nbAdraftody\n* Tail\n", point(14), composingAfter = true))
        assertEquals("* Head\nSECRET\nbAody\n* Tail\n", editor.source)
        assertTrue(editor.session.hasCompositionBase)
        editor.cancelComposition()
        assertEquals("* Head\nSECRET\nbAody\n* Tail\n", editor.source)
        assertEquals("* Head\nbAody\n* Tail\n", editor.field.text)
        assertEquals(point(9), editor.field.selection)
        assertEquals(1, editor.applied.size)
        assertEquals(1L, editor.session.token.editCount)
        assertEquals(accept, editor.type("Z"))
        assertEquals("* Head\nSECRET\nbAZody\n* Tail\n", editor.source)
        assertEquals(2, editor.applied.size)
        editor.assertConsistent()
    }

    @Test
    fun `a cancel before the first observation also cancels`() {
        // The IME composes, the observer has not run yet: the command that
        // cancels finds no anchored session and anchors it first.
        val editor = foldedEditor()
        editor.select(point(8))
        assertEquals(accept, editor.queue(shown.replaceRange(8, 8, "draft"), point(13), composingAfter = true))
        assertFalse(editor.session.hasCompositionBase)
        val version = editor.session.token.projectionVersion
        editor.cancelComposition()
        assertEquals(secret, editor.source)
        assertTrue(editor.applied.isEmpty())
        assertFalse(editor.session.hasCompositionBase)
        assertFalse(editor.composing)
        assertEquals(ProjectedValue(shown, point(8)), editor.field)
        assertEquals(version + 1, editor.session.token.projectionVersion)
        // Nothing of the cancelled text is left for the observer.
        editor.sync()
        assertEquals(secret, editor.source)
        assertTrue(editor.applied.isEmpty())
        editor.assertConsistent()
        assertEquals(accept, editor.type("Z"))
        assertEquals("* Head\nSECRET\nbZody\n* Tail\n", editor.source)
        assertEquals(1, editor.applied.size)

        // A direct prefix of the same frame is committed, the composition
        // after it is not — as when the observer had run in between.
        val sameFrame = foldedEditor()
        sameFrame.select(point(8))
        assertEquals(accept, sameFrame.queue(shown.replaceRange(8, 8, "A"), point(9)))
        assertEquals(accept, sameFrame.queue("* Head\nbAdraftody\n* Tail\n", point(14), composingAfter = true))
        assertFalse(sameFrame.session.hasCompositionBase)
        sameFrame.cancelComposition()
        assertEquals("* Head\nSECRET\nbAody\n* Tail\n", sameFrame.source)
        assertEquals(listOf(EditorBuffer.RangeEdit(15, 15, "A")), sameFrame.applied)
        assertEquals(ProjectedValue("* Head\nbAody\n* Tail\n", point(9)), sameFrame.field)
        assertEquals(1L, sameFrame.session.token.editCount)
        assertFalse(sameFrame.session.hasCompositionBase)
        sameFrame.assertConsistent()
        assertEquals(accept, sameFrame.type("Z"))
        assertEquals("* Head\nSECRET\nbAZody\n* Tail\n", sameFrame.source)
        assertEquals(2, sameFrame.applied.size)
    }

    @Test
    fun `a composition the field ended without a command is committed - not refused as text nobody projected`() {
        // Like the oracle: the text of an open session is not "text nobody
        // projected" once the field stops composing — it is the session's edit.
        val editor = foldedEditor()
        editor.select(point(8))
        editor.propose(shown.replaceRange(8, 8, "e"), point(9), composingAfter = true)
        assertTrue(editor.session.hasCompositionBase)
        editor.composing = false
        editor.sync()
        // The tentative text is final as the field reports it: one edit.
        assertEquals("* Head\nSECRET\nbeody\n* Tail\n", editor.source)
        assertEquals(1, editor.applied.size)
        assertEquals(0, editor.session.staleCount)
        assertFalse(editor.session.hasCompositionBase)
        assertTrue(editor.rewrites.isEmpty())
        editor.assertConsistent()
    }

    @Test
    fun `a cancel after the field stopped composing is exactly an observation - committed text is never discarded`() {
        fun anchored(): Editor = foldedEditor().also { editor ->
            editor.select(point(8))
            editor.propose(shown.replaceRange(8, 8, "e"), point(9), composingAfter = true)
            assertTrue(editor.session.hasCompositionBase)
        }
        fun assertCommittedOnce(observer: Editor, cancel: Editor, source: String) {
            assertEquals(source, observer.source)
            assertEquals(observer.source, cancel.source)
            assertEquals(observer.applied, cancel.applied)
            assertEquals(1, cancel.applied.size)
            assertEquals(observer.session.state, cancel.session.state)
            cancel.assertConsistent()
        }

        // The IME committed; the observer has not seen the end of the session.
        val committed = anchored().also { it.queue("* Head\nbéody\n* Tail\n", point(9), composingAfter = false) }
        val cancelledAfterCommit = anchored().also { it.queue("* Head\nbéody\n* Tail\n", point(9), composingAfter = false) }
        committed.sync()
        cancelledAfterCommit.cancelComposition()
        assertCommittedOnce(committed, cancelledAfterCommit, "* Head\nSECRET\nbéody\n* Tail\n")

        // The composition was ended without a command in between.
        val ended = anchored().also { it.composing = false }
        val cancelledAfterEnd = anchored().also { it.composing = false }
        ended.sync()
        cancelledAfterEnd.cancelComposition()
        assertCommittedOnce(ended, cancelledAfterEnd, "* Head\nSECRET\nbeody\n* Tail\n")
    }

    @Test
    fun `a rewritten field has no composition - the session does not keep one`() {
        // A cancel.
        val cancelled = foldedEditor()
        cancelled.select(point(8))
        cancelled.propose(shown.replaceRange(8, 8, "draft"), point(13), composingAfter = true)
        assertTrue(cancelled.session.composing)
        cancelled.cancelComposition()

        // A rebase while the field was composing.
        val rebased = foldedEditor()
        rebased.select(point(8))
        rebased.composing = true
        rebased.sync()
        assertTrue(rebased.session.composing)
        rebased.apply(rebased.session.rebase(1L, rebased.source, folded, point(8)))

        // A refused observation during the composition.
        val refused = foldedEditor()
        refused.select(point(8))
        refused.propose(shown.replaceRange(8, 8, "draft"), point(13), composingAfter = true)
        assertEquals(accept, refused.queue(shown.replaceRange(8, 8, "draftX"), point(14), composingAfter = true))
        // Text that is not what the queued command produced.
        refused.field = ProjectedValue("* Head\nbYody\n* Tail\n", point(9))
        assertEquals(stale, refused.decisionOf { refused.sync() })

        for (editor in listOf(cancelled, rebased, refused)) {
            assertEquals(shown, editor.field.text)
            assertTrue(editor.applied.isEmpty())
            assertFalse(editor.session.composing)
            assertFalse(editor.session.hasCompositionBase)
            // An explicit selection is not refused for a session that is over.
            editor.select(point(3))
            assertEquals(point(3), editor.field.selection)
            // The next visibility request is applied, not left waiting.
            editor.visibility(SourceRange(0, 7))
            assertEquals("* Head\n", editor.field.text)
            assertNull(editor.session.pendingVisibility)
            editor.assertConsistent()
        }
        assertEquals(0, cancelled.session.staleCount)
        assertEquals(0, rebased.session.staleCount)
        assertEquals(1, refused.session.staleCount)
    }

    @Test
    fun `a deferred visibility is applied when the composition is refused - not left waiting`() {
        // Text that nobody projected arrived during the composition: the
        // composition is over, and with it the wait for the visibility.
        val editor = foldedEditor()
        editor.select(point(8))
        editor.propose(shown.replaceRange(8, 8, "draft"), point(13), composingAfter = true)
        editor.visibility(SourceRange(0, 7))
        assertNotNull(editor.session.pendingVisibility)
        assertEquals(accept, editor.queue(shown.replaceRange(8, 8, "draftX"), point(14), composingAfter = true))
        editor.field = ProjectedValue("* Head\nbYody\n* Tail\n", point(9))
        assertEquals(stale, editor.decisionOf { editor.sync() })
        assertEquals("* Head\n", editor.field.text)
        assertNull(editor.session.pendingVisibility)
        assertFalse(editor.session.hasCompositionBase)
        assertFalse(editor.session.composing)
        assertEquals(1, editor.session.staleCount)
        assertTrue(editor.applied.isEmpty())
        // One instruction for the field, not one per visibility.
        assertEquals(1, editor.rewrites.size)
        assertEquals(secret, editor.source)
        editor.assertConsistent()
    }

    @Test
    fun `a deferred visibility is dropped with a session lost to a changed source - it does not fire later`() {
        val editor = foldedEditor()
        editor.select(point(8))
        editor.propose(shown.replaceRange(8, 8, "draft"), point(13), composingAfter = true)
        editor.visibility(SourceRange(0, 7))
        assertNotNull(editor.session.pendingVisibility)
        // The buffer changed behind the session: everything in flight belonged
        // to the previous content, the request's ranges included.
        editor.buffer = editor.buffer.replaceRanges(listOf(EditorBuffer.RangeEdit(26, 26, "!")))
        assertEquals(stale, editor.decisionOf { editor.sync() })
        assertEquals(secret + "!\n", editor.source)
        assertNull(editor.session.pendingVisibility)
        assertFalse(editor.session.hasCompositionBase)
        assertFalse(editor.session.composing)
        // The published visibility is kept, as after any recovery.
        assertEquals(shown, editor.field.text)
        editor.assertConsistent()
        // An unrelated composition ends: the dropped request does not fire.
        val composingText = editor.field.text.replaceRange(7, 7, "가")
        assertEquals(accept, editor.propose(composingText, point(8), composingAfter = true))
        assertEquals(accept, editor.propose(composingText, point(8), composingAfter = false))
        assertEquals(composingText, editor.field.text)
        assertEquals(listOf(EditorBuffer.RangeEdit(14, 14, "가")), editor.applied)
        assertEquals("* Head\nSECRET\n가body\n* Tail\n!\n", editor.source)
        editor.assertConsistent()
    }

    @Test
    fun `a visibility request is not deferred for a composition the rewritten field no longer has`() {
        val editor = foldedEditor()
        editor.select(point(8))
        editor.propose(shown.replaceRange(8, 8, "draft"), point(13), composingAfter = true)
        editor.visibility(SourceRange(0, 7))
        assertNotNull(editor.session.pendingVisibility)
        // The buffer changed behind the session. The session notices with the
        // next visibility request and puts the field back onto the projection.
        editor.buffer = editor.buffer.replaceRanges(listOf(EditorBuffer.RangeEdit(26, 26, "!")))
        editor.visibility(SourceRange(14, 26))
        assertEquals("body\n* Tail\n", editor.field.text)
        assertNull(editor.session.pendingVisibility)
        assertFalse(editor.session.hasCompositionBase)
        assertFalse(editor.session.composing)
        assertEquals(1, editor.rewrites.size)
        editor.assertConsistent()
    }

    @Test
    fun `a same-frame composition with an empty commit is a cancel without an edit`() {
        val editor = foldedEditor()
        editor.select(point(8))
        editor.queue(shown.replaceRange(8, 8, "draft"), point(13), composingAfter = true)
        editor.visibility(SourceRange(0, 7))
        assertEquals(accept, editor.propose(shown, point(8), composingAfter = false))
        assertEquals(secret, editor.source)
        assertTrue(editor.applied.isEmpty())
        assertEquals(0, editor.session.token.editCount)
        assertNull(editor.session.pendingVisibility)
        assertEquals("* Head\n", editor.field.text)
        editor.assertConsistent()
    }

    @Test
    fun `observer timing does not change the edits`() {
        // The observer runs inside the composition…
        val inside = foldedEditor()
        inside.select(point(8))
        inside.propose(shown.replaceRange(8, 8, "e"), point(9), composingAfter = true)
        inside.propose("* Head\nbe\u0301ody\n* Tail\n", point(10), composingAfter = true)
        assertEquals(accept, inside.propose("* Head\nbéody\n* Tail\n", point(9), composingAfter = false))

        // …or only once, after the session has already ended.
        val once = foldedEditor()
        once.select(point(8))
        once.queue(shown.replaceRange(8, 8, "e"), point(9), composingAfter = true)
        once.queue("* Head\nbe\u0301ody\n* Tail\n", point(10), composingAfter = true)
        assertEquals(accept, once.propose("* Head\nbéody\n* Tail\n", point(9), composingAfter = false))

        assertEquals(once.source, inside.source)
        assertEquals(inside.applied, once.applied)
        assertEquals(inside.session.absoluteSelection, once.session.absoluteSelection)
        assertEquals(1, once.applied.size)
    }

    @Test
    fun `a composing command queued before a reissue is stale at once`() {
        val editor = foldedEditor()
        editor.select(point(8))
        assertEquals(accept, editor.queue(shown.replaceRange(8, 8, "e"), point(9), composingAfter = true))
        // The visibility really changes while the field already composes as
        // far as the IME is concerned, but the session has not been told yet.
        editor.apply(editor.session.requestVisibility(listOf(SourceRange(0, 7)), editor.source, composing = false))
        assertEquals(stale, editor.decisionOf { editor.sync() })
        assertEquals(secret, editor.source)
        assertEquals("* Head\n", editor.field.text)
        assertFalse(editor.session.hasCompositionBase)
        editor.assertConsistent()

        // The same with an observer that is told the field still composes:
        // the command is refused before a session is anchored on it — by its
        // generation alone (the reissue left the caret where it was).
        val composing = foldedEditor()
        composing.select(point(3))
        assertEquals(accept, composing.queue(shown.replaceRange(3, 3, "e"), point(4), composingAfter = true))
        composing.reissueUntold()
        assertEquals(shown, composing.field.text)
        assertEquals(point(3), composing.field.selection)
        composing.composing = true
        assertEquals(stale, composing.decisionOf { composing.sync() })
        assertEquals(secret, composing.source)
        assertEquals(shown, composing.field.text)
        assertFalse(composing.session.hasCompositionBase)
        composing.assertConsistent()
    }

    @Test
    fun `the generation does not move while a composing session is open`() {
        val editor = foldedEditor()
        editor.select(point(8))
        val version = editor.session.token.projectionVersion
        editor.propose(shown.replaceRange(8, 8, "e"), point(9), composingAfter = true)
        val open = editor.session.token
        // Everything that is not input is deferred or closes the session: no
        // path moves the generation under an open session.
        editor.visibility(SourceRange(0, 7))
        editor.apply(editor.session.reveal(listOf(SourceRange(0, 7)), editor.source, composing = true))
        editor.apply(editor.session.revealAll(editor.source, composing = true))
        assertEquals(open, editor.session.token)
        assertTrue(editor.session.hasCompositionBase)
        assertNotNull(editor.session.pendingVisibility)
        // The end of the session is the first thing that moves it.
        editor.propose("* Head\nbéody\n* Tail\n", point(9), composingAfter = false)
        assertTrue(editor.session.token.projectionVersion > version)
        assertEquals("* Head\nSECRET\nbéody\n* Tail\n", editor.source)
    }

    @Test
    fun `a canonical region restored across a fold joint is clamped to its point`() {
        // Restored from history (undo/redo): the mark and the point are on
        // different sides of the hidden bytes, so the field cannot show it.
        // Like the oracle, the caret goes to the point and the next edit reveals.
        for ((restored, canonical) in listOf(ProjectionSelection(7, 14) to 14, ProjectionSelection(14, 7) to 7)) {
            val editor = foldedEditor()
            editor.apply(editor.session.rebase(1L, editor.source, folded, restored))
            // On the joint in the field; in the source on the side of the point.
            assertEquals(point(7), editor.field.selection, "$restored")
            assertEquals(ProjectionSelection.point(canonical), editor.session.absoluteSelection, "$restored")
            assertTrue(editor.session.caretClamped, "$restored")
            assertEquals(reveal, editor.type("X"))
            assertEquals(secret, editor.source)
        }
        // The same endpoints on one side of the joint are shown as they are.
        for (restored in listOf(ProjectionSelection(0, 7), ProjectionSelection(7, 0), ProjectionSelection(14, 19), ProjectionSelection(19, 14))) {
            val editor = foldedEditor()
            editor.apply(editor.session.rebase(1L, editor.source, folded, restored))
            assertEquals(restored, editor.session.absoluteSelection, "$restored")
            assertEquals(editor.session.projection.toVisibleSelection(restored, ProjectionAffinity.START), editor.field.selection, "$restored")
            assertFalse(editor.session.caretClamped, "$restored")
        }
    }

    @Test
    fun `the selection cannot be moved while a composing session is open`() {
        val editor = foldedEditor()
        editor.select(point(8))
        editor.propose(shown.replaceRange(8, 8, "e"), point(9), composingAfter = true)
        val before = editor.session.state
        assertFailsWith<IllegalArgumentException> { editor.session.select(point(3)) }
        assertEquals(before, editor.session.state)
        // Finished first, the move works.
        editor.propose("* Head\nbéody\n* Tail\n", point(9), composingAfter = false)
        editor.select(point(3))
        assertEquals(point(3), editor.field.selection)
    }

    @Test
    fun `a composition active when the first command was issued has no base and is refused`() {
        val editor = foldedEditor()
        editor.composing = true
        // The first queued command already saw a composition the session never anchored.
        assertEquals(accept, editor.queue(shown.replaceRange(8, 8, "x"), point(9), composingAfter = true))
        assertEquals(stale, editor.decisionOf { editor.sync() })
        assertEquals(secret, editor.source)
        assertTrue(editor.applied.isEmpty())
        assertEquals(shown, editor.field.text)
        editor.assertConsistent()
    }

    // ==================================================================
    // AC-5: consistency — nothing is published before it is verified
    // ==================================================================

    @Test
    fun `an exception leaves the state exactly as it was`() {
        val editor = foldedEditor()
        editor.select(point(8))
        val before = editor.session.state
        assertFailsWith<IllegalArgumentException> {
            editor.session.requestVisibility(listOf(SourceRange(5, 3)), editor.source)
        }
        assertEquals(before, editor.session.state)
        assertFailsWith<IllegalArgumentException> { editor.session.select(point(99)) }
        assertEquals(before, editor.session.state)
        assertFailsWith<IllegalArgumentException> { editor.session.select(range(-1, 0)) }
        assertEquals(before, editor.session.state)
        assertFailsWith<IllegalArgumentException> {
            editor.session.rebase(1L, editor.source, listOf(SourceRange(9, 2)), point(0))
        }
        assertEquals(before, editor.session.state)
        // The session still works afterwards.
        assertEquals(accept, editor.type("A"))
        assertEquals("* Head\nSECRET\nbAody\n* Tail\n", editor.source)
    }

    @Test
    fun `a source of another length is refused before anything is compiled`() {
        val editor = foldedEditor()
        editor.select(point(8))
        assertEquals(accept, editor.queue(shown.replaceRange(8, 8, "A"), point(9)))
        val effects = editor.session.observe(editor.field, false, secret + "!")
        // Rebuilt from the source of truth: nothing of the command reached the
        // source, and the visibility is the one that was published.
        assertTrue(effects.none { it is ProjectionEffect.ApplySourceEdit })
        val rewrite = effects.filterIsInstance<ProjectionEffect.RewriteField>().single()
        assertEquals(shown, rewrite.text)
        assertEquals(1, editor.session.staleCount)
        assertEquals(secret.length + 1, editor.session.projection.sourceLength)
        assertEquals(8, editor.session.projection.hiddenLength)
    }

    @Test
    fun `a source that changed behind the session recovers without a mutation`() {
        // Same length, other text: only the next typed key can notice.
        val retyped = foldedEditor()
        retyped.select(point(8))
        retyped.buffer = retyped.buffer.replaceRanges(listOf(EditorBuffer.RangeEdit(1, 2, "!")))
        assertEquals(stale, retyped.type("A"))
        assertEquals("*!Head\nSECRET\nbody\n* Tail\n", retyped.source)
        assertTrue(retyped.applied.isEmpty())
        assertEquals(1, retyped.session.staleCount)
        assertEquals("*!Head\nbody\n* Tail\n", retyped.field.text)
        assertFalse(retyped.source.contains("bAody"))
        retyped.assertConsistent()

        // Another length is noticed by the next observation. At the virtual end
        // `replaceRanges` keeps the final newline after the inserted text.
        val grown = foldedEditor()
        grown.buffer = grown.buffer.replaceRanges(listOf(EditorBuffer.RangeEdit(26, 26, "!")))
        assertEquals(stale, grown.decisionOf { grown.sync() })
        assertEquals(secret + "!\n", grown.source)
        assertTrue(grown.applied.isEmpty())
        // The published visibility is kept: the new last line is not shown.
        assertEquals(shown, grown.field.text)
        assertEquals(9, grown.session.projection.hiddenLength)
        grown.assertConsistent()
    }

    @Test
    fun `a plan cannot be built inconsistently`() {
        val base = VisibleProjection.of("buf", 3L, 7L, secret.length, folded)
        val next = VisibleProjection.of("buf", 4L, 8L, secret.length + 1, listOf(SourceRange(0, 7), SourceRange(14, 27)))
        val edit = EditorBuffer.RangeEdit(14, 14, "X")
        assertEquals(base, ProjectedEditPlan(base, 1, edit, next).base)
        assertEquals(next, ProjectedEditPlan(base, 1, edit, next).projection)

        // The edit must lie inside its run.
        assertFailsWith<IllegalArgumentException> { ProjectedEditPlan(base, 1, EditorBuffer.RangeEdit(7, 7, "X"), next) }
        assertFailsWith<IllegalArgumentException> { ProjectedEditPlan(base, 1, EditorBuffer.RangeEdit(13, 15, "X"), next) }
        assertFailsWith<IllegalArgumentException> { ProjectedEditPlan(base, 2, edit, next) }
        assertFailsWith<IllegalArgumentException> { ProjectedEditPlan(base, -1, edit, next) }
        // The projection must belong to the same buffer…
        assertFailsWith<IllegalArgumentException> {
            ProjectedEditPlan(base, 1, edit, VisibleProjection.of("other", 4L, 8L, next.sourceLength, next.visibleRanges()))
        }
        // …and be its next generation.
        assertFailsWith<IllegalStateException> { ProjectedEditPlan(base, 1, edit, next.withVersions(projectionVersion = 7L)) }
        assertFailsWith<IllegalStateException> { ProjectedEditPlan(base, 1, edit, next.withVersions(editCount = 5L)) }
        // The source must grow exactly by the edit.
        assertFailsWith<IllegalStateException> { ProjectedEditPlan(base, 1, edit, VisibleProjection.of("buf", 4L, 8L, secret.length, folded)) }
        assertFailsWith<IllegalStateException> {
            ProjectedEditPlan(base, 1, edit, VisibleProjection.of("buf", 4L, 8L, secret.length + 3, listOf(SourceRange(0, 7), SourceRange(17, 29))))
        }
        // Hidden bytes must stay hidden.
        assertFailsWith<IllegalStateException> {
            ProjectedEditPlan(base, 1, edit, VisibleProjection.of("buf", 4L, 8L, secret.length + 1, listOf(SourceRange(0, 7), SourceRange(16, 28))))
        }
    }

    // ==================================================================
    // Independent review, round 1 — reproducers
    // ==================================================================

    @Test
    fun `MAJ-1 a composition finished without a new live command commits its text`() {
        val editor = foldedEditor()
        editor.select(point(8))
        assertEquals(accept, editor.propose(shown.replaceRange(8, 8, "가"), point(9), composingAfter = true))
        assertTrue(editor.session.hasCompositionBase)
        assertEquals(secret, editor.source)
        // The IME ends the session (`finishComposingText`): no new command, same text.
        editor.composing = false
        editor.sync()
        assertEquals("* Head\nSECRET\nb가ody\n* Tail\n", editor.source)
        assertEquals(listOf(EditorBuffer.RangeEdit(15, 15, "가")), editor.applied)
        assertEquals("* Head\nb가ody\n* Tail\n", editor.field.text)
        assertEquals(point(9), editor.field.selection)
        assertFalse(editor.session.hasCompositionBase)
        assertEquals(0, editor.session.staleCount)
        // A tap after the commit is an ordinary selection.
        editor.select(point(3))
        assertEquals(point(3), editor.field.selection)
        editor.assertConsistent()
    }

    @Test
    fun `MAJ-1 the end of a composition with a selection change and no text command`() {
        val editor = foldedEditor()
        editor.select(point(8))
        editor.propose(shown.replaceRange(8, 8, "가"), point(9), composingAfter = true)
        // `finishComposingText`, then the caret is put in front of `가`:
        // the selection differs from the tentative value and from the base.
        val composingText = editor.field.text
        assertEquals(point(9), editor.field.selection)
        editor.composing = false
        editor.field = ProjectedValue(composingText, point(8))
        editor.sync()
        assertEquals("* Head\nSECRET\nb가ody\n* Tail\n", editor.source)
        assertEquals(1, editor.applied.size)
        assertEquals(ProjectionSelection.point(15), editor.session.absoluteSelection)
        assertEquals(point(8), editor.field.selection)
        editor.assertConsistent()
    }

    @Test
    fun `MAJ-2 a live command that does not move the caret keeps the clamp`() {
        val editor = foldedEditor()
        editor.select(point(8))
        assertEquals(accept, editor.type("A"))
        val accepted = editor.source
        editor.visibility(SourceRange(0, 7))
        assertEquals(point(7), editor.field.selection)
        assertTrue(editor.session.caretClamped)

        // An IME command that changes nothing: `setSelection` to the same place, an echo.
        assertEquals(accept, editor.queue(editor.field.text, point(7)))
        editor.sync()
        assertTrue(editor.session.caretClamped, "nobody chose this position")

        assertEquals(reveal, editor.type("B"))
        assertEquals(accepted, editor.source)
        assertEquals(1, editor.applied.size)
        assertEquals(1, editor.session.revealRejectCount)
    }

    @Test
    fun `MAJ-2 a moved selection ends the clamp - a live setSelection is a chosen position`() {
        val editor = foldedEditor()
        editor.select(point(8))
        assertEquals(accept, editor.type("A"))
        editor.visibility(SourceRange(0, 7))
        assertTrue(editor.session.caretClamped)
        assertEquals(accept, editor.queue(editor.field.text, point(3)))
        editor.sync()
        assertFalse(editor.session.caretClamped)
        assertEquals(ProjectionSelection.point(3), editor.session.absoluteSelection)
        assertEquals(accept, editor.type("B"))
        assertEquals("* HBead\nSECRET\nbAody\n* Tail\n", editor.source)
        assertEquals(2, editor.applied.size)
        editor.assertConsistent()
    }

    @Test
    fun `MAJ-2 a no-op observation keeps the clamp and the canonical point`() {
        val editor = foldedEditor()
        editor.select(point(8))
        assertEquals(accept, editor.type("A"))
        editor.visibility(SourceRange(0, 7))
        assertTrue(editor.session.caretClamped)
        val canonical = editor.session.absoluteSelection
        repeat(3) { editor.sync() }
        assertTrue(editor.session.caretClamped)
        assertEquals(canonical, editor.session.absoluteSelection)
        assertEquals(reveal, editor.type("B"))
    }

    @Test
    fun `MAJ-2 a composition without a net change keeps the clamp`() {
        val editor = foldedEditor()
        editor.select(point(8))
        assertEquals(accept, editor.type("A"))
        val accepted = editor.source
        editor.visibility(SourceRange(0, 7))
        assertTrue(editor.session.caretClamped)
        // `setComposingRegion`, then `finishComposingText`: no text change at all.
        assertEquals(accept, editor.propose(editor.field.text, point(7), composingAfter = true))
        assertTrue(editor.session.hasCompositionBase)
        assertEquals(accept, editor.propose(editor.field.text, point(7), composingAfter = false))
        assertFalse(editor.session.hasCompositionBase)
        assertTrue(editor.session.caretClamped)
        assertEquals(reveal, editor.type("B"))
        assertEquals(accepted, editor.source)
        assertEquals(1, editor.applied.size)
    }

    @Test
    fun `MAJ-3 a replaced selection on a fold joint inserts on the side of the selection`() {
        // The selection "Head\n" lies in the first run and ends on the joint
        // (visible 7). The IME replaces it by itself plus a new line: for the
        // texts that is an insertion on the joint.
        val editor = foldedEditor()
        editor.select(range(2, 7))
        assertEquals(range(2, 7), editor.session.absoluteSelection)
        assertEquals(accept, editor.propose(shown.replaceRange(7, 7, "- item\n"), point(14)))
        // The new line goes under the heading, before the folded body.
        assertEquals("* Head\n- item\nSECRET\nbody\n* Tail\n", editor.source)
        assertEquals(listOf(EditorBuffer.RangeEdit(7, 7, "- item\n")), editor.applied)
        assertEquals(point(14), editor.field.selection)
        editor.assertConsistent()

        // Mirror image: "body\n" lies in the second run and starts on the joint;
        // the caret there was attached to the end of the heading.
        val mirrored = foldedEditor()
        mirrored.select(range(7, 12), ProjectionAffinity.END)
        assertEquals(ProjectionSelection(14, 19), mirrored.session.absoluteSelection)
        assertEquals(accept, mirrored.type("Xbody\n"))
        assertEquals("* Head\nSECRET\nXbody\n* Tail\n", mirrored.source)
        assertEquals(listOf(EditorBuffer.RangeEdit(14, 14, "X")), mirrored.applied)
        mirrored.assertConsistent()
    }

    @Test
    fun `MAJ-3 an insertion on a joint takes the side of the run the selection lies in`() {
        // The selection "Hea" lies in the first run; the joint at its end is
        // adjacent to it — whichever side the caret itself was attached to.
        val adjacent = foldedEditor()
        adjacent.select(range(2, 5), ProjectionAffinity.START)
        assertEquals(accept, adjacent.propose(shown.replaceRange(7, 7, "X"), point(8)))
        assertEquals("* Head\nXSECRET\nbody\n* Tail\n", adjacent.source)
        adjacent.assertConsistent()

        // Three runs: the selection is in the first; an insertion on the
        // joint between the second and the third touches neither end of it —
        // there is no side to take, so it is revealed.
        val source = "aaaa\nHIDDEN\nbbbb\nHIDDEN\ncccc\n"
        val far = Editor(source, listOf(SourceRange(0, 5), SourceRange(12, 17), SourceRange(24, 29)))
        far.select(range(2, 4), ProjectionAffinity.END)
        assertEquals(reveal, far.propose("aaaa\nbbbb\nXcccc\n", point(11)))
        assertEquals(source, far.source)
        assertEquals(1, far.session.revealRejectCount)
        assertTrue(far.applied.isEmpty())
        far.assertConsistent()
    }

    @Test
    fun `MIN-1 a selection-only command inside one frame does not cut the chain`() {
        val editor = foldedEditor()
        editor.select(point(8))
        // One IME batch: `setSelection`, then `commitText`.
        assertEquals(accept, editor.queue(shown, point(9)))
        assertEquals(accept, editor.queue(shown.replaceRange(9, 9, "Z"), point(10)))
        editor.sync()
        assertEquals("* Head\nSECRET\nboZdy\n* Tail\n", editor.source)
        assertEquals(1, editor.applied.size)
        assertEquals(0, editor.session.staleCount)
        editor.assertConsistent()
    }

    @Test
    fun `MIN-2 a visibility deferred by the composing flag alone is applied when composing ends`() {
        val editor = foldedEditor()
        editor.select(point(8))
        // The adapter reports an active composition before the session has anchored one…
        editor.composing = true
        editor.visibility(SourceRange(14, 26))
        assertEquals(listOf(SourceRange(14, 26)), editor.session.pendingVisibility)
        // …and it ends without any text change.
        editor.composing = false
        editor.sync()
        assertNull(editor.session.pendingVisibility)
        assertEquals("body\n* Tail\n", editor.field.text)
        editor.assertConsistent()
    }

    @Test
    fun `MIN-2 an immediate visibility request replaces a deferred one`() {
        val editor = foldedEditor()
        editor.composing = true
        editor.visibility(SourceRange(0, 7))
        assertNotNull(editor.session.pendingVisibility)
        editor.composing = false
        editor.visibility(SourceRange(14, 26))
        assertNull(editor.session.pendingVisibility)
        assertEquals("body\n* Tail\n", editor.field.text)
        editor.sync()
        assertEquals("body\n* Tail\n", editor.field.text)
        editor.assertConsistent()
    }

    @Test
    fun `MIN-3 inserting at the virtual end keeps the final line break whatever the buffer form`() {
        // The line API leaves a trailing empty line without an ending: the same
        // bytes as a terminated previous line.
        val phantom = EditorBuffer.fromText("a").insertLine(1, "")
        assertEquals("a\n", phantom.editableText())
        assertFalse(phantom.endsWithNewline)
        val canonical = EditorBuffer.fromText("a\n")
        val edit = EditorBuffer.RangeEdit(2, 2, "X")
        assertEquals("a\nX\n", canonical.replaceRanges(listOf(edit)).editableText())
        assertEquals("a\nX\n", phantom.replaceRanges(listOf(edit)).editableText())
        assertContentEquals("a\nX\n".toByteArray(), phantom.replaceRanges(listOf(edit)).toBytes())

        // …and the session's prediction holds for a buffer of that shape.
        val editor = Editor("a\n", listOf(SourceRange(0, 2)), bytes = phantom.toBytes())
        editor.buffer = phantom
        editor.select(point(2))
        assertEquals(accept, editor.type("X"))
        assertEquals("a\nX\n", editor.source)
        editor.assertConsistent()
    }

    @Test
    fun `MIN-4 text that no live command produced is refused during a composition too`() {
        // The field shows a value no admitted command produced — before the
        // session is anchored…
        val unanchored = foldedEditor()
        unanchored.select(point(8))
        unanchored.composing = true
        unanchored.field = ProjectedValue(shown.replaceRange(8, 8, "ZZZ"), point(11))
        assertEquals(stale, unanchored.decisionOf { unanchored.sync() })
        assertEquals(shown, unanchored.field.text)
        assertFalse(unanchored.session.hasCompositionBase)
        assertTrue(unanchored.applied.isEmpty())
        unanchored.assertConsistent()

        // …and in the middle of an open one.
        val open = foldedEditor()
        open.select(point(8))
        open.propose(shown.replaceRange(8, 8, "e"), point(9), composingAfter = true)
        open.field = ProjectedValue(shown.replaceRange(8, 8, "ZZZ"), point(11))
        assertEquals(stale, open.decisionOf { open.sync() })
        assertFalse(open.session.hasCompositionBase)
        assertEquals(shown, open.field.text)
        assertEquals(secret, open.source)
        assertTrue(open.applied.isEmpty())
    }

    @Test
    fun `MIN-6a the field does not show what the admitted commands produced`() {
        val editor = foldedEditor()
        editor.select(point(8))
        assertEquals(accept, editor.queue(shown.replaceRange(8, 8, "A"), point(9)))
        // In the same frame the field was changed outside the live transformation.
        editor.field = ProjectedValue(shown.replaceRange(8, 8, "B"), point(9))
        assertEquals(stale, editor.decisionOf { editor.sync() })
        assertEquals(secret, editor.source)
        assertEquals(shown, editor.field.text)
        editor.assertConsistent()
    }

    @Test
    fun `MIN-6b an observed selection outside the text is refused`() {
        val editor = foldedEditor()
        editor.field = ProjectedValue(shown, point(shown.length + 5))
        assertEquals(stale, editor.decisionOf { editor.sync() })
        assertEquals(point(0), editor.field.selection)
        editor.assertConsistent()
    }

    @Test
    fun `MIN-6c a composition committed on a clamped caret reveals without an edit`() {
        // Starting a composition writes nothing, so it is anchored even on a
        // clamped caret; the commit is the first edit, and that one reveals.
        val editor = foldedEditor()
        editor.select(point(8))
        assertEquals(accept, editor.type("A"))
        val accepted = editor.source
        editor.visibility(SourceRange(0, 7))
        assertTrue(editor.session.caretClamped)
        assertEquals(accept, editor.propose("* Head\nword", point(11), composingAfter = true))
        assertTrue(editor.session.hasCompositionBase)
        assertEquals(accepted, editor.source)
        assertEquals(reveal, editor.propose("* Head\nword", point(11), composingAfter = false))
        assertEquals(accepted, editor.source)
        assertEquals(1, editor.applied.size)
        assertFalse(editor.session.hasCompositionBase)
        // The reveal shows the whole source, the earlier edit included.
        assertEquals(accepted, editor.field.text)
        editor.assertConsistent()
    }

    @Test
    fun `composition reveal rejects an ambiguous bundled suffix but accepts a later direct insertion`() {
        for (suffix in listOf(" ", "é")) {
            fun started(): Editor {
                val editor = Editor(secret, listOf(SourceRange(0, secret.length)), initialSelection = point(8))
                editor.visibility(SourceRange(0, 7), SourceRange(14, 26))
                assertTrue(editor.session.caretClamped)
                assertEquals(point(7), editor.field.selection)
                val composing = shown.replaceRange(7, 7, "박")
                assertEquals(accept, editor.propose(composing, point(8), composingAfter = true))
                assertEquals(secret, editor.source)
                return editor
            }

            val sameCommand = started()
            val composing = shown.replaceRange(7, 7, "박")
            val terminal = composing.replaceRange(8, 8, suffix)
            sameCommand.propose(terminal, point(8 + suffix.length), composingAfter = false)

            val afterObserver = started()
            afterObserver.propose(composing, point(8), composingAfter = false)
            assertEquals(accept, afterObserver.decisionOf { afterObserver.type(suffix) })

            // OQ-S066-4: without command provenance the suffix in the terminal
            // composing candidate is ambiguous and is rejected fail-closed with it.
            assertEquals(secret, sameCommand.source, "bundled suffix=$suffix")
            assertTrue(sameCommand.applied.isEmpty())
            assertEquals(1, sameCommand.session.revealRejectCount)

            // Once the reveal has been observed, the same insertion is a new live
            // command and is accepted at the visible caret.
            val expected = secret.replaceRange(7, 7, suffix)
            assertEquals(expected, afterObserver.source)
            assertEquals(listOf(EditorBuffer.RangeEdit(7, 7, suffix)), afterObserver.applied)
            sameCommand.assertConsistent()
            afterObserver.assertConsistent()
        }
    }

    @Test
    fun `MIN-6 the compiler refuses inputs that break its own contract`() {
        val compiler = VisibleProjectionEditCompiler()
        val projection = VisibleProjection.of("buf", 0L, 0L, secret.length, folded)
        val base = ProjectedValue(shown, point(8))
        val candidate = ProjectedValue(shown.replaceRange(8, 8, "X"), point(9))
        fun compile(baseValue: ProjectedValue, candidateValue: ProjectedValue, source: CharSequence) = compiler.compile(
            projection,
            baseValue,
            candidateValue,
            source,
            ProjectionAffinity.START,
            false,
            point(0),
        )
        // A source that is not the one the projection was derived from —
        // checked first, whatever the proposal would turn out to be.
        val wrongSource = assertFailsWith<IllegalArgumentException> { compile(base, candidate, secret + "!") }
        assertTrue(wrongSource.message!!.contains("source length"), wrongSource.message)
        assertFailsWith<IllegalArgumentException> { compile(base, base, secret.dropLast(1)) }
        // A candidate whose selection is outside its own text.
        assertFailsWith<IllegalStateException> { compile(base, ProjectedValue(candidate.text, point(99)), secret) }
        // A field text that disagrees with the source where the edit happens:
        // the edit would land on bytes the user never saw.
        val wrongField = ProjectedValue(shown.replaceRange(8, 8, "!"), point(9))
        val error = assertFailsWith<IllegalStateException> {
            compile(wrongField, ProjectedValue(wrongField.text.replaceRange(8, 9, "X"), point(9)), secret)
        }
        assertTrue(error.message!!.contains("disagree"), error.message)
        // A field text longer than the projection's visible text: the position
        // of the edit is owned by no run.
        val tooLong = ProjectedValue(shown + "Z", point(shown.length + 1))
        val unowned = assertFailsWith<IllegalStateException> {
            compile(tooLong, ProjectedValue(tooLong.text + "Q", point(tooLong.text.length + 1)), secret)
        }
        assertTrue(unowned.message!!.contains("no run owns"), unowned.message)
    }

    @Test
    fun `MIN-6 visibility and cancel recover from a source of another length`() {
        val editor = foldedEditor()
        editor.select(point(8))
        editor.apply(editor.session.requestVisibility(folded, "different length"))
        // Rebuilt from the source of truth; the published visibility is kept, clamped to it.
        assertEquals("different length".length, editor.session.projection.sourceLength)
        assertEquals("differeth", editor.field.text)
        assertTrue(editor.applied.isEmpty())
        assertEquals(1, editor.rewrites.size)

        val composing = foldedEditor()
        composing.select(point(8))
        composing.propose(shown.replaceRange(8, 8, "e"), point(9), composingAfter = true)
        assertTrue(composing.session.hasCompositionBase)
        composing.apply(composing.session.cancelComposition(composing.field, composing = true, source = secret + "!"))
        assertEquals(secret.length + 1, composing.session.projection.sourceLength)
        assertFalse(composing.session.hasCompositionBase)
        assertTrue(composing.applied.isEmpty())
        assertEquals(shown, composing.field.text)
        // The observation that cancelled counted the lost session.
        assertEquals(1, composing.session.staleCount)
    }

    @Test
    fun `a clamped initial selection has the nearest boundary as its canonical point`() {
        // Opening on a point inside the hidden bytes: the same as a visibility change does.
        val editor = Editor(secret, folded, initialSelection = point(10))
        assertTrue(editor.session.caretClamped)
        assertEquals(point(7), editor.field.selection)
        assertEquals(ProjectionSelection.point(7), editor.session.absoluteSelection)
        // An observation does not re-map it to the other side of the joint.
        editor.sync()
        assertEquals(ProjectionSelection.point(7), editor.session.absoluteSelection)
        editor.assertConsistent()
    }

    @Test
    fun `a redundant visibility request changes nothing`() {
        val editor = foldedEditor()
        editor.select(point(8))
        val token = editor.session.token
        val version = token.projectionVersion
        editor.visibility(*folded.toTypedArray())
        editor.visibility(SourceRange(14, 26), SourceRange(0, 7), SourceRange(3, 5))
        assertEquals(version, editor.session.token.projectionVersion)
        assertEquals(0, editor.session.reissueCount)
        assertEquals(range(8, 8), editor.field.selection)
        // …and a queued command is not made stale by it.
        assertEquals(accept, editor.queue(shown.replaceRange(8, 8, "A"), point(9)))
        editor.visibility(*folded.toTypedArray())
        editor.sync()
        assertEquals("* Head\nSECRET\nbAody\n* Tail\n", editor.source)
        assertEquals(1, editor.applied.size)
        assertEquals(0, editor.session.staleCount)
    }

    @Test
    fun `a deferred visibility follows an edit and is applied once`() {
        val editor = foldedEditor()
        editor.select(point(3))
        assertEquals(accept, editor.propose(shown.replaceRange(3, 3, "e"), point(4), composingAfter = true))
        editor.visibility(SourceRange(0, 7))
        assertEquals(listOf(SourceRange(0, 7)), editor.session.pendingVisibility)
        // The committed text lies before the deferred boundary: the boundary moves with it.
        assertEquals(accept, editor.propose(shown.replaceRange(3, 3, "é"), point(4), composingAfter = false))
        assertEquals(listOf(EditorBuffer.RangeEdit(3, 3, "é")), editor.applied)
        assertNull(editor.session.pendingVisibility)
        // One edit from the value before the composition: the tentative `e` is
        // gone, `é` stands in front of the `e` of `Head`.
        assertEquals("* Héead\n", editor.field.text)
        assertEquals("* Héead\n", editor.source.substring(0, 8))
        assertEquals(1, editor.applied.size)
        assertEquals(1, editor.rewrites.size)
        editor.assertConsistent()
    }

    @Test
    fun `a programmatic selection between a live command and the observer drops the command`() {
        val editor = foldedEditor()
        editor.select(point(8))
        assertEquals(accept, editor.queue(shown.replaceRange(8, 8, "A"), point(9)))
        // A motion command moves the caret in the same frame: ambiguous, so refused.
        editor.select(point(3))
        assertEquals(stale, editor.decisionOf { editor.sync() })
        assertEquals(secret, editor.source)
        assertEquals(point(3), editor.field.selection)
        editor.assertConsistent()
    }

    @Test
    fun `a composition batch queued around a reissue is stale before anything is compiled`() {
        val editor = foldedEditor()
        editor.select(point(3))
        assertEquals(accept, editor.queue(shown.replaceRange(3, 3, "e"), point(4), composingAfter = true))
        // A view-only reissue runs before the observer and is not told about
        // the composition; the field text is as before…
        editor.reissueUntold()
        assertEquals(shown, editor.field.text)
        assertEquals(point(3), editor.field.selection)
        // …and the IME goes on composing on the reissued field.
        assertEquals(accept, editor.queue(shown.replaceRange(3, 3, "X"), point(4), composingAfter = true))
        // The first command of the batch belongs to the previous generation:
        // nothing of the batch may be compiled, not even its direct prefix.
        assertEquals(stale, editor.decisionOf { editor.sync() })
        assertEquals(secret, editor.source)
        assertEquals(shown, editor.field.text)
        assertTrue(editor.applied.isEmpty())
        assertFalse(editor.session.hasCompositionBase)
        editor.assertConsistent()
    }

    @Test
    fun `a programmatic selection inside a composition batch drops the commands`() {
        val editor = foldedEditor()
        editor.select(point(8))
        assertEquals(accept, editor.queue(shown.replaceRange(8, 8, "A"), point(9)))
        assertEquals(accept, editor.queue("* Head\nbAeody\n* Tail\n", point(10), composingAfter = true))
        // No session is anchored yet, so the move is allowed — and makes the
        // whole batch stale: its commands were based on another selection.
        editor.select(point(3))
        assertEquals(stale, editor.decisionOf { editor.sync() })
        assertEquals(secret, editor.source)
        assertEquals(shown, editor.field.text)
        assertEquals(point(3), editor.field.selection)
        assertFalse(editor.session.hasCompositionBase)
        editor.assertConsistent()
        // Typing continues from the position that was chosen.
        assertEquals(accept, editor.type("Z"))
        assertEquals("* HZead\nSECRET\nbody\n* Tail\n", editor.source)
    }

    // ==================================================================
    // Independent review, round 2 — minor findings
    // ==================================================================

    @Test
    fun `R2-m1 a projection that shows nothing survives a visibility request`() {
        // Everything is hidden; the one caret position is at source 3.
        val baseline = Editor("SECRET", listOf(SourceRange.point(3)), initialSelection = point(3))
        assertEquals(accept, baseline.type("X"))
        assertEquals("SECXRET", baseline.source)

        val requested = Editor("SECRET", listOf(SourceRange.point(3)), initialSelection = point(3))
        val version = requested.session.token.projectionVersion
        requested.apply(requested.session.requestVisibility(requested.session.projection.visibleRanges(), requested.source))
        // The caret position is not moved to the start, nothing is clamped or rewritten.
        assertEquals(version, requested.session.token.projectionVersion)
        assertEquals(ProjectionSelection.point(3), requested.session.absoluteSelection)
        assertFalse(requested.session.caretClamped)
        assertTrue(requested.rewrites.isEmpty())
        assertEquals(accept, requested.type("X"))
        assertEquals("SECXRET", requested.source)

        // The one caret position can be asked for elsewhere.
        val beforeMove = requested.session.token.projectionVersion
        requested.apply(requested.session.requestVisibility(listOf(SourceRange.point(5)), requested.source))
        assertEquals(beforeMove + 1, requested.session.token.projectionVersion)
        assertEquals(ProjectionSelection.point(5), requested.session.absoluteSelection)
        // The caret was moved there by the change, not chosen: as after any
        // such change the next edit reveals until a selection says otherwise.
        assertTrue(requested.session.caretClamped)
        requested.select(point(0))
        assertEquals(accept, requested.type("Y"))
        assertEquals("SECXRYET", requested.source)
        requested.assertConsistent()

        // An empty document: a redundant request does not stale a queued command.
        val empty = Editor("", listOf(SourceRange.point(0)))
        assertEquals(accept, empty.queue("X", point(1)))
        empty.visibility(SourceRange.point(0))
        empty.sync()
        assertEquals("X", empty.source)
        assertEquals(0, empty.session.reissueCount)
        empty.assertConsistent()
    }

    @Test
    fun `R2-m4 a visibility request after a recovery is one reissue`() {
        val editor = foldedEditor()
        editor.select(point(8))
        editor.propose(shown.replaceRange(8, 8, "draft"), point(13), composingAfter = true)
        editor.visibility(SourceRange(0, 7))
        assertNotNull(editor.session.pendingVisibility)
        editor.buffer = editor.buffer.replaceRanges(listOf(EditorBuffer.RangeEdit(26, 26, "!")))
        editor.visibility(SourceRange(14, 26))
        // One instruction for the field, and the counter says so.
        assertEquals(1, editor.rewrites.size)
        assertEquals(1, editor.session.reissueCount)
        assertNull(editor.session.pendingVisibility)
        assertEquals("body\n* Tail\n", editor.field.text)
        editor.assertConsistent()
    }

    @Test
    fun `a redundant visibility request replaces an older deferred one without a rewrite`() {
        val editor = foldedEditor()
        editor.select(point(8))
        // Deferred by the composing flag alone: no session is anchored.
        editor.composing = true
        editor.visibility(SourceRange(0, 7))
        assertNotNull(editor.session.pendingVisibility)
        editor.composing = false
        val token = editor.session.token
        // The published visibility again: nothing to switch to…
        editor.visibility(*folded.toTypedArray())
        assertEquals(token, editor.session.token)
        assertEquals(0, editor.session.reissueCount)
        assertEquals(shown, editor.field.text)
        // …but the deferred request is gone.
        assertNull(editor.session.pendingVisibility)
        editor.assertConsistent()
    }

    @Test
    fun `a deferred visibility applied by a refused observation ends the composition the session reports`() {
        val editor = foldedEditor()
        editor.select(point(8))
        editor.composing = true
        editor.visibility(SourceRange(0, 7))
        assertNotNull(editor.session.pendingVisibility)
        // Refused by a selection outside the text: the text is not rewritten by the refusal…
        editor.field = ProjectedValue(shown, point(shown.length + 5))
        editor.composing = true
        assertEquals(stale, editor.decisionOf { editor.sync() })
        // …the deferred visibility rewrites it, and no composition is reported afterwards.
        assertEquals("* Head\n", editor.field.text)
        assertNull(editor.session.pendingVisibility)
        assertFalse(editor.session.composing)
        assertFalse(editor.session.hasCompositionBase)
        editor.assertConsistent()
    }

    @Test
    fun `R2-m5 two direct commands of one frame at the virtual end keep both`() {
        // The observer runs between the commands: two edits.
        val split = Editor("a\n", listOf(SourceRange(0, 2)))
        split.select(point(2))
        assertEquals(accept, split.queue("a\nX", point(3)))
        split.sync()
        assertEquals(accept, split.queue("a\nXY\n", point(4)))
        split.sync()
        assertEquals("a\nXY\n", split.source)
        assertEquals(listOf(EditorBuffer.RangeEdit(2, 2, "X"), EditorBuffer.RangeEdit(3, 3, "Y")), split.applied)

        // The same commands in one frame: the second is based on the text as
        // the IME produced it, before the field shows the appended line break.
        val oneFrame = Editor("a\n", listOf(SourceRange(0, 2)))
        oneFrame.select(point(2))
        assertEquals(accept, oneFrame.queue("a\nX", point(3)))
        assertEquals(accept, oneFrame.queue("a\nXY", point(4)))
        oneFrame.sync()
        assertEquals("a\nXY\n", oneFrame.source)
        assertEquals(split.applied, oneFrame.applied)
        assertEquals(0, oneFrame.session.staleCount)
        // One instruction for the field: the final text, the line break included.
        assertEquals(ProjectedValue("a\nXY\n", point(4)), oneFrame.field)
        assertEquals(1, oneFrame.rewrites.size)
        oneFrame.assertConsistent()
        // Three in one frame.
        val three = Editor("a\n", listOf(SourceRange(0, 2)))
        three.select(point(2))
        assertEquals(accept, three.queue("a\nX", point(3)))
        assertEquals(accept, three.queue("a\nXY", point(4)))
        assertEquals(accept, three.queue("a\nXYZ", point(5)))
        three.sync()
        assertEquals("a\nXYZ\n", three.source)
        assertEquals(3, three.applied.size)
        three.assertConsistent()
    }

    @Test
    fun `R2-m5b a composition that starts right after a normalizing command of one frame is refused - the direct edit stays`() {
        // The observer runs in between: the direct edit and the composition are both kept.
        val split = Editor("a\n", listOf(SourceRange(0, 2)))
        split.select(point(2))
        assertEquals(accept, split.queue("a\nX", point(3)))
        split.sync()
        assertEquals(accept, split.queue("a\nX가\n", point(4), composingAfter = true))
        assertEquals(accept, split.queue("a\nX가나\n", point(5), composingAfter = false))
        split.sync()
        assertEquals("a\nX가나\n", split.source)
        assertEquals(2, split.applied.size)

        // One frame: the field has not shown the appended line break when the
        // IME starts composing. The rewrite ends that composition, so it is
        // stale — while the session ends up consistent for the IME's next command.
        val oneFrame = Editor("a\n", listOf(SourceRange(0, 2)))
        oneFrame.select(point(2))
        assertEquals(accept, oneFrame.queue("a\nX", point(3)))
        assertEquals(accept, oneFrame.queue("a\nX가", point(4), composingAfter = true))
        oneFrame.sync()
        assertEquals(listOf(EditorBuffer.RangeEdit(2, 2, "X")), oneFrame.applied)
        assertEquals("a\nX\n", oneFrame.source)
        assertEquals(1, oneFrame.session.staleCount)
        assertFalse(oneFrame.session.hasCompositionBase)
        assertFalse(oneFrame.session.composing)
        assertEquals(ProjectedValue("a\nX\n", point(3)), oneFrame.field)
        oneFrame.assertConsistent()
        // The IME starts over on the rewritten field.
        assertEquals(accept, oneFrame.queue("a\nX가\n", point(4), composingAfter = true))
        assertEquals(accept, oneFrame.propose("a\nX가나\n", point(5), composingAfter = false))
        assertEquals("a\nX가나\n", oneFrame.source)
        assertEquals(split.applied, oneFrame.applied)
        oneFrame.assertConsistent()
    }

    @Test
    fun `R2-m5c a command of one frame inside text normalized just before is stale`() {
        // CRLF typed in the first command is stored as LF: the following
        // command's coordinates have no exact counterpart.
        val editor = Editor("ab\ncd\n", listOf(SourceRange(0, 6)))
        editor.select(point(2))
        assertEquals(accept, editor.queue("abX\r\nYcd\n", point(6)))
        // Backspace right after the line break, as the IME sees it.
        assertEquals(accept, editor.queue("abX\r\ncd\n", point(5)))
        editor.sync()
        // The first edit is kept, the ambiguous second one is refused.
        assertEquals("abX\nYcd\n", editor.source)
        assertEquals(1, editor.applied.size)
        assertEquals(1, editor.session.staleCount)
        editor.assertConsistent()
    }

    // ==================================================================
    // Independent review, round 3 — minor findings and questions
    // ==================================================================

    @Test
    fun `R3-m6 a selection-only command after a normalizing one keeps the caret it chose`() {
        // The observer runs between the commands: the caret stays where the IME put it.
        val split = Editor("a\n", listOf(SourceRange(0, 2)))
        split.select(point(2))
        assertEquals(accept, split.queue("a\nX", point(3)))
        split.sync()
        assertEquals(accept, split.queue("a\nX\n", point(1)))
        split.sync()
        assertEquals(ProjectedValue("a\nX\n", point(1)), split.field)

        // The same two commands in one frame.
        val oneFrame = Editor("a\n", listOf(SourceRange(0, 2)))
        oneFrame.select(point(2))
        assertEquals(accept, oneFrame.queue("a\nX", point(3)))
        assertEquals(accept, oneFrame.queue("a\nX", point(1)))
        oneFrame.sync()
        assertEquals("a\nX\n", oneFrame.source)
        assertEquals(0, oneFrame.session.staleCount)
        assertEquals(ProjectedValue("a\nX\n", point(1)), oneFrame.field)
        assertEquals(ProjectionSelection.point(1), oneFrame.session.absoluteSelection)
        oneFrame.assertConsistent()

        // Control — the same frame without normalization keeps the selection.
        val control = Editor("ab\n", listOf(SourceRange(0, 3)))
        control.select(point(1))
        assertEquals(accept, control.queue("aXb\n", point(2)))
        assertEquals(accept, control.queue("aXb\n", point(1)))
        control.sync()
        assertEquals(ProjectedValue("aXb\n", point(1)), control.field)

        // A selection the field shows without a transformation (a tap).
        val tapped = Editor("a\n", listOf(SourceRange(0, 2)))
        tapped.select(point(2))
        assertEquals(accept, tapped.queue("a\nX", point(3)))
        tapped.field = ProjectedValue(tapped.field.text, point(1))
        tapped.sync()
        assertEquals(ProjectedValue("a\nX\n", point(1)), tapped.field)
        assertEquals(ProjectionSelection.point(1), tapped.session.absoluteSelection)
        tapped.assertConsistent()
    }

    @Test
    fun `a programmatic selection between a composing command and the observer drops it`() {
        val editor = foldedEditor()
        editor.select(point(8))
        assertEquals(accept, editor.queue(shown.replaceRange(8, 8, "e"), point(9), composingAfter = true))
        // No session is anchored yet, so the move is allowed — and, as for any
        // command of a frame, the command based on another selection is stale.
        editor.select(point(3))
        assertEquals(stale, editor.decisionOf { editor.sync() })
        assertEquals(secret, editor.source)
        assertEquals(shown, editor.field.text)
        assertEquals(point(3), editor.field.selection)
        assertFalse(editor.session.hasCompositionBase)
        editor.assertConsistent()

        // The refusal rewrote the field: the composition it was in is over.
        assertFalse(editor.composing)
        assertFalse(editor.session.composing)
        editor.assertConsistent()

        // A composition that starts now is a new session, based on the
        // published value — the refusal left nothing behind.
        assertEquals(accept, editor.propose(shown.replaceRange(3, 3, "가"), point(4), composingAfter = true))
        assertTrue(editor.session.hasCompositionBase)
        assertEquals(secret, editor.source)
        editor.cancelComposition()
        assertEquals(ProjectedValue(shown, point(3)), editor.field)
        assertFalse(editor.session.hasCompositionBase)
        editor.assertConsistent()

        // Typing goes on from the position that was chosen.
        assertEquals(accept, editor.type("Z"))
        assertEquals("* HZead\nSECRET\nbody\n* Tail\n", editor.source)
        assertEquals(listOf(EditorBuffer.RangeEdit(3, 3, "Z")), editor.applied)
        assertEquals(ProjectedValue("* HZead\nbody\n* Tail\n", point(4)), editor.field)
        editor.assertConsistent()
    }

    @Test
    fun `an inverted range is refused where it is requested - also while a composition would defer it`() {
        val editor = foldedEditor()
        editor.select(point(8))
        editor.propose(shown.replaceRange(8, 8, "e"), point(9), composingAfter = true)
        assertTrue(editor.session.hasCompositionBase)
        val before = editor.session.state
        assertFailsWith<IllegalArgumentException> {
            editor.session.requestVisibility(listOf(SourceRange(7, 0)), editor.source)
        }
        assertEquals(before, editor.session.state)
        assertNull(editor.session.pendingVisibility)
    }

    @Test
    fun `a deferred request for the published visibility is not applied as a reissue`() {
        val editor = foldedEditor()
        editor.select(point(8))
        editor.propose(shown.replaceRange(8, 8, "e"), point(9), composingAfter = true)
        val version = editor.session.token.projectionVersion
        // Redundant, but deferred: a composition is open.
        editor.visibility(*folded.toTypedArray())
        assertNotNull(editor.session.pendingVisibility)
        assertEquals(accept, editor.propose("* Head\nbéody\n* Tail\n", point(9), composingAfter = false))
        assertEquals("* Head\nSECRET\nbéody\n* Tail\n", editor.source)
        assertNull(editor.session.pendingVisibility)
        // The edit moved the generation once; no reissue on top of it.
        assertEquals(version + 1, editor.session.token.projectionVersion)
        assertEquals(0, editor.session.reissueCount)
        assertTrue(editor.rewrites.isEmpty())
        editor.assertConsistent()
    }

    @Test
    fun `a frame that ends in a reveal after a normalizing command rewrites the field once`() {
        val source = "a\nHID\nb\n"
        val editor = Editor(source, listOf(SourceRange(0, 2), SourceRange(6, 8)))
        editor.select(point(4))
        // Two direct commands at the virtual end: the first one normalizes the field…
        assertEquals(accept, editor.queue("a\nb\nX", point(5)))
        assertEquals(accept, editor.queue("a\nb\nXY", point(6)))
        // …then the caret goes to the fold joint, and Delete reveals instead of editing.
        assertEquals(accept, editor.queue("a\nb\nXY", point(2)))
        assertEquals(accept, editor.queue("a\n\nXY", point(2)))
        editor.sync()
        assertEquals("a\nHID\nb\nXY\n", editor.source)
        assertEquals(2, editor.applied.size)
        assertEquals(1, editor.session.revealRejectCount)
        assertEquals(0, editor.session.staleCount)
        // The whole source is revealed — with one instruction for the field,
        // not one per step of the frame.
        assertEquals("a\nHID\nb\nXY\n", editor.field.text)
        assertEquals(1, editor.rewrites.size)
        assertEquals(1, editor.session.reissueCount)
        editor.assertConsistent()
    }

    // ==================================================================
    // Independent review, round 4 — the remainder of m-6 and the questions
    // ==================================================================

    @Test
    fun `R4-m1 a selection the field shows after a command with normalized line breaks survives the frame`() {
        // The observer runs between: the CRLF is normalized, then the tap.
        val split = Editor("ab\ncd\n", listOf(SourceRange(0, 6)))
        split.select(point(2))
        assertEquals(accept, split.propose("abX\r\nY\ncd\n", point(6)))
        assertEquals(ProjectedValue("abX\nY\ncd\n", point(5)), split.field)
        split.field = ProjectedValue(split.field.text, point(1)) // a tap
        split.sync()
        assertEquals(ProjectedValue("abX\nY\ncd\n", point(1)), split.field)

        // The same in one frame: the field still shows the text the IME
        // produced, and its selection is the tap.
        val oneFrame = Editor("ab\ncd\n", listOf(SourceRange(0, 6)))
        oneFrame.select(point(2))
        assertEquals(accept, oneFrame.queue("abX\r\nY\ncd\n", point(6)))
        oneFrame.field = ProjectedValue(oneFrame.field.text, point(1))
        oneFrame.sync()
        assertEquals(listOf(EditorBuffer.RangeEdit(2, 2, "X\nY")), oneFrame.applied)
        assertEquals("abX\nY\ncd\n", oneFrame.source)
        assertEquals(0, oneFrame.session.staleCount)
        assertEquals(ProjectedValue("abX\nY\ncd\n", point(1)), oneFrame.field)
        assertEquals(point(1), oneFrame.session.absoluteSelection)
        assertEquals(1, oneFrame.rewrites.size)
        oneFrame.assertConsistent()
        // The caret is where the field shows it: the next command edits there.
        assertEquals(accept, oneFrame.type("Q"))
        assertEquals("aQbX\nY\ncd\n", oneFrame.source)
        assertEquals(listOf(EditorBuffer.RangeEdit(2, 2, "X\nY"), EditorBuffer.RangeEdit(1, 1, "Q")), oneFrame.applied)
        oneFrame.assertConsistent()
    }

    @Test
    fun `R4-m1 a selection the field shows is mapped endpoint by endpoint`() {
        // A drag over the text as the IME produced it — from after Y back to
        // the carriage return of the line break: `abX·\r\nY·` —, reversed.
        val region = Editor("ab\ncd\n", listOf(SourceRange(0, 6)))
        region.select(point(2))
        assertEquals(accept, region.queue("abX\r\nY\ncd\n", point(6)))
        region.field = ProjectedValue(region.field.text, range(6, 3))
        region.sync()
        assertEquals(ProjectedValue("abX\nY\ncd\n", range(5, 3)), region.field)
        assertEquals(range(5, 3), region.session.absoluteSelection)
        assertEquals(1, region.rewrites.size)
        region.assertConsistent()
        // The region is real: it is what the next command replaces.
        assertEquals(accept, region.type("Q"))
        assertEquals("abXQ\ncd\n", region.source)
        assertEquals(listOf(EditorBuffer.RangeEdit(2, 2, "X\nY"), EditorBuffer.RangeEdit(3, 5, "Q")), region.applied)
        region.assertConsistent()

        // A selection on the LF half of a CRLF alone has no counterpart: the
        // line break is one character once normalized, and both its ends map
        // to after it.
        val half = Editor("ab\ncd\n", listOf(SourceRange(0, 6)))
        half.select(point(2))
        assertEquals(accept, half.queue("abX\r\nY\ncd\n", point(6)))
        half.field = ProjectedValue(half.field.text, range(4, 5))
        half.sync()
        assertEquals(ProjectedValue("abX\nY\ncd\n", point(4)), half.field)
        assertEquals(point(4), half.session.absoluteSelection)
        assertEquals("abX\nY\ncd\n", half.source)
        half.assertConsistent()

        // Two line breaks in one replacement: the IME's own caret, after Z,
        // skips both carriage returns.
        val twice = Editor("ab\ncd\n", listOf(SourceRange(0, 6)))
        twice.select(point(2))
        assertEquals(accept, twice.queue("abX\r\nY\r\nZcd\n", point(12)))
        assertEquals(ProjectedValue("abX\r\nY\r\nZcd\n", point(12)), twice.field) // as the IME produced it
        twice.sync()
        assertEquals(ProjectedValue("abX\nY\nZcd\n", point(10)), twice.field)
        assertEquals(point(10), twice.session.absoluteSelection)
        assertEquals("abX\nY\nZcd\n", twice.source)
        twice.assertConsistent()

        // An offset between them — after Y, before the second carriage
        // return — follows the first one only.
        val between = Editor("ab\ncd\n", listOf(SourceRange(0, 6)))
        between.select(point(2))
        assertEquals(accept, between.queue("abX\r\nY\r\nZcd\n", point(12)))
        between.field = ProjectedValue(between.field.text, point(6))
        between.sync()
        assertEquals(ProjectedValue("abX\nY\nZcd\n", point(5)), between.field)
        assertEquals(point(5), between.session.absoluteSelection)
        assertEquals("abX\nY\nZcd\n", between.source)
        between.assertConsistent()
    }

    @Test
    fun `R4-m1 two normalizing commands of one frame - the map is the last one's`() {
        // The first command appends the final line break at the virtual end,
        // the second one collapses a CRLF. What the field shows is the text
        // of the second command as the IME produced it — without the tail.
        val tapped = Editor("a\n", listOf(SourceRange(0, 2)))
        tapped.select(point(2))
        assertEquals(accept, tapped.queue("a\nX", point(3)))
        assertEquals(accept, tapped.queue("a\nXY\r\nZ", point(7)))
        tapped.field = ProjectedValue(tapped.field.text, point(1))
        tapped.sync()
        assertEquals(listOf(EditorBuffer.RangeEdit(2, 2, "X"), EditorBuffer.RangeEdit(3, 3, "Y\nZ")), tapped.applied)
        assertEquals("a\nXY\nZ\n", tapped.source)
        assertEquals(0, tapped.session.staleCount)
        assertEquals(ProjectedValue("a\nXY\nZ\n", point(1)), tapped.field)
        assertEquals(1, tapped.rewrites.size)
        tapped.assertConsistent()

        // The IME's own caret, after Z: before the appended tail.
        val ime = Editor("a\n", listOf(SourceRange(0, 2)))
        ime.select(point(2))
        assertEquals(accept, ime.queue("a\nX", point(3)))
        assertEquals(accept, ime.queue("a\nXY\r\nZ", point(7)))
        ime.sync()
        assertEquals("a\nXY\nZ\n", ime.source)
        assertEquals(ProjectedValue("a\nXY\nZ\n", point(6)), ime.field)
        assertEquals(point(6), ime.session.absoluteSelection)
        ime.assertConsistent()
    }

    @Test
    fun `a frame that ends in a refusal after a normalizing command rewrites the field once`() {
        val editor = Editor("a\n", listOf(SourceRange(0, 2)))
        editor.select(point(2))
        assertEquals(accept, editor.queue("a\nX", point(3)))
        assertEquals(accept, editor.queue("a\nXY\r\nZ", point(7)))
        // Based on the text as the IME produced it, inside the normalized line
        // break: it has no counterpart in the published one and is stale.
        assertEquals(accept, editor.queue("a\nXY\r\nZQ", point(8)))
        editor.sync()
        assertEquals("a\nXY\nZ\n", editor.source)
        assertEquals(2, editor.applied.size)
        assertEquals(1, editor.session.staleCount)
        // The field is put back onto the projection: the caret is the one of
        // the last accepted edit, with one instruction — not two.
        assertEquals(ProjectedValue("a\nXY\nZ\n", point(6)), editor.field)
        assertEquals(point(6), editor.session.absoluteSelection)
        assertEquals(1, editor.rewrites.size)
        assertEquals(1, editor.session.reissueCount)
        editor.assertConsistent()
    }

    @Test
    fun `a composition that commits CRLF stores LF and keeps the caret after the line break`() {
        val editor = Editor("ab\ncd\n", listOf(SourceRange(0, 6)))
        editor.select(point(2))
        // Tentative: the field shows what the IME composes, line break included.
        assertEquals(accept, editor.propose("abX\r\ncd\n", point(5), composingAfter = true))
        assertTrue(editor.session.hasCompositionBase)
        assertEquals("ab\ncd\n", editor.source)
        // The commit ends the session: one edit, with the text the buffer stores.
        assertEquals(accept, editor.propose("abX\r\nY\ncd\n", point(6), composingAfter = false))
        assertEquals(listOf(EditorBuffer.RangeEdit(2, 2, "X\nY")), editor.applied)
        assertEquals("abX\nY\ncd\n", editor.source)
        assertEquals(ProjectedValue("abX\nY\ncd\n", point(5)), editor.field)
        assertEquals(point(5), editor.session.absoluteSelection)
        assertEquals(1, editor.rewrites.size)
        assertFalse(editor.session.hasCompositionBase)
        assertFalse(editor.session.composing)
        editor.assertConsistent()
    }

    // ==================================================================
    // Independent review, round 5 — the remainder of m-1 for a lone CR
    // ==================================================================

    @Test
    fun `R5-m1 a selection the field shows after a command with a lone carriage return survives the frame`() {
        // The observer runs between: the CR is normalized, then the tap.
        val split = Editor("ab\ncd\n", listOf(SourceRange(0, 6)))
        split.select(point(2))
        assertEquals(accept, split.propose("abX\rY\ncd\n", point(6)))
        assertEquals(ProjectedValue("abX\nY\ncd\n", point(6)), split.field)
        split.field = ProjectedValue(split.field.text, point(1)) // a tap
        split.sync()
        assertEquals(ProjectedValue("abX\nY\ncd\n", point(1)), split.field)

        // The same in one frame: `\r` alone becomes `\n`, and the length stays.
        val oneFrame = Editor("ab\ncd\n", listOf(SourceRange(0, 6)))
        oneFrame.select(point(2))
        assertEquals(accept, oneFrame.queue("abX\rY\ncd\n", point(6)))
        oneFrame.field = ProjectedValue(oneFrame.field.text, point(1))
        oneFrame.sync()
        assertEquals(listOf(EditorBuffer.RangeEdit(2, 2, "X\nY")), oneFrame.applied)
        assertEquals("abX\nY\ncd\n", oneFrame.source)
        assertEquals(0, oneFrame.session.staleCount)
        assertEquals(ProjectedValue("abX\nY\ncd\n", point(1)), oneFrame.field)
        assertEquals(point(1), oneFrame.session.absoluteSelection)
        assertEquals(1, oneFrame.rewrites.size)
        oneFrame.assertConsistent()

        // A drag, reversed: from after Y back to before the carriage return.
        val region = Editor("ab\ncd\n", listOf(SourceRange(0, 6)))
        region.select(point(2))
        assertEquals(accept, region.queue("abX\rY\ncd\n", point(6)))
        region.field = ProjectedValue(region.field.text, range(5, 3))
        region.sync()
        assertEquals(ProjectedValue("abX\nY\ncd\n", range(5, 3)), region.field)
        assertEquals(range(5, 3), region.session.absoluteSelection)
        assertEquals("abX\nY\ncd\n", region.source)
        region.assertConsistent()

        // At the virtual end the tail is appended after the normalized break.
        val end = Editor("a\n", listOf(SourceRange(0, 2)))
        end.select(point(2))
        assertEquals(accept, end.queue("a\nX\rY", point(5)))
        end.field = ProjectedValue(end.field.text, point(1))
        end.sync()
        assertEquals(listOf(EditorBuffer.RangeEdit(2, 2, "X\nY")), end.applied)
        assertEquals("a\nX\nY\n", end.source)
        assertEquals(ProjectedValue("a\nX\nY\n", point(1)), end.field)
        end.assertConsistent()
    }

    @Test
    fun `a selection-only command after a command with normalized line breaks is stale - the limit, pinned`() {
        // The observer runs between: the caret the IME chose is kept.
        val split = Editor("ab\ncd\n", listOf(SourceRange(0, 6)))
        split.select(point(2))
        assertEquals(accept, split.propose("abX\r\nY\ncd\n", point(6)))
        assertEquals(accept, split.queue("abX\nY\ncd\n", point(1)))
        split.sync()
        assertEquals(ProjectedValue("abX\nY\ncd\n", point(1)), split.field)

        // One frame: the command is based on the text as the IME produced it,
        // which is not a prefix of the published one. It is stale, and the
        // caret goes to the selection of the last edit — a limit the owner
        // may lift (OQ-S066-1): the map of that edit would be exact.
        val oneFrame = Editor("ab\ncd\n", listOf(SourceRange(0, 6)))
        oneFrame.select(point(2))
        assertEquals(accept, oneFrame.queue("abX\r\nY\ncd\n", point(6)))
        assertEquals(accept, oneFrame.queue("abX\r\nY\ncd\n", point(1)))
        oneFrame.sync()
        assertEquals(listOf(EditorBuffer.RangeEdit(2, 2, "X\nY")), oneFrame.applied)
        assertEquals("abX\nY\ncd\n", oneFrame.source)
        assertEquals(1, oneFrame.session.staleCount)
        assertEquals(ProjectedValue("abX\nY\ncd\n", point(5)), oneFrame.field)
        assertEquals(point(5), oneFrame.session.absoluteSelection)
        oneFrame.assertConsistent()
        // The IME starts over on the rewritten field.
        assertEquals(accept, oneFrame.queue("abX\nY\ncd\n", point(1)))
        oneFrame.sync()
        assertEquals(ProjectedValue("abX\nY\ncd\n", point(1)), oneFrame.field)
        oneFrame.assertConsistent()
    }

    // Large documents
    // ==================================================================

    @Test
    fun `400 KiB fixture with a giant folded subtree - exact bytes, no serialization`() {
        val text = Files.readString(FixturePaths.org("large-400k.org"))
        val headingEnd = text.indexOf('\n') + 1
        assertTrue(text.toByteArray().size >= 399 * 1024)
        val editor = Editor(text, listOf(SourceRange(0, headingEnd)))
        assertEquals(headingEnd, editor.field.text.length)
        editor.select(point(headingEnd - 1))
        repeat(5) {
            assertEquals(accept, editor.type("X"))
        }
        assertEquals(5, editor.applied.size)
        assertTrue(editor.applied.all { it.start == it.end }, "insertions only: $editor.applied")
        assertEquals(0, editor.serializedByEdits, "replaceRanges must not serialize the document it edits")
        assertContentEquals(editor.source.toByteArray(), editor.buffer.toBytes())
        assertEquals(text.toByteArray().size + 5, editor.buffer.toBytes().size)
        // The folded subtree is still hidden, byte for byte.
        assertEquals(text.substring(headingEnd), editor.source.substring(editor.session.projection.runs.last().sourceEnd))
        val afterEdits = editor.source
        editor.visibility(SourceRange(0, headingEnd + 200))
        editor.visibility(SourceRange(0, headingEnd + 5))
        assertEquals(afterEdits, editor.source)
        assertEquals(5, editor.applied.size)
        editor.assertConsistent()
    }

    @Test
    fun `synthetic MiB with a giant folded subtree - exact bytes`() {
        val visiblePrefix = (0 until 80).joinToString("") { "* Visible $it\n" }
        val text = visiblePrefix + "* Giant\n" + "body line 1234567890\n".repeat(55_000)
        val foldedEnd = visiblePrefix.length + "* Giant\n".length
        assertTrue(text.toByteArray().size >= 1024 * 1024)
        val editor = Editor(text, listOf(SourceRange(0, foldedEnd)))
        editor.select(point(7))
        assertEquals(accept, editor.type("😀"))
        repeat(5) {
            assertEquals(accept, editor.type("x"))
        }
        assertEquals(6, editor.applied.size)
        assertEquals(foldedEnd + 7, editor.field.text.length)
        // A composing session over the small window, a visibility change in between.
        editor.queue(editor.field.text.replaceRange(7, 7, "w"), point(8), composingAfter = true)
        editor.visibility(SourceRange(0, foldedEnd + 7))
        assertNotNull(editor.session.pendingVisibility)
        assertEquals(accept, editor.propose(editor.field.text.replaceRange(7, 8, "w"), point(8), composingAfter = false))
        assertNull(editor.session.pendingVisibility)
        assertEquals(7, editor.applied.size)
        assertEquals(foldedEnd + 8, editor.field.text.length)
        assertContentEquals(editor.source.toByteArray(), editor.buffer.toBytes())
        assertEquals(text.toByteArray().size + 10, editor.buffer.toBytes().size)
        assertEquals(text.substring(foldedEnd), editor.source.substring(editor.session.projection.runs.last().sourceEnd))
        editor.assertConsistent()
    }

    @Test
    fun `a keystroke reads the window and the edit - never the whole document`() {
        val text = "line of text that is long enough to matter\n".repeat(20_000)
        val windowLength = 2_000
        val window = SourceRange(500_000, 500_000 + windowLength)
        val counted = CountingCharSequence(EditorBuffer.fromText(text).editableText())
        val session = ProjectedEditSession("buf", counted, listOf(window), revealPolicy = ProjectionRevealPolicy.ALL)
        counted.reset()
        // Selection only: the length is checked, no character is read.
        val field = ProjectedValue(session.visibleText, point(100))
        assertTrue(session.observe(field, false, counted).isEmpty())
        assertEquals(0, counted.reads)
        // One keystroke: verify the published projection, compile, verify the next one.
        val candidate = ProjectedValue(field.text.replaceRange(100, 100, "X"), point(101))
        assertEquals(accept, session.requestLive(field, candidate, false))
        val effects = session.observe(candidate, false, counted)
        assertEquals(EditorBuffer.RangeEdit(500_100, 500_100, "X"), (effects.single() as ProjectionEffect.ApplySourceEdit).edit)
        assertTrue(counted.reads <= 6 * windowLength, "read ${counted.reads} characters for a $windowLength-character window")
    }

    /** A source that counts how many characters were read through it. */
    private class CountingCharSequence(private val text: String) : CharSequence {
        var reads = 0
            private set

        fun reset() {
            reads = 0
        }

        override val length: Int get() = text.length

        override fun get(index: Int): Char {
            reads++
            return text[index]
        }

        override fun subSequence(startIndex: Int, endIndex: Int): CharSequence {
            reads += endIndex - startIndex
            return text.subSequence(startIndex, endIndex)
        }
    }

    // ==================================================================
    // Properties against the real buffer
    // ==================================================================

    /**
     * Independent oracle for the LF text [EditorBuffer.replaceRanges] produces
     * for one edit: a plain replacement, plus the final line break it keeps
     * when text is inserted at the end of a document that ends with one.
     */
    private fun oracleText(source: String, start: Int, end: Int, replacement: String): String {
        if (start == end && replacement.isEmpty()) return source
        val normalized = replacement.replace("\r\n", "\n").replace('\r', '\n')
        if (start == end && start == source.length && source.endsWith("\n") && normalized.isNotEmpty() && !normalized.endsWith('\n')) {
            return source + normalized + "\n"
        }
        return source.replaceRange(start, end, normalized)
    }

    @Test
    fun `property - replaceRanges is the LF model the compiler assumes`() {
        val rnd = Random(386)
        val pieces = listOf("a", "b", "\u00e9", " ")
        val replacements = listOf("", "X", "\n", "Y", "\r\n", "\r")
        val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
        repeat(20_000) {
            val lines = List(rnd.nextInt(0, 6)) { List(rnd.nextInt(0, 5)) { pieces[rnd.nextInt(pieces.size)] }.joinToString("") }
            val raw = buildString {
                lines.forEachIndexed { index, line ->
                    append(line)
                    if (index != lines.lastIndex || rnd.nextBoolean()) append(if (rnd.nextBoolean()) "\r\n" else "\n")
                }
            }
            var buffer = EditorBuffer.fromBytes((if (rnd.nextBoolean()) bom else byteArrayOf()) + raw.toByteArray())
            if (rnd.nextInt(4) == 0 && !buffer.endsWithNewline && buffer.lineCount > 0) {
                // The line API leaves a trailing empty line without an ending
                // (review MIN-3): the same bytes as a terminated last line.
                buffer = buffer.insertLine(buffer.lineCount, "")
                assertFalse(buffer.endsWithNewline)
            }
            val source = buffer.editableText()
            val start = rnd.nextInt(source.length + 1)
            val end = rnd.nextInt(start, source.length + 1)
            val replacement = List(rnd.nextInt(0, 4)) { replacements[rnd.nextInt(replacements.size)] }.joinToString("")
            val expected = oracleText(source, start, end, replacement)

            assertEquals(expected, buffer.replaceRanges(listOf(EditorBuffer.RangeEdit(start, end, replacement))).editableText())

            // The model of the compiler: when it adds the final line break, and
            // the view it verifies an edit against.
            val normalized = LfSourceEdit.normalizeLineBreaks(replacement)
            val keepsFinalNewline = LfSourceEdit.keepsFinalNewline(source, start, end, normalized)
            assertEquals(expected != source.replaceRange(start, end, normalized), keepsFinalNewline)
            val view = EditedSource(source, start, end, if (keepsFinalNewline) "$normalized\n" else normalized)
            assertEquals(expected, view.toString())
            assertEquals(expected.length, view.length)

            // A second edit on the result: what the buffer does at its end must
            // follow from the text, not from the way the text was produced.
            val once = buffer.replaceRanges(listOf(EditorBuffer.RangeEdit(start, end, replacement)))
            val secondStart = if (rnd.nextInt(10) < 4) expected.length else rnd.nextInt(expected.length + 1)
            val secondEnd = rnd.nextInt(secondStart, expected.length + 1)
            val second = List(rnd.nextInt(0, 4)) { replacements[rnd.nextInt(replacements.size)] }.joinToString("")
            val twiceExpected = oracleText(expected, secondStart, secondEnd, second)
            val twice = once.replaceRanges(listOf(EditorBuffer.RangeEdit(secondStart, secondEnd, second)))
            assertEquals(twiceExpected, twice.editableText())
            if (secondStart != secondEnd || second.isNotEmpty()) {
                // The identity leaves the buffer as it is — also a form the line API left behind.
                assertEquals(twiceExpected.endsWith("\n"), twice.endsWithNewline)
            }
        }
    }

    /** Visible ranges of a source without the hidden `[hiddenStart, hiddenEnd)`. */
    private fun around(hiddenStart: Int, hiddenEnd: Int, length: Int): List<SourceRange> = buildList {
        if (hiddenStart > 0) add(SourceRange(0, hiddenStart))
        if (hiddenEnd < length) add(SourceRange(hiddenEnd, length))
    }

    /**
     * Drives one proposal through a fresh session and checks what must hold
     * whatever was decided:
     *
     * - at most one source edit, and the real buffer agrees with the oracle for it;
     * - the hidden bytes are the same before and after an accepted edit — nothing
     *   was deleted, nothing skipped, only moved;
     * - field, projection and source agree afterwards;
     * - the source never changes except through the returned edit, and the bytes
     *   keep the BOM and the line-ending style of the document.
     *
     * @param baseSelection selection the field has when the command arrives
     *   (`null`: a collapsed caret at the start, so nothing is clamped)
     * @return `true` when an edit was applied
     */
    private fun proposeAndCheck(
        ranges: List<SourceRange>,
        bytes: ByteArray,
        baseSelection: ProjectionSelection?,
        affinity: ProjectionAffinity,
        visibleStart: Int,
        visibleEnd: Int,
        replacement: String,
        caret: Int,
    ): Boolean {
        val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
        val hadBom = bytes.size >= 3 && bom.contentEquals(bytes.copyOfRange(0, 3))
        val lineBreak = if (String(bytes).contains("\r\n")) "\r\n" else "\n"
        val source = EditorBuffer.fromBytes(bytes).editableText()
        val editor = Editor(source, ranges, bytes = bytes)
        val visible = editor.session.visibleText

        editor.select(point(0))
        if (baseSelection != null) editor.select(baseSelection, affinity)
        val hiddenBefore = editor.session.projection.hiddenRanges()
            .joinToString("") { source.substring(it.start, it.endExclusive) }

        val newText = visible.replaceRange(visibleStart, visibleEnd, replacement)
        val decision = editor.propose(newText, point(caret.coerceIn(0, newText.length)))
        check(decision != stale) { "refused as stale" }

        check(editor.applied.size <= 1) { "more than one edit for one command: ${editor.applied}" }
        editor.checkConsistent()
        if (editor.applied.isNotEmpty()) {
            val edit = editor.applied.single()
            check(oracleText(source, edit.start, edit.end, edit.replacement) == editor.source) {
                "buffer disagrees with the oracle for $edit"
            }
            val hiddenAfter = editor.session.projection.hiddenRanges()
                .joinToString("") { editor.source.substring(it.start, it.endExclusive) }
            check(hiddenAfter == hiddenBefore) { "hidden bytes changed: '$hiddenBefore' became '$hiddenAfter' ($edit)" }
        } else if (decision == reveal) {
            check(editor.source == source) { "a revealed command touched the source" }
        }
        val expected = editor.applied.fold(source) { acc, edit -> oracleText(acc, edit.start, edit.end, edit.replacement) }
        check(expected == editor.source) { "the source changed outside the returned edit" }
        val expectedBytes = (if (hadBom) bom else byteArrayOf()) + expected.replace("\n", lineBreak).toByteArray()
        check(expectedBytes.contentEquals(editor.buffer.toBytes())) { "bytes: BOM or line-ending style changed" }
        return editor.applied.isNotEmpty()
    }

    @Test
    fun `property - exhaustive - an edit inside a run is the same change in the source`() {
        // Every text over {a, b, LF} up to length 4, every hidden range, every
        // replacement inside a visible run.
        val alphabet = listOf("a", "b", "\n")
        val texts = buildList {
            add("")
            var current = listOf("")
            repeat(4) {
                current = current.flatMap { prefix -> alphabet.map { prefix + it } }
                addAll(current)
            }
        }
        var proposals = 0
        var edits = 0
        for (text in texts) {
            val bytes = text.toByteArray()
            for (hiddenStart in 0..text.length) for (hiddenEnd in hiddenStart..text.length) {
                val ranges = around(hiddenStart, hiddenEnd, text.length)
                val projection = VisibleProjection.of("buf", 0L, 0L, text.length, ranges)
                for (run in projection.runs) {
                    for (a in 0..run.sourceLength) for (b in a..run.sourceLength) {
                        for (replacement in listOf("", "X", "\n", "X\n")) {
                            proposals++
                            val start = run.visibleStart + a
                            if (proposeAndCheck(ranges, bytes, null, ProjectionAffinity.START, start, run.visibleStart + b, replacement, start + replacement.length)) {
                                edits++
                            }
                        }
                    }
                }
            }
        }
        assertTrue(proposals > 50_000, "only $proposals proposals")
        assertTrue(edits > 20_000, "only $edits edits")
    }

    @Test
    fun `property - random - any proposal leaves the hidden bytes and the document bytes intact`() {
        val rnd = Random(388)
        val pieces = listOf("a", "b", "\n", "\u00e9", "\u05d0", "😀", "e\u0301", " ")
        val replacements = listOf("", "X", "\n", "X\n", "\r\n", "😀", "\n\n", "ab\n")
        val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
        var edits = 0
        var reveals = 0
        repeat(6_000) {
            // Either a repeating alphabet (hidden bytes can look like visible
            // ones) or a unique character per position (boundaries are exact).
            val length = rnd.nextInt(0, 40)
            val unique = rnd.nextBoolean()
            val text = (0 until length).joinToString("") {
                if (unique) ('ᄀ' + it).toString() else pieces[rnd.nextInt(pieces.size)]
            } + if (rnd.nextBoolean()) "\n" else ""
            val bytes = (if (rnd.nextBoolean()) bom else byteArrayOf()) +
                (if (rnd.nextBoolean()) text.replace("\n", "\r\n") else text).toByteArray()
            val ranges = List(rnd.nextInt(0, 5)) {
                val start = rnd.nextInt(-2, length + 3)
                SourceRange(start, start + rnd.nextInt(0, 12))
            }
            val visibleLength = VisibleProjection.of("buf", 0L, 0L, text.length, ranges).visibleLength
            val x = rnd.nextInt(visibleLength + 1)
            val y = rnd.nextInt(visibleLength + 1)
            val baseSelection = if (rnd.nextBoolean()) point(x) else range(x, y)
            // The command replaces the selection, or something else entirely.
            val from = if (rnd.nextInt(3) == 0) rnd.nextInt(visibleLength + 1) else baseSelection.min
            val to = if (rnd.nextInt(3) == 0) rnd.nextInt(visibleLength + 1) else baseSelection.max
            val replacement = replacements[rnd.nextInt(replacements.size)]
            val edited = proposeAndCheck(
                ranges,
                bytes,
                baseSelection,
                ProjectionAffinity.entries[rnd.nextInt(2)],
                minOf(from, to),
                maxOf(from, to),
                replacement,
                rnd.nextInt(visibleLength + replacement.length + 1),
            )
            if (edited) edits++ else reveals++
        }
        assertTrue(edits > 1_000, "only $edits edits")
    }

    @Test
    fun `property - random - a deletion across the joint is never applied`() {
        val rnd = Random(389)
        var deletions = 0
        repeat(3_000) {
            val length = rnd.nextInt(4, 40)
            val text = (0 until length).joinToString("") { ('ᄀ' + it).toString() } + "\n"
            // Exactly one hidden range inside the document: two runs with a joint.
            val hiddenStart = rnd.nextInt(1, length - 2)
            val hiddenEnd = rnd.nextInt(hiddenStart + 1, length)
            val ranges = around(hiddenStart, hiddenEnd, text.length)
            val projection = VisibleProjection.of("buf", 0L, 0L, text.length, ranges)
            if (projection.runs.size != 2) return@repeat
            val joint = projection.runs[1].visibleStart
            val visible = projection.visibleText(text)
            val width = rnd.nextInt(1, 5)
            val start = joint - width
            val end = joint + width
            if (start < 1 || end > visible.length) return@repeat
            deletions++
            check(!proposeAndCheck(ranges, text.toByteArray(), point(start - 1), ProjectionAffinity.START, start, end, "", start - 1)) {
                "a deletion across the joint was applied"
            }
        }
        assertTrue(deletions > 1_000, "only $deletions cross-joint deletions")
    }
}
