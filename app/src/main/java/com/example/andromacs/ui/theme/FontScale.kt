package com.example.andromacs.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp

/**
 * Pure typography scale (S-043 FR-1, T-251): multiplies the `fontSize` and
 * `lineHeight` of every Material 3 style by [scale]. Extracted from the
 * composable theme so the scale is provable on the JVM (AC-1: scale 1.0
 * reproduces the base typography 1:1).
 *
 * Only sp units are scaled; unspecified sizes stay unspecified (they resolve
 * from the parent style at render time) and non-size attributes — font
 * family, weight, letter spacing, platform style — are preserved untouched.
 * [com.example.andromacs.core.settings.FontSize.M] uses scale 1.0, so the
 * default look does not change.
 */
fun scaledTypography(base: Typography, scale: Float): Typography = Typography(
    displayLarge = base.displayLarge.scaled(scale),
    displayMedium = base.displayMedium.scaled(scale),
    displaySmall = base.displaySmall.scaled(scale),
    headlineLarge = base.headlineLarge.scaled(scale),
    headlineMedium = base.headlineMedium.scaled(scale),
    headlineSmall = base.headlineSmall.scaled(scale),
    titleLarge = base.titleLarge.scaled(scale),
    titleMedium = base.titleMedium.scaled(scale),
    titleSmall = base.titleSmall.scaled(scale),
    bodyLarge = base.bodyLarge.scaled(scale),
    bodyMedium = base.bodyMedium.scaled(scale),
    bodySmall = base.bodySmall.scaled(scale),
    labelLarge = base.labelLarge.scaled(scale),
    labelMedium = base.labelMedium.scaled(scale),
    labelSmall = base.labelSmall.scaled(scale),
)

/** Scales the sp-based size attributes of one style; other attributes stay. */
fun TextStyle.scaled(scale: Float): TextStyle = copy(
    fontSize = fontSize.scaledSp(scale),
    lineHeight = lineHeight.scaledSp(scale),
)

private fun TextUnit.scaledSp(scale: Float): TextUnit =
    if (isSpecified && type == TextUnitType.Sp) (value * scale).sp else this