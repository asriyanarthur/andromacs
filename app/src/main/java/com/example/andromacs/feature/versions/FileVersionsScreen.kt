package com.example.andromacs.feature.versions

import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.andromacs.R
import com.example.andromacs.core.editor.EmacsMotion
import com.example.andromacs.core.editor.ListMotionDocument
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.parser.TextFind
import com.example.andromacs.feature.editor.EditorSaveRepository
import com.example.andromacs.feature.mx.MxCommands
import com.example.andromacs.feature.mx.MxPaletteSheet
import com.example.andromacs.ui.edit.KillRing
import com.example.andromacs.ui.edit.Regions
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
import com.example.andromacs.ui.theme.AppMono
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Versions list route (S-035 FR-E, T-194): reads the history of one file, opens
 * the read-only view of a version. Emacs-клавиатуры здесь нет: список версий —
 * не буфер и не список Emacs (P-003 §7); поверхность «версия» — сам просмотр
 * снимка ([VersionViewScreen], S-058).
 */
@Composable
fun FileVersionsRoute(
    relativePath: String,
    history: VersionHistory,
    saveRepository: EditorSaveRepository,
    onBack: () -> Unit,
    onOpenVersion: (String) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewModel: FileVersionsViewModel = viewModel(
        key = FileVersionsViewModel.viewModelKey(relativePath),
        factory = FileVersionsViewModel.factory(relativePath, history, saveRepository),
    )
    val state by viewModel.state.collectAsState()
    val notice by viewModel.notice.collectAsState()
    LaunchedEffect(relativePath) { viewModel.load() }

    FileVersionsScreen(
        relativePath = relativePath,
        state = state,
        notice = notice,
        onBack = onBack,
        onOpenVersion = onOpenVersion,
        onOpenSettings = onOpenSettings,
        onResetHistory = viewModel::resetHistory,
        modifier = modifier,
    )
}

