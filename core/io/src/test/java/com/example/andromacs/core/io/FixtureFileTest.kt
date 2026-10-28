package com.example.andromacs.core.io

import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Guards the golden fixture corpus (S-001 TC-3, docs/13-testing-strategy.md):
 * every fixture listed in the strategy exists and matches its contract.
 */
class FixtureFileTest {

    private val expectedFixtures = listOf(
        "simple.org",
        "todo.org",
        "properties.org",
        "nested.org",
        "planning.org",
        "large.org",
        "unicode.org",
        "links-and-blocks.org",
        "empty.org",
        "no-final-newline.org",
        "crlf.org",
    )

    @Test
    fun `all declared fixtures exist`() {
        for (name in expectedFixtures) {
            val path = FixturePaths.org(name)
            assertTrue("Missing fixture: $name", Files.exists(path))
        }
    }

    @Test
    fun `empty org is zero bytes with the empty-content hash`() {
        val fp = FileFingerprint.of(FixturePaths.org("empty.org"))
        assertEquals(0L, fp.sizeBytes)
        assertEquals(FileFingerprint.EMPTY_SHA256, fp.sha256Hex)
    }

    @Test
    fun `crlf fixture really contains crlf line endings`() {
        val text = Files.readString(FixturePaths.org("crlf.org"))
        assertTrue(text.contains("\r\n"))
    }

    @Test
    fun `no-final-newline fixture has no trailing newline`() {
        val bytes = Files.readAllBytes(FixturePaths.org("no-final-newline.org"))
        assertTrue(bytes.isNotEmpty())
        assertTrue(bytes.last() != '\n'.code.toByte())
    }

    @Test
    fun `large fixture has at least 1000 lines`() {
        val lines = Files.readAllLines(FixturePaths.org("large.org"))
        assertTrue("large.org has ${lines.size} lines", lines.size >= 1000)
    }

    @Test
    fun `simple and todo fixtures differ`() {
        val a = FileFingerprint.of(FixturePaths.org("simple.org"))
        val b = FileFingerprint.of(FixturePaths.org("todo.org"))
        assertNotEquals(a.sha256Hex, b.sha256Hex)
    }

    @Test
    fun `unicode fixture contains cyrillic text`() {
        val text = Files.readString(FixturePaths.org("unicode.org"))
        assertTrue(text.contains("Заметк"))
    }
}
