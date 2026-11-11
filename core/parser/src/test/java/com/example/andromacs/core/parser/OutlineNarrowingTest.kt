package com.example.andromacs.core.parser

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Pure narrowing/focus tests (S-012 FR-1…FR-5, T-069).
 *
 * The synthetic tree mirrors the criteria of all groups:
 *
 * ```
 * * TODO Alpha [#A] :home:
 * ** DONE Beta :work:
 * *** TODO Gamma :home:urgent:
 * ** Alpha child
 * * NEXT Delta [#B] :work:
 * ** WAITING Epsilon :home:
 * ```
 */
class OutlineNarrowingTest {

    private val document by lazy {
        TestDocuments.parse(
            listOf(
                "* TODO Alpha [#A] :home:",
                "** DONE Beta :work:",
                "*** TODO Gamma :home:urgent:",
                "** Alpha child",
                "* NEXT Delta [#B] :work:",
                "** WAITING Epsilon :home:",
            ),
        )
    }

    // --- filter ---------------------------------------------------------

    @Test
    fun `empty filter is inactive and matches everything`() {
        val filter = OutlineFilter()

        assertFalse(filter.isActive)
        assertTrue(document.flat().all(filter::matches))
    }

    @Test
    fun `blank text does not activate the filter`() {
        val filter = OutlineFilter(text = "   ")

        assertFalse(filter.isActive)
        assertTrue(document.flat().all(filter::matches))
    }

    @Test
    fun `todo keywords are OR-ed and matched exactly`() {
        val filter = OutlineFilter(todoKeywords = setOf("TODO", "NEXT"))

        assertTrue(filter.isActive)
        assertTrue(filter.matches(headline("Alpha")))
        assertTrue(filter.matches(headline("Gamma")))
        assertTrue(filter.matches(headline("Delta")))
        assertFalse(filter.matches(headline("Beta")), "DONE is not in the set")
        assertFalse(filter.matches(headline("Epsilon")), "WAITING is not in the set")
        assertFalse(filter.matches(headline("Alpha child")), "no TODO keyword")
    }

    @Test
    fun `tags are OR-ed and any headline tag matches`() {
        val filter = OutlineFilter(tags = setOf("work", "urgent"))

        assertTrue(filter.matches(headline("Beta")))
        assertTrue(filter.matches(headline("Gamma")), "second tag matches")
        assertTrue(filter.matches(headline("Delta")))
        assertFalse(filter.matches(headline("Alpha")), "only :home:")
        assertFalse(filter.matches(headline("Epsilon")))
    }

    @Test
    fun `priority is matched exactly`() {
        val filter = OutlineFilter(priority = 'A')

        assertTrue(filter.matches(headline("Alpha")))
        assertFalse(filter.matches(headline("Delta")), "priority B")
        assertFalse(filter.matches(headline("Gamma")), "no priority")
        assertFalse(OutlineFilter(priority = 'a').matches(headline("Alpha")), "case-sensitive")
    }

    @Test
    fun `text is a case-insensitive substring of the title`() {
        val filter = OutlineFilter(text = "ALPHA")

        assertTrue(filter.matches(headline("Alpha")))
        assertTrue(filter.matches(headline("Alpha child")))
        assertFalse(filter.matches(headline("Gamma")))
    }

    @Test
    fun `criteria groups are AND-ed`() {
        val filter = OutlineFilter(
            todoKeywords = setOf("TODO"),
            tags = setOf("home"),
            priority = 'A',
            text = "alph",
        )

        assertTrue(filter.matches(headline("Alpha")))
        assertFalse(filter.matches(headline("Gamma")), "TODO+home but no priority")
        assertFalse(filter.matches(headline("Delta")), "another keyword, tag and priority")
    }

    // --- prune ----------------------------------------------------------

    @Test
    fun `prune keeps matches and their ancestors, hides other branches`() {
        val narrowed = OutlineNarrowing(
            filter = OutlineFilter(todoKeywords = setOf("TODO")),
        ).narrow(document.roots)

        assertEquals(listOf("Alpha"), narrowed.map { it.title })
        assertEquals(listOf("Beta"), narrowed.single().children.map { it.title })
        assertEquals(
            listOf("Gamma"),
            narrowed.single().children.single().children.map { it.title },
        )
    }

