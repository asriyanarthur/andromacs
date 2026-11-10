package com.example.andromacs.core.logging

import java.io.File
import java.nio.charset.StandardCharsets
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Appends journal lines to a size-rotated file (T-073 / S-013 FR-5).
 *
 * The file survives process death and can be shared without adb. By default
 * writes go through one background thread, so the caller (often the UI) never
 * waits for disk; [async] = false makes tests deterministic. All I/O errors are
 * swallowed: a full disk or revoked storage must not break the feature being
 * logged (S-013 §8).
 */
class FileLogSink(
    private val file: File,
    private val maxBytes: Long = DEFAULT_MAX_BYTES,
    private val async: Boolean = true,
) : LogSink {

    private val lock = Any()
    private val executor: ExecutorService? = if (async) {
        Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, THREAD_NAME).apply { isDaemon = true }
        }
    } else {
        null
    }

    override fun onRecord(record: LogRecord) {
        val line = LogFormatter.format(record) + "\n"
        val executor = executor
        if (executor == null) {
            appendLine(line)
        } else {
            runCatching { executor.execute { appendLine(line) } }
        }
    }

    /** Stops the background writer; safe to call more than once. */
    fun close() {
        val executor = executor ?: return
        runCatching {
            executor.shutdown()
            executor.awaitTermination(CLOSE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        }
    }

    private fun appendLine(line: String) {
        synchronized(lock) {
            runCatching {
                val bytes = line.toByteArray(StandardCharsets.UTF_8)
                val parent = file.parentFile
                if (parent != null && !parent.exists()) parent.mkdirs()
                if (file.length() > 0L && file.length() + bytes.size > maxBytes) {
                    rotate()
                }
                file.appendBytes(bytes)
            }
        }
    }

    /** Keeps the previous generation as `<name>.1` (S-013 FR-5). */
    private fun rotate() {
        val rotated = File(file.parentFile, file.name + ROTATED_SUFFIX)
        if (rotated.exists()) rotated.delete()
        file.renameTo(rotated)
    }

    private companion object {
        const val DEFAULT_MAX_BYTES = 512L * 1024L
        const val ROTATED_SUFFIX = ".1"
        const val THREAD_NAME = "andromacs-log"
        const val CLOSE_TIMEOUT_SECONDS = 2L
    }
}