/** List of versions of one file, newest first. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FileVersionsScreen(
    relativePath: String,
    state: FileVersionsUiState,
    notice: VersionsNotice? = null,
    onBack: () -> Unit = {},
    onOpenVersion: (String) -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onResetHistory: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.versions_title),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    TextButton(onClick = onBack) {
                        Text(text = stringResource(R.string.versions_back))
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
            noticeMessage(notice)?.let { message ->
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (notice == VersionsNotice.Restored) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.error
                    },
                    modifier = Modifier
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .testTag("versions-notice"),
                )
            }
            when (state) {
                FileVersionsUiState.Loading -> LoadingBlock(stringResource(R.string.versions_loading))

                is FileVersionsUiState.Versions -> {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("versions-list"),
                    ) {
                        itemsIndexed(state.items) { index, item ->
                            VersionRow(
                                item = item,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("versions-item-$index")
                                    .clickable { onOpenVersion(item.hash) },
                            )
                            HorizontalDivider()
                        }
                        item {
                            Text(
                                text = stringResource(R.string.versions_uninstall_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                    }
                }

                is FileVersionsUiState.Empty -> MessageBlock(
                    text = stringResource(R.string.versions_empty),
                    testTag = "versions-empty",
                )

                FileVersionsUiState.Disabled -> MessageBlock(
                    text = stringResource(R.string.versions_disabled),
                    testTag = "versions-disabled",
                    action = stringResource(R.string.versions_enable) to onOpenSettings,
                    actionTag = "versions-enable",
                )

                FileVersionsUiState.Unavailable -> MessageBlock(
                    text = stringResource(R.string.versions_unavailable),
                    testTag = "versions-unavailable",
                )

                is FileVersionsUiState.Error -> {
                    val message = state.message
                        ?.takeIf { it.isNotBlank() }
                        ?.let { stringResource(R.string.versions_error, it) }
                        ?: stringResource(R.string.versions_error_generic)
                    MessageBlock(
                        text = message,
                        testTag = "versions-error",
                        action = if (state.canReset) {
                            stringResource(R.string.versions_reset) to onResetHistory
                        } else {
                            null
                        },
                        actionTag = "versions-reset",
                    )
                }
            }
        }
    }
}

/** One version row: `date · #short` plus the commit message (S-035 §7). */
@Composable
private fun VersionRow(
    item: VersionItem,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Text(
            text = stringResource(R.string.versions_item_line, item.dateText, item.shortHash),
            style = MaterialTheme.typography.bodyMedium,
        )
        if (item.message.isNotBlank()) {
            Text(
                text = item.message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Version view route (S-035 FR-F, T-194; S-058 FR-8/T-316): read-only text of
 * one version and the restore action. Shares the ViewModel with the list (same
 * key per file). Поверхность «версия» клавиатурного слоя — именно этот экран
 * (снимок файла); список версий — не Emacs-режим (P-003 §7).
 */
@Composable
fun VersionViewRoute(
    relativePath: String,
    hash: String,
    history: VersionHistory,
    saveRepository: EditorSaveRepository,
    onBack: () -> Unit,
    onRestored: () -> Unit,
    /** S-058 FR-8 (T-310/T-316): буферные команды палитры просмотра версии. */
    onSwitchToBuffer: (() -> Unit)? = null,
    onKillBuffer: (() -> Unit)? = null,
    onOpenBuffers: (() -> Unit)? = null,
    /** S-058 FR-5 (T-312): мини-панель поиска по снимку (hoisted в AppRoot). */
    findPanelOpen: Boolean = false,
    onOpenFindPanel: () -> Unit = {},
    onCloseFindPanel: () -> Unit = {},
    /**
     * Сессионный kill-ring приложения (S-059 NFR-2, T-322): передаётся в
     * [VersionViewScreen]; `null` (прямые вызовы/тесты) — только системный
     * буфер, как до T-322.
     */
    killRing: KillRing? = null,
    modifier: Modifier = Modifier,
) {
    val viewModel: FileVersionsViewModel = viewModel(
        key = FileVersionsViewModel.viewModelKey(relativePath),
        factory = FileVersionsViewModel.factory(relativePath, history, saveRepository),
    )
    val content by viewModel.content.collectAsState()
    val confirmRestore by viewModel.confirmRestore.collectAsState()
    val restoring by viewModel.restoring.collectAsState()
    val notice by viewModel.notice.collectAsState()
    val restored by viewModel.restored.collectAsState()
    val listState by viewModel.state.collectAsState()

    val item = (listState as? FileVersionsUiState.Versions)
        ?.items
        ?.firstOrNull { it.hash == hash }
    // Re-opens once the list has resolved the tapped row (process-death restore
    // lands on the view before the list loaded), so the header has the date.
    LaunchedEffect(hash, item?.hash) {
        viewModel.openVersion(hash, item)
    }
    LaunchedEffect(restored) {
        if (restored) {
            viewModel.consumeRestored()
            onRestored()
        }
    }

    VersionViewScreen(
        relativePath = relativePath,
        content = content,
        confirmRestore = confirmRestore,
        restoring = restoring,
        notice = notice,
        onBack = {
            viewModel.clearNotice()
            onBack()
        },
        onRestore = viewModel::requestRestore,
        onDismissRestore = viewModel::dismissRestore,
        onConfirmRestore = viewModel::confirmRestore,
        onSwitchToBuffer = onSwitchToBuffer,
        onKillBuffer = onKillBuffer,
        onOpenBuffers = onOpenBuffers,
        findPanelOpen = findPanelOpen,
        onOpenFindPanel = onOpenFindPanel,
        onCloseFindPanel = onCloseFindPanel,
        killRing = killRing,
        modifier = modifier,
    )
}

/** Отступ текста снимка внутри скролла; верхний — начало координат строк. */
private val VersionTextPaddingHorizontal = 16.dp
private val VersionTextPaddingTop = 8.dp

/** Авто-скрытие подсказок «Mark is not set» / «Buffer is read-only». */
private const val VERSION_BANNER_MS = 3_000L

/**
 * Read-only text of one version with the restore button (FR-F).
 *
 * Emacs-клавиатура снимка (S-058 FR-2/FR-3/FR-4, S-059 FR-8, T-316): текст —
 * read-only поле с point/mark (`VersionCursor`); `C-SPC`/`M-w`/`C-f`/`M-f`/
 * `C-a`/`C-e`/`C-n`/`C-p`/`M-<`/`M->` — как в редакторе, `C-v`/`M-v` —
 * страницы (едет окно, point остаётся, пока виден), `C-y`/`M-y` инертны с
 * подсказкой. Текст снимка не редактируется и не сохраняется.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VersionViewScreen(
    relativePath: String,
    content: VersionContentState,
    confirmRestore: VersionItem? = null,
    restoring: Boolean = false,
    notice: VersionsNotice? = null,
    onBack: () -> Unit = {},
    onRestore: (VersionItem) -> Unit = {},
    onDismissRestore: () -> Unit = {},
    onConfirmRestore: () -> Unit = {},
    /** S-058 FR-4/FR-8 (T-310/T-316): буферные команды палитры; `null` прячет их. */
    onSwitchToBuffer: (() -> Unit)? = null,
    onKillBuffer: (() -> Unit)? = null,
    onOpenBuffers: (() -> Unit)? = null,
    /** S-058 FR-5 (T-312): мини-панель поиска по снимку (hoisted в AppRoot). */
    findPanelOpen: Boolean = false,
    onOpenFindPanel: () -> Unit = {},
    onCloseFindPanel: () -> Unit = {},
    /**
     * Сессионный kill-ring приложения (S-059 NFR-2, T-322): `M-w` снимка
     * кладёт копию в общий ring (AppContainer) — редактор вставит её `C-y`.
     * `null` (прямые вызовы/тесты) — только системный буфер, как до T-322.
     */
    killRing: KillRing? = null,
    modifier: Modifier = Modifier,
) {
    val text = (content as? VersionContentState.Loaded)?.text.orEmpty()
    val length = text.length
    // S-059 FR-1/FR-8 (T-316): point/mark снимка. Регион не переживает смену
    // снимка (§6) — состояние пересоздаётся вместе с текстом.
    var cursor by remember(text) { mutableStateOf(VersionCursor()) }
    // Тач-выделение поля — источник `M-w` вместо mark/point (как в редакторе).
    var touchSelection by remember(text) { mutableStateOf<TextRange?>(null) }
    var goalColumn by remember { mutableStateOf<Int?>(null) }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    var lineHeightPx by remember { mutableStateOf(0f) }
    var noMarkBanner by remember { mutableStateOf(false) }
    var readOnlyBanner by remember { mutableStateOf(false) }
    var mxSheetOpen by rememberSaveable { mutableStateOf(false) }
    val scrollState = rememberScrollState()
    val clipboard = LocalClipboardManager.current
    val keyScope = rememberCoroutineScope()
    val blockCursorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
    val padTopPx = with(LocalDensity.current) { VersionTextPaddingTop.toPx() }
    val motionDocument = remember(text) {
        ListMotionDocument(text.lines(), text.endsWith("\n"))
    }
    // S-058 FR-5 (T-312): мини-панель литерального поиска по тексту снимка.
    // Запрос принадлежит экрану и сбрасывается при закрытии; поиск не меняет
    // текст — только прокручивает к матчу и подсвечивает его выделением поля.
    var findQuery by rememberSaveable { mutableStateOf("") }
    val findMatches = remember(text, findQuery) {
        if (text.isEmpty() || findQuery.isBlank()) emptyList() else TextFind.matches(text, findQuery)
    }
    var findIndex by remember(findMatches) { mutableIntStateOf(0) }
    val currentMatch = findMatches.getOrNull(findIndex)
    val findFocus = remember { FocusRequester() }
    var everShown by remember { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current
    // S-060 (T-329): хост ввода KeyHostView (был EmacsKeyboardHost + поле
    // 1 dp): клавиши работают на входе без тапа (OQ-055); клавиши снимка
    // (движение point/mark/копия, S-059 T-316) — биндинги Keymap, имена
    // команд = прежние журнальные (logName EmacsKey), журнал пишет хост.
    // `M-s o` у версии не было — префикс гасится поглощением; `C-l` не
    // привязан — инертен (как прежде).
    // Ревью M81 D-2 (гейт T-331): пустой снимок — клавиши снимка гасятся
    // (инертны без журнала, паритет старого обработчика).
    val versionKm = remember(text.isEmpty()) { versionKeymap(!text.isEmpty()) }
    val hostController = remember { KeyHostController("version", versionKm) }
    LaunchedEffect(findPanelOpen) {
        if (findPanelOpen) {
            everShown = true
            runCatching { findFocus.requestFocus() }
            keyboard?.show()
        } else {
            findQuery = ""
            // Панель закрылась (C-g, Enter, «Назад»): фокус — обратно хосту
            // ввода, иначе клавиши снимка мертвы до следующего тапа (ревью
            // D-10); клавиатура — если ей уже пользовались.
            if (everShown) {
                runCatching { hostController.view?.requestFocus() }
                hostController.view?.showKeyboard()
            }
        }
    }

    /** `C-s`/`C-r`: закрытая панель — открыть; открытая — следующий/предыдущий матч. */
    fun stepFind(forward: Boolean) {
        if (!findPanelOpen) {
            onOpenFindPanel()
        } else if (findMatches.isNotEmpty()) {
            val size = findMatches.size
            findIndex = if (forward) (findIndex + 1) % size else (findIndex - 1 + size) % size
        }
    }
    LaunchedEffect(noMarkBanner) {
        if (noMarkBanner) {
            delay(VERSION_BANNER_MS)
            noMarkBanner = false
        }
    }
    LaunchedEffect(readOnlyBanner) {
        if (readOnlyBanner) {
            delay(VERSION_BANNER_MS)
            readOnlyBanner = false
        }
    }

    /**
     * Визуальная строка offset-а. Compose относит `\n` к СЛЕДУЮЩЕЙ строке:
     * курсор в конце строки L визуально стоит на L (паритет редактора, T-273);
     * point-max текста с завершающим `\n` — на пустой последней строке.
     */
    fun visualLineOf(point: Int): Int {
        val result = layout ?: return -1
        if (text.isEmpty()) return -1
        val local = point.coerceIn(0, length)
        if (local == length) {
            val last = result.lineCount - 1
            if (last >= 0 && text.endsWith("\n") && result.getLineStart(last) == length) {
                return last
            }
        }
        val probe = if (local < length && text[local] == '\n') {
            local - 1
        } else {
            local.coerceAtMost(length - 1)
        }
        return result.getLineForOffset(probe.coerceAtLeast(0))
    }

    /** Видимый конец строки (без `\n`) — граница движения по визуальным строкам. */
    fun visibleLineEnd(result: TextLayoutResult, line: Int): Int {
        val start = result.getLineStart(line)
        var end = result.getLineEnd(line, visibleEnd = false)
        if (end > start && end <= length && text[end - 1] == '\n') end--
        return end
    }

    /**
     * Страница снимка (S-058 FR-3, T-311): окно едет на `viewport − 2 строки`,
     * верхний край — с целой строки; point остаётся на своей строке, пока она
     * видна, иначе прижимается к первой (вниз) / последней (вверх) целиком
     * видимой строке.
     */
    suspend fun page(down: Boolean) {
        scrollState.animateScrollPage(
            down = down,
            viewportPx = scrollState.viewportSize,
            lineHeightPx = lineHeightPx,
            originPx = padTopPx,
        )
        val result = layout ?: return
        if (text.isEmpty() || result.lineCount == 0) return
        val line = visualLineOf(cursor.point).coerceAtLeast(0)
        val scrollTop = scrollState.value
        val viewportBottom = scrollTop + scrollState.viewportSize
        val pointVisible = VersionViewport.lineVisible(
            top = (padTopPx + result.getLineTop(line)).roundToInt(),
            bottom = (padTopPx + result.getLineBottom(line)).roundToInt(),
            scrollTop = scrollTop,
            viewportBottom = viewportBottom,
        )
        val targetLine = VersionViewport.clampLine(
            pointLineVisible = pointVisible,
            firstFullyVisible = {
                VersionViewport.firstFullyVisibleLine(
                    result.lineCount,
                    { l -> (padTopPx + result.getLineTop(l)).roundToInt() },
                    scrollTop,
                )
            },
            lastFullyVisible = {
                VersionViewport.lastFullyVisibleLine(
                    result.lineCount,
                    { l -> (padTopPx + result.getLineBottom(l)).roundToInt() },
                    viewportBottom,
                )
            },
            down = down,
        ) ?: return
        // Emacs: минимальный сдвиг point к краю окна — начало строки.
        cursor = cursor.moved(result.getLineStart(targetLine), length)
    }

    /**
     * Диспетчер команд хоста (S-060, T-329): экранные команды — как прежде
     * (M-x/isearch/`C-g`/страницы из root), клавиши снимка — движение
     * point/mark/копия (S-059 T-316) с прежней семантикой; имена команд =
     * прежние журнальные (logName EmacsKey), журнал пишет хост
     * (`ui.version.key`, FR-9). `C-l` не привязан — инертен (как прежде).
     */
    fun onHostCommand(name: String, source: InputSource) {
        when (name) {
            Keymaps.CMD_MX -> {
                mxSheetOpen = true
                return
            }
            Keymaps.CMD_ISEARCH_FORWARD -> {
                stepFind(forward = true)
                return
            }
            Keymaps.CMD_ISEARCH_BACKWARD -> {
                stepFind(forward = false)
                return
            }
            Keymaps.CMD_KEYBOARD_QUIT -> {
                if (findPanelOpen) {
                    onCloseFindPanel()
                } else {
                    // S-059 FR-2: первый C-g снимает mark/тач-выделение,
                    // следующий — убирает экранную клавиатуру.
                    val hadSelection = cursor.mark != null || touchSelection != null
                    cursor = cursor.clearMark()
                    touchSelection = null
                    if (!hadSelection) hostController.hideKeyboard()
                }
                return
            }
            Keymaps.CMD_SCROLL_UP -> {
                keyScope.launch { page(down = true) }
                return
            }
            Keymaps.CMD_SCROLL_DOWN -> {
                keyScope.launch { page(down = false) }
                return
            }
        }
        if (text.isEmpty()) return
        when (name) {
            // S-059 FR-5/FR-7: вставка в read-only инертна — подсказка,
            // текст не меняется.
            "yank", "yank-pop" -> {
                readOnlyBanner = true
                return
            }
            "set-mark-command" -> {
                touchSelection = null
                goalColumn = null
                cursor = cursor.clampTo(length).setMark()
                return
            }
            // S-059 FR-4: M-w — тач-выделение поля, иначе регион mark/point →
            // системный буфер + общий ring (T-322). Без региона —
            // «Mark is not set», копии нет.
            "kill-ring-save" -> {
                val selection = touchSelection
                if (selection != null && !selection.collapsed) {
                    val copied = Regions.text(text, selection.min, selection.max)
                    if (copied.isNotEmpty()) {
                        clipboard.setText(AnnotatedString(copied))
                        killRing?.push(copied)
                        cursor = cursor.clearMark().moved(selection.max, length)
                    }
                    touchSelection = null
                } else {
                    val copied = cursor.regionText(text)
                    if (copied == null) {
                        noMarkBanner = true
                    } else {
                        clipboard.setText(AnnotatedString(copied))
                        killRing?.push(copied)
                        cursor = cursor.afterCopy()
                    }
                }
                return
            }
        }
        val motion = when (name) {
            "forward-char" -> EmacsMotion.Command.FORWARD_CHAR
            "backward-char" -> EmacsMotion.Command.BACKWARD_CHAR
            "next-line" -> EmacsMotion.Command.NEXT_LINE
            "previous-line" -> EmacsMotion.Command.PREVIOUS_LINE
            "beginning-of-line" -> EmacsMotion.Command.BEGINNING_OF_LINE
            "end-of-line" -> EmacsMotion.Command.END_OF_LINE
            "forward-word" -> EmacsMotion.Command.FORWARD_WORD
            "backward-word" -> EmacsMotion.Command.BACKWARD_WORD
            "beginning-of-buffer" -> EmacsMotion.Command.BEGINNING_OF_BUFFER
            "end-of-buffer" -> EmacsMotion.Command.END_OF_BUFFER
            else -> return
        }
        if (motion == EmacsMotion.Command.NEXT_LINE ||
            motion == EmacsMotion.Command.PREVIOUS_LINE
        ) {
            // T-273: C-n/C-p шагают по ЭКРАННЫМ строкам (снимок
            // переносится), с goal column; за краем текста read-only
            // точку не толкаем (Emacs здесь не добавляет строк).
            val result = layout ?: return
            val line = visualLineOf(cursor.point)
            if (line < 0) return
            val target = line + if (motion == EmacsMotion.Command.NEXT_LINE) 1 else -1
            if (target !in 0 until result.lineCount) return
            val (point, goal) = VersionCursor.verticalTarget(
                currentLineStart = result.getLineStart(line),
                currentLineEnd = visibleLineEnd(result, line),
                targetLineStart = result.getLineStart(target),
                targetLineEnd = visibleLineEnd(result, target),
                point = cursor.point,
                goalColumn = goalColumn,
            )
            goalColumn = goal
            cursor = cursor.moved(point, length)
        } else {
            goalColumn = null
            cursor = cursor.moved(
                EmacsMotion.move(motionDocument, cursor.point, motion).offset,
                length,
            )
        }
    }
    // S-060 (T-329): фокус-менеджмент — паттерн повестки/outline (T-328):
    // диалог (палитра/подтверждение восстановления) гасит IME-связь хоста —
    // первый Back закрывает его (FR-10); после закрытия фокус возвращается
    // хосту (клавиши без повторного тапа), экранная клавиатура — только если
    // была до диалога (подъём по тапу, P-003); панель поиска открыта —
    // фокус у её поля (панельный эффект выше).
    val dialogOpenNow = mxSheetOpen || confirmRestore != null
    LaunchedEffect(dialogOpenNow) {
        when {
            dialogOpenNow -> {
                hostController.view?.hideKeyboard()
                hostController.view?.clearFocus()
            }
            !findPanelOpen -> {
                runCatching { hostController.view?.requestFocus() }
                if (hostController.keyboardShownByTap) hostController.view?.showKeyboard()
            }
            else -> Unit
        }
    }
    val mxCommands = remember(onSwitchToBuffer, onKillBuffer, onOpenBuffers) {
        MxCommands.forVersion().filter { command ->
            when (command.id) {
                MxCommands.SWITCH_TO_BUFFER -> onSwitchToBuffer != null
                MxCommands.KILL_BUFFER -> onKillBuffer != null
                MxCommands.LIST_BUFFERS -> onOpenBuffers != null
                else -> true
            }
        }
    }

    // Текущий матч поиска — в окне (поиск не двигает содержимое, только
    // прокручивает к матчу).
    LaunchedEffect(findPanelOpen, currentMatch, length) {
        val range = currentMatch ?: return@LaunchedEffect
        val result = layout ?: return@LaunchedEffect
        if (scrollState.viewportSize <= 0 || length == 0) return@LaunchedEffect
        val line = result.getLineForOffset(range.first.coerceIn(0, length - 1))
        val top = (padTopPx + result.getLineTop(line)).roundToInt()
        val bottom = (padTopPx + result.getLineBottom(line)).roundToInt()
        val target = when {
            top < scrollState.value -> top
            bottom > scrollState.value + scrollState.viewportSize ->
                bottom - scrollState.viewportSize
            else -> return@LaunchedEffect
        }
        scrollState.animateScrollTo(target.coerceIn(0, scrollState.maxValue))
    }

    // Движение point (клавиши, тап): строка point остаётся в окне — как
    // «следуй за курсором» повестки (T-307). Страницы сами прижимают point к
    // видимой строке, здесь для них уже всё видно.
    LaunchedEffect(cursor.point, text) {
        val result = layout ?: return@LaunchedEffect
        if (text.isEmpty() || scrollState.viewportSize <= 0) return@LaunchedEffect
        val line = visualLineOf(cursor.point)
        if (line < 0) return@LaunchedEffect
        val top = (padTopPx + result.getLineTop(line)).roundToInt()
        val bottom = (padTopPx + result.getLineBottom(line)).roundToInt()
        val target = when {
            top < scrollState.value -> top
            bottom > scrollState.value + scrollState.viewportSize ->
                bottom - scrollState.viewportSize
            // else: точка видна — окно не трогаем
            else -> return@LaunchedEffect
        }
        scrollState.animateScrollTo(target.coerceIn(0, scrollState.maxValue))
    }

    // Выделение поля: тач-выделение, иначе регион mark/point либо курсор.
    // Во время поиска выделение поля показывает текущий матч.
    val selection = currentMatch?.let { TextRange(it.first, it.last + 1) }
        ?: touchSelection
        ?: cursor.mark?.let { mark -> TextRange(minOf(mark, cursor.point), maxOf(mark, cursor.point)) }
        ?: TextRange(cursor.point.coerceIn(0, length), cursor.point.coerceIn(0, length))
    val fieldValue = TextFieldValue(text = text, selection = selection)

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            // S-060 (T-329): экранные C-s/C-r/C-g при фокусе в поле панели
            // (FR-7); аппаратные при фокусе хоста идут в View напрямую.
            .panelKeysForward(
                hostController,
                enabled = findPanelOpen && !dialogOpenNow,
            ),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = versionTitle(content),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    TextButton(onClick = onBack) {
                        Text(text = stringResource(R.string.versions_back))
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                // Клавиатура по тапу (S-058 FR-2): кнопка восстановления и
                // подсказки остаются над ней.
                .imePadding(),
        ) {
            // S-060 (T-329): хост ввода — KeyHostView; фокус на входе,
            // экранная клавиатура — по тапу по снимку (P-003).
            KeyHost(
                controller = hostController,
                keymap = versionKm,
                onCommand = { name, source -> onHostCommand(name, source) },
                panelOwned = findPanelOpen || dialogOpenNow,
                modifier = Modifier.testTag("version-key-host"),
            )
            noticeMessage(notice)?.let { message ->
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .testTag("version-notice"),
                )
            }
            // S-059 FR-4/§7 (T-316): «Mark is not set» — авто-скрывающийся баннер.
            if (noMarkBanner) {
                Text(
                    text = stringResource(R.string.editor_no_mark),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .testTag("version-no-mark"),
                )
            }
            // S-059 FR-5 (T-316): вставка в read-only — подсказка вместо правки.
            if (readOnlyBanner) {
                Text(
                    text = stringResource(R.string.version_read_only),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .testTag("version-read-only"),
                )
            }
            when (content) {
                VersionContentState.Idle,
                VersionContentState.Loading -> Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    LoadingBlock(stringResource(R.string.versions_loading_version))
                }

                VersionContentState.Missing -> Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.versions_restore_missing),
                        modifier = Modifier
                            .padding(16.dp)
                            .testTag("version-missing"),
                    )
                }

                is VersionContentState.Error -> Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = content.message
                            ?.takeIf { it.isNotBlank() }
                            ?.let { stringResource(R.string.versions_error, it) }
                            ?: stringResource(R.string.versions_error_generic),
                        modifier = Modifier
                            .padding(16.dp)
                            .testTag("version-view-error"),
                    )
                }

                is VersionContentState.Loaded -> {
                    BasicTextField(
                        value = fieldValue,
                        onValueChange = { value ->
                            // Read-only: меняется только выделение (тап ставит
                            // point и снимает mark, S-059 FR-2; тач-выделение
                            // запоминается для M-w).
                            if (value.text != text) return@BasicTextField
                            // Тап по снимку поднимает экранную клавиатуру
                            // (S-058 FR-2, ревью D-8): фокус и подъём —
                            // хосту ввода, точка остаётся там, где тапнули.
                            everShown = true
                            hostController.showKeyboardFromTap()
                            val newSelection = value.selection
                            if (newSelection.collapsed) {
                                touchSelection = null
                                cursor = cursor.clearMark().moved(newSelection.start, length)
                            } else {
                                touchSelection = newSelection
                                cursor = cursor.clearMark().moved(newSelection.end, length)
                            }
                        },
                        readOnly = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .verticalScroll(scrollState)
                            .padding(
                                horizontal = VersionTextPaddingHorizontal,
                                vertical = VersionTextPaddingTop,
                            )
                            // Курсор-блок рисуется ПОД текстом в координатах
                            // текста (S-047 FR-5, T-269; кламп offset — у
                            // getBoundingBox offset < length). Пока активен
                            // регион или тач-выделение, выделение рисует поле.
                            .drawWithContent {
                                val textLayout = layout
                                if (textLayout != null && text.isNotEmpty() &&
                                    cursor.mark == null && touchSelection == null &&
                                    currentMatch == null &&
                                    textLayout.layoutInput.text.length == length
                                ) {
                                    val offset = cursor.point.coerceIn(0, length)
                                    val boxOffset = offset.coerceAtMost(length - 1)
                                    val charBox = textLayout.getBoundingBox(boxOffset)
                                    val left = if (offset > boxOffset) charBox.right else charBox.left
                                    val advance = versionCellAdvance(textLayout, text, boxOffset)
                                    val minWidth = 2.dp.toPx()
                                    drawRoundRect(
                                        color = blockCursorColor,
                                        topLeft = Offset(left, charBox.top),
                                        size = Size(maxOf(advance, minWidth), charBox.height),
                                    )
                                }
                                drawContent()
                            }
                            .testTag("version-view"),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            fontFamily = AppMono,
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                        // Read-only поле курсора-палитки не рисует — точку
                        // показывает блок выше.
                        cursorBrush = SolidColor(Color.Transparent),
                        onTextLayout = { result ->
                            layout = result
                            if (result.lineCount > 0) {
                                val height = result.getLineBottom(0) - result.getLineTop(0)
                                if (height > 0f) lineHeightPx = height
                            }
                        },
                    )
                    // S-058 FR-5 (T-312): мини-панель поиска по снимку.
                    if (findPanelOpen) {
                        VersionFindPanel(
                            query = findQuery,
                            onQueryChange = { findQuery = it },
                            matchIndex = findIndex,
                            matchCount = findMatches.size,
                            onPrevious = { stepFind(forward = false) },
                            onNext = { stepFind(forward = true) },
                            onClose = onCloseFindPanel,
                            onAccept = onCloseFindPanel,
                            focusRequester = findFocus,
                        )
                    }
                    Button(
                        onClick = { onRestore(content.item) },
                        enabled = !restoring,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp)
                            .testTag("version-restore"),
                    ) {
                        Text(text = stringResource(R.string.versions_restore_button))
                    }
                }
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
                    // S-058 FR-8: isearch — та же мини-панель, что C-s (ревью D-1).
                    MxCommands.ISEARCH_FORWARD -> onOpenFindPanel()
                }
                // Гейт M81 (класс T-329): буферные команды навигируют —
                // гасим фокус до смерти хоста.
                hostController.releaseFocusForNavigation()
            },
        )
    }

    confirmRestore?.let { item ->
        AlertDialog(
            onDismissRequest = onDismissRestore,
            title = { Text(text = stringResource(R.string.versions_restore_button)) },
            text = {
                Text(
                    text = if (item.dateText.isNotBlank()) {
                        stringResource(
                            R.string.versions_restore_confirm_text,
                            relativePath.substringAfterLast('/'),
                            item.dateText,
                        )
                    } else {
                        stringResource(
                            R.string.versions_restore_confirm_text_hash,
                            relativePath.substringAfterLast('/'),
                        )
                    },
                )
            },
            confirmButton = {
                TextButton(
                    onClick = onConfirmRestore,
                    modifier = Modifier.testTag("version-restore-confirm"),
                ) {
                    Text(text = stringResource(R.string.versions_restore_confirm_action))
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissRestore) {
                    Text(text = stringResource(R.string.versions_restore_cancel))
                }
            },
        )
    }
}

