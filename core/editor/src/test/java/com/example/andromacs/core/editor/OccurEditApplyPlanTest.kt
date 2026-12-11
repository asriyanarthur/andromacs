package com.example.andromacs.core.editor

import com.example.andromacs.core.parser.OccurMatch
import com.example.andromacs.core.parser.SearchHighlightSpan
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * TC-2 (S-065 §14, T-366): apply-plan is pure — content guard
 * all-or-nothing against the SNAPSHOT text, bytes outside the dirty lines
 * preserved (separators/CRLF/BOM/final newline), spans rescan of edited
 * lines only. Mutation control: byte-exact expectations catch a separator
 * rewrite, a guard against the edited text (double apply) or a partial
 * apply after a mismatch.
 */
class OccurEditApplyPlanTest {

    private fun match(line: Int, text: String) = OccurMatch(line, text, emptyList())

    private fun utf8(text: String) = text.toByteArray(Charsets.UTF_8)

    private fun bom() = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())

    private fun applied(plan: OccurApplyPlan): OccurApplyPlan.Applied {
        assertIs<OccurApplyPlan.Applied>(plan)
        return plan
    }

    private fun refused(plan: OccurApplyPlan): OccurApplyPlan.Refused {
        assertIs<OccurApplyPlan.Refused>(plan)
        return plan
    }

    // ------------------------------------------------------------------
    // Byte fidelity
    // ------------------------------------------------------------------

    @Test
    fun `applied plan replaces only the dirty line bytes`() {
        val target = EditorBuffer.fromText("alpha\nbeta\ngamma\n")
        val plan = OccurEditApply.planApply(
            snapshot = listOf(match(1, "beta")),
            edits = mapOf(1 to "BETA"),
            targetKind = OccurApplyTargetKind.FILE,
            target = target,
        )
        val result = applied(plan)
        assertContentEquals(utf8("alpha\nBETA\ngamma\n"), result.buffer.toBytes())
        assertEquals(listOf(1), result.appliedLines)
    }

    @Test
    fun `CRLF separators of edited and untouched lines survive`() {
        val target = EditorBuffer.fromBytes(utf8("alpha\r\nbeta\r\ngamma\r\n"))
        val plan = OccurEditApply.planApply(
            listOf(match(1, "beta")), mapOf(1 to "BETA"),
            OccurApplyTargetKind.FILE, target,
        )
        assertContentEquals(utf8("alpha\r\nBETA\r\ngamma\r\n"), applied(plan).buffer.toBytes())
    }

    @Test
    fun `mixed endings BOM and missing final newline are preserved`() {
        val bytes = bom() + utf8("a\r\nb\nc\r\nd")
        val target = EditorBuffer.fromBytes(bytes)
        val plan = OccurEditApply.planApply(
            listOf(match(1, "b"), match(3, "d")),
            mapOf(1 to "B", 3 to "DD"),
            OccurApplyTargetKind.FILE, target,
        )
        assertContentEquals(bom() + utf8("a\r\nB\nc\r\nDD"), applied(plan).buffer.toBytes())
    }

    @Test
    fun `final newline state follows the document when last line edited`() {
        val withNl = EditorBuffer.fromText("a\nb\n")
        val planNl = OccurEditApply.planApply(
            listOf(match(1, "b")), mapOf(1 to "B"), OccurApplyTargetKind.FILE, withNl,
        )
        assertContentEquals(utf8("a\nB\n"), applied(planNl).buffer.toBytes())

        val noNl = EditorBuffer.fromText("a\nb")
        val planNo = OccurEditApply.planApply(
            listOf(match(1, "b")), mapOf(1 to "B"), OccurApplyTargetKind.FILE, noNl,
        )
        assertContentEquals(utf8("a\nB"), applied(planNo).buffer.toBytes())
    }

    @Test
    fun `absolute numbers apply beyond a narrowed snapshot`() {
        // Snapshot holds line 5 only; the target is the WHOLE document.
        val target = EditorBuffer.fromText("l0\nl1\nl2\nl3\nl4\nl5\nl6\n")
        val plan = OccurEditApply.planApply(
            listOf(match(5, "l5")), mapOf(5 to "EDIT"),
            OccurApplyTargetKind.BUFFER, target,
        )
        assertContentEquals(utf8("l0\nl1\nl2\nl3\nl4\nEDIT\nl6\n"), applied(plan).buffer.toBytes())
    }

    @Test
    fun `multiple dirty lines apply in one pass regardless of map order`() {
        val target = EditorBuffer.fromText("l0\nl1\nl2\nl3\nl4\nl5\n")
        val edits = LinkedHashMap<Int, String>().apply {
            put(5, "FIVE")
            put(1, "ONE")
        }
        val plan = OccurEditApply.planApply(
            listOf(match(1, "l1"), match(5, "l5")), edits,
            OccurApplyTargetKind.BUFFER, target,
        )
        val result = applied(plan)
        assertEquals(listOf(1, 5), result.appliedLines)
        assertContentEquals(utf8("l0\nONE\nl2\nl3\nl4\nFIVE\n"), result.buffer.toBytes())
    }

    @Test
    fun `adjacent dirty lines keep their own separators`() {
        val target = EditorBuffer.fromBytes(utf8("a\r\nb\nc\r\nd\n"))
        val plan = OccurEditApply.planApply(
            listOf(match(1, "b"), match(2, "c")),
            mapOf(1 to "B", 2 to "C"),
            OccurApplyTargetKind.FILE, target,
        )
        assertContentEquals(utf8("a\r\nB\nC\r\nd\n"), applied(plan).buffer.toBytes())
    }

    @Test
    fun `target kind does not change the pure plan`() {
        val target = EditorBuffer.fromText("a\nb\n")
        val snapshot = listOf(match(1, "b"))
        val edits = mapOf(1 to "B")
        val asBuffer = applied(
            OccurEditApply.planApply(snapshot, edits, OccurApplyTargetKind.BUFFER, target),
        )
        val asFile = applied(
            OccurEditApply.planApply(snapshot, edits, OccurApplyTargetKind.FILE, target),
        )
        assertContentEquals(asBuffer.buffer.toBytes(), asFile.buffer.toBytes())
    }

    // ------------------------------------------------------------------
    // Content guard — all-or-nothing
    // ------------------------------------------------------------------

    @Test
    fun `guard refuses the whole package when any dirty line changed`() {
        // Line 1 already differs from the snapshot; line 2 is clean.
        val target = EditorBuffer.fromText("alpha\nCHANGED\ngamma\n")
        val plan = OccurEditApply.planApply(
            listOf(match(1, "beta"), match(2, "gamma")),
            mapOf(1 to "X", 2 to "Y"),
            OccurApplyTargetKind.FILE, target,
        )
        val refusal = refused(plan)
        assertEquals(OccurApplyPlan.Refusal.LINE_CHANGED, refusal.reason)
        assertEquals(1, refusal.line)
        // Nothing is applied — the target bytes are untouched (pure plan).
        assertContentEquals(utf8("alpha\nCHANGED\ngamma\n"), target.toBytes())
    }

    @Test
    fun `guard compares against snapshot text not edited text`() {
        // Target already carries the EDITED value (a second apply): the
        // snapshot text differs, so the guard must refuse (ред. F-5).
        val target = EditorBuffer.fromText("alpha\nBETA\n")
        val plan = OccurEditApply.planApply(
            listOf(match(1, "beta")), mapOf(1 to "BETA"),
            OccurApplyTargetKind.BUFFER, target,
        )
        assertEquals(OccurApplyPlan.Refusal.LINE_CHANGED, refused(plan).reason)
    }

    @Test
    fun `missing line refuses the package`() {
        val target = EditorBuffer.fromText("alpha\n")
        val plan = OccurEditApply.planApply(
            listOf(match(5, "beta")), mapOf(5 to "X"),
            OccurApplyTargetKind.FILE, target,
        )
        val refusal = refused(plan)
        assertEquals(OccurApplyPlan.Refusal.LINE_MISSING, refusal.reason)
        assertEquals(5, refusal.line)
    }

    @Test
    fun `first offending line in sorted order is reported`() {
        val target = EditorBuffer.fromText("x\ny\nz\n")
        val plan = OccurEditApply.planApply(
            listOf(match(0, "a"), match(2, "c")),
            mapOf(2 to "C", 0 to "A"),
            OccurApplyTargetKind.FILE, target,
        )
        assertEquals(0, refused(plan).line)
    }

    @Test
    fun `empty edits return the target unchanged`() {
        val target = EditorBuffer.fromText("a\nb\n")
        val plan = OccurEditApply.planApply(
            listOf(match(0, "a")), emptyMap(), OccurApplyTargetKind.BUFFER, target,
        )
        val result = applied(plan)
        assertSame(target, result.buffer)
        assertTrue(result.appliedLines.isEmpty())
    }

    @Test
    fun `edit value with a newline violates the caller contract`() {
        val target = EditorBuffer.fromText("a\nb\n")
        assertFailsWith<IllegalArgumentException> {
            OccurEditApply.planApply(
                listOf(match(1, "b")), mapOf(1 to "B\nX"),
                OccurApplyTargetKind.FILE, target,
            )
        }
    }

    @Test
    fun `edit value with a lone CR is a refusal value, not an exception`() {
        // Ревью M86 (находка 8): строка EDITOR-скана может нести одинокий CR
        // (EditorBuffer делит строки только по `\n`); `replaceRanges` превратил
        // бы его в перенос строки — пакет отказывает целиком, ничего не записано.
        val target = EditorBuffer.fromBytes("head\r\ntail\r\nx\ry\r\n".toByteArray())
        assertEquals("x\ry", target.lines[2])
        val plan = OccurEditApply.planApply(
            listOf(match(2, "x\ry")), mapOf(2 to "Xx\ry"),
            OccurApplyTargetKind.FILE, target,
        )
        assertEquals(OccurApplyPlan.Refused(OccurApplyPlan.Refusal.UNSUPPORTED_LINE, 2), plan)
    }

    @Test
    fun `edit line outside the snapshot violates the caller contract`() {
        val target = EditorBuffer.fromText("a\nb\n")
        assertFailsWith<IllegalArgumentException> {
            OccurEditApply.planApply(
                listOf(match(0, "a")), mapOf(1 to "B"),
                OccurApplyTargetKind.FILE, target,
            )
        }
    }

    @Test
    fun `partial narrowing edits only the visible prefix and preserves the hidden suffix`() {
        val target = EditorBuffer.fromText("head\nrowA* C\n")
        val partial = OccurMatch(1, "rowA", emptyList(), sourceText = "rowA* C")

        val result = applied(
            OccurEditApply.planApply(
                listOf(partial),
                mapOf(1 to "rowAX"),
                OccurApplyTargetKind.BUFFER,
                target,
            ),
        )
        assertContentEquals(utf8("head\nrowAX* C\n"), result.buffer.toBytes())

        val rescanned = OccurEditApply.rescanMatches("rowA", listOf(partial), mapOf(1 to "rowAX"))
        assertEquals("rowAX", rescanned.single().text)
        assertEquals("rowAX* C", rescanned.single().sourceText)
        assertEquals(listOf(SearchHighlightSpan(0, 4)), rescanned.single().spans)
    }

    @Test
    fun `partial narrowing guard still refuses a changed hidden suffix`() {
        val partial = OccurMatch(1, "rowA", emptyList(), sourceText = "rowA* C")
        val target = EditorBuffer.fromText("head\nrowA* C CHANGED\n")

        val plan = OccurEditApply.planApply(
            listOf(partial),
            mapOf(1 to "rowAX"),
            OccurApplyTargetKind.BUFFER,
            target,
        )

        assertEquals(OccurApplyPlan.Refusal.LINE_CHANGED, refused(plan).reason)
        assertContentEquals(utf8("head\nrowA* C CHANGED\n"), target.toBytes())
    }

    // ------------------------------------------------------------------
    // Spans rescan (AC-3)
    // ------------------------------------------------------------------

    @Test
    fun `rescan updates spans of edited lines only`() {
        val matches = listOf(
            OccurMatch(0, "foo bar", listOf(SearchHighlightSpan(0, 3))),
            OccurMatch(2, "foo foo", listOf(SearchHighlightSpan(0, 3), SearchHighlightSpan(4, 7))),
        )
        val rescanned = OccurEditApply.rescanMatches("foo", matches, mapOf(2 to "foo X foo Y"))
        // Untouched match is the same instance.
        assertSame(matches[0], rescanned[0])
        assertEquals("foo X foo Y", rescanned[1].text)
        assertEquals(
            listOf(SearchHighlightSpan(0, 3), SearchHighlightSpan(6, 9)),
            rescanned[1].spans,
        )
        assertEquals(2, rescanned[1].line)
    }

    @Test
    fun `line that stopped matching stays with empty spans`() {
        val matches = listOf(OccurMatch(0, "foo bar", listOf(SearchHighlightSpan(0, 3))))
        val rescanned = OccurEditApply.rescanMatches("foo", matches, mapOf(0 to "bar"))
        assertEquals(1, rescanned.size)
        assertEquals("bar", rescanned[0].text)
        assertTrue(rescanned[0].spans.isEmpty())
    }

    @Test
    fun `rescan finds new occurrences after an edit`() {
        val matches = listOf(OccurMatch(1, "foo", listOf(SearchHighlightSpan(0, 3))))
        val rescanned = OccurEditApply.rescanMatches("foo", matches, mapOf(1 to "foofoo"))
        assertEquals(
            listOf(SearchHighlightSpan(0, 3), SearchHighlightSpan(3, 6)),
            rescanned[0].spans,
        )
    }

    @Test
    fun `rescan without edits returns the same list`() {
        val matches = listOf(match(0, "foo"))
        assertSame(matches, OccurEditApply.rescanMatches("foo", matches, emptyMap()))
    }

    // ------------------------------------------------------------------
    // Core flow: state → plan → rescan
    // ------------------------------------------------------------------

    @Test
    fun `state edits feed the plan and the rescan end to end`() {
        val target = EditorBuffer.fromText("head\nfoo one\ntail\nfoo two\n")
        val matches = listOf(
            OccurMatch(1, "foo one", listOf(SearchHighlightSpan(0, 3))),
            OccurMatch(3, "foo two", listOf(SearchHighlightSpan(0, 3))),
        )
        val state = OccurEditState.enter(matches, pointLine = 1)
            .withPoint(1, 3)
            .insert("X")
        assertEquals(mapOf(1 to "fooX one"), state.editedTexts)

        val plan = OccurEditApply.planApply(
            matches, state.editedTexts, OccurApplyTargetKind.BUFFER, target,
        )
        val result = applied(plan)
        assertContentEquals(utf8("head\nfooX one\ntail\nfoo two\n"), result.buffer.toBytes())

        val updated = OccurEditApply.rescanMatches("foo", matches, state.editedTexts)
        assertEquals("fooX one", updated[0].text)
        assertEquals(listOf(SearchHighlightSpan(0, 3)), updated[0].spans)
        assertSame(matches[1], updated[1])
    }
}
