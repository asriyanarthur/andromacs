package com.example.andromacs.core.io

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Unit tests for safe relative-path construction (S-002 FR-5,
 * docs/06-data-model.md).
 */
class ScanPathTest {

    @Test
    fun `child of the root has no leading separator`() {
        assertEquals("notes.org", ScanPath.childPath("", "notes.org"))
    }

    @Test
    fun `nested child is joined with a slash`() {
        assertEquals("projects/todo.org", ScanPath.childPath("projects", "todo.org"))
        assertEquals("a/b/c.org", ScanPath.childPath("a/b", "c.org"))
    }

    @Test
    fun `dot and dot-dot segments are rejected`() {
        assertNull(ScanPath.childPath("", "."))
        assertNull(ScanPath.childPath("", ".."))
        assertNull(ScanPath.childPath("../a", "b.org"))
        assertNull(ScanPath.childPath("a/../b", "c.org"))
        assertNull(ScanPath.normalize("../secret.org"))
        assertNull(ScanPath.normalize("a/../b.org"))
        assertNull(ScanPath.normalize("./a.org"))
    }

    @Test
    fun `empty and blank segments are rejected`() {
        assertNull(ScanPath.childPath("", ""))
        assertNull(ScanPath.childPath("", "   "))
        assertNull(ScanPath.childPath("a//b", "c.org"))
        assertNull(ScanPath.normalize("a//b.org"))
        assertNull(ScanPath.normalize("/absolute.org"))
    }

    @Test
    fun `separators and NUL in names are rejected`() {
        assertNull(ScanPath.childPath("", "a/b.org"))
        assertNull(ScanPath.childPath("", "a\\b.org"))
        assertNull(ScanPath.childPath("", "a\u0000b.org"))
        assertNull(ScanPath.normalize("a\\b.org"))
    }

    @Test
    fun `absolute and trailing-slash paths are rejected`() {
        assertNull(ScanPath.normalize("C:\\abs.org"))
        assertNull(ScanPath.normalize("/absolute.org"))
        assertNull(ScanPath.normalize("//server/share/a.org"))
        assertNull(ScanPath.normalize("a/b/"))
    }

    @Test
    fun `normalize returns the path unchanged when it is safe`() {
        assertEquals("projects/todo.org", ScanPath.normalize("projects/todo.org"))
        assertEquals("todo.org", ScanPath.normalize("todo.org"))
        assertEquals("", ScanPath.normalize(""))
    }

    @Test
    fun `names with spaces are allowed`() {
        assertEquals("my notes/plan.org", ScanPath.childPath("my notes", "plan.org"))
    }
}
