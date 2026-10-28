package com.example.andromacs.core.io

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for the pure scan name filters (S-002 FR-4, OQ-005).
 */
class ScanRulesTest {

    @Test
    fun `org extension is case-insensitive`() {
        assertTrue(ScanRules.isOrgFile("notes.org"))
        assertTrue(ScanRules.isOrgFile("NOTES.ORG"))
        assertTrue(ScanRules.isOrgFile("Notes.Org"))
    }

    @Test
    fun `only the terminal org extension counts`() {
        assertFalse(ScanRules.isOrgFile("notes.org.bak"))
        assertFalse(ScanRules.isOrgFile("notes.org_archive"))
        assertFalse(ScanRules.isOrgFile("org"))
        assertFalse(ScanRules.isOrgFile("notes.md"))
    }

    @Test
    fun `dotfiles are hidden`() {
        assertTrue(ScanRules.isHidden(".notes.org"))
        assertTrue(ScanRules.isHidden(".git"))
        assertFalse(ScanRules.shouldIncludeFile(".notes.org"))
        assertFalse(ScanRules.shouldEnterDirectory(".git"))
    }

    @Test
    fun `emacs backups and autosaves are temporary`() {
        assertTrue(ScanRules.isTemporary("notes.org~"))
        assertTrue(ScanRules.isTemporary("#notes.org#"))
        assertFalse(ScanRules.shouldIncludeFile("notes.org~"))
        assertFalse(ScanRules.shouldEnterDirectory("backup~"))
    }

    @Test
    fun `common temporary suffixes are skipped`() {
        for (name in listOf("a.org.tmp", "a.temp", "a.swp", "a.swo", "a.part")) {
            assertTrue("expected $name to be temporary", ScanRules.isTemporary(name))
            assertFalse("expected $name to be skipped", ScanRules.shouldIncludeFile(name))
        }
    }

    @Test
    fun `normal names are not skipped`() {
        assertFalse(ScanRules.isSkipped("notes.org"))
        assertFalse(ScanRules.isSkipped("projects"))
        assertTrue(ScanRules.shouldEnterDirectory("projects"))
        assertTrue(ScanRules.shouldIncludeFile("notes.org"))
        assertFalse(ScanRules.shouldIncludeFile("readme.md"))
    }
}
