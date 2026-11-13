package com.example.andromacs.core.parser

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/**
 * Tests for TODO keyword configuration and `#+TODO:` reading (T-021).
 */
class OrgTodoKeywordsTest {

    @Test
    fun `default keywords are the v1 set`() {
        assertEquals(
            listOf("TODO", "DONE", "NEXT", "WAITING"),
            OrgParseConfig.DEFAULT.todoKeywords,
        )
    }

    @Test
    fun `reads a fixture TODO directive`() {
        assertEquals(
            listOf("TODO", "NEXT", "WAITING", "DONE"),
            OrgTodoKeywords.fromLine("#+TODO: TODO(t) NEXT(n) WAITING(w) | DONE(d)"),
        )
    }

    @Test
    fun `directive names are case-insensitive and may be SEQ or TYP`() {
        assertEquals(listOf("TODO", "DONE"), OrgTodoKeywords.fromLine("#+todo: TODO DONE"))
        assertEquals(listOf("A", "B", "C"), OrgTodoKeywords.fromLine("#+SEQ_TODO: A B | C"))
        assertEquals(listOf("A", "B"), OrgTodoKeywords.fromLine("#+TYP_TODO: A B"))
    }

    @Test
    fun `fast access keys and workflow markers are stripped`() {
        assertEquals(
            listOf("TODO", "WAITING", "DONE"),
            OrgTodoKeywords.fromLine("#+TODO: TODO(t!) WAITING(w@/!) | DONE(d)"),
        )
    }

    @Test
    fun `empty directive yields no keywords`() {
        assertEquals(emptyList(), OrgTodoKeywords.fromLine("#+TODO:"))
        assertEquals(emptyList(), OrgTodoKeywords.fromLine("#+TODO:   "))
    }

    @Test
    fun `non-directive lines are ignored`() {
        assertNull(OrgTodoKeywords.fromLine("* TODO Task"))
        assertNull(OrgTodoKeywords.fromLine("#+TITLE: Notes"))
        assertNull(OrgTodoKeywords.fromLine(""))
        assertNull(OrgTodoKeywords.fromLine("# TODO: not a directive"))
    }

    @Test
    fun `first directive wins when reading a document`() {
        val lines = sequenceOf(
            "#+TITLE: Notes",
            "#+TODO: TODO | DONE",
            "#+TODO: A | B",
        )

        assertEquals(listOf("TODO", "DONE"), OrgTodoKeywords.fromLines(lines.asIterable()))
        assertNull(OrgTodoKeywords.fromLines(emptyList()))
    }

    @Test
    fun `config rejects blank and whitespace keywords`() {
        assertFailsWith<IllegalArgumentException> {
            OrgParseConfig(listOf("TODO", " "))
        }
        assertFailsWith<IllegalArgumentException> {
            OrgParseConfig(listOf("NOT DONE"))
        }
    }

    @Test
    fun `a directive yields the keyword set with active and done parts`() {
        val keywords = OrgTodoKeywords.keywordSetFromLine("#+TODO: TODO NEXT | DONE CANCELLED")

        assertEquals(listOf("TODO", "NEXT"), keywords?.active)
        assertEquals(listOf("DONE", "CANCELLED"), keywords?.done)
    }

    @Test
    fun `a directive without a separator has only active keywords`() {
        val keywords = OrgTodoKeywords.keywordSetFromLine("#+TODO: TODO NEXT")

        assertEquals(listOf("TODO", "NEXT"), keywords?.active)
        assertEquals(emptyList(), keywords?.done)
    }

    @Test
    fun `an empty or broken directive does not override the configured set`() {
        assertNull(OrgTodoKeywords.keywordSetFromLine("#+TODO:"))
        assertNull(OrgTodoKeywords.keywordSetFromLine("#+TODO: | DONE"))
        assertNull(OrgTodoKeywords.keywordSetFromLine("#+TITLE: Notes"))
    }

    @Test
    fun `the directive of the file wins over the configured set`() {
        val configured = TodoKeywordSet(active = listOf("TODO"), done = listOf("DONE"))
        val text = "#+TITLE: Notes\n#+TODO: SHIPPED | ARCHIVED\n* SHIPPED Task\n"

        val effective = OrgTodoKeywords.effectiveSet(text, configured)

        assertEquals(listOf("SHIPPED"), effective.active)
        assertEquals(listOf("ARCHIVED"), effective.done)
    }

    @Test
    fun `without a directive the configured set applies`() {
        val configured = TodoKeywordSet(active = listOf("TODO"), done = listOf("DONE"))

        val effective = OrgTodoKeywords.effectiveSet("* TODO Task\n", configured)

        assertEquals(configured, effective)
    }
}
