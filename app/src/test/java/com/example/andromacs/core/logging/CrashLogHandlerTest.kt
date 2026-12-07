package com.example.andromacs.core.logging

import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * JVM-тесты перехватчика краша (T-323): файл получает EVENT-строку, полный
 * стек и хвост журнала; делегирование прежнему обработчику обязательно
 * (системный flow краша не глотается); ошибка записи не мешает
 * делегированию (S-013 §8).
 */
class CrashLogHandlerTest {

    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun `writes the crash event stack and recent records then delegates`() {
        val crashFile = folder.newFile("diagnostics-crash.log")
        val recent = listOf(
            LogRecord.Event(
                name = "ui.editor.key",
                kind = EventKind.USER_ACTION,
                timestampMillis = 1L,
                attributes = mapOf("command" to "yank", "source" to "hardware"),
            ),
            LogRecord.Event(
                name = "lifecycle.app.start",
                kind = EventKind.LIFECYCLE,
                timestampMillis = 2L,
            ),
        )
        var delegatedTo: Throwable? = null
        var delegatedThread: Thread? = null
        val handler = CrashLogHandler(
            crashFile = crashFile,
            recentRecords = { recent },
            previous = Thread.UncaughtExceptionHandler { thread, error ->
                delegatedThread = thread
                delegatedTo = error
            },
            clock = { 42L },
        )

        val boom = IllegalStateException("boom")
        val thread = Thread.currentThread()
        handler.uncaughtException(thread, boom)

        val text = crashFile.readText()
        assertTrue("EVENT-строка краша", text.contains("EVENT action=error name=crash.uncaught"))
        assertTrue("поток в атрибутах", text.contains("thread=${thread.name.replace(' ', '_')}"))
        assertTrue("класс исключения в атрибутах", text.contains("exception=java.lang.IllegalStateException"))
        assertTrue("полный стек", text.contains("java.lang.IllegalStateException: boom"))
        assertTrue("записи журнала", text.contains("name=ui.editor.key"))
        assertTrue("порядок — хвост журнала", text.contains("lifecycle.app.start"))

        assertSame("делегирование прежнему обработчику — то же исключение", boom, delegatedTo)
        assertSame(thread, delegatedThread)
    }

    @Test
    fun `io failure does not break delegation`() {
        // Цель — каталог: appendBytes упадёт, обработчик обязан проглотить
        // и всё равно делегировать (краш не глотается молча).
        val unreachable = folder.newFolder("not-a-file")
        var delegated = false
        val handler = CrashLogHandler(
            crashFile = unreachable,
            recentRecords = { emptyList() },
            previous = Thread.UncaughtExceptionHandler { _, _ -> delegated = true },
        )

        handler.uncaughtException(Thread.currentThread(), RuntimeException("x"))

        assertTrue("делегирование при отказе записи", delegated)
    }

    @Test
    fun `empty journal still writes the crash event`() {
        val crashFile = folder.newFile("empty-journal.log")
        val handler = CrashLogHandler(
            crashFile = crashFile,
            recentRecords = { emptyList() },
            previous = null,
            clock = { 7L },
        )

        handler.uncaughtException(Thread.currentThread(), RuntimeException("solo"))

        val text = crashFile.readText()
        assertTrue(text.contains("name=crash.uncaught"))
        assertTrue("хвост журнала не пишется, если он пуст", !text.contains("последние записи"))
    }
}
