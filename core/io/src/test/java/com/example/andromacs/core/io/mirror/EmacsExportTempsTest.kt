package com.example.andromacs.core.io.mirror

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * App-start cleanup of the export temp directory (T-096, ADR-0023 §3):
 * only `.exports/` below the mirror roots is deleted; user files, the
 * manifest and the roots themselves are never touched.
 */
class EmacsExportTempsTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun `cleanup deletes exports of every root and nothing else`() {
        val base = temporaryFolder.newFolder("mirror")
        val rootA = File(base, "root-a").apply { mkdirs() }
        val rootB = File(base, "root-b").apply { mkdirs() }
        val exportsA = File(rootA, EmacsExportTemps.DIRECTORY).apply { mkdirs() }
        File(exportsA, "export-1.html").writeText("<html></html>")
        File(exportsA, "export-2.txt").writeText("text")
        val exportsB = File(rootB, EmacsExportTemps.DIRECTORY).apply { mkdirs() }
        File(exportsB, "export-3.html").writeText("<html></html>")
        val userFile = File(rootA, "notes.org").apply { writeText("* Keep\n") }
        val manifest = File(rootA, "state.tsv").apply { writeText("andromacs-mirror-state\t1\n") }

        val deleted = EmacsExportTemps.cleanup(base)

        assertEquals(2, deleted)
        assertFalse(exportsA.exists())
        assertFalse(exportsB.exists())
        assertTrue(userFile.exists())
        assertEquals("* Keep\n", userFile.readText())
        assertTrue(manifest.exists())
        assertTrue(rootA.exists())
        assertTrue(rootB.exists())
    }

    @Test
    fun `cleanup is a no-op without exports or without a base`() {
        val base = temporaryFolder.newFolder("mirror")
        File(base, "root").apply { mkdirs() }
        assertEquals(0, EmacsExportTemps.cleanup(base))
        assertEquals(0, EmacsExportTemps.cleanup(File(base, "absent")))
    }

    @Test
    fun `cleanup does not follow symlinks out of exports`() {
        val base = temporaryFolder.newFolder("mirror")
        val root = File(base, "root").apply { mkdirs() }
        val outside = File(base, "outside.org").apply { writeText("* Outside\n") }
        val exports = File(root, EmacsExportTemps.DIRECTORY).apply { mkdirs() }
        val link = File(exports, "link.org")
        java.nio.file.Files.createSymbolicLink(link.toPath(), outside.toPath())

        EmacsExportTemps.cleanup(base)

        assertFalse(exports.exists())
        assertTrue(outside.exists())
        assertEquals("* Outside\n", outside.readText())
    }
}
