package com.example.andromacs.core.io.mirror

import com.example.andromacs.core.io.ConflictBackups
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for the mirror orphan policy (T-019).
 */
class MirrorOrphansTest {

    @Test
    fun `tracked files are never orphans`() {
        val orphans = MirrorOrphans.find(
            mirrorFiles = listOf("a.org", "b.org"),
            trackedPaths = setOf("a.org", "b.org"),
        )

        assertTrue(orphans.isEmpty())
    }

    @Test
    fun `keep paths survive this round`() {
        val orphans = MirrorOrphans.find(
            mirrorFiles = listOf("fresh.org", "stale.org"),
            trackedPaths = emptySet(),
            keepPaths = setOf("fresh.org"),
        )

        assertEquals(listOf("stale.org"), orphans)
    }

    @Test
    fun `state file can be kept explicitly`() {
        val orphans = MirrorOrphans.find(
            mirrorFiles = listOf(FileStateStore.STATE_FILE_NAME, "orphan.org"),
            trackedPaths = emptySet(),
            keepPaths = setOf(FileStateStore.STATE_FILE_NAME),
        )

        assertEquals(listOf("orphan.org"), orphans)
    }

    @Test
    fun `conflict recovery backups are not orphans`() {
        val backup = "${ConflictBackups.DIRECTORY}/notes/todo.conflict-20260301T000000.000Z.org"
        val orphans = MirrorOrphans.find(
            mirrorFiles = listOf(backup, "stale.org"),
            trackedPaths = emptySet(),
        )

        assertEquals(listOf("stale.org"), orphans)
    }

    @Test
    fun `emacs export temps are not orphans`() {
        // T-096 (ADR-0023 §3): the engine writes export results into
        // `.exports/'; they are untracked by design and must survive a sync
        // until the app hands them to SAF and deletes them.
        val temp = "${EmacsExportTemps.DIRECTORY}/export-abc.html"
        val orphans = MirrorOrphans.find(
            mirrorFiles = listOf(temp, "stale.org"),
            trackedPaths = emptySet(),
        )

        assertEquals(listOf("stale.org"), orphans)
    }

    @Test
    fun `result is sorted and ignores empty input`() {
        assertEquals(
            listOf("a.org", "dir/b.org"),
            MirrorOrphans.find(
                mirrorFiles = listOf("dir/b.org", "a.org"),
                trackedPaths = emptySet(),
            ),
        )
        assertTrue(MirrorOrphans.find(emptyList(), emptySet()).isEmpty())
    }
}
