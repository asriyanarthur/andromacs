package com.example.andromacs.core.editor

import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** Capture formatting tests (T-032). */
class CaptureFormatTest {

    private val timestamp = Instant.parse("2026-10-29T14:05:33Z").toEpochMilli()
    private val utc = ZoneOffset.UTC

    @Test
    fun `empty inbox starts with a timestamp heading`() {
        val result = CaptureFormat.append(null, "Buy milk", timestamp, utc)

        assertEquals(
            "* 2026-10-29 14:05:33\nBuy milk\n",
            result.toString(Charsets.UTF_8),
        )
    }

    @Test
    fun `existing inbox without final newline gets a blank separator`() {
        val result = CaptureFormat.append(
            "* Old\nbody".toByteArray(),
            "New note",
            timestamp,
            utc,
        )

        assertEquals(
            "* Old\nbody\n\n* 2026-10-29 14:05:33\nNew note\n",
            result.toString(Charsets.UTF_8),
        )
    }

    @Test
    fun `CRLF inbox keeps CRLF for the appended entry`() {
        val result = CaptureFormat.append(
            "* Old\r\nbody\r\n".toByteArray(),
            "New\r\nnote",
            timestamp,
            utc,
        )

        assertEquals(
            "* Old\r\nbody\r\n\r\n* 2026-10-29 14:05:33\r\nNew\r\nnote\r\n",
            result.toString(Charsets.UTF_8),
        )
    }

    @Test
    fun `unicode note is preserved`() {
        val result = CaptureFormat.append(
            null,
            "Купить молоко 🥛",
            timestamp,
            utc,
        )

        assertTrue(result.toString(Charsets.UTF_8).contains("Купить молоко 🥛"))
    }

    @Test
    fun `BOM of an existing inbox is preserved`() {
        val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
        val existing = bom + "* Old\n".toByteArray()

        val result = CaptureFormat.append(existing, "note", timestamp, utc)

        assertContentEquals(bom, result.copyOfRange(0, 3))
        assertTrue(EditorBuffer.fromBytes(result).hadBom)
    }

    @Test
    fun `blank note is rejected`() {
        assertFailsWith<IllegalArgumentException> {
            CaptureFormat.append(null, " \n\t ", timestamp, utc)
        }
    }

    @Test
    fun `note timestamp uses the supplied zone`() {
        val result = CaptureFormat.append(
            null,
            "note",
            timestamp,
            ZoneOffset.ofHours(3),
        )

        assertTrue(result.toString(Charsets.UTF_8).startsWith("* 2026-10-29 17:05:33\n"))
    }
}
