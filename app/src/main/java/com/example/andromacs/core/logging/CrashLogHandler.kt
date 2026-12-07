package com.example.andromacs.core.logging

import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.nio.charset.StandardCharsets

/**
 * Пишет необработанное исключение в файл краша (T-323, S-013 FR-5).
 *
 * Диагностика «приложение закрылось» без adb: стек и хвост журнала остаются
 * в `diagnostics-crash.log` и переживают перезапуск (как
 * [FileLogSink]→`diagnostics.log`). Обработчик ставится приложением
 * ПОСЛЕДНИМ: сначала пишет файл **синхронно** на падающем потоке —
 * асинхронный писатель может не успеть перед смертью процесса, — затем
 * делегирует прежнему обработчику, чтобы системный flow краша (убийство
 * процесса, системный диалог) сохранился. Все ошибки записи глотаются:
 * диагностика не должна ломать то, что диагностирует (S-013 §8).
 */
class CrashLogHandler(
    private val crashFile: File,
    private val recentRecords: () -> List<LogRecord> = { emptyList() },
    private val previous: Thread.UncaughtExceptionHandler? = null,
    private val clock: () -> Long = System::currentTimeMillis,
    private val maxBytes: Long = DEFAULT_MAX_BYTES,
) : Thread.UncaughtExceptionHandler {

    override fun uncaughtException(thread: Thread, throwable: Throwable) {
        runCatching { write(thread, throwable) }
        previous?.uncaughtException(thread, throwable)
    }

    private fun write(thread: Thread, throwable: Throwable) {
        val parent = crashFile.parentFile
        if (parent != null && !parent.exists()) parent.mkdirs()
        if (crashFile.length() > 0L && crashFile.length() > maxBytes) rotate()
        crashFile.appendBytes(report(thread, throwable).toByteArray(StandardCharsets.UTF_8))
    }

    private fun report(thread: Thread, throwable: Throwable): String = buildString {
        append('\n')
        append(SEPARATOR).append('\n')
        append(
            LogFormatter.format(
                LogRecord.Event(
                    name = "crash.uncaught",
                    kind = EventKind.ERROR,
                    timestampMillis = clock(),
                    attributes = mapOf(
                        "thread" to thread.name,
                        "exception" to throwable.javaClass.name,
                    ),
                ),
            ),
        ).append('\n')
        append(stackTraceOf(throwable))
        val recent = recentRecords()
        if (recent.isNotEmpty()) {
            append("---- последние записи журнала (${recent.size}) ----\n")
            for (record in recent.takeLast(RECENT_RECORDS)) {
                append(LogFormatter.format(record)).append('\n')
            }
        }
    }

    /** Полный стек с причинной цепочкой (JVM/Android одинаково). */
    private fun stackTraceOf(throwable: Throwable): String {
        val writer = StringWriter()
        throwable.printStackTrace(PrintWriter(writer))
        return writer.toString()
    }

    /** Одна предыдущая генерация — как [FileLogSink.rotate]. */
    private fun rotate() {
        val rotated = File(crashFile.parentFile, crashFile.name + ROTATED_SUFFIX)
        if (rotated.exists()) rotated.delete()
        crashFile.renameTo(rotated)
    }

    private companion object {
        const val DEFAULT_MAX_BYTES = 512L * 1024L
        const val ROTATED_SUFFIX = ".1"
        const val RECENT_RECORDS = 50
        const val SEPARATOR = "================ crash ================"
    }
}
