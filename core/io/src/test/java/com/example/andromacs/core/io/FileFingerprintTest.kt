package com.example.andromacs.core.io

import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for [FileFingerprint] (S-003 TC-1, docs/13-testing-strategy.md).
 */
class FileFingerprintTest {

    @Test
    fun `empty content has the well-known sha256`() {
        val fp = FileFingerprint.of(ByteArray(0))
        assertEquals(FileFingerprint.EMPTY_SHA256, fp.sha256Hex)
        assertEquals(0L, fp.sizeBytes)
    }

    @Test
    fun `hash is deterministic for the same bytes`() {
        val bytes = "same content".toByteArray()
        assertEquals(FileFingerprint.of(bytes), FileFingerprint.of(bytes))
    }

    @Test
    fun `different content produces different hash`() {
        val a = FileFingerprint.of("alpha".toByteArray())
        val b = FileFingerprint.of("beta".toByteArray())
        assertNotEquals(a.sha256Hex, b.sha256Hex)
    }

    @Test
    fun `size is recorded from the bytes`() {
        val fp = FileFingerprint.of("12345".toByteArray())
        assertEquals(5L, fp.sizeBytes)
    }

    @Test
    fun `mtime-only difference does not change content equality`() {
        val bytes = "content".toByteArray()
        val old = FileFingerprint.of(bytes, lastModifiedEpochMillis = 1_000L)
        val newer = FileFingerprint.of(bytes, lastModifiedEpochMillis = 2_000L)
        assertNotEquals(old, newer)
        assertTrue(old.sameContent(newer))
        assertTrue(newer.sameContent(old))
    }

    @Test
    fun `unicode content hashes stably`() {
        val text = "Заметка про организацию времени — приоритет [#A]"
        assertEquals(
            FileFingerprint.of(text.toByteArray(Charsets.UTF_8)).sha256Hex,
            FileFingerprint.of(text.toByteArray(Charsets.UTF_8)).sha256Hex,
        )
    }

    @Test
    fun `crlf and lf content differ at byte level`() {
        val lf = FileFingerprint.of("line1\nline2\n".toByteArray())
        val crlf = FileFingerprint.of("line1\r\nline2\r\n".toByteArray())
        assertNotEquals(lf.sha256Hex, crlf.sha256Hex)
    }

    @Test
    fun `of path reads content and mtime`() {
        val dir = Files.createTempDirectory("andromacs-fp-test")
        val file = dir.resolve("a.org")
        Files.writeString(file, "hello org")
        try {
            val fp = FileFingerprint.of(file)
            assertEquals(FileFingerprint.of("hello org".toByteArray()).sha256Hex, fp.sha256Hex)
            assertEquals(9L, fp.sizeBytes)
            assertEquals(Files.getLastModifiedTime(file).toMillis(), fp.lastModifiedEpochMillis)
        } finally {
            Files.deleteIfExists(file)
            Files.deleteIfExists(dir)
        }
    }

    @Test
    fun `missing mtime is represented as null`() {
        val fp = FileFingerprint.of("x".toByteArray(), lastModifiedEpochMillis = null)
        assertNull(fp.lastModifiedEpochMillis)
    }
}
