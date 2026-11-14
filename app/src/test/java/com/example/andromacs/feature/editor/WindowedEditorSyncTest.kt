package com.example.andromacs.feature.editor

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Composing guard of the windowed editor (T-158, ADR-0020 §4, T-155 §8.1).
 *
 * Pure decision extracted from `EditorContent`: external sync (window rewrite +
 * counter-scroll) is applied only when there is work and the IME is not
 * composing. The Compose wiring itself is checked on the emulator (T-161).
 */
class WindowedEditorSyncTest {

    @Test
    fun noWorkNeverApplies() {
        assertFalse(shouldApplyWindowedSync(composing = false, hasExternalWork = false))
        assertFalse(shouldApplyWindowedSync(composing = true, hasExternalWork = false))
    }

    @Test
    fun workAppliesWhenNotComposing() {
        assertTrue(shouldApplyWindowedSync(composing = false, hasExternalWork = true))
    }

    @Test
    fun workIsDeferredWhileComposing() {
        assertFalse(shouldApplyWindowedSync(composing = true, hasExternalWork = true))
    }
}
