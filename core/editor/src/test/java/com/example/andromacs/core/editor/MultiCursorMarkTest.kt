package com.example.andromacs.core.editor

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * TC-3 (S-064 §14, T-362): marking algorithms by P-009 §1 canon —
 * edit-lines (column/short lines/direction), mark-next/previous (case,
 * no wrap, orientation, search anchor order), mark-all (all except master),
 * package errors as values, cursor limit. Mutation control: the m-1 repro
 * (previous searches from the EARLIEST cursor) and exact-offset assertions.
 */
class MultiCursorMarkTest {

    private fun buffer(text: String) = EditorBuffer.fromText(text)

    private fun ok(outcome: MarkOutcome): List<FakeCursor> {
        assertIs<MarkOutcome.Ok>(outcome)
        return outcome.cursors
    }

    private fun err(outcome: MarkOutcome): String {
        assertIs<MarkOutcome.Err>(outcome)
        return outcome.message
    }

    // ---- edit-lines -----------------------------------------------------

    @Test
    fun `edit-lines puts cursors at the point column`() {
        val b = buffer("foo bar\nfoo baz\nfoo qux\n")
        // mark 0 (line 0), point 10 (line 1 col 2) → fake at line 0 col 2.
        val out = MultiCursorState.editLines(b, mark = 0, point = 10)
        assertEquals(listOf(FakeCursor(2)), ok(out))
    }

    @Test
    fun `edit-lines direction up mirrors down`() {
        val b = buffer("foo bar\nfoo baz\nfoo qux\n")
        // point 2 (line 0 col 2), mark 10 (line 1): fake on line 1 at col 2.
        val out = MultiCursorState.editLines(b, mark = 10, point = 2)
        assertEquals(listOf(FakeCursor(10)), ok(out))
    }

    @Test
    fun `edit-lines short line gets cursor at its end`() {
        val b = buffer("aaaa\nb\ncccc\n")
        // point 9 (line 2 col 2) → column 2; line 0 pos 2, line 1 "b" → end 6.
        val out = MultiCursorState.editLines(b, mark = 3, point = 9)
        assertEquals(listOf(FakeCursor(2), FakeCursor(6)), ok(out))
    }

    @Test
    fun `edit-lines at point-max uses the last line length (T-365 repro)`() {
        // Колонка point-max — длина последней строки (2): fake строки 0 в 2,
        // строки 1 — её конец (7); master (8) исключён.
        val out = MultiCursorState.editLines(buffer("aaaa\nbb\n"), mark = 0, point = 8)
        assertEquals(listOf(FakeCursor(2), FakeCursor(7)), ok(out))
    }

    @Test
    fun `edit-lines without mark is an error value`() {
        val b = buffer("a\nb\n")
        assertEquals("Mark a set of lines first", err(MultiCursorState.editLines(b, null, 0)))
    }

    @Test
    fun `edit-lines excludes the master position`() {
        val b = buffer("aa\nbb\n")
        // mark 0, point 3 (line 1 col 0): line 0 fake 0, line 1 == point excluded.
        val out = MultiCursorState.editLines(b, mark = 0, point = 3)
        assertEquals(listOf(FakeCursor(0)), ok(out))
    }

    // ---- mark-next ------------------------------------------------------

    @Test
    fun `mark-next finds the next occurrence forward from the farthest cursor`() {
        val b = buffer("foo bar\nfoo baz\n")
        val out = MultiCursorState.markNextLikeThis(b, MasterCursor(3, 0), emptyList(), "foo")
        assertEquals(listOf(FakeCursor(11, 8)), ok(out))
    }

    @Test
    fun `mark-next searches from the farthest fake, not master`() {
        val b = buffer("foo foo foo\n")
        val out = MultiCursorState.markNextLikeThis(
            b, MasterCursor(3, 0), listOf(FakeCursor(7, 4)), "foo",
        )
        // Cumulative: existing fake kept, new one added after the farthest.
        assertEquals(listOf(FakeCursor(7, 4), FakeCursor(11, 8)), ok(out))
    }

    @Test
    fun `mark-next is case-sensitive`() {
        val b = buffer("foo foo\n")
        assertEquals(
            "no more matches found.",
            err(MultiCursorState.markNextLikeThis(b, MasterCursor(3, 0), emptyList(), "FOO")),
        )
    }

    @Test
    fun `mark-next does not wrap`() {
        val b = buffer("foo\n")
        assertEquals(
            "no more matches found.",
            err(MultiCursorState.markNextLikeThis(b, MasterCursor(3, 0), emptyList(), "foo")),
        )
    }

    @Test
    fun `mark-next keeps backward region orientation`() {
        val b = buffer("foo foo\n")
        // Master point 0, mark 3 → backward; new cursor point 4, mark 7.
        val out = MultiCursorState.markNextLikeThis(b, MasterCursor(0, 3), emptyList(), "foo")
        assertEquals(listOf(FakeCursor(4, 7)), ok(out))
    }

    @Test
    fun `mark-next without region adds next line at the same column`() {
        val b = buffer("aaa\nbbb\nccc\n")
        val out = MultiCursorState.markNextLikeThis(b, MasterCursor(1), emptyList(), null)
        assertEquals(listOf(FakeCursor(5)), ok(out))
    }

    @Test
    fun `mark-next without region at last line is an error`() {
        val b = buffer("aaa\nbbb\n")
        assertEquals(
            "no more matches found.",
            err(MultiCursorState.markNextLikeThis(b, MasterCursor(5), emptyList(), null)),
        )
    }

    @Test
    fun `mark-next respects narrowing bounds`() {
        val b = buffer("foo foo\n")
        assertEquals(
            "no more matches found.",
            err(MultiCursorState.markNextLikeThis(b, MasterCursor(3, 0), emptyList(), "foo", pointMax = 5)),
        )
    }

