package com.example.andromacs.feature.occur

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
 * One match of the inplace search inside `*Occur*` (S-041 FR-O10 ред. M54
 * dogfood-2, T-243; the [com.example.andromacs.feature.outline.FindMatch]
 * pattern of S-037 FR-S2).
 *
 * @property rowIndex index into `snapshot.matches` — the LazyColumn item to
 *   scroll to (the list draws one row per match)
 * @property range match inside [com.example.andromacs.core.parser.OccurMatch.text]
 *   (`first until last + 1`), painted OVER the occur spans.
 */
data class OccurFindMatch(
    val rowIndex: Int,
    val range: IntRange,
)

/**
 * The «Найти» panel BELOW the `*Occur*` match list (S-041 FR-O10, the S-037
 * FR-S1 / S-038 FR-F1 pattern): one monospaced input, the `n/m` counter, ‹ ›
 * navigation and ✕ to close. Same behaviour as the outline panel; the strings
 * are reused (`outline_find_*`), the tags are `occur-find-*`.
 *
 * The panel owns no state: the query lives in `OccurScreen`
 * (`rememberSaveable`), the matches/current index are computed there from the
 * snapshot texts.
 *
 * @param matchIndex zero-based index of the current match
 * @param matchCount total number of matches (`0` disables ‹ ›)
 */
@Composable
fun OccurFindPanel(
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
            .testTag("occur-find-bar"),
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
                .testTag("occur-find-input"),
        )
        Text(
            // FR-O10: «0/0» for an empty query and for no matches.
            text = stringResource(
                R.string.outline_find_count,
                if (hasMatches) matchIndex + 1 else 0,
                matchCount,
            ),
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier
                .padding(horizontal = 4.dp)
                .testTag("occur-find-count"),
        )
        IconButton(
            onClick = onPrevious,
            enabled = hasMatches,
            modifier = Modifier
                .testTag("occur-find-prev")
                .semantics { contentDescription = previousLabel },
        ) {
            Text("‹")
        }
        IconButton(
            onClick = onNext,
            enabled = hasMatches,
            modifier = Modifier
                .testTag("occur-find-next")
                .semantics { contentDescription = nextLabel },
        ) {
            Text("›")
        }
        IconButton(
            onClick = onClose,
            modifier = Modifier
                .testTag("occur-find-close")
                .semantics { contentDescription = closeLabel },
        ) {
            Text("✕")
        }
    }
}