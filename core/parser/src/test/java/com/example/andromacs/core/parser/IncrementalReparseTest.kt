package com.example.andromacs.core.parser

import java.nio.file.Files
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Инкрементальный переразбор Rust-ядра (S-015 FR-4, T-098).
 *
 * Инвариант строгий: `RustOrgParserEngine.reparse(...)` обязан быть **равен**
 * полному разбору нового источника при любых правках и диапазонах, включая
 * правки, создающие незакрытые блоки или меняющие уровни заголовков. Blob
 * старого документа берётся из `NativeOrgParser.parseToBlob` — ровно так его
 * получил бы вызывающий код, кэширующий разбор.
 */
class IncrementalReparseTest {

    private data class Edit(
        val start: Int,
        val deleteCount: Int,
        val inserted: List<String>,
    ) {
        val newRange: IntRange
            get() = if (inserted.isEmpty()) start..start - 1 else start..start + inserted.size - 1

        fun apply(old: List<String>): List<String> = buildList {
            addAll(old.subList(0, start))
            addAll(inserted)
            addAll(old.subList(start + deleteCount, old.size))
        }
    }

    @Test
    fun `replaces a body line inside a child section`() {
        val old = lines(
            "* A",
            "body",
            "** B",
            "body B",
            "* C",
            "body C",
        )

        assertReparseEquals(old, Edit(start = 3, deleteCount = 1, inserted = listOf("body B changed")))
    }

    @Test
    fun `inserts a new child heading`() {
        val old = lines(
            "* A",
            "body",
            "** B",
            "body B",
            "* C",
            "body C",
        )

        assertReparseEquals(
            old,
            Edit(start = 4, deleteCount = 0, inserted = listOf("*** New", "new body")),
        )
    }

    @Test
    fun `deletes a whole top-level section`() {
        val old = lines(
            "* A",
            "body A",
            "* B",
            "body B",
            "* C",
            "body C",
        )

        assertReparseEquals(old, Edit(start = 2, deleteCount = 2, inserted = emptyList()))
    }

    @Test
    fun `deleting a heading re-parents the following subsection`() {
        val old = lines(
            "* A",
            "* B",
            "** C",
        )

        assertReparseEquals(old, Edit(start = 1, deleteCount = 1, inserted = emptyList()))
    }

    @Test
    fun `changing a heading level is reflected in the tree`() {
        val old = lines(
            "* A",
            "** B",
            "*** C",
            "* D",
        )

        assertReparseEquals(old, Edit(start = 1, deleteCount = 1, inserted = listOf("*** B")))
    }

    @Test
    fun `changes the first and the last line`() {
        val old = lines(
            "* First",
            "body",
            "* Last",
            "tail",
        )

        assertReparseEquals(old, Edit(start = 0, deleteCount = 1, inserted = listOf("* Renamed")))
        assertReparseEquals(old, Edit(start = 3, deleteCount = 1, inserted = listOf("new tail")))
    }

    @Test
    fun `inserts at the beginning, at the end and over the whole file`() {
        val old = lines(
            "#+TITLE: Demo",
            "* A",
            "body",
        )

        assertReparseEquals(
            old,
            Edit(start = 0, deleteCount = 0, inserted = listOf("preamble", "* Zero")),
        )
        assertReparseEquals(
            old,
            Edit(start = old.size, deleteCount = 0, inserted = listOf("* Appended", "tail")),
        )
        assertReparseEquals(
            old,
            Edit(
                start = 0,
                deleteCount = old.size,
                inserted = listOf("#+TITLE: Replaced", "* New", "body"),
            ),
        )
    }

    @Test
    fun `planning and properties changes stay attached to the right headline`() {
        val old = lines(
            "* A",
            "SCHEDULED: <one>",
            ":PROPERTIES:",
            ":ID: old",
            ":END:",
            "** B",
            "DEADLINE: <two>",
        )

        assertReparseEquals(
            old,
            Edit(
                start = 1,
                deleteCount = 1,
                inserted = listOf("SCHEDULED: <changed>", "DEADLINE: <three>"),
            ),
        )
        assertReparseEquals(old, Edit(start = 3, deleteCount = 1, inserted = listOf(":ID: new")))
    }

    @Test
    fun `unclosed drawer or source block falls back safely`() {
        val old = lines(
            "* A",
            "body",
            "* B",
            "body",
        )

        assertReparseEquals(
            old,
            Edit(start = 1, deleteCount = 0, inserted = listOf("#+BEGIN_SRC kotlin")),
        )
        assertReparseEquals(
            old,
            Edit(start = 1, deleteCount = 0, inserted = listOf(":LOGBOOK:")),
        )
    }

    @Test
    fun `closed blocks and opaque content are reparsed correctly`() {
        val old = lines(
            "* A",
            "#+BEGIN_SRC kotlin",
            "println(\"* not a heading\")",
            "#+END_SRC",
            "* B",
            "tail",
        )

        assertReparseEquals(old, Edit(start = 2, deleteCount = 1, inserted = listOf("println(\"changed\")")))
        assertReparseEquals(
            old,
            Edit(
                start = 1,
                deleteCount = 3,
                inserted = listOf("#+BEGIN_SRC", "x", "#+END_SRC"),
            ),
        )
    }

