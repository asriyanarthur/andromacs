package com.example.andromacs.core.editor

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * Pure application of an Emacs `refile/plan` proposal (T-095, ADR-0023).
 * Everything outside the moved subtree must stay byte-for-byte identical in
 * BOTH files; the moved text keeps its trailing blank lines and adapts to the
 * target's line-ending style.
 */
class RefilePlanFormatTest {

    private fun bytes(text: String): ByteArray = text.toByteArray(Charsets.UTF_8)
    private fun str(bytes: ByteArray): String = bytes.toString(Charsets.UTF_8)

    private val source = bytes("* Alpha\nalpha body\n\n* Beta\nbeta body\n")
    private val target = bytes("* Target\nbody\n\n* Sibling\nsibling body\n")

    @Test
    fun `removes the source region and inserts the text at the target line`() {
        // Move "* Alpha" (lines [0,3)) under "* Target" before "* Sibling" (line 3).
        val applied = RefilePlanFormat.apply(
            sourceBytes = source,
            targetBytes = target,
            rangeStart = 0,
            rangeEnd = 3,
            targetLine = 3,
            text = "** Alpha\nalpha body\n\n",
        )
        assertEquals("* Beta\nbeta body\n", str(applied.source))
        assertEquals(
            "* Target\nbody\n\n** Alpha\nalpha body\n\n* Sibling\nsibling body\n",
            str(applied.target),
        )
    }

    @Test
    fun `source bytes outside the removed region stay exact`() {
        val applied = RefilePlanFormat.apply(
            source, target, rangeStart = 0, rangeEnd = 3, targetLine = 3,
            text = "** Alpha\nalpha body\n\n",
        )
        // The remaining source is exactly the original minus lines [0,3).
        assertContentEquals(bytes("* Beta\nbeta body\n"), applied.source)
    }

    @Test
    fun `empty target file receives the subtree at line 0`() {
        val applied = RefilePlanFormat.apply(
            sourceBytes = source,
            targetBytes = bytes(""),
            rangeStart = 0,
            rangeEnd = 3,
            targetLine = 0,
            text = "* Alpha\nalpha body\n\n",
        )
        assertEquals("* Beta\nbeta body\n", str(applied.source))
        assertEquals("* Alpha\nalpha body\n\n", str(applied.target))
    }

    @Test
    fun `trailing blank lines of the moved subtree are preserved`() {
        val blankySource = bytes("* Keep\nkeep\n\n* Gone\ngone body\n\n\n* Tail\ntail\n")
        val applied = RefilePlanFormat.apply(
            sourceBytes = blankySource,
            targetBytes = target,
            rangeStart = 3,
            rangeEnd = 7,
            targetLine = 3,
            text = "** Gone\ngone body\n\n\n",
        )
        assertEquals("* Keep\nkeep\n\n* Tail\ntail\n", str(applied.source))
        assertEquals(
            "* Target\nbody\n\n** Gone\ngone body\n\n\n* Sibling\nsibling body\n",
            str(applied.target),
        )
    }

    @Test
    fun `append at EOF terminates an unterminated target last line`() {
        val noNlTarget = bytes("* Keep\nkeep\n\n* Tail\ntail body")
        val applied = RefilePlanFormat.apply(
            sourceBytes = source,
            targetBytes = noNlTarget,
            rangeStart = 0,
            rangeEnd = 3,
            targetLine = 5,
            text = "** Alpha\nalpha body\n\n",
        )
        assertEquals(
            "* Keep\nkeep\n\n* Tail\ntail body\n** Alpha\nalpha body\n\n",
            str(applied.target),
        )
    }

    @Test
    fun `removing the last unterminated subtree keeps the preceding bytes exact`() {
        val noNlSource = bytes("* Keep\nkeep body\n\n* Last\nlast body")
        val applied = RefilePlanFormat.apply(
            sourceBytes = noNlSource,
            targetBytes = target,
            rangeStart = 3,
            rangeEnd = 5,
            targetLine = 3,
            text = "** Last\nlast body\n",
        )
        // The blank separator line keeps its newline (byte-exact outside [3,5)).
        assertEquals("* Keep\nkeep body\n\n", str(applied.source))
    }

    @Test
    fun `BOM is preserved in both files`() {
        val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
        val bomSource = bom + source
        val bomTarget = bom + target
        val applied = RefilePlanFormat.apply(
            bomSource, bomTarget, rangeStart = 0, rangeEnd = 3, targetLine = 3,
            text = "** Alpha\nalpha body\n\n",
        )
        assertContentEquals(bom + bytes("* Beta\nbeta body\n"), applied.source)
        assertContentEquals(
            bom + bytes("* Target\nbody\n\n** Alpha\nalpha body\n\n* Sibling\nsibling body\n"),
            applied.target,
        )
    }

    @Test
    fun `CRLF target normalizes the moved text and keeps untouched separators`() {
        val crlfTarget = bytes("* Target\r\nbody\r\n\r\n* Sibling\r\nsibling body\r\n")
        val applied = RefilePlanFormat.apply(
            sourceBytes = source,
            targetBytes = crlfTarget,
            rangeStart = 0,
            rangeEnd = 3,
            targetLine = 3,
            text = "** Alpha\nalpha body\n\n",
        )
        assertEquals(
            "* Target\r\nbody\r\n\r\n** Alpha\r\nalpha body\r\n\r\n* Sibling\r\nsibling body\r\n",
            str(applied.target),
        )
    }

    @Test
    fun `mixed source endings stay exact outside the removed region`() {
        val mixed = bytes("* Alpha\r\nalpha body\n\n* Beta\r\nbeta body\n")
        val applied = RefilePlanFormat.apply(
            mixed, target, rangeStart = 0, rangeEnd = 3, targetLine = 3,
            text = "** Alpha\nalpha body\n\n",
        )
        assertEquals("* Beta\r\nbeta body\n", str(applied.source))
    }

    @Test
    fun `invalid ranges are rejected`() {
        assertFailsWith<IllegalArgumentException> {
            RefilePlanFormat.apply(source, target, rangeStart = -1, rangeEnd = 3, targetLine = 3, text = "** X\n")
        }
        assertFailsWith<IllegalArgumentException> {
            RefilePlanFormat.apply(source, target, rangeStart = 0, rangeEnd = 0, targetLine = 3, text = "** X\n")
        }
        assertFailsWith<IllegalArgumentException> {
            RefilePlanFormat.apply(source, target, rangeStart = 0, rangeEnd = 99, targetLine = 3, text = "** X\n")
        }
        assertFailsWith<IllegalArgumentException> {
            RefilePlanFormat.apply(source, target, rangeStart = 0, rangeEnd = 3, targetLine = 99, text = "** X\n")
        }
        assertFailsWith<IllegalArgumentException> {
            RefilePlanFormat.apply(source, target, rangeStart = 0, rangeEnd = 3, targetLine = -1, text = "** X\n")
        }
    }

    @Test
    fun `blank moved text is rejected`() {
        assertFailsWith<IllegalArgumentException> {
            RefilePlanFormat.apply(source, target, rangeStart = 0, rangeEnd = 3, targetLine = 3, text = "  \n")
        }
    }
}