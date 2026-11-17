package com.example.andromacs.feature.mx

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag

/**
 * The outline quick menu opened by a right-to-left swipe (S-038 FR-G3, ред.
 * M47, T-227): a [ModalBottomSheet] listing commands without an input field.
 *
 * v1 has a single item (`isearch-forward`, [MxCommands.QUICK_OUTLINE]); the menu
 * is extensible — new commands are added to the registry list without a UI
 * change. Rows reuse the palette renderer [MxPaletteItem] (id monospace +
 * Russian description), tagged `outline-quick-item-<id>`. Height wraps the
 * content (S-038 §7). A tap calls [onCommand]; the caller closes the menu and
 * dispatches through the same `runMxCommand` as the palette.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MxQuickMenuSheet(
    commands: List<MxCommand>,
    onDismiss: () -> Unit,
    onCommand: (MxCommand) -> Unit,
    modifier: Modifier = Modifier,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = modifier.testTag("outline-quick-menu"),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            commands.forEach { command ->
                MxPaletteItem(
                    command = command,
                    onClick = { onCommand(command) },
                    testTag = "outline-quick-item-${command.id}",
                )
            }
        }
    }
}