    @Test
    fun `non-matching descendants of a matching node are hidden`() {
        val narrowed = OutlineNarrowing(
            filter = OutlineFilter(priority = 'A'),
        ).narrow(document.roots)

        assertEquals(listOf("Alpha"), narrowed.map { it.title })
        assertTrue(narrowed.single().children.isEmpty(), "Beta/Gamma do not match priority A")
    }

    @Test
    fun `no matches produce an empty outline`() {
        val narrowed = OutlineNarrowing(
            filter = OutlineFilter(todoKeywords = setOf("CANCELLED")),
        ).narrow(document.roots)

        assertTrue(narrowed.isEmpty())
    }

    @Test
    fun `inactive filter keeps the whole tree including children`() {
        val narrowed = OutlineNarrowing().narrow(document.roots)

        assertEquals(document.roots, narrowed)
        assertEquals(2, narrowed.first().children.size)
    }

    @Test
    fun `narrowing does not mutate the source tree`() {
        OutlineNarrowing(filter = OutlineFilter(priority = 'A')).narrow(document.roots)

        assertEquals(
            listOf("Beta", "Alpha child"),
            document.roots.first().children.map { it.title },
        )
    }

    // --- focus ----------------------------------------------------------

    @Test
    fun `focus keeps exactly the subtree of the headline`() {
        val beta = headline("Beta")
        val narrowed = OutlineNarrowing(focus = beta.anchor()).narrow(document.roots)

        assertEquals(listOf("Beta"), narrowed.map { it.title })
        assertEquals(listOf("Gamma"), narrowed.single().children.map { it.title })
        assertEquals(beta.startLine, narrowed.single().startLine)
        assertEquals(beta.level, narrowed.single().level)
    }

    @Test
    fun `unresolvable anchor leaves the tree unchanged`() {
        val narrowed = OutlineNarrowing(
            focus = OutlineFocus(title = "Missing", level = 2, startLine = 999),
        ).narrow(document.roots)

        assertEquals(document.roots, narrowed)
    }

    @Test
    fun `focus on the only root shows the whole file`() {
        val single = TestDocuments.parse(listOf("* Root", "** Child"))
        val narrowed = OutlineNarrowing(
            focus = OutlineFocus(title = "Root", level = 1, startLine = 0),
        ).narrow(single.roots)

        assertEquals(single.roots, narrowed)
    }

    @Test
    fun `focus and filter combine inside the focused subtree`() {
        val alpha = headline("Alpha")
        val narrowed = OutlineNarrowing(
            filter = OutlineFilter(text = "gamma"),
            focus = alpha.anchor(),
        ).narrow(document.roots)

        assertEquals(listOf("Alpha"), narrowed.map { it.title })
        assertEquals(listOf("Beta"), narrowed.single().children.map { it.title })
        assertEquals(
            listOf("Gamma"),
            narrowed.single().children.single().children.map { it.title },
        )
        assertTrue(narrowed.none { it.title == "Delta" }, "outside the focus")
    }

    @Test
    fun `filter inside a focused subtree may produce an empty result`() {
        val delta = headline("Delta")
        val narrowed = OutlineNarrowing(
            filter = OutlineFilter(todoKeywords = setOf("TODO")),
            focus = delta.anchor(),
        ).narrow(document.roots)

        assertTrue(narrowed.isEmpty())
    }

    // --- anchor resolution (T-100, S-017 FR-2) --------------------------

    @Test
    fun `anchor resolves to the exact line when line and identity match`() {
        val beta = headline("Beta")

        assertEquals(beta, resolveFocus(document.roots, beta.anchor()))
    }

    @Test
    fun `anchor resolves by title and level after lines shifted`() {
        val beta = headline("Beta")
        val shifted = OutlineFocus(title = "Beta", level = 2, startLine = 999)

        assertEquals(beta, resolveFocus(document.roots, shifted))
    }

