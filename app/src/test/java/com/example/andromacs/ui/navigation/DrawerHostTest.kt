package com.example.andromacs.ui.navigation

import android.content.res.Configuration
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM test of the permanent-drawer rule (T-252, S-043 FR-2; amends S-020
 * FR-A6/OQ-038): permanent only on the expanded width class **in portrait**,
 * every landscape layout is modal.
 */
class DrawerHostTest {

    private val portrait = Configuration.ORIENTATION_PORTRAIT
    private val landscape = Configuration.ORIENTATION_LANDSCAPE

    @Test
    fun `wide portrait keeps the permanent drawer`() {
        assertTrue(isExpandedDrawer(widthDp = EXPANDED_DRAWER_MIN_WIDTH_DP, orientation = portrait))
        assertTrue(isExpandedDrawer(widthDp = 1280, orientation = portrait))
    }

    @Test
    fun `landscape is modal even on an expanded width`() {
        assertFalse(isExpandedDrawer(widthDp = EXPANDED_DRAWER_MIN_WIDTH_DP, orientation = landscape))
        assertFalse(isExpandedDrawer(widthDp = 1280, orientation = landscape))
        // A landscape phone sits in the expanded width class (800–900 dp).
        assertFalse(isExpandedDrawer(widthDp = 891, orientation = landscape))
    }

    @Test
    fun `narrow portrait is modal`() {
        assertFalse(isExpandedDrawer(widthDp = EXPANDED_DRAWER_MIN_WIDTH_DP - 1, orientation = portrait))
        assertFalse(isExpandedDrawer(widthDp = 411, orientation = portrait))
    }
}