/**
 * Мини-панель литерального поиска по снимку (S-058 FR-5/§7, T-312): запрос,
 * счётчик `N/M` (`0/0` у пустого запроса и без матчей), ‹ › и ✕ — тот же вид,
 * что панель «Найти» outline. Расположена над кнопкой восстановления.
 */
@Composable
private fun VersionFindPanel(
    query: String,
    onQueryChange: (String) -> Unit,
    matchIndex: Int,
    matchCount: Int,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit,
    onAccept: () -> Unit,
    focusRequester: FocusRequester,
) {
    val previousLabel = stringResource(R.string.outline_find_prev)
    val nextLabel = stringResource(R.string.outline_find_next)
    val closeLabel = stringResource(R.string.outline_find_close)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("version-find-panel"),
    ) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            singleLine = true,
            label = { Text(stringResource(R.string.outline_find_hint)) },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onAccept() }),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
                .focusRequester(focusRequester)
                .testTag("version-find-input"),
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 8.dp),
        ) {
            Text(
                text = stringResource(
                    R.string.outline_find_count,
                    if (matchCount == 0) 0 else matchIndex + 1,
                    matchCount,
                ),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 8.dp)
                    .testTag("version-find-count"),
            )
            IconButton(
                onClick = onPrevious,
                enabled = matchCount > 0,
                modifier = Modifier
                    .testTag("version-find-prev")
                    .semantics { contentDescription = previousLabel },
            ) { Text("‹") }
            IconButton(
                onClick = onNext,
                enabled = matchCount > 0,
                modifier = Modifier
                    .testTag("version-find-next")
                    .semantics { contentDescription = nextLabel },
            ) { Text("›") }
            IconButton(
                onClick = onClose,
                modifier = Modifier
                    .testTag("version-find-close")
                    .semantics { contentDescription = closeLabel },
            ) { Text("✕", fontFamily = FontFamily.Default) }
        }
    }
}

