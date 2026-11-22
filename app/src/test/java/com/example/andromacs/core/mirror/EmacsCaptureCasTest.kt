package com.example.andromacs.core.mirror

import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.mirror.TrackedFile
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure compare-and-swap refusal rule for the Emacs capture write (T-094, TC-5):
 * a stale baseline must refuse the write so the file is never touched at a
 * possibly wrong insertion line.
 */
class EmacsCaptureCasTest {

    private val bytes = "* A\nbody\n".toByteArray()
    private val fingerprint = FileFingerprint.of(bytes)
    private val tracked = TrackedFile(
        relativePath = "a.org",
        fingerprint = fingerprint,
        revision = 5,
        syncedAtEpochMillis = 1_700_000_000_000,
    )

    @Test
    fun `matching baseline is not stale`() {
        assertFalse(EmacsCaptureCas.isStale(tracked, 5, fingerprint.sha256Hex, bytes))
    }

    @Test
    fun `hash comparison is case-insensitive`() {
        assertFalse(EmacsCaptureCas.isStale(tracked, 5, fingerprint.sha256Hex.uppercase(), bytes))
    }

    @Test
    fun `untracked file is stale`() {
        assertTrue(EmacsCaptureCas.isStale(null, 5, fingerprint.sha256Hex, bytes))
    }

    @Test
    fun `revision mismatch is stale`() {
        assertTrue(EmacsCaptureCas.isStale(tracked, 6, fingerprint.sha256Hex, bytes))
    }

    @Test
    fun `hash mismatch is stale`() {
        assertTrue(EmacsCaptureCas.isStale(tracked, 5, "deadbeef", bytes))
    }

    @Test
    fun `external content drift is stale even when revision matches`() {
        val changed = "* A\nbody changed\n".toByteArray()
        assertTrue(EmacsCaptureCas.isStale(tracked, 5, fingerprint.sha256Hex, changed))
    }
}
