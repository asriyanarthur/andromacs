package com.example.andromacs.feature.editor

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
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
 * Contract of the editor highlight (S-030 FR-C1/FR-C3/FR-C4, T-170): the
 * transformation only paints faces — the text, its length and every offset stay
 * exactly as they were, and the styles come from the palette without a font
 * size or family.
 */
class OrgHighlightTransformationTest {

    private val faces = LightOrgFaces

    private fun transform(
        text: String,
        todoKeywords: TodoKeywordSet = TodoKeywordSet.DEFAULT,
    ) = OrgHighlightTransformation(
        spans = OrgFaceScanner.scanBlock(text.lines(), todoKeywords),
        faces = faces,
    ).filter(AnnotatedString(text))

    @Test
    fun `text length is unchanged`() {
        val text = "* TODO Task :work:\nSCHEDULED: <2026-11-14 Sat>\n- item with *bold*"
        val transformed = transform(text)
        assertEquals(text, transformed.text.text)
        assertEquals(text.length, transformed.text.length)
    }

    @Test
    fun `offset mapping is identity on control offsets`() {
        val text = "* TODO Task\nbody =verb="
        val transformed = transform(text)
        assertEquals(OffsetMapping.Identity, transformed.offsetMapping)
        for (offset in listOf(0, 1, 5, text.indexOf('\n'), text.length / 2, text.length)) {
            assertEquals(
                "original->transformed at $offset",
                offset,
                transformed.offsetMapping.originalToTransformed(offset),
            )
            assertEquals(
                "transformed->original at $offset",
                offset,
                transformed.offsetMapping.transformedToOriginal(offset),
            )
        }
    }

    @Test
    fun `heading and todo keyword carry palette styles`() {
        val text = "* TODO Task"
        val spans = OrgFaceScanner.scanBlock(text.lines(), TodoKeywordSet.DEFAULT)
        val annotated = OrgHighlightTransformation(spans, faces).filter(AnnotatedString(text)).text

        val heading = spans.first { it.face == OrgFace.HEADING }
        val todo = spans.first { it.face == OrgFace.TODO_KEYWORD }

        assertTrue(
            "HEADING style is applied",
            annotated.spanStyles.any {
                it.start == heading.start && it.end == heading.end &&
                    it.item == faces.spanStyle(OrgFace.HEADING, heading.level) &&
                    it.item.fontWeight == FontWeight.Bold &&
                    it.item.color == faces.headingLevels[0]
            },
        )
        assertTrue(
            "TODO_KEYWORD style is applied",
            annotated.spanStyles.any {
                it.start == todo.start && it.end == todo.end &&
                    it.item == faces.spanStyle(OrgFace.TODO_KEYWORD) &&
                    it.item.color == faces.todoKeyword
            },
        )
    }

    @Test
    fun `no span style carries a font size or family`() {
        val text = "* TODO Task :work:\n#+BEGIN_SRC kotlin\nfun main() {}\n#+END_SRC\n*bold* =v="
        val annotated = transform(text).text
        assertTrue(annotated.spanStyles.isNotEmpty())
        for (range in annotated.spanStyles) {
            assertEquals("fontSize at ${range.start}", TextUnit.Unspecified, range.item.fontSize)
            assertNull("fontFamily at ${range.start}", range.item.fontFamily)
        }
    }

    @Test
    fun `empty spans leave the text untouched`() {
        val text = "plain text with *bold* and =verb="
        val transformed = OrgHighlightTransformation(emptyList(), faces).filter(AnnotatedString(text))
        assertEquals(text, transformed.text.text)
        assertTrue(transformed.text.spanStyles.isEmpty())
        assertEquals(OffsetMapping.Identity, transformed.offsetMapping)
    }

    @Test
    fun `empty text yields an empty annotated string`() {
        val transformed = OrgHighlightTransformation(emptyList(), faces).filter(AnnotatedString(""))
        assertEquals(0, transformed.text.length)
        assertTrue(transformed.text.spanStyles.isEmpty())
    }

    @Test
    fun `existing annotated spans are preserved`() {
        val text = "* TODO Task"
        val input = AnnotatedString(
            text = text,
            spanStyles = listOf(AnnotatedString.Range(SpanStyle(fontWeight = FontWeight.Bold), 2, 6)),
        )
        val spans = OrgFaceScanner.scanBlock(text.lines(), TodoKeywordSet.DEFAULT)
        val transformed = OrgHighlightTransformation(spans, faces).filter(input)
        assertEquals(text, transformed.text.text)
        assertTrue(
            transformed.text.spanStyles.any { it.start == 2 && it.end == 6 },
        )
    }

    @Test
    fun `stale spans outside the text are clipped`() {
        val text = "* TODO Task"
        val stale = listOf(
            OrgFaceSpan(0, 1, OrgFace.HEADING, 1),
            OrgFaceSpan(text.length - 1, text.length + 50, OrgFace.BOLD),
        )
        val transformed = OrgHighlightTransformation(stale, faces).filter(AnnotatedString(text))
        assertEquals(text, transformed.text.text)
        assertTrue(transformed.text.spanStyles.all { it.end <= text.length })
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
        val transformed = OrgHighlightTransformation(stale, faces).filter(AnnotatedString(text))
        assertEquals(text, transformed.text.text)
        assertEquals(text.length, transformed.text.length)
        assertTrue(transformed.text.spanStyles.all { it.start in 0..text.length })
        assertTrue(transformed.text.spanStyles.all { it.end in 0..text.length })
        assertEquals(OffsetMapping.Identity, transformed.offsetMapping)
    }

    @Test
    fun `highlight guard disables windows above 20 000 lines`() {
        assertEquals(20_000, OrgHighlightTransformation.MAX_HIGHLIGHT_LINES)
        assertTrue(OrgHighlightTransformation.isHighlightable(400))
        assertTrue(OrgHighlightTransformation.isHighlightable(20_000))
        assertFalse(OrgHighlightTransformation.isHighlightable(20_001))
    }

    @Test
    fun `transformation is stable for an unchanged span list`() {
        val text = "* TODO Task"
        val spans = OrgFaceScanner.scanBlock(text.lines(), TodoKeywordSet.DEFAULT)
        val first = OrgHighlightTransformation(spans, faces)
        val second = OrgHighlightTransformation(spans.toList(), faces)
        assertEquals(first, second)
        assertEquals(first.hashCode(), second.hashCode())
    }
}
