package com.example.andromacs.core.settings

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Pure JVM tests of the font size setting value (S-043 FR-1, T-251):
 * the accepted OQ-S043-9 scale and the storage-name parsing.
 */
class FontSizeTest {

    @Test
    fun `scales are the accepted OQ-S043-9 default`() {
        assertEquals(0.8f, FontSize.XS.scale, 0f)
        assertEquals(0.9f, FontSize.S.scale, 0f)
        assertEquals(1.0f, FontSize.M.scale, 0f)
        assertEquals(1.2f, FontSize.L.scale, 0f)
    }

    @Test
    fun `storage names round-trip for every size`() {
        FontSize.entries.forEach { size ->
            assertEquals(size, FontSize.fromStorageName(size.storageName))
        }
    }

    @Test
    fun `missing or unknown storage name falls back to M`() {
        assertEquals(FontSize.M, FontSize.fromStorageName(null))
        assertEquals(FontSize.M, FontSize.fromStorageName(""))
        assertEquals(FontSize.M, FontSize.fromStorageName("xxl"))
        assertEquals(FontSize.M, FontSize.fromStorageName("M"))
    }
}