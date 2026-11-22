package com.example.andromacs.core.database

import com.example.andromacs.core.parser.HeadlineIndexRow
import com.example.andromacs.core.parser.OrgFileIndexRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Pure JVM round-trip tests for the row ↔ Room entity mapping (T-033, T-172).
 *
 * `plannedKind` (S-031 FR-A1/FR-A4) is a derived cache value: it must survive
 * `toEntity()` and come back unchanged from `toRow()`, and stay `null` for rows
 * written before the column existed.
 */
class IndexEntityMapperTest {

    @Test
    fun `headline round-trip keeps plannedKind deadline`() {
        val row = row(plannedDate = "<2026-11-12 Thu>", plannedKind = "deadline")

        val entity = row.toEntity()
        assertEquals("deadline", entity.plannedKind)
        assertEquals("<2026-11-12 Thu>", entity.plannedDate)

        val back = entity.toRow()
        assertEquals(row, back)
        assertEquals("deadline", back.plannedKind)
    }

    @Test
    fun `headline round-trip keeps plannedKind scheduled`() {
        val entity = row(plannedDate = "<2026-11-20 Fri>", plannedKind = "scheduled").toEntity()

        assertEquals("scheduled", entity.plannedKind)
        assertEquals("scheduled", entity.toRow().plannedKind)
    }

    @Test
    fun `headline round-trip keeps a null plannedKind`() {
        val entity = row(plannedDate = null, plannedKind = null).toEntity()

        assertNull(entity.plannedKind)
        assertNull(entity.plannedDate)
        assertNull(entity.toRow().plannedKind)
    }

    @Test
    fun `headline round-trip keeps every other field`() {
        val row = row(plannedDate = "2026-11-12", plannedKind = "deadline")

        assertEquals(row, row.toEntity().toRow())
    }

    /** T-232 (S-021 FR-5): the per-file done flag survives both directions. */
    @Test
    fun `headline round-trip keeps isDone`() {
        val done = row(plannedDate = null, plannedKind = null, isDone = true)
        assertEquals(true, done.toEntity().isDone)
        assertEquals(done, done.toEntity().toRow())

        val active = row(plannedDate = null, plannedKind = null, isDone = false)
        assertEquals(false, active.toEntity().isDone)
        assertEquals(active, active.toEntity().toRow())
    }

    /** T-234 (S-009 §18 FR-ID1): the id property survives both directions. */
    @Test
    fun `headline round-trip keeps orgId`() {
        val withId = row(plannedDate = null, plannedKind = null, orgId = "uuid-1")
        assertEquals("uuid-1", withId.toEntity().orgId)
        assertEquals(withId, withId.toEntity().toRow())

        val withoutId = row(plannedDate = null, plannedKind = null)
        assertNull(withoutId.toEntity().orgId)
        assertEquals(withoutId, withoutId.toEntity().toRow())
    }

    @Test
    fun `file round-trip keeps every field`() {
        val row = OrgFileIndexRow(
            relativePath = "work/a.org",
            sha256Hex = "sha-a",
            sizeBytes = 42,
            mtimeMillis = 7,
            syncedAtMillis = 99,
        )

        assertEquals(row, row.toEntity().toRow())
    }

    private fun row(
        plannedDate: String?,
        plannedKind: String?,
        isDone: Boolean = false,
        orgId: String? = null,
    ): HeadlineIndexRow =
        HeadlineIndexRow(
            filePath = "work/a.org",
            headlineIndex = 3,
            level = 2,
            todoKeyword = "TODO",
            priority = "A",
            title = "Задача",
            tagsJson = """["работа"]""",
            startLine = 10,
            endLine = 14,
            plannedDate = plannedDate,
            plannedKind = plannedKind,
            isDone = isDone,
            orgId = orgId,
        )
}
