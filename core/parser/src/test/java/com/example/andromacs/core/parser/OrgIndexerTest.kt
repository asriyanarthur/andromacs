package com.example.andromacs.core.parser

import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Incremental indexer tests with in-memory fakes (T-034). */
class OrgIndexerTest {

    @Test
    fun `unchanged fingerprints are skipped without reading documents`() {
        val file = indexFile("a.org", "sha-a")
        val store = FakeStore(listOf(row(file)))
        val reader = FakeReader()

        val result = indexer(store, reader).index(listOf(file))

        assertEquals(1, result.skipped)
        assertEquals(0, result.indexed)
        assertEquals(0, reader.reads.size)
        assertEquals(0, store.replacements.size)
    }

    @Test
    fun `new and modified files are read and replaced`() {
        val unchanged = indexFile("a.org", "sha-a")
        val modified = indexFile("b.org", "sha-new")
        val added = indexFile("c.org", "sha-c")
        val store = FakeStore(
            listOf(
                row(unchanged),
                row(indexFile("b.org", "sha-old")),
            ),
        )
        val reader = FakeReader(
            docs = mapOf(
                "b.org" to document("b.org", "B"),
                "c.org" to document("c.org", "C"),
            ),
        )

        val result = indexer(
            store,
            reader,
            fingerprints = fingerprints(unchanged, modified, added),
        ).index(listOf(unchanged, modified, added))

        assertEquals(1, result.skipped)
        assertEquals(2, result.indexed)
        assertEquals(listOf("b.org", "c.org"), reader.reads)
        assertEquals(listOf("b.org", "c.org"), store.replacements.map { it.file.relativePath })
        assertEquals("sha-new", store.getFileNow("b.org")?.sha256Hex)
        assertEquals("B", store.headlines.getValue("b.org").single().title)
    }

    /** T-232 (S-021 FR-9): the reader's per-file set drives the stored done flag. */
    @Test
    fun `the effective set of the reader reaches the stored isDone flag`() {
        org.junit.Assume.assumeTrue(
            "the Rust core is not built",
            NativeOrgParser.isAvailable,
        )
        val file = indexFile("keywords.org", "sha-k")
        val store = FakeStore(emptyList())
        val set = TodoKeywordSet(active = listOf("TODO", "CANCELLED"), done = listOf("DONE", "CANCEL"))
        // Recognition uses the same set (the reader does this in production).
        val document = RustOrgParserEngine.parseText(
            text = "* CANCEL Отменено\n* CANCELLED Активно\n",
            path = "keywords.org",
            config = set.parseConfig,
        )
        val reader = FakeReader(
            docs = mapOf("keywords.org" to document),
            keywords = mapOf("keywords.org" to set),
        )

        indexer(store, reader, fingerprints = fingerprints(file)).index(listOf(file))

        val rows = store.headlines.getValue("keywords.org")
        assertEquals(listOf(true, false), rows.map { it.isDone })
    }

    @Test
    fun `files missing from the mirror are removed from the index`() {
        val stale = indexFile("stale.org", "sha-stale")
        val store = FakeStore(listOf(row(stale)))
        val reader = FakeReader()

        val result = indexer(store, reader).index(emptyList())

        assertEquals(1, result.removed)
        assertNull(store.getFileNow("stale.org"))
        assertEquals(0, reader.reads.size)
    }

    @Test
    fun `changed fingerprint during read is not written`() {
        val file = indexFile("a.org", "sha-a")
        val store = FakeStore(listOf(row(indexFile("a.org", "sha-old"))))
        val fingerprints = FakeFingerprints(mutableMapOf("a.org" to file))
        val reader = FakeReader(docs = mapOf("a.org" to document("a.org", "A"))).apply {
            onRead = {
                fingerprints.files["a.org"] = indexFile("a.org", "sha-changed")
            }
        }

        val result = indexer(store, reader, fingerprints).index(listOf(file))

        assertEquals(0, result.indexed)
        assertEquals(1, result.errors.size)
        assertEquals(0, store.replacements.size)
        assertEquals("sha-old", store.getFileNow("a.org")?.sha256Hex)
    }

    @Test
    fun `file disappearing during read removes its index row`() {
        val file = indexFile("a.org", "sha-a")
        val store = FakeStore(listOf(row(indexFile("a.org", "sha-old"))))
        val fingerprints = FakeFingerprints(mutableMapOf("a.org" to file))
        val reader = FakeReader(docs = mapOf("a.org" to document("a.org", "A"))).apply {
            onRead = { fingerprints.files.remove("a.org") }
        }

        val result = indexer(store, reader, fingerprints).index(listOf(file))

        assertEquals(1, result.removed)
        assertEquals(0, result.indexed)
        assertNull(store.getFileNow("a.org"))
    }

