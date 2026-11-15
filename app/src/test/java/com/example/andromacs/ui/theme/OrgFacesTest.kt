package com.example.andromacs.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import com.example.andromacs.core.parser.OrgFace
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

/**
 * Palette invariants of S-030 §5.5 (T-168): the style mapping covers every
 * face in both themes and the control colours match the table one-to-one.
 */
class OrgFacesTest {

    private val palettes = listOf(
        "light" to LightOrgFaces,
        "dark" to DarkOrgFaces,
    )

    @Test
    fun `spanStyle never throws for any face in either theme`() {
        for ((name, faces) in palettes) {
            for (face in OrgFace.entries) {
                for (level in listOf(-5, 0, 1, 4, 8, 9, 42)) {
                    val style = faces.spanStyle(face, level)
                    assertNotNull("$name/$face/level=$level", style)
                }
            }
        }
    }

    @Test
    fun `headingLevels carries exactly eight colours`() {
        assertEquals(8, LightOrgFaces.headingLevels.size)
        assertEquals(8, DarkOrgFaces.headingLevels.size)
        assertEquals(OrgFaces.HEADING_LEVEL_COUNT, LightOrgFaces.headingLevels.size)
    }

    @Test
    fun `heading style follows the level colour and is bold`() {
        for ((name, faces) in palettes) {
            val seen = mutableListOf<Color>()
            for (level in 1..8) {
                val style = faces.spanStyle(OrgFace.HEADING, level)
                assertEquals("$name/level=$level", faces.headingLevels[level - 1], style.color)
                assertEquals(FontWeight.Bold, style.fontWeight)
                seen += style.color
            }
            assertEquals("$name: level colours must be distinct", 8, seen.toSet().size)
            // Levels outside 1..8 are clamped, not thrown (S-030 §8).
            assertEquals(faces.headingLevels[0], faces.spanStyle(OrgFace.HEADING, 0).color)
            assertEquals(faces.headingLevels[7], faces.spanStyle(OrgFace.HEADING, 99).color)
        }
    }

    @Test
    fun `control colours match the S-030 table`() {
        assertEquals(Color(0xFFFF0000), LightOrgFaces.todoKeyword)
        assertEquals(Color(0xFF7EE787), DarkOrgFaces.doneKeyword)
        assertEquals(Color(0xFF228B22), LightOrgFaces.doneKeyword)
        assertEquals(Color(0xFFFF6B6B), DarkOrgFaces.todoKeyword)
        assertEquals(Color(0xFF6B8E23), LightOrgFaces.headlineDone)
        assertEquals(Color(0xFF98C379), DarkOrgFaces.headlineDone)
        assertEquals(Color(0xFF0000CC), LightOrgFaces.headingLevels[0])
        assertEquals(Color(0xFF79A8FF), DarkOrgFaces.headingLevels[0])
        assertArrayEquals(
            arrayOf(
                Color(0xFF0000CC), Color(0xFFA0522D), Color(0xFF7D26CD), Color(0xFFB22222),
                Color(0xFF228B22), Color(0xFF8B4513), Color(0xFF556B2F), Color(0xFF2F4F4F),
            ),
            LightOrgFaces.headingLevels.toTypedArray(),
        )
        assertArrayEquals(
            arrayOf(
                Color(0xFF79A8FF), Color(0xFFE0A878), Color(0xFFC792EA), Color(0xFFFF7B72),
                Color(0xFF7EE787), Color(0xFFD2A477), Color(0xFFA3B95F), Color(0xFF8FB8B8),
            ),
            DarkOrgFaces.headingLevels.toTypedArray(),
        )
        assertEquals(Color(0xFFF0F0F0), LightOrgFaces.blockBodyBackground)
        assertEquals(Color(0xFF26262C), DarkOrgFaces.blockBodyBackground)
        assertEquals(Color(0xFFA31515), LightOrgFaces.timestamp)
        assertEquals(Color(0xFFE3B341), DarkOrgFaces.timestamp)
    }

    @Test
    fun `keyword faces are bold and coloured`() {
        for ((name, faces) in palettes) {
            for (face in listOf(OrgFace.TODO_KEYWORD, OrgFace.DONE_KEYWORD, OrgFace.WARNING)) {
                assertEquals("$name/$face", FontWeight.Bold, faces.spanStyle(face).fontWeight)
            }
        }
    }

    @Test
    fun `inheriting faces leave the colour unspecified`() {
        for ((name, faces) in palettes) {
            for (face in listOf(
                OrgFace.TAGS,
                OrgFace.LIST_BULLET,
                OrgFace.PRIORITY,
                OrgFace.BOLD,
                OrgFace.ITALIC,
                OrgFace.UNDERLINE,
            )) {
                assertEquals(
                    "$name/$face inherits fg",
                    Color.Unspecified,
                    faces.spanStyle(face).color,
                )
            }
            assertEquals(
                "$name/strike colour",
                Color(0xFF808080),
                faces.spanStyle(OrgFace.STRIKE).color,
            )
            assertEquals(
                "$name/strike decoration",
                TextDecoration.LineThrough,
                faces.spanStyle(OrgFace.STRIKE).textDecoration,
            )
        }
    }

    @Test
    fun `timestamp and link are underlined`() {
        for ((name, faces) in palettes) {
            for (face in listOf(OrgFace.TIMESTAMP, OrgFace.LINK)) {
                assertEquals(
                    "$name/$face",
                    TextDecoration.Underline,
                    faces.spanStyle(face).textDecoration,
                )
            }
        }
    }

    @Test
    fun `table face has the org-table colour and no decorations`() {
        assertEquals(Color(0xFF0000CD), LightOrgFaces.table)
        assertEquals(Color(0xFF87CEFA), DarkOrgFaces.table)
        for ((name, faces) in palettes) {
            val style = faces.spanStyle(OrgFace.TABLE)
            assertEquals("$name/table colour", faces.table, style.color)
            assertEquals("$name/table weight", null, style.fontWeight)
            assertEquals("$name/table style", null, style.fontStyle)
            assertEquals("$name/table decoration", null, style.textDecoration)
        }
        assertEquals(
            LightOrgFaces.table,
            OrgFaces.light(onSurface = Color(0xFF123456)).spanStyle(OrgFace.TABLE).color,
        )
        assertEquals(
            DarkOrgFaces.table,
            OrgFaces.dark(onSurface = Color(0xFF123456)).spanStyle(OrgFace.TABLE).color,
        )
    }

    @Test
    fun `agenda structure takes the onSurface colour`() {
        val onSurface = Color(0xFF123456)
        assertEquals(
            onSurface,
            OrgFaces.light(onSurface = onSurface).spanStyle(OrgFace.AGENDA_STRUCTURE).color,
        )
        assertEquals(
            onSurface,
            OrgFaces.dark(onSurface = onSurface).spanStyle(OrgFace.AGENDA_STRUCTURE).color,
        )
        assertEquals(
            FontWeight.Bold,
            LightOrgFaces.spanStyle(OrgFace.AGENDA_STRUCTURE).fontWeight,
        )
    }
}
