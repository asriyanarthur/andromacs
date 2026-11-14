package com.example.andromacs.feature.outline

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.andromacs.R
import com.example.andromacs.core.editor.ClockEngine
import com.example.andromacs.core.emacs.EmacsEngine
import com.example.andromacs.core.parser.FoldingState
import com.example.andromacs.core.parser.Headline
import com.example.andromacs.core.io.link.ResolvedLink
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.parser.OrgDocument
import com.example.andromacs.core.parser.OrgLink
import com.example.andromacs.core.parser.OrgLinkParser
import com.example.andromacs.core.parser.OutlineEntry
import com.example.andromacs.core.parser.OutlineFilter
import com.example.andromacs.core.parser.OutlineNarrowing
import com.example.andromacs.core.parser.OutlineTree
import com.example.andromacs.core.parser.Planning
import com.example.andromacs.core.parser.TodoBadge
import com.example.andromacs.core.parser.TodoBadges
import com.example.andromacs.core.parser.TodoKeywordSet
import com.example.andromacs.core.parser.resolveFocus
import com.example.andromacs.feature.clock.ClockFailure
import com.example.andromacs.feature.clock.ClockRepository
import com.example.andromacs.ui.navigation.ScreenBackGuard
import com.example.andromacs.ui.theme.AndromacsTheme
import java.time.Duration

/**
 * Outline screen route (S-004 FR-7/FR-8, T-025).
 *
 * The ViewModel is keyed by path and reloads on entering the screen, so
 * reopening a file after a mirror sync shows fresh content. Folding state is
 * local to this screen (T-026 may persist it).
 */
