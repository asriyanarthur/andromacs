package com.example.andromacs.core.parser

import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Assume.assumeTrue

/**
 * The parity test between the Kotlin parser and the Rust core (S-015 AC-2).
 *
 * The Rust core must produce **the same document** as the Kotlin parser for
 * every fixture — field by field, including the block spans, the planning and
 * the property drawers. The golden snapshots ([GoldenSnapshotTest]) prove the
 * same for the committed fixtures; this test covers the whole corpus and the
 * model itself (not only its serialized form).
 *
 * The test skips itself when the native library has not been built — the same
 * rule as the perf probe: the missing library must not fail the build, but
 * the parity must be checked whenever the library is there.
 */
class RustParserParityTest {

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
        // Skipped (not failed) when the library has not been built: the
        // Kotlin parser stays the reference, so the rest of the suite is valid
        // without cargo. `scripts/check.sh` runs cargo first, so a machine
        // with the toolchain always checks the parity.
        assumeTrue(
            "the Rust parser core is not available (${NativeOrgParser.loadFailure ?: "not built"}); " +
                "build it with `./scripts/build-rust.sh`",
            NativeOrgParser.isAvailable,
        )
    }

    @Test
    fun `the rust core parses every fixture exactly like the kotlin parser`() {
        requireNativeLibrary()
        assertTrue(fixtures.isNotEmpty(), "no org fixtures were found")

        for (fixture in fixtures) {
            val text = Files.readString(fixture)
            val kotlinDocument = KotlinOrgParserEngine.parseText(text, fixture.toString(), OrgParseConfig.DEFAULT)
            val rustDocument = RustOrgParserEngine.parseText(text, fixture.toString(), OrgParseConfig.DEFAULT)

            assertEquals(kotlinDocument, rustDocument, "the models differ for ${fixture.fileName}")
            assertEquals(kotlinDocument.path, rustDocument.path)
            assertEquals(kotlinDocument.lines, rustDocument.lines)
            assertEquals(kotlinDocument.roots, rustDocument.roots)
            assertEquals(kotlinDocument.blocks, rustDocument.blocks)
        }
    }

    @Test
    fun `the rust core reads a file exactly like the kotlin parser`() {
        requireNativeLibrary()
        assertTrue(fixtures.isNotEmpty(), "no org fixtures were found")

        for (fixture in fixtures) {
            val kotlinDocument = KotlinOrgParserEngine.parseFile(
                fixture,
                fixture.fileName.toString(),
                OrgParseConfig.DEFAULT,
            )
            val rustDocument = RustOrgParserEngine.parseFile(
                fixture,
                fixture.fileName.toString(),
                OrgParseConfig.DEFAULT,
            )
            assertEquals(kotlinDocument, rustDocument, "the models differ for ${fixture.fileName}")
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
    fun `the incremental reparse equals a full parse`() {
        requireNativeLibrary()
        val fixture = FixturePaths.org("todo.org")
        val original = Files.readString(fixture)
        val oldDocument = RustOrgParserEngine.parseText(original, "todo.org", OrgParseConfig.DEFAULT)

        // The old blob is what the engine would hand to a caller that keeps it.
        val oldBlob = NativeOrgParser.parseToBlob(
            original.toByteArray(Charsets.UTF_8),
            "todo.org",
            OrgParseConfig.DEFAULT.todoKeywords,
        )

        // Insert a new level-2 headline after the first level-1 section start.
        // `splitLines` matches the reader's line semantics (`lineSequence()`
        // keeps the empty tail after the final newline).
        val lines = KotlinOrgParserEngine.splitLines(original)
        val insertAt = 4
        val newLines = listOf("** TODO Inserted :test:")
        val newSource = lines.subList(0, insertAt) + newLines + lines.subList(insertAt, lines.size)

        val reparsed = RustOrgParserEngine.reparse(
            oldBlob = oldBlob,
            first = insertAt,
            last = insertAt + newLines.size - 1,
            newLines = newLines,
            sourceLines = newSource,
            path = "todo.org",
            config = OrgParseConfig.DEFAULT,
        )
        val full = RustOrgParserEngine.parseText(newSource.joinToString("\n"), "todo.org", OrgParseConfig.DEFAULT)

        assertEquals(full, reparsed)
        assertEquals(oldDocument.lines + 1, reparsed.lines)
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
    fun `the kotlin engine stays available as a fallback`() {
        // The fallback must work even when the native library is missing —
        // that is the guarantee of NFR-14.
        val previous = OrgDocumentReader.engine
        try {
            OrgDocumentReader.engine = KotlinOrgParserEngine
            val fixture = FixturePaths.org("simple.org")
            val document = OrgDocumentReader.read(fixture)
            assertTrue(document.roots.isNotEmpty(), "the fallback parser must produce the outline")
        } finally {
            OrgDocumentReader.engine = previous
        }
    }
}
