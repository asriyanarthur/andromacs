package com.example.andromacs.perf

import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.logging.EventLog
import com.example.andromacs.core.parser.FoldingState
import com.example.andromacs.core.parser.Headline
import com.example.andromacs.core.parser.NativeOrgParser
import com.example.andromacs.core.parser.OrgDocument
import com.example.andromacs.core.parser.OrgDocumentReader
import com.example.andromacs.core.parser.OrgParseConfig
import com.example.andromacs.core.parser.OutlineFilter
import com.example.andromacs.core.parser.OutlineNarrowing
import com.example.andromacs.core.parser.OutlineTree
import com.example.andromacs.core.parser.RustOrgParserEngine
import java.io.ByteArrayInputStream
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Performance probe on a **real** Org file (`test-fixtures/perf/home.org`).
 *
 * The file is a personal task file (~400 KiB, ~10 800 lines, ~1 000 headlines,
 * levels 1–7) — the worst realistic case for the outline screen. It is not
 * committed (personal data), so the test skips itself when the fixture is
 * missing.
 *
 * Every measurement goes through the same [EventLog] the app uses (S-013), so
 * the numbers are directly comparable with the on-device journal (`perf.*`
 * records in the diagnostics screen).
 *
 * Measured operations mirror the app's hot paths:
 * - read the file and hash it (mirror sync, change detection);
 * - full parse (opening a file);
 * - outline flattening (list rendering) and narrowing (S-012 filters);
 * - incremental reparse (a small edit in the editor);
 * - editor buffer load/serialisation.
 */
class HomeOrgPerfTest {

    private val log = EventLog()

    /** Result of a measured block: the value and how long it took. */
    private data class Measured<T>(val value: T, val millis: Long)

