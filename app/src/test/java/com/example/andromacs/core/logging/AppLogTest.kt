package com.example.andromacs.core.logging

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** JVM tests for the process-wide [AppLog] facade (T-073 / S-013 TC-5). */
class AppLogTest {

    @Before
    fun setUp() {
        AppLog.reset()
    }

    @After
    fun tearDown() {
        AppLog.reset()
    }

    @Test
    fun `install swaps the delegate`() {
        val installed = EventLog()

        AppLog.install(installed)

        assertSame(installed, AppLog.log)
    }

    @Test
    fun `reset installs a fresh empty journal`() {
        val installed = EventLog()
        AppLog.install(installed)

        AppLog.reset()

        assertNotSame(installed, AppLog.log)
        assertTrue(AppLog.log.recentRecords().isEmpty())
    }

    @Test
    fun `events and counters through the facade land in the installed journal`() {
        val installed = EventLog()
        AppLog.install(installed)

        AppLog.event("ui.test", EventKind.USER_ACTION, mapOf("target" to "button"))
        AppLog.counter("nav.clicks")

        val records = installed.recentRecords()
        assertEquals(2, records.size)
        val event = records.filterIsInstance<LogRecord.Event>().single()
        assertEquals("ui.test", event.name)
        assertEquals(mapOf("target" to "button"), event.attributes)
        val counter = records.filterIsInstance<LogRecord.Counter>().single()
        assertEquals(1L, counter.total)
    }

    @Test
    fun `measure through the facade updates the installed journal stats`() {
        val installed = EventLog()
        AppLog.install(installed)

        val result = AppLog.measure("perf.test") { 42 }

        assertEquals(42, result)
        assertEquals(1L, installed.stat("perf.test")?.count)
    }
}
