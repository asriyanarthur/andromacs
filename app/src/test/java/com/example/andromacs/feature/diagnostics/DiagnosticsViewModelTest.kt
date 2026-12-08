package com.example.andromacs.feature.diagnostics

import com.example.andromacs.app.AppVersion
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.logging.EventLog
import com.example.andromacs.core.logging.LogRecord
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** JVM tests for [DiagnosticsViewModel] (T-073 / S-013 TC-6). */
class DiagnosticsViewModelTest {

    @Before
    fun setUp() {
        AppLog.reset()
    }

    @After
    fun tearDown() {
        AppLog.reset()
    }

    @Test
    fun `state contains stats sorted by total time and the recent records`() {
        val log = EventLog(clock = { 1_000L })
        log.measure("slow.op") { Thread.sleep(5) }
        log.measure("fast.op") { }
        log.event("ui.first")
        log.event("ui.second")

        val viewModel = DiagnosticsViewModel(eventLog = log, logPath = "/tmp/diagnostics.log")
        val state = viewModel.state.value

        assertEquals(listOf("slow.op", "fast.op"), state.stats.map { it.name })
        assertEquals(
            listOf("ui.first", "ui.second"),
            state.recent.filterIsInstance<LogRecord.Event>().map { it.name },
        )
        assertEquals("/tmp/diagnostics.log", state.logPath)
    }

    @Test
    fun `clear empties the recent ring and the counters`() {
        val log = EventLog()
        log.measure("op") { }
        log.event("ui.x")
        log.counter("ui.clicks")
        val viewModel = DiagnosticsViewModel(eventLog = log)

        assertTrue(viewModel.state.value.stats.isNotEmpty())
        assertTrue(viewModel.state.value.recent.isNotEmpty())

        viewModel.clear()

        assertTrue(viewModel.state.value.stats.isEmpty())
        assertTrue(viewModel.state.value.recent.isEmpty())
        assertTrue(log.recentRecords().isEmpty())

        // A fresh counter after the reset must start from 1, proving the
        // running totals were cleared too.
        log.counter("ui.clicks")
        val total = log.recentRecords().filterIsInstance<LogRecord.Counter>().single().total
        assertEquals(1L, total)
    }

    @Test
    fun `report contains the summary and recent records`() {
        val log = EventLog(clock = { 1_000L })
        log.measure("perf.op") { }
        log.event("ui.saved")
        val viewModel = DiagnosticsViewModel(eventLog = log, logPath = "/tmp/diagnostics.log")

        val report = viewModel.report()

        assertTrue(report.contains("Производительность"))
        assertTrue(report.contains("perf.op"))
        assertTrue(report.contains("ui.saved"))
        assertTrue(report.contains("/tmp/diagnostics.log"))
    }

    @Test
    fun `report states the app version and build`() {
        val version = AppVersion(
            versionName = "9.9.9",
            versionCode = 42,
            buildType = "release",
            gitCommit = "abc1234",
        )
        val viewModel = DiagnosticsViewModel(
            eventLog = EventLog(),
            logPath = "/tmp/diagnostics.log",
            appVersion = version,
        )

        val report = viewModel.report()

        assertTrue(report.contains("9.9.9 (42)"))
        assertTrue(report.contains("abc1234"))
    }

    @Test
    fun `state carries the app version`() {
        val version = AppVersion(
            versionName = "1.2.3",
            versionCode = 7,
            buildType = "debug",
            gitCommit = "deadbee",
        )
        val viewModel = DiagnosticsViewModel(eventLog = EventLog(), appVersion = version)

        assertEquals(version, viewModel.state.value.appVersion)
    }

    @Test
    fun `report appends the crash log tail when the file exists`() {
        // T-335: стек упавшего процесса — единственный след без logcat;
        // отчёт (копия) прикладывает хвост diagnostics-crash.log.
        val folder = kotlin.io.path.createTempDirectory("diag-crash")
        val crashFile = folder.resolve("diagnostics-crash.log").toFile()
        crashFile.writeText(
            buildString {
                appendLine("2026-12-08T09:00:00.000Z EVENT action=crash kind=ERROR name=crash.uncaught")
                appendLine("java.lang.IllegalStateException: boom at editor")
                appendLine("\tat com.example.andromacs.Editor(Editor.kt:1)")
            },
        )
        val viewModel = DiagnosticsViewModel(
            eventLog = EventLog(),
            logPath = "/tmp/diagnostics.log",
            crashLogPath = crashFile.absolutePath,
        )

        val report = viewModel.report()

        assertTrue(report.contains("Краш-лог"))
        assertTrue(report.contains(crashFile.absolutePath))
        assertTrue(report.contains("crash.uncaught"))
        assertTrue(report.contains("java.lang.IllegalStateException: boom at editor"))
    }

    @Test
    fun `report omits the crash section without a crash file`() {
        val missing = kotlin.io.path.createTempDirectory("diag-nocrash")
            .resolve("diagnostics-crash.log").toFile()
        val viewModel = DiagnosticsViewModel(
            eventLog = EventLog(),
            logPath = "/tmp/diagnostics.log",
            crashLogPath = missing.absolutePath,
        )

        val report = viewModel.report()

        assertTrue(!report.contains("Краш-лог"))
    }

    @Test
    fun `report survives an unreadable crash log path`() {
        val viewModel = DiagnosticsViewModel(
            eventLog = EventLog(),
            logPath = "/tmp/diagnostics.log",
            crashLogPath = "/nonexistent-dir/каша.log",
        )

        val report = viewModel.report()

        assertTrue(!report.contains("Краш-лог"))
        assertTrue(report.contains("Диагностика andromacs"))
    }
}
