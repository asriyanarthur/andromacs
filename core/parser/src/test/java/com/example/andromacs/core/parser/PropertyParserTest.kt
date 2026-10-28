package com.example.andromacs.core.parser

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Tests for [PropertyParser] (S-004 FR-3, T-022).
 */
class PropertyParserTest {

    @Test
    fun `parses aligned property values without padding`() {
        assertEquals(
            PropertyEntry("ID", "a1b2c3d4-0000-1111-2222-333344445555"),
            PropertyParser.parse(":ID:       a1b2c3d4-0000-1111-2222-333344445555"),
        )
        assertEquals(PropertyEntry("CUSTOM_ID", "alpha"), PropertyParser.parse(":CUSTOM_ID: alpha"))
        assertEquals(PropertyEntry("Effort", "2h"), PropertyParser.parse(":Effort:   2h"))
        assertEquals(PropertyEntry("Location", "Home"), PropertyParser.parse("  :Location:   Home   "))
    }

    @Test
    fun `empty values and colons inside values are supported`() {
        assertEquals(PropertyEntry("Empty", ""), PropertyParser.parse(":Empty:"))
        assertEquals(PropertyEntry("Empty", ""), PropertyParser.parse(":Empty:   "))
        assertEquals(
            PropertyEntry("URL", "https://example.org/a:b"),
            PropertyParser.parse(":URL: https://example.org/a:b"),
        )
    }

    @Test
    fun `keys and values support unicode and CRLF`() {
        assertEquals(PropertyEntry("Автор", "Иван"), PropertyParser.parse(":Автор:   Иван \r"))
        assertEquals(PropertyEntry("Key", "value"), PropertyParser.parse(":Key:\tvalue\r"))
    }

    @Test
    fun `END terminates a properties drawer and is not a property`() {
        assertNull(PropertyParser.parse(":END:"))
        assertNull(PropertyParser.parse(":end:   "))
    }

    @Test
    fun `ignores non-property lines`() {
        val notProperties = listOf(
            "",
            "ID: value",
            ":ID",
            ":A B: value",
            "* Headline",
            "#+TITLE: Notes",
            "text",
        )

        for (line in notProperties) {
            assertNull(PropertyParser.parse(line), "must not be a property: \"$line\"")
        }
    }
}
