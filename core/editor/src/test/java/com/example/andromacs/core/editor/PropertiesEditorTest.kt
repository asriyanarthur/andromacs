package com.example.andromacs.core.editor

import com.example.andromacs.core.parser.Headline
import com.example.andromacs.core.parser.OrgDocument
import com.example.andromacs.core.parser.OrgDocumentReader
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Pure properties editing rules (T-051). */
class PropertiesEditorTest {

    private val fixtureText = Files.readString(FixturePaths.org("properties.org"))
    private val fixtureBuffer = EditorBuffer.fromText(fixtureText)
    private val alpha = targetOf(fixtureText, "Project Alpha")
    private val taskWithoutProperties = targetOf(fixtureText, "Task without properties")

    @Test
    fun `reads properties from the fixture`() {
        val properties = PropertiesEditor.read(fixtureBuffer, alpha)

        assertEquals(
            linkedMapOf(
                "ID" to "a1b2c3d4-0000-1111-2222-333344445555",
                "CUSTOM_ID" to "alpha",
                "Effort" to "2h",
            ),
            properties,
        )
        assertTrue(PropertiesEditor.read(fixtureBuffer, taskWithoutProperties).isEmpty())
    }

    @Test
    fun `setting an existing property changes only that line`() {
        val result = assertIs<PropertiesEditResult.Success>(
            PropertiesEditor.setProperty(fixtureBuffer, alpha, "Effort", "4h"),
        )

        val before = fixtureBuffer.lines
        val after = result.buffer.lines
        val effortLine = before.indexOfFirst { line -> line.startsWith(":Effort:") }
        assertEquals(before.size, after.size)
        before.indices.forEach { index ->
            if (index == effortLine) {
                assertEquals(":Effort: 4h", after[index])
            } else {
                assertEquals(before[index], after[index], "line $index changed")
            }
        }
        assertEquals("4h", PropertiesEditor.read(result.buffer, alpha)["Effort"])
    }

    @Test
    fun `setting the same value is a no-op`() {
        val result = assertIs<PropertiesEditResult.Success>(
            PropertiesEditor.setProperty(fixtureBuffer, alpha, "Effort", "2h"),
        )

        assertSame(fixtureBuffer, result.buffer)
    }

    @Test
    fun `lookup is case insensitive and keeps order`() {
        val result = assertIs<PropertiesEditResult.Success>(
            PropertiesEditor.setProperty(fixtureBuffer, alpha, "custom_id", "alpha-2"),
        )

        val properties = PropertiesEditor.read(result.buffer, alpha)
        assertEquals(listOf("ID", "custom_id", "Effort"), properties.keys.toList())
        assertEquals("alpha-2", properties["custom_id"])
    }

    @Test
    fun `new property is inserted before END`() {
        val result = assertIs<PropertiesEditResult.Success>(
            PropertiesEditor.setProperty(fixtureBuffer, alpha, "Owner", "me"),
        )

        val lines = result.buffer.lines
        val end = lines.indexOf(":END:")
        assertEquals(":Owner: me", lines[end - 1])
        assertEquals(fixtureBuffer.lines.size + 1, lines.size)
        assertEquals(
            listOf("ID", "CUSTOM_ID", "Effort", "Owner"),
            PropertiesEditor.read(result.buffer, alpha).keys.toList(),
        )
    }

    @Test
    fun `creates a drawer after the headline when missing`() {
        val result = assertIs<PropertiesEditResult.Success>(
            PropertiesEditor.setProperty(fixtureBuffer, taskWithoutProperties, "Effort", "1h"),
        )

        val lines = result.buffer.lines
        val start = taskWithoutProperties.startLine
        assertEquals("** Task without properties", lines[start])
        assertEquals(":PROPERTIES:", lines[start + 1])
        assertEquals(":Effort: 1h", lines[start + 2])
        assertEquals(":END:", lines[start + 3])
        assertEquals("Nothing special here.", lines[start + 4])
        assertEquals("1h", PropertiesEditor.read(result.buffer, taskWithoutProperties)["Effort"])
    }

    @Test
    fun `drawer is created after the planning line`() {
        val text = Files.readString(FixturePaths.org("planning.org"))
        val buffer = EditorBuffer.fromText(text)
        val headline = targetOf(text, "Submit tax declaration")

        val result = assertIs<PropertiesEditResult.Success>(
            PropertiesEditor.setProperty(buffer, headline, "ID", "tax-1"),
        )

        val lines = result.buffer.lines
        assertEquals("* TODO Submit tax declaration", lines[headline.startLine])
        assertEquals("SCHEDULED: <2026-03-01 Sun>", lines[headline.startLine + 1])
        assertEquals("DEADLINE: <2026-04-30 Thu>", lines[headline.startLine + 2])
        assertEquals(":PROPERTIES:", lines[headline.startLine + 3])
        assertEquals(":ID: tax-1", lines[headline.startLine + 4])
        assertEquals(":END:", lines[headline.startLine + 5])
    }

    @Test
    fun `removing a property keeps the drawer until the last one`() {
        val once = assertIs<PropertiesEditResult.Success>(
            PropertiesEditor.removeProperty(fixtureBuffer, alpha, "CUSTOM_ID"),
        )
        assertEquals(fixtureBuffer.lines.size - 1, once.buffer.lines.size)
        assertNull(PropertiesEditor.read(once.buffer, alpha)["CUSTOM_ID"])

        val second = assertIs<PropertiesEditResult.Success>(
            PropertiesEditor.removeProperty(once.buffer, alpha, "ID"),
        )
        assertEquals(fixtureBuffer.lines.size - 2, second.buffer.lines.size)
        assertEquals(setOf("Effort"), PropertiesEditor.read(second.buffer, alpha).keys)

        val last = assertIs<PropertiesEditResult.Success>(
            PropertiesEditor.removeProperty(second.buffer, alpha, "Effort"),
        )
        assertEquals(fixtureBuffer.lines.size - 5, last.buffer.lines.size)
        assertTrue(PropertiesEditor.read(last.buffer, alpha).isEmpty())
    }