    @Test
    fun `deletes everything and rebuilds from an empty document`() {
        val old = lines("* A", "body")

        // Пустой документ перепарсивается в пустой — без падений и хвостов.
        val (full, incremental) = reparsePair(emptyList(), Edit(0, 0, emptyList()))
        assertEquals(full, incremental)
        assertEquals(0, incremental.lines)

        assertReparseEquals(old, Edit(start = 0, deleteCount = old.size, inserted = emptyList()))
        assertReparseEquals(emptyList(), Edit(start = 0, deleteCount = 0, inserted = listOf("* A", "body")))
    }

    @Test
    fun `no-op edits still match the full parse`() {
        val old = lines("* A", "body")

        assertReparseEquals(old, Edit(start = 0, deleteCount = 0, inserted = emptyList()))
        assertReparseEquals(old, Edit(start = 1, deleteCount = 0, inserted = emptyList()))
        assertReparseEquals(old, Edit(start = 2, deleteCount = 0, inserted = emptyList()))
    }

    @Test
    fun `boundary edits around headings and blocks match the full parse`() {
        val old = lines(
            "* A",
            "",
            ":PROPERTIES:",
            ":ID: x",
            ":END:",
            "* B",
            "",
            "* C",
        )

        assertReparseEquals(old, Edit(start = 4, deleteCount = 0, inserted = listOf("")))
        assertReparseEquals(old, Edit(start = 5, deleteCount = 0, inserted = listOf("interlude")))
        assertReparseEquals(old, Edit(start = 5, deleteCount = 1, inserted = emptyList()))
        assertReparseEquals(old, Edit(start = 7, deleteCount = 0, inserted = listOf("* D")))
    }

    @Test
    fun `random edits match the full parse on every fixture`() {
        val random = Random(seed = 20261029)
        val fixtures = listOf(
            "empty.org",
            "no-final-newline.org",
            "crlf.org",
            "simple.org",
            "todo.org",
            "unicode.org",
            "links-and-blocks.org",
            "nested.org",
            "planning.org",
            "properties.org",
            "large.org",
        )

        for (name in fixtures) {
            // Files.readAllLines already strips the terminators; the Rust core
            // splits the joined text back into exactly these lines.
            var current = Files.readAllLines(FixturePaths.org(name))
            val rounds = if (name == "large.org") 12 else 60
            repeat(rounds) { round ->
                val edit = randomEdit(random, current)
                assertReparseEquals(current, edit, label = "$name round $round")
                current = edit.apply(current)
            }
        }
    }

    private fun assertReparseEquals(
        oldLines: List<String>,
        edit: Edit,
        label: String = "",
    ) {
        val (full, incremental) = reparsePair(oldLines, edit)
        assertEquals(full, incremental, "$label edit=$edit old=$oldLines")
    }

    /**
     * Полный разбор нового источника и инкрементальный переразбор из blob
     * старого документа.
     */
    private fun reparsePair(
        oldLines: List<String>,
        edit: Edit,
    ): Pair<OrgDocument, OrgDocument> {
        val newLines = edit.apply(oldLines)
        val config = OrgParseConfig.DEFAULT

        val oldBlob = NativeOrgParser.parseToBlob(
            content = encode(oldLines),
            path = "",
            todoKeywords = config.todoKeywords,
        )
        val full = TestDocuments.parse(newLines)
        val incremental = RustOrgParserEngine.reparse(
            oldBlob = oldBlob,
            first = edit.newRange.first,
            last = edit.newRange.last,
            newLines = edit.inserted,
            sourceLines = newLines,
            path = "",
            config = config,
        )
        return full to incremental
    }

    private fun encode(lines: List<String>): ByteArray =
        TextLines.join(lines).toByteArray(Charsets.UTF_8)

    private fun randomEdit(random: Random, base: List<String>): Edit {
        val start = random.nextInt(0, base.size + 1)
        val maxDelete = minOf(3, base.size - start)
        val deleteCount = random.nextInt(0, maxDelete + 1)
        val insertCount = random.nextInt(0, 4)
        val inserted = List(insertCount) { randomLine(random) }
        return Edit(start, deleteCount, inserted)
    }

    private fun randomLine(random: Random): String {
        val number = random.nextInt(1, 20)
        return when (random.nextInt(0, 14)) {
            0 -> "* H$number"
            1 -> "** H$number"
            2 -> "*** H$number"
            3 -> "* TODO T$number"
            4 -> "SCHEDULED: <2026-03-0${random.nextInt(1, 9)} Mon>"
            5 -> "DEADLINE: <2026-04-0${random.nextInt(1, 9)} Thu>"
            6 -> ":PROPERTIES:"
            7 -> ":ID: id-$number"
            8 -> ":END:"
            9 -> "#+BEGIN_SRC kotlin"
            10 -> "#+END_SRC"
            11 -> ":LOGBOOK:"
            12 -> ""
            else -> "body $number"
        }
    }

    private fun lines(vararg values: String): List<String> = values.toList()
}
