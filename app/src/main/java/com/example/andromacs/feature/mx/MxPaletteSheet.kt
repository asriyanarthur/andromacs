package com.example.andromacs.feature.mx

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.andromacs.R
import com.example.andromacs.ui.theme.AppMono

/**
 * The M-x palette (S-038 FR-M2/FR-M3, T-209): a [ModalBottomSheet] with the
 * `M-x` input on top and the fuzzy-filtered command list below.
 *
 * The sheet owns only its query ([rememberSaveable], so a configuration change
 * keeps what the user typed); the command list and the execution belong to the
 * calling screen. Shared by the outline and the agenda (S-038 ред. M47, T-227):
 * the tags are `mx-*` (not `outline-mx-*`). A tap on a command calls [onCommand]
 * and the caller closes the sheet (FR-M4).
 *
 * The query itself is never logged (FR-M4, privacy).
 *
 * S-038 FR-M2 ред. T-229 (dogfood M47): the sheet has no half state
 * ([rememberModalBottomSheetState] with `skipPartiallyExpanded`) and the
 * command list takes all the height left over (`weight(1f)`), so an open
 * keyboard (IME) still leaves several rows visible.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MxPaletteSheet(
    commands: List<MxCommand>,
    onDismiss: () -> Unit,
    onCommand: (MxCommand) -> Unit,
    modifier: Modifier = Modifier,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val filtered = remember(commands, query) { MxCommands.filter(commands, query) }
    val focusRequester = remember { FocusRequester() }
    val inputDescription = stringResource(R.string.mx_input_description)
    // FR-M2 (T-229): the sheet comes up to full height straight away — no
    // intermediate half-height state.
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    // The field is focused once the sheet is laid out; the failure must not
    // crash the screen (a modal sheet may appear a frame later, M43 pattern).
    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = modifier.testTag("mx-sheet"),
    ) {
        Column(modifier = Modifier.fillMaxWidth().fillMaxHeight()) {
            OutlinedTextField(
                value = query,
                onValueChange = { text -> query = text },
                singleLine = true,
                label = { Text(text = stringResource(R.string.mx_prefix)) },
                placeholder = { Text(text = stringResource(R.string.mx_input_hint)) },
                textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = AppMono),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .focusRequester(focusRequester)
                    .semantics { contentDescription = inputDescription }
                    .testTag("mx-input"),
            )
            if (filtered.isEmpty()) {
                Text(
                    text = stringResource(R.string.mx_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                        .testTag("mx-empty"),
                )
            } else {
                // T-229 (FR-M2/§7): the list fills everything left under the
                // field (weight(1f)), so it stays usable above the IME too.
                LazyColumn(modifier = Modifier.weight(1f)) {
                    items(items = filtered, key = { command -> command.id }) { command ->
                        MxPaletteItem(
                            command = command,
                            onClick = { onCommand(command) },
                            testTag = "mx-item-${command.id}",
                        )
                    }
                }
            }
        }
    }
}

/**
 * One command row of a palette-like sheet (S-038 FR-M2/FR-G3): the Emacs id in
 * monospace (primary) and the Russian description (secondary). Shared by the
 * M-x palette ([MxPaletteSheet]) and the outline quick panel
 * ([MxQuickPanel]); [testTag] differs per surface (`mx-item-<id>` vs
 * `outline-quick-item-<id>`).
 */
@Composable
internal fun MxPaletteItem(command: MxCommand, onClick: () -> Unit, testTag: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .testTag(testTag),
    ) {
        Text(
            text = command.id,
            style = MaterialTheme.typography.bodyLarge.copy(fontFamily = AppMono),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = stringResource(command.descriptionRes),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
