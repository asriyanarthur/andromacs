package com.example.andromacs.core.parser

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Pure parser tests for the folding persistence store (S-046 TC-1; T-264 круг 1).
 */
class FoldingStatePersistenceTest {

    private fun lines(vararg raw: String) = raw.toList()

    private fun snapshot(vararg entries: String) = listOf(
        ";; andromacs folding state — -*- mode: emacs-lisp; -*-",
        ";; version: 2",
        "(" + entries.joinToString("\n") + ")",
    )

    private fun entry(path: String, vararg pairs: Pair<Int, Int>): String {
        val body = pairs.joinToString(" ") { "(${it.first} ${it.second})" }
        return "(\"$path\" $body)".trimEnd()
    }

    @Test
    fun `read of empty input is an empty map`() {
        assertEquals(emptyMap(), FoldingStatePersistence.read(emptyList()))
        assertEquals(emptyMap(), FoldingStatePersistence.read(listOf("   ", "")))
    }

    @Test
    fun `read ignores comment lines and blank lines`() {
        val out = FoldingStatePersistence.read(
            listOf(
                ";; header comment",
                "",
                ";; version: 2",
                "",
                "((\"mirror/a.org\" (1 2)))",
                ";; trailing comment",
            ),
        )
        assertEquals(
            mapOf("mirror/a.org" to FoldingState(collapsed = setOf(FoldingKey(1, 2)))),
            out,
        )
    }

    @Test
    fun `read of a wrong version header yields an empty map`() {
        assertEquals(emptyMap(), FoldingStatePersistence.read(listOf(";; version: 3", "(\"a.org\" (0 1))")))
        assertEquals(emptyMap(), FoldingStatePersistence.read(listOf(";; version: 0", "(\"a.org\" (0 1))")))
    }

    @Test
    fun `read of garbage text yields an empty map and never throws`() {
        val garbage = listOf("hello world", "(unbalanced", "some \"text\"", "123abc")
        assertEquals(emptyMap(), FoldingStatePersistence.read(garbage))
    }

    @Test
    fun `read of unbalanced parens yields an empty map`() {
        assertEquals(emptyMap(), FoldingStatePersistence.read(listOf("(\"a.org\" (0 1)")))
        assertEquals(emptyMap(), FoldingStatePersistence.read(listOf("(\"a.org\" (0 1)))")))
        assertEquals(emptyMap(), FoldingStatePersistence.read(listOf("(((\"a.org\" (0 1)))")))
    }

    @Test
    fun `read parses a valid two-entry snapshot in file order`() {
        val out = FoldingStatePersistence.read(
            snapshot(
                entry("mirror/root/notes.org", 0 to 1, 3 to 2),
                entry("mirror/root/home.org", 5 to 1),
            ),
        )
        assertEquals(
            mapOf(
                "mirror/root/notes.org" to FoldingState(collapsed = setOf(FoldingKey(0, 1), FoldingKey(3, 2))),
                "mirror/root/home.org" to FoldingState(collapsed = setOf(FoldingKey(5, 1))),
            ),
            out,
        )
        assertEquals(listOf("mirror/root/notes.org", "mirror/root/home.org"), out.keys.toList())
    }

    @Test
    fun `read of an entry with a malformed pair skips that key only`() {
        val out = FoldingStatePersistence.read(
            snapshot(
                "(\"a.org\" (0 1) (x 2))",
                entry("b.org", 5 to 1),
            ),
        )
        assertEquals(mapOf("b.org" to FoldingState(collapsed = setOf(FoldingKey(5, 1)))), out)
    }

    @Test
    fun `read of an entry with a three-number pair skips that key`() {
        val out = FoldingStatePersistence.read(
            snapshot("(\"a.org\" (0 1) (1 2 3))", entry("b.org", 3 to 1)),
        )
        assertEquals(mapOf("b.org" to FoldingState(collapsed = setOf(FoldingKey(3, 1)))), out)
    }

    @Test
    fun `read of an entry whose first token is not a string is skipped`() {
        val out = FoldingStatePersistence.read(
            snapshot("(0 1)", entry("b.org", 2 to 1)),
        )
        assertEquals(mapOf("b.org" to FoldingState(collapsed = setOf(FoldingKey(2, 1)))), out)
    }

    @Test
    fun `read skips a key whose pair fails FoldingKey validation`() {
        val out = FoldingStatePersistence.read(
            snapshot(
                entry("a.org", -1 to 1),
                entry("b.org", 0 to 0),
                entry("c.org", 2 to 1),
            ),
        )
        assertEquals(
            mapOf("c.org" to FoldingState(collapsed = setOf(FoldingKey(2, 1)))),
            out,
        )
    }

