package com.example.andromacs.core.logging

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * JVM tests for [FileLogSink] (T-073 / S-013 TC-4).
 *
 * Synchronous mode is used so assertions observe the file immediately; the
 * async path is covered only by the close/flush test.
 */
class FileLogSinkTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun event(name: String): LogRecord.Event = LogRecord.Event(
        name = name,
        kind = EventKind.USER_ACTION,
        timestampMillis = 1_000L,
    )

    @Test
    fun `writes formatted lines to the file`() {
        val file = File(tempFolder.root, "diagnostics.log")
        val sink = FileLogSink(file = file, async = false)

        sink.onRecord(event("ui.test"))
        sink.close()

        val text = file.readText()
        assertTrue(text.contains("EVENT action=ui name=ui.test"))
        assertTrue(text.endsWith("\n"))
    }

    @Test
    fun `creates missing parent directories`() {
        val file = File(tempFolder.root, "nested/diagnostics.log")
        val sink = FileLogSink(file = file, async = false)

        sink.onRecord(event("ui.test"))
        sink.close()

        assertTrue(file.exists())
        assertTrue(file.readText().contains("name=ui.test"))
    }

    @Test
    fun `rotates when the size limit is exceeded`() {
        val file = File(tempFolder.root, "diagnostics.log")
        val sink = FileLogSink(file = file, maxBytes = 1L, async = false)

        sink.onRecord(event("first"))
        sink.onRecord(event("second"))
        sink.close()

        val rotated = File(tempFolder.root, "diagnostics.log.1")
        assertTrue(rotated.exists())
        assertTrue(rotated.readText().contains("name=first"))
        assertFalse(file.readText().contains("name=first"))
        assertTrue(file.readText().contains("name=second"))
    }

    @Test
    fun `replaces an older rotated generation`() {
        val rotated = File(tempFolder.root, "diagnostics.log.1")
        rotated.writeText("stale\n")
        val file = File(tempFolder.root, "diagnostics.log")
        val sink = FileLogSink(file = file, maxBytes = 1L, async = false)

        sink.onRecord(event("first"))
        sink.onRecord(event("second"))
        sink.close()

        assertFalse(rotated.readText().contains("stale"))
        assertTrue(rotated.readText().contains("name=first"))
    }

    @Test
    fun `asynchronous writes are flushed on close`() {
        val file = File(tempFolder.root, "diagnostics.log")
        val sink = FileLogSink(file = file, async = true)

        sink.onRecord(event("ui.async"))
        sink.close()

        assertTrue(file.readText().contains("name=ui.async"))
    }

    @Test
    fun `io errors do not escape the sink`() {
        // A directory in place of the log file forces appendBytes() to fail.
        val file = tempFolder.newFolder("not-a-file")
        val sink = FileLogSink(file = file, async = false)

        sink.onRecord(event("ui.test"))
        sink.close()
    }
}