    @Test
    fun `anchor picks the closest of identical headlines`() {
        val duplicate = TestDocuments.parse(
            listOf(
                "* Repeat",
                "** A",
                "* Other",
                "** B",
                "* Repeat",
                "** C",
            ),
        )
        val shifted = OutlineFocus(title = "Repeat", level = 1, startLine = 3)

        val resolved = resolveFocus(duplicate.roots, shifted)

        assertEquals(4, resolved?.startLine, "the second Repeat is closer to the hint")
    }

    @Test
    fun `equal distance keeps the first headline in tree order`() {
        val duplicate = TestDocuments.parse(
            listOf(
                "* Repeat",
                "* Other",
                "* Repeat",
            ),
        )
        val tie = OutlineFocus(title = "Repeat", level = 1, startLine = 1)

        assertEquals(0, resolveFocus(duplicate.roots, tie)?.startLine)
    }

    @Test
    fun `anchor does not resolve when no headline has that identity`() {
        assertEquals(
            null,
            resolveFocus(document.roots, OutlineFocus(title = "Missing", level = 2, startLine = 1)),
        )
        assertEquals(
            null,
            resolveFocus(document.roots, OutlineFocus(title = "Beta", level = 1, startLine = 1)),
            "a different level is not the same headline",
        )
    }

    @Test
    fun `narrow re-resolves a shifted anchor to the same subtree`() {
        val beta = headline("Beta")
        val shifted = OutlineFocus(title = "Beta", level = 2, startLine = 999)

        val narrowed = OutlineNarrowing(focus = shifted).narrow(document.roots)

        assertEquals(listOf("Beta"), narrowed.map { it.title })
        assertEquals(listOf("Gamma"), narrowed.single().children.map { it.title })
        assertEquals(beta.startLine, narrowed.single().startLine)
    }

    // --- fixtures -------------------------------------------------------

    @Test
    fun `focus on a nested fixture headline keeps its whole subtree`() {
        val nested = parseFixture("nested.org")
        val level2 = nested.flat().first { it.title == "Level 2" }
        val narrowed = OutlineNarrowing(focus = level2.anchor()).narrow(nested.roots)

        assertEquals(listOf("Level 2"), narrowed.map { it.title })
        assertEquals(8, narrowed.flat().size, "the fixture subtree has 8 headlines")
        assertEquals("Level 3", narrowed.single().children.first().title)
    }

    @Test
    fun `tag filter on the todo fixture keeps the matching chain`() {
        val todo = parseFixture("todo.org")
        val narrowed = OutlineNarrowing(
            filter = OutlineFilter(tags = setOf("work")),
        ).narrow(todo.roots)

        assertEquals(listOf("Write project report"), narrowed.map { it.title })
        assertEquals(
            listOf("Write project report", "Review by colleague", "First draft"),
            narrowed.flat().map { it.title },
        )
    }

    // --- helpers --------------------------------------------------------

    @Test
    fun `isActive reflects filter and focus`() {
        assertFalse(OutlineNarrowing().isActive)
        assertFalse(OutlineNarrowing().focused)
        assertTrue(OutlineNarrowing(filter = OutlineFilter(tags = setOf("work"))).isActive)
        assertTrue(OutlineNarrowing(focus = document.roots.first().anchor()).isActive)
        assertTrue(OutlineNarrowing(focus = document.roots.first().anchor()).focused)
    }

    private fun headline(title: String): Headline =
        document.flat().first { headline -> headline.title == title }

    private fun Headline.anchor(): OutlineFocus =
        OutlineFocus(title = title, level = level, startLine = startLine)

    private fun parseFixture(name: String): OrgDocument =
        TestDocuments.parseFixture(name)

    private fun OrgDocument.flat(): List<Headline> = roots.flat()

    private fun List<Headline>.flat(): List<Headline> = flatMap { it.flat() }

    private fun Headline.flat(): List<Headline> = listOf(this) + children.flat()
}
