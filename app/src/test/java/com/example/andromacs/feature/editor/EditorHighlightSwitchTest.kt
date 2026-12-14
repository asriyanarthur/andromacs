package com.example.andromacs.feature.editor

import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.logging.LogRecord
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** T-395: the on-device A/B switch of the syntax highlighting. */
class EditorHighlightSwitchTest {

    @Before
    fun setUp() {
        AppLog.reset()
        EditorHighlightSwitch.enabled.value = true
    }

    @After
    fun tearDown() {
        EditorHighlightSwitch.enabled.value = true
        AppLog.reset()
    }

    @Test
    fun `highlighting is on by default and every change is journaled once`() {
        assertTrue(EditorHighlightSwitch.enabled.value)
        assertTrue(changes().isEmpty())

        EditorHighlightSwitch.set(false)
        EditorHighlightSwitch.set(false)
        EditorHighlightSwitch.set(true)

        assertTrue(EditorHighlightSwitch.enabled.value)
        assertEquals(listOf("false", "true"), changes())
    }

    private fun changes(): List<String> =
        AppLog.log.recentRecords()
            .filter { it.name == EditorHighlightSwitch.EVENT }
            .map { (it as LogRecord.Event).attributes.getValue(EditorHighlightSwitch.ATTR_ENABLED) }
}
