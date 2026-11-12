package com.example.andromacs.core.parser

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The body of a headline (T-107): the plain text that follows it, up to the
 * first sub-headline.
 *
 * The rules are owned by the Rust core (ADR-0017); these tests check the
 * Kotlin side of the contract — what the outline screen shows next to the
 * heading.
 */
class HeadlineBodyTest {

    @Test
    fun `the body belongs to the headline it follows`() {
        val document = TestDocuments.parse(
            listOf(
                "* First",
                "text of the first",
                "",
                "** Child",
                "text of the child",
                "* Second",
                "text of the second",
            ),
        )

        assertEquals("text of the first", document.roots[0].body)
        assertEquals("text of the child", document.roots[0].children[0].body)
        assertEquals("text of the second", document.roots[1].body)
    }

    @Test
    fun `planning and properties are not part of the body`() {
        val document = TestDocuments.parse(
            listOf(
                "* Task",
                "SCHEDULED: <2026-03-01 Sun>",
                ":PROPERTIES:",
                ":ID: 42",
                ":END:",
                "the actual text",
            ),
        )

        assertEquals("the actual text", document.roots[0].body)
        assertEquals("<2026-03-01 Sun>", document.roots[0].planning?.scheduled)
        assertEquals("42", document.roots[0].properties["ID"])
    }

    @Test
    fun `drawers and source blocks are opaque`() {
        val document = TestDocuments.parse(
            listOf(
                "* Section",
                "#+BEGIN_SRC kotlin",
                "println(\"not a headline\")",
                "#+END_SRC",
                ":LOGBOOK:",
                "- note",
                ":END:",
                "",
            ),
        )

        assertEquals("", document.roots[0].body)
        assertEquals(2, document.blocks.size)
    }

    @Test
    fun `comments and keywords are not part of the body`() {
        val document = TestDocuments.parse(
            listOf(
                "#+TITLE: Example",
                "* Section",
                "# a comment",
                "the actual text",
            ),
        )

        assertEquals("the actual text", document.roots[0].body)
    }

    @Test
    fun `a headline without text has an empty body`() {
        val document = TestDocuments.parse(
            listOf(
                "* Only a heading",
                "** Child",
                "child text",
            ),
        )

        assertEquals("", document.roots[0].body)
        assertEquals("child text", document.roots[0].children[0].body)
    }

    @Test
    fun `the body survives the wire format`() {
        val document = TestDocuments.parse(
            listOf(
                "* Section",
                "line one",
                "line two",
            ),
        )

        assertEquals("line one\nline two", document.roots[0].body)
    }
}
