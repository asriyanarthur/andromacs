package com.example.andromacs.core.logging

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PerformanceCountersTest {

    @Test
    fun `records count total min max last`() {
        val counters = PerformanceCounters()

        counters.record("outline.load", 100)
        counters.record("outline.load", 300)
        counters.record("outline.load", 50)

        val stat = counters.stat("outline.load")
        assertEquals(3L, stat?.count)
        assertEquals(450L, stat?.totalMillis)
        assertEquals(50L, stat?.minMillis)
        assertEquals(300L, stat?.maxMillis)
        assertEquals(50L, stat?.lastMillis)
        assertEquals(150L, stat?.averageMillis)
    }

    @Test
    fun `unknown name has no stat`() {
        assertNull(PerformanceCounters().stat("missing"))
    }

    @Test
    fun `stats are sorted by name`() {
        val counters = PerformanceCounters()
        counters.record("mirror.sync", 10)
        counters.record("folder.scan", 20)
        counters.record("agenda.query", 30)

        assertEquals(
            listOf("agenda.query", "folder.scan", "mirror.sync"),
            counters.stats().map { it.name },
        )
    }

    @Test
    fun `reset clears all measurements`() {
        val counters = PerformanceCounters()
        counters.record("outline.load", 100)

        counters.reset()

        assertTrue(counters.stats().isEmpty())
        assertNull(counters.stat("outline.load"))
    }

    @Test
    fun `average is zero for an empty stat`() {
        val stat = TimingStat(
            name = "empty",
            count = 0,
            totalMillis = 0,
            minMillis = 0,
            maxMillis = 0,
            lastMillis = 0,
        )

        assertEquals(0L, stat.averageMillis)
    }
}
