package com.example.andromacs.feature.editor

import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.parser.OrgTodoKeywords
import com.example.andromacs.core.parser.TodoKeywordSet
import kotlin.random.Random
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue

/**
 * T-393: [effectiveTodoKeywords] — the first TODO directive of the buffer
 * (T-232) — read without walking the lines of a large document. The property is
 * the old rule itself: whatever is edited, the answer equals a walk of every
 * line with the parser.
 */
class EffectiveTodoKeywordsTest {

    private val fallback = TodoKeywordSet(active = listOf("TODO", "NEXT"), done = listOf("DONE", "CANCELLED"))

    /** 1 100 filler lines in front, so that the document is packed. */
    private val filler = (0 until 1_100).joinToString("") { "filler %04d\n".format(it) }

    private fun isPacked(buffer: EditorBuffer) = buffer.lines.javaClass.simpleName == "PackedLineList"

    /** The rule of T-232 read the old way: the first line the parser accepts. */
    private fun byWalk(buffer: EditorBuffer): TodoKeywordSet =
        OrgTodoKeywords.effectiveSet(buffer.editableText(), fallback)

    /**
     * The answer equals a walk over every line, and the search reads at most
     * [atMost] of them: one directive costs a few lines whatever the size of
     * the document (AC-6). The random rounds hold up to 55 lines that may
     * start like a directive, and each of the three prefix searches may read
     * each of them once — their bound is 3 × 55, a seventh of the 1 100 filler
     * lines in front of them, which no search reads.
     */
    private fun check(buffer: EditorBuffer, what: String, atMost: Long = 16) {
        val expected = byWalk(buffer)
        val before = EditorBuffer.materializedLineReads.get()
        val actual = effectiveTodoKeywords(buffer, fallback)
        val reads = EditorBuffer.materializedLineReads.get() - before

        assertTrue("$what — the directive search materialized $reads lines", reads <= atMost)
        assertEquals(what, expected, actual)
    }

    /** The same document and the same edit, small (a plain list) and packed. */
    private fun both(
        lines: List<String>,
        atMost: Long = 16,
        edit: (EditorBuffer, Int) -> EditorBuffer,
        what: String,
    ) {
        val small = EditorBuffer.fromText(lines.joinToString("\n", postfix = "\n"))
        check(edit(small, 0), "$what — plain", atMost)
        val large = EditorBuffer.fromText(filler + lines.joinToString("\n", postfix = "\n"))
        assertTrue(what, isPacked(large))
        val shift = 1_100
        check(edit(large, shift), "$what — packed", atMost)
    }

    private fun EditorBuffer.setLine(line: Int, text: String): EditorBuffer = replaceLine(line, text)

    private val directive = listOf("* heading", "#+TODO: ONE | TWO", "body of the note", "* next")

    @Test
    fun `an edit above, below and on the directive`() {
        both(directive, edit = { buffer, shift -> buffer.insertLine(shift, "* new first line") }, what = "a line inserted above")
        both(directive, edit = { buffer, shift -> buffer.setLine(shift + 2, "edited body") }, what = "the line below edited")
        both(directive, edit = { buffer, shift -> buffer.setLine(shift + 1, "#+TODO: THREE | FOUR") }, what = "the directive replaced")
        both(directive, edit = { buffer, shift -> buffer.deleteLine(shift + 1) }, what = "the directive deleted")
        both(directive, edit = { buffer, shift ->
            val offset = buffer.lineStartOffset(shift + 1)
            buffer.replaceRanges(listOf(EditorBuffer.RangeEdit(offset, offset, "#+TODO: ZERO | Z\n")))
        }, what = "a directive inserted in front of the first one")
    }

    @Test
    fun `the forms of the directive`() {
        for (line in listOf(
            "#+TODO: A | B",
            "#+SEQ_TODO: A | B",
            "#+TYP_TODO: A | B",
            "#+todo: A | B",
            "  #+TODO: A | B",
            "\t#+Seq_Todo: A | B",
            "#+TODO: A(a) | B(b)",
        )) {
            both(listOf("* heading", line, "body"), edit = { buffer, _ -> buffer }, what = line)
            both(listOf("* heading", line, "body"), edit = { buffer, shift -> buffer.insertLine(shift, "x") }, what = "$line shifted")
        }
    }

