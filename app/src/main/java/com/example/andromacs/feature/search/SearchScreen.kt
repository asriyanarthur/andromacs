package com.example.andromacs.feature.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import com.example.andromacs.feature.mx.MxCommands
import com.example.andromacs.feature.mx.MxPaletteSheet
import com.example.andromacs.core.keys.Binding
import com.example.andromacs.core.keys.Chord
import com.example.andromacs.core.keys.InputSource
import com.example.andromacs.core.keys.KeyCode
import com.example.andromacs.core.keys.KeyMode
import com.example.andromacs.core.keys.Keymap
import com.example.andromacs.core.keys.Keymaps
import com.example.andromacs.ui.keys.KeyHost
import com.example.andromacs.ui.keys.KeyHostController
import com.example.andromacs.ui.keys.animateScrollPage
import com.example.andromacs.ui.keys.panelKeysForward
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.andromacs.R
import com.example.andromacs.core.index.IndexStatus
import com.example.andromacs.core.index.IndexStatusStore
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.parser.SearchHighlightSpan
import com.example.andromacs.core.parser.SearchHighlighter
import com.example.andromacs.core.parser.SearchMode
import com.example.andromacs.core.parser.SearchQuery
import com.example.andromacs.core.parser.SearchResult

/** Search route (S-006 FR-4/FR-5, T-036; S-020 T-113). */
@Composable
fun SearchRoute(
    repository: SearchRepository,
    contentRepository: ContentSearchRepository,
    indexStatusStore: IndexStatusStore,
    onReindex: () -> Unit,
    onBack: () -> Unit,
    onOpen: (filePath: String, startLine: Int) -> Unit,
    currentFilePath: String? = null,
    onOpenDrawer: (() -> Unit)? = null,
    /**
     * S-058 FR-8 (T-310): буферные команды палитры поиска. `null` (прямые
     * вызовы/тесты) — команда скрыта (FR-T5).
     */
    onSwitchToBuffer: (() -> Unit)? = null,
    onKillBuffer: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val viewModel: SearchViewModel = viewModel(
        key = "search",
        factory = SearchViewModel.factory(
            repository = repository,
            contentRepository = contentRepository,
            currentFilePath = currentFilePath,
        ),
    )
    val state by viewModel.state.collectAsState()
    val indexStatus by indexStatusStore.status.collectAsState()

    LaunchedEffect(currentFilePath) {
        viewModel.setCurrentFile(currentFilePath)
    }

    val loggedBack = {
        AppLog.event("ui.search.back")
        onBack()
    }
    // Системная «Назад» обрабатывается единственным диспетчером в корне
    // (S-026 FR-3): экран отдаёт только действие верхней кнопки.

    SearchScreen(
        state = state,
        indexStatus = indexStatus,
        onQueryChanged = viewModel::onQueryChanged,
        onModeChanged = viewModel::onModeChanged,
        onScopeChanged = viewModel::onScopeChanged,
        onBack = loggedBack,
        onOpen = onOpen,
        onOpenDrawer = onOpenDrawer,
        // S-058 FR-8 (T-310): буферные команды/список буферов (по колбэкам).
        onSwitchToBuffer = onSwitchToBuffer,
        onKillBuffer = onKillBuffer,
        onOpenBuffers = onOpenDrawer,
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
    onModeChanged: (SearchMode) -> Unit = {},
    onScopeChanged: (SearchScope) -> Unit = {},
    onBack: () -> Unit = {},
    onOpen: (filePath: String, startLine: Int) -> Unit = { _, _ -> },
    onOpenDrawer: (() -> Unit)? = null,
    onReindex: () -> Unit = {},
    onRetry: () -> Unit = {},
    /** S-058 FR-4/FR-8 (T-310): buffer commands of the search palette; `null` hides them. */
    onSwitchToBuffer: (() -> Unit)? = null,
    onKillBuffer: (() -> Unit)? = null,
    onOpenBuffers: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val drawerLabel = stringResource(R.string.drawer_open)
    var mxSheetOpen by rememberSaveable { mutableStateOf(false) }
    // S-058 FR-1/FR-4 (T-310): клавиатурный слой — Alt+x открывает палитру;
    // C-s переводит фокус в поле запроса; C-g снимает фокус/клавиатуру.
    var queryFocus by remember { mutableStateOf<androidx.compose.ui.focus.FocusRequester?>(null) }
    // S-058 FR-7 (ревью D-3): пока фокус в поле запроса, оно «владеет»
    // клавиатурой — C-v/M-v остаются системной вставкой, а не страницей.
    var queryFocused by remember { mutableStateOf(false) }
    // S-058 FR-3 (T-311): общий ScrollState обоих списков результатов
    // (файловый и контентный) — страницы `C-v`/`M-v`.
    val pageScope = rememberCoroutineScope()
    val resultsListState = rememberLazyListState()
    // S-060 (T-329): хост ввода KeyHostView (был EmacsKeyboardHost + поле
    // 1 dp): клавиши работают на входе без тапа (OQ-055); «панель» поиска —
    // само поле запроса (queryFocused), у поиска не было `M-s o` — префикс
    // гасится поглощением. Журнал — в хосте (`ui.search.key`, `ui.mx.open
    // screen=search`), формат прежний.
    val searchKm = remember { searchKeymap() }
    val hostController = remember { KeyHostController("search", searchKm) }

    /**
     * Исполнение команд хоста (S-058, имена = прежние журнальные):
     * `Alt+x` — палитра, `C-s`/`C-r` (P-003 §3.4) — фокус в поле запроса
     * (экран и есть isearch), `C-g` гасит клавиатуру, `C-v`/`M-v` — окно
     * результатов страницей (T-311).
     */
    fun onHostCommand(name: String, source: InputSource) {
        when (name) {
            Keymaps.CMD_MX -> mxSheetOpen = true
            Keymaps.CMD_ISEARCH_FORWARD -> queryFocus?.requestFocus()
            Keymaps.CMD_ISEARCH_BACKWARD -> queryFocus?.requestFocus()
            Keymaps.CMD_KEYBOARD_QUIT -> hostController.hideKeyboard()
            Keymaps.CMD_SCROLL_UP ->
                pageScope.launch { resultsListState.animateScrollPage(down = true) }
            Keymaps.CMD_SCROLL_DOWN ->
                pageScope.launch { resultsListState.animateScrollPage(down = false) }
        }
    }
    // S-060 (T-329): фокус-менеджмент — паттерн повестки/outline (T-328):
    // диалог (палитра) гасит IME-связь хоста — первый Back закрывает её
    // (FR-10); после закрытия фокус возвращается хосту (клавиши без
    // повторного тапа); поле запроса владеет вводом, пока в фокусе (D-3).
    LaunchedEffect(mxSheetOpen) {
        when {
            mxSheetOpen -> {
                hostController.view?.hideKeyboard()
                hostController.view?.clearFocus()
            }
            !queryFocused -> runCatching { hostController.view?.requestFocus() }
            else -> Unit
        }
    }
    val mxCommands = remember(onSwitchToBuffer, onKillBuffer, onOpenBuffers) {
        MxCommands.forSearch().filter { command ->
            when (command.id) {
                MxCommands.SWITCH_TO_BUFFER -> onSwitchToBuffer != null
                MxCommands.KILL_BUFFER -> onKillBuffer != null
                MxCommands.LIST_BUFFERS -> onOpenBuffers != null
                else -> true
            }
        }
    }
    if (mxSheetOpen) {
        MxPaletteSheet(
            commands = mxCommands,
            onDismiss = { mxSheetOpen = false },
            onCommand = { command ->
                mxSheetOpen = false
                AppLog.event(
                    "ui.mx.command",
                    attributes = mapOf("id" to command.id, "target" to "buffer"),
                )
                when (command.id) {
                    MxCommands.SWITCH_TO_BUFFER -> onSwitchToBuffer?.invoke()
                    MxCommands.KILL_BUFFER -> onKillBuffer?.invoke()
                    MxCommands.LIST_BUFFERS -> onOpenBuffers?.invoke()
                    MxCommands.ISEARCH_FORWARD -> queryFocus?.requestFocus()
                }
                // Гейт M81 (класс T-329): буферные команды навигируют —
                // гасим фокус до смерти хоста.
                hostController.releaseFocusForNavigation()
            },
        )
    }
    Scaffold(
        modifier = modifier
            .fillMaxSize()
            // S-060 (T-329): экранные C-s/C-r/C-g при фокусе в поле запроса
            // (FR-7); аппаратные при фокусе хоста идут в View напрямую.
            .panelKeysForward(
                hostController,
                enabled = queryFocused && !mxSheetOpen,
            ),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.search_title)) },
                navigationIcon = {
                    TextButton(onClick = onBack) {
                        Text(stringResource(R.string.search_back))
                    }
                },
                actions = {
                    onOpenDrawer?.let { open ->
                        IconButton(
                            onClick = open,
                            modifier = Modifier
                                .testTag("drawer-open")
                                .semantics { contentDescription = drawerLabel },
                        ) {
                            Text("☰", fontFamily = FontFamily.Default)
                        }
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
            // S-060 (T-329): хост ввода — KeyHostView; фокус на входе —
            // клавиши работают без тапа (P-003: клавиатура — тапом в поле).
            KeyHost(
                controller = hostController,
                keymap = searchKm,
                onCommand = { name, source -> onHostCommand(name, source) },
                panelOwned = queryFocused || mxSheetOpen,
                modifier = Modifier.testTag("search-key-host"),
            )
            val queryFocusRequester = remember { androidx.compose.ui.focus.FocusRequester() }
            LaunchedEffect(Unit) { queryFocus = queryFocusRequester }
            OutlinedTextField(
                value = state.query,
                onValueChange = onQueryChanged,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(queryFocusRequester)
                    .onFocusChanged { queryFocused = it.isFocused }
                    .testTag("search-input"),
                placeholder = {
                    Text(
                        stringResource(
                            if (state.mode == SearchMode.REGEX) {
                                R.string.search_placeholder_regex
                            } else {
                                R.string.search_placeholder
                            },
                        ),
                    )
                },
                leadingIcon = {
                    Text(
                        "⌕",
                        style = MaterialTheme.typography.titleLarge,
                        fontFamily = FontFamily.Default,
                    )
                },
                singleLine = true,
            )
            if (state.regexError != null) {
                Text(
                    text = stringResource(R.string.search_regex_error, state.regexError),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                        .testTag("search-regex-error"),
                )
            }
            SearchToggles(
                state = state,
                onModeChanged = onModeChanged,
                onScopeChanged = onScopeChanged,
            )
            if (!state.isContentScope) {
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
                    text = stringResource(
                        if (state.isContentScope) {
                            R.string.search_empty_query_content
                        } else {
                            R.string.search_empty_query
                        },
                    ),
                )

                state.isContentScope -> ContentSearchResults(
                    state = state,
                    onOpen = onOpen,
                    listState = resultsListState,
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
                    state = resultsListState,
                    modifier = Modifier
                        .fillMaxSize()
                        // S-058 FR-2 (T-310): тап по пустому месту списка
                        // поднимает экранную клавиатуру (как в outline/occur);
                        // строка результата открывает файл сама.
                        .pointerInput(Unit) {
                            detectTapGestures(onTap = { hostController.showKeyboardFromTap() })
                        }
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
                            mode = state.mode,
                            onClick = {
                                logOpen(result.filePath, result.startLine)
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
private fun SearchToggles(
    state: SearchUiState,
    onModeChanged: (SearchMode) -> Unit,
    onScopeChanged: (SearchScope) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
    ) {
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = state.mode == SearchMode.TEXT,
                onClick = { onModeChanged(SearchMode.TEXT) },
                label = { Text(stringResource(R.string.search_mode_text)) },
                modifier = Modifier.testTag("search-mode-text"),
            )
            FilterChip(
                selected = state.mode == SearchMode.REGEX,
                onClick = { onModeChanged(SearchMode.REGEX) },
                label = { Text(stringResource(R.string.search_mode_regex)) },
                modifier = Modifier.testTag("search-mode-regex"),
            )
        }
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = state.scope == SearchScope.HEADLINES,
                onClick = { onScopeChanged(SearchScope.HEADLINES) },
                label = { Text(stringResource(R.string.search_scope_headlines)) },
                modifier = Modifier.testTag("search-scope-headlines"),
            )
            FilterChip(
                selected = state.scope == SearchScope.ALL_FILES,
                onClick = { onScopeChanged(SearchScope.ALL_FILES) },
                label = { Text(stringResource(R.string.search_scope_all_files)) },
                modifier = Modifier.testTag("search-scope-all-files"),
            )
            FilterChip(
                selected = state.scope == SearchScope.CURRENT_FILE,
                onClick = { onScopeChanged(SearchScope.CURRENT_FILE) },
                label = { Text(stringResource(R.string.search_scope_current_file)) },
                modifier = Modifier.testTag("search-scope-current-file"),
            )
        }
    }
}

