package com.example.andromacs.feature.editor

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.andromacs.R
import com.example.andromacs.ui.theme.AppMono

/**
 * One match of the editor inplace search (S-043 FR-5, S-066).
 *
 * @property absoluteStart absolute LF offset of the match start in the WHOLE
 *   buffer (the [com.example.andromacs.core.editor.EditorBuffer.editableText]
 *   coordinate space, dirty edits included)
 * @property absoluteEnd absolute LF offset just past the match end
 * @property line document line of the match (the S-029 window shift key)
 */
data class EditorFindMatch(
    val absoluteStart: Int,
    val absoluteEnd: Int,
    val line: Int,
)

/**
 * Document line of an absolute LF [offset] over the precomputed [lineStarts]
 * prefix array (`lineStarts[i]` = absolute offset of line `i` start). Binary
 * search — the editor find scans the whole buffer, so the mapping must not be
 * O(lines) per match (S-043 FR-5, T-254).
 */
internal fun findLineOfOffset(lineStarts: IntArray, offset: Int): Int {
    if (lineStarts.size <= 1) return 0
    var low = 0
    var high = lineStarts.size - 2
    while (low < high) {
        val mid = (low + high + 1) ushr 1
        if (lineStarts[mid] <= offset) low = mid else high = mid - 1
    }
    return low
}

/**
 * The editor «Найти» panel (S-043 FR-5, T-254): the outline/occur panel pattern
 * (S-037 FR-S1 / S-041 FR-O10) — one monospaced input, the `n/m` counter, ‹ ›
 * navigation and a substring/regex toggle. The ✕ button is GONE — the panel is
 * closed by the system «Назад» (BackOutcome.CloseFindPanel). The strings are
 * reused (`outline_find_*`), the tags are `editor-find-*`.
 *
 * The panel owns no state: the query lives in `EditorContent`
 * (`rememberSaveable`), the matches/current index are computed there from the
 * buffer text (dirty edits included).
 *
 * @param matchIndex zero-based index of the current match
 * @param matchCount total number of matches (`0` disables ‹ ›)
 * @param regexMode `true` — Java regex (RegexFind), `false` — case-insensitive
 *   substring (TextFind)
 * @param regexError compile error of the regex query, shown in the panel;
 *   `null` — no error
 */
@Composable
fun EditorFindPanel(
    query: String,
    matchIndex: Int,
    matchCount: Int,
    onQueryChange: (String) -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    regexMode: Boolean,
    onToggleRegex: () -> Unit,
    regexError: String?,
    modifier: Modifier = Modifier,
) {
    val hint = stringResource(R.string.outline_find_hint)
    val previousLabel = stringResource(R.string.outline_find_prev)
    val nextLabel = stringResource(R.string.outline_find_next)
    val modeLabel = stringResource(
        if (regexMode) R.string.search_mode_regex else R.string.search_mode_text,
    )
    val hasMatches = matchCount > 0
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp)
                .testTag("editor-find-bar"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                placeholder = { Text(text = hint) },
                textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = AppMono),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                keyboardActions = KeyboardActions(onNext = { onNext() }),
                modifier = Modifier
                    .weight(1f)
                    .testTag("editor-find-input"),
            )
            Text(
                text = stringResource(
                    R.string.outline_find_count,
                    if (hasMatches) matchIndex + 1 else 0,
                    matchCount,
                ),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier
                    .padding(horizontal = 4.dp)
                    .testTag("editor-find-count"),
            )
            TextButton(
                onClick = onToggleRegex,
                modifier = Modifier
                    .testTag("editor-find-mode")
                    .semantics { contentDescription = modeLabel },
            ) {
                Text(
                    text = ".*",
                    fontFamily = AppMono,
                    color = if (regexMode) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
            IconButton(
                onClick = onPrevious,
                enabled = hasMatches,
                modifier = Modifier
                    .testTag("editor-find-prev")
                    .semantics { contentDescription = previousLabel },
            ) {
                Text("‹")
            }
            IconButton(
                onClick = onNext,
                enabled = hasMatches,
                modifier = Modifier
                    .testTag("editor-find-next")
                    .semantics { contentDescription = nextLabel },
            ) {
                Text("›")
            }
        }
        if (regexError != null) {
            Text(
                text = stringResource(R.string.search_regex_error, regexError),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 2.dp)
                    .testTag("editor-find-error"),
            )
        }
    }
}
