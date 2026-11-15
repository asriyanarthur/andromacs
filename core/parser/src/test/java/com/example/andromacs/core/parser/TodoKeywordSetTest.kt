package com.example.andromacs.core.parser

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The TODO keyword set: model, Emacs-style parsing and formatting
 * (S-021 FR-1/FR-2/FR-3, T-117).
 */
class TodoKeywordSetTest {

    @Test
    fun `the built-in set treats CANCELLED and CANCEL as one more DONE`() {
        assertEquals(listOf("TODO", "NEXT", "WAITING"), TodoKeywordSet.DEFAULT.active)
        assertEquals(listOf("DONE", "CANCELLED", "CANCEL"), TodoKeywordSet.DEFAULT.done)
        assertTrue(TodoKeywordSet.DEFAULT.isDone("CANCELLED"))
        assertTrue(TodoKeywordSet.DEFAULT.isDone("CANCEL"))
        assertTrue(TodoKeywordSet.DEFAULT.isDone("done"))
        assertFalse(TodoKeywordSet.DEFAULT.isActive("CANCELLED"))
        assertTrue(TodoKeywordSet.DEFAULT.isActive("TODO"))
        assertFalse(TodoKeywordSet.DEFAULT.isDone(null))
        assertFalse(TodoKeywordSet.DEFAULT.isDone("  "))
        assertFalse(TodoKeywordSet.DEFAULT.isDone("PROJ"))
        assertTrue(TodoKeywordSet.DEFAULT.contains("WAITING"))
    }

    @Test
    fun `the model rejects blank whitespace and duplicate keywords`() {
        assertFailsWith<IllegalArgumentException> {
            TodoKeywordSet(active = listOf(""), done = emptyList())
        }
        assertFailsWith<IllegalArgumentException> {
            TodoKeywordSet(active = listOf("TODO"), done = listOf(" "))
        }
        assertFailsWith<IllegalArgumentException> {
            TodoKeywordSet(active = listOf("MY TODO"), done = emptyList())
        }
        assertFailsWith<IllegalArgumentException> {
            TodoKeywordSet(active = listOf("TODO", "TODO"), done = emptyList())
        }
        assertFailsWith<IllegalArgumentException> {
            TodoKeywordSet(active = listOf("TODO"), done = listOf("TODO"))
        }
    }

    @Test
    fun `parses the Emacs format with the separator`() {
        val result = TodoKeywordSpec.parse("TODO NEXT WAITING | DONE CANCELLED")

        val keywords = (result as TodoKeywordParseResult.Ok).keywords
        assertEquals(listOf("TODO", "NEXT", "WAITING"), keywords.active)
        assertEquals(listOf("DONE", "CANCELLED"), keywords.done)
        assertEquals(
            listOf("TODO", "NEXT", "WAITING", "DONE", "CANCELLED"),
            keywords.all,
        )
    }

    @Test
    fun `parses a list without a separator as all active`() {
        val result = TodoKeywordSpec.parse("TODO NEXT")

        val keywords = (result as TodoKeywordParseResult.Ok).keywords
        assertEquals(listOf("TODO", "NEXT"), keywords.active)
        assertEquals(emptyList(), keywords.done)
    }

    @Test
    fun `drops fast access suffixes`() {
        val result = TodoKeywordSpec.parse("TODO(t) NEXT(n) WAITING(w@/!) | DONE(d!)")

        val keywords = (result as TodoKeywordParseResult.Ok).keywords
        assertEquals(listOf("TODO", "NEXT", "WAITING"), keywords.active)
        assertEquals(listOf("DONE"), keywords.done)
    }

    @Test
    fun `several separators count as one`() {
        val result = TodoKeywordSpec.parse("TODO || DONE")

        val keywords = (result as TodoKeywordParseResult.Ok).keywords
        assertEquals(listOf("TODO"), keywords.active)
        assertEquals(listOf("DONE"), keywords.done)
    }

    @Test
    fun `reports the reason of an invalid string`() {
        assertEquals(
            TodoKeywordError.EMPTY,
            (TodoKeywordSpec.parse("   ") as TodoKeywordParseResult.Error).reason,
        )
        assertEquals(
            TodoKeywordError.NO_ACTIVE_KEYWORDS,
            (TodoKeywordSpec.parse("| DONE") as TodoKeywordParseResult.Error).reason,
        )
        assertEquals(
            TodoKeywordError.DUPLICATE,
            (TodoKeywordSpec.parse("TODO TODO") as TodoKeywordParseResult.Error).reason,
        )
        assertEquals(
            TodoKeywordError.DUPLICATE,
            (TodoKeywordSpec.parse("TODO | DONE TODO") as TodoKeywordParseResult.Error).reason,
        )
        assertEquals(
            TodoKeywordError.TOO_LONG,
            (TodoKeywordSpec.parse("TODO ".repeat(80)) as TodoKeywordParseResult.Error).reason,
        )
    }