@Composable
private fun ContentSearchResults(
    state: SearchUiState,
    onOpen: (filePath: String, startLine: Int) -> Unit,
    listState: LazyListState,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        if (state.scanning || state.contentResults.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (state.scanning) {
                    Text(
                        text = stringResource(R.string.search_scanning),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("search-scanning"),
                    )
                } else {
                    Spacer(Modifier.weight(1f))
                }
                Text(
                    text = stringResource(R.string.search_matches, state.matchCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("search-match-count"),
                )
            }
        }
        if (state.truncated) {
            Text(
                text = stringResource(R.string.search_truncated, state.matchCount),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("search-truncated"),
            )
        }
        if (state.skippedFiles > 0) {
            Text(
                text = stringResource(R.string.search_skipped_files, state.skippedFiles),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("search-skipped"),
            )
        }

        when {
            state.contentMessage != null -> SearchEmpty(
                text = contentMessageText(state.contentMessage),
                modifier = Modifier.testTag("search-content-message"),
            )

            state.scanning && state.contentResults.isEmpty() -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("search-scanning-progress"),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }

            state.contentResults.isEmpty() -> SearchEmpty(
                text = stringResource(R.string.search_no_results),
                modifier = Modifier.testTag("search-empty"),
            )

            else -> LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("search-content-results"),
                contentPadding = PaddingValues(vertical = 8.dp),
            ) {
                items(
                    items = state.contentResults,
                    key = { hit -> "${hit.filePath}:${hit.line}" },
                ) { hit ->
                    ContentResultRow(
                        hit = hit,
                        onClick = {
                            logOpen(hit.filePath, hit.openAtLine)
                            onOpen(hit.filePath, hit.openAtLine)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun contentMessageText(message: ContentSearchMessage): String = stringResource(
    when (message) {
        ContentSearchMessage.NO_FOLDER -> R.string.search_no_folder
        ContentSearchMessage.NO_CURRENT_FILE -> R.string.search_no_current_file
        ContentSearchMessage.FAILED -> R.string.search_scan_failed
    },
)

@Composable
private fun ContentResultRow(
    hit: ContentSearchHitUi,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("search-content-result-${hit.filePath}-${hit.line}")
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
    ) {
        Text(
            text = highlightedText(hit.text, hit.spans),
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = stringResource(
                R.string.search_result_position,
                hit.filePath,
                hit.line + 1,
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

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

private fun logOpen(filePath: String, startLine: Int) {
    AppLog.event(
        "ui.search.open",
        attributes = buildMap {
            put("file", filePath)
            put("line", startLine.toString())
        },
    )
}

@Composable
private fun SearchResultRow(
    result: SearchResult,
    query: String,
    mode: SearchMode,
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
                text = highlightedTitle(result.headline, query, mode),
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
private fun highlightedTitle(
    title: String,
    query: String,
    mode: SearchMode,
): AnnotatedString {
    val spans = remember(title, query, mode) {
        SearchHighlighter.spans(title, SearchQuery(query, mode = mode))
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

/**
 * Карта клавиш поиска (S-060, T-329): режим поверх общего root (страницы/
 * isearch/`C-g`/`M-x`). У поиска не было `M-s o` — наследованный префикс
 * поглощается (поверхность не принимает его, как раньше).
 */
internal fun searchKeymap(): Keymap =
    Keymaps.mode(KeyMode.SEARCH).apply {
        bind(Chord(KeyCode.S, alt = true), Binding.Absorb)
    }
