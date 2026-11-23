package com.example.andromacs.feature.occur

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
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
import com.example.andromacs.feature.mx.MxCommand
import com.example.andromacs.feature.mx.MxCommands
import com.example.andromacs.feature.mx.MxFab
import com.example.andromacs.feature.mx.MxPaletteSheet
import com.example.andromacs.feature.mx.MxQuickPanel
import com.example.andromacs.feature.outline.OutlineDocumentRepository
import com.example.andromacs.ui.navigation.RightDrawerHost
import com.example.andromacs.ui.navigation.Screen
import com.example.andromacs.ui.theme.AppMono

/**
 * Route of the `*Occur*` screen (S-041 FR-O3/O4/O7/O9, T-239; ред. M54 dogfood,
 * T-242). The ViewModel is activity-scoped under the single key `occur` (one
 * slot — one screen identity): jumping to the source and back finds the same
 * results.
 *
 * `*Occur*` is a full buffer (FR-O9): the M-x FAB/palette, the left drawer
 * (☰/swipe) and the right quick menu (swipe) are wired exactly like the outline
 * (S-038 FR-G3/G4); the panel openness is hoisted in AppRoot.
 *
 * @param onBack pop (✕ in the top bar; the system Back is the root dispatcher)
 * @param onJump push of the jump target (FR-O4 ред.: scroll-only, no narrowing);
 *   «Назад» returns here in ONE step
 * @param onOpenDrawer opens the left panel (☰/left-to-right swipe, `list-buffers`);
 *   `null` (wide screen / direct calls) — no hamburger
 * @param quickPanelOpen right quick-menu openness, hoisted in AppRoot (FR-O9)
 * @param onSwitchToBuffer `switch-to-buffer` → the hoisted buffer sheet
 * @param onKillBuffer `kill-buffer` → kill the `*Occur*` slot (AppRoot pop)
 */
@Composable
fun OccurRoute(
    registry: BufferRegistry,
    repository: OutlineDocumentRepository? = null,
    onBack: () -> Unit,
    onJump: (Screen) -> Unit,
    onOpenDrawer: (() -> Unit)? = null,
    quickPanelOpen: Boolean = false,
    onOpenQuickPanel: () -> Unit = {},
    onCloseQuickPanel: () -> Unit = {},
    onSwitchToBuffer: (() -> Unit)? = null,
    onKillBuffer: (() -> Unit)? = null,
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
        onOpenDrawer = onOpenDrawer,
        quickPanelOpen = quickPanelOpen,
        onOpenQuickPanel = onOpenQuickPanel,
        onCloseQuickPanel = onCloseQuickPanel,
        onSwitchToBuffer = onSwitchToBuffer,
        onKillBuffer = onKillBuffer,
        modifier = modifier,
    )
}

