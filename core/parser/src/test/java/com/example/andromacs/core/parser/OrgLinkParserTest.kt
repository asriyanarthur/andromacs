package com.example.andromacs.core.parser

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Org link parsing (T-053). */
class OrgLinkParserTest {

    @Test
    fun `parses a link without description`() {
        val text = "See [[file:notes/a.org]]."
        val link = OrgLinkParser.parse(text).single()

        assertEquals("[[file:notes/a.org]]", link.raw)
        assertEquals("file", link.scheme)
        assertEquals("notes/a.org", link.target)
        assertNull(link.description)
        assertEquals("notes/a.org", link.displayText)
        assertEquals(4, link.start)
        assertEquals(4 + "[[file:notes/a.org]]".length, link.end)
        assertEquals(link.raw, text.substring(link.start, link.end))
    }

    @Test
    fun `parses description and unicode`() {
        val text = "Ссылка: [[file:заметки.org][Мои заметки 🚀]] и всё"
        val link = OrgLinkParser.parse(text).single()

        assertEquals("file", link.scheme)
        assertEquals("заметки.org", link.target)
        assertEquals("Мои заметки 🚀", link.description)
        assertEquals("Мои заметки 🚀", link.displayText)
        assertEquals(link.raw, text.substring(link.start, link.end))
    }

    @Test
    fun `parses several links with positions`() {
        val text = "[[file:a.org]] then [[https://example.com][site]]"
        val links = OrgLinkParser.parse(text)

        assertEquals(2, links.size)
        assertEquals("file", links[0].scheme)
        assertEquals("a.org", links[0].target)
        assertEquals("https", links[1].scheme)
        assertEquals("//example.com", links[1].target)
        assertEquals("site", links[1].description)
        assertTrue(links[0].end <= links[1].start)
        assertEquals(links[1].raw, text.substring(links[1].start, links[1].end))
    }

    @Test
    fun `scheme is lower cased and target kept`() {
        val link = OrgLinkParser.parse("[[MAILTO:user@example.com]]").single()

        assertEquals("mailto", link.scheme)
        assertEquals("user@example.com", link.target)
        assertTrue(link.isExternal)
    }

    @Test
    fun `links without scheme are internal`() {
        val links = OrgLinkParser.parse("[[*Heading]] [[Fuzzy Title]]")

        assertEquals(2, links.size)
        assertNull(links[0].scheme)
        assertEquals("*Heading", links[0].target)
        assertEquals("Fuzzy Title", links[1].target)
        assertTrue(!links[0].isExternal)
    }

    @Test
    fun `file line and heading suffixes stay in the target`() {
        val links = OrgLinkParser.parse(
            "[[file:notes/a.org::42]] [[file:notes/a.org::*Details]]",
        )

        assertEquals("notes/a.org::42", links[0].target)
        assertEquals("notes/a.org::*Details", links[1].target)
    }

    @Test
    fun `malformed links are ignored as text`() {
        assertTrue(OrgLinkParser.parse("[[unclosed").isEmpty())
        assertTrue(OrgLinkParser.parse("[[]]").isEmpty())
        assertTrue(OrgLinkParser.parse("before [[]] after").isEmpty())
    }

    @Test
    fun `nested brackets are not supported`() {
        assertTrue(OrgLinkParser.parse("[[a[b]]").isEmpty())
        assertTrue(OrgLinkParser.parse("[[a][b]c]]").isEmpty())
    }

    @Test
    fun `parsing continues after a rejected candidate`() {
        val links = OrgLinkParser.parse("[[]] [[file:ok.org]]")

        assertEquals(1, links.size)
        assertEquals("ok.org", links.single().target)
        assertEquals(5, links.single().start)
    }

    @Test
    fun `empty description becomes null`() {
        val link = OrgLinkParser.parse("[[file:a.org][]]").single()

        assertNull(link.description)
        assertEquals("a.org", link.displayText)
    }
}
