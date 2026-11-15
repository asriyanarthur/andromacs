package com.example.andromacs.feature.mx

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.andromacs.R
import com.example.andromacs.ui.theme.AppMono

/**
 * The M-x strip at the bottom of the outline (S-038 FR-M1, T-209).
 *
 * A 48 dp `surfaceVariant` bar: the monospaced `M-x` button on the left and the
 * «команды org-mode» hint after it. The caller shows it only in `Loaded` with
 * a non-empty list (FR-M1). It is a strip like the editor key bar (S-024) — a
 * plain `Row`, not a LazyColumn item, so it never scrolls away (NFR-2).
 */
@Composable
fun MxBar(
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 8.dp)
            .testTag("outline-mx-bar"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(
            onClick = onOpen,
            modifier = Modifier.testTag("outline-mx-open"),
        ) {
            Text(
                text = stringResource(R.string.mx_prefix),
                style = MaterialTheme.typography.labelLarge.copy(fontFamily = AppMono),
            )
        }
        Text(
            text = stringResource(R.string.mx_bar_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
