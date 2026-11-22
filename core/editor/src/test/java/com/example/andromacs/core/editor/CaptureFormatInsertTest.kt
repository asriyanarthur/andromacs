package com.example.andromacs.core.editor

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * Pure line-insertion for the Emacs capture proposal (T-094, ADR-0023).
 * Everything outside the inserted fragment must stay byte-for-byte identical.
 */
class CaptureFormatInsertTest {

    private fun bytes(text: String): ByteArray = text.toByteArray(Charsets.UTF_8)
    private fun str(bytes: ByteArray): String = bytes.toString(Charsets.UTF_8)

    @Test
    fun `append at end of a newline-terminated file`() {
        val existing = bytes("* A\nbody\n")
        val result = CaptureFormat.insertAtLine(existing, line = 2, fragment = "* New\nx")
        assertEquals("* A\nbody\n* New\nx\n", str(result))
    }

    @Test
    fun `append at end terminates an unterminated last line`() {
        val existing = bytes("* A\nbody")
        val result = CaptureFormat.insertAtLine(existing, line = 2, fragment = "* New")
        assertEquals("* A\nbody\n* New\n", str(result))
    }

    @Test
    fun `insert after a headline keeps surrounding bytes exact`() {
        val existing = bytes("* H\nplanning\n\n* Next\n")
        // Insert right after the headline line (0-based line 0 -> boundary 1).
        val result = CaptureFormat.insertAtLine(existing, line = 1, fragment = "* Captured")
        assertEquals("* H\n* Captured\nplanning\n\n* Next\n", str(result))
        // Removing the inserted line restores the original byte-for-byte.
        val restored = str(result).replace("* Captured\n", "")
        assertContentEquals(existing, bytes(restored))
    }

    @Test
    fun `insert at the very top`() {
        val existing = bytes("* A\n")
        val result = CaptureFormat.insertAtLine(existing, line = 0, fragment = "* First")
        assertEquals("* First\n* A\n", str(result))
    }

    @Test
    fun `empty and null file start with the fragment`() {
        assertEquals("* New\n", str(CaptureFormat.insertAtLine(null, 0, "* New")))
        assertEquals("* New\n", str(CaptureFormat.insertAtLine(bytes(""), 0, "* New")))
    }

    @Test
    fun `crlf document uses crlf for the fragment and keeps existing bytes`() {
        val existing = bytes("* A\r\nbody\r\n")
        val result = CaptureFormat.insertAtLine(existing, line = 2, fragment = "* New\nx")
        assertEquals("* A\r\nbody\r\n* New\r\nx\r\n", str(result))
    }

    @Test
    fun `crlf insert in the middle preserves surrounding crlf`() {
        val existing = bytes("* H\r\nbody\r\n")
        val result = CaptureFormat.insertAtLine(existing, line = 1, fragment = "* Cap")
        assertEquals("* H\r\n* Cap\r\nbody\r\n", str(result))
    }

    @Test
    fun `bom is preserved`() {
        val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
        val existing = bom + bytes("* A\n")
        val result = CaptureFormat.insertAtLine(existing, line = 1, fragment = "* New")
        assertContentEquals(bom + bytes("* A\n* New\n"), result)
    }

    @Test
    fun `mixed line endings outside the insertion are untouched`() {
        val existing = bytes("* A\r\nbody\n* C\r\n")
        val result = CaptureFormat.insertAtLine(existing, line = 2, fragment = "* Mid")
        // Fragment uses the detected style (CRLF, first newline); untouched
        // lines keep their own separators exactly.
        assertEquals("* A\r\nbody\n* Mid\r\n* C\r\n", str(result))
    }

    @Test
    fun `line beyond the end is clamped to append`() {
        val existing = bytes("* A\n")
        val result = CaptureFormat.insertAtLine(existing, line = 99, fragment = "* New")
        assertEquals("* A\n* New\n", str(result))
    }

    @Test
    fun `negative line is clamped to the top`() {
        val existing = bytes("* A\n")
        val result = CaptureFormat.insertAtLine(existing, line = -3, fragment = "* New")
        assertEquals("* New\n* A\n", str(result))
    }

    @Test
    fun `multiline fragment is inserted as complete lines`() {
        val existing = bytes("* A\n")
        val result = CaptureFormat.insertAtLine(existing, line = 1, fragment = "* T\nb1\nb2")
        assertEquals("* A\n* T\nb1\nb2\n", str(result))
    }

    @Test
    fun `fragment trailing newlines are normalized to one`() {
        val existing = bytes("* A\n")
        val result = CaptureFormat.insertAtLine(existing, line = 1, fragment = "* New\n\n\n")
        assertEquals("* A\n* New\n", str(result))
    }

    @Test
    fun `blank fragment is rejected`() {
        assertFailsWith<IllegalArgumentException> {
            CaptureFormat.insertAtLine(bytes("* A\n"), 1, "   \n")
        }
    }

    @Test
    fun `no final newline in the middle insert keeps the last line unterminated`() {
        val existing = bytes("* A\n* B")
        val result = CaptureFormat.insertAtLine(existing, line = 1, fragment = "* Mid")
        assertEquals("* A\n* Mid\n* B", str(result))
    }
}
