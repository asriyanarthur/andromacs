package com.example.andromacs.core.parser

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Pure OrgDocument → index-row mapping tests (T-033; T-232 per-file isDone). */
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

    /** T-232 (S-021 FR-5): isDone comes from the effective set of the file. */
    @Test
    fun `isDone follows the file directive - CANCEL done, CANCELLED active`() {
        val text = "#+TODO: TODO NEXT CANCELLED | DONE CANCEL\n" +
            "* TODO Активная\n" +
            "* CANCEL Отменённая по-файловому\n" +
            "* CANCELLED Вне done-набора файла\n" +
            "* DONE Завершённая\n"
        val rows = mapText(text, configured = TodoKeywordSet.DEFAULT)

        assertEquals(listOf("TODO", "CANCEL", "CANCELLED", "DONE"), rows.map { it.todoKeyword })
        assertEquals(listOf(false, true, false, true), rows.map { it.isDone })
    }

    /** The directive without `|` has no done words — every row stays active. */
    @Test
    fun `a directive without separator keeps every keyword active`() {
        val text = "#+TODO: TODO NEXT DONE\n* DONE Задача\n"
        val rows = mapText(text, configured = TodoKeywordSet.DEFAULT)

        assertEquals(listOf(false), rows.map { it.isDone })
    }

    /** Without a directive the configured fallback decides done. */
    @Test
    fun `without a directive the configured fallback decides isDone`() {
        val configured = TodoKeywordSet(active = listOf("TODO", "NEXT"), done = listOf("DONE", "SHIPPED"))
        val text = "* TODO Задача\n* SHIPPED Отгружено\n* CANCEL Отменено\n"
        val rows = mapText(text, configured = configured)

        // SHIPPED is done per the fallback; CANCEL is unknown to it → active.
        assertEquals(listOf(false, true, false), rows.map { it.isDone })
    }

    /** The mapper is pure over the model: unknown/null keywords are never done. */
    @Test
    fun `isDone uses the given set, unknown and null keywords stay active`() {
        val document = OrgDocument(
            path = "x.org",
            lines = 3,
            roots = listOf(
                Headline(level = 1, title = "A", todoKeyword = "CANCEL", startLine = 0, endLine = 1),
                Headline(level = 1, title = "B", todoKeyword = "CANCELLED", startLine = 1, endLine = 2),
                Headline(level = 1, title = "C", todoKeyword = null, startLine = 2, endLine = 3),
            ),
        )
        val set = TodoKeywordSet(active = listOf("TODO", "NEXT"), done = listOf("DONE", "CANCEL"))

        val rows = OrgIndexMapper.map(
            document = document,
            relativePath = "x.org",
            sha256Hex = "sha",
            sizeBytes = 1,
            mtimeMillis = null,
            syncedAtMillis = 0,
            keywords = set,
        ).headlines

        assertTrue(rows[0].isDone)
        assertFalse(rows[1].isDone)
        assertFalse(rows[2].isDone)
    }

    /** The default parameter keeps the built-in set (DONE/CANCELLED/CANCEL). */
    @Test
    fun `the default keyword set is the built-in one`() {
        val document = OrgDocument(
            path = "x.org",
            lines = 2,
            roots = listOf(
                Headline(level = 1, title = "A", todoKeyword = "CANCELLED", startLine = 0, endLine = 1),
                Headline(level = 1, title = "B", todoKeyword = "TODO", startLine = 1, endLine = 2),
            ),
        )

        val rows = OrgIndexMapper.map(
            document = document,
            relativePath = "x.org",
            sha256Hex = "sha",
            sizeBytes = 1,
            mtimeMillis = null,
            syncedAtMillis = 0,
        ).headlines

        assertTrue(rows[0].isDone)
        assertFalse(rows[1].isDone)
    }

    /** T-234/T-236 (S-009 §18 FR-ID1 ред., TC-8/TC-12): orgId — ключ ID ignoreCase. */
    @Test
    fun `orgId comes from the ID property of the headline`() {
        val rows = rows("properties.org").headlines

        assertEquals("a1b2c3d4-0000-1111-2222-333344445555", rows[0].orgId)
        // No :ID: in the drawer (only Effort/Location) → null.
        assertEquals(null, rows[1].orgId)
        // No drawer at all → null.
        assertEquals(null, rows[2].orgId)
        assertEquals("beta-id", rows[3].orgId)
    }

    /** T-234: the id-link target fixture carries its UUID into the index. */
    @Test
    fun `orgId is mapped for the id-link target fixture`() {
        val rows = rows("id-target.org").headlines

        val target = rows.single { it.title == "Цель id-ссылки" }
        assertEquals("7c9e6679-7425-40de-944b-e07fc1f90ae7", target.orgId)
        assertTrue(rows.filter { it.title != "Цель id-ссылки" }.all { it.orgId == null })
    }

    /** T-234/T-236 (TC-8/TC-12): missing/blank → null; ключ — без учёта регистра. */
    @Test
    fun `orgId is null for missing or blank values and the key is case-insensitive`() {
        fun rowWith(properties: Map<String, String>): HeadlineIndexRow =
            OrgIndexMapper.map(
                document = OrgDocument(
                    path = "x.org",
                    lines = 1,
                    roots = listOf(
                        Headline(
                            level = 1,
                            title = "A",
                            properties = properties,
                            startLine = 0,
                            endLine = 1,
                        ),
                    ),
                ),
                relativePath = "x.org",
                sha256Hex = "sha",
                sizeBytes = 1,
                mtimeMillis = null,
                syncedAtMillis = 0,
            ).headlines.single()

        assertEquals("uuid-1", rowWith(mapOf("ID" to "uuid-1")).orgId)
        assertEquals(null, rowWith(emptyMap()).orgId)
        assertEquals(null, rowWith(mapOf("ID" to "")).orgId)
        assertEquals(null, rowWith(mapOf("ID" to "   ")).orgId)
        // T-236 (FR-ID1 ред.): ключ как org-entry-get в Emacs — `:id:`/`:Id:`
        // равнозначны `:ID:` и индексируются.
        assertEquals("uuid-2", rowWith(mapOf("id" to "uuid-2")).orgId)
        assertEquals("uuid-3", rowWith(mapOf("Id" to "uuid-3")).orgId)
        assertEquals(null, rowWith(mapOf("id" to "  ")).orgId)
        // Other properties never leak into orgId.
        assertEquals(null, rowWith(mapOf("CUSTOM_ID" to "uuid-4")).orgId)
    }

    /** T-236 (FR-ID1 ред.): дубликаты ключа по регистру — первый; значение точно. */
    @Test
    fun `orgId takes the first case-variant key and keeps the value verbatim`() {
        fun rowWith(properties: Map<String, String>): HeadlineIndexRow =
            OrgIndexMapper.map(
                document = OrgDocument(
                    path = "x.org",
                    lines = 1,
                    roots = listOf(
                        Headline(
                            level = 1,
                            title = "A",
                            properties = properties,
                            startLine = 0,
                            endLine = 1,
                        ),
                    ),
                ),
                relativePath = "x.org",
                sha256Hex = "sha",
                sizeBytes = 1,
                mtimeMillis = null,
                syncedAtMillis = 0,
            ).headlines.single()

        // Дубликаты, отличающиеся только регистром ключа, — первый в порядке
        // источника (детерминированно).
        assertEquals("first", rowWith(linkedMapOf("id" to "first", "ID" to "second")).orgId)
        assertEquals("upper", rowWith(linkedMapOf("ID" to "upper", "id" to "lower")).orgId)
        // ЗНАЧЕНИЕ свойства не нормализуется: регистр важен (точное сравнение).
        assertEquals("AbC-123", rowWith(mapOf("ID" to "AbC-123")).orgId)
    }

    /** T-303 (S-031 FR-A5): no planning date → the body's active timestamp dates the row. */
    @Test
    fun `a body timestamp fills plannedDate and kind when there is no planning (TC-6)`() {
        val text = "* TODO корпоратив :calendar:\n" +
            "  :PROPERTIES:\n  :CREATED_AT: [2026-12-05 Sat 11:06]\n  :END:\n\n" +
            "<2026-12-14 Mon 19:00> время от балды\n"
        val rows = mapText(text, configured = TodoKeywordSet.DEFAULT)

        val row = rows.single()
        assertEquals("<2026-12-14 Mon 19:00>", row.plannedDate)
        assertEquals("body", row.plannedKind)
    }

    /** TC-6: a planning date always wins over the body timestamp. */
    @Test
    fun `planning wins over a body timestamp (TC-6)`() {
        val text = "* TODO Задача\nSCHEDULED: <2026-12-07 Mon>\n<2026-12-14 Mon 19:00>\n"
        val row = mapText(text, configured = TodoKeywordSet.DEFAULT).single()

        assertEquals("<2026-12-07 Mon>", row.plannedDate)
        assertEquals("scheduled", row.plannedKind)
    }

    /** TC-6: a malformed planning value keeps the row undated, body or not. */
    @Test
    fun `a malformed planning value is not replaced by the body in the index (TC-6)`() {
        val text = "* TODO Задача\nSCHEDULED: not-a-date\n<2026-12-14 Mon 19:00>\n"
        val row = mapText(text, configured = TodoKeywordSet.DEFAULT).single()

        assertEquals("not-a-date", row.plannedDate)
        assertNull(row.plannedKind)
    }

    /** TC-7: inactive timestamps and child timestamps do not date the parent. */
    @Test
    fun `inactive timestamps and sub-headline dates are not body dates (TC-7)`() {
        val text = "* TODO Без даты\n" +
            "  [2026-12-14 Mon] закрыто\n" +
            "  date 2026-12-14\n" +
            "** TODO Ребёнок\n<2026-12-14 Mon>\n"
        val rows = mapText(text, configured = TodoKeywordSet.DEFAULT)

        val parent = rows.single { it.title == "Без даты" }
        assertNull(parent.plannedDate)
        assertNull(parent.plannedKind)
        val child = rows.single { it.title == "Ребёнок" }
        assertEquals("<2026-12-14 Mon>", child.plannedDate)
        assertEquals("body", child.plannedKind)
    }

    /** TC-7: the pass statistics count the rows dated by their body. */
    @Test
    fun `body dated rows are counted in the mapping stats`() {
        val text = "* TODO С телом\n<2026-12-14 Mon>\n* TODO Без даты\n"
        val document = OrgDocumentReader.read(
            input = text.byteInputStream(),
            path = "stats.org",
        )
        val rows = OrgIndexMapper.map(
            document = document,
            relativePath = "stats.org",
            sha256Hex = "sha",
            sizeBytes = 1,
            mtimeMillis = null,
            syncedAtMillis = 0,
        )

        assertEquals(2, rows.stats.headlinesTotal)
        assertEquals(1, rows.stats.withPlannedDate)
        assertEquals(1, rows.stats.withBodyDate)
        assertEquals(0, rows.stats.withScheduled)
        assertEquals(1, rows.stats.nullDateCount)
    }

    /** Maps [text] the way the indexer does: recognition and isDone share the effective set. */
    private fun mapText(text: String, configured: TodoKeywordSet): List<HeadlineIndexRow> {
        val effective = OrgTodoKeywords.effectiveSet(text, configured)
        val document = OrgDocumentReader.read(
            input = text.byteInputStream(),
            path = "keywords.org",
            keywords = effective,
        )
        return OrgIndexMapper.map(
            document = document,
            relativePath = "keywords.org",
            sha256Hex = "sha",
            sizeBytes = 1,
            mtimeMillis = null,
            syncedAtMillis = 0,
            keywords = effective,
        ).headlines
    }

    private fun rows(name: String): OrgIndexRows {
        val path = FixturePaths.org(name)
        val document = OrgDocumentReader.read(path, documentPath = name)
        // Production wiring (SafOrgIndexer, T-232): the effective set of the
        // file drives the per-row done flag.
        val effective = OrgTodoKeywords.effectiveSet(
            String(Files.readAllBytes(path), Charsets.UTF_8),
            TodoKeywordSet.DEFAULT,
        )
        return OrgIndexMapper.map(
            document = document,
            relativePath = name,
            sha256Hex = "sha",
            sizeBytes = 123,
            mtimeMillis = 456,
            syncedAtMillis = 789,
            keywords = effective,
        )
    }
}
