package com.example.andromacs.core.parser

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Tests for [OrgLineClassifier] (S-004 FR-4, T-021 AC-3).
 */
class OrgLineClassifierTest {

    @Test
    fun `classifies headlines and line types`() {
        val cases = listOf(
            "* Headline" to OrgLineType.HEADLINE,
            "*** Deep headline" to OrgLineType.HEADLINE,
            "* TODO Task" to OrgLineType.HEADLINE,
            "* TODO Task\r" to OrgLineType.HEADLINE,
            "* " to OrgLineType.HEADLINE,
            "*TODO" to OrgLineType.TEXT,
            "*bold*" to OrgLineType.TEXT,
            "  * indented bullet" to OrgLineType.TEXT,
            "" to OrgLineType.TEXT,
            "SCHEDULED: <2026-03-01 Sun>" to OrgLineType.PLANNING,
            "  DEADLINE: <2026-04-30 Thu>" to OrgLineType.PLANNING,
            "CLOSED: [2026-02-15 Sun]" to OrgLineType.PLANNING,
            "scheduled: <2026-03-01 Sun>" to OrgLineType.PLANNING,
            ":PROPERTIES:" to OrgLineType.DRAWER_OPEN,
            ":LOGBOOK:" to OrgLineType.DRAWER_OPEN,
            ":END:" to OrgLineType.DRAWER_CLOSE,
            ":end:" to OrgLineType.DRAWER_CLOSE,
            ":ID:       a1b2c3" to OrgLineType.PROPERTY,
            ":Effort: 2h" to OrgLineType.PROPERTY,
            ":Effort: 2h\r" to OrgLineType.PROPERTY,
            ":ID:" to OrgLineType.DRAWER_OPEN,
            "#+BEGIN_SRC kotlin" to OrgLineType.SRC_OPEN,
            "#+begin_src" to OrgLineType.SRC_OPEN,
            "#+END_SRC" to OrgLineType.SRC_CLOSE,
            "#+end_src" to OrgLineType.SRC_CLOSE,
            "#+TITLE: Notes" to OrgLineType.KEYWORD,
            "#+TODO: TODO | DONE" to OrgLineType.KEYWORD,
            "# a comment" to OrgLineType.COMMENT,
            "#+BEGIN_QUOTE" to OrgLineType.COMMENT,
            "body text" to OrgLineType.TEXT,
            "    println(\"* not a headline\")" to OrgLineType.TEXT,
        )

        for ((line, expected) in cases) {
            assertEquals(expected, OrgLineClassifier.classify(line), "line: \"$line\"")
        }
    }
}
