package com.example.andromacs.core.parser

import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Assume.assumeTrue

/**
 * Тесты Rust-ядра как **единственного** источника модели (ADR-0017, S-015).
 *
 * Заменяет прежний `RustParserParityTest` («Rust == Kotlin»): Kotlin-парсер
 * удалён (T-098), поэтому паритет проверяется с единственным оставшимся
 * оракулом — golden-снапшотами `.snap`. Файлы снапшотов не меняются: их
 * побайтово воспроизводит и cargo-тест в крейте.
 *
 * Тест пропускает себя, если host-библиотека не собрана (нет Rust-тулчейна):
 * это не должно ломать сборку, но `scripts/check.sh` собирает её заранее.
 */
class RustParserEngineTest {

    private val fixtures: List<Path> by lazy {
        val base = System.getProperty("andromacs.fixtures.dir")
            ?: error("System property 'andromacs.fixtures.dir' is not set")
        val directory = Path.of(base)
        if (!Files.isDirectory(directory)) return@lazy emptyList()
        Files.list(directory).use { stream ->
            stream.filter { it.fileName.toString().endsWith(".org") }
                .sorted()
                .toList()
        }
    }

    private fun requireNativeLibrary() {
        assumeTrue(
            "the Rust core is not built — run ./scripts/build-rust.sh --host-only; " +
                "reason: ${NativeOrgParser.loadFailure ?: "the library file was not found"}",
            NativeOrgParser.isAvailable,
        )
    }

    @Test
    fun `the rust core reproduces every golden snapshot`() {
        requireNativeLibrary()

        val snapshotDir = Path.of(
            System.getProperty("andromacs.snapshots.dir")
                ?: error("System property 'andromacs.snapshots.dir' is not set"),
        )
        val snapshotNames = Files.list(snapshotDir).use { stream ->
            stream.map { it.fileName.toString().removeSuffix(".snap") }
                .sorted()
                .toList()
        }
        assertTrue(snapshotNames.isNotEmpty(), "no golden snapshots were found")

        for (name in snapshotNames) {
            val fixture = fixtureNamed("$name.org")
                ?: error("fixture for snapshot '$name' not found")
            val document = TestDocuments.parse(
                lines = Files.readAllLines(fixture),
                path = fixture.fileName.toString(),
            )
            SnapshotFiles.assertMatches(name, SnapshotCodec.encode(document))
        }
    }

    @Test
    fun `the rust core parses text and a file identically on every fixture`() {
        requireNativeLibrary()
        assertTrue(fixtures.isNotEmpty(), "no org fixtures were found")

        for (fixture in fixtures) {
            val text = Files.readString(fixture)
            val fromText = RustOrgParserEngine.parseText(
                text,
                fixture.toString(),
                OrgParseConfig.DEFAULT,
            )
            val fromFile = RustOrgParserEngine.parseFile(
                fixture,
                fixture.toString(),
                OrgParseConfig.DEFAULT,
            )
            assertEquals(fromText, fromFile, "the entry points differ for ${fixture.fileName}")
        }
    }

    @Test
    fun `the native core reports its version`() {
        requireNativeLibrary()
        val version = NativeOrgParser.version()
        assertTrue(!version.isNullOrBlank(), "the native core must report a version")
    }

    @Test
    fun `the parse cache returns the same document and invalidates on edits`() {
        requireNativeLibrary()
        val temporary = kotlin.io.path.createTempDirectory("andromacs-cache")
        val cache = RustParseCache(temporary.toFile())
        val fixture = FixturePaths.org("planning.org")
        val content = Files.readAllBytes(fixture)

        // A miss parses and stores; the result equals a fresh parse.
        val first = RustOrgParserEngine.parseCached(cache, content, "planning.org", OrgParseConfig.DEFAULT)
        val fresh = RustOrgParserEngine.parseText(
            String(content, Charsets.UTF_8),
            "planning.org",
            OrgParseConfig.DEFAULT,
        )
        assertEquals(fresh, first)
        assertTrue(cache.fileFor("planning.org").exists(), "the cache file must be written")

        // A hit returns the same document.
        val second = RustOrgParserEngine.parseCached(cache, content, "planning.org", OrgParseConfig.DEFAULT)
        assertEquals(first, second)

        // An edited content hashes differently and re-parses.
        val edited = (String(content, Charsets.UTF_8) + "\n* Appended by the test\n")
            .toByteArray(Charsets.UTF_8)
        val third = RustOrgParserEngine.parseCached(cache, edited, "planning.org", OrgParseConfig.DEFAULT)
        assertTrue(
            third.roots.any { it.title == "Appended by the test" },
            "the edited content must be re-parsed, not served from the cache",
        )
    }

    @Test
    fun `the syntax facts expose tables lists and export keywords`() {
        requireNativeLibrary()
        val fixture = FixturePaths.org("tables-and-lists.org")
        val facts = RustOrgParserEngine.syntaxFacts(Files.readAllBytes(fixture))

        assertEquals(1, facts.tables.size, "one table: ${facts.tables}")
        assertTrue(facts.lists.isNotEmpty(), "the lists must be found: ${facts.lists}")
        val title = facts.directives.firstOrNull { it.name == "TITLE" }
        assertEquals("Tables and Lists", title?.value)
        assertEquals(0, title?.startLine)
    }

    @Test
    fun `the reader and a direct parse agree`() {
        requireNativeLibrary()
        val previous = OrgDocumentReader.engine
        try {
            OrgDocumentReader.engine = RustOrgParserEngine
            val fixture = FixturePaths.org("simple.org")
            val document = OrgDocumentReader.read(fixture)
            assertEquals(
                RustOrgParserEngine.parseText(
                    Files.readString(fixture, StandardCharsets.UTF_8),
                    fixture.toString(),
                    OrgParseConfig.DEFAULT,
                ),
                document,
            )
        } finally {
            OrgDocumentReader.engine = previous
        }
    }

    private fun fixtureNamed(name: String): Path? =
        fixtures.firstOrNull { it.fileName.toString() == name }
}