    @Test
    fun `read of duplicate keys keeps the last entry`() {
        val out = FoldingStatePersistence.read(snapshot(entry("a.org", 0 to 1), entry("a.org", 3 to 2)))
        assertEquals(mapOf("a.org" to FoldingState(collapsed = setOf(FoldingKey(3, 2)))), out)
    }

    @Test
    fun `read unescapes quoted-string escapes in keys`() {
        val out = FoldingStatePersistence.read(snapshot("(\"a\\\"org.org\" (0 1))"))
        assertEquals(mapOf("a\"org.org" to FoldingState(collapsed = setOf(FoldingKey(0, 1)))), out)
    }

    @Test
    fun `write escapes backslash and quote in keys and round-trips them`() {
        val map = linkedMapOf("a\\b.org" to FoldingState(collapsed = setOf(FoldingKey(1, 1))))
        val written = FoldingStatePersistence.write(map)
        assertTrue(written.joinToString("\n").contains("(\"a\\\\b.org\" (1 1))"))
        assertEquals(map, FoldingStatePersistence.read(written))
    }

    @Test
    fun `read of an entry with an empty pair list is a meaningful empty set`() {
        val out = FoldingStatePersistence.read(snapshot("(\"a.org\")"))
        assertEquals(1, out.size)
        assertTrue(out.containsKey("a.org"))
        assertEquals(emptySet(), out.getValue("a.org").collapsed)
    }

    @Test
    fun `write of an empty map returns no lines`() {
        assertEquals(emptyList(), FoldingStatePersistence.write(emptyMap()))
    }

    @Test
    fun `write emits the version-2 header and a single top-level alist`() {
        val map = mapOf(
            "mirror/root/notes.org" to FoldingState(collapsed = setOf(FoldingKey(0, 1), FoldingKey(3, 2))),
        )
        val out = FoldingStatePersistence.write(map)
        assertEquals(3, out.size)
        assertEquals(";; version: 2", out[1])
        assertEquals("((\"mirror/root/notes.org\" (0 1) (3 2)))", out[2])
    }

    @Test
    fun `write of a key with an empty collapsed set emits an entry without pairs`() {
        val out = FoldingStatePersistence.write(mapOf("a.org" to FoldingState()))
        assertEquals(
            listOf(
                ";; andromacs folding state — -*- mode: emacs-lisp; -*-",
                ";; version: 2",
                "((\"a.org\"))",
            ),
            out,
        )
    }

    @Test
    fun `round trip read of write equals the original map`() {
        val map = linkedMapOf(
            "mirror/root/notes.org" to FoldingState(collapsed = setOf(FoldingKey(0, 1), FoldingKey(3, 2))),
            "mirror/root/home.org" to FoldingState(collapsed = setOf(FoldingKey(5, 1))),
            "mirror/root/empty.org" to FoldingState(),
        )
        assertEquals(map, FoldingStatePersistence.read(FoldingStatePersistence.write(map)))
    }

    @Test
    fun `round trip write of read is idempotent for canonical files`() {
        val written = FoldingStatePersistence.write(
            linkedMapOf(
                "a.org" to FoldingState(collapsed = setOf(FoldingKey(0, 1))),
                "b.org" to FoldingState(collapsed = setOf(FoldingKey(2, 1), FoldingKey(4, 3))),
            ),
        )
        assertEquals(written, FoldingStatePersistence.write(FoldingStatePersistence.read(written)))
    }

    @Test
    fun `version 2 round-trips titles and still reads legacy pairs`() {
        val key = FoldingKey(0, 1)
        val map = mapOf("a.org" to FoldingState(collapsed = setOf(key), titles = mapOf(key to "Alpha")))
        val written = FoldingStatePersistence.write(map)
        assertTrue(written.joinToString("\n").contains("(0 1 \"Alpha\")"))
        assertEquals(map, FoldingStatePersistence.read(written))

        val legacy = FoldingStatePersistence.read(listOf(";; version: 1", "((\"a.org\" (0 1)))"))
        assertEquals(mapOf("a.org" to FoldingState(collapsed = setOf(key))), legacy)
        assertTrue(legacy.getValue("a.org").titles.isEmpty())
    }

    @Test
    fun `read accepts a file without a version header`() {
        val src = lines("((\"a.org\" (0 1)))")
        assertEquals(mapOf("a.org" to FoldingState(collapsed = setOf(FoldingKey(0, 1)))), FoldingStatePersistence.read(src))
    }
}
