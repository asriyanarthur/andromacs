package com.example.andromacs.core.io

import java.io.ByteArrayInputStream
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * Unit tests for streaming SHA-256 (S-003 FR-2, T-017).
 */
class StreamHashingTest {

    @Test
    fun `matches the in-memory hash for a small payload`() {
        val bytes = "hello, andromacs!".toByteArray()

        val digest = StreamHashing.digest(ByteArrayInputStream(bytes))

        assertEquals(FileFingerprint.of(bytes).sha256Hex, digest.sha256Hex)
        assertEquals(bytes.size.toLong(), digest.sizeBytes)
        assertEquals(
            FileFingerprint.of(bytes).sha256Hex,
            StreamHashing.sha256(ByteArrayInputStream(bytes)),
        )
    }

    @Test
    fun `empty stream has the empty hash and zero size`() {
        val digest = StreamHashing.digest(ByteArrayInputStream(ByteArray(0)))

        assertEquals(FileFingerprint.EMPTY_SHA256, digest.sha256Hex)
        assertEquals(0L, digest.sizeBytes)
    }

    @Test
    fun `8 KiB buffer boundaries are handled`() {
        val sizes = listOf(8 * 1024 - 1, 8 * 1024, 8 * 1024 + 1, 16 * 1024)

        for (size in sizes) {
            val bytes = ByteArray(size) { index -> (index % 251).toByte() }

            val digest = StreamHashing.digest(ByteArrayInputStream(bytes))

            assertEquals(size.toLong(), digest.sizeBytes)
            assertEquals(FileFingerprint.of(bytes).sha256Hex, digest.sha256Hex)
        }
    }

    @Test
    fun `streaming file fingerprint matches in-memory hashes on fixtures`() {
        val fixtures = listOf("simple.org", "large.org", "unicode.org", "empty.org")

        for (name in fixtures) {
            val path = FixturePaths.org(name)
            val inMemory = FileFingerprint.of(Files.readAllBytes(path))
            val streaming = FileFingerprint.of(path)

            assertEquals(name, inMemory.sha256Hex, streaming.sha256Hex)
            assertEquals(name, inMemory.sizeBytes, streaming.sizeBytes)
        }
    }

    @Test
    fun `input stream is not closed by hashing`() {
        val input = CloseTrackingInputStream("payload".toByteArray())

        StreamHashing.digest(input)

        assertFalse(input.closed)
    }

    @Test
    fun `ofStream keeps the caller-provided mtime`() {
        val fingerprint = FileFingerprint.ofStream(
            input = ByteArrayInputStream(byteArrayOf(1, 2, 3)),
            lastModifiedEpochMillis = 42L,
        )

        assertEquals(3L, fingerprint.sizeBytes)
        assertEquals(42L, fingerprint.lastModifiedEpochMillis)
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
