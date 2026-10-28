package com.example.andromacs.core.io

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for the file-list ordering (S-002 US-02, T-014).
 */
class OrgFileSortingTest {

    @Test
    fun `newest file comes first`() {
        val old = file("old.org", mtime = 1_000L)
        val newest = file("new.org", mtime = 9_000L)
        val middle = file("middle.org", mtime = 5_000L)

        val sorted = OrgFileSorting.sorted(listOf(old, newest, middle))

        assertEquals(listOf("new.org", "middle.org", "old.org"), sorted.map { it.relativePath })
    }

    @Test
    fun `files without mtime go last`() {
        val withoutMtime = file("unknown.org", mtime = null)
        val withMtime = file("known.org", mtime = 1L)

        val sorted = OrgFileSorting.sorted(listOf(withoutMtime, withMtime))

        assertEquals(listOf("known.org", "unknown.org"), sorted.map { it.relativePath })
    }

    @Test
    fun `equal mtimes are ordered by relative path`() {
        val b = file("b.org", mtime = 42L)
        val a = file("a.org", mtime = 42L)
        val nested = file("dir/c.org", mtime = 42L)

        val sorted = OrgFileSorting.sorted(listOf(b, nested, a))

        assertEquals(listOf("a.org", "b.org", "dir/c.org"), sorted.map { it.relativePath })
    }

    @Test
    fun `all missing mtimes are ordered by relative path`() {
        val list = listOf(
            file("z.org", mtime = null),
            file("a.org", mtime = null),
            file("m.org", mtime = null),
        )

        assertEquals(
            listOf("a.org", "m.org", "z.org"),
            OrgFileSorting.sorted(list).map { it.relativePath },
        )
    }

    @Test
    fun `empty list stays empty`() {
        assertTrue(OrgFileSorting.sorted(emptyList()).isEmpty())
    }

    @Test
    fun `sorting does not mutate the input list`() {
        val first = file("old.org", mtime = 1L)
        val second = file("new.org", mtime = 2L)
        val input = listOf(first, second)

        OrgFileSorting.sorted(input)

        assertEquals(listOf("old.org", "new.org"), input.map { it.relativePath })
    }

    private fun file(relativePath: String, mtime: Long?) = OrgFileSummary(
        relativePath = relativePath,
        displayName = relativePath.substringAfterLast('/'),
        sizeBytes = 1L,
        lastModifiedEpochMillis = mtime,
    )
}
