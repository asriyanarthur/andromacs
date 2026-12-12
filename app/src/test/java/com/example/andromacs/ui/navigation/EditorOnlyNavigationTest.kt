package com.example.andromacs.ui.navigation

import com.example.andromacs.feature.buffer.BufferEntry
import com.example.andromacs.feature.buffer.BufferNavigation
import org.junit.Assert.assertEquals
import org.junit.Test

/** Red/green navigation guards of the first editor-only cutover (S-066/T-384). */
class EditorOnlyNavigationTest {

    @Test
    fun `editor codec round trips target line and initial focus but not replace one shot`() {
        val screen = Screen.Editor(
            path = "inbox.org",
            initialStartLine = 12,
            initialReplaceRegex = true,
            initialFocus = true,
        )

        assertEquals(
            arrayListOf<Any>("editor", "inbox.org", 12, 1),
            ScreenCodec.encode(screen),
        )
        assertEquals(
            Screen.Editor("inbox.org", initialStartLine = 12, initialFocus = true),
            ScreenCodec.decode(ScreenCodec.encode(screen)),
        )
    }

    @Test
    fun `file buffer always opens editor`() {
        assertEquals(Screen.Editor("a.org"), BufferNavigation.screenOf(BufferEntry("a.org")))
    }
}