@Composable
fun OutlineRoute(
    relativePath: String,
    repository: OutlineDocumentRepository,
    narrowingSession: NarrowingSession,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onOpenDrawer: (() -> Unit)? = null,
    onSearch: (() -> Unit)? = null,
    initialStartLine: Int? = null,
    /**
     * `true` — [initialStartLine] narrows the tree on open; `false` — only a
     * scroll to the line (`S-032 FR-A1/FR-B2`).
     */
    initialFocus: Boolean = true,
    refreshKey: Int = 0,
    clockRepository: ClockRepository? = null,
    engine: (() -> EmacsEngine)? = null,
    onRefile: ((Headline) -> Unit)? = null,
    onProperties: ((Headline) -> Unit)? = null,
    onOpenFileLink: (path: String, startLine: Int?) -> Unit = { _, _ -> },
    /** The TODO keyword set of the app (S-021 FR-7). */
    todoKeywords: TodoKeywordSet = TodoKeywordSet.DEFAULT,
    /**
     * Контекстное действие системной «Назад» для диспетчера навигации
     * (S-026 FR-3): сужение снимает сам экран (M21).
     */
    backGuard: ScreenBackGuard? = null,
    modifier: Modifier = Modifier,
) {
    val viewModel: OutlineViewModel = viewModel(
        // `initialStartLine` is part of the key: opening the same file again at
        // a concrete headline (from search/agenda/link) must apply the focus
        // even if the file was already open in this screen session (S-020
        // FR-B5, S-012 FR-9). Without it the retained ViewModel keeps its
        // "focus applied once" state and the file opens unfocused.
        // `initialFocus` is a part of the key too: "Открыть" (no focus) and
        // "Открыть с фокусом" of the same line must not share a ViewModel
        // (S-032 FR-A1).
        key = "outline:$relativePath:$refreshKey:${initialStartLine ?: -1}:$initialFocus",
        factory = OutlineViewModel.factory(
            relativePath = relativePath,
            repository = repository,
            narrowingSession = narrowingSession,
            clockRepository = clockRepository,
            engine = engine,
            initialStartLine = initialStartLine,
            initialFocus = initialFocus,
        ),
    )
    LaunchedEffect(relativePath, refreshKey) { viewModel.load() }
    val state by viewModel.state.collectAsState()
    val folding by viewModel.folding.collectAsState()
    val narrowing by viewModel.narrowing.collectAsState()
    val focusLost by viewModel.focusLost.collectAsState()
    val clockTotals by viewModel.clockTotals.collectAsState()
    val clockFailure by viewModel.clockFailure.collectAsState()
    val queryState by viewModel.queryState.collectAsState()
    // Hoisted out of the click lambda: querying resources via LocalContext inside
    // a composition callback is a lint error (LocalContextGetResourceValueCall).
    val linkNotFound = stringResource(R.string.outline_link_not_found)
    val linkExternal = stringResource(R.string.outline_link_external)
    val linkIdUnsupported = stringResource(R.string.outline_link_id_unsupported)
    val linkInvalid = stringResource(R.string.outline_link_invalid)
    val clipboard = LocalClipboardManager.current
    var linkDialog by remember { mutableStateOf<OutlineLinkDialog?>(null) }
    var scrollTarget by remember { mutableStateOf<Int?>(null) }

    val onLinkClick: (OrgLink) -> Unit = { link ->
        when (val resolved = viewModel.resolveLink(link)) {
            is ResolvedLink.File -> {
                if (resolved.path == relativePath) {
                    val line = resolved.line
                        ?: resolved.heading?.let(viewModel::headlineLine)
                    if (line != null) {
                        scrollTarget = line
                    } else {
                        linkDialog = OutlineLinkDialog(
                            linkNotFound,
                        )
                    }
                } else {
                    AppLog.event(
                        "ui.outline.link_open",
                        attributes = buildMap {
                            put("file", resolved.path)
                            resolved.line?.let { put("line", it.toString()) }
                        },
                    )
                    onOpenFileLink(resolved.path, resolved.line)
                }
            }

            is ResolvedLink.Internal -> {
                val line = viewModel.headlineLine(resolved.heading)
                if (line != null) {
                    scrollTarget = line
                } else {
                    linkDialog = OutlineLinkDialog(
                        linkNotFound,
                    )
                }
            }

            is ResolvedLink.External -> linkDialog = OutlineLinkDialog(
                message = linkExternal,
                copyText = resolved.url,
            )

            is ResolvedLink.UnsupportedId -> linkDialog = OutlineLinkDialog(
                linkIdUnsupported,
            )

            is ResolvedLink.Invalid -> linkDialog = OutlineLinkDialog(
                linkInvalid,
            )
        }
    }

    // The top-bar button always leaves the file. The system Back unwinds the
    // narrowing first: with an active narrowing (focus after a long press on a
    // row or a filter from the menu) it cancels it instead of leaving the file
    // (S-019 FR-7); the next Back leaves the file.
    val loggedBack = {
        AppLog.event("ui.outline.back")
        onBack()
    }
    // Системная «Назад» — единственный диспетчер в корне (S-026 FR-3): экран
    // сообщает, что сужение активно, и снимает его сам (M21); без сужения
    // диспетчер снимает экран.
    SideEffect {
        backGuard?.active = narrowing.isActive
        backGuard?.requestBack = {
            if (viewModel.cancelNarrowing()) {
                AppLog.event(
                    "ui.outline.narrow_cancel",
                    attributes = mapOf("file" to relativePath),
                )
            }
        }
    }
    val loggedEdit = {
        AppLog.event("ui.outline.edit")
        onEdit()
    }
    OutlineScreen(
        relativePath = relativePath,
        state = state,
        folding = folding,
        onToggleFolding = viewModel::toggleFolding,
        onCollapseAll = viewModel::collapseAll,
        onExpandAll = viewModel::expandAll,
        narrowing = narrowing,
        focusLost = focusLost,
        onSetFilter = viewModel::setFilter,
        onClearNarrowing = viewModel::clearNarrowing,
        onToggleFocus = viewModel::toggleFocus,
        onBack = loggedBack,
        onEdit = loggedEdit,
        onOpenDrawer = onOpenDrawer,
        onSearch = onSearch,
        onRetry = viewModel::retry,
        initialStartLine = initialStartLine,
        todoKeywords = todoKeywords,
        onRefile = onRefile,
        onProperties = onProperties,
        clockTotals = clockTotals,
        clockFailure = clockFailure,
        onClockIn = viewModel::clockIn,
        onClockOut = viewModel::clockOut,
        onLinkClick = onLinkClick,
        engineQuery = queryState,
        onRunEngineQuery = viewModel::runEngineQuery,
        onClearEngineQuery = viewModel::clearEngineQuery,
        onOpenEngineResult = { line -> scrollTarget = line },
        scrollTarget = scrollTarget,
        linkDialog = linkDialog,
        onDismissLinkDialog = { linkDialog = null },
        onCopyLink = { text -> clipboard.setText(AnnotatedString(text)) },
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OutlineScreen(
    relativePath: String,
    state: OutlineState,
    onBack: () -> Unit,
    folding: FoldingState = FoldingState(),
    onToggleFolding: (Headline) -> Unit = {},
    onCollapseAll: () -> Unit = {},
    onExpandAll: () -> Unit = {},
    narrowing: OutlineNarrowing = OutlineNarrowing(),
    focusLost: Boolean = false,
    onSetFilter: (OutlineFilter) -> Unit = {},
    onClearNarrowing: () -> Unit = {},
    onToggleFocus: (Headline) -> Unit = {},
    onEdit: (() -> Unit)? = null,
    onOpenDrawer: (() -> Unit)? = null,
    onSearch: (() -> Unit)? = null,
    onRetry: () -> Unit = {},
    initialStartLine: Int? = null,
    /**
     * The TODO keyword set of the app (S-021 FR-7): the done keywords get the
     * `DONE` badge, so `CANCELLED` looks like a finished task.
     */
    todoKeywords: TodoKeywordSet = TodoKeywordSet.DEFAULT,
    onRefile: ((Headline) -> Unit)? = null,
    onProperties: ((Headline) -> Unit)? = null,
    clockTotals: Map<Int, Duration> = emptyMap(),
    clockFailure: ClockFailure? = null,
    onClockIn: ((Headline) -> Unit)? = null,
    onClockOut: (() -> Unit)? = null,
    onLinkClick: (OrgLink) -> Unit = {},
    engineQuery: OutlineQueryState = OutlineQueryState.Idle,
    onRunEngineQuery: (String) -> Unit = {},
    onClearEngineQuery: () -> Unit = {},
    onOpenEngineResult: (Int) -> Unit = {},
    scrollTarget: Int? = null,
    linkDialog: OutlineLinkDialog? = null,
    onDismissLinkDialog: () -> Unit = {},
    onCopyLink: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    var engineDialogOpen by remember { mutableStateOf(false) }
    var narrowDialogOpen by remember { mutableStateOf(false) }
    val loadedDocument = (state as? OutlineState.Loaded)?.document
    val canNarrow = loadedDocument != null && loadedDocument.roots.isNotEmpty()

    if (narrowDialogOpen && loadedDocument != null) {
        val availableTodo = remember(loadedDocument) { todoKeywordsOf(loadedDocument) }
        val availableTags = remember(loadedDocument) { tagsOf(loadedDocument) }
        NarrowingDialog(
            filter = narrowing.filter,
            todoKeywords = availableTodo,
            tags = availableTags,
            onApply = { filter ->
                narrowDialogOpen = false
                onSetFilter(filter)
            },
            onReset = { onSetFilter(OutlineFilter()) },
            onClose = { narrowDialogOpen = false },
        )
    }

    if (engineDialogOpen) {
        EngineQueryDialog(
            state = engineQuery,
            onRun = { text ->
                AppLog.event("ui.outline.query_run")
                onRunEngineQuery(text)
            },
            onClose = {
                engineDialogOpen = false
                onClearEngineQuery()
            },
            onOpenResult = { line ->
                engineDialogOpen = false
                onClearEngineQuery()
                onOpenEngineResult(line)
            },
        )
    }

    linkDialog?.let { dialog ->
        AlertDialog(
            onDismissRequest = onDismissLinkDialog,
            text = { Text(text = dialog.message) },
            confirmButton = {
                if (dialog.copyText != null) {
                    TextButton(
                        onClick = {
                            onCopyLink(dialog.copyText)
                            onDismissLinkDialog()
                        },
                        modifier = Modifier.testTag("outline-link-copy"),
                    ) {
                        Text(text = stringResource(R.string.outline_link_copy))
                    }
                } else {
                    TextButton(onClick = onDismissLinkDialog) {
                        Text(text = stringResource(R.string.outline_link_close))
                    }
                }
            },
            dismissButton = if (dialog.copyText != null) {
                {
                    TextButton(onClick = onDismissLinkDialog) {
                        Text(text = stringResource(R.string.outline_link_close))
                    }
                }
            } else {
                null
            },
        )
    }
    val fileName = relativePath.substringAfterLast('/')
    val onEditAction = onEdit
    val onSearchAction = onSearch
    val drawerLabel = stringResource(R.string.drawer_open)
    val searchLabel = stringResource(R.string.files_search)
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = fileName,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    TextButton(onClick = onBack) {
                        Text(stringResource(R.string.outline_back))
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
                            Text("☰")
                        }
                    }
                    // FR-B1: search is reachable while a file is already open,
                    // right from the outline header (S-020, T-115). An icon keeps
                    // the long «Редактировать» action and the title readable.
                    if (onSearchAction != null) {
                        IconButton(
                            onClick = onSearchAction,
                            modifier = Modifier
                                .testTag("outline-search")
                                .semantics { contentDescription = searchLabel },
                        ) {
                            Text("⌕", style = MaterialTheme.typography.titleLarge)
                        }
                    }
                    if (onEditAction != null && state is OutlineState.Loaded) {
                        TextButton(onClick = onEditAction) {
                            Text(stringResource(R.string.outline_edit))
                        }
                    }
                    Box {
                        TextButton(onClick = { menuExpanded = true }) {
                            Text("⋮")
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.outline_collapse_all)) },
                                onClick = {
                                    menuExpanded = false
                                    AppLog.event("ui.outline.collapse_all")
                                    onCollapseAll()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.outline_expand_all)) },
                                onClick = {
                                    menuExpanded = false
                                    AppLog.event("ui.outline.expand_all")
                                    onExpandAll()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.outline_narrow)) },
                                onClick = {
                                    menuExpanded = false
                                    AppLog.event("ui.outline.narrow")
                                    narrowDialogOpen = true
                                },
                                enabled = canNarrow,
                                modifier = Modifier.testTag("outline-narrow"),
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.outline_engine_query)) },
                                onClick = {
                                    menuExpanded = false
                                    engineDialogOpen = true
                                },
                                modifier = Modifier.testTag("outline-engine-query"),
                            )
                            if (onClockOut != null) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.outline_clock_out)) },
                                    onClick = {
                                        menuExpanded = false
                                        AppLog.event("ui.outline.clock_out")
                                        onClockOut.invoke()
                                    },
                                    modifier = Modifier.testTag("outline-clock-out"),
                                )
                            }
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            clockFailure?.let { failure ->
                Text(
                    text = clockFailureMessage(failure),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .testTag("outline-clock-error"),
                )
            }
            if (focusLost) {
                // S-017 FR-9/US-30: the anchor did not survive the reload; the
                // filter (if any) is kept and the whole file is shown again.
                Text(
                    text = stringResource(R.string.outline_narrow_focus_lost),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .testTag("outline-focus-lost"),
                )
            }
            Box(modifier = Modifier.weight(1f)) {
                when (state) {
                    OutlineState.Loading -> LoadingContent()
                    is OutlineState.Loaded -> OutlineContent(
                        document = state.document,
                        folding = folding,
                        onToggleFolding = onToggleFolding,
                        narrowing = narrowing,
                        onClearNarrowing = onClearNarrowing,
                        onToggleFocus = onToggleFocus,
                        initialStartLine = initialStartLine,
                        onRefile = onRefile,
                        onProperties = onProperties,
                        clockTotals = clockTotals,
                        onClockIn = onClockIn,
                        onLinkClick = onLinkClick,
                        scrollTarget = scrollTarget,
                        todoKeywords = todoKeywords,
                    )
                    is OutlineState.Error -> ErrorContent(state = state, onRetry = onRetry)
                }
            }
        }
    }
}

