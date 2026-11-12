package com.example.andromacs.core.io

import org.junit.Assert.assertEquals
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

    private fun file(relativePath: String) = OrgFileSummary(
        relativePath = relativePath,
        displayName = relativePath.substringAfterLast('/'),
        sizeBytes = 1L,
        lastModifiedEpochMillis = null,
    )
}
