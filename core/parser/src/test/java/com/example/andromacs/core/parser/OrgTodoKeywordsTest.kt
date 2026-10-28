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
}
