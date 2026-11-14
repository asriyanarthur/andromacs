package com.example.andromacs.core.parser

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** Pure OrgDocument → index-row mapping tests (T-033). */
class OrgIndexMapperTest {

    @Test
    fun `maps file metadata and keeps the path`() {
        val rows = rows("todo.org")

        assertEquals("todo.org", rows.file.relativePath)
        assertEquals("sha", rows.file.sha256Hex)
        assertEquals(123L, rows.file.sizeBytes)
        assertEquals(456L, rows.file.mtimeMillis)
        assertEquals(789L, rows.file.syncedAtMillis)
    }

    @Test
    fun `flattens nested headlines in source order`() {
        val rows = rows("todo.org")

        assertTrue(rows.headlines.size > 3)
        assertEquals(rows.headlines.indices.toList(), rows.headlines.map { it.headlineIndex })
        assertEquals("Fix the door handle", rows.headlines[0].title)
        assertEquals("Buy replacement screws", rows.headlines[1].title)
        assertEquals("Measure the screw size", rows.headlines[2].title)
        assertTrue(rows.headlines[0].level < rows.headlines[1].level)
        assertTrue(rows.headlines[1].level < rows.headlines[2].level)
    }

    @Test
    fun `maps todo priority tags and line positions`() {
        val first = rows("todo.org").headlines.first()

        assertEquals("TODO", first.todoKeyword)
        assertEquals("A", first.priority)
        assertEquals("todo.org", first.filePath)
        assertEquals("[\"home\",\"chore\"]", first.tagsJson)
        assertEquals(2, first.startLine)
        assertEquals(11, first.endLine)
    }

    @Test
    fun `deadline is preferred over scheduled for plannedDate`() {
        val planning = rows("planning.org").headlines

        assertEquals("<2026-04-30 Thu>", planning[0].plannedDate)
        assertEquals("<2026-03-20 Fri>", planning[2].plannedDate)
        assertEquals("<2026-03-02 Mon +1w>", planning[3].plannedDate)
        assertEquals("<2026-03-03 Tue 10:00>", planning[4].plannedDate)
    }

    @Test
    fun `maps plannedKind with deadline priority (TC-1)`() {
        val planning = rows("planning.org").headlines

        assertEquals("deadline", planning[0].plannedKind)
        assertEquals(null, planning[1].plannedKind)
        assertEquals("deadline", planning[2].plannedKind)
        assertEquals("scheduled", planning[3].plannedKind)
        assertEquals("scheduled", planning[4].plannedKind)
    }

    @Test
    fun `plannedKind is scheduled when only scheduled parses (TC-2)`() {
        val row = rows("planning.org").headlines[3]

        assertEquals("Water the plants", row.title)
        assertEquals("<2026-03-02 Mon +1w>", row.plannedDate)
        assertEquals("scheduled", row.plannedKind)
    }

    @Test
    fun `plannedKind is null when the headline has no planning date`() {
        val planning = rows("planning.org").headlines

        assertTrue(planning[1].plannedKind == null)
        assertTrue(planning.none { it.plannedKind != null && it.plannedDate == null })
    }

    @Test
    fun `unicode titles and tags survive mapping`() {
        val rows = rows("unicode.org")

        assertEquals("Привет, мир", rows.headlines[0].title)
        assertEquals("Задача с тегами", rows.headlines[2].title)
        assertEquals("[\"работа\",\"дом\"]", rows.headlines[2].tagsJson)
    }

    @Test
    fun `tag json is deterministic and escaped`() {
        assertEquals("[]", TagJsonCodec.encode(emptyList()))
        assertEquals(
            "[\"a\\\"b\",\"c\\\\d\",\"e\\nf\"]",
            TagJsonCodec.encode(listOf("a\"b", "c\\d", "e\nf")),
        )
        assertEquals("[\"\\u0001\"]", TagJsonCodec.encode(listOf("\u0001")))
    }

    @Test
    fun `empty document has no headline rows`() {
        assertTrue(rows("empty.org").headlines.isEmpty())
    }

    @Test
    fun `blank metadata is rejected`() {
        val document = OrgDocument(path = "simple.org", lines = 0, roots = emptyList())

        assertFailsWith<IllegalArgumentException> {
            OrgIndexMapper.map(
                document = document,
                relativePath = "",
                sha256Hex = "sha",
                sizeBytes = 0,
                mtimeMillis = null,
                syncedAtMillis = 0,
            )
        }
        assertFailsWith<IllegalArgumentException> {
            OrgIndexMapper.map(
                document = document,
                relativePath = "simple.org",
                sha256Hex = "",
                sizeBytes = 0,
                mtimeMillis = null,
                syncedAtMillis = 0,
            )
        }
    }

    private fun rows(name: String): OrgIndexRows {
        val document = OrgDocumentReader.read(FixturePaths.org(name), documentPath = name)
        return OrgIndexMapper.map(
            document = document,
            relativePath = name,
            sha256Hex = "sha",
            sizeBytes = 123,
            mtimeMillis = 456,
            syncedAtMillis = 789,
        )
    }
}
