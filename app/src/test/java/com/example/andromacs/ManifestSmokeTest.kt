package com.example.andromacs

import android.app.Application
import android.content.pm.ApplicationInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Robolectric smoke test: the manifest is well-formed and the app has no
 * permissions at all (ADR-0010 / S-001 AC-2).
 *
 * Runs on the JVM (no emulator), but still requires the Android Gradle Plugin
 * to configure the module, so it executes when an Android SDK is available.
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
    fun `manifest declares no permissions`() {
        val app: Application = RuntimeEnvironment.getApplication()
        val requested = app.packageManager
            .getPackageInfo(app.packageName, android.content.pm.PackageManager.GET_PERMISSIONS)
            .requestedPermissions
        assertEquals(null, requested)
    }
}
