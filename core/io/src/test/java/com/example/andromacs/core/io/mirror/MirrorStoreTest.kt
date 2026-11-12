package com.example.andromacs.core.io.mirror

import com.example.andromacs.core.io.FileFingerprint
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * JVM tests for [MirrorStore] against a temporary directory (T-016).
 * No Android SDK or emulator is involved.
 */
class MirrorStoreTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private lateinit var baseDir: File
    private lateinit var store: MirrorStore

    @Before
    fun setUp() {
        baseDir = File(temporaryFolder.root, "mirror")
        store = MirrorStore(baseDir)
    }

    @Test
    fun `base and root directories are created under mirror`() {
        val root = store.ensureRoot(ROOT_ID)

        assertTrue(baseDir.isDirectory)
        assertEquals(rootDirFor(ROOT_ID), root)
        assertTrue(root.isDirectory)
    }

    @Test
    fun `ensureDir creates nested directories and is idempotent`() {
        val first = store.ensureDir(ROOT_ID, "projects/todo")
        val second = store.ensureDir(ROOT_ID, "projects/todo")

        assertTrue(first.isDirectory)
        assertEquals(first, second)
        assertEquals(File(rootDirFor(ROOT_ID), "projects/todo"), first)
    }

    @Test
    fun `writeAtomically writes content and read returns the same bytes`() {
        store.writeAtomically(ROOT_ID, "projects/todo.org", "hello".toByteArray())

        assertArrayEquals("hello".toByteArray(), store.read(ROOT_ID, "projects/todo.org"))
        assertTrue(File(rootDirFor(ROOT_ID), "projects/todo.org").isFile)
    }

    @Test
    fun `writeAtomically replaces existing content and leaves no temp files`() {
        store.writeAtomically(ROOT_ID, "a.org", "v1".toByteArray())
        store.writeAtomically(ROOT_ID, "a.org", "v2".toByteArray())

        assertArrayEquals("v2".toByteArray(), store.read(ROOT_ID, "a.org"))
        assertEquals(listOf("a.org"), rootDirFor(ROOT_ID).listFiles()!!.map { it.name })
    }

    @Test
    fun `writeAtomically creates parent directories`() {
        store.writeAtomically(ROOT_ID, "a/b/c.org", byteArrayOf(42))

        assertArrayEquals(byteArrayOf(42), store.read(ROOT_ID, "a/b/c.org"))
    }

    @Test
    fun `writeAtomically streams content from an input stream`() {
        val content = ByteArray(20_000) { index -> (index % 127).toByte() }

        store.writeAtomically(ROOT_ID, "streamed/big.org", ByteArrayInputStream(content))

        assertArrayEquals(content, store.read(ROOT_ID, "streamed/big.org"))
        assertEquals(
            listOf("big.org"),
            File(rootDirFor(ROOT_ID), "streamed").listFiles()!!.map { it.name },
        )
    }

    @Test
    fun `interrupted stream copy leaves the previous target intact`() {
        store.writeAtomically(ROOT_ID, "a.org", "old".toByteArray())

        assertThrows(IOException::class.java) {
            store.writeAtomically(ROOT_ID, "a.org", FailingInputStream(failAfterBytes = 3))
        }

        assertArrayEquals("old".toByteArray(), store.read(ROOT_ID, "a.org"))
        assertEquals(listOf("a.org"), rootDirFor(ROOT_ID).listFiles()!!.map { it.name })
    }

    @Test
    fun `writeAtomically does not close the input stream`() {
        val input = CloseTrackingInputStream("data".toByteArray())

        store.writeAtomically(ROOT_ID, "a.org", input)

        assertFalse(input.closed)
    }

    @Test
    fun `staged write exposes the digest and keeps the target until commit`() {
        store.writeAtomically(ROOT_ID, "a.org", "old".toByteArray())

        val staged = store.stageAtomically(
            ROOT_ID,
            "a.org",
            ByteArrayInputStream("new".toByteArray()),
        )

        assertEquals(FileFingerprint.of("new".toByteArray()).sha256Hex, staged.digest.sha256Hex)
        assertEquals(3L, staged.digest.sizeBytes)
        assertArrayEquals("old".toByteArray(), store.read(ROOT_ID, "a.org"))

        staged.commit()

        assertArrayEquals("new".toByteArray(), store.read(ROOT_ID, "a.org"))
        assertEquals(listOf("a.org"), rootDirFor(ROOT_ID).listFiles()!!.map { it.name })
    }

    @Test
    fun `discarded staged write leaves the target and removes the temp`() {
        store.writeAtomically(ROOT_ID, "a.org", "old".toByteArray())

        val staged = store.stageAtomically(
            ROOT_ID,
            "a.org",
            ByteArrayInputStream("new".toByteArray()),
        )
        staged.close()

        assertArrayEquals("old".toByteArray(), store.read(ROOT_ID, "a.org"))
        assertEquals(listOf("a.org"), rootDirFor(ROOT_ID).listFiles()!!.map { it.name })
    }

    @Test
    fun `writeAtomically supports an empty file`() {
        store.writeAtomically(ROOT_ID, "empty.org", ByteArray(0))

        assertEquals(0, store.read(ROOT_ID, "empty.org").size)
    }

    @Test
    fun `read fails for a missing file`() {
        assertThrows(IOException::class.java) {
            store.read(ROOT_ID, "missing.org")
        }
    }

    @Test
    fun `listRelativeFiles returns sorted regular files and excludes symlinks`() {
        store.writeAtomically(ROOT_ID, "dir/b.org", byteArrayOf(1))
        store.writeAtomically(ROOT_ID, "a.org", byteArrayOf(2))
        store.writeAtomically(ROOT_ID, "state.tsv", byteArrayOf(3))
        val outside = temporaryFolder.newFolder("outside-list")
        Files.createSymbolicLink(File(rootDirFor(ROOT_ID), "link").toPath(), outside.toPath())

        assertEquals(
            listOf("a.org", "dir/b.org", "state.tsv"),
            store.listRelativeFiles(ROOT_ID),
        )
    }

    @Test
    fun `listRelativeFiles is empty for a missing root`() {
        assertTrue(store.listRelativeFiles(ROOT_ID).isEmpty())
    }

    @Test
    fun `unsafe paths are rejected by every operation`() {
        val unsafePaths = listOf(
            "../escape.org",
            "a/../../escape.org",
            "/abs.org",
            "a//b.org",
            "a/./b.org",
            "..",
            ".",
            "a\\b.org",
            "a/b/",
            "a\u0000b.org",
            "",
        )

        for (path in unsafePaths) {
            assertThrows(
                "write must reject '$path'",
                IllegalArgumentException::class.java,
            ) { store.writeAtomically(ROOT_ID, path, byteArrayOf(1)) }
            assertThrows(
                "read must reject '$path'",
                IllegalArgumentException::class.java,
            ) { store.read(ROOT_ID, path) }
            assertThrows(
                "delete must reject '$path'",
                IllegalArgumentException::class.java,
            ) { store.deletePath(ROOT_ID, path) }
            if (path.isNotEmpty()) {
                assertThrows(
                    "ensureDir must reject '$path'",
                    IllegalArgumentException::class.java,
                ) { store.ensureDir(ROOT_ID, path) }
            }
        }

        assertFalse(File(temporaryFolder.root, "escape.org").exists())
        assertFalse(File(temporaryFolder.root, "abs.org").exists())
    }

    @Test
    fun `ensureDir rejects an existing file`() {
        store.writeAtomically(ROOT_ID, "file.org", byteArrayOf(1))

        assertThrows(IOException::class.java) {
            store.ensureDir(ROOT_ID, "file.org")
        }
    }

    @Test
    fun `deletePath deletes a file and reports whether it existed`() {
        store.writeAtomically(ROOT_ID, "a.org", byteArrayOf(1))

        assertTrue(store.deletePath(ROOT_ID, "a.org"))
        assertFalse(File(rootDirFor(ROOT_ID), "a.org").exists())
        assertFalse(store.deletePath(ROOT_ID, "a.org"))
    }

    @Test
    fun `deletePath deletes a nested directory recursively`() {
        store.writeAtomically(ROOT_ID, "dir/a.org", byteArrayOf(1))
        store.writeAtomically(ROOT_ID, "dir/sub/b.org", byteArrayOf(2))

        assertTrue(store.deletePath(ROOT_ID, "dir"))
        assertFalse(File(rootDirFor(ROOT_ID), "dir").exists())
    }

    @Test
    fun `clearAll removes only the requested root`() {
        store.writeAtomically("primary:A", "a.org", byteArrayOf(1))
        store.writeAtomically("primary:B", "b.org", byteArrayOf(2))
        val rootA = rootDirFor("primary:A")
        val rootB = rootDirFor("primary:B")

        assertTrue(store.clearAll("primary:A"))

        assertFalse(rootA.exists())
        assertTrue(File(rootB, "b.org").isFile)
        assertFalse(store.clearAll("primary:A"))
    }

    @Test
    fun `different raw root ids use distinct directories`() {
        val plain = store.ensureRoot("primary:Org")
        val nested = store.ensureRoot("primary:Org/Sub")

        assertNotEquals(plain, nested)
        assertEquals(baseDir, plain.parentFile)
        assertEquals(baseDir, nested.parentFile)
        assertEquals(rootIdToDirName("primary:Org"), plain.name)
        assertEquals(rootIdToDirName("primary:Org/Sub"), nested.name)
    }

    @Test
    fun `write through a symlink escaping the root is rejected`() {
        val root = store.ensureRoot(ROOT_ID)
        val outside = temporaryFolder.newFolder("outside-write")
        Files.createSymbolicLink(File(root, "link").toPath(), outside.toPath())

        assertThrows(IllegalArgumentException::class.java) {
            store.writeAtomically(ROOT_ID, "link/evil.org", byteArrayOf(1))
        }
        assertFalse(File(outside, "evil.org").exists())
    }

    @Test
    fun `clearAll deletes symlinks without touching their targets`() {
        val root = store.ensureRoot(ROOT_ID)
        val outside = temporaryFolder.newFolder("outside-clear")
        val keep = File(outside, "keep.org").apply { writeText("keep") }
        Files.createSymbolicLink(File(root, "link").toPath(), outside.toPath())

        assertTrue(store.clearAll(ROOT_ID))

        assertFalse(root.exists())
        assertTrue(keep.exists())
        assertEquals("keep", keep.readText())
    }

    @Test
    fun `readLines streams UTF-8 lines and skips a leading BOM`() {
        val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
        store.writeAtomically(ROOT_ID, "bom.org", bom + "первая\nвторая".toByteArray())

        val lines = store.readLines(ROOT_ID, "bom.org").toList()

        assertEquals(listOf("первая", "вторая"), lines)
    }

    @Test
    fun `openReader fails on a missing file`() {
        assertThrows(IOException::class.java) {
            store.openReader(ROOT_ID, "missing.org")
        }
    }

    private fun rootDirFor(rootId: String): File =
        File(baseDir, rootIdToDirName(rootId)!!)

    private companion object {
        const val ROOT_ID = "primary:Org"
    }
}

private class FailingInputStream(
    private val failAfterBytes: Int,
) : InputStream() {

    private var produced = 0

    override fun read(): Int = throw IOException("simulated read failure")

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (produced >= failAfterBytes) throw IOException("simulated read failure")
        val bytesToProduce = minOf(length, failAfterBytes - produced)
        for (index in 0 until bytesToProduce) {
            buffer[offset + index] = 'x'.code.toByte()
        }
        produced += bytesToProduce
        return bytesToProduce
    }
}

private class CloseTrackingInputStream(bytes: ByteArray) : ByteArrayInputStream(bytes) {
    var closed = false
        private set

    override fun close() {
        closed = true
        super.close()
    }
}
