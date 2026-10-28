package com.example.andromacs.core.io

import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM tests for the pure tree traversal (S-002 FR-4/FR-5, T-013).
 *
 * The Android `ContentResolver` is replaced by [FakeTreeSource], so these
 * tests really run without an Android SDK.
 */
class FolderTreeScannerTest {

    @Test
    fun `finds org files in nested folders and skips hidden and temporary entries`() {
        val source = FakeTreeSource(
            mapOf(
                "root" to listOf(
                    dir("projects", "projects"),
                    org("notes", "notes.org", size = 10, mtime = 1_000),
                    text("readme", "README.md"),
                    org("secret", ".secret.org"),
                    org("backup", "draft.org~"),
                    dir("git", ".git"),
                ),
                "projects" to listOf(
                    dir("nested", "nested"),
                    org("todo", "todo.org"),
                ),
                "nested" to listOf(org("deep", "deep.org")),
                "git" to listOf(org("x", "x.org")),
            ),
        )

        val result = FolderTreeScanner(source).scan("root")

        assertEquals(
            listOf("notes.org", "projects/nested/deep.org", "projects/todo.org"),
            result.files.map { it.relativePath },
        )
        val notes = result.files.single { it.relativePath == "notes.org" }
        assertEquals("notes.org", notes.displayName)
        assertEquals(10L, notes.sizeBytes)
        assertEquals(1_000L, notes.lastModifiedEpochMillis)
        assertTrue(result.warnings.isEmpty())
        assertFalse(".git" in source.listedDocumentIds)
    }

    @Test
    fun `org extension is case-insensitive`() {
        val source = FakeTreeSource(
            mapOf(
                "root" to listOf(
                    org("upper", "TODO.ORG"),
                    org("mixed", "Notes.Org"),
                ),
            ),
        )

        val result = FolderTreeScanner(source).scan("root")

        assertEquals(listOf("Notes.Org", "TODO.ORG"), result.files.map { it.relativePath })
    }

    @Test
    fun `directory named like an org file is traversed and not listed as a file`() {
        val source = FakeTreeSource(
            mapOf(
                "root" to listOf(dir("archive", "archive.org")),
                "archive" to listOf(org("old", "old.org")),
            ),
        )

        val result = FolderTreeScanner(source).scan("root")

        assertEquals(listOf("archive.org/old.org"), result.files.map { it.relativePath })
        assertFalse(result.files.any { it.displayName == "archive.org" })
    }

    @Test
    fun `unreadable nested folder becomes a warning and other folders are still scanned`() {
        val source = FakeTreeSource(
            tree = mapOf(
                "root" to listOf(
                    dir("bad", "bad"),
                    dir("good", "good"),
                    org("top", "top.org"),
                ),
                "good" to listOf(org("g", "good.org")),
            ),
            unreadable = setOf("bad"),
        )

        val result = FolderTreeScanner(source).scan("root")

        assertEquals(listOf("good/good.org", "top.org"), result.files.map { it.relativePath })
        assertEquals(1, result.warnings.size)
        assertEquals("bad", result.warnings.single().relativePath)
        assertTrue(result.warnings.single().reason.contains("cannot read bad"))
    }

    @Test
    fun `unreadable root is propagated instead of producing an empty result`() {
        val source = FakeTreeSource(
            tree = emptyMap(),
            unreadable = setOf("root"),
        )

        assertThrows(IOException::class.java) {
            FolderTreeScanner(source).scan("root")
        }
    }

    @Test
    fun `repeated document id is visited once and reported as a cycle`() {
        val source = FakeTreeSource(
            mapOf(
                "root" to listOf(dir("a", "a"), dir("b", "b")),
                "a" to listOf(dir("loop", "loop")),
                "b" to listOf(dir("loop", "loop")),
                "loop" to listOf(org("f", "file.org")),
            ),
        )

        val result = FolderTreeScanner(source).scan("root")

        assertEquals(listOf("a/loop/file.org"), result.files.map { it.relativePath })
        assertEquals(1, result.warnings.size)
        assertEquals("b/loop", result.warnings.single().relativePath)
        assertEquals(1, source.listedDocumentIds.count { it == "loop" })
    }

    @Test
    fun `traversal is breadth-first over directories`() {
        val source = FakeTreeSource(
            mapOf(
                "root" to listOf(dir("a", "a"), dir("b", "b")),
                "a" to listOf(dir("child", "child")),
                "b" to emptyList(),
                "child" to emptyList(),
            ),
        )

        FolderTreeScanner(source).scan("root")

        assertEquals(listOf("root", "a", "b", "child"), source.listedDocumentIds)
    }

    @Test
    fun `cancellation is propagated and not swallowed`() {
        val source = FakeTreeSource(
            mapOf(
                "root" to listOf(
                    org("a", "a.org"),
                    org("b", "b.org"),
                    org("c", "c.org"),
                ),
            ),
        )
        var checks = 0

        assertThrows(CancellationException::class.java) {
            FolderTreeScanner(source).scan(
                rootDocumentId = "root",
                checkCancelled = {
                    checks++
                    if (checks >= 3) throw CancellationException("cancelled by test")
                },
            )
        }
    }

    @Test
    fun `progress is reported after every processed directory`() {
        val source = FakeTreeSource(
            mapOf(
                "root" to listOf(
                    org("a", "a.org"),
                    org("b", "b.org"),
                    dir("sub", "sub"),
                    dir("empty", "empty"),
                ),
                "sub" to listOf(org("c", "c.org")),
                "empty" to emptyList(),
            ),
        )
        val progress = mutableListOf<ScanProgress>()

        FolderTreeScanner(source).scan("root", onProgress = { progress += it })

        assertEquals(
            listOf(
                ScanProgress(directoriesVisited = 1, filesFound = 2),
                ScanProgress(directoriesVisited = 2, filesFound = 3),
                ScanProgress(directoriesVisited = 3, filesFound = 3),
            ),
            progress,
        )
    }

    @Test
    fun `missing size and mtime are kept as null`() {
        val source = FakeTreeSource(
            mapOf("root" to listOf(text("f", "f.org"))),
        )

        val file = FolderTreeScanner(source).scan("root").files.single()

        assertNull(file.sizeBytes)
        assertNull(file.lastModifiedEpochMillis)
    }
}

private class FakeTreeSource(
    private val tree: Map<String, List<DocumentEntry>>,
    private val unreadable: Set<String> = emptySet(),
) : DocumentTreeSource {

    val listedDocumentIds = mutableListOf<String>()

    override fun listChildren(documentId: String): List<DocumentEntry> {
        listedDocumentIds += documentId
        if (documentId in unreadable) throw IOException("cannot read $documentId")
        return tree[documentId].orEmpty()
    }
}

private fun dir(id: String, name: String) = DocumentEntry(
    documentId = id,
    displayName = name,
    mimeType = DocumentEntry.MIME_TYPE_DIRECTORY,
)

private fun org(
    id: String,
    name: String,
    size: Long? = null,
    mtime: Long? = null,
) = DocumentEntry(
    documentId = id,
    displayName = name,
    mimeType = "text/plain",
    sizeBytes = size,
    lastModifiedEpochMillis = mtime,
)

private fun text(id: String, name: String) = DocumentEntry(
    documentId = id,
    displayName = name,
    mimeType = "text/plain",
)
