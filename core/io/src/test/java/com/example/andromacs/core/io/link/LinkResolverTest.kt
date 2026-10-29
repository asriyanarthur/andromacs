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

    @Test
    fun `id links are unsupported in v1`() {
        assertEquals(
            ResolvedLink.UnsupportedId("abc-123"),
            resolve("[[id:abc-123]]"),
        )
    }
}