    @Test
    fun `a directive without keywords does not count`() {
        both(listOf("#+TODO:", "#+TODO: LATE | END", "body"), edit = { buffer, _ -> buffer }, what = "an empty directive first")
        both(listOf("#+TODO:", "body"), edit = { buffer, shift -> buffer.insertLine(shift + 1, "#+TODO: NEW | DONE") }, what = "a usable directive added after an empty one")
        both(listOf("* heading", "text #+TODO: A | B not at the start"), edit = { buffer, _ -> buffer }, what = "not at the start of the line")
    }

    @Test
    fun `a document without a directive keeps the fallback until one is typed`() {
        val text = (0 until 30).joinToString("") { "line %02d of the note\n".format(it) }
        both(text.lines().dropLast(1), edit = { buffer, _ -> buffer }, what = "no directive")
        both(text.lines().dropLast(1), edit = { buffer, shift -> buffer.insertLine(shift + 17, "#+TODO: TYPED | GONE") }, what = "a directive typed")
        both(text.lines().dropLast(1), edit = { buffer, shift ->
            val offset = buffer.lineStartOffset(shift + 17)
            // Typed in the middle of a line: the rest of the line belongs to the directive.
            buffer.replaceRanges(listOf(EditorBuffer.RangeEdit(offset, offset, "#+TODO: TYPED | GONE\n")))
        }, what = "a directive typed inside a line")
    }

    @Test
    fun `random edits keep the answer equal to a walk`() {
        val phrases = listOf(
            "#+TODO: A | B",
            "#+SEQ_TODO: C | D",
            "  #+todo: E",
            "#+TODO:",
            "#+BEGIN_SRC",
            "text #+TODO: X | Y",
            "plain line",
            "\t#+TYP_TODO: F | G",
        )
        val random = Random(393)
        repeat(20) { round ->
            val lines = List(40) { phrases[random.nextInt(phrases.size)] }
            both(lines, atMost = 3 * 55, edit = { buffer, shift ->
                var current = buffer
                repeat(15) {
                    current = when (random.nextInt(5)) {
                        0 -> current.insertLine(shift + random.nextInt(41), phrases[random.nextInt(phrases.size)])
                        1 -> current.replaceLine(shift + random.nextInt(current.lineCount - shift), phrases[random.nextInt(phrases.size)])
                        2 -> if (current.lineCount > shift + 1) current.deleteLine(shift + random.nextInt(current.lineCount - shift)) else current
                        else -> {
                            // A deletion or a paste of one phrase somewhere in the document.
                            val base = current.lineStartOffset(shift)
                            val offset = base + random.nextInt((current.editableLength - base).coerceAtLeast(1))
                            val end = (offset + random.nextInt(3)).coerceAtMost(current.editableLength)
                            current.replaceRanges(
                                listOf(
                                    EditorBuffer.RangeEdit(
                                        offset,
                                        end,
                                        if (random.nextBoolean()) phrases[random.nextInt(6)] + "\n" else "",
                                    ),
                                ),
                            )
                        }
                    }
                }
                current
            }, what = "round $round")
        }
    }

    @Test
    fun `a large file without a directive is read without materializing its lines`() {
        val buffer = EditorBuffer.fromText((0 until 10_800).joinToString("") { "line %05d of the owner's file\n".format(it) })
        assertTrue(isPacked(buffer))

        val before = EditorBuffer.materializedLineReads.get()
        assertEquals(fallback, effectiveTodoKeywords(buffer, fallback))
        assertEquals(fallback, effectiveTodoKeywords(buffer, fallback))
        val reads = EditorBuffer.materializedLineReads.get() - before

        assertTrue("the directive search materialized $reads lines", reads <= 16)
    }
}
