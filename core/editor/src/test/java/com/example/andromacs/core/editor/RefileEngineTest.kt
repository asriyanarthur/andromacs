package com.example.andromacs.core.editor

import com.example.andromacs.core.parser.Headline
import com.example.andromacs.core.parser.OrgDocument
import com.example.andromacs.core.parser.OrgDocumentReader
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Pure refile transformation rules (T-050). */
class RefileEngineTest {

    @Test
    fun `moves a subtree to another file and shifts its levels`() {
        val source = EditorBuffer.fromText(
            "* Project\n** Task A\nDEADLINE: <2026-05-01 Thu>\n** Task B\n",
        )
        val target = EditorBuffer.fromText("* Inbox\n* Later\n")

        val result = assertIs<RefileResult.Success>(
            RefileEngine.refileBetween(
                source = source,
                target = target,
                request = RefileRequest(
                    sourceStartLine = 0,
                    sourceEndLine = 4,
                    sourceLevel = 1,
                    targetStartLine = 0,
                    targetInsertLine = 1,
                    targetLevel = 1,
                ),
            ),
        )

        assertEquals("", result.origin.text())
        assertEquals(
            "* Inbox\n\n** Project\n*** Task A\nDEADLINE: <2026-05-01 Thu>\n*** Task B\n\n* Later\n",
            result.target.text(),
        )
        assertEquals(2, result.insertedLine)
    }

    @Test
    fun `same file move under a later headline`() {
        val buffer = EditorBuffer.fromText("* A\n** A1\n* B\n** B1\n")

        val result = assertIs<RefileResult.Success>(
            RefileEngine.refileWithin(
                buffer,
                RefileRequest(
                    sourceStartLine = 0,
                    sourceEndLine = 2,
                    sourceLevel = 1,
                    targetStartLine = 2,
                    targetInsertLine = 4,
                    targetLevel = 1,
                ),
            ),
        )

        assertEquals("* B\n** B1\n\n** A\n*** A1\n", result.origin.text())
        assertTrue(result.origin === result.target)
    }

    @Test
    fun `same file move before the source`() {
        val buffer = EditorBuffer.fromText("* A\n** A1\n* B\n** B1\n")

        val result = assertIs<RefileResult.Success>(
            RefileEngine.refileWithin(
                buffer,
                RefileRequest(
                    sourceStartLine = 2,
                    sourceEndLine = 4,
                    sourceLevel = 1,
                    targetStartLine = 0,
                    targetInsertLine = 2,
                    targetLevel = 1,
                ),
            ),
        )

        assertEquals("* A\n** A1\n\n** B\n*** B1\n", result.origin.text())
    }

    @Test
    fun `top level target makes the moved root level one`() {
        val source = EditorBuffer.fromText("* Move\n** Child\n")
        val target = EditorBuffer.fromText("#+TITLE: Notes\n\n* Existing\n")

        val result = assertIs<RefileResult.Success>(
            RefileEngine.refileBetween(
                source = source,
                target = target,
                request = RefileRequest(
                    sourceStartLine = 0,
                    sourceEndLine = 2,
                    sourceLevel = 1,
                    targetInsertLine = 3,
                    targetLevel = 0,
                ),
            ),
        )

        assertEquals("#+TITLE: Notes\n\n* Existing\n\n* Move\n** Child\n", result.target.text())
    }

    @Test
    fun `deeper target shifts levels by more than one`() {
        val source = EditorBuffer.fromText("* X\n** Y\n")
        val target = EditorBuffer.fromText("* L1\n** L2\n")

        val result = assertIs<RefileResult.Success>(
            RefileEngine.refileBetween(
                source = source,
                target = target,
                request = RefileRequest(
                    sourceStartLine = 0,
                    sourceEndLine = 2,
                    sourceLevel = 1,
                    targetStartLine = 1,
                    targetInsertLine = 2,
                    targetLevel = 2,
                ),
            ),
        )

        assertEquals("* L1\n** L2\n\n*** X\n**** Y\n", result.target.text())
    }

    @Test
    fun `self refile and refile into a descendant are rejected`() {
        val buffer = EditorBuffer.fromText("* A\n** A1\n** A2\n* B\n")

        val self = RefileEngine.refileWithin(
            buffer,
            RefileRequest(0, 3, 1, targetStartLine = 0, targetInsertLine = 3, targetLevel = 1),
        )
        assertEquals(
            RefileResult.Rejected(RefileResult.Reason.TARGET_IS_SOURCE),
            self,
        )

        val descendant = RefileEngine.refileWithin(
            buffer,
            RefileRequest(0, 3, 1, targetStartLine = 1, targetInsertLine = 2, targetLevel = 2),
        )
        assertEquals(
            RefileResult.Rejected(RefileResult.Reason.TARGET_INSIDE_SOURCE),
            descendant,
        )
    }