/**
 * Ширина ячейки моноширинного текста для курсора-блока снимка (тот же расчёт,
 * что `cellAdvance` редактора, S-047 FR-5/T-269): advance ближайшего символа,
 * не являющегося `\n` (у переноса нулевая ширина).
 */
private fun versionCellAdvance(layout: TextLayoutResult, text: String, offset: Int): Float {
    var index = offset
    while (index >= 0 && text[index] == '\n') index--
    if (index >= 0) return layout.getBoundingBox(index).width
    index = offset + 1
    while (index < text.length && text[index] == '\n') index++
    return if (index < text.length) layout.getBoundingBox(index).width else 0f
}

@Composable
private fun versionTitle(content: VersionContentState): String = when (content) {
    is VersionContentState.Loaded -> if (content.item.dateText.isNotBlank()) {
        stringResource(
            R.string.versions_version_title,
            content.item.dateText,
            content.item.shortHash,
        )
    } else {
        stringResource(R.string.versions_version_title_hash, content.item.shortHash)
    }

    else -> stringResource(R.string.versions_title)
}

@Composable
private fun noticeMessage(notice: VersionsNotice?): String? = when (notice) {
    null -> null
    VersionsNotice.Restored -> stringResource(R.string.versions_restored)
    VersionsNotice.RestoreConflict -> stringResource(R.string.versions_restore_conflict)
    VersionsNotice.VersionMissing -> stringResource(R.string.versions_restore_missing)
    is VersionsNotice.Failure -> notice.message
        ?.takeIf { it.isNotBlank() }
        ?.let { stringResource(R.string.versions_restore_error_detail, it) }
        ?: stringResource(R.string.versions_restore_failed)

    is VersionsNotice.ResetFailed -> notice.message
        ?.takeIf { it.isNotBlank() }
        ?.let { stringResource(R.string.versions_reset_error_detail, it) }
        ?: stringResource(R.string.versions_reset_failed)
}

