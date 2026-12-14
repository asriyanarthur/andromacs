package com.example.andromacs.feature.editor

import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import com.example.andromacs.core.parser.OrgFace
import com.example.andromacs.core.parser.OrgFaceScanner
import com.example.andromacs.core.parser.OrgFaceSpan
import com.example.andromacs.core.parser.TodoKeywordSet
import com.example.andromacs.ui.theme.LightOrgFaces
import com.example.andromacs.ui.theme.spanStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Contract of the editor highlight (S-030 FR-C1/FR-C3/FR-C4, T-170; the find
 * and replace layers — S-043 FR-5, S-044 FR-R1): the transformation only adds
 * styles — every range stays inside the text and no offset moves — and the
 * styles come from the palette without a font size or family.
 *
 * The styles are checked through [EditorOutputTransformation.stylesFor]: the
 * field buffer an `OutputTransformation` paints on cannot be created on a
 * plain JVM; the transformation itself does nothing but add them.
 */
class EditorOutputTransformationTest {

    private val faces = LightOrgFaces
    private val findStyle = SpanStyle(background = androidx.compose.ui.graphics.Color.Red)
    private val currentStyle = SpanStyle(background = androidx.compose.ui.graphics.Color.Blue)

    /** The styles of [text] with the faces the block scan finds in it. */
    private fun styles(
        text: String,
        todoKeywords: TodoKeywordSet = TodoKeywordSet.DEFAULT,
        shown: CharSequence = text,
    ) = transformation(blockScanner(todoKeywords)).stylesFor(shown)

    /** Faces of whatever text it is asked about, as the field's scanner does. */
    private fun blockScanner(todoKeywords: TodoKeywordSet = TodoKeywordSet.DEFAULT) =
        FieldFaceScanner { OrgFaceScanner.scanBlock(it.toString().lines(), todoKeywords) }

    private fun transformation(
        faceScanner: FieldFaceScanner?,
        findRanges: List<IntRange> = emptyList(),
        currentRange: IntRange? = null,
        replaceRange: IntRange? = null,
    ) = EditorOutputTransformation(faces, faceScanner, findStyle, currentStyle, findRanges, currentRange, replaceRange)

    @Test
    fun `heading and todo keyword carry palette styles`() {
        val text = "* TODO Task"
        val spans = OrgFaceScanner.scanBlock(text.lines(), TodoKeywordSet.DEFAULT)
        val styled = transformation(blockScanner()).stylesFor(text)

        val heading = spans.first { it.face == OrgFace.HEADING }
        val todo = spans.first { it.face == OrgFace.TODO_KEYWORD }

        assertTrue(
            "HEADING style is applied",
            styled.any {
                it.start == heading.start && it.end == heading.end &&
                    it.style == faces.spanStyle(OrgFace.HEADING, heading.level) &&
                    it.style.fontWeight == FontWeight.Bold &&
                    it.style.color == faces.headingLevels[0]
            },
        )
        assertTrue(
            "TODO_KEYWORD style is applied",
            styled.any {
                it.start == todo.start && it.end == todo.end &&
                    it.style == faces.spanStyle(OrgFace.TODO_KEYWORD) &&
                    it.style.color == faces.todoKeyword
            },
        )
    }

    @Test
    fun `every style lies inside the text`() {
        val text = "* TODO Task :work:\n#+BEGIN_SRC kotlin\nfun main() {}\n#+END_SRC\n*bold* =v="
        val styled = styles(text)
        assertTrue(styled.isNotEmpty())
        for (style in styled) {
            assertTrue("start ${style.start}", style.start in 0..text.length)
            assertTrue("end ${style.end}", style.end in style.start..text.length)
        }
    }

    @Test
    fun `no span style carries a font size or family`() {
        val styled = styles("* TODO Task :work:\n#+BEGIN_SRC kotlin\nfun main() {}\n#+END_SRC\n*bold* =v=")
        assertTrue(styled.isNotEmpty())
        for (item in styled) {
            assertEquals("fontSize at ${item.start}", TextUnit.Unspecified, item.style.fontSize)
            assertNull("fontFamily at ${item.start}", item.style.fontFamily)
        }
    }

    @Test
    fun `without a scanner the text gets no faces`() {
        assertTrue(transformation(null).stylesFor("* TODO Task".repeat(3)).isEmpty())
        assertTrue(transformation(FieldFaceScanner { emptyList() }).stylesFor("* TODO Task").isEmpty())
    }

    @Test
    fun `empty text yields no styles`() {
        assertTrue(styles("").isEmpty())
        assertTrue(transformation(blockScanner()).stylesFor("").isEmpty())
    }

