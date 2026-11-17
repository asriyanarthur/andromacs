package com.example.andromacs.feature.mx

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.andromacs.R

/**
 * The M-x handle strip at the bottom of a screen (S-038 FR-M1/FR-G1, ред. M47,
 * T-227). Replaces the 48 dp `MxBar` button strip.
 *
 * A thin 28 dp `surfaceVariant` strip with a centred text glyph «⌃» (the
 * ☰/⋮/⌕ text-glyph convention). A swipe up along the strip (vertical drag past
 * ≈24 dp) opens the palette; a tap opens it too (fallback + accessibility).
 * The vertical drag detector lives only on the strip, so the list's vertical
 * scroll is never intercepted (FR-G1, NFR-2). It is a plain [Box], not a
 * LazyColumn item, so it never scrolls away.
 *
 * The drag detector and [clickable] coexist on the same node: the drag detector
 * does not consume the down event, so a tap (no movement) reaches the click;
 * during a real drag it consumes the position changes, which cancels the tap —
 * exactly one of the two fires.
 *
 * @param testTag `outline-mx-handle` / `agenda-mx-handle` (the sheet is shared,
 *   the handle is per-screen).
 */
@Composable
fun MxHandle(
    onOpen: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
) {
    val thresholdPx = with(LocalDensity.current) { 24.dp.toPx() }
    val description = stringResource(R.string.mx_handle_description)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(28.dp)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .semantics { contentDescription = description }
            .testTag(testTag)
            .clickable(onClick = onOpen)
            .pointerInput(Unit) {
                var totalDrag = 0f
                detectVerticalDragGestures(
                    onDragStart = { totalDrag = 0f },
                    onDragCancel = { totalDrag = 0f },
                    onDragEnd = {
                        if (totalDrag < -thresholdPx) onOpen()
                        totalDrag = 0f
                    },
                    onVerticalDrag = { _, dragAmount -> totalDrag += dragAmount },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "⌃",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}