@Composable
private fun LoadingContent() {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator()
            Spacer(Modifier.height(16.dp))
            Text(text = stringResource(R.string.outline_loading))
        }
    }
}

@Composable
private fun OutlineContent(
    document: OrgDocument,
    folding: FoldingState,
    onToggleFolding: (Headline) -> Unit,
    narrowing: OutlineNarrowing,
    onClearNarrowing: () -> Unit,
    onToggleFocus: (Headline) -> Unit,
    initialStartLine: Int?,
    onRefile: ((Headline) -> Unit)?,
    onProperties: ((Headline) -> Unit)?,
    clockTotals: Map<Int, Duration>,
    onClockIn: ((Headline) -> Unit)?,
    onLinkClick: (OrgLink) -> Unit,
    scrollTarget: Int?,
    todoKeywords: TodoKeywordSet = TodoKeywordSet.DEFAULT,
) {
    if (document.roots.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = stringResource(R.string.outline_empty_title),
                    style = MaterialTheme.typography.titleMedium,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.outline_empty_explanation),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        return
    }

    // S-012 FR-5: narrowing is applied first, folding second; row keys stay
    // `startLine`, so folding survives inside a narrowed tree.
    val narrowedRoots = remember(document, narrowing) {
        AppLog.measure(PERF_OUTLINE_NARROW) { narrowing.narrow(document.roots) }
    }
    val entries = remember(narrowedRoots, folding) {
        AppLog.measure(PERF_OUTLINE_FLATTEN) { OutlineTree.flatten(narrowedRoots, folding.collapsed) }
    }
    // Row highlight follows the re-resolved anchor, not the stale line hint
    // (S-017 FR-2): after a reload the focal headline may have moved.
    val focusedLine = remember(document, narrowing.focus) {
        narrowing.focus?.let { anchor -> resolveFocus(document.roots, anchor)?.startLine }
    }
    val listState = rememberLazyListState()
    LaunchedEffect(scrollTarget, entries) {
        val target = scrollTarget ?: return@LaunchedEffect
        if (entries.isEmpty()) return@LaunchedEffect
        val index = entries.indexOfFirst { entry -> entry.headline.startLine >= target }
            .let { found -> if (found >= 0) found else entries.lastIndex }
        listState.animateScrollToItem(index)
    }
    LaunchedEffect(entries, initialStartLine) {
        if (initialStartLine == null || entries.isEmpty()) return@LaunchedEffect
        val index = entries.indexOfFirst { entry ->
            entry.headline.startLine >= initialStartLine
        }.let { found -> if (found >= 0) found else entries.lastIndex }
        listState.scrollToItem(index)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        if (narrowing.isActive) {
            NarrowingBanner(
                narrowing = narrowing,
                onClear = onClearNarrowing,
            )
        }
        if (entries.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = stringResource(R.string.outline_narrow_empty_title),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.outline_narrow_empty_explanation),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    TextButton(
                        onClick = onClearNarrowing,
                        modifier = Modifier.testTag("outline-narrow-empty-reset"),
                    ) {
                        Text(stringResource(R.string.outline_narrow_reset))
                    }
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(vertical = 8.dp),
            ) {
                items(
                    items = entries,
                    key = { entry -> entry.headline.startLine },
                ) { entry ->
                    OutlineRow(
                        entry = entry,
                        isCollapsed = folding.isCollapsed(entry.headline),
                        isFocused = focusedLine == entry.headline.startLine,
                        onToggle = onToggleFolding,
                        onToggleFocus = onToggleFocus,
                        onRefile = onRefile,
                        onProperties = onProperties,
                        onClockIn = onClockIn,
                        clockTotal = clockTotals[entry.headline.startLine],
                        onLinkClick = onLinkClick,
                        todoKeywords = todoKeywords,
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }
    }
}

