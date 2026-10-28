package com.example.andromacs.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Plain JVM unit test for the app-level constants (S-001 AC-1: the bootstrap
 * text must be exactly what the UI renders).
 */
class BuildInfoTest {

    @Test
    fun `bootstrap message is the exact text required by S-001`() {
        assertEquals("andromacs: SDD bootstrap successful", BuildInfo.BOOTSTRAP_MESSAGE)
    }

    @Test
    fun `bootstrap message contains app name`() {
        assertTrue(BuildInfo.BOOTSTRAP_MESSAGE.startsWith(BuildInfo.APP_NAME))
    }

    @Test
    fun `package name matches the application id`() {
        assertEquals("com.example.andromacs", BuildInfo.PACKAGE_NAME)
    }
}
