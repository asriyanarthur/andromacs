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

    private fun styles(
        text: String,
        todoKeywords: TodoKeywordSet = TodoKeywordSet.DEFAULT,
        length: Int = text.length,
    ) = transformation(OrgFaceScanner.scanBlock(text.lines(), todoKeywords)).stylesFor(length)

    private fun transformation(
        spans: List<OrgFaceSpan>,
        findRanges: List<IntRange> = emptyList(),
        currentRange: IntRange? = null,
        replaceRange: IntRange? = null,
    ) = EditorOutputTransformation(spans, faces, findStyle, currentStyle, findRanges, currentRange, replaceRange)

    @Test
    fun `heading and todo keyword carry palette styles`() {
        val text = "* TODO Task"
        val spans = OrgFaceScanner.scanBlock(text.lines(), TodoKeywordSet.DEFAULT)
        val styled = transformation(spans).stylesFor(text.length)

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
    fun `empty spans leave the text untouched`() {
        assertTrue(transformation(emptyList()).stylesFor(37).isEmpty())
    }

    @Test
    fun `empty text yields no styles`() {
        val text = "* TODO Task"
        assertTrue(styles(text, length = 0).isEmpty())
    }

    @Test
    fun `stale spans outside the text are clipped`() {
        val text = "* TODO Task"
        val stale = listOf(
            OrgFaceSpan(0, 1, OrgFace.HEADING, 1),
            OrgFaceSpan(text.length - 1, text.length + 50, OrgFace.BOLD),
        )
        val styled = transformation(stale).stylesFor(text.length)
        assertEquals(
            listOf(
                HighlightStyle(faces.spanStyle(OrgFace.HEADING, 1), 0, 1),
                HighlightStyle(faces.spanStyle(OrgFace.BOLD), text.length - 1, text.length),
            ),
            styled,
        )
    }

    @Test
    fun `spans of a previous longer window are clipped away, never thrown`() {
        // T-179: a window shift swaps the field text while the *previous* span
        // list may still be painted for one debounce. All its ranges are keys
        // of another window, so they must be dropped by the clipping.
        val stale = (1..50).map { "* TODO Task $it :work:" }.let { lines ->
            OrgFaceScanner.scanBlock(lines, TodoKeywordSet.DEFAULT)
        }
        val text = "* TODO"
        val styled = transformation(stale).stylesFor(text.length)
        assertTrue(styled.all { it.start in 0..text.length })
        assertTrue(styled.all { it.end in 0..text.length })
    }

    @Test
    fun `find matches are painted over the faces, the current one last`() {
        val text = "* TODO Task"
        val styled = transformation(
            spans = emptyList(),
            findRanges = listOf(2..3, 5..6),
            currentRange = 5..6,
        ).stylesFor(text.length)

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
            spans = emptyList(),
            findRanges = listOf(0..1),
            replaceRange = 2..4,
        ).stylesFor(text.length)
        assertEquals(
            listOf(HighlightStyle(findStyle, 0, 2), HighlightStyle(currentStyle, 2, 5)),
            styled,
        )
    }

    @Test
    fun `a match outside the text is dropped and one crossing the end is clipped`() {
        val styled = transformation(
            spans = emptyList(),
            findRanges = listOf(10..12, 2..9),
        ).stylesFor(5)
        assertEquals(listOf(HighlightStyle(findStyle, 2, 5)), styled)
    }

    @Test
    fun `highlight guard disables windows above 20 000 lines`() {
        assertEquals(20_000, EditorOutputTransformation.MAX_HIGHLIGHT_LINES)
        assertTrue(EditorOutputTransformation.isHighlightable(400))
        assertTrue(EditorOutputTransformation.isHighlightable(20_000))
        assertFalse(EditorOutputTransformation.isHighlightable(20_001))
    }

    @Test
    fun `transformation is stable for an unchanged span list`() {
        val text = "* TODO Task"
        val spans = OrgFaceScanner.scanBlock(text.lines(), TodoKeywordSet.DEFAULT)
        val first = transformation(spans)
        val second = transformation(spans.toList())
        assertEquals(first, second)
        assertEquals(first.hashCode(), second.hashCode())
    }
}