@Composable
private fun LoadingBlock(text: String) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            CircularProgressIndicator()
            Spacer(Modifier.height(16.dp))
            Text(text = text)
        }
    }
}

/** Empty/disabled/unavailable/error block with an optional action. */
@Composable
private fun MessageBlock(
    text: String,
    testTag: String,
    action: Pair<String, () -> Unit>? = null,
    actionTag: String? = null,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp)
            .testTag(testTag),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(text = text)
            if (action != null) {
                Spacer(Modifier.height(12.dp))
                TextButton(
                    onClick = action.second,
                    modifier = if (actionTag != null) Modifier.testTag(actionTag) else Modifier,
                ) {
                    Text(text = action.first)
                }
            }
        }
    }
}

/**
 * Карта клавиш снимка версии (S-060, T-329): режим поверх общего root —
 * свои биндинги движения point/mark/копии (S-059, T-316), имена команд =
 * прежние журнальные (logName EmacsKey). `C-@` физической — `C-2` (DIGIT2);
 * коммиты расширенной пунктуации (`<`, `>`, `@`) раскладкой не переводятся
 * (S-060 FR-4: хорды — key-события с metaState, спайк T-325) — те же
 * клавиши работают аппаратным путём. `C-l` не привязан — инертен (как
 * прежде); `M-s o` у версии не было — префикс гасится поглощением.
 */
