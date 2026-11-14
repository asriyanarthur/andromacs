package com.example.andromacs

import android.view.View
import android.view.ViewGroup
import android.view.autofill.AutofillManager
import androidx.core.view.ViewCompat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements

/**
 * T-151 (AC-1, JVM part): autofill can never see the editor, so Compose never
 * pushes the whole editor document into an autofill session
 * (`TransactionTooLargeException` on ~400 KiB files).
 *
 * Round 1 pinned only the decorView flag; the emulator gate showed that Compose
 * reaches the platform `AutofillManager` directly (virtual view ids), so the
 * flag alone does not stop the document from being parcelled. Round 2 adds
 * `AutofillManager.disableAutofillServices()` in `onCreate`; this test pins
 * that the call is made, plus the round-1 flag (kept as a best effort for the
 * classic View path / API 26–27).
 *
 * The behaviour on a device (typing in the editor without a FATAL) is the
 * tester's scenario on the emulator.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], shadows = [MainActivityAutofillTest.RecordingAutofillManager::class])
class MainActivityAutofillTest {

    @Before
    fun resetRecording() {
        RecordingAutofillManager.disableCalls = 0
    }

    @Test
    fun `autofill services are disabled for the app on create`() {
        Robolectric.buildActivity(MainActivity::class.java).create().get()

        assertEquals(1, RecordingAutofillManager.disableCalls)
    }

    @Test
    fun `editor window is excluded from autofill`() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).create().get()

        assertEquals(
            View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS,
            ViewCompat.getImportantForAutofill(activity.window.decorView),
        )
    }

    @Test
    fun `compose host under the window is not important for autofill`() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).create().get()

        val content = activity.findViewById<ViewGroup>(android.R.id.content)
        val host = content.getChildAt(0)
        assertNotNull("compose host is expected as the only content child", host)
        assertFalse(ViewCompat.isImportantForAutofill(host))
    }

    /**
     * Robolectric's stock `ShadowAutofillManager` has no implementation for
     * `disableAutofillServices()` (it only models `isEnabled`/`setEnabled`),
     * and the real framework method returns early when no autofill service is
     * bound — invisible to a JVM test. This local shadow records the call, so
     * the fix is observable; every other method falls through to the real
     * (instrumented) implementation.
     */
    @Implements(AutofillManager::class)
    class RecordingAutofillManager {

        @Implementation
        protected fun disableAutofillServices() {
            disableCalls++
        }

        companion object {
            @JvmStatic
            var disableCalls = 0
        }
    }
}