/**
 * Banner of an active narrowing/focus (S-012 FR-8): what is narrowed and a
 * one-tap "show the whole file".
 */
@Composable
private fun NarrowingBanner(
    narrowing: OutlineNarrowing,
    onClear: () -> Unit,
) {
    val filter = narrowing.filter
    val parts = mutableListOf<String>()
    // The title comes straight from the anchor so the banner is right even
    // before the anchor is re-resolved (S-017 FR-2, T-100).
    narrowing.focus?.let { anchor ->
        val title = anchor.title
        parts += stringResource(R.string.outline_narrow_banner_focus, title.ifEmpty { UNTITLED })
    }
    if (filter.isActive) {
        val criteria = mutableListOf<String>()
        if (filter.todoKeywords.isNotEmpty()) {
            criteria += filter.todoKeywords.sorted().joinToString(", ")
        }
        if (filter.tags.isNotEmpty()) {
            criteria += filter.tags.sorted().joinToString(" ") { tag -> ":$tag:" }
        }
        filter.priority?.let { priority ->
            criteria += stringResource(R.string.outline_priority, priority.toString())
        }
        filter.text?.trim()?.takeIf { it.isNotEmpty() }?.let { text ->
            criteria += stringResource(R.string.outline_narrow_text_value, text)
        }
        parts += stringResource(
            R.string.outline_narrow_banner_filter,
            criteria.joinToString(", "),
        )
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .testTag("outline-narrow-banner"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = parts.joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f),
        )
        TextButton(
            onClick = onClear,
            modifier = Modifier.testTag("outline-narrow-show-all"),
        ) {
            Text(stringResource(R.string.outline_narrow_show_all))
        }
    }
}

