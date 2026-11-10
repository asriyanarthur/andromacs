package com.example.andromacs.feature.diagnostics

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
}
