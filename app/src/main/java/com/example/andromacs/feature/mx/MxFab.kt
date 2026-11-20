package com.example.andromacs.feature.mx

import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.example.andromacs.R
import com.example.andromacs.ui.theme.AppMono

/**
 * The M-x floating action button (S-038 FR-M1, ред. 2026-11-20, T-230).
 * Replaces the 28 dp `MxHandle` handle strip with the «⌃» glyph (ред. M47,
 * T-227); the swipe-up gesture of the handle is removed (FR-G1 ред.
 * 2026-11-20) — a tap opens the palette.
 *
 * A standard Material3 [FloatingActionButton] (default 56 dp size and
 * `primaryContainer`/`onPrimaryContainer` colours) with the text «M-x»
 * (`labelLarge`, monospace [AppMono]). The caller places it as an overlay in
 * the bottom-end corner of the list/content area (`Box(weight(1f))`,
 * `align(BottomEnd)` + 16 dp padding), outside the LazyColumn: the list's
 * vertical scroll is never intercepted (FR-G1, NFR-2) and the button does
 * not cover the agenda modeline or the outline find panel, which live
 * outside that area (FR-M1/FR-F1/FR-G2). No gesture detectors.
 *
 * @param testTag `outline-mx-fab` / `agenda-mx-fab` (the sheet is shared,
 *   the button is per-screen).
 */
@Composable
fun MxFab(
    onOpen: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
) {
    val description = stringResource(R.string.mx_fab_description)
    FloatingActionButton(
        onClick = onOpen,
        modifier = modifier
            .semantics { contentDescription = description }
            .testTag(testTag),
    ) {
        Text(
            text = stringResource(R.string.mx_prefix),
            style = MaterialTheme.typography.labelLarge.copy(fontFamily = AppMono),
        )
    }
}