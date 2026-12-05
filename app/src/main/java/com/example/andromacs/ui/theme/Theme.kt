package com.example.andromacs.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import com.example.andromacs.core.settings.FontSize

private val LightColors = lightColorScheme()
private val DarkColors = darkColorScheme()

/**
 * Minimal Material 3 theme for andromacs (S-001). Will grow as design
 * decisions land (docs/10-ui-flows.md).
 *
 * Also provides the org faces palette (S-030 §5.2 FR-B1, T-168): the palette
 * follows `darkTheme`, and its `AGENDA_STRUCTURE` colour is the theme's own
 * `onSurface` (S-030 §5.5).
 *
 * [fontSize] (S-043 FR-1, T-251) scales the whole M3 typography; the default
 * [FontSize.M] keeps the current look 1:1. The caller (MainActivity) collects
 * the persisted setting, so a change applies to every screen immediately.
 *
 * The whole interface is monospaced (S-056, T-306): the bundled Roboto Mono
 * family (ADR-0021) is laid over every M3 style **after** the size scale, so
 * `FontSize` keeps working and M3 components inherit the family too. Glyphs
 * missing from the bundled font (the text-drawn icons) are kept on the system
 * family at their call sites (S-056 FR-2), not here.
 */
@Composable
fun AndromacsTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    fontSize: FontSize = FontSize.M,
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) DarkColors else LightColors
    val orgFaces = if (darkTheme) {
        OrgFaces.dark(onSurface = colorScheme.onSurface)
    } else {
        OrgFaces.light(onSurface = colorScheme.onSurface)
    }
    val typography = remember(fontSize) {
        scaledTypography(base = Typography(), scale = fontSize.scale)
            .withFamily(AppMono)
    }

    CompositionLocalProvider(LocalOrgFaces provides orgFaces) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            content = content,
        )
    }
}
