package com.example.andromacs.core.io.link

import com.example.andromacs.core.parser.OrgLinkParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** Link resolution against the mirror (T-053). */
class LinkResolverTest {

    private fun resolve(rawLink: String, current: String = "notes/current.org"): ResolvedLink {
        val link = OrgLinkParser.parse(rawLink).single()
        return LinkResolver.resolve(link, current)
    }

    @Test
    fun `relative file links resolve against the current directory`() {
        assertEquals(
            ResolvedLink.File("notes/a.org"),
            resolve("[[file:a.org]]"),
        )
        assertEquals(
            ResolvedLink.File("notes/sub/b.org"),
            resolve("[[file:sub/b.org]]"),
        )
        assertEquals(
            ResolvedLink.File("notes/a.org"),
            resolve("[[file:./a.org]]"),
        )
    }

    @Test
    fun `parent segments resolve while they stay inside the mirror`() {
        assertEquals(
            ResolvedLink.File("notes/other/c.org"),
            resolve("[[file:../other/c.org]]", current = "notes/sub/current.org"),
        )
        assertEquals(
            ResolvedLink.File("x.org"),
            resolve("[[file:../x.org]]", current = "notes/current.org"),
        )
    }

    @Test
    fun `root level files stay at the root`() {
        assertEquals(
            ResolvedLink.File("b.org"),
            resolve("[[file:b.org]]", current = "a.org"),
        )
    }

    @Test
    fun `line suffix becomes a zero based line`() {
        assertEquals(
            ResolvedLink.File("notes/a.org", line = 41),
            resolve("[[file:a.org::42]]"),
        )
    }

    @Test
    fun `heading suffix is reported`() {
        assertEquals(
            ResolvedLink.File("notes/a.org", heading = "Details"),
            resolve("[[file:a.org::*Details]]"),
        )
    }

    @Test
    fun `malformed search is rejected`() {
        assertIs<ResolvedLink.Invalid>(resolve("[[file:a.org::0]]"))
        assertIs<ResolvedLink.Invalid>(resolve("[[file:a.org::abc]]"))
        assertIs<ResolvedLink.Invalid>(resolve("[[file:a.org::*]]"))
    }

    @Test
    fun `empty path points to the current file`() {
        assertEquals(
            ResolvedLink.File("notes/current.org", line = 41),
            resolve("[[file::42]]"),
        )
    }

    @Test
    fun `path traversal and absolute paths are rejected`() {
        listOf(
            "[[file:/etc/passwd]]",
            "[[file:~/notes.org]]",
            "[[file:notes\\a.org]]",
            "[[file:notes/../../../x.org]]",
        ).forEach { raw ->
            assertEquals(
                ResolvedLink.Invalid(ResolvedLink.Reason.UNSAFE_PATH),
                resolve(raw),
                raw,
            )
        }
        // Escaping the mirror root is refused even for a valid relative path.
        assertEquals(
            ResolvedLink.Invalid(ResolvedLink.Reason.UNSAFE_PATH),
            resolve("[[file:../x.org]]", current = "a.org"),
        )
    }

    @Test
    fun `internal links point to a heading in the current file`() {
        assertEquals(
            ResolvedLink.Internal("Heading"),
            resolve("[[*Heading]]"),
        )
        assertEquals(
            ResolvedLink.Internal("Fuzzy Title"),
            resolve("[[Fuzzy Title]]"),
        )
    }

    @Test
    fun `external schemes are never opened`() {
        assertEquals(
            ResolvedLink.External("https://example.com/a"),
            resolve("[[https://example.com/a]]"),
        )
        assertEquals(
            ResolvedLink.External("mailto:user@example.com"),
            resolve("[[mailto:user@example.com]]"),
        )
        assertEquals(
            ResolvedLink.External("elisp:(message \"hi\")"),
            resolve("[[elisp:(message \"hi\")]]"),
        )
    }

    /** T-234 (S-009 §18 FR-ID2, TC-8): id links resolve to Id for the index lookup. */
    @Test
    fun `id links resolve to Id`() {
        assertEquals(
            ResolvedLink.Id("abc-123"),
            resolve("[[id:abc-123]]"),
        )
        assertEquals(
            ResolvedLink.Id("7c9e6679-7425-40de-944b-e07fc1f90ae7"),
            resolve("[[id:7c9e6679-7425-40de-944b-e07fc1f90ae7][описание]]"),
        )
        // The scheme is case-insensitive (the parser lower-cases it).
        assertEquals(ResolvedLink.Id("abc-123"), resolve("[[ID:abc-123]]"))
    }

    /** T-234 (FR-ID2): an empty id is invalid, whitespace around it is trimmed. */
    @Test
    fun `empty id links are invalid`() {
        assertEquals(
            ResolvedLink.Invalid(ResolvedLink.Reason.EMPTY),
            resolve("[[id:]]"),
        )
        assertEquals(
            ResolvedLink.Invalid(ResolvedLink.Reason.EMPTY),
            resolve("[[id:   ]]"),
        )
        assertEquals(ResolvedLink.Id("abc-123"), resolve("[[id: abc-123 ]]"))
    }

    /** T-234 (FR-ID2): the `::search` suffix is dropped, not searched (v1). */
    @Test
    fun `id search suffix is dropped`() {
        assertEquals(
            ResolvedLink.Id("abc-123"),
            resolve("[[id:abc-123::*Heading]]"),
        )
        assertEquals(
            ResolvedLink.Id("abc-123"),
            resolve("[[id:abc-123::42]]"),
        )
        // A suffix without an id leaves nothing to look up.
        assertEquals(
            ResolvedLink.Invalid(ResolvedLink.Reason.EMPTY),
            resolve("[[id:::Heading]]"),
        )
    }
}
