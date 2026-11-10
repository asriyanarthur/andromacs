package com.example.andromacs.feature.search

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.andromacs.R
import com.example.andromacs.core.index.IndexStatus
import com.example.andromacs.core.index.IndexStatusStore
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.parser.SearchHighlighter
import com.example.andromacs.core.parser.SearchQuery
import com.example.andromacs.core.parser.SearchResult

/** Search route (S-006 FR-4/FR-5, T-036). */
@Composable
fun SearchRoute(
    repository: SearchRepository,
    indexStatusStore: IndexStatusStore,
    onReindex: () -> Unit,
    onBack: () -> Unit,
    onOpen: (filePath: String, startLine: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewModel: SearchViewModel = viewModel(
        key = "search",
        factory = SearchViewModel.factory(repository),
    )
    val state by viewModel.state.collectAsState()
    val indexStatus by indexStatusStore.status.collectAsState()

    val loggedBack = {
        AppLog.event("ui.search.back")
        onBack()
    }
    BackHandler(onBack = loggedBack)

    SearchScreen(
        state = state,
        indexStatus = indexStatus,
        onQueryChanged = viewModel::onQueryChanged,
        onBack = loggedBack,
        onOpen = onOpen,
        onReindex = {
            AppLog.event("ui.search.reindex")
            onReindex()
            viewModel.retry()
        },
        onRetry = {
            AppLog.event("ui.search.retry")
            viewModel.retry()
        },
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    state: SearchUiState,
    indexStatus: IndexStatus = IndexStatus(),
    onQueryChanged: (String) -> Unit = {},
    onBack: () -> Unit = {},
    onOpen: (filePath: String, startLine: Int) -> Unit = { _, _ -> },
    onReindex: () -> Unit = {},
    onRetry: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.search_title)) },
                navigationIcon = {
                    TextButton(onClick = onBack) {
                        Text(stringResource(R.string.search_back))
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
        ) {
            OutlinedTextField(
                value = state.query,
                onValueChange = onQueryChanged,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("search-input"),
                placeholder = { Text(stringResource(R.string.search_placeholder)) },
                leadingIcon = { Text("⌕", style = MaterialTheme.typography.titleLarge) },
                singleLine = true,
            )
            IndexStatusLine(indexStatus)
            if (state.indexStale) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("search-stale"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.search_stale),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = onReindex,
                        modifier = Modifier.testTag("search-reindex"),
                    ) {
                        Text(stringResource(R.string.search_reindex))
                    }
                }
            }
            if (state.errorMessage != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.search_error),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onRetry) {
                        Text(stringResource(R.string.search_retry))
                    }
                }
            }

            when {
                state.isEmptyQuery -> SearchEmpty(
                    text = stringResource(R.string.search_empty_query),
                )

                state.loading && state.results.isEmpty() -> Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("search-loading"),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }

                state.results.isEmpty() -> SearchEmpty(
                    text = stringResource(R.string.search_no_results),
                    modifier = Modifier.testTag("search-empty"),
                )

                else -> LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("search-results"),
                    contentPadding = PaddingValues(vertical = 8.dp),
                ) {
                    items(
                        items = state.results,
                        key = { result -> "${result.filePath}:${result.startLine}" },
                    ) { result ->
                        SearchResultRow(
                            result = result,
                            query = state.query,
                            onClick = {
                                AppLog.event(
                                    "ui.search.open",
                                    attributes = buildMap {
                                        put("file", result.filePath)
                                        put("line", result.startLine.toString())
                                    },
                                )
                                onOpen(result.filePath, result.startLine)
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchResultRow(
    result: SearchResult,
    query: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("search-result-${result.filePath}-${result.startLine}")
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        val todo = result.todoKeyword
        if (todo != null) {
            Text(
                text = todo,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .width(64.dp)
                    .padding(top = 2.dp),
            )
        } else {
            Spacer(Modifier.width(64.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = highlightedTitle(result.headline, query),
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = stringResource(
                    R.string.search_result_position,
                    result.filePath,
                    result.startLine + 1,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun highlightedTitle(title: String, query: String): AnnotatedString {
    val spans = remember(title, query) {
        SearchHighlighter.spans(title, SearchQuery(query))
    }
    val highlight = SpanStyle(
        background = MaterialTheme.colorScheme.primaryContainer,
        color = MaterialTheme.colorScheme.onPrimaryContainer,
    )
    return buildAnnotatedString {
        append(title)
        for (span in spans) {
            addStyle(highlight, span.start, span.endExclusive)
        }
    }
}

@Composable
private fun IndexStatusLine(status: IndexStatus) {
    val text = when {
        status.running -> stringResource(
            R.string.search_indexing,
            status.processed,
            status.total,
        )

        status.errorMessage != null -> status.errorMessage.orEmpty()

        status.finishedAtMillis != null && status.errors > 0 -> stringResource(
            R.string.search_index_errors,
            status.errors,
        )

        status.finishedAtMillis != null -> stringResource(R.string.search_index_done)
        else -> return
    }
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = if (status.errorMessage != null || status.errors > 0) {
            MaterialTheme.colorScheme.error
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp)
            .testTag("search-index-status"),
    )
}

@Composable
private fun SearchEmpty(text: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
