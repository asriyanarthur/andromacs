package com.example.andromacs.core.io

import com.example.andromacs.core.io.mirror.MirrorStore
import com.example.andromacs.core.parser.Headline
import com.example.andromacs.core.parser.OrgDocument
import com.example.andromacs.core.parser.SearchMode
import com.example.andromacs.core.parser.SearchQuery
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * JVM tests for [MirrorContentSearch] on a temporary mirror (S-020 FR-B4…B7,
 * T-113). No Android SDK or Rust core is involved: the document model is a
 * fake provider.
 */
class MirrorContentSearchTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private lateinit var store: MirrorStore
    private lateinit var search: MirrorContentSearch

    @Before
    fun setUp() {
        store = MirrorStore(File(temporaryFolder.root, "mirror"))
        search = MirrorContentSearch(store)
    }

    @Test
    fun `text mode finds lines in the file body, not only in headlines`() {
        store.writeAtomically(ROOT_ID, "a.org", "* Head\nbuy milk\n".toByteArray())
        store.writeAtomically(ROOT_ID, "b.org", "* Other\nnothing here\n".toByteArray())

        val result = search.scanAll(ROOT_ID, SearchQuery("milk"))

        assertEquals(1, result.matchCount)
        val hit = result.hits.single()
        assertEquals("a.org", hit.filePath)
        assertEquals(1, hit.startLine)
        assertEquals("buy milk", hit.text)
        assertFalse(result.truncated)
        assertEquals(2, result.filesScanned)
        assertEquals(0, result.skippedFiles)
    }

    @Test
    fun `regex mode matches occurrences and reports highlight spans`() {
        store.writeAtomically(ROOT_ID, "a.org", "* Head\nTODO buy milk\nDONE nothing\n".toByteArray())

        val result = search.scanAll(
            ROOT_ID,
            SearchQuery("buy milk", mode = SearchMode.REGEX),
        )

        assertEquals(1, result.matchCount)
        assertEquals(5, result.hits.single().spans.single().start)
        assertEquals(13, result.hits.single().spans.single().endExclusive)
    }

    @Test
    fun `invalid regex is a value and stops the pass`() {
        store.writeAtomically(ROOT_ID, "a.org", "* Head\nbuy milk\n".toByteArray())

        val result = search.scanAll(
            ROOT_ID,
            SearchQuery("[", mode = SearchMode.REGEX),
        )

        assertTrue(result.hits.isEmpty())
        assertTrue(result.invalidRegexMessage != null)
        assertEquals(0, result.filesScanned)
    }

    @Test
    fun `match limit truncates honestly`() {
        store.writeAtomically(ROOT_ID, "a.org", "hit\nhit\nhit\n".toByteArray())
        val limited = MirrorContentSearch(
            store,
            limits = ContentSearchLimits(maxMatches = 2),
        )

        val result = limited.scanAll(ROOT_ID, SearchQuery("hit"))

        assertEquals(2, result.matchCount)
        assertTrue(result.truncated)
    }

    @Test
    fun `file limit truncates honestly`() {
        store.writeAtomically(ROOT_ID, "a.org", "hit\n".toByteArray())
        store.writeAtomically(ROOT_ID, "b.org", "hit\n".toByteArray())
        store.writeAtomically(ROOT_ID, "c.org", "hit\n".toByteArray())
        val limited = MirrorContentSearch(
            store,
            limits = ContentSearchLimits(maxFiles = 2),
        )

        val result = limited.scanAll(ROOT_ID, SearchQuery("hit"))

        assertEquals(2, result.filesScanned)
        assertEquals(2, result.matchCount)
        assertTrue(result.truncated)
    }

    @Test
    fun `cancellation stops at a file boundary`() {
        store.writeAtomically(ROOT_ID, "a.org", "hit\n".toByteArray())
        store.writeAtomically(ROOT_ID, "b.org", "hit\n".toByteArray())
        var checks = 0

        val result = search.scanAll(ROOT_ID, SearchQuery("hit")) {
            checks++
            checks > 1
        }

        assertEquals(1, result.filesScanned)
        assertEquals(1, result.matchCount)
        assertFalse(result.truncated)
    }

    @Test
    fun `a missing file is skipped with a counter and the pass continues`() {
        store.writeAtomically(ROOT_ID, "ok.org", "hit\n".toByteArray())

        val result = search.scan(
            ROOT_ID,
            SearchQuery("hit"),
            files = listOf("missing.org", "ok.org"),
        )

        assertEquals(1, result.skippedFiles)
        assertEquals(1, result.filesScanned)
        assertEquals("ok.org", result.hits.single().filePath)
    }

    @Test
    fun `current file scope scans only the given file`() {
        store.writeAtomically(ROOT_ID, "a.org", "hit\n".toByteArray())
        store.writeAtomically(ROOT_ID, "b.org", "hit\n".toByteArray())

        val result = search.scanFile(ROOT_ID, "b.org", SearchQuery("hit"))

        assertEquals(1, result.matchCount)
        assertEquals("b.org", result.hits.single().filePath)
        assertEquals(1, result.filesScanned)
    }

    @Test
    fun `the owner headline is the deepest heading containing the line`() {
        store.writeAtomically(ROOT_ID, "a.org", "* Parent\nbody\n** Child\nhit\n".toByteArray())
        val document = OrgDocument(
            path = "a.org",
            lines = 4,
            roots = listOf(
                Headline(
                    level = 1,
                    title = "Parent",
                    startLine = 0,
                    endLine = 4,
                    children = listOf(
                        Headline(level = 2, title = "Child", startLine = 2, endLine = 4),
                    ),
                ),
            ),
        )
        val withModel = MirrorContentSearch(
            store,
            documents = ContentDocumentProvider { _, _ -> document },
        )

        val hit = withModel.scanAll(ROOT_ID, SearchQuery("hit")).hits.single()

        assertEquals("Child", hit.headline?.title)
        assertEquals(2, hit.openAtLine)
    }

    @Test
    fun `a line before the first headline has no owner and opens at the hit`() {
        store.writeAtomically(ROOT_ID, "a.org", "hit\n* Head\n".toByteArray())
        val document = OrgDocument(
            path = "a.org",
            lines = 2,
            roots = listOf(Headline(level = 1, title = "Head", startLine = 1, endLine = 2)),
        )
        val withModel = MirrorContentSearch(
            store,
            documents = ContentDocumentProvider { _, _ -> document },
        )

        val hit = withModel.scanAll(ROOT_ID, SearchQuery("hit")).hits.single()

        assertNull(hit.headline)
        assertEquals(0, hit.openAtLine)
    }

    @Test
    fun `empty query returns no hits`() {
        store.writeAtomically(ROOT_ID, "a.org", "hit\n".toByteArray())

        val result = search.scanAll(ROOT_ID, SearchQuery("   "))

        assertTrue(result.hits.isEmpty())
        assertEquals(0, result.filesScanned)
    }

    private companion object {
        const val ROOT_ID = "root"
    }
}
