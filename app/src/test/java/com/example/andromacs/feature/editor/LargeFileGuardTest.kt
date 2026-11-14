package com.example.andromacs.feature.editor

import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.editor.LargeFileEditPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Rules for showing the long-line warning (T-154, switch T-164).
 *
 * Since the windowed editor (S-029, ADR-0020 §9) the dialog guards the
 * **longest line**, not the file size: the demo/E2E files — even 400 KiB ones —
 * must stay dialog-free, while a single line above 96 KiB warns. The warning
 * disappears once the user has confirmed the risk.
 */
class LargeFileGuardTest {

    private val threshold = LargeFileEditPolicy.LONG_LINE_WARNING_BYTES.toInt()

    @Test
    fun notLoaded_yet_doesNotShow() {
        assertFalse(LargeFileGuard.shouldShow(null, confirmed = false))
    }

    @Test
    fun ordinaryLines_doNotShow() {
        // demo.org, home.org and large-400k.org have short lines.
        assertFalse(LargeFileGuard.shouldShow(0, confirmed = false))
        assertFalse(LargeFileGuard.shouldShow(100, confirmed = false))
        assertFalse(LargeFileGuard.shouldShow(64 * 1024, confirmed = false))
        assertFalse(LargeFileGuard.shouldShow(threshold, confirmed = false))
    }

    @Test
    fun longLine_showsUntilConfirmed() {
        val long = threshold + 1
        assertTrue(LargeFileGuard.shouldShow(long, confirmed = false))
        assertFalse(LargeFileGuard.shouldShow(long, confirmed = true))
    }

    @Test
    fun largeFileWithoutLongLines_doesNotShow() {
        // T-164 AC-1: a ~402 KiB document of short lines is exactly what the
        // windowed editor covers — no dialog (the old size rule would warn).
        val line = "x".repeat(100)
        val buffer = EditorBuffer.fromText(List(4_200) { line }.joinToString("\n"))
        assertTrue(
            "fixture must exceed 402 KiB",
            buffer.serializedSize > 402 * 1024,
        )
        assertEquals(line.length, buffer.maxLineBytes)
        assertFalse(LargeFileGuard.shouldShow(buffer.maxLineBytes, confirmed = false))
    }

    @Test
    fun oneHundredKiBLine_showsWarning() {
        val buffer = EditorBuffer.fromText(
            List(10) { "short line" }.joinToString("\n") + "\n" + "y".repeat(100 * 1024),
        )
        assertTrue(buffer.maxLineBytes > threshold)
        assertTrue(LargeFileGuard.shouldShow(buffer.maxLineBytes, confirmed = false))
    }

    @Test
    fun measuredCrashSize_showsWarning() {
        // 409 388 B was the autofill parcel payload of T-151; as a single line
        // it is still handed to the field whole even in windowed mode.
        assertTrue(LargeFileGuard.shouldShow(409_388, confirmed = false))
    }

    @Test
    fun sizeKilobytes_floorsPartialKiB() {
        assertEquals(100L, LargeFileGuard.sizeKilobytes(100 * 1024))
        assertEquals(100L, LargeFileGuard.sizeKilobytes(100 * 1024 + 1023))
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