    @Test
    fun `home org performance probe`() {
        val fixture = fixtureFile()
        assumeTrue("perf fixture home.org is not available", fixture != null)
        // Разбор идёт через Rust-ядро (ADR-0017): без нативной библиотеки замер
        // бессмысленен.
        assumeTrue(
            "the Rust core is not built — run ./scripts/build-rust.sh --host-only",
            NativeOrgParser.isAvailable,
        )
        val path = fixture!!
        val bytes = Files.readAllBytes(path)
        val sizeKb = bytes.size / 1024

        // 1. Чтение и хэширование — путь синка зеркала и детекции изменений.
        val read = measure("perf.file.read") { Files.readAllBytes(path) }
        val hash = measure("perf.file.hash") { FileFingerprint.of(path) }

        // 2. Полный разбор — открытие файла (outline).
        val document = measure("perf.parse.full") {
            OrgDocumentReader.read(ByteArrayInputStream(bytes), "home.org")
        }
        val fromDisk = measure("perf.parse.from_disk") {
            OrgDocumentReader.read(path, "home.org")
        }

        // 3. Дерево outline: видимые строки и сужение (S-012).
        val flat = measure("perf.outline.flatten") {
            OutlineTree.flatten(document.value.roots, emptySet())
        }
        val collapsed = measure("perf.outline.collapse_all") {
            FoldingState().collapseAll(document.value).collapsed
        }
        val narrowed = measure("perf.outline.narrow") {
            OutlineNarrowing(filter = OutlineFilter(todoKeywords = setOf("TODO")))
                .narrow(document.value.roots)
        }
        // 4. Инкрементальный переразбор — правка одной строки в редакторе.
        //    Blob старого документа берётся из нативного ядра, как в приложении.
        val reparse = measure("perf.reparse.incremental") {
            val config = OrgParseConfig.DEFAULT
            val oldBlob = NativeOrgParser.parseToBlob(
                content = bytes,
                path = "home.org",
                todoKeywords = config.todoKeywords,
            )
            val edited = Files.readAllLines(path).toMutableList()
            val target = edited.indexOfFirst { it.startsWith("* ") }
            edited[target] = edited[target] + " правка"
            RustOrgParserEngine.reparse(
                oldBlob = oldBlob,
                first = target,
                last = target,
                newLines = listOf(edited[target]),
                sourceLines = edited,
                path = "home.org",
                config = config,
            )
        }

        // 5. Редактор: буфер и обратная сериализация.
        val buffer = measure("perf.editor.buffer") { EditorBuffer.fromBytes(bytes) }
        val serialized = measure("perf.editor.serialize") { buffer.value.toBytes() }

        // --- Отчёт ------------------------------------------------------------
        val headlines = countHeadlines(document.value)
        println(
            """
            |=== home.org performance probe ===
            |файл: ${path.fileName} — $sizeKb KiB, ${document.value.lines} строк, $headlines заголовков
            |${"-".repeat(78)}
            |${format("perf.file.read", read, "прочитать файл ($sizeKb KiB)")}
            |${format("perf.file.hash", hash, "SHA-256 + размер + mtime")}
            |${format("perf.parse.full", document, "полный разбор (из памяти)")}
            |${format("perf.parse.from_disk", fromDisk, "полный разбор (с диска)")}
            |${format("perf.outline.flatten", flat, "дерево outline: ${flat.value.size} строк")}
            |${format("perf.outline.collapse_all", collapsed, "свернуть всё: ${collapsed.value.size} узлов")}
            |${format("perf.outline.narrow", narrowed, "сужение по TODO: ${countHeadlines(narrowed.value)} узлов")}
            |${format("perf.reparse.incremental", reparse, "инкрементальный переразбор")}
            |${format("perf.editor.buffer", buffer, "буфер редактора: ${buffer.value.lineCount} строк")}
            |${format("perf.editor.serialize", serialized, "сериализация буфера (${serialized.value.size} байт)")}
            |${"-".repeat(78)}
            |корневой заголовок: ${document.value.roots.firstOrNull()?.title}
            |""".trimMargin(),
        )

        // Широкие (не флакирующие) бюджеты: это детектор регрессий, а не бенчмарк.
        assertTrue("parse budget exceeded: ${document.millis} ms", document.millis < PARSE_BUDGET_MS)
        assertTrue("outline budget exceeded: ${flat.millis} ms", flat.millis < OUTLINE_BUDGET_MS)
    }

    /** Measures [block] and records the duration in the diagnostics journal. */
    private fun <T> measure(name: String, block: () -> T): Measured<T> {
        val startedAt = System.nanoTime()
        val value = block()
        val elapsed = (System.nanoTime() - startedAt) / 1_000_000
        log.event(name, attributes = mapOf("ms" to elapsed.toString()))
        return Measured(value, elapsed)
    }

    private fun format(name: String, measured: Measured<*>, comment: String): String =
        "%-28s %6d ms   %s".format(name, measured.millis, comment)

    private fun countHeadlines(document: OrgDocument): Int = countHeadlines(document.roots)

    private fun countHeadlines(headlines: List<Headline>): Int {
        fun count(items: List<Headline>): Int = items.sumOf { 1 + count(it.children) }
        return count(headlines)
    }

    private fun fixtureFile(): Path? {
        val configured = System.getProperty(PERF_FIXTURES_PROPERTY)
        val candidates = buildList {
            if (configured != null) add(Paths.get(configured))
            add(Paths.get("test-fixtures/perf/home.org"))
            add(Paths.get("../test-fixtures/perf/home.org"))
        }
        return candidates
            .map { it.toAbsolutePath().normalize() }
            .firstOrNull { Files.isRegularFile(it) }
    }

    private companion object {
        const val PERF_FIXTURES_PROPERTY = "andromacs.perf.fixtures.dir"

        /** Разбор файла ~400 KiB должен укладываться в сотни миллисекунд. */
        const val PARSE_BUDGET_MS = 2_000L
        const val OUTLINE_BUDGET_MS = 500L
    }
}
