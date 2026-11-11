package com.example.andromacs.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM tests for [AppVersion] (T-106).
 *
 * Plain JUnit — no Android needed: [AppVersion] is a plain data class and
 * only its formatting is under test.
 */
class AppVersionTest {

    private fun version(
        versionName: String = "0.1.0",
        versionCode: Int = 1,
        buildType: String = "debug",
        gitCommit: String = "f45587a",
    ) = AppVersion(
        versionName = versionName,
        versionCode = versionCode,
        buildType = buildType,
        gitCommit = gitCommit,
    )

    @Test
    fun `release shows the version name and the build number`() {
        assertEquals("0.1.0 (1)", version().release)
    }

    @Test
    fun `commit label of a clean checkout is the plain commit`() {
        assertEquals("f45587a", version().commitLabel)
    }

    @Test
    fun `commit label of a dirty tree says so`() {
        assertEquals(
            "f45587a (незакоммиченные изменения)",
            version(gitCommit = "f45587a+dirty").commitLabel,
        )
    }

    @Test
    fun `commit label of a build without git is unknown`() {
        assertEquals("неизвестно", version(gitCommit = "unknown").commitLabel)
        assertEquals("неизвестно", version(gitCommit = "").commitLabel)
    }
    @Test
    fun `build type is translated for the user`() {
        assertEquals("отладочная", version(buildType = "debug").buildTypeLabel)
        assertEquals("выпускная", version(buildType = "release").buildTypeLabel)
    }

    @Test
    fun `unknown build type is shown as is`() {
        assertEquals("custom", version(buildType = "custom").buildTypeLabel)
    }

    @Test
    fun `build label combines the commit and the build type`() {
        assertEquals("f45587a, отладочная", version().buildLabel)
    }

    @Test
    fun `current version comes from the build config`() {
        // The APK itself must carry the values, so a build always reports
        // itself correctly (T-106 AC-1).
        val current = AppVersion.current
        assertTrue("version name must not be blank", current.versionName.isNotBlank())
        assertTrue("version code must be positive", current.versionCode > 0)
        assertTrue("build type must not be blank", current.buildType.isNotBlank())
        assertTrue("git commit must not be blank", current.gitCommit.isNotBlank())
    }
}
