package com.example.andromacs.core.io

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure file-list filter for the file drawer (S-020 FR-A9, T-112). */
class FileListFilterTest {

    private val files = listOf(
        file("projects/todo.org"),
        file("projects/notes.org"),
        file("archive/old-todo.org"),
        file("TODO.org"),
    )

    @Test
    fun `empty query keeps the whole list in order`() {
        assertEquals(files, FileListFilter.filter(files, ""))
        assertEquals(files, FileListFilter.filter(files, "   "))
    }

    @Test
    fun `filters by file name case-insensitively`() {
        assertEquals(
            listOf("projects/notes.org"),
            FileListFilter.filter(files, "NOTES").map { it.relativePath },
        )
    }

    @Test
    fun `filters by relative path`() {
        assertEquals(
            listOf("archive/old-todo.org"),
            FileListFilter.filter(files, "archive/").map { it.relativePath },
        )
    }

    @Test
    fun `matches either name or path and preserves order`() {
        assertEquals(
            listOf("projects/todo.org", "archive/old-todo.org", "TODO.org"),
            FileListFilter.filter(files, "todo").map { it.relativePath },
        )
    }

    @Test
    fun `no match yields an empty list`() {
        assertTrue(FileListFilter.filter(files, "nothing-here").isEmpty())
        assertTrue(FileListFilter.filter(emptyList(), "todo").isEmpty())
    }

    // --- shared name-or-path predicate (S-041 FR-B2 ред. M54, T-242) ---------

    @Test
    fun `matches keeps everything on an empty or blank query`() {
        assertTrue(FileListFilter.matches("todo.org", "projects/todo.org", ""))
        assertTrue(FileListFilter.matches("todo.org", "projects/todo.org", "   "))
    }

    @Test
    fun `matches by name or path case-insensitively`() {
        assertTrue(FileListFilter.matches("todo.org", "projects/todo.org", "TODO"))
        assertTrue(FileListFilter.matches("todo.org", "projects/todo.org", "projects/"))
        assertTrue(FileListFilter.matches("notes.org", "projects/notes.org", "PROJECTS"))
        assertFalse(FileListFilter.matches("notes.org", "projects/notes.org", "todo"))
    }

    @Test
    fun `matches trims the query`() {
        assertTrue(FileListFilter.matches("todo.org", "projects/todo.org", "  todo  "))
        assertFalse(FileListFilter.matches("notes.org", "projects/notes.org", "  todo  "))
    }

    @Test
    fun `the special occur buffer matches occur`() {
        // *Occur* has no folder path — name and path are the same slot string.
        assertTrue(FileListFilter.matches("*Occur*", "*Occur*", "occur"))
        assertTrue(FileListFilter.matches("*Occur*", "*Occur*", "OCCUR"))
        assertFalse(FileListFilter.matches("*Occur*", "*Occur*", "todo"))
    }

    private fun file(relativePath: String) = OrgFileSummary(
        relativePath = relativePath,
        displayName = relativePath.substringAfterLast('/'),
        sizeBytes = 1L,
        lastModifiedEpochMillis = null,
    )
}
