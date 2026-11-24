package com.example.andromacs.feature.projectreplace

import com.example.andromacs.core.io.ContentSearchHit
import com.example.andromacs.core.io.ContentSearchScanResult
import com.example.andromacs.core.parser.SearchMode
import java.util.regex.Pattern
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM tests of the project-replace dry-run plan (S-044 FR-R2.1, T-257):
 * scan query semantics (literal quoting, case sensitivity), file grouping in
 * scan order and the honest pass-through of the scan limits/truncated.
 */
class ProjectReplacePlanTest {

    private fun hit(path: String, line: Int, text: String) =
        ContentSearchHit(filePath = path, startLine = line, text = text, spans = emptyList())

    @Test
    fun `literal query quotes the pattern and stays regex-mode`() {
        val query = ProjectReplaceScan.query("a.b", regexMode = false)
        assertEquals(SearchMode.REGEX, query.mode)
        assertEquals(Pattern.quote("a.b"), query.pattern)
        // Quoted metacharacters match literally, case-SENSITIVELY (the
        // ReplaceEngine literal rule — unlike the TEXT mode of S-020).
        assertTrue(Pattern.compile(query.pattern).matcher("a.b").find())
        assertFalse(Pattern.compile(query.pattern).matcher("axb").find())
        assertFalse(Pattern.compile(query.pattern).matcher("A.B").find())
    }

    @Test
    fun `regex query keeps the raw pattern`() {
        val query = ProjectReplaceScan.query("(a)(b)", regexMode = true)
        assertEquals(SearchMode.REGEX, query.mode)
        assertEquals("(a)(b)", query.pattern)
    }

    @Test
    fun `plan groups hits by file in first-hit order`() {
        val result = ContentSearchScanResult(
            hits = listOf(
                hit("b.org", 4, "x"),
                hit("a.org", 1, "x"),
                hit("b.org", 9, "x"),
            ),
            filesScanned = 3,
        )
        val plan = ProjectReplaceScan.buildPlan(result)
        assertEquals(
            listOf(
                ProjectReplaceFilePlan("b.org", hitCount = 2, firstLine = 4),
                ProjectReplaceFilePlan("a.org", hitCount = 1, firstLine = 1),
            ),
            plan.files,
        )
        assertEquals(3, plan.totalHits)
        assertEquals(result.hits, plan.hits)
        assertFalse(plan.truncated)
    }

    @Test
    fun `limits and truncated pass through honestly`() {
        val result = ContentSearchScanResult(
            hits = listOf(hit("a.org", 0, "x")),
            truncated = true,
            filesScanned = 500,
            skippedFiles = 2,
        )
        val plan = ProjectReplaceScan.buildPlan(result)
        assertTrue(plan.truncated)
        assertEquals(500, plan.filesScanned)
        assertEquals(2, plan.skippedFiles)
    }

    @Test
    fun `empty scan builds an empty plan`() {
        val plan = ProjectReplaceScan.buildPlan(ContentSearchScanResult())
        assertTrue(plan.files.isEmpty())
        assertTrue(plan.hits.isEmpty())
        assertEquals(0, plan.totalHits)
        assertFalse(plan.truncated)
    }
}
