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
 * (S-041 FR-O4/O5, FR-B3, T-239): the headline owner comes from the reused
 * S-020 FR-B5 function on the model ranges, a killed source buffer does not
 * change the target (the route reopens the file), and the drawer switch/kill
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

    // --- jump mapping (FR-O4) ------------------------------------------------

    @Test
    fun outlineJump_landsOnTheDeepestOwnerHeadline_scrollOnly() {
        val document = TestDocuments.parse(nestedLines, "home.org")

        val target = OccurNavigation.jumpTarget(snapshot(BufferView.OUTLINE), line = 4, document)

        // FR-O4 ред. M54 dogfood (T-242): scroll-only, БЕЗ narrowing —
        // initialFocus=false, «Назад» с экрана-прыжка → *Occur* в один шаг.
        assertEquals(Screen.Outline("home.org", initialStartLine = 3, initialFocus = false), target)
    }

    @Test
    fun outlineJump_parentBody_landsOnTheParent_scrollOnly() {
        val document = TestDocuments.parse(nestedLines, "home.org")

        val target = OccurNavigation.jumpTarget(snapshot(BufferView.OUTLINE), line = 2, document)

        assertEquals(Screen.Outline("home.org", initialStartLine = 1, initialFocus = false), target)
    }

    @Test
    fun outlineJump_preambleLine_opensWithoutPosition() {
        val document = TestDocuments.parse(nestedLines, "home.org")

        val target = OccurNavigation.jumpTarget(snapshot(BufferView.OUTLINE), line = 0, document)

        assertEquals(Screen.Outline("home.org"), target)
    }

    @Test
    fun outlineJump_unreadableDocument_opensWithoutPosition() {
        // Stale snapshot, the source no longer parses/loads (FR-O6):
        // best-effort jump without a position, never a crash.
        val target = OccurNavigation.jumpTarget(snapshot(BufferView.OUTLINE), line = 4, document = null)

        assertEquals(Screen.Outline("home.org"), target)
    }

    @Test
    fun editorJump_landsOnTheMatchLine() {
        val target = OccurNavigation.jumpTarget(snapshot(BufferView.EDITOR), line = 4, document = null)

        assertEquals(Screen.Editor("home.org", initialStartLine = 4), target)
    }

    @Test
    fun killedSourceBuffer_targetUnchanged_fileReopensAtTheLine() {
        // FR-O6 default (OQ-S041-6): a killed buffer is reopened by the
        // pushed route — the mapping itself does not depend on liveness.
        val registry = BufferRegistry()
        registry.touch("home.org", BufferView.EDITOR)
        registry.kill("home.org")
        val document = TestDocuments.parse(nestedLines, "home.org")

        val editorTarget = OccurNavigation.jumpTarget(snapshot(BufferView.EDITOR), 4, null)
        val outlineTarget = OccurNavigation.jumpTarget(snapshot(BufferView.OUTLINE), 4, document)

        assertEquals(Screen.Editor("home.org", initialStartLine = 4), editorTarget)
        assertEquals(Screen.Outline("home.org", initialStartLine = 3, initialFocus = false), outlineTarget)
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

    private val occurEntry = BufferEntry(BufferListModel.OCCUR_PATH, BufferView.OUTLINE)

    @Test
    fun switchTo_occurFromOutline_replacesTheTop() {
        val state = NavState.of(Screen.Agenda).push(Screen.Outline("home.org"))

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

        val switched = BufferNavigation.switchTo(state, BufferEntry("home.org", BufferView.OUTLINE))

        assertEquals(2, switched.size)
        assertEquals(Screen.Outline("home.org"), switched.top)
        assertEquals(Screen.Agenda, switched.stack.first())
    }

    @Test
    fun afterKill_occurOnTop_popsToPreviousScreen() {
        val state = NavState.of(Screen.Agenda)
            .push(Screen.Outline("home.org"))
            .push(Screen.Occur)

        val after = BufferNavigation.afterKill(state, BufferListModel.OCCUR_PATH, emptyList(), HomeScreen.AGENDA)

        assertEquals(Screen.Outline("home.org"), after.top)
        assertEquals(2, after.size)
    }

    @Test
    fun afterKill_occurNotOnTop_keepsTheStack() {
        val state = NavState.of(Screen.Agenda)
            .push(Screen.Occur)
            .push(Screen.Outline("home.org"))

        val after = BufferNavigation.afterKill(state, BufferListModel.OCCUR_PATH, emptyList(), HomeScreen.AGENDA)

        assertEquals(state, after)
    }
}