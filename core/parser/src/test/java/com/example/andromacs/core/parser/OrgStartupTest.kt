package com.example.andromacs.core.parser

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * `#+STARTUP:` visibility parsing (S-040 FR-1, TC-1, T-231).
 */
class OrgStartupTest {

    @Test
    fun `overview token maps to Overview`() {
        assertEquals(StartupVisibility.Overview, OrgStartup.fromLine("#+STARTUP: overview"))
    }

    @Test
    fun `content token maps to Content`() {
        assertEquals(StartupVisibility.Content, OrgStartup.fromLine("#+STARTUP: content"))
    }

    @Test
    fun `showall and showeverything map to ShowAll`() {
        assertEquals(StartupVisibility.ShowAll, OrgStartup.fromLine("#+STARTUP: showall"))
        assertEquals(StartupVisibility.ShowAll, OrgStartup.fromLine("#+STARTUP: showeverything"))
    }

    @Test
    fun `show2levels through show5levels map to ShowLevels`() {
        assertEquals(StartupVisibility.ShowLevels(2), OrgStartup.fromLine("#+STARTUP: show2levels"))
        assertEquals(StartupVisibility.ShowLevels(3), OrgStartup.fromLine("#+STARTUP: show3levels"))
        assertEquals(StartupVisibility.ShowLevels(4), OrgStartup.fromLine("#+STARTUP: show4levels"))
        assertEquals(StartupVisibility.ShowLevels(5), OrgStartup.fromLine("#+STARTUP: show5levels"))
    }

    @Test
    fun `directive name is case-insensitive and may be indented`() {
        assertEquals(StartupVisibility.Overview, OrgStartup.fromLine("#+startup: overview"))
        assertEquals(StartupVisibility.Overview, OrgStartup.fromLine("#+Startup: overview"))
        assertEquals(StartupVisibility.Overview, OrgStartup.fromLine("  #+STARTUP: overview"))
    }

    @Test
    fun `last visibility token of a line wins`() {
        assertEquals(
            StartupVisibility.Overview,
            OrgStartup.fromLine("#+STARTUP: show2levels overview"),
        )
        assertEquals(
            StartupVisibility.ShowLevels(3),
            OrgStartup.fromLine("#+STARTUP: overview show3levels"),
        )
    }

    @Test
    fun `unknown tokens are ignored`() {
        assertEquals(
            StartupVisibility.Overview,
            OrgStartup.fromLine("#+STARTUP: overview logdone hideblocks num"),
        )
        assertEquals(
            StartupVisibility.ShowLevels(2),
            OrgStartup.fromLine("#+STARTUP: logdone show2levels inlineimages"),
        )
        assertNull(OrgStartup.fromLine("#+STARTUP: logdone hidestars"))
    }

    @Test
    fun `empty directive yields null`() {
        assertNull(OrgStartup.fromLine("#+STARTUP:"))
        assertNull(OrgStartup.fromLine("#+STARTUP:   "))
    }

    @Test
    fun `non-directive lines yield null`() {
        assertNull(OrgStartup.fromLine("#+TITLE: Notes"))
        assertNull(OrgStartup.fromLine("* TODO Task"))
        assertNull(OrgStartup.fromLine("body text with overview"))
        assertNull(OrgStartup.fromLine("# STARTUP: overview"))
        assertNull(OrgStartup.fromLine(""))
    }

    @Test
    fun `out-of-range level tokens are ignored`() {
        assertNull(OrgStartup.fromLine("#+STARTUP: show6levels"))
        assertNull(OrgStartup.fromLine("#+STARTUP: show1levels"))
        assertNull(OrgStartup.fromLine("#+STARTUP: showlevels"))
        // An ignored token does not erase a valid one on the same line.
        assertEquals(
            StartupVisibility.Overview,
            OrgStartup.fromLine("#+STARTUP: overview show6levels"),
        )
    }

    @Test
    fun `fromText takes the last visibility token in file order`() {
        val text = listOf(
            "#+TITLE: Notes",
            "#+STARTUP: overview",
            "* Task",
            "#+STARTUP: show2levels",
        ).joinToString("\n")
        assertEquals(StartupVisibility.ShowLevels(2), OrgStartup.fromText(text))
    }

    @Test
    fun `fromText keeps the last valid directive when later ones carry no visibility`() {
        val text = listOf(
            "#+STARTUP: overview",
            "#+STARTUP: logdone",
            "#+STARTUP:",
        ).joinToString("\n")
        assertEquals(StartupVisibility.Overview, OrgStartup.fromText(text))
    }

    @Test
    fun `fromText without a visibility directive yields null`() {
        assertNull(OrgStartup.fromText(""))
        assertNull(OrgStartup.fromText("* Task\nbody"))
        assertNull(OrgStartup.fromText("#+TITLE: Notes\n#+STARTUP: logdone"))
    }
}
