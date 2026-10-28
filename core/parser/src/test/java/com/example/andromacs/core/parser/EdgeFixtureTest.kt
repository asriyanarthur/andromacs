package com.example.andromacs.core.parser

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Behavioral edge cases kept out of golden snapshots (S-004 AC-2, T-023):
 * empty file, missing final newline, CRLF.
 */
class EdgeFixtureTest {

    @Test
    fun `empty fixture has no outline`() {
        val doc = OrgParser.parse(Files.readAllLines(FixturePaths.org("empty.org")))

        assertEquals(0, doc.lines)
        assertTrue(doc.roots.isEmpty())
        assertTrue(doc.blocks.isEmpty())
    }

    @Test
    fun `no final newline still parses the last line`() {
        val path = FixturePaths.org("no-final-newline.org")
        val bytes = Files.readAllBytes(path)
        assertFalse(bytes.last() == '\n'.code.toByte(), "fixture must not end with a newline")

        val doc = OrgParser.parse(Files.readAllLines(path), path = path.fileName.toString())

        assertEquals(2, doc.lines)
        val root = doc.roots.single()
        assertEquals("First headline", root.title)
        assertEquals(0, root.startLine)
        assertEquals(2, root.endLine)
    }

    @Test
    fun `crlf fixture keeps line positions and strips carriage returns`() {
        val path = FixturePaths.org("crlf.org")
        val text = Files.readString(path)
        assertTrue(text.contains("\r\n"), "fixture must use CRLF")
        assertFalse(text.contains("\n\n"), "CRLF fixture must not contain bare LF sequences")

        val doc = OrgParser.parse(Files.readAllLines(path), path = path.fileName.toString())

        assertEquals(7, doc.lines)
        val root = doc.roots.single()
        assertEquals("Windows-style file", root.title)
        assertEquals("TODO", root.todoKeyword)
        assertEquals(2, root.startLine)
        assertEquals(7, root.endLine)
        assertFalse(root.title.contains('\r'))

        val child = root.children.single()
        assertEquals("Second headline", child.title)
        assertEquals(5, child.startLine)
        assertEquals(7, child.endLine)
        assertTrue(doc.blocks.isEmpty())
    }
}
