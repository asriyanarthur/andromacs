package com.example.andromacs.feature.occur

import com.example.andromacs.TestDocuments
import com.example.andromacs.core.parser.OccurMatch
import com.example.andromacs.core.parser.OutlineFocus
import com.example.andromacs.core.parser.SearchHighlightSpan
import com.example.andromacs.feature.buffer.BufferEntry
import com.example.andromacs.feature.buffer.BufferListModel
import com.example.andromacs.feature.buffer.BufferNavigation
import com.example.andromacs.feature.buffer.BufferRegistry
import com.example.andromacs.feature.buffer.BufferView
import com.example.andromacs.feature.buffer.OccurSnapshot
import com.example.andromacs.ui.navigation.HomeScreen
import com.example.andromacs.ui.navigation.NavState
import com.example.andromacs.ui.navigation.Screen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * JVM tests of the occur jump mapping and the `*Occur*` navigation rules
 * (S-041/S-066): every match opens the editor at its exact line; a killed
 * source buffer does not change the target (the route reopens the file), and
 * the drawer switch/kill
 * rules treat `*Occur*` as the special buffer it is.
 */
class OccurNavigationTest {

    // preamble(0) / * Top(1) / body(2) / ** Child(3) / body(4) / * Second(5) / body(6)
    private val nestedLines = listOf(
        "preamble line",
        "* Top",
        "top body",
        "** Child",
        "child body",
        "* Second",
        "second body",
    )

    private fun snapshot(
        view: BufferView,
        path: String = "home.org",
        line: Int = 4,
    ) = OccurSnapshot(
        sourcePath = path,
        sourceView = view,
        query = "body",
        matches = listOf(OccurMatch(line, "child body", listOf(SearchHighlightSpan(6, 10)))),
        truncated = false,
        sourceRevision = 5L,
    )

    // --- editor-only jump mapping (S-066) ------------------------------------

    @Test
    fun jump_landsOnTheExactMatchLine_scrollOnly() {
        val target = OccurNavigation.jumpTarget(snapshot(BufferView.EDITOR), line = 4)

        assertEquals(Screen.Editor("home.org", initialStartLine = 4, initialFocus = false), target)
    }

    @Test
    fun jump_preambleLine_keepsItsExactPosition() {
        val target = OccurNavigation.jumpTarget(snapshot(BufferView.EDITOR), line = 0)

        assertEquals(Screen.Editor("home.org", initialStartLine = 0, initialFocus = false), target)
    }

    @Test
    fun killedSourceBuffer_targetUnchanged_fileReopensAtTheLine() {
        val registry = BufferRegistry()
        registry.touch("home.org")
        registry.kill("home.org")

        val target = OccurNavigation.jumpTarget(snapshot(BufferView.EDITOR), 4)

        assertEquals(Screen.Editor("home.org", initialStartLine = 4), target)
        assertNull(registry.state.value.entries.firstOrNull { it.path == "home.org" })
    }

    // --- narrowing range (FR-O2) ---------------------------------------------

    @Test
    fun narrowedRange_resolvesTheFocusAgainstTheDocument() {
        val document = TestDocuments.parse(nestedLines, "home.org")
        val focus = OutlineFocus(title = "Child", level = 2, startLine = 3)

        val range = OccurCorpus.narrowedRange(document, focus)

        // Child owns lines 3..4 (its body line 4 included, endLine 5
        // exclusive); the scan range is startIndex=3, endIndex=5 —
        // absolute line numbers stay intact.
        assertEquals(3..4, range)
    }

    @Test
    fun narrowedRange_noFocus_isNull() {
        val document = TestDocuments.parse(nestedLines, "home.org")

        assertNull(OccurCorpus.narrowedRange(document, focus = null))
    }

    @Test
    fun narrowedRange_unresolvableFocus_isNull() {
        val document = TestDocuments.parse(nestedLines, "home.org")
        val focus = OutlineFocus(title = "Gone", level = 2, startLine = 3)

        assertNull(OccurCorpus.narrowedRange(document, focus))
    }

    // --- drawer switch/kill of *Occur* (FR-B3/O5) -----------------------------

    private val occurEntry = BufferEntry(BufferListModel.OCCUR_PATH)

    @Test
    fun switchTo_occurFromOutline_replacesTheTop() {
        val state = NavState.of(Screen.Agenda).push(Screen.Editor("home.org"))

        val switched = BufferNavigation.switchTo(state, occurEntry)

        assertEquals(2, switched.size)
        assertEquals(Screen.Occur, switched.top)
    }

    @Test
    fun switchTo_occurFromAgenda_pushes() {
        val state = NavState.of(Screen.Agenda)

        val switched = BufferNavigation.switchTo(state, occurEntry)

        assertEquals(2, switched.size)
        assertEquals(Screen.Occur, switched.top)
        assertEquals(Screen.Agenda, switched.stack.first())
    }

    @Test
    fun switchTo_fileBufferFromOccur_replacesTheTop() {
        // FR-B3 ред. M54 dogfood (T-242): Occur — буферный экран, Emacs
        // switch-to-buffer замещает содержимое окна (replace, стек не растёт);
        // снапшот *Occur* живёт в реестре и не теряется.
        val state = NavState.of(Screen.Agenda).push(Screen.Occur)

        val switched = BufferNavigation.switchTo(state, BufferEntry("home.org"))

        assertEquals(2, switched.size)
        assertEquals(Screen.Editor("home.org"), switched.top)
        assertEquals(Screen.Agenda, switched.stack.first())
    }

    @Test
    fun afterKill_occurOnTop_popsToPreviousScreen() {
        val state = NavState.of(Screen.Agenda)
            .push(Screen.Editor("home.org"))
            .push(Screen.Occur)

        val after = BufferNavigation.afterKill(state, BufferListModel.OCCUR_PATH, emptyList(), HomeScreen.AGENDA)

        assertEquals(Screen.Editor("home.org"), after.top)
        assertEquals(2, after.size)
    }

    @Test
    fun afterKill_occurNotOnTop_keepsTheStack() {
        val state = NavState.of(Screen.Agenda)
            .push(Screen.Occur)
            .push(Screen.Editor("home.org"))

        val after = BufferNavigation.afterKill(state, BufferListModel.OCCUR_PATH, emptyList(), HomeScreen.AGENDA)

        assertEquals(state, after)
    }
}