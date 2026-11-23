package com.example.andromacs.feature.buffer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM tests of the drawer buffer-section filter (S-041 FR-B2 ред. M54 dogfood,
 * T-242): buffers use the same name-or-path predicate as the folder files
 * ([com.example.andromacs.core.io.FileListFilter.matches]) — case-insensitive,
 * `*Occur*` matches «occur», MRU order preserved, no match yields nothing.
 */
class BufferListFilterTest {

    private val buffers = listOf(
        BufferEntry(BufferListModel.OCCUR_PATH, BufferView.OUTLINE),
        BufferEntry("projects/todo.org", BufferView.EDITOR),
        BufferEntry("inbox.org", BufferView.OUTLINE),
        BufferEntry("archive/old.org", BufferView.OUTLINE),
    )

    @Test
    fun `empty or blank query keeps the whole MRU list in order`() {
        assertEquals(buffers, BufferListFilter.filter(buffers, ""))
        assertEquals(buffers, BufferListFilter.filter(buffers, "   "))
    }

    @Test
    fun `filters by file name case-insensitively`() {
        assertEquals(
            listOf("inbox.org"),
            BufferListFilter.filter(buffers, "INBOX").map { it.path },
        )
    }

    @Test
    fun `filters by relative path`() {
        assertEquals(
            listOf("projects/todo.org"),
            BufferListFilter.filter(buffers, "projects/").map { it.path },
        )
        assertEquals(
            listOf("archive/old.org"),
            BufferListFilter.filter(buffers, "archive").map { it.path },
        )
    }

    @Test
    fun `matches either name or path and preserves MRU order`() {
        // «org» is in every file name/path but not in *Occur* — MRU order kept.
        assertEquals(
            listOf("projects/todo.org", "inbox.org", "archive/old.org"),
            BufferListFilter.filter(buffers, "org").map { it.path },
        )
        // «todo» lives in the name of projects/todo.org only.
        assertEquals(
            listOf("projects/todo.org"),
            BufferListFilter.filter(buffers, "todo").map { it.path },
        )
    }

    @Test
    fun `the special occur buffer matches occur`() {
        assertEquals(
            listOf(BufferListModel.OCCUR_PATH),
            BufferListFilter.filter(buffers, "occur").map { it.path },
        )
        assertEquals(
            listOf(BufferListModel.OCCUR_PATH),
            BufferListFilter.filter(buffers, "OCCUR").map { it.path },
        )
    }

    @Test
    fun `no match yields an empty list (the caller hides the section)`() {
        assertTrue(BufferListFilter.filter(buffers, "nothing-here").isEmpty())
        assertTrue(BufferListFilter.filter(emptyList(), "occur").isEmpty())
    }

    @Test
    fun `query is trimmed`() {
        assertEquals(
            listOf("inbox.org"),
            BufferListFilter.filter(buffers, "  inbox  ").map { it.path },
        )
    }
}