/** Unique TODO keywords of [document], sorted; values drive the dialog chips. */
private fun todoKeywordsOf(document: OrgDocument): List<String> =
    document.roots
        .flatMap { headline -> headline.flattenAll() }
        .mapNotNull { headline -> headline.todoKeyword }
        .distinct()
        .sorted()

/** Unique tags of [document], sorted; values drive the dialog chips. */
private fun tagsOf(document: OrgDocument): List<String> =
    document.roots
        .flatMap { headline -> headline.flattenAll() }
        .flatMap { headline -> headline.tags }
        .distinct()
        .sorted()

private fun Headline.flattenAll(): List<Headline> = listOf(this) + children.flatMap { it.flattenAll() }

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
private fun OutlineRow(
    entry: OutlineEntry,
    isCollapsed: Boolean,
    isFocused: Boolean,
    onToggle: (Headline) -> Unit,
    onToggleFocus: (Headline) -> Unit,
    onRefile: ((Headline) -> Unit)?,
    onProperties: ((Headline) -> Unit)?,
    onClockIn: ((Headline) -> Unit)?,
    clockTotal: Duration?,
    onLinkClick: (OrgLink) -> Unit,
    todoKeywords: TodoKeywordSet = TodoKeywordSet.DEFAULT,
) {
    val headline = entry.headline
    val indentSteps = OutlineTree.indentLevel(headline.level)
    var refileMenuOpen by remember { mutableStateOf(false) }
    // Шеврон — кнопка свёртки/развёртки; подпись нужна для скринридера.
    val foldDescription = stringResource(
        if (isCollapsed) R.string.outline_expand_subtree else R.string.outline_collapse_subtree,
    )

    Box {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("outline-row-${headline.startLine}")
                // Единая модель жестов (S-032 FR-C1): короткий тап открывает
                // меню строки, долгий тап сужает дерево до заголовка и его
                // потомков. Повторный долгий тап по тому же заголовку снимает
                // фокус и возвращает всё дерево (US-35).
                .combinedClickable(
                    onClick = { refileMenuOpen = true },
                    onLongClick = {
                        // state — по фокусу ДО toggle (S-032 FR-C1).
                        AppLog.event(
                            "ui.outline.row.focus_toggle",
                            attributes = mapOf(
                                "line" to headline.startLine.toString(),
                                "state" to if (isFocused) "widen" else "narrow",
                            ),
                        )
                        onToggleFocus(headline)
                    },
                )
                .padding(
                    start = 8.dp + (indentSteps * 16).dp,
                    end = 12.dp,
                    top = 8.dp,
                    bottom = 8.dp,
                ),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (entry.hasChildren) {
                    // Шеврон — своя кнопка свёртки/развёртки: короткий тап по
                    // строке открывает меню, долгий сужает дерево, поэтому
                    // folding живёт здесь. Вложенный clickable перехватывает
                    // жест — строка при этом не реагирует (S-032 FR-C2).
                    Text(
                        text = if (isCollapsed) "▸" else "▾",
                        modifier = Modifier
                            .width(18.dp)
                            .clickable { onToggle(headline) }
                            .semantics {
                                contentDescription = foldDescription
                            }
                            .testTag("outline-fold-${headline.startLine}"),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Spacer(Modifier.width(18.dp))
                }

                headline.todoKeyword?.let { keyword ->
                    TodoBadgeChip(keyword, todoKeywords)
                    Spacer(Modifier.width(6.dp))
                }

                val titleLinks = remember(headline.title) {
                    OrgLinkParser.parse(headline.title)
                }
                Text(
                    text = if (titleLinks.isEmpty()) {
                        AnnotatedString(headline.title.ifEmpty { UNTITLED })
                    } else {
                        linkedTitle(headline.title, titleLinks, onLinkClick)
                    },
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )

                headline.priority?.let { priority ->
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.outline_priority, priority.toString()),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            if (headline.tags.isNotEmpty()) {
                FlowRow(
                    modifier = Modifier.padding(start = 18.dp, top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    headline.tags.forEach { tag -> TagChip(tag) }
                }
            }

            headline.planning?.let { planning ->
                PlanningSummary(planning)
            }

            // Sum of the closed clock intervals inside the subtree (T-052,
            // T-142). A zero total is not interesting: there is nothing to
            // show, and the line would only add noise to every row.
            clockTotal?.takeIf { total -> !total.isZero }?.let { total ->
                Text(
                    text = stringResource(
                        R.string.outline_clock_total,
                        ClockEngine.formatDuration(total),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(start = 18.dp, top = 4.dp)
                        .testTag("outline-clock-${headline.startLine}"),
                )
            }

            if (headline.body.isNotBlank()) {
                // The body of the headline: its own text, read-only. It lets
                // the user skim the note in the tree without opening the editor.
                BodySection(headline)
            }

            if (headline.properties.isNotEmpty()) {
                PropertiesSection(headline)
            }
        }

        DropdownMenu(
            expanded = refileMenuOpen,
            onDismissRequest = { refileMenuOpen = false },
        ) {
            DropdownMenuItem(
                text = {
                    Text(
                        stringResource(
                            if (isFocused) {
                                R.string.outline_narrow_unfocus
                            } else {
                                R.string.outline_narrow_focus
                            },
                        ),
                    )
                },
                onClick = {
                    refileMenuOpen = false
                    onToggleFocus(headline)
                },
                modifier = Modifier.testTag("outline-focus-${headline.startLine}"),
            )
            if (entry.hasChildren) {
                // Свёртка/развёртка доступна и в меню: шеврон на экране мелкий,
                // а долгий тап по строке сужает дерево (S-032 FR-C3).
                DropdownMenuItem(
                    text = {
                        Text(
                            stringResource(
                                if (isCollapsed) {
                                    R.string.outline_expand_subtree
                                } else {
                                    R.string.outline_collapse_subtree
                                },
                            ),
                        )
                    },
                    onClick = {
                        refileMenuOpen = false
                        onToggle(headline)
                    },
                    modifier = Modifier.testTag("outline-fold-menu-${headline.startLine}"),
                )
            }
            if (onClockIn != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.outline_clock_in)) },
                    onClick = {
                        refileMenuOpen = false
                        AppLog.event(
                            "ui.outline.clock_in",
                            attributes = mapOf("line" to headline.startLine.toString()),
                        )
                        onClockIn.invoke(headline)
                    },
                    modifier = Modifier.testTag("outline-clock-in-${headline.startLine}"),
                )
            }
            if (onRefile != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.outline_refile)) },
                    onClick = {
                        refileMenuOpen = false
                        AppLog.event(
                            "ui.outline.refile",
                            attributes = mapOf("line" to headline.startLine.toString()),
                        )
                        onRefile.invoke(headline)
                    },
                    modifier = Modifier.testTag("outline-refile-${headline.startLine}"),
                )
            }
            if (onProperties != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.outline_properties)) },
                    onClick = {
                        refileMenuOpen = false
                        AppLog.event(
                            "ui.outline.properties",
                            attributes = mapOf("line" to headline.startLine.toString()),
                        )
                        onProperties.invoke(headline)
                    },
                    modifier = Modifier.testTag("outline-properties-${headline.startLine}"),
                )
            }
        }
    }
}

