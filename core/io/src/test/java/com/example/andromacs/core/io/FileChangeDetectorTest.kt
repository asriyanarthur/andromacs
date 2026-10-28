package com.example.andromacs.core.io

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for [FileChangeDetector] (S-003 TC-2, S-001 TC-2).
 */
class FileChangeDetectorTest {

    private fun fp(content: String, mtime: Long? = null) =
        FileFingerprint.of(content.toByteArray(), lastModifiedEpochMillis = mtime)

    @Test
    fun `empty snapshots produce no changes`() {
        assertTrue(FileChangeDetector.detect(emptyMap(), emptyMap()).isEmpty())
    }

    @Test
    fun `new path is ADDED`() {
        val changes = FileChangeDetector.detect(
            previous = emptyMap(),
            current = mapOf("a.org" to fp("a")),
        )
        assertEquals(1, changes.size)
        assertEquals(ChangeType.ADDED, changes[0].type)
        assertTrue(changes[0].previous == null)
        assertEquals("a.org", changes[0].relativePath)
    }

    @Test
    fun `disappeared path is DELETED`() {
        val changes = FileChangeDetector.detect(
            previous = mapOf("gone.org" to fp("old")),
            current = emptyMap(),
        )
        assertEquals(1, changes.size)
        assertEquals(ChangeType.DELETED, changes[0].type)
        assertTrue(changes[0].current == null)
        assertEquals("gone.org", changes[0].relativePath)
    }

    @Test
    fun `content change is MODIFIED`() {
        val changes = FileChangeDetector.detect(
            previous = mapOf("a.org" to fp("v1")),
            current = mapOf("a.org" to fp("v2")),
        )
        assertEquals(1, changes.size)
        assertEquals(ChangeType.MODIFIED, changes[0].type)
    }

    @Test
    fun `identical content is UNCHANGED`() {
        val changes = FileChangeDetector.detect(
            previous = mapOf("a.org" to fp("same")),
            current = mapOf("a.org" to fp("same")),
        )
        assertEquals(1, changes.size)
        assertEquals(ChangeType.UNCHANGED, changes[0].type)
    }

    @Test
    fun `mtime-only change is UNCHANGED and must not be copied`() {
        val changes = FileChangeDetector.detect(
            previous = mapOf("a.org" to fp("same", mtime = 1_000L)),
            current = mapOf("a.org" to fp("same", mtime = 9_000L)),
        )
        assertEquals(ChangeType.UNCHANGED, changes.single().type)
        assertFalse(FileChangeDetector.needsCopy(changes.single().previous, changes.single().current!!))
    }

    @Test
    fun `result is sorted by relative path`() {
        val previous = mapOf("z.org" to fp("z"), "a.org" to fp("a"))
        val current = mapOf("z.org" to fp("z2"), "a.org" to fp("a"), "m.org" to fp("m"))
        val changes = FileChangeDetector.detect(previous, current)
        assertEquals(listOf("a.org", "m.org", "z.org"), changes.map { it.relativePath })
    }

    @Test
    fun `needsCopy requires copy for new or changed content only`() {
        assertTrue(FileChangeDetector.needsCopy(null, fp("x")))
        assertFalse(FileChangeDetector.needsCopy(fp("x"), fp("x")))
        assertFalse(FileChangeDetector.needsCopy(fp("x", mtime = 1L), fp("x", mtime = 2L)))
        assertTrue(FileChangeDetector.needsCopy(fp("x"), fp("y")))
    }

    @Test
    fun `external conflict is detected as MODIFIED of the known file`() {
        // The app wrote "v1" to the SAF file; something else changed it to "v2".
        val ourState = mapOf("notes.org" to fp("v1"))
        val externalNow = mapOf("notes.org" to fp("v2"))
        val changes = FileChangeDetector.detect(ourState, externalNow)
        assertEquals(ChangeType.MODIFIED, changes.single().type)
        assertEquals(fp("v1").sha256Hex, changes.single().previous!!.sha256Hex)
        assertEquals(fp("v2").sha256Hex, changes.single().current!!.sha256Hex)
    }
}
