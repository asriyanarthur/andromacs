package com.example.andromacs

import android.view.View
import android.view.ViewGroup
import androidx.core.view.ViewCompat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * T-151 (AC-1, JVM part): the window of [MainActivity] is excluded from
 * autofill, so Compose never pushes the whole editor document into an autofill
 * session (`TransactionTooLargeException` on ~400 KiB files).
 *
 * The behaviour on a device (typing in the editor without a FATAL) is the
 * tester's scenario on the emulator; this test pins the JVM-observable part of
 * the fix: the decorView flag set in `onCreate` **and** that the Compose host
 * added under it resolves as not important for autofill, so the framework
 * skips the whole Compose subtree (Compose's own root view hardcodes
 * `IMPORTANT_FOR_AUTOFILL_YES`, which is why only the window root works).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MainActivityAutofillTest {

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
}
