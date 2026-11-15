package com.example.andromacs.feature.outline

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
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
 * One match of the inplace search (S-037 FR-S2, T-205).
 *
 * @property rowIndex index into the visible `rows` of the outline
 * @property startLine `startLine` of the row headline (scroll key)
 * @property range match inside the row slice text (`slice.joinToString("\n")`,
 *   i.e. **before** the `…` of a folded subtree); `first until last + 1`.
 */
data class FindMatch(
    val rowIndex: Int,
    val startLine: Int,
    val range: IntRange,
)

/**
 * The «Найти» panel above the outline list (S-037 FR-S1): one monospaced
 * input, the `n/m` counter, ‹ › navigation and ✕ to close.
 *
 * The panel owns no state: the query lives in `OutlineScreen`
 * (`rememberSaveable`), the matches/current index are computed by
 * `OutlineContent` from the visible rows.
 *
 * @param matchIndex zero-based index of the current match
 * @param matchCount total number of matches (`0` disables ‹ ›)
 */
@Composable
fun OutlineFindPanel(
    query: String,
    matchIndex: Int,
    matchCount: Int,
    onQueryChange: (String) -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val hint = stringResource(R.string.outline_find_hint)
    val previousLabel = stringResource(R.string.outline_find_prev)
    val nextLabel = stringResource(R.string.outline_find_next)
    val closeLabel = stringResource(R.string.outline_find_close)
    val hasMatches = matchCount > 0
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .testTag("outline-find-bar"),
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
                .testTag("outline-find-input"),
        )
        Text(
            // S-037 FR-S4: «0/0» for an empty query and for no matches.
            text = stringResource(
                R.string.outline_find_count,
                if (hasMatches) matchIndex + 1 else 0,
                matchCount,
            ),
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier
                .padding(horizontal = 4.dp)
                .testTag("outline-find-count"),
        )
        IconButton(
            onClick = onPrevious,
            enabled = hasMatches,
            modifier = Modifier
                .testTag("outline-find-prev")
                .semantics { contentDescription = previousLabel },
        ) {
            Text("‹")
        }
        IconButton(
            onClick = onNext,
            enabled = hasMatches,
            modifier = Modifier
                .testTag("outline-find-next")
                .semantics { contentDescription = nextLabel },
        ) {
            Text("›")
        }
        IconButton(
            onClick = onClose,
            modifier = Modifier
                .testTag("outline-find-close")
                .semantics { contentDescription = closeLabel },
        ) {
            Text("✕")
        }
    }
}
