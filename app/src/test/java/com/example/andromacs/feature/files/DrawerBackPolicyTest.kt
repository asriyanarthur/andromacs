package com.example.andromacs.feature.files

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * TC-6 (S-020 FR-A5, T-114): the system "Back" priority is pure policy.
 *
 * An open drawer consumes "Back" first — the outline handler (narrowing
 * cancel, then leaving the file) is not reached. Only after the drawer is
 * closed does narrowing get cancelled, and only then is the file left.
 */
class DrawerBackPolicyTest {

    @Test
    fun openDrawer_closesDrawer_beforeNarrowingAndLeaving() {
        assertEquals(
            DrawerBackAction.CLOSE_DRAWER,
            DrawerBackPolicy.resolve(drawerOpen = true, narrowingActive = true),
        )
        assertEquals(
            DrawerBackAction.CLOSE_DRAWER,
            DrawerBackPolicy.resolve(drawerOpen = true, narrowingActive = false),
        )
    }

    @Test
    fun closedDrawer_cancelsNarrowingNext() {
        assertEquals(
            DrawerBackAction.CANCEL_NARROWING,
            DrawerBackPolicy.resolve(drawerOpen = false, narrowingActive = true),
        )
    }

    @Test
    fun withoutDrawerAndNarrowing_backLeavesFile() {
        assertEquals(
            DrawerBackAction.LEAVE_FILE,
            DrawerBackPolicy.resolve(drawerOpen = false, narrowingActive = false),
        )
    }

    @Test
    fun drawerHandlesBack_onlyWhileOpen() {
        assertTrue(DrawerBackPolicy.drawerHandlesBack(drawerOpen = true))
        assertFalse(DrawerBackPolicy.drawerHandlesBack(drawerOpen = false))
    }
}
