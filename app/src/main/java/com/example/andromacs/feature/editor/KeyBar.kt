package com.example.andromacs.feature.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Keyboard keys emulated by the editor bar (S-024 FR-E, T-137).
 *
 * [CTRL], [ALT] and [SHIFT] are sticky; [ESC] clears the active set and [TAB]
 * inserts a literal tab. The enum name is also the journal attribute value.
 */
enum class ModKey(val label: String, val logValue: String) {
    ESC("Esc", "esc"),
    CTRL("Ctrl", "ctrl"),
    ALT("Alt", "alt"),
    SHIFT("Shift", "shift"),
    TAB("Tab", "tab"),
}

/** Which row of keys the bar shows (S-024 FR-E9, T-139). */
enum class KeyBarLayer { MODIFIERS, ARROWS }

/** Cursor-movement arrow keys of the second bar layer (FR-E10). */
enum class ArrowKey(val label: String, val logValue: String) {
    LEFT("←", "left"),
    UP("↑", "up"),
    DOWN("↓", "down"),
    RIGHT("→", "right"),
}

/**
 * Compact key bar rendered above the system keyboard (S-024 FR-E1/FR-E2).
 *
 * The bar is two-layered (FR-E9): [KeyBarLayer.MODIFIERS] keeps the original
 * `Esc`/`Ctrl`/`Alt`/`Shift`/`Tab` row, [KeyBarLayer.ARROWS] shows the cursor
 * arrows `← ↑ ↓ →`. The layer toggle sits at the left edge of both layers; the
 * caller owns the layer state so switching never drops sticky modifiers.
 *
 * `Esc` is always outlined (it only clears modifiers), `Ctrl`/`Alt`/`Shift`
 * are filled while active, `Tab` is a non-sticky filled `secondary` button.
 * Arrows are non-sticky and do not participate in [active]. The bar never
 * handles hardware keyboards by itself — the caller only shows it while the
 * software keyboard is open (FR-E6).
 */
@Composable
fun KeyBar(
    active: Set<ModKey>,
    layer: KeyBarLayer,
    onKey: (ModKey) -> Unit,
    onArrow: (ArrowKey) -> Unit,
    onToggleLayer: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 8.dp)
            .testTag("editor-keybar"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // Toggle glyph shows where the switch leads: arrows on the modifiers
        // layer, `Ctrl` (back to modifiers) on the arrows layer.
        KeyBarButton(
            label = if (layer == KeyBarLayer.MODIFIERS) "←→" else ModKey.CTRL.label,
            width = 48.dp,
            filled = false,
            tag = "keybar-layer-toggle",
            onClick = onToggleLayer,
        )
        when (layer) {
            KeyBarLayer.MODIFIERS -> {
                KeyBarButton(
                    label = ModKey.ESC.label,
                    width = 40.dp,
                    filled = false,
                    tag = "keybar-esc",
                    onClick = { onKey(ModKey.ESC) },
                )
                KeyBarButton(
                    label = ModKey.CTRL.label,
                    width = 48.dp,
                    filled = ModKey.CTRL in active,
                    tag = "keybar-ctrl",
                    onClick = { onKey(ModKey.CTRL) },
                )
                KeyBarButton(
                    label = ModKey.ALT.label,
                    width = 44.dp,
                    filled = ModKey.ALT in active,
                    tag = "keybar-alt",
                    onClick = { onKey(ModKey.ALT) },
                )
                KeyBarButton(
                    label = ModKey.SHIFT.label,
                    width = 48.dp,
                    filled = ModKey.SHIFT in active,
                    tag = "keybar-shift",
                    onClick = { onKey(ModKey.SHIFT) },
                )
                Spacer(Modifier.weight(1f))
                KeyBarButton(
                    label = ModKey.TAB.label,
                    width = 44.dp,
                    filled = true,
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    tag = "keybar-tab",
                    onClick = { onKey(ModKey.TAB) },
                )
            }

            KeyBarLayer.ARROWS -> {
                // Layout order is the enum order: ← ↑ ↓ → (FR-E9).
                ArrowKey.entries.forEach { arrow ->
                    KeyBarButton(
                        label = arrow.label,
                        width = 44.dp,
                        filled = false,
                        tag = "keybar-${arrow.logValue}",
                        onClick = { onArrow(arrow) },
                    )
                }
                Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun KeyBarButton(
    label: String,
    width: Dp,
    filled: Boolean,
    tag: String,
    onClick: () -> Unit,
    containerColor: Color? = null,
    contentColor: Color? = null,
) {
    val buttonModifier = Modifier
        .width(width)
        .height(34.dp)
        .testTag(tag)
        .semantics { contentDescription = label }
    val contentPadding = PaddingValues(horizontal = 0.dp, vertical = 0.dp)
    val text = @Composable {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
            maxLines = 1,
        )
    }
    if (filled) {
        FilledTonalButton(
            onClick = onClick,
            modifier = buttonModifier,
            contentPadding = contentPadding,
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = containerColor ?: MaterialTheme.colorScheme.primary,
                contentColor = contentColor ?: MaterialTheme.colorScheme.onPrimary,
            ),
        ) {
            text()
        }
    } else {
        OutlinedButton(
            onClick = onClick,
            modifier = buttonModifier,
            contentPadding = contentPadding,
        ) {
            text()
        }
    }
}
