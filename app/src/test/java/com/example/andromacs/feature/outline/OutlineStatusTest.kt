package com.example.andromacs.feature.outline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** JVM-contract of the outline mode-line position (P-010, T-380). */
class OutlineStatusTest {

    @Test
    fun percent_emptyOrMissingPoint_hasNoPosition() {
        assertNull(OutlineStatus.percent(rowIndex = null, rowCount = 10))
        assertNull(OutlineStatus.percent(rowIndex = 0, rowCount = 0))
        assertNull(OutlineStatus.percent(rowIndex = 0, rowCount = -1))
    }

    @Test
    fun percent_coversFirstMiddleAndLastRows() {
        assertEquals(0, OutlineStatus.percent(rowIndex = 0, rowCount = 101))
        assertEquals(50, OutlineStatus.percent(rowIndex = 50, rowCount = 101))
        assertEquals(100, OutlineStatus.percent(rowIndex = 100, rowCount = 101))
    }

    @Test
    fun percent_singleAccessibleRowIsBot() {
        assertEquals(100, OutlineStatus.percent(rowIndex = 0, rowCount = 1))
    }

    @Test
    fun percent_clampsOutOfRangeRows() {
        assertEquals(0, OutlineStatus.percent(rowIndex = -5, rowCount = 11))
        assertEquals(100, OutlineStatus.percent(rowIndex = 999, rowCount = 11))
    }

    @Test
    fun percent_roundsLikeEditorStatus() {
        assertEquals(33, OutlineStatus.percent(rowIndex = 1, rowCount = 4))
        assertEquals(67, OutlineStatus.percent(rowIndex = 2, rowCount = 4))
    }
}
