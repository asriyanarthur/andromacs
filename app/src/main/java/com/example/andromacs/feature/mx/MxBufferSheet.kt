package com.example.andromacs.feature.mx

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.Alignment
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
import com.example.andromacs.core.parser.FuzzyMatch
import com.example.andromacs.feature.buffer.BufferEntry
import com.example.andromacs.feature.buffer.BufferListModel
import com.example.andromacs.ui.theme.AppMono

/**
 * The `switch-to-buffer` sheet (S-041 FR-M2/§7, T-240): a [ModalBottomSheet]
 * in the [MxPaletteSheet] style — full height straight away
 * (`skipPartiallyExpanded`), a fuzzy input on top and the buffer list below
 * (`weight(1f)`, usable above the IME). A SEPARATE composable on purpose: the
 * shared M-x palette and its `mx-*` tags are untouched (task contract).
 *
 * Rows are the MRU buffers of the session registry (T-238) with the panel
 * markers (FR-B2/B6): `*` — unsaved editor changes (error colour), `.` — the
 * current buffer; `*Occur*` is a special monospace row. The fuzzy filter
 * matches the file name AND the relative path ([FuzzyMatch], the palette
 * pattern). A tap calls [onBufferClick] — the caller switches the buffer
 * (FR-B3) and closes the sheet; the current buffer just closes it.
 *
 * Empty registry (or no fuzzy match) — «Нет открытых буферов» (FR-M3).
 * The query is never logged (privacy, the FR-M4 pattern).
 *
 * Tags: `mx-buffer-sheet`, `mx-buffer-input`, `mx-buffer-item:<path>`,
 * `mx-buffer-empty`. Like every Compose sheet this is a separate window —
 * Maestro matches it by TEXT, not by testTag (testing-flaky.md п.18).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MxBufferSheet(
    buffers: List<BufferEntry>,
    dirtyPaths: Set<String>,
    currentPath: String?,
    onDismiss: () -> Unit,
    onBufferClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val filtered = remember(buffers, query) {
        FuzzyMatch.rank(buffers, query.trim()) { entry ->
            listOf(entry.path.substringAfterLast('/'), entry.path)
        }
    }
    val focusRequester = remember { FocusRequester() }
    val inputDescription = stringResource(R.string.switch_buffer_input_description)
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    // The field is focused once the sheet is laid out; the failure must not
    // crash the screen (the MxPaletteSheet pattern, M43).
    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = modifier.testTag("mx-buffer-sheet"),
    ) {
        Column(modifier = Modifier.fillMaxWidth().fillMaxHeight()) {
            OutlinedTextField(
                value = query,
                onValueChange = { text -> query = text },
                singleLine = true,
                label = {
                    Text(
                        text = stringResource(R.string.switch_buffer_input_label),
                        fontFamily = AppMono,
                    )
                },
                placeholder = { Text(text = stringResource(R.string.switch_buffer_input_hint)) },
                textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = AppMono),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .focusRequester(focusRequester)
                    .semantics { contentDescription = inputDescription }
                    .testTag("mx-buffer-input"),
            )
            if (filtered.isEmpty()) {
                Text(
                    text = stringResource(R.string.switch_buffer_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                        .testTag("mx-buffer-empty"),
                )
            } else {
                LazyColumn(modifier = Modifier.weight(1f)) {
                    items(items = filtered, key = { entry -> entry.path }) { entry ->
                        MxBufferItem(
                            entry = entry,
                            isDirty = entry.path in dirtyPaths,
                            isCurrent = entry.path == currentPath,
                            onClick = { onBufferClick(entry.path) },
                        )
                    }
                }
            }
        }
    }
}

/**
 * One buffer row of [MxBufferSheet]: the `*`/`.` markers (the DrawerBuffers
 * pattern of T-238), the file name (monospace for the special slots
 * `*Occur*`/`*Clocktable*`) and the relative path as a secondary line for
 * nested files. No ✕ here — killing belongs to the panel and `kill-buffer`
 * (FR-M2).
 */
@Composable
private fun MxBufferItem(
    entry: BufferEntry,
    isDirty: Boolean,
    isCurrent: Boolean,
    onClick: () -> Unit,
) {
    // S-045 FR-C2.2 (T-258): *Clocktable* — такой же специальный слот.
    val isSpecial = BufferListModel.isSpecial(entry.path)
    val displayName = entry.path.substringAfterLast('/')
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .testTag("mx-buffer-item:${entry.path}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = buildString {
                append(if (isDirty) '*' else ' ')
                append(if (isCurrent) '.' else ' ')
            },
            fontFamily = AppMono,
            color = if (isDirty) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
        Spacer(Modifier.width(8.dp))
        Column {
            Text(
                text = displayName,
                fontFamily = if (isSpecial) AppMono else null,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!isSpecial && entry.path != displayName) {
                Text(
                    text = entry.path,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}