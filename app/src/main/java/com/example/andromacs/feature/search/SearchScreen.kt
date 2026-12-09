package com.example.andromacs.feature.search

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalClipboardManager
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
import com.example.andromacs.ui.keys.PageScroll
import com.example.andromacs.ui.keys.animateScrollPage
import com.example.andromacs.ui.keys.panelKeysForward
import com.example.andromacs.ui.edit.KillRing
import com.example.andromacs.ui.list.tapColumn
import com.example.andromacs.ui.list.withPointRegionSpans
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.andromacs.R
import com.example.andromacs.core.editor.EmacsMotion
import com.example.andromacs.core.editor.ListBuffer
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
    /** S-061 (T-353): общий kill-ring приложения для `M-w` (внедряемый, T-322). */
    killRing: KillRing? = null,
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
        killRing = killRing,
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
    /** S-061 (T-353): общий kill-ring приложения для `M-w` (внедряемый, T-322). */
    killRing: KillRing? = null,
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

    // --- S-061 (T-353): буферная модель поиска -------------------------------
    // Буфер = строки ОТОБРАЖАЕМОГО списка результатов (файловый — headline,
    // контентный — текст строки; позиция «файл:строка» — вне буфера, как
    // колонка времени повестки). Пересборка только при смене данных/раскладки
    // (NFR-1). Point/mark hoisted в экране (паттерн outline T-352).
    val buffer = remember(state.results, state.contentResults, state.scope) {
        ListBuffer(
            if (state.isContentScope) {
                state.contentResults.map { it.text }
            } else {
                state.results.map { it.headline }
            },
        )
    }
    // Ревью T-353 D-2 (класс D-4 T-352): pageCursor читает проекцию ПОСЛЕ
    // анимации — данные за это время могли пересобраться.
    val currentBuffer by rememberUpdatedState(buffer)
    var point by remember { mutableIntStateOf(0) }
    var mark by remember { mutableStateOf<Int?>(null) }
    var goalColumn by remember { mutableStateOf<Int?>(null) }
    var noMarkBanner by remember { mutableStateOf(false) }
    LaunchedEffect(noMarkBanner) {
        if (noMarkBanner) {
            delay(3000)
            noMarkBanner = false
        }
    }
    // S-061 §8: смена данных/раскладки пересобирает буфер — point клампится,
    // mark снимается.
    LaunchedEffect(buffer) {
        point = buffer.clamp(point)
        mark = null
        goalColumn = null
    }
    val regionBounds = remember(mark, point) {
        mark?.let { m -> minOf(m, point) to maxOf(m, point) }
    }
    val regionChars = regionBounds?.let { it.second - it.first }
    val clipboard = LocalClipboardManager.current

    /** Движение point по offset-ам буфера (S-061 FR-3); журнал пишет KeyHost. */
    fun movePoint(command: EmacsMotion.Command) {
        if (buffer.lineCount == 0) return
        val result = EmacsMotion.move(buffer, point, command, goalColumn = goalColumn)
        goalColumn = result.goalColumn
        point = result.offset
        // Автоскролл: строка под point должна быть видна (FR-3, проекция).
        val row = buffer.rowOf(point)
        if (resultsListState.layoutInfo.visibleItemsInfo.none { it.index == row }) {
            pageScope.launch { resultsListState.animateScrollToItem(row) }
        }
    }

    /** Тап ставит point в символ и снимает mark (S-061 FR-4, S-059 FR-2). */
    fun setPointAt(offset: Int) {
        goalColumn = null
        mark = null
        point = buffer.clamp(offset)
    }
    // S-061 FR-6 (ревью D-1): тап по результату мгновенно (на тап-down)
    // возвращает фокус хосту, пока поле запроса владеет вводом — отложенный
    // onClick не должен быть предусловием ENTER/движений.
    val returnFocusOnTap: () -> Unit = {
        if (queryFocused) runCatching { hostController.view?.requestFocus() }
    }

    /** C-SPC: mark в point, повторный снимает (S-059 FR-2); пустой буфер inert. */
    fun setMarkCommand() {
        if (buffer.lineCount == 0) return
        mark = if (mark != null) null else point
    }

    /** M-w: символьный регион в системный буфер + общий kill-ring (S-059 FR-4). */
    fun copyRegionCommand() {
        // Границы — из ЖИВЫХ mark/point (не remember-проекции): серия клавиш
        // может обогнать рекомпозицию (урок круга 1 T-353).
        val m = mark
        val bounds = m?.let { minOf(it, point) to maxOf(it, point) }
        // S-059 §8: пустой регион (mark == point) — no-op, копии нет
        // (канон версии T-316: regionText null → баннер).
        if (bounds == null || bounds.first == bounds.second) {
            noMarkBanner = true
            return
        }
        val text = buffer.text(bounds.first, bounds.second)
        clipboard.setText(AnnotatedString(text))
        killRing?.push(text)
        mark = null
        // S-059 FR-4: point остаётся на конце копии (оба направления региона).
        point = bounds.second
        goalColumn = null
        // Ревью T-353 D-7: конец копии может быть за экраном — окно следует
        // за point, как в movePoint (FR-5).
        val row = buffer.rowOf(point)
        if (resultsListState.layoutInfo.visibleItemsInfo.none { it.index == row }) {
            pageScope.launch { resultsListState.animateScrollToItem(row) }
        }
    }

    /** RET/двойной тап: открыть результат под point (S-061 FR-4). */
    fun openAtPoint() {
        val row = buffer.rowOf(point)
        if (state.isContentScope) {
            val hit = state.contentResults.getOrNull(row) ?: return
            hostController.releaseFocusForNavigation()
            logOpen(hit.filePath, hit.openAtLine)
            onOpen(hit.filePath, hit.openAtLine)
        } else {
            val result = state.results.getOrNull(row) ?: return
            hostController.releaseFocusForNavigation()
            logOpen(result.filePath, result.startLine)
            onOpen(result.filePath, result.startLine)
        }
    }

    /** C-v/M-v: окно едет страницей, point прижимается к видимой строке (S-058 FR-3). */
    fun pageCursor(down: Boolean) {
        pageScope.launch {
            resultsListState.animateScrollPage(down)
            val buf = currentBuffer
            if (buf.lineCount == 0) return@launch
            val row = buf.rowOf(point)
            val layout = resultsListState.layoutInfo
            val visibleRows = PageScroll.visibleRowIndices(
                layout.visibleItemsInfo, layout.viewportEndOffset, down,
            )
            val target = PageScroll.clampIndex(row, visibleRows, down) ?: return@launch
            val col = point - buf.lineStartOffset(row)
            val offset = buf.offsetOf(target, col)
            if (offset != point) {
                goalColumn = null
                point = offset
            }
        }
    }

    /**
     * Исполнение команд хоста (S-058, имена = прежние журнальные):
     * `Alt+x` — палитра, `C-s`/`C-r` (P-003 §3.4) — фокус в поле запроса
     * (экран и есть isearch), `C-g` снимает mark/фокус поля/клавиатуру,
     * `C-v`/`M-v` — окно результатов страницей с клампом point (T-311).
     *
     * S-061 FR-6 (T-353): пока фокус в поле запроса, буквы НЕ перехватываются
     * поверхностью — `panelOwned` резолвит их картой PANEL (Unbound), аппаратный
     * ввод идёт в поле (урок T-315 ч.2 п.3). Движения живут после ухода фокуса
     * из поля (тап по строке возвращает фокус хосту, `C-g` — тоже).
     */
    fun onHostCommand(name: String, source: InputSource) {
        // S-061 FR-3: движения point; страницы C-v/M-v катят окно через
        // pageCursor — SCROLL_UP/DOWN исключены из резолва (урок круга 3 T-352).
        val motion = EmacsMotion.Command.entries.firstOrNull {
            it.logName == name &&
                it != EmacsMotion.Command.SCROLL_UP &&
                it != EmacsMotion.Command.SCROLL_DOWN
        }
        if (motion != null) {
            if (!mxSheetOpen) movePoint(motion)
            return
        }
        when (name) {
            Keymaps.CMD_MX -> mxSheetOpen = true
            Keymaps.CMD_ISEARCH_FORWARD -> queryFocus?.requestFocus()
            Keymaps.CMD_ISEARCH_BACKWARD -> queryFocus?.requestFocus()
            Keymaps.CMD_KEYBOARD_QUIT -> when {
                mark != null -> mark = null
                queryFocused -> {
                    // C-g уводит фокус из поля запроса к хосту — движения по
                    // результатам становятся доступны (S-061 FR-6).
                    hostController.hideKeyboard()
                    runCatching { hostController.view?.requestFocus() }
                }
                else -> hostController.hideKeyboard()
            }
            Keymaps.CMD_SCROLL_UP -> pageCursor(down = true)
            Keymaps.CMD_SCROLL_DOWN -> pageCursor(down = false)
            // S-061 FR-3/FR-4 (T-353): mark, копия региона, открытие под point.
            "set-mark-command" -> if (!mxSheetOpen) setMarkCommand()
            "kill-ring-save" -> if (!mxSheetOpen) copyRegionCommand()
            "ret" -> if (!mxSheetOpen) openAtPoint()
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
        // S-061 §7 (T-353): Box — оверлей баннеров региона поверх контента
        // (паттерн outline/occur).
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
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
                        listState = resultsListState,
                        buffer = buffer,
                        point = point,
                        regionBounds = regionBounds,
                        onTapPoint = { offset ->
                            setPointAt(offset)
                            // Фокус уходит из поля запроса к хосту (S-061 FR-6).
                            runCatching { hostController.view?.requestFocus() }
                        },
                        onTapDown = returnFocusOnTap,
                        onOpenHit = { hit ->
                            hostController.releaseFocusForNavigation()
                            logOpen(hit.filePath, hit.openAtLine)
                            onOpen(hit.filePath, hit.openAtLine)
                        },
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
                            // строка результата: одиночный тап ставит point,
                            // двойной/RET открывает файл (S-061 FR-4, T-353).
                            .pointerInput(Unit) {
                                detectTapGestures(onTap = { hostController.showKeyboardFromTap() })
                            }
                            .testTag("search-results"),
                        contentPadding = PaddingValues(vertical = 8.dp),
                    ) {
                        itemsIndexed(
                            items = state.results,
                            key = { _, result -> "${result.filePath}:${result.startLine}" },
                        ) { index, result ->
                            // S-061 (T-353): point/регион в координатах строки
                            // буфера; индекс результата = строка буфера.
                            val rowStart = buffer.lineStartOffset(index)
                            val pointCol =
                                if (buffer.lineCount > 0 && buffer.rowOf(point) == index) {
                                    point - rowStart
                                } else {
                                    null
                                }
                            val regionCols = regionBounds?.let { (a, b) ->
                                val s = maxOf(a, rowStart)
                                val e = minOf(b, rowStart + result.headline.length)
                                if (e > s) (s - rowStart) until (e - rowStart) else null
                            }
                            SearchResultRow(
                                result = result,
                                query = state.query,
                                mode = state.mode,
                                pointCol = pointCol,
                                regionCols = regionCols,
                                onTapPoint = { col ->
                                    setPointAt(rowStart + col)
                                    // Фокус уходит из поля запроса к хосту —
                                    // движения/ENTER работают (S-061 FR-6).
                                    runCatching { hostController.view?.requestFocus() }
                                },
                                onTapDown = returnFocusOnTap,
                                // S-061 FR-4: открытие — двойной тап/RET.
                                onOpen = {
                                    hostController.releaseFocusForNavigation()
                                    logOpen(result.filePath, result.startLine)
                                    onOpen(result.filePath, result.startLine)
                                },
                            )
                        }
                    }
                }
            }
            // S-061 §7 (T-353): modeline региона — число СИМВОЛОВ.
            if (regionChars != null) {
                Text(
                    text = stringResource(R.string.search_mark_region, regionChars),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .testTag("search-mark-modeline"),
                )
            }
            // S-059 FR-4/§7: «Mark is not set» — авто-скрывающийся баннер.
            if (noMarkBanner) {
                Text(
                    text = stringResource(R.string.editor_no_mark),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.errorContainer)
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .testTag("search-no-mark"),
                )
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
    listState: LazyListState,
    /** S-061 (T-353): буферная модель — point/регион/тап (FR-2…FR-5). */
    buffer: ListBuffer,
    point: Int,
    regionBounds: Pair<Int, Int>?,
    onTapPoint: (Int) -> Unit,
    onOpenHit: (ContentSearchHitUi) -> Unit,
    /** Тап-down: мгновенный возврат фокуса хосту (FR-6, ревью D-1). */
    onTapDown: () -> Unit = {},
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
                itemsIndexed(
                    items = state.contentResults,
                    key = { _, hit -> "${hit.filePath}:${hit.line}" },
                ) { index, hit ->
                    // S-061 (T-353): point/регион в координатах строки буфера.
                    val rowStart = buffer.lineStartOffset(index)
                    val pointCol =
                        if (buffer.lineCount > 0 && buffer.rowOf(point) == index) {
                            point - rowStart
                        } else {
                            null
                        }
                    val regionCols = regionBounds?.let { (a, b) ->
                        val s = maxOf(a, rowStart)
                        val e = minOf(b, rowStart + hit.text.length)
                        if (e > s) (s - rowStart) until (e - rowStart) else null
                    }
                    ContentResultRow(
                        hit = hit,
                        pointCol = pointCol,
                        regionCols = regionCols,
                        onTapPoint = { col -> onTapPoint(rowStart + col) },
                        onTapDown = onTapDown,
                        // S-061 FR-4: открытие — двойной тап/RET.
                        onOpen = { onOpenHit(hit) },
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
    onOpen: () -> Unit,
    /** S-061 (T-353): колонка point в координатах строки (`null` — другая строка). */
    pointCol: Int? = null,
    /** Регион в координатах строки (`until`-диапазон), либо `null`. */
    regionCols: IntRange? = null,
    /** Одиночный тап ставит point в символ под тапом (S-061 FR-4). */
    onTapPoint: (Int) -> Unit = {},
    /** Тап-down: мгновенный возврат фокуса хосту (FR-6, ревью D-1). */
    onTapDown: () -> Unit = {},
) {
    // S-061 (T-353): пассивный захват позиции тапа + координаты текста
    // (паттерн AgendaRowShell/OutlineRow).
    var shellOrigin by remember { mutableStateOf(Offset.Zero) }
    var tapPos by remember { mutableStateOf(Offset.Zero) }
    var textLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
    var textBounds by remember { mutableStateOf(Rect.Zero) }
    val pointColor = MaterialTheme.colorScheme.primaryContainer
    // D-3 (ревью M83): base мемоизирован — keystroke не пересобирает
    // AnnotatedString видимых строк (FR-5/NFR-2, канон повестки/outline).
    val highlight = SpanStyle(
        background = MaterialTheme.colorScheme.primaryContainer,
        color = MaterialTheme.colorScheme.onPrimaryContainer,
    )
    val base = remember(hit.text, hit.spans, highlight) {
        highlightedText(hit.text, hit.spans, highlight)
    }
    val display = remember(base, pointCol, regionCols, pointColor) {
        withPointRegionSpans(
            base, pointCol, regionCols,
            pointColor, pointColor.copy(alpha = 0.45f),
        )
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("search-content-result-${hit.filePath}-${hit.line}")
            .onGloballyPositioned { shellOrigin = it.boundsInWindow().topLeft }
            .semantics { selected = pointCol != null }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(
                        requireUnconsumed = false,
                        pass = PointerEventPass.Initial,
                    )
                    tapPos = down.position
                    // Возврат фокуса хосту на тап-down (FR-6, ревью D-1).
                    onTapDown()
                }
            }
            // S-061 FR-4: одиночный тап ставит point (НЕ открывает), двойной
            // открывает файл. Тап по строке позиции клампится в конец строки.
            .combinedClickable(
                onClick = {
                    val col = tapColumn(
                        tapPos, shellOrigin, textBounds, textLayout, hit.text.length,
                    )
                    onTapPoint(col)
                },
                onDoubleClick = onOpen,
            )
            .padding(vertical = 8.dp),
    ) {
        Text(
            text = display,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { textLayout = it },
            modifier = Modifier.onGloballyPositioned { textBounds = it.boundsInWindow() },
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

// D-3 (ревью M83): не @Composable — стиль передаёт вызывающий, base
// мемоизируется remember (FR-5/NFR-2).
private fun highlightedText(
    text: String,
    spans: List<SearchHighlightSpan>,
    highlight: SpanStyle,
): AnnotatedString {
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
    onOpen: () -> Unit,
    /** S-061 (T-353): колонка point в координатах строки (`null` — другая строка). */
    pointCol: Int? = null,
    /** Регион в координатах строки (`until`-диапазон), либо `null`. */
    regionCols: IntRange? = null,
    /** Одиночный тап ставит point в символ под тапом (S-061 FR-4). */
    onTapPoint: (Int) -> Unit = {},
    /** Тап-down: мгновенный возврат фокуса хосту (FR-6, ревью D-1). */
    onTapDown: () -> Unit = {},
) {
    // S-061 (T-353): пассивный захват позиции тапа + координаты заголовка
    // (паттерн AgendaRowShell/OutlineRow).
    var shellOrigin by remember { mutableStateOf(Offset.Zero) }
    var tapPos by remember { mutableStateOf(Offset.Zero) }
    var textLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
    var textBounds by remember { mutableStateOf(Rect.Zero) }
    val pointColor = MaterialTheme.colorScheme.primaryContainer
    // D-3 (ревью M83): мемоизация base-спанов заголовка (FR-5/NFR-2).
    val highlight = SpanStyle(
        background = MaterialTheme.colorScheme.primaryContainer,
        color = MaterialTheme.colorScheme.onPrimaryContainer,
    )
    val title = remember(result.headline, query, mode, highlight) {
        highlightedTitle(result.headline, query, mode, highlight)
    }
    val display = remember(title, pointCol, regionCols, pointColor) {
        withPointRegionSpans(
            title, pointCol, regionCols,
            pointColor, pointColor.copy(alpha = 0.45f),
        )
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("search-result-${result.filePath}-${result.startLine}")
            .onGloballyPositioned { shellOrigin = it.boundsInWindow().topLeft }
            .semantics { selected = pointCol != null }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(
                        requireUnconsumed = false,
                        pass = PointerEventPass.Initial,
                    )
                    tapPos = down.position
                    // S-061 FR-6 (T-353, ревью D-1): возврат фокуса хосту —
                    // НА ТАП-DOWN, не в отложенном onClick (double-tap timeout):
                    // иначе ENTER сразу после тапа уходит в IME поля запроса.
                    onTapDown()
                }
            }
            // S-061 FR-4: одиночный тап ставит point (НЕ открывает), двойной
            // открывает файл. Тап по todo-колонке клампится в начало строки.
            .combinedClickable(
                onClick = {
                    val col = tapColumn(
                        tapPos, shellOrigin, textBounds, textLayout, result.headline.length,
                    )
                    onTapPoint(col)
                },
                onDoubleClick = onOpen,
            )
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
                text = display,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { textLayout = it },
                modifier = Modifier.onGloballyPositioned { textBounds = it.boundsInWindow() },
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

// D-3 (ревью M83): не @Composable — мемоизация целиком на вызывающем
// (remember по headline/query/mode/стиль), FR-5/NFR-2.
private fun highlightedTitle(
    title: String,
    query: String,
    mode: SearchMode,
    highlight: SpanStyle,
): AnnotatedString {
    val spans = SearchHighlighter.spans(title, SearchQuery(query, mode = mode))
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
 * Карта клавиш поиска (S-060, T-329; S-061 T-353): режим поверх общего root
 * (страницы/isearch/`C-g`/`M-x`) + символьные движения point по offset-ам
 * буфера результатов (зеркало outlineKeymap). Пока фокус в поле запроса,
 * буквы не перехватываются: `panelOwned` резолвит их картой PANEL (FR-6).
 * У поиска не было `M-s o` — наследованный префикс поглощается.
 */
internal fun searchKeymap(): Keymap =
    Keymaps.mode(KeyMode.SEARCH).apply {
        // S-061 FR-3 (T-353): движения point (страницы C-v/M-v — от root).
        bind(Chord(KeyCode.N), Binding.Command("next-line"))
        bind(Chord(KeyCode.P), Binding.Command("previous-line"))
        bind(Chord(KeyCode.N, ctrl = true), Binding.Command("next-line"))
        bind(Chord(KeyCode.P, ctrl = true), Binding.Command("previous-line"))
        bind(Chord(KeyCode.F, ctrl = true), Binding.Command("forward-char"))
        bind(Chord(KeyCode.B, ctrl = true), Binding.Command("backward-char"))
        bind(Chord(KeyCode.A, ctrl = true), Binding.Command("beginning-of-line"))
        bind(Chord(KeyCode.E, ctrl = true), Binding.Command("end-of-line"))
        bind(Chord(KeyCode.F, alt = true), Binding.Command("forward-word"))
        bind(Chord(KeyCode.B, alt = true), Binding.Command("backward-word"))
        bind(Chord(KeyCode.COMMA, alt = true, shift = true), Binding.Command("beginning-of-buffer"))
        bind(Chord(KeyCode.PERIOD, alt = true, shift = true), Binding.Command("end-of-buffer"))
        // S-059 FR-2/FR-4: mark, копия региона; S-061 FR-4: RET — открыть под point.
        bind(Chord(KeyCode.SPACE, ctrl = true), Binding.Command("set-mark-command"))
        bind(Chord(KeyCode.DIGIT2, ctrl = true), Binding.Command("set-mark-command"))
        bind(Chord(KeyCode.W, alt = true), Binding.Command("kill-ring-save"))
        bind(Chord(KeyCode.ENTER), Binding.Command("ret"))
        bind(Chord(KeyCode.S, alt = true), Binding.Absorb)
    }