@Composable
private fun linkedTitle(
    title: String,
    links: List<OrgLink>,
    onLinkClick: (OrgLink) -> Unit,
): AnnotatedString {
    val style = SpanStyle(
        color = MaterialTheme.colorScheme.primary,
        textDecoration = TextDecoration.Underline,
    )
    return buildAnnotatedString {
        var cursor = 0
        for (link in links) {
            if (link.start > cursor) append(title.substring(cursor, link.start))
            val annotation = LinkAnnotation.Clickable(
                tag = "${link.start}:${link.target}",
                styles = TextLinkStyles(style = style),
                linkInteractionListener = LinkInteractionListener { onLinkClick(link) },
            )
            withLink(annotation) { append(title.substring(link.start, link.end)) }
            cursor = link.end
        }
        if (cursor < title.length) append(title.substring(cursor))
    }
}

@Composable
private fun clockFailureMessage(failure: ClockFailure): String = stringResource(
    when (failure) {
        ClockFailure.NOT_FOUND -> R.string.clock_error_not_found
        ClockFailure.ALREADY_CLOCKED -> R.string.clock_error_already
        ClockFailure.NO_ACTIVE_CLOCK -> R.string.clock_error_no_active
        ClockFailure.MALFORMED_LOGBOOK -> R.string.clock_error_malformed
        ClockFailure.MIRROR_STALE -> R.string.clock_error_stale
        ClockFailure.CONFLICT -> R.string.clock_error_conflict
        ClockFailure.FILE_MISSING -> R.string.clock_error_missing
        ClockFailure.SAVE_ERROR -> R.string.clock_error_save
        ClockFailure.LOAD_FAILED -> R.string.clock_error_load
    },
)