    @Test
    fun `formats a keyword set back to the canonical text`() {
        assertEquals(
            "TODO NEXT WAITING | DONE CANCELLED CANCEL",
            TodoKeywordSpec.format(TodoKeywordSet.DEFAULT),
        )
        assertEquals(
            "TODO NEXT WAITING | DONE CANCELLED CANCEL",
            TodoKeywordSpec.defaultText(),
        )
        assertEquals(
            "TODO NEXT",
            TodoKeywordSpec.format(TodoKeywordSet(active = listOf("TODO", "NEXT"), done = emptyList())),
        )
    }

    @Test
    fun `an invalid or empty setting falls back to the built-in set`() {
        assertEquals(TodoKeywordSet.DEFAULT, TodoKeywordSpec.fromTextOrDefault(null))
        assertEquals(TodoKeywordSet.DEFAULT, TodoKeywordSpec.fromTextOrDefault("  "))
        assertEquals(TodoKeywordSet.DEFAULT, TodoKeywordSpec.fromTextOrDefault("| DONE"))
        assertEquals(
            TodoKeywordSet(active = listOf("A"), done = listOf("B")),
            TodoKeywordSpec.fromTextOrDefault("A | B"),
        )
    }

    @Test
    fun `nextOf cycles through the whole built-in set and then removes the keyword`() {
        val set = TodoKeywordSet.DEFAULT

        assertEquals("NEXT", set.nextOf("TODO"))
        assertEquals("WAITING", set.nextOf("NEXT"))
        assertEquals("DONE", set.nextOf("WAITING"))
        assertEquals("CANCELLED", set.nextOf("DONE"))
        assertEquals("CANCEL", set.nextOf("CANCELLED"))
        assertNull(set.nextOf("CANCEL"))
        assertEquals("TODO", set.nextOf(null))
    }

    @Test
    fun `nextOf treats an unknown or empty keyword as no keyword`() {
        val set = TodoKeywordSet.DEFAULT

        assertEquals("TODO", set.nextOf("PROJ"))
        assertEquals("TODO", set.nextOf(""))
        assertEquals("TODO", set.nextOf("   "))
    }

    @Test
    fun `nextOf is case-insensitive and returns the canonical spelling`() {
        val set = TodoKeywordSet.DEFAULT

        assertEquals("NEXT", set.nextOf("todo"))
        assertEquals("WAITING", set.nextOf("Next"))
        assertNull(set.nextOf("cancel"))
    }

    @Test
    fun `nextOf follows a custom set parsed from the setting`() {
        val keywords = (TodoKeywordSpec.parse("PROJ IDEA | KILLED") as TodoKeywordParseResult.Ok)
            .keywords

        assertEquals("IDEA", keywords.nextOf("PROJ"))
        assertEquals("KILLED", keywords.nextOf("IDEA"))
        assertNull(keywords.nextOf("KILLED"))
        assertEquals("PROJ", keywords.nextOf(null))
        assertEquals("PROJ", keywords.nextOf("TODO"))
    }

    @Test
    fun `nextOf of a set without done keywords stops at the last active one`() {
        val keywords = (TodoKeywordSpec.parse("TODO NEXT") as TodoKeywordParseResult.Ok).keywords

        assertEquals("NEXT", keywords.nextOf("TODO"))
        assertNull(keywords.nextOf("NEXT"))
    }

    @Test
    fun `the parse cache key depends on the keyword set`() {
        val content = "* TODO Fix it\n".toByteArray()

        val first = RustParseCache.hashOf(content, listOf("TODO", "DONE"))
        val same = RustParseCache.hashOf(content, listOf("TODO", "DONE"))
        val other = RustParseCache.hashOf(content, listOf("TODO", "DONE", "CANCELLED"))

        assertEquals(first, same)
        assertTrue(first != other)
        assertEquals(RustParseCache.hashOf(content), RustParseCache.hashOf(content, emptyList()))
    }
}