    @Test
    fun `removing a missing property is a no-op`() {
        val result = assertIs<PropertiesEditResult.Success>(
            PropertiesEditor.removeProperty(fixtureBuffer, alpha, "Nope"),
        )
        assertSame(fixtureBuffer, result.buffer)
    }

    @Test
    fun `clear removes the whole drawer`() {
        val result = assertIs<PropertiesEditResult.Success>(
            PropertiesEditor.clear(fixtureBuffer, alpha),
        )

        assertEquals(
            fixtureBuffer.lines.size - 5,
            result.buffer.lines.size,
        )
        assertTrue(PropertiesEditor.read(result.buffer, alpha).isEmpty())

        val noop = assertIs<PropertiesEditResult.Success>(
            PropertiesEditor.clear(fixtureBuffer, taskWithoutProperties),
        )
        assertSame(fixtureBuffer, noop.buffer)
    }

    @Test
    fun `invalid keys and multiline values are rejected`() {
        listOf("", "A B", "A:B", "END", "end", "A\tB").forEach { key ->
            assertEquals(
                PropertiesEditResult.InvalidKey(key),
                PropertiesEditor.setProperty(fixtureBuffer, alpha, key, "v"),
            )
        }
        assertEquals(
            PropertiesEditResult.InvalidValue("ID"),
            PropertiesEditor.setProperty(fixtureBuffer, alpha, "ID", "a\nb"),
        )
        assertEquals(
            PropertiesEditResult.InvalidValue("ID"),
            PropertiesEditor.setProperty(fixtureBuffer, alpha, "ID", "a\rb"),
        )
    }

    @Test
    fun `empty value becomes a bare key`() {
        val result = assertIs<PropertiesEditResult.Success>(
            PropertiesEditor.setProperty(fixtureBuffer, alpha, "Empty", ""),
        )

        val lines = result.buffer.lines
        val end = lines.indexOf(":END:")
        assertEquals(":Empty:", lines[end - 1])
        assertEquals("", PropertiesEditor.read(result.buffer, alpha)["Empty"])
    }

    @Test
    fun `crlf bom and final newline survive a new drawer`() {
        val buffer = EditorBuffer.fromText("\uFEFF* H\r\nBody\r\n")
        val result = assertIs<PropertiesEditResult.Success>(
            PropertiesEditor.setProperty(
                buffer,
                PropertiesTarget(startLine = 0, endLineExclusive = 2),
                "ID",
                "x",
            ),
        )

        assertEquals("* H\r\n:PROPERTIES:\r\n:ID: x\r\n:END:\r\nBody\r\n", result.buffer.text())
        assertTrue(result.buffer.hadBom)
        assertEquals(LineEnding.CRLF, result.buffer.lineEndingStyle)
    }

    @Test
    fun `malformed drawer is reported`() {
        val buffer = EditorBuffer.fromText("* H\n:PROPERTIES:\n:ID: x\n")
        val target = PropertiesTarget(startLine = 0, endLineExclusive = 3)

        assertEquals(
            PropertiesEditResult.MalformedBlock,
            PropertiesEditor.setProperty(buffer, target, "A", "b"),
        )
        assertEquals(
            PropertiesEditResult.MalformedBlock,
            PropertiesEditor.removeProperty(buffer, target, "ID"),
        )
        assertEquals(
            PropertiesEditResult.MalformedBlock,
            PropertiesEditor.clear(buffer, target),
        )
        assertEquals(mapOf("ID" to "x"), PropertiesEditor.read(buffer, target))
    }

    @Test
    fun `invalid target is rejected`() {
        assertEquals(
            PropertiesEditResult.HeadlineMissing,
            PropertiesEditor.setProperty(
                fixtureBuffer,
                PropertiesTarget(startLine = 99, endLineExclusive = 100),
                "A",
                "b",
            ),
        )
    }

    @Test
    fun `fixture round trip leaves the rest byte identical`() {
        val result = assertIs<PropertiesEditResult.Success>(
            PropertiesEditor.setProperty(fixtureBuffer, alpha, "Effort", "8h"),
        )

        val before = fixtureBuffer.lines
        val after = result.buffer.lines
        val effortLine = before.indexOfFirst { line -> line.startsWith(":Effort:") }
        assertEquals(before.size, after.size)
        before.indices.forEach { index ->
            if (index == effortLine) {
                assertEquals(":Effort: 8h", after[index])
            } else {
                assertEquals(before[index], after[index], "line $index changed")
            }
        }
    }

    private fun targetOf(text: String, title: String): PropertiesTarget {
        val document: OrgDocument = OrgDocumentReader.read(text.byteInputStream(), "fixture.org")
        val headline = findHeadline(document.roots, title)
        return PropertiesTarget(headline.startLine, headline.endLine)
    }

    private fun findHeadline(roots: List<Headline>, title: String): Headline =
        findHeadlineOrNull(roots, title) ?: error("Headline not found: $title")

    private fun findHeadlineOrNull(roots: List<Headline>, title: String): Headline? {
        for (headline in roots) {
            if (headline.title == title) return headline
            findHeadlineOrNull(headline.children, title)?.let { return it }
        }
        return null
    }
}
