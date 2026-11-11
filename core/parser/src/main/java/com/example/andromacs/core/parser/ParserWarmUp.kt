package com.example.andromacs.core.parser

/**
 * Warms up the parser so that the **first** real parse in the process is not
 * much slower than the following ones (S-014 §4 variant F, T-079).
 *
 * The first parse in a process costs 495–1 957 ms on an emulator against
 * 166–228 ms for a warm one — the difference is class loading and JIT warm-up
 * of ART, not the algorithm (S-014 §1.2). Parsing a small **synthetic**
 * document in the background at app start loads the parser classes and lets
 * ART warm them up before the user opens their own file.
 *
 * The document is synthetic on purpose: no user data is read, and nothing is
 * written anywhere. The warm-up runs off the main thread and costs ~10–50 ms
 * of CPU (see [warmUp]).
 */
object ParserWarmUp {

    /**
     * A small synthetic document that exercises every parser the real one
     * uses: headlines with TODO keywords, priorities and tags, planning lines
     * in all three flavours, a properties drawer and a src block.
     */
    private val WARM_UP_DOCUMENT: List<String> = listOf(
        "* Warm-up",
        "SCHEDULED: <2026-01-01 Thu>",
        "DEADLINE: <2026-01-02 Fri>",
        "CLOSED: [2025-12-31 Wed]",
        "** TODO Child :tag:",
        "*** TODO [#A] Grandchild",
        ":PROPERTIES:",
        ":ID: warm-up-id",
        ":END:",
        "#+BEGIN_SRC kotlin",
        "println(\"warm-up\")",
        "#+END_SRC",
        "plain text line",
        "* Second top level",
    )

    /**
     * Parses the synthetic document, warming the parser up.
     *
     * The **active** engine is warmed first (the Rust core when its library is
     * available — that is the hot path of the app), then the Kotlin parser:
     * it stays the fallback (NFR-14) and must not be cold either.
     *
     * The result is discarded on purpose — the warm-up is about the code paths
     * being loaded and optimized, not about the document. It never throws: a
     * failed warm-up must not break the app.
     *
     * @return the number of lines parsed (0 if the warm-up failed)
     */
    fun warmUp(): Int {
        val text = WARM_UP_DOCUMENT.joinToString("\n")
        return try {
            OrgDocumentReader.engine.parseText(text, "<warm-up>", OrgParseConfig.DEFAULT)
            KotlinOrgParserEngine.parseText(text, "<warm-up>", OrgParseConfig.DEFAULT)
            WARM_UP_DOCUMENT.size
        } catch (_: Exception) {
            0
        }
    }
}
