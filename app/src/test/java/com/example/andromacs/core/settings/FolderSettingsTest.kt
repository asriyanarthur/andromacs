package com.example.andromacs.core.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM tests for the [FolderSettings] snapshot semantics (T-012).
 *
 * They do not need Android APIs; like every `:app` unit test they run through
 * the Android Gradle Plugin task and therefore require an Android SDK.
 */
class FolderSettingsTest {

    @Test
    fun `defaults mean no folder and no scan`() {
        val settings = FolderSettings()

        assertNull(settings.folderUri)
        assertNull(settings.folderRootId)
        assertNull(settings.lastScanAt)
        assertTrue(settings.mirrorEnabled)
        assertFalse(settings.hasFolder)
        // S-043 FR-1 (T-251): the default font size is the current look.
        assertEquals(FontSize.M, settings.fontSize)
        // S-048 FR-3 (T-279): the default is wrap (current look 1:1).
        assertFalse(settings.truncateLines)
        // S-054 FR-2 (T-300): no key = the Org default ARCHIVE is not inherited.
        assertNull(settings.tagsExcludeFromInheritance)
    }

    @Test
    fun `copy can change the font size without losing the selection`() {
        val selected = FolderSettings(
            folderUri = "content://tree/primary%3AOrg",
            folderRootId = "primary:Org",
        )

        val resized = selected.copy(fontSize = FontSize.XS)

        assertEquals(FontSize.XS, resized.fontSize)
        assertEquals(selected.folderUri, resized.folderUri)
        assertEquals(selected.folderRootId, resized.folderRootId)
    }

    @Test
    fun `selected folder may have no root id`() {
        val settings = FolderSettings(
            folderUri = "content://com.android.externalstorage.documents/tree/primary%3AOrg",
            folderRootId = null,
        )

        assertTrue(settings.hasFolder)
        assertNull(settings.folderRootId)
    }

    @Test
    fun `copy can update the scan time without losing the selection`() {
        val selected = FolderSettings(
            folderUri = "content://tree/primary%3AOrg",
            folderRootId = "primary:Org",
        )

        val scanned = selected.copy(lastScanAt = 1_700_000_000_000L)

        assertEquals(selected.folderUri, scanned.folderUri)
        assertEquals(selected.folderRootId, scanned.folderRootId)
        assertEquals(1_700_000_000_000L, scanned.lastScanAt)
    }
}
