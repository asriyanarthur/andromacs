package com.example.andromacs.core.io

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Unit tests for streaming copy (T-017).
 */
class StreamCopyTest {

    @Test
    fun `copies bytes exactly and counts them`() {
        val source = ByteArray(20_000) { index -> (index % 127).toByte() }
        val output = ByteArrayOutputStream()

        val copied = StreamCopy.copy(ByteArrayInputStream(source), output)

        assertEquals(source.size.toLong(), copied)
        assertArrayEquals(source, output.toByteArray())
    }

    @Test
    fun `copies an empty stream`() {
        val output = ByteArrayOutputStream()

        val copied = StreamCopy.copy(ByteArrayInputStream(ByteArray(0)), output)

        assertEquals(0L, copied)
        assertEquals(0, output.size())
    }

    @Test
    fun `copies a file into a stream`() {
        val source = FixturePaths.org("large.org")
        val output = ByteArrayOutputStream()

        val copied = StreamCopy.copyFileTo(source, output)

        assertEquals(Files.size(source), copied)
        assertArrayEquals(Files.readAllBytes(source), output.toByteArray())
    }

    @Test
    fun `copying with hash returns the digest of the copied bytes`() {
        val source = ByteArray(20_000) { index -> (index % 127).toByte() }
        val output = ByteArrayOutputStream()

        val digest = StreamCopy.copyHashing(ByteArrayInputStream(source), output)

        assertEquals(FileFingerprint.of(source).sha256Hex, digest.sha256Hex)
        assertEquals(source.size.toLong(), digest.sizeBytes)
        assertArrayEquals(source, output.toByteArray())
    }
}
