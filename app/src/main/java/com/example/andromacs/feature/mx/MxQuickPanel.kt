package com.example.andromacs.feature.mx

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.example.andromacs.R

/**
 * The outline quick menu opened by a right-to-left swipe (S-038 FR-G3, ред.
 * T-228, dogfood M47): the dumb content of the RIGHT panel hosted by
 * [com.example.andromacs.ui.navigation.RightDrawerHost] — the bottom-sheet of
 * T-227 is gone (owner's dogfood remark: «исправь чтобы справа открывалась»).
 *
 * Header «Команды» + «✕» close button (`outline-quick-panel-close`), then the
 * command rows without an input field. Состав — [MxCommands.QUICK_OUTLINE]
 * (isearch-forward + пара глобальной свёртки, S-036 §17 FR-G4/T-378); меню
 * расширяется — новые команды добавляются в список реестра без правок UI.
 * Rows reuse
 * the palette renderer [MxPaletteItem] (id monospace + Russian description),
 * tagged `outline-quick-item-<id>`. A tap calls [onCommand]; the caller closes
 * the panel and dispatches through the same `runMxCommand` as the palette.
 * The panel state is hoisted in AppRoot (pattern S-039 FR-C5).
 */
@Composable
fun MxQuickPanel(
    commands: List<MxCommand>,
    onClose: () -> Unit,
    onCommand: (MxCommand) -> Unit,
    modifier: Modifier = Modifier,
) {
    val closeDescription = stringResource(R.string.mx_quick_panel_close)
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.mx_quick_panel_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            IconButton(
                onClick = onClose,
                modifier = Modifier
                    .testTag("outline-quick-panel-close")
                    .semantics { contentDescription = closeDescription },
            ) {
                Text("✕", fontFamily = FontFamily.Default)
            }
        }
        commands.forEach { command ->
            MxPaletteItem(
                command = command,
                onClick = { onCommand(command) },
                testTag = "outline-quick-item-${command.id}",
            )
        }
    }
}
