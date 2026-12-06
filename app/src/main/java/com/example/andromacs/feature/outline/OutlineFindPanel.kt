package com.example.andromacs.feature.outline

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
 * One match of the inplace search (S-037 FR-S2, T-203).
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
 * The «Найти» panel above the outline list (S-037 FR-S1; ред. S-043 FR-5,
 * T-254): one monospaced input, the `n/m` counter, ‹ › navigation and a
 * substring/regex toggle. The ✕ button is GONE — the panel is closed by the
 * system «Назад» (BackOutcome.CloseFindPanel, the single root dispatcher).
 *
 * The panel owns no state: the query lives in `OutlineScreen`
 * (`rememberSaveable`), the matches/current index are computed by
 * `OutlineContent` from the visible rows.
 *
 * @param matchIndex zero-based index of the current match
 * @param matchCount total number of matches (`0` disables ‹ ›)
 * @param regexMode `true` — the query is a Java regex (RegexFind), `false` —
 *   a case-insensitive substring (TextFind)
 * @param regexError compile error of the regex query, shown in the panel (the
 *   counter stays `0/0`, the text is never touched); `null` — no error
 */
@Composable
fun OutlineFindPanel(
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
                    .then(
                        if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier,
                    )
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
            // S-043 FR-5: тумблер подстрока/regex (Java Pattern, OQ-034).
            TextButton(
                onClick = onToggleRegex,
                modifier = Modifier
                    .testTag("outline-find-mode")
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
                    .testTag("outline-find-error"),
            )
        }
    }
}