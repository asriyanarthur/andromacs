package com.example.andromacs.feature.editor

import com.example.andromacs.core.editor.LargeFileEditPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Rules for showing the large-file warning (T-154, AC-1…AC-3).
 *
 * The demo/E2E files are small, so the guard must stay invisible for them; it
 * fires only above the `:core:editor` threshold and disappears once the user
 * has confirmed the risk.
 */
class LargeFileGuardTest {

    private val threshold = LargeFileEditPolicy.EDITOR_SIZE_WARNING_BYTES

    @Test
    fun notLoaded_yet_doesNotShow() {
        assertFalse(LargeFileGuard.shouldShow(null, confirmed = false))
    }

    @Test
    fun smallFile_doesNotShow() {
        // demo.org and the other E2E fixtures stay below the threshold.
        assertFalse(LargeFileGuard.shouldShow(12 * 1024, confirmed = false))
        assertFalse(LargeFileGuard.shouldShow(threshold.toInt(), confirmed = false))
    }

    @Test
    fun largeFile_showsUntilConfirmed() {
        val large = (threshold + 1024).toInt()
        assertTrue(LargeFileGuard.shouldShow(large, confirmed = false))
        assertFalse(LargeFileGuard.shouldShow(large, confirmed = true))
    }

    @Test
    fun measuredCrashSize_showsWarning() {
        // 409 388 B parcel payload from T-151 (file 399 KiB).
        assertTrue(LargeFileGuard.shouldShow(409_388, confirmed = false))
    }

    @Test
    fun sizeKilobytes_floorsPartialKiB() {
        assertEquals(399L, LargeFileGuard.sizeKilobytes(399 * 1024))
        assertEquals(399L, LargeFileGuard.sizeKilobytes(399 * 1024 + 1023))
        assertEquals(0L, LargeFileGuard.sizeKilobytes(1023))
    }

    // --- one journal record per dialog showing (T-160) ----------------------

    @Test
    fun warningLoggedOncePerShowing() {
        // First composition of the warning dialog logs.
        assertTrue(LargeFileGuard.shouldLogWarning(showWarning = true, alreadyLogged = false))
        // A recomposition / reload that re-shows the same dialog does not.
        assertFalse(LargeFileGuard.shouldLogWarning(showWarning = true, alreadyLogged = true))
    }

    @Test
    fun noWarning_neverLogs() {
        assertFalse(LargeFileGuard.shouldLogWarning(showWarning = false, alreadyLogged = false))
        assertFalse(LargeFileGuard.shouldLogWarning(showWarning = false, alreadyLogged = true))
    }
}
