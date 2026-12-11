package com.example.andromacs.core.parser

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Pure line scan of `M-x occur` (S-041 FR-O2, TC-1, T-237). */
class OccurScanTest {

    @Test
    fun `every occurrence in one line becomes one match with all spans`() {
        val result = OccurScan.scan(listOf("TODO a TODO b"), "TODO")

        val success = assertIs<OccurScanResult.Success>(result)
        assertFalse(success.truncated)
        assertEquals(
            listOf(
                OccurMatch(
                    line = 0,
                    text = "TODO a TODO b",
                    spans = listOf(SearchHighlightSpan(0, 4), SearchHighlightSpan(7, 11)),
                ),
            ),
            success.matches,
        )
    }

    @Test
    fun `line numbers are absolute even when the scan starts inside a narrowing`() {
        val lines = listOf("intro", "TODO one", "body", "TODO two")

        val matches = assertIs<OccurScanResult.Success>(OccurScan.scan(lines, "TODO", startIndex = 1))
            .matches

        assertEquals(listOf(1, 3), matches.map { it.line })
        assertEquals(listOf("TODO one", "TODO two"), matches.map { it.text })
    }

    @Test
    fun `end index is exclusive`() {
        val lines = listOf("TODO zero", "TODO one", "TODO two")

        val matches = assertIs<OccurScanResult.Success>(
            OccurScan.scan(lines, "TODO", startIndex = 1, endIndex = 2),
        ).matches

        assertEquals(listOf(1), matches.map { it.line })
    }

    @Test
    fun `empty or blank query scans nothing and is not an error`() {
        val lines = listOf("anything", "else")

        assertEquals(
            OccurScanResult.Success(emptyList(), truncated = false),
            OccurScan.scan(lines, ""),
        )
        assertEquals(
            OccurScanResult.Success(emptyList(), truncated = false),
            OccurScan.scan(lines, "   "),
        )
    }

    @Test
    fun `empty buffer yields an empty success`() {
        assertEquals(
            OccurScanResult.Success(emptyList(), truncated = false),
            OccurScan.scan(emptyList(), "TODO"),
        )
    }

    @Test
    fun `a line without matches is skipped, an empty line does not match`() {
        val lines = listOf("nothing here", "", "TODO fix it")

        val matches = assertIs<OccurScanResult.Success>(OccurScan.scan(lines, "TODO")).matches

        assertEquals(listOf(2), matches.map { it.line })
    }

    @Test
    fun `invalid regex is a typed error, not an exception`() {
        val result = OccurScan.scan(listOf("anything"), "(")

        val error = assertIs<OccurScanResult.InvalidRegex>(result)
        assertTrue(error.message.isNotEmpty())
    }

    @Test
    fun `invalid regex is reported even when the range is empty`() {
        val result = OccurScan.scan(listOf("anything"), "[", startIndex = 1, endIndex = 1)

        assertIs<OccurScanResult.InvalidRegex>(result)
    }

    @Test
    fun `more matches than the limit are truncated, the first ones are returned`() {
        val lines = listOf("TODO one", "TODO two", "TODO three")

        val success = assertIs<OccurScanResult.Success>(OccurScan.scan(lines, "TODO", limit = 2))

        assertTrue(success.truncated)
        assertEquals(listOf(0, 1), success.matches.map { it.line })
    }

    @Test
    fun `exactly the limit is not truncated`() {
        val lines = listOf("TODO one", "TODO two")

        val success = assertIs<OccurScanResult.Success>(OccurScan.scan(lines, "TODO", limit = 2))

        assertFalse(success.truncated)
        assertEquals(2, success.matches.size)
    }

    @Test
    fun `the range is clamped to the buffer bounds`() {
        val lines = listOf("TODO one", "TODO two")

        val matches = assertIs<OccurScanResult.Success>(
            OccurScan.scan(lines, "TODO", startIndex = -5, endIndex = 99),
        ).matches

        assertEquals(listOf(0, 1), matches.map { it.line })
    }

    @Test
    fun `start at or after the end yields an empty success`() {
        val lines = listOf("TODO one", "TODO two")

        assertEquals(
            OccurScanResult.Success(emptyList(), truncated = false),
            OccurScan.scan(lines, "TODO", startIndex = 2, endIndex = 1),
        )
        assertEquals(
            OccurScanResult.Success(emptyList(), truncated = false),
            OccurScan.scan(lines, "TODO", startIndex = 10, endIndex = 20),
        )
    }

    @Test
    fun `cyrillic and unicode text is matched with correct spans`() {
        val lines = listOf("Привет мир", "TODO: проверить мир")

        val matches = assertIs<OccurScanResult.Success>(OccurScan.scan(lines, "мир")).matches

        assertEquals(listOf(0, 1), matches.map { it.line })
        assertEquals(listOf(SearchHighlightSpan(7, 10)), matches[0].spans)
        assertEquals(listOf(SearchHighlightSpan(16, 19)), matches[1].spans)
    }

    @Test
    fun `partial narrowing searches only the visible prefix and retains the source line`() {
        val lines = listOf("* B", "body", "rowA* C HIDDEN_NEEDLE")

        val hidden = assertIs<OccurScanResult.Success>(
            OccurScan.scan(lines, "HIDDEN_NEEDLE", accessibleEndOffset = 13),
        )
        assertEquals(emptyList<OccurMatch>(), hidden.matches)

        val visible = assertIs<OccurScanResult.Success>(
            OccurScan.scan(lines, "rowA|HIDDEN_NEEDLE", accessibleEndOffset = 13),
        ).matches.single()
        assertEquals(2, visible.line)
        assertEquals("rowA", visible.text)
        assertEquals("rowA* C HIDDEN_NEEDLE", visible.sourceText)
        assertEquals(listOf(SearchHighlightSpan(0, 4)), visible.spans)
    }

    @Test
    fun `matching is case sensitive unless the pattern says otherwise`() {
        val lines = listOf("Fix the Door", "fix the door")

        val sensitive = assertIs<OccurScanResult.Success>(OccurScan.scan(lines, "Door")).matches
        val insensitive = assertIs<OccurScanResult.Success>(
            OccurScan.scan(lines, "(?i)door"),
        ).matches

        assertEquals(listOf(0), sensitive.map { it.line })
        assertEquals(listOf(0, 1), insensitive.map { it.line })
    }
}