@Composable
private fun TodoBadgeChip(keyword: String, keywords: TodoKeywordSet) {
    val badge = TodoBadges.badgeOf(keyword, keywords) ?: return
    val colors = when (badge) {
        TodoBadge.TODO -> MaterialTheme.colorScheme.primaryContainer to
            MaterialTheme.colorScheme.onPrimaryContainer

        TodoBadge.NEXT -> MaterialTheme.colorScheme.tertiaryContainer to
            MaterialTheme.colorScheme.onTertiaryContainer

        TodoBadge.WAITING -> MaterialTheme.colorScheme.secondaryContainer to
            MaterialTheme.colorScheme.onSecondaryContainer

        TodoBadge.DONE -> MaterialTheme.colorScheme.surfaceVariant to
            MaterialTheme.colorScheme.onSurfaceVariant

        TodoBadge.OTHER -> MaterialTheme.colorScheme.surfaceVariant to
            MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        color = colors.first,
        contentColor = colors.second,
        shape = RoundedCornerShape(50),
    ) {
        Text(
            text = keyword,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun TagChip(tag: String) {
    Surface(
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surfaceVariant,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    ) {
        Text(
            text = ":$tag:",
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun PlanningSummary(planning: Planning) {
    val scheduledValue = planning.scheduled
    val scheduled = if (scheduledValue != null) {
        stringResource(R.string.outline_planning_scheduled, scheduledValue)
    } else {
        null
    }
    val deadlineValue = planning.deadline
    val deadline = if (deadlineValue != null) {
        stringResource(R.string.outline_planning_deadline, deadlineValue)
    } else {
        null
    }
    val closedValue = planning.closed
    val closed = if (closedValue != null) {
        stringResource(R.string.outline_planning_closed, closedValue)
    } else {
        null
    }
    val parts = listOfNotNull(scheduled, deadline, closed)
    if (parts.isNotEmpty()) {
        Text(
            text = parts.joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 18.dp, top = 4.dp),
        )
    }
}

@Composable
private fun BodySection(headline: Headline) {
    var expanded by remember(headline.startLine) { mutableStateOf(false) }
    val lines = remember(headline.body) { headline.body.lines() }
    val collapsible = lines.size > BODY_PREVIEW_LINES

    Text(
        text = headline.body,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .padding(start = 18.dp, top = 4.dp)
            .testTag("outline-body-${headline.startLine}"),
        maxLines = if (expanded) Int.MAX_VALUE else BODY_PREVIEW_LINES,
        overflow = TextOverflow.Ellipsis,
    )

    if (collapsible) {
        TextButton(
            onClick = { expanded = !expanded },
            contentPadding = PaddingValues(horizontal = 0.dp, vertical = 0.dp),
            modifier = Modifier.padding(start = 12.dp, top = 2.dp),
        ) {
            Text(
                text = if (expanded) {
                    stringResource(R.string.outline_body_hide)
                } else {
                    stringResource(R.string.outline_body_show)
                },
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}

@Composable
private fun PropertiesSection(headline: Headline) {
    var expanded by remember(headline.startLine) { mutableStateOf(false) }

    TextButton(
        onClick = { expanded = !expanded },
        contentPadding = PaddingValues(horizontal = 0.dp, vertical = 0.dp),
        modifier = Modifier.padding(start = 12.dp, top = 2.dp),
    ) {
        Text(
            text = if (expanded) {
                stringResource(R.string.outline_properties_hide)
            } else {
                stringResource(R.string.outline_properties_show, headline.properties.size)
            },
            style = MaterialTheme.typography.labelMedium,
        )
    }

    if (expanded) {
        Column(modifier = Modifier.padding(start = 18.dp, bottom = 4.dp)) {
            for ((key, value) in headline.properties) {
                Text(
                    text = ":$key: $value",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ErrorContent(state: OutlineState.Error, onRetry: () -> Unit) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(24.dp),
        ) {
            Text(
                text = stringResource(R.string.outline_error_title),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(
                    when (state.reason) {
                        OutlineErrorReason.ROOT_ID_MISSING -> R.string.outline_error_root_id
                        OutlineErrorReason.NOT_IN_MIRROR -> R.string.outline_error_not_in_mirror
                        OutlineErrorReason.PARSER_UNAVAILABLE -> R.string.parser_unavailable
                        OutlineErrorReason.READ_ERROR -> R.string.outline_error_read
                    },
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            state.message?.let { detail ->
                Spacer(Modifier.height(4.dp))
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
            Spacer(Modifier.height(16.dp))
            Button(onClick = onRetry) {
                Text(stringResource(R.string.outline_retry))
            }
        }
    }
}

private const val UNTITLED = "—"

/**
 * How many lines of the body a row shows before the ellipsis.
 *
 * The body is a preview, not the full note: the editor remains the place
 * where the text is edited and read in full.
 */
private const val BODY_PREVIEW_LINES = 3

/** Timings of the outline presentation steps (S-013: где тормозит на большом файле). */
private const val PERF_OUTLINE_NARROW = "perf.outline.narrow"
private const val PERF_OUTLINE_FLATTEN = "perf.outline.flatten"

/** Payload for the link action dialog shown instead of following a link. */
data class OutlineLinkDialog(
    val message: String,
    val copyText: String? = null,
)

@Preview(showBackground = true)
@Composable
private fun OutlineScreenPreview() {
    // Документ для превью собирается вручную: нативная библиотека Rust-ядра в
    // Android Studio Preview недоступна, а превью не должны зависеть от неё
    // (ADR-0017). Значения повторяют маленький todo.org.
    val document = OrgDocument(
        path = "todo.org",
        lines = 5,
        roots = listOf(
            Headline(
                level = 1,
                title = "Fix the door handle",
                todoKeyword = "TODO",
                priority = 'A',
                tags = listOf("home", "chore"),
                planning = Planning(
                    scheduled = "<2026-03-01 Sun>",
                    deadline = "<2026-04-30 Thu>",
                ),
                body = "The handle keeps falling off.",
                startLine = 0,
                endLine = 4,
                children = listOf(
                    Headline(
                        level = 2,
                        title = "Measure the screw size",
                        todoKeyword = "DONE",
                        tags = listOf("home"),
                        body = "M4 x 30 mm.",
                        startLine = 3,
                        endLine = 4,
                    ),
                ),
            ),
            Headline(
                level = 1,
                title = "Проект",
                tags = listOf("работа"),
                startLine = 4,
                endLine = 5,
            ),
        ),
    )
    AndromacsTheme {
        OutlineScreen(
            relativePath = "todo.org",
            state = OutlineState.Loaded(document),
            onBack = {},
        )
    }
}

/**
 * Engine-backed outline query (S-011 FR-7/T-066): runs an org MATCH string
 * through `outline/query` and jumps to a matching headline. The document itself
 * stays native, so an unavailable or failing engine never hides the outline
 * (ADR-0005).
 */
@Composable
private fun EngineQueryDialog(
    state: OutlineQueryState,
    onRun: (String) -> Unit,
    onClose: () -> Unit,
    onOpenResult: (Int) -> Unit,
) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(text = stringResource(R.string.outline_query_title)) },
        text = {
            Column(modifier = Modifier.testTag("outline-query-dialog")) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    label = { Text(text = stringResource(R.string.outline_query_hint)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("outline-query-input"),
                )
                Spacer(Modifier.height(8.dp))
                when (val current = state) {
                    OutlineQueryState.Idle -> Unit
                    is OutlineQueryState.Loading -> Text(
                        text = stringResource(R.string.outline_query_loading),
                        style = MaterialTheme.typography.bodySmall,
                    )

                    OutlineQueryState.Unavailable -> Text(
                        text = stringResource(R.string.outline_query_unavailable),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )

                    is OutlineQueryState.Failed -> Text(
                        text = current.message?.let {
                            stringResource(R.string.outline_query_failed_detail, it)
                        } ?: stringResource(R.string.outline_query_failed),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )

                    is OutlineQueryState.Results -> {
                        if (current.items.isEmpty()) {
                            Text(
                                text = stringResource(R.string.outline_query_empty),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        } else {
                            if (current.truncated) {
                                Text(
                                    text = stringResource(R.string.outline_query_truncated),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            LazyColumn(modifier = Modifier.testTag("outline-query-results")) {
                                items(current.items) { item ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = "${item.title} · " +
                                                    stringResource(
                                                        R.string.outline_query_result_line,
                                                        item.startLine + 1,
                                                    ),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        },
                                        onClick = { onOpenResult(item.startLine) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onRun(text) },
                enabled = state !is OutlineQueryState.Loading,
                modifier = Modifier.testTag("outline-query-run"),
            ) {
                Text(text = stringResource(R.string.outline_query_run))
            }
        },
        dismissButton = {
            TextButton(onClick = onClose) {
                Text(text = stringResource(R.string.outline_query_close))
            }
        },
    )
}

/**
 * Narrowing dialog (S-012 FR-7, T-070): sparse-tree criteria built from the
 * values of the open document — TODO keywords, tags, a priority and a title
 * substring. "Применить" narrows and closes, "Сбросить" clears the filter but
 * keeps the dialog open so the user can pick new criteria.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NarrowingDialog(
    filter: OutlineFilter,
    todoKeywords: List<String>,
    tags: List<String>,
    onApply: (OutlineFilter) -> Unit,
    onReset: () -> Unit,
    onClose: () -> Unit,
) {
    var selectedTodo by remember(filter) { mutableStateOf(filter.todoKeywords) }
    var selectedTags by remember(filter) { mutableStateOf(filter.tags) }
    var selectedPriority by remember(filter) { mutableStateOf(filter.priority) }
    var text by remember(filter) { mutableStateOf(filter.text.orEmpty()) }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(text = stringResource(R.string.outline_narrow_title)) },
        text = {
            Column(modifier = Modifier.testTag("outline-narrow-dialog")) {
                if (todoKeywords.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.outline_narrow_todo),
                        style = MaterialTheme.typography.labelMedium,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        todoKeywords.forEach { keyword ->
                            FilterChip(
                                selected = keyword in selectedTodo,
                                onClick = {
                                    selectedTodo = if (keyword in selectedTodo) {
                                        selectedTodo - keyword
                                    } else {
                                        selectedTodo + keyword
                                    }
                                },
                                label = { Text(keyword) },
                                modifier = Modifier.testTag("outline-narrow-todo-$keyword"),
                            )
                        }
                    }
                }
                if (tags.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.outline_narrow_tags),
                        style = MaterialTheme.typography.labelMedium,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        tags.forEach { tag ->
                            FilterChip(
                                selected = tag in selectedTags,
                                onClick = {
                                    selectedTags = if (tag in selectedTags) {
                                        selectedTags - tag
                                    } else {
                                        selectedTags + tag
                                    }
                                },
                                label = { Text(":$tag:") },
                                modifier = Modifier.testTag("outline-narrow-tag-$tag"),
                            )
                        }
                    }
                }
                Text(
                    text = stringResource(R.string.outline_narrow_priority_label),
                    style = MaterialTheme.typography.labelMedium,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PRIORITY_CHOICES.forEach { priority ->
                        FilterChip(
                            selected = selectedPriority == priority,
                            onClick = {
                                selectedPriority = if (selectedPriority == priority) {
                                    null
                                } else {
                                    priority
                                }
                            },
                            label = { Text(stringResource(R.string.outline_priority, "$priority")) },
                            modifier = Modifier.testTag("outline-narrow-priority-$priority"),
                        )
                    }
                }
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    label = { Text(text = stringResource(R.string.outline_narrow_text_hint)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("outline-narrow-input"),
                )
            }
        },
        confirmButton = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(
                    onClick = {
                        selectedTodo = emptySet()
                        selectedTags = emptySet()
                        selectedPriority = null
                        text = ""
                        onReset()
                    },
                    modifier = Modifier.testTag("outline-narrow-reset"),
                ) {
                    Text(text = stringResource(R.string.outline_narrow_reset))
                }
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = {
                        onApply(
                            OutlineFilter(
                                todoKeywords = selectedTodo,
                                tags = selectedTags,
                                priority = selectedPriority,
                                text = text.trim().takeIf { it.isNotEmpty() },
                            ),
                        )
                    },
                    modifier = Modifier.testTag("outline-narrow-apply"),
                ) {
                    Text(text = stringResource(R.string.outline_narrow_apply))
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onClose,
                modifier = Modifier.testTag("outline-narrow-cancel"),
            ) {
                Text(text = stringResource(R.string.outline_narrow_cancel))
            }
        },
    )
}

private val PRIORITY_CHOICES = listOf('A', 'B', 'C')
