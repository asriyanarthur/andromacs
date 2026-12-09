package com.example.andromacs.feature.clocktable

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.example.andromacs.R
import com.example.andromacs.core.editor.EmacsMotion
import com.example.andromacs.core.editor.ListBuffer
import com.example.andromacs.core.emacs.ClockTableParams
import com.example.andromacs.core.parser.TextFind
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.feature.buffer.BufferRegistry
import com.example.andromacs.feature.buffer.ClocktableSnapshot
import com.example.andromacs.feature.mx.MxCommand
import com.example.andromacs.feature.mx.MxCommands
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
import com.example.andromacs.ui.edit.KillRing
import com.example.andromacs.feature.mx.MxFab
import com.example.andromacs.feature.mx.MxPaletteSheet
import com.example.andromacs.ui.theme.AppMono
import kotlin.math.roundToInt

/**
 * Route of the `*Clocktable*` screen (S-045 FR-C2.2, T-258). The report lives
 * in the registry slot (the `*Occur*` pattern, S-041): the route collects it
 * directly — no ViewModel, the text is static between runs. A new
 * `org-clocktable` run replaces the slot (US-88); kill/process death empties
 * it and the screen explains the state instead of crashing (FR-B8).
 *
 * @param onBack pop (✕ in the top bar; the system Back is the root dispatcher)
 * @param onOpenDrawer opens the left panel (☰, `list-buffers`); `null` — no
 *   hamburger (wide screen / direct calls)
 * @param onSwitchToBuffer `switch-to-buffer` → the hoisted buffer sheet
 * @param onKillBuffer `kill-buffer` → kill the `*Clocktable*` slot (AppRoot pop)
 * @param onRerun `org-clocktable` → the scope/block dialog again (US-88);
 *   `null` (direct calls/tests) — the command is a no-op
 */
@Composable
fun ClocktableRoute(
    registry: BufferRegistry,
    onBack: () -> Unit,
    onOpenDrawer: (() -> Unit)? = null,
    onSwitchToBuffer: (() -> Unit)? = null,
    onKillBuffer: (() -> Unit)? = null,
    onRerun: (() -> Unit)? = null,
    /** S-052: global `org-clock-out` (any mirrored file). */
    onClockOut: (() -> Unit)? = null,
    /** S-049 FR-4: global capture from the report screen; `null` hides it. */
    onOpenCapture: (() -> Unit)? = null,
    /** S-049 FR-4: typed navigation to the agenda. */
    onOpenAgenda: (() -> Unit)? = null,
    /** S-049 FR-4: project-replace pair (`true` — regexp). */
    onProjectReplace: ((Boolean) -> Unit)? = null,
    /** S-061 (T-353): общий kill-ring приложения для `M-w` (внедряемый, T-322). */
    killRing: KillRing? = null,
    modifier: Modifier = Modifier,
) {
    val snapshot by registry.clocktable.collectAsState()
    // One record per screen showing; the scope/block are metadata (the table
    // text itself never reaches the journal, ADR-0013).
    LaunchedEffect(Unit) {
        AppLog.event(
            "ui.clocktable.screen",
            attributes = mapOf(
                "scope" to (snapshot?.scope?.let {
                    if (it == ClockTableParams.SCOPE_ALL) "all" else "file"
                } ?: "none"),
            ),
        )
    }
    ClocktableScreen(
        snapshot = snapshot,
        onClose = onBack,
        onOpenDrawer = onOpenDrawer,
        onSwitchToBuffer = onSwitchToBuffer,
        onKillBuffer = onKillBuffer,
        onRerun = onRerun,
        onClockOut = onClockOut,
        onOpenCapture = onOpenCapture,
        onOpenAgenda = onOpenAgenda,
        onProjectReplace = onProjectReplace,
        killRing = killRing,
        modifier = modifier,
    )
}

