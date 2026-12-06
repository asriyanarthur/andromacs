package com.example.andromacs.feature.occur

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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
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
 * FR-S1 / S-038 FR-F1 pattern; ред. S-043 FR-5, T-254): one monospaced input,
 * the `n/m` counter, ‹ › navigation and a substring/regex toggle. The ✕ button
 * is GONE — the panel is closed by the system «Назад»
 * (BackOutcome.CloseFindPanel). Same behaviour as the outline panel; the
 * strings are reused (`outline_find_*`), the tags are `occur-find-*`.
 *
 * The panel owns no state: the query lives in `OccurScreen`
 * (`rememberSaveable`), the matches/current index are computed there from the
 * snapshot texts.
 *
 * @param matchIndex zero-based index of the current match
 * @param matchCount total number of matches (`0` disables ‹ ›)
 * @param regexMode `true` — the query is a Java regex (RegexFind), `false` —
 *   a case-insensitive substring (TextFind)
 * @param regexError compile error of the regex query, shown in the panel;
 *   `null` — no error
 */
@Composable
fun OccurFindPanel(
    query: String,
    matchIndex: Int,
    matchCount: Int,
    onQueryChange: (String) -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    regexMode: Boolean,
    onToggleRegex: () -> Unit,
    regexError: String?,
    /** S-058 FR-5 (ревью D-14): фокус полю при открытии панели по клавише. */
    focusRequester: FocusRequester? = null,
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
                    .then(
                        if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier,
                    )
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
            // S-043 FR-5: тумблер подстрока/regex (Java Pattern, OQ-034).
            TextButton(
                onClick = onToggleRegex,
                modifier = Modifier
                    .testTag("occur-find-mode")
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
        }
        // S-043 FR-5: ошибка компиляции regex — в панель (счётчик не падает).
        if (regexError != null) {
            Text(
                text = stringResource(R.string.search_regex_error, regexError),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 2.dp)
                    .testTag("occur-find-error"),
            )
        }
    }
}