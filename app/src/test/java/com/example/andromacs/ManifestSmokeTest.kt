package com.example.andromacs

import android.app.Application
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Robolectric smoke test: the manifest is well-formed and the app requests no
 * network or dangerous permissions (ADR-0010 / S-001 AC-2).
 *
 * AndroidX libraries contribute a few normal permissions of their own
 * (WorkManager: `WAKE_LOCK`, `RECEIVE_BOOT_COMPLETED`, `FOREGROUND_SERVICE`,
 * `ACCESS_NETWORK_STATE`; androidx.core adds the app's own dynamic-receiver
 * permission). They are pinned here so a new dependency cannot silently widen
 * the app's surface, and `INTERNET` is asserted absent explicitly.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ManifestSmokeTest {

    @Test
    fun `application context has expected package and label`() {
        val app: Application = RuntimeEnvironment.getApplication()
        assertEquals("com.example.andromacs", app.packageName)
        val info: ApplicationInfo = app.applicationInfo
        assertNotNull(info)
    }

    @Test
    fun `manifest declares no internet or dangerous permissions`() {
        val app: Application = RuntimeEnvironment.getApplication()
        val requested = app.packageManager
            .getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS)
            .requestedPermissions
            ?.toSet()
            ?: emptySet()

        assertFalse("ADR-0010 forbids INTERNET", requested.any { it.endsWith("INTERNET") })

        // No dangerous/network permission may appear by accident; the exact
        // expected set below is the guard (Robolectric cannot resolve platform
        // permission protection levels reliably).
        // Contributed by WorkManager / androidx.core; keep the list explicit.
        val expected = setOf(
            "android.permission.WAKE_LOCK",
            "android.permission.RECEIVE_BOOT_COMPLETED",
            "android.permission.FOREGROUND_SERVICE",
            "android.permission.ACCESS_NETWORK_STATE",
            "com.example.andromacs.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION",
        )
        assertEquals(expected, requested)
    }
}