/**
 * The `*Clocktable*` buffer screen (S-045 FR-C2.2, T-258): top bar
 * «*Clocktable*» + ☰ + ✕, a scope/block subtitle (+ truncation note) and the
 * ASCII report — monospace [AppMono], no soft wrap, vertical AND horizontal
 * scroll (a wide org table stays readable). Read-only: no editor, no taps on
 * the text. Buffer parity with `*Occur*` (S-041): the M-x FAB/palette
 * ([MxCommands.forClocktable] — kill/list/switch + a re-run, plus the global
 * capture/agenda/project commands of S-049) and the left drawer; the report
 * participates in MRU/kill/switch through the registry.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ClocktableScreen(
    snapshot: ClocktableSnapshot?,
    onClose: () -> Unit,
    onOpenDrawer: (() -> Unit)? = null,
    onSwitchToBuffer: (() -> Unit)? = null,
    onKillBuffer: (() -> Unit)? = null,
    onRerun: (() -> Unit)? = null,
    /** S-052: global `org-clock-out` (any mirrored file). */
    onClockOut: (() -> Unit)? = null,
    /** S-049 FR-4: global capture from the report screen; `null` hides it. */
    onOpenCapture: (() -> Unit)? = null,
    /** S-049 FR-4: typed navigation to the agenda. */
    onOpenAgenda: (() -> Unit)? = null,
    /** S-049 FR-4: project-replace pair (`true` — regexp). */
    onProjectReplace: ((Boolean) -> Unit)? = null,
    /** S-061 (T-353): общий kill-ring приложения для `M-w` (внедряемый, T-322). */
    killRing: KillRing? = null,
    modifier: Modifier = Modifier,
) {
    val closeLabel = stringResource(R.string.drawer_buffer_close)
    val drawerLabel = stringResource(R.string.drawer_open)
    val findPreviousLabel = stringResource(R.string.outline_find_prev)
    val findNextLabel = stringResource(R.string.outline_find_next)
    val findCloseLabel = stringResource(R.string.outline_find_close)

    // M-x palette of the buffer (the OccurScreen pattern): the dispatcher
    // mirrors the outline runMxCommand (target=buffer) and, after S-049
    // FR-4, also carries the global capture/agenda/project commands.
    val mxCommands = remember(onClockOut, onOpenCapture, onOpenAgenda, onProjectReplace) {
        MxCommands.forClocktable().filter { command ->
            when (command.id) {
                MxCommands.ORG_CLOCK_OUT -> onClockOut != null
                MxCommands.ORG_CAPTURE -> onOpenCapture != null
                MxCommands.ORG_AGENDA_LIST -> onOpenAgenda != null
                MxCommands.PROJECT_REPLACE,
                MxCommands.PROJECT_QUERY_REPLACE_REGEXP,
                -> onProjectReplace != null
                else -> true
            }
        }
    }
    var mxSheetOpen by rememberSaveable { mutableStateOf(false) }
    // S-052: inplace find over the report text (the isearch-forward command).
    var findOpen by rememberSaveable { mutableStateOf(false) }
    var findQuery by rememberSaveable { mutableStateOf("") }
    var currentMatch by remember { mutableStateOf(0) }
    // S-058 FR-5 (ревью D-14): панель, открытая по C-s, сразу принимает запрос.
    val findFieldFocus = remember { FocusRequester() }
    // Фокус — только при открытии по клавише (C-s), не тапом через M-x.
    var focusFindOnOpen by remember { mutableStateOf(false) }
    LaunchedEffect(findOpen) {
        if (findOpen && focusFindOnOpen) {
            focusFindOnOpen = false
            runCatching { findFieldFocus.requestFocus() }
        }
    }
    LaunchedEffect(findOpen) {
        if (!findOpen) findQuery = ""
    }
    val findMatches = remember(snapshot?.table, findQuery) {
        val table = snapshot?.table
        if (table.isNullOrBlank() || findQuery.isBlank()) {
            emptyList()
        } else {
            TextFind.matches(table, findQuery)
        }
    }
    LaunchedEffect(findQuery) { currentMatch = 0 }
    LaunchedEffect(findMatches.size) {
        if (findMatches.isEmpty()) currentMatch = 0
        else currentMatch = currentMatch.coerceIn(0, findMatches.lastIndex)
    }
    val runMxCommand: (MxCommand) -> Unit = { command ->
        when (command.id) {
            MxCommands.KILL_BUFFER -> onKillBuffer?.invoke()
            MxCommands.LIST_BUFFERS -> onOpenDrawer?.invoke()
            MxCommands.SWITCH_TO_BUFFER -> onSwitchToBuffer?.invoke()
            // US-88: a new report replaces the table (the session dialog).
            MxCommands.ORG_CLOCKTABLE -> onRerun?.invoke()
            // S-052: inplace find over the static report.
            MxCommands.ISEARCH_FORWARD -> findOpen = true
            // S-052: global clock-out.
            MxCommands.ORG_CLOCK_OUT -> onClockOut?.invoke()
            // S-049 FR-4: global capture / agenda / project pair.
            MxCommands.ORG_CAPTURE -> onOpenCapture?.invoke()
            MxCommands.ORG_AGENDA_LIST -> onOpenAgenda?.invoke()
            MxCommands.PROJECT_REPLACE -> onProjectReplace?.invoke(false)
            MxCommands.PROJECT_QUERY_REPLACE_REGEXP -> onProjectReplace?.invoke(true)
        }
        val target = when (command.id) {
            MxCommands.KILL_BUFFER,
            MxCommands.LIST_BUFFERS,
            MxCommands.SWITCH_TO_BUFFER,
            MxCommands.ORG_CLOCKTABLE,
            MxCommands.ISEARCH_FORWARD,
            -> "buffer"
            else -> "file"
        }
        AppLog.event(
            "ui.mx.command",
            attributes = mapOf("id" to command.id, "target" to target),
        )
    }
    // S-058 FR-3 (T-311): страницы отчёта — вертикальный скролл текста
    // (один `Text` в Column). Смещение = viewport − 2 строки; высота viewport
    // и строки знает только разметка (`onSizeChanged`/`onTextLayout`), поэтому
    // состояние объявлено до клавиатурного хоста.
    val pageScope = rememberCoroutineScope()
    val tableScroll = rememberScrollState()
    var tableViewportPx by remember { mutableStateOf(0) }
    var tableLineHeightPx by remember { mutableStateOf(0f) }
    // T-333: разметка отчёта — координаты строк для reveal вхождения isearch.
    var tableLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val tablePadTopPx = with(LocalDensity.current) { 16.dp.toPx() }
    // T-333 (dogfood T-331 п.3): текущее вхождение isearch — в видимую
    // область; отчёт не двигается, только прокручивается к матчу (паритет
    // экрана версии/редактора; раньше вхождение могло оставаться за
    // клавиатурой/за краем экрана). Ключи tableViewportPx/maxValue —
    // IME-ступени (класс T-262): imePadding ужимает viewport на следующем
    // measure, reveal доводится повтором эффекта.
    LaunchedEffect(
        findOpen,
        currentMatch,
        findMatches,
        tableLayout,
        tableViewportPx,
        tableScroll.maxValue,
    ) {
        if (!findOpen) return@LaunchedEffect
        val match = findMatches.getOrNull(currentMatch) ?: return@LaunchedEffect
        val textLayout = tableLayout ?: return@LaunchedEffect
        val table = snapshot?.table
        if (tableViewportPx <= 0 || table.isNullOrEmpty()) return@LaunchedEffect
        val line = textLayout.getLineForOffset(match.first.coerceIn(0, table.length - 1))
        val top = (tablePadTopPx + textLayout.getLineTop(line)).roundToInt()
        val bottom = (tablePadTopPx + textLayout.getLineBottom(line)).roundToInt()
        val target = when {
            top < tableScroll.value -> top
            bottom > tableScroll.value + tableViewportPx -> bottom - tableViewportPx
            // Вхождение уже видно — скролл не трогаем: ручной скролл
            // пользователя не сбивается.
            else -> return@LaunchedEffect
        }
        tableScroll.scrollTo(target.coerceIn(0, maxOf(0, tableScroll.maxValue)))
    }
    // S-060 (T-329): хост ввода KeyHostView (был EmacsKeyboardHost + поле
    // 1 dp): клавиши работают на входе без тапа (OQ-055); у *Clocktable* не
    // было `M-s o` — наследованный префикс гасится поглощением. Журнал — в
    // хосте (`ui.clocktable.key`, `ui.mx.open screen=clocktable`), формат
    // прежний.
    val clocktableKm = remember { clocktableKeymap() }
    val hostController = remember { KeyHostController("clocktable", clocktableKm) }

    // --- S-061 (T-353): буферная модель *Clocktable* -------------------------
    // Буфер = строки отчёта (один Text, softWrap=false: логическая строка
    // буфера = экранная строка). Пересборка только при смене таблицы (NFR-1).
    // Point/mark hoisted в экране (паттерн outline T-352); спаны рисуются по
    // offset-ам всего текста, скролл к point — по высоте строки (FR-5).
    val buffer = remember(snapshot?.table) {
        // Ревью T-353 D-5: blank-таблица (defensive-ветка «отчёт пуст») —
        // пустой буфер (§8): mark не ставится, движения inert, как occur/search.
        val table = snapshot?.table
        ListBuffer(if (table.isNullOrBlank()) emptyList() else table.lines())
    }
    // Ревью T-353 D-2 (класс D-4 T-352): pageCursor читает проекцию ПОСЛЕ
    // анимации — отчёт за это время мог пересобраться (rerun).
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
    // S-061 §8: смена отчёта пересобирает буфер — point клампится, mark снят.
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

    /**
     * Скролл к point по высоте строки (S-061 FR-5): минимальный сдвиг, как
     * isearch-reveal T-333 — строка целиком в видимой области, ручной скролл
     * не сбивается, когда point уже виден.
     */
    fun scrollPointIntoView() {
        val result = tableLayout ?: return
        if (buffer.lineCount == 0 || tableViewportPx <= 0) return
        val line = buffer.rowOf(point).coerceAtMost(result.lineCount - 1)
        val top = (tablePadTopPx + result.getLineTop(line)).roundToInt()
        val bottom = (tablePadTopPx + result.getLineBottom(line)).roundToInt()
        val target = when {
            top < tableScroll.value -> top
            bottom > tableScroll.value + tableViewportPx -> bottom - tableViewportPx
            else -> return
        }
        pageScope.launch {
            tableScroll.scrollTo(target.coerceIn(0, maxOf(0, tableScroll.maxValue)))
        }
    }

    /** Движение point по offset-ам буфера (S-061 FR-3); журнал пишет KeyHost. */
    fun movePoint(command: EmacsMotion.Command) {
        if (buffer.lineCount == 0) return
        val result = EmacsMotion.move(buffer, point, command, goalColumn = goalColumn)
        goalColumn = result.goalColumn
        point = result.offset
        scrollPointIntoView()
    }

    /** Тап ставит point в символ и снимает mark (S-061 FR-4, S-059 FR-2). */
    fun setPointAt(offset: Int) {
        goalColumn = null
        mark = null
        point = buffer.clamp(offset)
    }
    // Тап-детектор Text живёт в pointerInput(Unit) (не пересоздаётся при
    // смене отчёта) — обработчик читает СВЕЖУЮ постановку point (урок D-4
    // T-352: rememberUpdatedState проекции).
    val setPointLatest by rememberUpdatedState({ offset: Int -> setPointAt(offset) })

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
        // Ревью T-353 D-7: конец копии может быть за экраном (обратный
        // регион) — скролл к point по высоте строки, как в movePoint (FR-5).
        scrollPointIntoView()
    }

    /** C-v/M-v: окно едет страницей, point прижимается к видимой строке (S-058 FR-3). */
    fun pageCursor(down: Boolean) {
        pageScope.launch {
            tableScroll.animateScrollPage(
                down = down,
                viewportPx = tableViewportPx,
                lineHeightPx = tableLineHeightPx,
                originPx = tablePadTopPx,
            )
            val result = tableLayout ?: return@launch
            val buf = currentBuffer
            if (buf.lineCount == 0 || result.lineCount == 0) return@launch
            val line = buf.rowOf(point).coerceAtMost(result.lineCount - 1)
            val scrollTop = tableScroll.value
            val viewportBottom = scrollTop + tableViewportPx
            val top = (tablePadTopPx + result.getLineTop(line)).roundToInt()
            val bottom = (tablePadTopPx + result.getLineBottom(line)).roundToInt()
            if (top >= scrollTop && bottom <= viewportBottom) return@launch
            // Строка point уехала за окно — прижать к первой (вниз)/последней
            // (вверх) ЦЕЛИКОМ видимой строке, point — в её начало (Emacs).
            var target: Int? = null
            if (down) {
                for (l in 0 until result.lineCount) {
                    if ((tablePadTopPx + result.getLineTop(l)).roundToInt() >= scrollTop) {
                        target = l
                        break
                    }
                }
            } else {
                for (l in result.lineCount - 1 downTo 0) {
                    if ((tablePadTopPx + result.getLineBottom(l)).roundToInt() <= viewportBottom) {
                        target = l
                        break
                    }
                }
            }
            val l = target ?: return@launch
            val offset = buf.offsetOf(l.coerceAtMost(buf.lineCount - 1), 0)
            if (offset != point) {
                goalColumn = null
                point = offset
            }
        }
    }

    /**
     * Исполнение команд хоста (S-058, имена = прежние журнальные):
     * `Alt+x` — палитра, при открытой панели повторный `C-s`/`C-r` листает
     * матчи, `C-g` закрывает панель/снимает mark, `C-v`/`M-v` — текст отчёта
     * страницей с клампом point (T-311, S-061 FR-3).
     */
    fun onHostCommand(name: String, source: InputSource) {
        // S-061 FR-3 (T-353): движения point по offset-ам буфера. Страницы
        // C-v/M-v катят ОКНО через pageCursor — исключаем SCROLL_UP/DOWN из
        // резолва движений (урок круга 3 T-352).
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
            Keymaps.CMD_ISEARCH_FORWARD -> {
                if (!findOpen) {
                    focusFindOnOpen = true
                    findOpen = true
                } else if (findMatches.isNotEmpty()) {
                    currentMatch = (currentMatch + 1) % findMatches.size
                }
            }
            Keymaps.CMD_ISEARCH_BACKWARD -> {
                if (!findOpen) {
                    focusFindOnOpen = true
                    findOpen = true
                } else if (findMatches.isNotEmpty()) {
                    currentMatch = (currentMatch - 1 + findMatches.size) % findMatches.size
                }
            }
            Keymaps.CMD_KEYBOARD_QUIT -> when {
                findOpen -> findOpen = false
                mark != null -> mark = null
                // Паритет occur (наблюдение 3 ревью T-353): C-g гасит палитру.
                else -> mxSheetOpen = false
            }
            Keymaps.CMD_SCROLL_UP -> pageCursor(down = true)
            Keymaps.CMD_SCROLL_DOWN -> pageCursor(down = false)
            // S-061 FR-3 (T-353): mark и копия региона; RET не привязан —
            // отчёт read-only, открывать нечего.
            "set-mark-command" -> if (!mxSheetOpen) setMarkCommand()
            "kill-ring-save" -> if (!mxSheetOpen) copyRegionCommand()
        }
    }
    // S-060 (T-329): фокус-менеджмент — паттерн повестки/outline (T-328):
    // диалог (палитра) гасит IME-связь хоста — первый Back закрывает её
    // (FR-10); после закрытия фокус возвращается хосту (клавиши без
    // повторного тапа, d10), экранная клавиатура — только если была до
    // диалога (подъём по тапу по таблице, P-003); панель поиска открыта —
    // фокус у её поля (D-14).
    LaunchedEffect(findOpen, mxSheetOpen) {
        when {
            mxSheetOpen -> {
                hostController.view?.hideKeyboard()
                hostController.view?.clearFocus()
            }
            findOpen -> Unit
            else -> {
                runCatching { hostController.view?.requestFocus() }
                if (hostController.keyboardShownByTap) hostController.view?.showKeyboard()
            }
        }
    }
    if (mxSheetOpen) {
        MxPaletteSheet(
            commands = mxCommands,
            onDismiss = { mxSheetOpen = false },
            onCommand = { command ->
                mxSheetOpen = false
                runMxCommand(command)
                // Гейт M81 (класс T-329): навигационная команда могла
                // запушить экран — гасим фокус до смерти хоста.
                hostController.releaseFocusForNavigation()
            },
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            // S-060 (T-329): экранные C-s/C-r/C-g при фокусе в поле панели
            // (FR-7); аппаратные при фокусе хоста идут в View напрямую.
            .panelKeysForward(
                hostController,
                enabled = findOpen && !mxSheetOpen,
            )
            .testTag("clocktable-screen"),
    ) {
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                // T-333 (dogfood T-331 п.3): клавиатура не накрывает отчёт —
                // паритет outline/occur/экрана версии.
                .imePadding(),
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = stringResource(R.string.clocktable_title),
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
                                Text("☰", fontFamily = FontFamily.Default)
                            }
                        }
                        IconButton(
                            onClick = onClose,
                            modifier = Modifier
                                .testTag("clocktable-close")
                                .semantics { contentDescription = closeLabel },
                        ) {
                            Text("✕", fontFamily = FontFamily.Default)
                        }
                    },
                )
            },
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
            ) {
                // S-060 (T-329): хост ввода — KeyHostView; фокус на входе,
                // экранная клавиатура — по тапу по таблице (P-003).
                KeyHost(
                    controller = hostController,
                    keymap = clocktableKm,
                    onCommand = { name, source -> onHostCommand(name, source) },
                    panelOwned = findOpen || mxSheetOpen,
                    modifier = Modifier.testTag("clocktable-key-host"),
                )
                if (snapshot == null) {
                    // The slot is empty — killed or process death (the report
                    // is never persisted, FR-B8): explained state, no crash.
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.clocktable_unavailable),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .padding(24.dp)
                                .testTag("clocktable-unavailable"),
                        )
                    }
                } else {
                    val scopeText = if (snapshot.scope == ClockTableParams.SCOPE_ALL) {
                        stringResource(R.string.clocktable_scope_all)
                    } else {
                        snapshot.scope.substringAfterLast('/')
                    }
                    val blockText = if (snapshot.block == ClockTableParams.BLOCK_THISWEEK) {
                        stringResource(R.string.clocktable_block_week)
                    } else {
                        stringResource(R.string.clocktable_block_today)
                    }
                    Text(
                        text = stringResource(R.string.clocktable_subtitle, scopeText, blockText),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                            .testTag("clocktable-subtitle"),
                    )
                    if (snapshot.truncated) {
                        Text(
                            text = stringResource(R.string.clocktable_truncated),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .padding(horizontal = 16.dp)
                                .testTag("clocktable-truncated"),
                        )
                    }
                    if (findOpen) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .testTag("clocktable-find-panel"),
                        ) {
                            OutlinedTextField(
                                value = findQuery,
                                onValueChange = { findQuery = it },
                                singleLine = true,
                                label = { Text(stringResource(R.string.outline_find_hint)) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(findFieldFocus)
                                    .testTag("clocktable-find-input"),
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (findQuery.isNotBlank()) {
                                    Text(
                                        text = stringResource(
                                            R.string.outline_find_count,
                                            if (findMatches.isEmpty()) {
                                                0
                                            } else {
                                                currentMatch.coerceIn(
                                                    0,
                                                    findMatches.lastIndex,
                                                ) + 1
                                            },
                                            findMatches.size,
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("clocktable-find-count"),
                                    )
                                } else {
                                    // S-052 FR-4: an empty query shows no
                                    // counter; no matches shows 0/0.
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                                IconButton(
                                    onClick = {
                                        currentMatch = (currentMatch - 1 + findMatches.size) %
                                            findMatches.size
                                    },
                                    enabled = findMatches.isNotEmpty(),
                                    modifier = Modifier
                                        .testTag("clocktable-find-prev")
                                        .semantics {
                                            contentDescription = findPreviousLabel
                                        },
                                ) { Text("‹") }
                                IconButton(
                                    onClick = {
                                        currentMatch = (currentMatch + 1) % findMatches.size
                                    },
                                    enabled = findMatches.isNotEmpty(),
                                    modifier = Modifier
                                        .testTag("clocktable-find-next")
                                        .semantics { contentDescription = findNextLabel },
                                ) { Text("›") }
                                IconButton(
                                    onClick = { findOpen = false },
                                    modifier = Modifier
                                        .testTag("clocktable-find-close")
                                        .semantics { contentDescription = findCloseLabel },
                                ) { Text("✕", fontFamily = FontFamily.Default) }
                            }
                        }
                    }
                    val matchColor = MaterialTheme.colorScheme.primaryContainer
                    val currentColor = MaterialTheme.colorScheme.primary
                    // S-061 (T-353): спаны point/региона по offset-ам всего
                    // текста — поверх find-спанов (FR-5). На keystroke
                    // пересобирается AnnotatedString отчёта, не список.
                    val reportText = remember(
                        snapshot.table,
                        findMatches,
                        currentMatch,
                        matchColor,
                        currentColor,
                        point,
                        regionBounds,
                    ) {
                        buildAnnotatedString {
                            append(snapshot.table)
                            findMatches.forEachIndexed { index, range ->
                                addStyle(
                                    SpanStyle(
                                        background = if (index == currentMatch) {
                                            currentColor
                                        } else {
                                            matchColor
                                        },
                                    ),
                                    range.first,
                                    range.last + 1,
                                )
                            }
                            regionBounds?.let { (a, b) ->
                                if (b > a) {
                                    addStyle(
                                        SpanStyle(background = matchColor.copy(alpha = 0.45f)),
                                        a.coerceIn(0, snapshot.table.length),
                                        b.coerceIn(0, snapshot.table.length),
                                    )
                                }
                            }
                            if (point < snapshot.table.length) {
                                addStyle(
                                    SpanStyle(background = matchColor),
                                    point,
                                    point + 1,
                                )
                            }
                        }
                    }
                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        if (snapshot.table.isBlank()) {
                            // Defensive: org normally returns a zero table for
                            // empty CLOCK data (FR-C1.4), never a blank one.
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = stringResource(R.string.clocktable_empty),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.testTag("clocktable-empty"),
                                )
                            }
                        } else {
                            // Read-only ASCII report: monospace, no wrap, both
                            // scroll axes (a wide table scrolls horizontally).
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    // S-058 FR-3 (T-311): высота видимой
                                    // области отчёта — для страницы.
                                    .onSizeChanged { tableViewportPx = it.height }
                                    // S-058 FR-2 (T-310): тап по контенту
                                    // поднимает экранную клавиатуру.
                                    .pointerInput(Unit) {
                                        detectTapGestures(onTap = { hostController.showKeyboardFromTap() })
                                    }
                                    .verticalScroll(tableScroll)
                                    .horizontalScroll(rememberScrollState())
                                    .padding(16.dp),
                            ) {
                                Text(
                                    text = reportText,
                                    fontFamily = AppMono,
                                    style = MaterialTheme.typography.bodyMedium,
                                    softWrap = false,
                                    // S-058 FR-3 (T-311): высота строки
                                    // моноширинного отчёта — шаг страницы.
                                    onTextLayout = { result ->
                                        // T-333: разметка — источник координат
                                        // reveal (эффект выше).
                                        tableLayout = result
                                        if (result.lineCount > 0) {
                                            val height = result.getLineBottom(0) - result.getLineTop(0)
                                            if (height > 0f) tableLineHeightPx = height
                                        }
                                    },
                                    modifier = Modifier
                                        .testTag("clocktable-table")
                                        // S-061 FR-4 (T-353): тап по отчёту
                                        // ставит point в символ под тапом
                                        // (softWrap=false: offset разметки =
                                        // offset буфера) и поднимает клавиатуру
                                        // (S-058 FR-2, прежний жест контента).
                                        .pointerInput(Unit) {
                                            detectTapGestures(onTap = { pos ->
                                                tableLayout?.let { layout ->
                                                    setPointLatest(layout.getOffsetForPosition(pos))
                                                }
                                                hostController.showKeyboardFromTap()
                                            })
                                        },
                                )
                            }
                        }
                        MxFab(
                            testTag = "clocktable-mx-fab",
                            onOpen = {
                                mxSheetOpen = true
                                AppLog.event(
                                    "ui.mx.open",
                                    attributes = mapOf("screen" to "clocktable"),
                                )
                            },
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(16.dp),
                        )
                        // S-061 §7 (T-353): modeline региона — число СИМВОЛОВ.
                        if (regionChars != null) {
                            Text(
                                text = stringResource(R.string.clocktable_mark_region, regionChars),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .fillMaxWidth()
                                    .background(MaterialTheme.colorScheme.primaryContainer)
                                    .padding(horizontal = 16.dp, vertical = 4.dp)
                                    .testTag("clocktable-mark-modeline"),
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
                                    .testTag("clocktable-no-mark"),
                            )
                        }
                    }
                }
            }
        }
    }
}
/**
 * Карта клавиш *Clocktable* (S-060, T-329; S-061 T-353): режим поверх общего
 * root (страницы/isearch/`C-g`/`M-x`) + символьные движения point по offset-ам
 * буфера отчёта (зеркало outlineKeymap). RET не привязан — отчёт read-only,
 * открывать нечего. У отчёта не было `M-s o` — наследованный префикс
 * поглощается (поверхность не принимает его, как раньше).
 */
internal fun clocktableKeymap(): Keymap =
    Keymaps.mode(KeyMode.CLOCKTABLE).apply {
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
        // S-059 FR-2/FR-4: mark и копия региона.
        bind(Chord(KeyCode.SPACE, ctrl = true), Binding.Command("set-mark-command"))
        bind(Chord(KeyCode.DIGIT2, ctrl = true), Binding.Command("set-mark-command"))
        bind(Chord(KeyCode.W, alt = true), Binding.Command("kill-ring-save"))
        bind(Chord(KeyCode.S, alt = true), Binding.Absorb)
    }