    // ---- mark-previous --------------------------------------------------

    @Test
    fun `mark-previous searches backward from the EARLIEST cursor (m-1 repro)`() {
        val b = buffer("foo foo foo\n")
        // Cursors on occurrences 1 and 3; previous must NOT find occurrence 2
        // between them — search starts before the earliest (occurrence 1).
        assertEquals(
            "no more matches found.",
            err(
                MultiCursorState.markPreviousLikeThis(
                    b, MasterCursor(3, 0), listOf(FakeCursor(11, 8)), "foo",
                ),
            ),
        )
    }

    @Test
    fun `mark-previous finds the earlier occurrence`() {
        val b = buffer("foo foo\n")
        val out = MultiCursorState.markPreviousLikeThis(b, MasterCursor(7, 4), emptyList(), "foo")
        assertEquals(listOf(FakeCursor(3, 0)), ok(out))
    }

    @Test
    fun `mark-previous without region adds previous line at the same column`() {
        val b = buffer("aaa\nbbb\nccc\n")
        val out = MultiCursorState.markPreviousLikeThis(b, MasterCursor(5), emptyList(), null)
        assertEquals(listOf(FakeCursor(1)), ok(out))
    }

    @Test
    fun `mark-previous without region at point-max uses the last line length (T-365 repro)`() {
        // Emacs current-column at point-max = длина последней строки (2), не
        // 3 (финальный \n не символ строки): fake на строке 0 в колонке 2.
        val b = buffer("aaaa\nbb\n")
        val out = MultiCursorState.markPreviousLikeThis(b, MasterCursor(8), emptyList(), null)
        assertEquals(listOf(FakeCursor(2)), ok(out))
    }

    @Test
    fun `mark-previous match must end before earliest region start (M-1 review M85)`() {
        // Канон search-backward от 2: совпадение [0,2); перекрывающее [1,3)
        // залезало бы в регион master [2,4).
        val b = buffer("aaaa\n")
        val out = MultiCursorState.markPreviousLikeThis(b, MasterCursor(4, 2), emptyList(), "aa")
        assertEquals(listOf(FakeCursor(2, 0)), ok(out))
    }

    // ---- mark-all -------------------------------------------------------

    @Test
    fun `mark-all does not produce overlapping regions (M-1 review M85)`() {
        val b = buffer("aaaa\n")
        // master-регион [1,3): оба неперекрывающихся совпадения [0,2)/[2,4)
        // пересекают его → пропускаются (предусловие replaceRanges FR-2).
        val out = MultiCursorState.markAllLikeThis(b, MasterCursor(3, 1), "aa")
        val cursors = ok(out)
        val ranges = (cursors.map { it.regionStart to it.regionEnd } + listOf(1 to 3))
            .sortedBy { it.first }
        for (i in 0 until ranges.size - 1) {
            assertTrue(ranges[i].second <= ranges[i + 1].first)
        }
        assertTrue(cursors.isEmpty())
    }

    @Test
    fun `mark-all steps from match end, not match start (M-1 review M85)`() {
        val b = buffer("aaaa\n")
        // master [0,2): совпадение 0 исключено (master), [2,4) — следующее
        // НЕперекрывающееся; шаг +1 дал бы пересекающееся [1,3).
        val out = MultiCursorState.markAllLikeThis(b, MasterCursor(2, 0), "aa")
        assertEquals(listOf(FakeCursor(4, 2)), ok(out))
    }

    @Test
    fun `mark-all marks every occurrence except master`() {
        val b = buffer("foo foo foo\n")
        val out = MultiCursorState.markAllLikeThis(b, MasterCursor(3, 0), "foo")
        assertEquals(listOf(FakeCursor(7, 4), FakeCursor(11, 8)), ok(out))
    }

    @Test
    fun `mark-all excludes master position even unmarked`() {
        val b = buffer("foo foo foo\n")
        val out = MultiCursorState.markAllLikeThis(b, MasterCursor(4), "foo")
        assertEquals(listOf(FakeCursor(3, 0), FakeCursor(11, 8)), ok(out))
    }

    @Test
    fun `mark-all empty region is an error value`() {
        val b = buffer("foo\n")
        assertEquals(
            "Mark a region to match first.",
            err(MultiCursorState.markAllLikeThis(b, MasterCursor(0), "")),
        )
    }

    @Test
    fun `mark-all keeps backward orientation`() {
        val b = buffer("foo foo\n")
        val out = MultiCursorState.markAllLikeThis(b, MasterCursor(0, 3), "foo")
        assertEquals(listOf(FakeCursor(4, 7)), ok(out))
    }

    // ---- limit (m-5: total count includes master) -----------------------

    @Test
    fun `limit 1000 total — 999 fakes ok, 1000 fakes refused`() {
        val atLimit = buffer(List(1000) { "x" }.joinToString("\n") + "\n")
        val out = MultiCursorState.markAllLikeThis(atLimit, MasterCursor(1, 0), "x")
        assertEquals(999, ok(out).size) // total 1000 — allowed
        val overLimit = buffer(List(1001) { "x" }.joinToString("\n") + "\n")
        val refused = MultiCursorState.markAllLikeThis(overLimit, MasterCursor(1, 0), "x")
        assertTrue(err(refused).contains("1000"))
    }

    @Test
    fun `edit-lines over limit is refused`() {
        val b = buffer(List(1001) { "x" }.joinToString("\n") + "\n")
        val last = MultiCursorState.editableLength(b) - 1
        val refused = MultiCursorState.editLines(b, mark = 0, point = last)
        assertTrue(err(refused).contains("1000"))
    }
}