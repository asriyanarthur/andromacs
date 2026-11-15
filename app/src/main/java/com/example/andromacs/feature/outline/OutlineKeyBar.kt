package com.example.andromacs.feature.outline

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.andromacs.R
import com.example.andromacs.ui.theme.AppMono

/**
 * Key bar of the outline (S-036 FR-E1/FR-E2, T-199).
 *
 * One 56 dp strip in the `KeyBar` style of the editor (S-024: `AppMono`,
 * `surfaceVariant`) with the three Emacs-like outline keys: `↑`/`↓` move the
 * selected row and `Tab` folds/unfolds its subtree. It is always visible on a
 * loaded, non-empty outline — there is no text input here, so unlike the
 * editor bar (FR-E6 there) it does not depend on the soft keyboard.
 *
 * The buttons call the very same ViewModel methods as the hardware keys; only
 * the `source` journal attribute differs (`keybar` vs `hardware`, FR-F1).
 * The labels are descriptions for screen readers, not abbreviations
 * (S-036 §7).
 */
@Composable
fun OutlineKeyBar(
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onToggleSubtree: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(56.dp)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 8.dp)
            .testTag("outline-keybar"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlineKeyButton(
            label = "↑",
            description = stringResource(R.string.outline_key_up),
            tag = "outline-keybar-up",
            width = 44.dp,
            onClick = onMoveUp,
        )
        OutlineKeyButton(
            label = "↓",
            description = stringResource(R.string.outline_key_down),
            tag = "outline-keybar-down",
            width = 44.dp,
            onClick = onMoveDown,
        )
        Spacer(Modifier.weight(1f))
        OutlineKeyButton(
            label = "Tab",
            description = stringResource(R.string.outline_key_tab),
            tag = "outline-keybar-tab",
            width = 64.dp,
            filled = true,
            onClick = onToggleSubtree,
        )
    }
}

/**
 * One key of the outline bar. [description] is the accessibility label; the
 * [label] itself is the monospaced glyph of the key.
 */
@Composable
private fun OutlineKeyButton(
    label: String,
    description: String,
    tag: String,
    width: Dp,
    onClick: () -> Unit,
    filled: Boolean = false,
) {
    val buttonModifier = Modifier
        .width(width)
        .height(40.dp)
        .testTag(tag)
        .semantics { contentDescription = description }
    val contentPadding = PaddingValues(horizontal = 0.dp, vertical = 0.dp)
    val text = @Composable {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(fontFamily = AppMono),
            maxLines = 1,
        )
    }
    if (filled) {
        FilledTonalButton(
            onClick = onClick,
            modifier = buttonModifier,
            contentPadding = contentPadding,
        ) {
            text()
        }
    } else {
        OutlinedButton(
            onClick = onClick,
            modifier = buttonModifier,
            contentPadding = contentPadding,
        ) {
            text()
        }
    }
}