/**
 * The `*Occur*` buffer screen (S-041 FR-O3/§7, T-239; FR-O9 ред. M54 dogfood,
 * T-242): top bar «*Occur*» + ☰ (left panel) + ✕, subtitle «N совпадений в
 * <файл>» (+ truncation note), the stale banner (FR-O6) and the match list —
 * 1-based monospace line number + the line text with the match spans highlighted
 * on `primaryContainer` (the S-037 FR-S3 pattern). Loading/empty/unavailable are
 * explained states; an invalid regex never reaches this screen (FR-O1).
 *
 * Buffer parity (FR-O9): the M-x FAB ([MxFab], `occur-mx-fab`) overlays the
 * content area and opens the [MxPaletteSheet] with [MxCommands.forOccur] (3
 * buffer commands); a right-to-left swipe opens the right quick menu
 * ([RightDrawerHost] + [MxQuickPanel] with [MxCommands.QUICK_OCCUR]), a
 * left-to-right swipe closes it or opens the left drawer — the OutlineScreen
 * gesture pattern (S-038 FR-G3/G4: the horizontal detector consumes before the
 * parent drawer's anchoredDraggable, the list scroll/taps are untouched). The
 * quick-panel openness is hoisted in AppRoot; «Назад» closes it first
 * (BackOutcome.CloseQuickPanel, priorities unchanged).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OccurScreen(
    state: OccurUiState,
    onClose: () -> Unit,
    onJump: (OccurMatch) -> Unit,
    onOpenDrawer: (() -> Unit)? = null,
    quickPanelOpen: Boolean = false,
    onOpenQuickPanel: () -> Unit = {},
    onCloseQuickPanel: () -> Unit = {},
    onSwitchToBuffer: (() -> Unit)? = null,
    onKillBuffer: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val closeLabel = stringResource(R.string.drawer_buffer_close)
    val drawerLabel = stringResource(R.string.drawer_open)

    // ------------------------------------------------------------------
    // M-x palette of the buffer (S-041 FR-O9, T-242): the three buffer
    // commands; the dispatcher mirrors the outline runMxCommand (target=buffer).
    // ------------------------------------------------------------------
    val mxCommands = remember { MxCommands.forOccur() }
    var mxSheetOpen by rememberSaveable { mutableStateOf(false) }
    val runMxCommand: (MxCommand) -> Unit = { command ->
        when (command.id) {
            MxCommands.KILL_BUFFER -> onKillBuffer?.invoke()
            MxCommands.LIST_BUFFERS -> onOpenDrawer?.invoke()
            MxCommands.SWITCH_TO_BUFFER -> onSwitchToBuffer?.invoke()
        }
        // FR-O9/FR-M2: управление буферами — target=buffer; запрос палитры не
        // логируется (приватность, паттерн S-038 FR-M4).
        AppLog.event(
            "ui.mx.command",
            attributes = mapOf("id" to command.id, "target" to "buffer"),
        )
    }
    if (mxSheetOpen) {
        MxPaletteSheet(
            commands = mxCommands,
            onDismiss = { mxSheetOpen = false },
            onCommand = { command ->
                mxSheetOpen = false
                runMxCommand(command)
            },
        )
    }

    // S-038 FR-G3/FR-G4 (ред. T-228), FR-O9: horizontal swipe on the screen root
    // (the OutlineScreen pattern, порог ≈56.dp). Right-to-left opens the quick
    // RIGHT panel; left-to-right closes it when open, otherwise opens the left
    // drawer. Keyed by quickPanelOpen so the branches see the fresh panel state;
    // the AppRoot callbacks read stable state holders (no stale captures).
    val swipeThresholdPx = with(LocalDensity.current) { 56.dp.toPx() }
    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("occur-screen")
            .pointerInput(quickPanelOpen) {
                var totalDrag = 0f
                detectHorizontalDragGestures(
                    onDragStart = { totalDrag = 0f },
                    onDragCancel = { totalDrag = 0f },
                    onDragEnd = {
                        if (totalDrag < -swipeThresholdPx) {
                            if (!quickPanelOpen) {
                                onOpenQuickPanel()
                                AppLog.event(
                                    "ui.occur.quick_open",
                                    attributes = mapOf("screen" to "occur"),
                                )
                            }
                        } else if (totalDrag > swipeThresholdPx) {
                            if (quickPanelOpen) onCloseQuickPanel() else onOpenDrawer?.invoke()
                        }
                        totalDrag = 0f
                    },
                    onHorizontalDrag = { _, dragAmount -> totalDrag += dragAmount },
                )
            },
    ) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = stringResource(R.string.occur_title),
                            fontFamily = AppMono,
                        )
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
            // FR-O9: the M-x FAB overlays the content/list area (bottom-end,
            // outside the LazyColumn — the list scroll is never intercepted,
            // S-038 FR-M1/NFR-2). It is available in every state: the buffer
            // commands (list/switch/kill) apply to the session, not the matches.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
            ) {
                when (state) {
                    OccurUiState.Loading -> Box(
                        modifier = Modifier.fillMaxSize(),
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
                        modifier = Modifier.fillMaxSize(),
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
                        modifier = Modifier.fillMaxSize(),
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
                        Column(modifier = Modifier.fillMaxSize()) {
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
                MxFab(
                    testTag = "occur-mx-fab",
                    onOpen = {
                        mxSheetOpen = true
                        AppLog.event("ui.mx.open", attributes = mapOf("screen" to "occur"))
                    },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(16.dp),
                )
            }
        }
        // S-038 FR-G3 (ред. T-228), FR-O9: the right quick menu overlays the
        // content (the AgendaScreen/OutlineScreen pattern); openness hoisted in
        // AppRoot, «Назад» closes it first (CloseQuickPanel). The composition is
        // QUICK_OCCUR — the same three buffer commands as the FAB palette.
        RightDrawerHost(
            open = quickPanelOpen,
            onClose = onCloseQuickPanel,
            scrimTag = "occur-quick-panel-scrim",
            panelTag = "occur-quick-panel",
        ) {
            MxQuickPanel(
                commands = MxCommands.QUICK_OCCUR,
                onClose = onCloseQuickPanel,
                onCommand = { command ->
                    onCloseQuickPanel()
                    runMxCommand(command)
                },
            )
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