internal fun versionKeymap(snapshotKeys: Boolean = true): Keymap =
    Keymaps.mode(KeyMode.VERSION).apply {
        // Ревью M81 D-2 (гейт T-331): пустой снимок — клавиши снимка инертны
        // (спека §8) и НЕ журналируются — паритет старого runVersionKey,
        // возвращавшего false (хост журнал не писал). Поглощение: Unbound —
        // контроллер не журналирует, диспетчер не вызывается.
        if (!snapshotKeys) return@apply
        bind(Chord(KeyCode.F, ctrl = true), Binding.Command("forward-char"))
        bind(Chord(KeyCode.B, ctrl = true), Binding.Command("backward-char"))
        bind(Chord(KeyCode.N, ctrl = true), Binding.Command("next-line"))
        bind(Chord(KeyCode.P, ctrl = true), Binding.Command("previous-line"))
        bind(Chord(KeyCode.A, ctrl = true), Binding.Command("beginning-of-line"))
        bind(Chord(KeyCode.E, ctrl = true), Binding.Command("end-of-line"))
        bind(Chord(KeyCode.F, alt = true), Binding.Command("forward-word"))
        bind(Chord(KeyCode.B, alt = true), Binding.Command("backward-word"))
        bind(Chord(KeyCode.COMMA, alt = true, shift = true), Binding.Command("beginning-of-buffer"))
        bind(Chord(KeyCode.PERIOD, alt = true, shift = true), Binding.Command("end-of-buffer"))
        // `C-SPC`/`C-@` — set-mark-command (S-059 FR-2, T-316).
        bind(Chord(KeyCode.SPACE, ctrl = true), Binding.Command("set-mark-command"))
        bind(Chord(KeyCode.DIGIT2, ctrl = true), Binding.Command("set-mark-command"))
        // `M-w` — kill-ring-save; `C-y`/`M-y` — read-only-подсказка.
        bind(Chord(KeyCode.W, alt = true), Binding.Command("kill-ring-save"))
        bind(Chord(KeyCode.Y, ctrl = true), Binding.Command("yank"))
        bind(Chord(KeyCode.Y, alt = true), Binding.Command("yank-pop"))
        bind(Chord(KeyCode.S, alt = true), Binding.Absorb)
    }
