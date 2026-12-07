package com.example.andromacs.core.logging

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Проводка T-323 в реальном процессе приложения (R-INSTR): instrumentation
 * стартует с целевой [com.example.andromacs.AndromacsApplication], поэтому
 * здесь можно проверить, что `installDiagnostics()` действительно поставил
 * [CrashLogHandler] обработчиком по умолчанию. Поведение самого обработчика
 * (файл, стек, делегирование) — в JVM `CrashLogHandlerTest`.
 */
@RunWith(AndroidJUnit4::class)
class CrashHandlerInstallTest {

    @Test
    fun defaultUncaughtExceptionHandlerIsTheAppCrashLogHandler() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
        assertTrue(
            "приложение стартовало (AndromacsApplication.onCreate) — instrumentation context: ${app.javaClass.simpleName}",
            app is com.example.andromacs.AndromacsApplication,
        )
        assertTrue(
            "Thread.getDefaultUncaughtExceptionHandler() = ${Thread.getDefaultUncaughtExceptionHandler()}",
            Thread.getDefaultUncaughtExceptionHandler() is CrashLogHandler,
        )
    }
}
