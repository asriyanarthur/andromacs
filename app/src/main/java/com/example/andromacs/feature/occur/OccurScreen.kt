package com.example.andromacs.feature.occur

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.andromacs.R
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.parser.OccurMatch
import com.example.andromacs.core.parser.SearchHighlightSpan
import com.example.andromacs.feature.buffer.BufferRegistry
import com.example.andromacs.feature.outline.OutlineDocumentRepository
import com.example.andromacs.ui.navigation.Screen
import com.example.andromacs.ui.theme.AppMono

/**
 * Route of the `*Occur*` screen (S-041 FR-O3/O4/O7, T-239). The ViewModel is
 * activity-scoped under the single key `occur` (one slot — one screen
 * identity): jumping to the source and back finds the same results.
 *
 * @param onBack pop (✕ in the top bar; the system Back is the root dispatcher)
 * @param onJump push of the jump target (FR-O4); «Назад» returns here
 */
@Composable
fun OccurRoute(
    registry: BufferRegistry,
    repository: OutlineDocumentRepository? = null,
    onBack: () -> Unit,
    onJump: (Screen) -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewModel: OccurViewModel = viewModel(
        key = "occur",
        factory = OccurViewModel.factory(registry, repository),
    )
    val state by viewModel.state.collectAsState()
    // FR-O7: one record per screen showing; `screen` is the source view
    // (outline/editor) — never the query or the match texts.
    LaunchedEffect(Unit) {
        viewModel.refresh()
        AppLog.event(
            "ui.occur.open",
            attributes = mapOf(
                "screen" to (registry.occur.value?.sourceView?.name?.lowercase() ?: "none"),
            ),
        )
    }
    OccurScreen(
        state = state,
        onClose = onBack,
        onJump = { match -> viewModel.jumpTo(match, onJump) },
        modifier = modifier,
    )
}

/**
 * The `*Occur*` buffer screen (S-041 FR-O3/§7, T-239): top bar «*Occur*» + ✕,
 * subtitle «N совпадений в <файл>» (+ truncation note), the stale banner
 * (FR-O6) and the match list — 1-based monospace line number + the line text
 * with the match spans highlighted on `primaryContainer` (the S-037 FR-S3
 * pattern). Loading/empty/unavailable are explained states; an invalid
 * regex never reaches this screen (the dialog reports it inline, FR-O1).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OccurScreen(
    state: OccurUiState,
    onClose: () -> Unit,
    onJump: (OccurMatch) -> Unit,
    modifier: Modifier = Modifier,
) {
    val closeLabel = stringResource(R.string.drawer_buffer_close)
    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("occur-screen"),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.occur_title),
                        fontFamily = AppMono,
                    )
                },
                actions = {
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier
                            .testTag("occur-close")
                            .semantics { contentDescription = closeLabel },
                    ) {
                        Text("✕")
                    }
                },
            )
        },
    ) { padding ->
        when (state) {
            OccurUiState.Loading -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator()
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.occur_loading),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.testTag("occur-loading"),
                    )
                }
            }

            OccurUiState.Unavailable -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.occur_unavailable),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(24.dp)
                        .testTag("occur-unavailable"),
                )
            }

            OccurUiState.Empty -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.occur_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("occur-empty"),
                )
            }

            is OccurUiState.Ready -> {
                val snapshot = state.snapshot
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                ) {
                    Text(
                        text = stringResource(
                            R.string.occur_count,
                            snapshot.matches.size,
                            snapshot.sourcePath.substringAfterLast('/'),
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                            .testTag("occur-count"),
                    )
                    if (snapshot.truncated) {
                        Text(
                            text = stringResource(R.string.occur_truncated),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .padding(horizontal = 16.dp)
                                .testTag("occur-truncated"),
                        )
                    }
                    if (state.stale) {
                        Text(
                            text = stringResource(R.string.occur_stale),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.primaryContainer)
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                                .testTag("occur-stale"),
                        )
                    }
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("occur-list"),
                    ) {
                        items(snapshot.matches, key = { it.line }) { match ->
                            OccurMatchRow(match = match, onClick = { onJump(match) })
                        }
                    }
                }
            }
        }
    }
}

/** One match row: 1-based monospace number (secondary) + highlighted text. */
@Composable
private fun OccurMatchRow(match: OccurMatch, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("occur-match-${match.line}")
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = (match.line + 1).toString(),
            fontFamily = AppMono,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(56.dp),
        )
        Text(
            text = highlightedText(match.text, match.spans),
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Match spans on `primaryContainer` (the S-037 FR-S3 / SearchScreen pattern). */
@Composable
private fun highlightedText(text: String, spans: List<SearchHighlightSpan>): AnnotatedString {
    val highlight = SpanStyle(
        background = MaterialTheme.colorScheme.primaryContainer,
        color = MaterialTheme.colorScheme.onPrimaryContainer,
    )
    return buildAnnotatedString {
        append(text)
        for (span in spans) {
            addStyle(
                highlight,
                span.start.coerceIn(0, text.length),
                span.endExclusive.coerceIn(0, text.length),
            )
        }
    }
}