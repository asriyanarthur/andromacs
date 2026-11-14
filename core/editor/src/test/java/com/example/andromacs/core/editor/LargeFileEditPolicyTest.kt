package com.example.andromacs.core.editor

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Boundary tests for [LargeFileEditPolicy] (T-154, guard before S-029).
 *
 * The guard must be silent for ordinary notes (the E2E demo file is small) and
 * must fire for anything above the documented 150 KiB threshold. The boundary
 * itself is intentionally not warned about; negative/unknown sizes never warn.
 */
class LargeFileEditPolicyTest {

    @Test
    fun belowThreshold_doesNotConfirm() {
        assertFalse(LargeFileEditPolicy.shouldConfirm(0L))
        assertFalse(LargeFileEditPolicy.shouldConfirm(50L * 1024L))
        assertFalse(LargeFileEditPolicy.shouldConfirm(LargeFileEditPolicy.EDITOR_SIZE_WARNING_BYTES - 1))
    }

    @Test
    fun exactlyAtThreshold_doesNotConfirm() {
        // 150 KiB is still below the danger zone: the rule is ">", not ">=".
        assertFalse(LargeFileEditPolicy.shouldConfirm(LargeFileEditPolicy.EDITOR_SIZE_WARNING_BYTES))
    }

    @Test
    fun aboveThreshold_confirms() {
        assertTrue(LargeFileEditPolicy.shouldConfirm(LargeFileEditPolicy.EDITOR_SIZE_WARNING_BYTES + 1))
        assertTrue(LargeFileEditPolicy.shouldConfirm(399L * 1024L))
        // The measured crashing payload (T-151) must always be guarded.
        assertTrue(LargeFileEditPolicy.shouldConfirm(409_388L))
    }

    @Test
    fun unknownOrNegativeSize_doesNotConfirm() {
        assertFalse(LargeFileEditPolicy.shouldConfirm(-1L))
        assertFalse(LargeFileEditPolicy.shouldConfirm(Long.MIN_VALUE))
    }

    @Test
    fun thresholdIs150KiB() {
        assertEquals(153_600L, LargeFileEditPolicy.EDITOR_SIZE_WARNING_BYTES)
    }

    // --- long-line predicate (T-160, prepared for the post-T-161 switch) -----

    @Test
    fun longLine_thresholdIs96KiB() {
        assertEquals(98_304L, LargeFileEditPolicy.LONG_LINE_WARNING_BYTES)
    }

    @Test
    fun ordinaryLines_doNotConfirmLongLine() {
        // Even a wide (400 KiB) note's lines are far below 96 KiB.
        assertFalse(LargeFileEditPolicy.shouldConfirmLongLine(0L))
        assertFalse(LargeFileEditPolicy.shouldConfirmLongLine(1_024L))
        assertFalse(LargeFileEditPolicy.shouldConfirmLongLine(64L * 1024L))
    }

    @Test
    fun exactlyAtLongLineThreshold_doesNotConfirm() {
        assertFalse(
            LargeFileEditPolicy.shouldConfirmLongLine(LargeFileEditPolicy.LONG_LINE_WARNING_BYTES),
        )
    }

    @Test
    fun pathologicalLongLine_confirms() {
        assertTrue(
            LargeFileEditPolicy.shouldConfirmLongLine(
                LargeFileEditPolicy.LONG_LINE_WARNING_BYTES + 1,
            ),
        )
        // The whole parcel of the T-150/T-151 crash was one binder payload; a
        // single line that big must always be guarded.
        assertTrue(LargeFileEditPolicy.shouldConfirmLongLine(409_388L))
    }

    @Test
    fun unknownOrNegativeLongLine_doesNotConfirm() {
        assertFalse(LargeFileEditPolicy.shouldConfirmLongLine(-1L))
        assertFalse(LargeFileEditPolicy.shouldConfirmLongLine(Long.MIN_VALUE))
    }
}
