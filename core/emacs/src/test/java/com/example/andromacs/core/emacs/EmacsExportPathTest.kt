package com.example.andromacs.core.emacs

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Pure `.exports/` path guard of the export temp files (T-096, ADR-0023 §3):
 * the app generates a unique path directly inside `.exports/`; everything
 * else is refused (the bridge enforces the same rule on its side).
 */
class EmacsExportPathTest {

    @Test
    fun `a unique file directly inside exports is accepted`() {
        assertTrue(EmacsExportPath.isInsideExports(".exports/export-abc.html"))
        assertTrue(EmacsExportPath.isInsideExports(".exports/export-abc.txt"))
    }

    @Test
    fun `paths outside exports are refused`() {
        assertFalse(EmacsExportPath.isInsideExports("export-abc.html"))
        assertFalse(EmacsExportPath.isInsideExports("sub/export-abc.html"))
        assertFalse(EmacsExportPath.isInsideExports(".exports"))
        assertFalse(EmacsExportPath.isInsideExports(".exports/"))
        assertFalse(EmacsExportPath.isInsideExports(""))
        assertFalse(EmacsExportPath.isInsideExports(".conflict-backups/export.html"))
    }

    @Test
    fun `nested subdirectories of exports are refused`() {
        assertFalse(EmacsExportPath.isInsideExports(".exports/sub/export.html"))
        assertFalse(EmacsExportPath.isInsideExports(".exports//export.html"))
    }

    @Test
    fun `unsafe protocol paths are refused`() {
        assertFalse(EmacsExportPath.isInsideExports(".exports/../evil.html"))
        assertFalse(EmacsExportPath.isInsideExports("/tmp/evil.html"))
        assertFalse(EmacsExportPath.isInsideExports(".exports/./evil.html"))
        assertFalse(EmacsExportPath.isInsideExports(".exports/~evil.html"))
        assertFalse(EmacsExportPath.isInsideExports(".exports/evil\\name.html"))
    }

    @Test
    fun `newPath builds a unique exports path per format`() {
        assertEquals(
            ".exports/export-abc.html",
            EmacsExportPath.newPath(EmacsExportPath.FORMAT_HTML, "abc"),
        )
        assertEquals(
            ".exports/export-abc.txt",
            EmacsExportPath.newPath(EmacsExportPath.FORMAT_TXT, "abc"),
        )
        assertTrue(
            EmacsExportPath.isInsideExports(
                EmacsExportPath.newPath(EmacsExportPath.FORMAT_HTML, "abc"),
            ),
        )
    }

    @Test
    fun `newPath refuses unsupported formats and unsafe uniqueness`() {
        assertNull(EmacsExportPath.extension("latex"))
        assertNull(EmacsExportPath.extension("pdf"))
        assertFalse(EmacsExportPath.isSupportedFormat("latex"))
        assertTrue(EmacsExportPath.isSupportedFormat("html"))
        assertTrue(EmacsExportPath.isSupportedFormat("txt"))
        assertFailsWith<IllegalArgumentException> { EmacsExportPath.newPath("latex", "abc") }
        assertFailsWith<IllegalArgumentException> { EmacsExportPath.newPath("html", "a/b") }
        assertFailsWith<IllegalArgumentException> { EmacsExportPath.newPath("html", " ") }
    }

    @Test
    fun `displayName replaces the org extension`() {
        assertEquals("demo.html", EmacsExportPath.displayName("demo.org", "html"))
        assertEquals("demo.txt", EmacsExportPath.displayName("demo.org", "txt"))
        assertEquals("note.html", EmacsExportPath.displayName("sub/note.org", "html"))
        // The .org suffix is matched case-insensitively.
        assertEquals("note.html", EmacsExportPath.displayName("note.ORG", "html"))
        assertEquals("readme.html", EmacsExportPath.displayName("readme", "html"))
    }
}
