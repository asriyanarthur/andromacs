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
