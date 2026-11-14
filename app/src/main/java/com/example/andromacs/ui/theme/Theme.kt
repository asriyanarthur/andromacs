package com.example.andromacs.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider

private val LightColors = lightColorScheme()
private val DarkColors = darkColorScheme()

/**
 * Minimal Material 3 theme for andromacs (S-001). Will grow as design
 * decisions land (docs/10-ui-flows.md).
 *
 * Also provides the org faces palette (S-030 §5.2 FR-B1, T-168): the palette
 * follows `darkTheme`, and its `AGENDA_STRUCTURE` colour is the theme's own
 * `onSurface` (S-030 §5.5).
 */
@Composable
fun AndromacsTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) DarkColors else LightColors
    val orgFaces = if (darkTheme) {
        OrgFaces.dark(onSurface = colorScheme.onSurface)
    } else {
        OrgFaces.light(onSurface = colorScheme.onSurface)
    }

    CompositionLocalProvider(LocalOrgFaces provides orgFaces) {
        MaterialTheme(
            colorScheme = colorScheme,
            content = content,
        )
    }
}
