package com.example.andromacs.core.parser

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Tests for the non-inherited tag list (S-054 FR-1, T-297).
 */
class OrgTagsExclusionTest {

    @Test
    fun `default is ARCHIVE`() {
        assertEquals(listOf("ARCHIVE"), OrgTagsExclusion.DEFAULT)
    }

    @Test
    fun `parses tags separated by whitespace`() {
        assertEquals(
            TagsExclusionParseResult.Ok(listOf("ARCHIVE", "project")),
            OrgTagsExclusion.parse("ARCHIVE project"),
        )
        assertEquals(
            TagsExclusionParseResult.Ok(listOf("a", "b")),
            OrgTagsExclusion.parse("  a\tb \n"),
        )
    }

    @Test
    fun `empty and blank strings are a valid empty list`() {
        assertEquals(TagsExclusionParseResult.Ok(emptyList()), OrgTagsExclusion.parse(""))
        assertEquals(TagsExclusionParseResult.Ok(emptyList()), OrgTagsExclusion.parse("   "))
    }

    @Test
    fun `duplicates collapse keeping the first occurrence`() {
        assertEquals(
            TagsExclusionParseResult.Ok(listOf("a", "b")),
            OrgTagsExclusion.parse("a a b"),
        )
        assertEquals(
            TagsExclusionParseResult.Ok(listOf("b", "a")),
            OrgTagsExclusion.parse("b a b"),
        )
    }

    @Test
    fun `case is preserved`() {
        assertEquals(
            TagsExclusionParseResult.Ok(listOf("ARCHIVE", "archive")),
            OrgTagsExclusion.parse("ARCHIVE archive"),
        )
    }

    @Test
    fun `cyrillic tags are valid`() {
        assertEquals(
            TagsExclusionParseResult.Ok(listOf("дом", "работа")),
            OrgTagsExclusion.parse("дом работа"),
        )
    }

    @Test
    fun `invalid characters are rejected`() {
        listOf("bad:tag", "a:b", "a+b", "a-b", "a|b", "{x}", "a\tb:").forEach { text ->
            assertEquals(
                TagsExclusionParseResult.Error(TagsExclusionError.INVALID_CHAR),
                OrgTagsExclusion.parse(text),
                "text: $text",
            )
        }
    }

    @Test
    fun `too long strings are rejected`() {
        val text = "a".repeat(OrgTagsExclusion.MAX_LENGTH + 1)
        assertEquals(
            TagsExclusionParseResult.Error(TagsExclusionError.TOO_LONG),
            OrgTagsExclusion.parse(text),
        )
    }

    @Test
    fun `fromStorageOrDefault distinguishes null from empty`() {
        assertEquals(listOf("ARCHIVE"), OrgTagsExclusion.fromStorageOrDefault(null))
        assertEquals(emptyList(), OrgTagsExclusion.fromStorageOrDefault(""))
        assertEquals(emptyList(), OrgTagsExclusion.fromStorageOrDefault("   "))
        assertEquals(listOf("дом", "работа"), OrgTagsExclusion.fromStorageOrDefault("дом работа"))
        assertEquals(listOf("ARCHIVE"), OrgTagsExclusion.fromStorageOrDefault("bad:tag"))
    }

    @Test
    fun `isValidTag accepts org tag characters`() {
        assertTrue(OrgTagsExclusion.isValidTag("ARCHIVE"))
        assertTrue(OrgTagsExclusion.isValidTag("project"))
        assertTrue(OrgTagsExclusion.isValidTag("дом"))
        assertTrue(OrgTagsExclusion.isValidTag("tag_1"))
        assertTrue(OrgTagsExclusion.isValidTag("@home"))
        assertTrue(OrgTagsExclusion.isValidTag("#tag"))
        assertTrue(OrgTagsExclusion.isValidTag("%done"))
    }

    @Test
    fun `isValidTag rejects forbidden input`() {
        listOf("", " ", "a:b", "a b", "a+b", "a-b", "a|b", "{a}", "a.b").forEach { tag ->
            assertFalse(OrgTagsExclusion.isValidTag(tag), "tag: $tag")
        }
    }

    @Test
    fun `format joins tags with single spaces`() {
        assertEquals("ARCHIVE project", OrgTagsExclusion.format(listOf("ARCHIVE", "project")))
        assertEquals("", OrgTagsExclusion.format(emptyList()))
        assertEquals("ARCHIVE", OrgTagsExclusion.format(OrgTagsExclusion.DEFAULT))
    }
}
