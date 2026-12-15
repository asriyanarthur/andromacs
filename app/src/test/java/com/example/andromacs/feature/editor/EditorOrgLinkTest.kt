package com.example.andromacs.feature.editor

import com.example.andromacs.core.parser.Headline
import com.example.andromacs.core.parser.OrgDocument
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Pure link lookup of `org-open-at-point` (T-388, S-066 FR-6): the link under
 * the caret column and the headline a link names — the pre-cutover outline
 * rule, no I/O.
 */
class EditorOrgLinkTest {

    private fun headline(level: Int, title: String, startLine: Int, endLine: Int, children: List<Headline> = emptyList()) =
        Headline(level = level, title = title, startLine = startLine, endLine = endLine, children = children)

    private val document = OrgDocument(
        path = "links.org",
        lines = 5,
        roots = listOf(
            headline(1, "Alpha", 0, 4, children = listOf(headline(2, "Beta", 2, 4))),
            headline(1, "Gamma", 4, 5),
        ),
    )

    @Test
    fun atReturnsOnlyTheLinkContainingTheColumn() {
        val line = "See [[*Gamma]] and [[https://example.com/x][site]]."
        val first = line.indexOf("[[")
        val second = line.indexOf("[[https")

        assertEquals("*Gamma", EditorOrgLink.at(line, first + 3)?.target)
        // The brackets themselves belong to the link; the column after it does not.
        assertEquals("*Gamma", EditorOrgLink.at(line, first)?.target)
        assertEquals("*Gamma", EditorOrgLink.at(line, line.indexOf("]]") + 1)?.target)
        assertNull(EditorOrgLink.at(line, first - 1))
        assertNull(EditorOrgLink.at(line, line.indexOf("]]") + 2))
        assertEquals("https", EditorOrgLink.at(line, second + 4)?.scheme)
        // A negative column, a link-free line and an empty line have no link.
        assertNull(EditorOrgLink.at(line, -1))
        assertNull(EditorOrgLink.at("plain text", 3))
        assertNull(EditorOrgLink.at("", 0))
    }

    @Test
    fun headlineLineMatchesExactlyThenIgnoringCase() {
        assertEquals(2, EditorOrgLink.headlineLine(document, "Beta"))
        assertEquals(2, EditorOrgLink.headlineLine(document, "  Beta "))
        // No exact match: the first headline ignoring case.
        assertEquals(0, EditorOrgLink.headlineLine(document, "ALPHA"))
        assertEquals(4, EditorOrgLink.headlineLine(document, "gamma"))
        // A substring is not a headline name; an empty target names nothing.
        assertNull(EditorOrgLink.headlineLine(document, "Bet"))
        assertNull(EditorOrgLink.headlineLine(document, "   "))
    }
}