    @Test
    fun `cancellation stops between files and reports it`() {
        val first = indexFile("a.org", "sha-a")
        val second = indexFile("b.org", "sha-b")
        val store = FakeStore(emptyList())
        val reader = FakeReader(
            docs = mapOf(
                "a.org" to document("a.org", "A"),
                "b.org" to document("b.org", "B"),
            ),
        )
        var checks = 0

        val result = indexer(store, reader, fingerprints = fingerprints(first, second)).index(
            files = listOf(first, second),
            isCancelled = { checks++ > 0 },
        )

        assertTrue(result.cancelled)
        assertEquals(listOf("a.org"), reader.reads)
        assertEquals(0, result.indexed)
    }

    @Test
    fun `read error does not block other files`() {
        val broken = indexFile("broken.org", "sha-broken")
        val good = indexFile("good.org", "sha-good")
        val store = FakeStore(emptyList())
        val reader = FakeReader(
            docs = mapOf("good.org" to document("good.org", "Good")),
            errors = setOf("broken.org"),
        )

        val result = indexer(store, reader, fingerprints = fingerprints(broken, good))
            .index(listOf(broken, good))

        assertEquals(1, result.errors.size)
        assertEquals("broken.org", result.errors.single().relativePath)
        assertEquals(1, result.indexed)
        assertEquals(listOf("good.org"), store.replacements.map { it.file.relativePath })
    }

    @Test
    fun `empty input clears stale rows and reads nothing`() {
        val store = FakeStore(listOf(row(indexFile("old.org", "sha-old"))))
        val reader = FakeReader()

        val result = indexer(store, reader).index(emptyList())

        assertEquals(1, result.removed)
        assertEquals(0, result.indexed)
        assertEquals(0, reader.reads.size)
        assertTrue(store.files.isEmpty())
    }

    private fun indexer(
        store: FakeStore,
        reader: OrgIndexDocumentReader,
        fingerprints: OrgIndexFingerprintSource = FakeFingerprints(mutableMapOf()),
    ): OrgIndexer = OrgIndexer(
        store = store,
        reader = reader,
        currentFingerprint = fingerprints,
        now = { 1000L },
    )

    private fun fingerprints(vararg files: IndexFile): OrgIndexFingerprintSource =
        FakeFingerprints(
            files.associate { it.relativePath to it as IndexFile? }.toMutableMap(),
        )

    private fun indexFile(path: String, sha: String) = IndexFile(
        relativePath = path,
        sha256Hex = sha,
        sizeBytes = 10,
        mtimeMillis = 5,
    )

    private fun row(file: IndexFile) = OrgFileIndexRow(
        relativePath = file.relativePath,
        sha256Hex = file.sha256Hex,
        sizeBytes = file.sizeBytes,
        mtimeMillis = file.mtimeMillis,
        syncedAtMillis = 1,
    )

    private fun document(path: String, title: String): OrgDocument =
        TestDocuments.parse(listOf("* $title"), path = path)

    private class FakeStore(initial: List<OrgFileIndexRow>) : OrgIndexStore {

        val files = initial.associateBy { it.relativePath }.toMutableMap()
        val headlines = mutableMapOf<String, List<HeadlineIndexRow>>()
        val replacements = mutableListOf<OrgIndexRows>()

        override fun getFile(relativePath: String): OrgFileIndexRow? = files[relativePath]

        override fun listFiles(): List<OrgFileIndexRow> = files.values.toList()

        override fun replaceFile(rows: OrgIndexRows) {
            replacements += rows
            files[rows.file.relativePath] = rows.file
            headlines[rows.file.relativePath] = rows.headlines
        }

        override fun deleteFile(relativePath: String) {
            files.remove(relativePath)
            headlines.remove(relativePath)
        }

        fun getFileNow(path: String): OrgFileIndexRow? = files[path]
    }

    private class FakeFingerprints(
        val files: MutableMap<String, IndexFile?>,
    ) : OrgIndexFingerprintSource {

        override fun current(relativePath: String): IndexFile? = files[relativePath]
    }

    private class FakeReader(
        private val docs: Map<String, OrgDocument> = emptyMap(),
        private val errors: Set<String> = emptySet(),
        private val keywords: Map<String, TodoKeywordSet> = emptyMap(),
    ) : OrgIndexDocumentReader {

        val reads = mutableListOf<String>()
        var onRead: ((IndexFile) -> Unit)? = null

        override fun read(file: IndexFile): OrgIndexDocument {
            reads += file.relativePath
            onRead?.invoke(file)
            if (file.relativePath in errors) {
                throw IOException("cannot read ${file.relativePath}")
            }
            val document = docs[file.relativePath]
                ?: TestDocuments.parse(listOf("* ${file.relativePath}"), path = file.relativePath)
            return OrgIndexDocument(
                document = document,
                keywords = keywords[file.relativePath] ?: TodoKeywordSet.DEFAULT,
            )
        }
    }
}
