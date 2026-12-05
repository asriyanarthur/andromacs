package com.example.andromacs.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import com.example.andromacs.core.settings.FontSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM tests of the pure typography scale (S-043 FR-1, T-251, AC-1):
 * M (scale 1.0) reproduces the M3 base 1:1; every other size multiplies the
 * sp-based fontSize/lineHeight of all 15 styles and keeps the rest intact.
 *
 * Typography/TextStyle/TextUnit are plain Kotlin values, so this runs on the
 * JVM without a device (through `:app:testDebugUnitTest`).
 */
class FontScaleTest {

    /** All 15 M3 styles, in the order of the Typography constructor. */
    private fun styles(typography: Typography): List<TextStyle> = listOf(
        typography.displayLarge,
        typography.displayMedium,
        typography.displaySmall,
        typography.headlineLarge,
        typography.headlineMedium,
        typography.headlineSmall,
        typography.titleLarge,
        typography.titleMedium,
        typography.titleSmall,
        typography.bodyLarge,
        typography.bodyMedium,
        typography.bodySmall,
        typography.labelLarge,
        typography.labelMedium,
        typography.labelSmall,
    )

    @Test
    fun `M scale keeps the base typography 1 to 1`() {
        val base = Typography()
        assertEquals(base, scaledTypography(base, FontSize.M.scale))
    }

    @Test
    fun `every style fontSize and lineHeight are multiplied by the scale`() {
        val base = Typography()
        listOf(FontSize.XS, FontSize.S, FontSize.L).forEach { size ->
            val scaled = styles(scaledTypography(base, size.scale))
            styles(base).zip(scaled).forEach { (original, result) ->
                assertEquals(
                    "fontSize of ${original.fontSize} at $size",
                    original.fontSize.value * size.scale,
                    result.fontSize.value,
                    1e-4f,
                )
                assertEquals(
                    "lineHeight of ${original.lineHeight} at $size",
                    original.lineHeight.value * size.scale,
                    result.lineHeight.value,
                    1e-4f,
                )
            }
        }
    }

    @Test
    fun `the M3 base sizes are the expected ones`() {
        // Guards the 1:1 claim against an upstream M3 default change.
        val base = Typography()
        assertEquals(16f, base.bodyLarge.fontSize.value, 0f)
        assertEquals(14f, base.bodyMedium.fontSize.value, 0f)
        assertEquals(12f, base.bodySmall.fontSize.value, 0f)
        assertEquals(14f, base.titleSmall.fontSize.value, 0f)
        assertEquals(22f, base.titleLarge.fontSize.value, 0f)
    }

    @Test
    fun `non-size attributes are preserved`() {
        val base = Typography()
        val scaled = scaledTypography(base, FontSize.XS.scale)
        styles(base).zip(styles(scaled)).forEach { (original, result) ->
            assertEquals(original.fontFamily, result.fontFamily)
            assertEquals(original.fontWeight, result.fontWeight)
            assertEquals(original.fontStyle, result.fontStyle)
            assertEquals(original.letterSpacing, result.letterSpacing)
            assertEquals(original.textAlign, result.textAlign)
            assertEquals(original.platformStyle, result.platformStyle)
        }
    }

    @Test
    fun `unspecified lineHeight stays unspecified and custom styles scale`() {
        val custom = Typography(
            bodyLarge = TextStyle(
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
                lineHeight = TextUnit.Unspecified,
            ),
        )
        val scaled = scaledTypography(custom, FontSize.L.scale).bodyLarge
        assertEquals(24f, scaled.fontSize.value, 1e-4f)
        assertTrue(!scaled.lineHeight.isSpecified)
        assertEquals(FontFamily.Monospace, scaled.fontFamily)
        assertEquals(FontWeight.Bold, scaled.fontWeight)
    }

    // ------------------------------------------------------------------
    // withFamily (S-056 FR-1, T-306)
    // ------------------------------------------------------------------

    @Test
    fun `withFamily sets the family on every one of the 15 styles`() {
        val result = styles(Typography().withFamily(AppMono))

        assertEquals(15, result.size)
        result.forEach { style ->
            assertEquals(AppMono, style.fontFamily)
        }
    }

    @Test
    fun `withFamily keeps sizes weights and spacing of every style`() {
        val base = Typography()
        val result = styles(base.withFamily(AppMono))
        styles(base).zip(result).forEach { (original, replaced) ->
            assertEquals(original.fontSize, replaced.fontSize)
            assertEquals(original.lineHeight, replaced.lineHeight)
            assertEquals(original.fontWeight, replaced.fontWeight)
            assertEquals(original.fontStyle, replaced.fontStyle)
            assertEquals(original.letterSpacing, replaced.letterSpacing)
        }
    }

    /** The theme's order of operations: scale first, family second. */
    @Test
    fun `scaling before withFamily keeps both the size and the family`() {
        listOf(FontSize.XS, FontSize.M, FontSize.L).forEach { size ->
            val themed = scaledTypography(Typography(), size.scale).withFamily(AppMono)

            styles(themed).zip(styles(Typography())).forEach { (result, original) ->
                assertEquals(AppMono, result.fontFamily)
                assertEquals(
                    "bodyLarge size at $size",
                    16f * size.scale,
                    themed.bodyLarge.fontSize.value,
                    1e-4f,
                )
                assertEquals(original.fontWeight, result.fontWeight)
            }
        }
    }
}