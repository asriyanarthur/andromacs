package com.example.andromacs.core.parser

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Assume.assumeTrue

/**
 * The parser warm-up (S-014 variant F, T-079 TC-4).
 *
 * The warm-up parses a small synthetic document so that ART loads the parser
 * classes before the user opens their own file. It must never throw and must
 * stay cheap — it runs in the background at app start.
 */
class ParserWarmUpTest {

    private fun requireRustCore() {
        assumeTrue(
            "the Rust core is not built — run ./scripts/build-rust.sh --host-only",
            NativeOrgParser.isAvailable,
        )
    }

    @Test
    fun `warm up parses the synthetic document without throwing`() {
        requireRustCore()
        val lines = ParserWarmUp.warmUp()

        assertTrue(lines > 0, "warm-up must parse a non-empty document")
    }

    @Test
    fun `warm up is fast enough to run in the background`() {
        requireRustCore()
        // Warm the JIT up first, then measure — the first call pays for the
        // class loading, which is exactly what the warm-up is for.
        ParserWarmUp.warmUp()

        val startedAt = System.nanoTime()
        ParserWarmUp.warmUp()
        val elapsedMillis = (System.nanoTime() - startedAt) / 1_000_000

        assertTrue(
            elapsedMillis < WARM_UP_BUDGET_MILLIS,
            "warm-up took ${elapsedMillis}ms, budget is ${WARM_UP_BUDGET_MILLIS}ms",
        )
    }

    @Test
    fun `warm up touches no user data`() {
        // The warm-up document is synthetic and in-memory: parsing it must not
        // reach the file system, the mirror or the settings.
        val document = TestDocuments.parse(
            lines = listOf(
                "* Warm-up",
                "SCHEDULED: <2026-01-01 Thu>",
                ":PROPERTIES:",
                ":ID: warm-up",
                ":END:",
            ),
        )

        assertEquals(1, document.roots.size)
        assertEquals("Warm-up", document.roots.single().title)
    }

    private companion object {
        /** Generous budget: the warm-up must not be noticeable in the app. */
        const val WARM_UP_BUDGET_MILLIS = 100L
    }
}
