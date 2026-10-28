package com.example.andromacs.core.parser

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Tests for [DrawerParser] and [SrcBlockParser] (T-022).
 */
class BlockParsersTest {

    @Test
    fun `drawer names are parsed and END is a close line`() {
        assertEquals("LOGBOOK", DrawerParser.openName(":LOGBOOK:"))
        assertEquals("PROPERTIES", DrawerParser.openName("  :PROPERTIES:  "))
        assertEquals("my-drawer", DrawerParser.openName(":my-drawer:"))
        assertEquals("Заметки", DrawerParser.openName(":Заметки:"))

        assertNull(DrawerParser.openName(":END:"))
        assertNull(DrawerParser.openName(":end:"))
        assertNull(DrawerParser.openName(":KEY: value"))
        assertNull(DrawerParser.openName("text"))
        assertNull(DrawerParser.openName(":a b:"))
    }

    @Test
    fun `drawer close is case-insensitive and accepts CRLF`() {
        assertTrue(DrawerParser.isClose(":END:"))
        assertTrue(DrawerParser.isClose("  :end:  "))
        assertTrue(DrawerParser.isClose(":END:\r"))
        assertFalse(DrawerParser.isClose(":LOGBOOK:"))
        assertFalse(DrawerParser.isClose(":END: trailing"))
        assertFalse(DrawerParser.isClose("text"))
    }

    @Test
    fun `src open carries the language`() {
        assertEquals(SrcBlockOpen("kotlin"), SrcBlockParser.parseOpen("#+BEGIN_SRC kotlin"))
        assertEquals(SrcBlockOpen("python"), SrcBlockParser.parseOpen("#+begin_src python -n"))
        assertEquals(SrcBlockOpen("kotlin"), SrcBlockParser.parseOpen("  #+BEGIN_SRC\tkotlin  "))
        assertEquals(SrcBlockOpen("sh"), SrcBlockParser.parseOpen("#+BEGIN_SRC sh\r"))
    }

    @Test
    fun `src open without a language is still a block`() {
        assertEquals(SrcBlockOpen(null), SrcBlockParser.parseOpen("#+BEGIN_SRC"))
        assertEquals(SrcBlockOpen(null), SrcBlockParser.parseOpen("#+BEGIN_SRC   "))
        assertEquals(SrcBlockOpen(null), SrcBlockParser.parseOpen("#+begin_src\t"))
        assertNull(SrcBlockParser.parseOpen("#+BEGIN_SRCX"))
        assertNull(SrcBlockParser.parseOpen("#+END_SRC"))
        assertNull(SrcBlockParser.parseOpen("text"))
    }

    @Test
    fun `src close is case-insensitive and accepts CRLF`() {
        assertTrue(SrcBlockParser.isClose("#+END_SRC"))
        assertTrue(SrcBlockParser.isClose("  #+end_src  "))
        assertTrue(SrcBlockParser.isClose("#+END_SRC\r"))
        assertFalse(SrcBlockParser.isClose("#+BEGIN_SRC"))
        assertFalse(SrcBlockParser.isClose("text"))
    }
}
