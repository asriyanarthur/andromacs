package com.example.andromacs.core.io

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for the conflict-copy name generator (S-003, T-019 AC-2).
 */
class ConflictCopyNameTest {

    @Test
    fun `produces a stable sortable UTC name`() {
        assertEquals(
            "todo.conflict-20231114T221320.000Z.org",
            conflictCopyName("todo.org", 1_700_000_000_000L),
        )
    }

    @Test
    fun `milliseconds are part of the timestamp`() {
        assertEquals(
            "todo.conflict-20231114T221320.123Z.org",
            conflictCopyName("todo.org", 1_700_000_000_123L),
        )
    }

    @Test
    fun `org extension is case-insensitive and replaced`() {
        assertEquals(
            "TODO.conflict-20231114T221320.000Z.org",
            conflictCopyName("TODO.ORG", 1_700_000_000_000L),
        )
    }

    @Test
    fun `dots inside the name are preserved`() {
        assertEquals(
            "a.b.conflict-20231114T221320.000Z.org",
            conflictCopyName("a.b.org", 1_700_000_000_000L),
        )
    }

    @Test
    fun `non-org extension is kept in the base`() {
        assertEquals(
            "notes.backup.conflict-20231114T221320.000Z.org",
            conflictCopyName("notes.backup", 1_700_000_000_000L),
        )
    }

    @Test
    fun `only the last path segment is used`() {
        assertEquals(
            "todo.conflict-20231114T221320.000Z.org",
            conflictCopyName("projects/todo.org", 1_700_000_000_000L),
        )
        assertEquals(
            "todo.conflict-20231114T221320.000Z.org",
            conflictCopyName("projects\\todo.org", 1_700_000_000_000L),
        )
    }

    @Test
    fun `unicode names are preserved`() {
        val name = conflictCopyName("заметки 😀.org", 1_700_000_000_000L)

        assertTrue(name.startsWith("заметки 😀.conflict-"))
        assertTrue(name.endsWith(".org"))
    }

    @Test
    fun `names sort chronologically`() {
        val first = conflictCopyName("todo.org", 1_700_000_000_000L)
        val second = conflictCopyName("todo.org", 1_700_000_001_000L)

        assertTrue("$first should sort before $second", first < second)
    }

    @Test
    fun `same input is deterministic`() {
        assertEquals(
            conflictCopyName("todo.org", 42L),
            conflictCopyName("todo.org", 42L),
        )
    }

    @Test
    fun `long unicode base stays below the filename byte limit`() {
        val name = conflictCopyName("я".repeat(500) + ".org", 1_700_000_000_000L)

        assertTrue(name.toByteArray(Charsets.UTF_8).size <= 255)
        assertTrue(name.startsWith("я"))
        assertFalse(name.contains('\u0000'))
    }

    @Test
    fun `org-only name falls back to a non-empty base`() {
        assertEquals(
            "file.conflict-20231114T221320.000Z.org",
            conflictCopyName(".org", 1_700_000_000_000L),
        )
    }

    @Test
    fun `collision suffix keeps sortable name and org extension`() {
        assertEquals(
            "todo.conflict-20260301T000000.000Z-2.org",
            conflictCopyName("todo.org", 1_772_323_200_000, attempt = 2),
        )
    }

    @Test
    fun `blank names are rejected`() {
        assertThrows(IllegalArgumentException::class.java) {
            conflictCopyName("", 1_700_000_000_000L)
        }
        assertThrows(IllegalArgumentException::class.java) {
            conflictCopyName("   ", 1_700_000_000_000L)
        }
    }
}