    @Test
    fun `invalid ranges and non headline starts are rejected`() {
        val buffer = EditorBuffer.fromText("* A\nbody\n")

        assertEquals(
            RefileResult.Rejected(RefileResult.Reason.INVALID_SOURCE_RANGE),
            RefileEngine.refileWithin(buffer, RefileRequest(0, 9, 1, targetInsertLine = 2)),
        )
        assertEquals(
            RefileResult.Rejected(RefileResult.Reason.NOT_A_HEADLINE),
            RefileEngine.refileWithin(buffer, RefileRequest(1, 2, 1, targetInsertLine = 2)),
        )
        assertEquals(
            RefileResult.Rejected(RefileResult.Reason.INVALID_TARGET_LINE),
            RefileEngine.refileBetween(
                buffer,
                buffer,
                RefileRequest(0, 1, 1, targetStartLine = 1, targetInsertLine = 1, targetLevel = 1),
            ),
        )
    }

    @Test
    fun `crlf lf bom and missing final newline are preserved`() {
        val crlfSource = EditorBuffer.fromText("* A\r\n** A1\r\n")
        val crlfTarget = EditorBuffer.fromText("* T\r\n")
        val moved = assertIs<RefileResult.Success>(
            RefileEngine.refileBetween(
                crlfSource,
                crlfTarget,
                RefileRequest(0, 2, 1, targetInsertLine = 1, targetLevel = 1),
            ),
        )
        assertEquals("* T\r\n\r\n** A\r\n*** A1\r\n", moved.target.text())
        assertEquals(LineEnding.CRLF, moved.target.lineEndingStyle)

        val bomTarget = EditorBuffer.fromText("\uFEFF* T\n")
        val intoBom = assertIs<RefileResult.Success>(
            RefileEngine.refileBetween(
                EditorBuffer.fromText("* A\n"),
                bomTarget,
                RefileRequest(0, 1, 1, targetInsertLine = 1, targetLevel = 1),
            ),
        )
        assertTrue(intoBom.target.hadBom)

        val noFinal = EditorBuffer.fromText("* T")
        val result = assertIs<RefileResult.Success>(
            RefileEngine.refileBetween(
                EditorBuffer.fromText("* A\n"),
                noFinal,
                RefileRequest(0, 1, 1, targetInsertLine = 1, targetLevel = 0),
            ),
        )
        assertEquals("* T\n\n* A", result.target.text())
    }

    @Test
    fun `blank separators are not duplicated`() {
        val target = EditorBuffer.fromText("* T\n\n")

        val result = assertIs<RefileResult.Success>(
            RefileEngine.refileBetween(
                EditorBuffer.fromText("* M\n"),
                target,
                RefileRequest(0, 1, 1, targetInsertLine = 2, targetLevel = 0),
            ),
        )

        assertEquals("* T\n\n* M\n", result.target.text())
    }

    @Test
    fun `fixture todo to simple keeps planning and sibling content`() {
        val sourceText = Files.readString(FixturePaths.org("todo.org"))
        val targetText = Files.readString(FixturePaths.org("simple.org"))
        val sourceDocument = parse(sourceText)
        val targetDocument = parse(targetText)
        val sourceHeadline = findHeadline(sourceDocument, "Fix the door handle")
        val targetHeadline = findHeadline(targetDocument, "First Section")

        val result = assertIs<RefileResult.Success>(
            RefileEngine.refileBetween(
                source = EditorBuffer.fromText(sourceText),
                target = EditorBuffer.fromText(targetText),
                request = RefileRequest(
                    sourceStartLine = sourceHeadline.startLine,
                    sourceEndLine = sourceHeadline.endLine,
                    sourceLevel = sourceHeadline.level,
                    targetStartLine = targetHeadline.startLine,
                    targetInsertLine = targetHeadline.endLine,
                    targetLevel = targetHeadline.level,
                ),
            ),
        )

        val sourceLines = EditorBuffer.fromText(sourceText).lines
        val expectedOrigin = sourceLines.take(sourceHeadline.startLine) +
            sourceLines.drop(sourceHeadline.endLine)
        assertEquals(expectedOrigin, result.origin.lines)

        val targetResult = result.target.lines
        val movedRoot = targetResult.indexOf("** TODO Fix the door handle [#A] :home:chore:")
        assertTrue(movedRoot > 0, targetResult.joinToString("\n"))
        assertEquals("*** TODO Buy replacement screws :shopping:", targetResult[movedRoot + 3])
        assertEquals("**** DONE Measure the screw size :home:", targetResult[movedRoot + 6])

        val originalTargetLines = EditorBuffer.fromText(targetText).lines
        assertEquals(
            originalTargetLines.take(targetHeadline.endLine),
            targetResult.take(targetHeadline.endLine),
        )
        assertTrue(
            targetResult.takeLast(originalTargetLines.size - targetHeadline.endLine) ==
                originalTargetLines.drop(targetHeadline.endLine),
        )
    }

    private fun parse(text: String): OrgDocument =
        OrgDocumentReader.read(text.byteInputStream(), path = "fixture.org")

    private fun findHeadline(document: OrgDocument, title: String): Headline {
        fun walk(headlines: List<Headline>): Headline? {
            for (headline in headlines) {
                if (headline.title == title) return headline
                walk(headline.children)?.let { return it }
            }
            return null
        }
        return requireNotNull(walk(document.roots)) { "Headline not found: $title" }
    }
}