    @Test
    fun `the scanner is asked about the text being laid out, not about an older one`() {
        // T-395: a keystroke changes the text; the faces follow in the same layout.
        var asked: CharSequence? = null
        val scanner = FieldFaceScanner { text ->
            asked = text
            OrgFaceScanner.scanBlock(text.toString().lines(), TodoKeywordSet.DEFAULT)
        }
        val styled = transformation(scanner).stylesFor("* TODO Taskx")

        assertEquals("* TODO Taskx", asked.toString())
        assertEquals(OrgFaceScanner.scanBlock(listOf("* TODO Taskx"), TodoKeywordSet.DEFAULT).size, styled.size)
        assertTrue(styled.any { it.style == faces.spanStyle(OrgFace.TODO_KEYWORD) })
    }

    @Test
    fun `spans outside the text are clipped, never thrown`() {
        // The ranges of a scanner are keys of the text it was asked about; a
        // span past the end of a shorter text is cut, one past its start dropped.
        val text = "* TODO Task"
        val off = FieldFaceScanner {
            listOf(
                OrgFaceSpan(0, 1, OrgFace.HEADING, 1),
                OrgFaceSpan(text.length - 1, text.length + 50, OrgFace.BOLD),
                OrgFaceSpan(text.length + 60, text.length + 70, OrgFace.BOLD),
            )
        }
        assertEquals(
            listOf(
                HighlightStyle(faces.spanStyle(OrgFace.HEADING, 1), 0, 1),
                HighlightStyle(faces.spanStyle(OrgFace.BOLD), text.length - 1, text.length),
            ),
            transformation(off).stylesFor(text),
        )
        assertTrue(transformation(off).stylesFor("").isEmpty())
    }

    @Test
    fun `find matches are painted over the faces, the current one last`() {
        val text = "* TODO Task"
        val styled = transformation(
            faceScanner = null,
            findRanges = listOf(2..3, 5..6),
            currentRange = 5..6,
        ).stylesFor(text)

        assertEquals(
            listOf(
                HighlightStyle(findStyle, 2, 4),
                HighlightStyle(findStyle, 5, 7),
                HighlightStyle(currentStyle, 5, 7),
            ),
            styled,
        )
    }

    @Test
    fun `the replace match is painted with the style of the current match`() {
        val text = "abcdef"
        val styled = transformation(
            faceScanner = null,
            findRanges = listOf(0..1),
            replaceRange = 2..4,
        ).stylesFor(text)
        assertEquals(
            listOf(HighlightStyle(findStyle, 0, 2), HighlightStyle(currentStyle, 2, 5)),
            styled,
        )
    }

    @Test
    fun `a match outside the text is dropped and one crossing the end is clipped`() {
        val styled = transformation(
            faceScanner = null,
            findRanges = listOf(10..12, 2..9),
        ).stylesFor("abcde")
        assertEquals(listOf(HighlightStyle(findStyle, 2, 5)), styled)
    }

    @Test
    fun `nothing to paint is recognised for a plain field with find and replace closed`() {
        val none = FieldFaceScanner { emptyList() }
        assertTrue(EditorOutputTransformation.paintsNothing(null, emptyList(), null, null))
        assertFalse(EditorOutputTransformation.paintsNothing(none, emptyList(), null, null))
        assertFalse(EditorOutputTransformation.paintsNothing(null, listOf(1..2), null, null))
        assertFalse(EditorOutputTransformation.paintsNothing(null, emptyList(), 1..2, null))
        assertFalse(EditorOutputTransformation.paintsNothing(null, emptyList(), null, 1..2))
    }

    @Test
    fun `highlight guard disables windows above 20 000 lines`() {
        assertEquals(20_000, EditorOutputTransformation.MAX_HIGHLIGHT_LINES)
        assertTrue(EditorOutputTransformation.isHighlightable(400))
        assertTrue(EditorOutputTransformation.isHighlightable(20_000))
        assertFalse(EditorOutputTransformation.isHighlightable(20_001))
    }

    @Test
    fun `transformation is stable for the same scanner`() {
        val scanner = blockScanner()
        val first = transformation(scanner)
        val second = transformation(scanner)
        assertEquals(first, second)
        assertEquals(first.hashCode(), second.hashCode())
    }

    @Test
    fun `one band scanner styles the text before and after a keystroke`() {
        // T-395 (AC-6): the scanner does not depend on the text, so the
        // transformation is not rebuilt by a keystroke — the same instance
        // paints the text before it and after it, each with its own faces.
        val band = 0..4
        val scanner = BandFaceScanner(band, TodoKeywordSet.DEFAULT)
        val transformation = transformation(scanner)
        val before = "* TODO Task"
        val after = "* TODO Tasks"
        assertEquals(OrgFaceScanner.scanBlock(listOf(before)).size, transformation.stylesFor(before).size)
        assertEquals(OrgFaceScanner.scanBlock(listOf(after)).size, transformation.stylesFor(after).size)
        assertEquals(transformation, transformation(scanner))
        assertEquals(transformation.hashCode(), transformation(scanner).hashCode())
        assertFalse(EditorOutputTransformation.paintsNothing(scanner, emptyList(), null, null))
    }
}
