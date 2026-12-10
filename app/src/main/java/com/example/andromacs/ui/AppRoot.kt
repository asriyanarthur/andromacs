package com.example.andromacs.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import com.example.andromacs.R
import com.example.andromacs.app.AppContainer
import com.example.andromacs.core.editor.PlanningDate
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.logging.EventKind
import com.example.andromacs.core.parser.AgendaDateParser
import com.example.andromacs.core.parser.Headline
import com.example.andromacs.core.parser.TodoKeywordSet
import com.example.andromacs.feature.clock.ClockOutcome
import com.example.andromacs.feature.planning.PlanningOutcome
import com.example.andromacs.feature.todo.TodoCycleOutcome
import com.example.andromacs.core.git.HistoryStatus
import com.example.andromacs.feature.agenda.AgendaHelpScreen
import com.example.andromacs.feature.agenda.AgendaRoute
import com.example.andromacs.feature.buffer.BufferListModel
import com.example.andromacs.feature.buffer.BufferListSaver
import com.example.andromacs.feature.buffer.BufferNavigation
import com.example.andromacs.feature.buffer.BufferView
import com.example.andromacs.feature.capture.CaptureCompletion
import com.example.andromacs.feature.capture.CaptureRoute
import com.example.andromacs.feature.capture.CaptureTemplatesRoute
import com.example.andromacs.feature.clocktable.ClocktableDialog
import com.example.andromacs.feature.clocktable.ClocktablePhase
import com.example.andromacs.feature.clocktable.ClocktableRoute
import com.example.andromacs.feature.diagnostics.DiagnosticsRoute
import com.example.andromacs.feature.editor.EditorRoute
import com.example.andromacs.feature.editor.EditorSaveState
import com.example.andromacs.feature.files.FileDrawerContent
import com.example.andromacs.feature.files.FolderSetupRoute
import com.example.andromacs.feature.files.FolderSetupViewModel
import com.example.andromacs.feature.mx.MxBufferSheet
import com.example.andromacs.feature.mx.MxCommands
import com.example.andromacs.feature.occur.OccurController
import com.example.andromacs.feature.occur.OccurRoute
import com.example.andromacs.feature.outline.OutlineLoadResult
import com.example.andromacs.feature.outline.OutlineRoute
import com.example.andromacs.feature.projectreplace.ProjectReplaceDoneDialog
import com.example.andromacs.feature.projectreplace.ProjectReplaceInputDialog
import com.example.andromacs.feature.projectreplace.ProjectReplacePhase
import com.example.andromacs.feature.projectreplace.ProjectReplacePreviewDialog
import com.example.andromacs.feature.properties.PropertiesLoad
import com.example.andromacs.feature.properties.PropertiesRoute
import com.example.andromacs.feature.properties.PropertiesSave
import com.example.andromacs.feature.properties.PropertyRow
import com.example.andromacs.feature.refile.RefileRoute
import com.example.andromacs.feature.search.SearchRoute
import com.example.andromacs.feature.settings.SettingsRoute
import com.example.andromacs.feature.versions.FileVersionsRoute
import com.example.andromacs.feature.versions.VersionViewRoute
import com.example.andromacs.ui.keys.KeyHostRegistry
import com.example.andromacs.ui.navigation.BackSignals
import com.example.andromacs.ui.navigation.DrawerHost
import com.example.andromacs.ui.navigation.HomeScreen
import com.example.andromacs.ui.navigation.NavState
import com.example.andromacs.ui.navigation.NavStateSaver
import com.example.andromacs.ui.navigation.NavigationBackHandler
import com.example.andromacs.ui.navigation.Screen
import com.example.andromacs.ui.navigation.ScreenBackGuard
import com.example.andromacs.ui.navigation.SearchOrigin
import com.example.andromacs.ui.navigation.StartDestination
import com.example.andromacs.ui.navigation.isExpandedDrawer
import com.example.andromacs.ui.navigation.openAgenda
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.util.UUID

/**
 * Корневая композиция приложения (S-026, ADR-0019).
 *
 * Держит типизированный стек [NavState] (S-026 FR-2), панель слева, единственный
 * обработчик «Назад» ([NavigationBackHandler]) и роутинг `when (navState.top)`.
 * Экранных `rememberSaveable`-флагов нет — только навигационные НЕ-флаги
 * (обновление outline, результат быстрой заметки, счётчики ключей ViewModel).
 *
 * ViewModel activity-scoped: создаются в `MainActivity` и передаются сюда.
 */
@Composable
internal fun AppRoot(
    container: AppContainer,
    filesViewModel: FolderSetupViewModel,
    diagnosticsLogPath: String?,
    diagnosticsCrashLogPath: String? = null,
) {
    val folderState by filesViewModel.state.collectAsState()
    // Проблема с папкой помнит, что экран файлов уже показывался:
    // пересканирование после «Повторить» (и первый скан после выбора папки)
    // не должно переключать экран на пустую повестку.
    var folderProblem by remember { mutableStateOf(false) }
    val homeScreen = StartDestination.home(folderState, folderProblem)
    LaunchedEffect(homeScreen) {
        folderProblem = homeScreen == HomeScreen.FILES
    }

    var navState by rememberSaveable(stateSaver = NavStateSaver) {
        mutableStateOf(NavState.initial(homeScreen))
    }
    // Корень стека — домашний экран (S-022): «Файлы .org», пока с папкой
    // проблема, иначе повестка. Явный переход на файлы всегда лежит выше
    // корня, поэтому подмена корня не теряет историю: «Назад» из открытого
    // файла возвращает на актуальный домашний экран. Смежный дубль после
    // подмены схлопывается (например, [Files, Agenda] + «папка вылечилась» →
    // [Agenda]).
    LaunchedEffect(homeScreen, navState.stack) {
        val root: Screen = when (homeScreen) {
            HomeScreen.AGENDA -> Screen.Agenda
            HomeScreen.FILES -> Screen.Files
        }
        if (navState.stack.first() != root) {
            navState = NavState(
                listOf(root) + navState.stack.drop(1).dropWhile { it == root },
            )
        }
    }

    // Навигационные НЕ-флаги (S-026 FR-5): обновление outline, результат
    // быстрой заметки и счётчики ключей ViewModel.
    var outlineRefresh by rememberSaveable { mutableStateOf(0) }
    // S-051: edit commands of the agenda pending-row bump this key.
    var agendaRefresh by rememberSaveable { mutableStateOf(0) }
    var captureResult by rememberSaveable { mutableStateOf(0) }
    var captureSession by rememberSaveable { mutableStateOf(0) }
    var propertiesSession by rememberSaveable { mutableStateOf(0) }
    var refileSession by rememberSaveable { mutableStateOf(0) }
    // The TODO keyword FALLBACK of the app (S-021 FR-7/FR-9 ред. M50, T-232):
    // outline/editor faces use the effective set of the open file, this set
    // applies to files without a `#+TODO:` directive. The agenda needs no set
    // at all (per-row done flag from the index). Re-read when a file is opened
    // and when the settings screen is closed.
    var todoKeywords by remember { mutableStateOf(TodoKeywordSet.DEFAULT) }

    // Реестр буферов сессии (S-041 FR-B1/B8, T-238): activity-scoped holder в
    // контейнере (прецедент narrowingSession). Список (path/порядок/lastView)
    // переживает смерть процесса через Bundle-примитивы (паттерн NavStateSaver);
    // dirty/*Occur*/кэши — только в памяти. Проекция поддерживается актуальной
    // для следующего сохранения; restore применяется ТОЛЬКО к пустому реестру
    // (свежий процесс) — поворот находит живой реестр и не трогает его.
    val bufferRegistry = container.bufferRegistry
    val bufferState by bufferRegistry.state.collectAsState()
    var savedBufferList by rememberSaveable(stateSaver = BufferListSaver) {
        mutableStateOf(bufferRegistry.persistableEntries())
    }
    LaunchedEffect(Unit) { bufferRegistry.restore(savedBufferList) }
    LaunchedEffect(bufferState.entries) {
        savedBufferList = bufferState.entries.filter { !BufferListModel.isSpecial(it.path) }
    }

    val top = navState.top
    val currentFilePath = navState.currentFilePath()
    val onSettings = top is Screen.Settings
    LaunchedEffect(currentFilePath, outlineRefresh, onSettings) {
        todoKeywords = container.todoKeywords()
    }
    // Keyed by name: one navigation record per screen change, not per
    // recomposition (S-013 edge cases, T-074).
    val screenName = top.logName()
    LaunchedEffect(screenName) {
        AppLog.event("nav.$screenName", EventKind.NAVIGATION)
    }

    // Регистрация буфера (S-041 FR-B1/B9, T-238): ЛЮБОЕ открытие файла —
    // все 6 точек диспетчеризации (панель, экран файлов, поиск, agenda,
    // ссылки, outline→editor) проходят через Screen.Outline/Editor, поэтому
    // смена вершины стека — единая точка регистрации (она же восстанавливает
    // текущий буфер после смерти процесса). Журнал: open — новый буфер,
    // switch — переключение на существующий (from — прежний экран).
    var previousScreenName by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(top) {
        val path: String?
        val view: BufferView?
        when (top) {
            is Screen.Outline -> {
                path = top.path
                view = BufferView.OUTLINE
            }
            is Screen.Editor -> {
                path = top.path
                view = BufferView.EDITOR
            }
            else -> {
                path = null
                view = null
            }
        }
        if (path != null && view != null) {
            val isNew = bufferRegistry.touch(path, view)
            AppLog.event(
                if (isNew) "ui.buffer.open" else "ui.buffer.switch",
                attributes = buildMap {
                    put("path", path)
                    put("view", view.name.lowercase())
                    if (!isNew) put("from", previousScreenName ?: "none")
                },
            )
        }
        previousScreenName = screenName
    }

    // The «История версий» entry is shown only when the history is available
    // (S-035 FR-E/FR-D). It is re-read on every screen change, so a toggle
    // changed in the settings screen is picked up on returning to the outline.
    val versionsAvailable by produceState(false, currentFilePath, screenName) {
        value = currentFilePath != null &&
            container.versionHistory.status() == HistoryStatus.AVAILABLE
    }

    // File drawer (S-020, T-114): state is shared by the screens that expose
    // it; the files screen and the editor never show it.
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val drawerScope = rememberCoroutineScope()
    // T-317 круг 2 (D-11 ревью): открытие панели гасит экранную клавиатуру —
    // как T-302 для повестки. Иначе после M-x `list-buffers` из редактора
    // первый системный «Назад» гасил IME, а не закрывал панель.
    val keyboard = LocalSoftwareKeyboardController.current
    // Permanent only on wide PORTRAIT screens (T-252, S-043 FR-2): the value
    // reads LocalConfiguration, so a rotation recomposes this root and the
    // hamburger comes back in landscape. Drawer state itself is not changed —
    // a permanent → modal switch simply renders the (closed) modal drawer.
    val expandedDrawer = isExpandedDrawer()
    val drawerOpen = drawerState.targetValue == DrawerValue.Open
    // Правая панель фильтров повестки (S-039 FR-C5/FR-C6): открытость hoisted
    // здесь, переживает поворот, но не смерть процесса. Одновременно открыт
    // только один drawer: открытие левого закрывает правый и наоборот.
    var filterPanelOpen by rememberSaveable { mutableStateOf(false) }
    // Правая быстрая панель-меню outline (S-038 FR-G3 ред. T-228): открытость
    // hoisted здесь (паттерн filterPanelOpen), переживает поворот.
    var quickPanelOpen by rememberSaveable { mutableStateOf(false) }
    // Inplace-панель «Найти» (S-043 FR-5, T-254): открытость hoisted здесь
    // (паттерн quickPanelOpen) — одна панель на буферные экраны (outline/occur/
    // editor), переживает поворот. «Назад» закрывает её первой среди контекстных
    // действий (BackOutcome.CloseFindPanel). Запрос принадлежит экрану, поэтому
    // смена верхнего экрана закрывает панель (LaunchedEffect(top) ниже).
    var findPanelOpen by rememberSaveable { mutableStateOf(false) }
    // S-041 FR-M2 (T-240): sheet `switch-to-buffer` — открытость hoisted здесь
    // (паттерн quickPanelOpen): один sheet на все экраны (outline/editor/
    // agenda), переживает поворот, не смерть процесса. Список и dirty-маркеры
    // читаются из реестра в момент композиции (всегда свежие).
    var bufferSheetOpen by rememberSaveable { mutableStateOf(false) }
    val emacsEngine by container.emacsEngines.collectAsState()
    // S-047 FR-5 (T-269): курсор-блок редактора — живая настройка (DataStore),
    // применяется сразу и переживает смерть процесса (паттерн fontSize).
    val blockCursorEnabled by container.blockCursorChanges.collectAsState(initial = true)
    // S-048 FR-3a (T-279): truncate-lines редактора — живая настройка; M-x
    // toggle-truncate-lines пишет её через репозиторий (паттерн blockCursor).
    val truncateLinesEnabled by container.truncateLinesChanges.collectAsState(initial = false)
    val settingsScope = rememberCoroutineScope()
    /**
     * S-051 FR-3: the agenda row carries only the selected planning date
     * (deadline wins over scheduled), so the pending `org-schedule`/
     * `org-deadline` DatePicker reads the existing date of the requested type
     * from the headline. `null` — no such date / file unavailable.
     */
    val readPlanningDate: suspend (String, Int, PlanningDate.Type) -> LocalDate? =
        { path, line, type ->
            withContext(Dispatchers.IO) {
                when (val loaded = container.outlineRepository.load(path)) {
                    is OutlineLoadResult.Loaded -> {
                        val headline = findHeadlineAt(loaded.document.roots, line)
                        val raw = if (type == PlanningDate.Type.SCHEDULED) {
                            headline?.planning?.scheduled
                        } else {
                            headline?.planning?.deadline
                        }
                        AgendaDateParser.parseDate(raw)
                    }

                    is OutlineLoadResult.Failure -> null
                }
            }
        }
    // S-044 FR-R2/FR-R3 (T-257): проект-замена — общий диспетчер agenda/
    // outline/editor. Сессия activity-scoped в контейнере; диалоги ввода/
    // dry-run/итога hoisted здесь (паттерн bufferSheetOpen), панель
    // подтверждения рисует экран редактора на текущем файле обхода.
    val projectReplace = container.projectReplaceSession
    val projectReplaceState by projectReplace.state.collectAsState()
    // S-045 FR-C2 (T-258): org-clocktable — общий диспетчер agenda/outline/
    // editor. Сессия activity-scoped в контейнере; диалог scope/block hoisted
    // здесь (паттерн projectReplace), результат живёт в слоте *Clocktable*
    // реестра (буфер-модель S-041, паттерн *Occur*).
    val clocktable = container.clocktableSession
    val clocktableState by clocktable.state.collectAsState()
    var projectReplacePattern by rememberSaveable { mutableStateOf("") }
    var projectReplaceWith by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(projectReplaceState.phase) {
        if (projectReplaceState.phase != ProjectReplacePhase.INPUT &&
            projectReplaceState.phase != ProjectReplacePhase.SCANNING
        ) {
            projectReplacePattern = ""
            projectReplaceWith = ""
        }
    }
    // Навигация обхода: файл открывается В РЕДАКТОРЕ на строке матча —
    // правило switch-to-buffer (S-041 FR-B3): replace вершины-буферного
    // экрана, push с прочих. Буфер регистрируется единой точкой на смене top.
    SideEffect {
        projectReplace.navigate = { path, line ->
            val target = Screen.Editor(path, line)
            val currentTop = navState.top
            navState = if (currentTop is Screen.Outline ||
                currentTop is Screen.Editor ||
                currentTop is Screen.Occur ||
                currentTop is Screen.Clocktable
            ) {
                navState.replace(target)
            } else {
                navState.push(target)
            }
        }
        // S-045 FR-C2.2 (T-258): успешный отчёт открывает буфер *Clocktable*
        // (push, паттерн *Occur*); повторный запуск с самого экрана отчёта
        // (US-88) заменяет слот, а не плодит дубли экрана.
        clocktable.navigate = {
            if (navState.top !is Screen.Clocktable) {
                navState = navState.push(Screen.Clocktable)
            }
        }
    }
    val showDrawer = top is Screen.Outline ||
        top is Screen.Agenda ||
        top is Screen.Search ||
        // S-041 FR-B7 (T-238, amend S-020 FR-A1/OQ-035): панель открывается и
        // в редакторе — переключение буфера сохраняет dirty-правки в буфере.
        top is Screen.Editor ||
        // S-041 FR-O9 (ред. M54 dogfood, T-242): *Occur* — полноправный буфер,
        // левая панель доступна и на его экране (строка *Occur* выделена).
        top is Screen.Occur ||
        // S-045 FR-C2.2 (T-258): *Clocktable* — тот же буферный паритет.
        top is Screen.Clocktable
    val openDrawer: () -> Unit = {
        AppLog.event("ui.drawer.open")
        filterPanelOpen = false
        quickPanelOpen = false
        keyboard?.hide()
        drawerScope.launch { drawerState.open() }
        Unit
    }
    val closeDrawer: () -> Unit = {
        AppLog.event("ui.drawer.close")
        drawerScope.launch { drawerState.close() }
        Unit
    }
    val openFilterPanel: () -> Unit = {
        AppLog.event("ui.agenda.filter_panel.open")
        if (drawerOpen) closeDrawer()
        filterPanelOpen = true
    }
    val closeFilterPanel: () -> Unit = {
        AppLog.event("ui.agenda.filter_panel.close")
        filterPanelOpen = false
    }
    // Быстрая панель-меню outline (S-038 FR-G3 ред. T-228): одновременно открыт
    // только один drawer — открытие левого закрывает правый и наоборот.
    val openQuickPanel: () -> Unit = {
        // ui.mx.quick_open пишет сам жест (FR-G6) — здесь не дублируем.
        // drawerState читается в момент вызова: детектор outline ключуется
        // quickPanelOpen и мог захватить лямбду до открытия левого drawer.
        if (drawerState.targetValue == DrawerValue.Open) closeDrawer()
        quickPanelOpen = true
    }
    val closeQuickPanel: () -> Unit = {
        // S-041 FR-O9 (ред. M54 dogfood, T-242): та же hoisted-панель обслуживает
        // outline и *Occur* — событие закрытия скоуплено верхним экраном.
        AppLog.event(
            if (navState.top is Screen.Occur) "ui.occur.quick_close" else "ui.outline.quick_panel.close",
        )
        quickPanelOpen = false
    }
    // Inplace-панель «Найти» (S-043 FR-5, T-254): открытие/закрытие hoisted
    // (паттерн quickPanelOpen). Закрытие скоуплено верхним экраном для журнала;
    // запрос и подсветку сбрасывает сам экран (LaunchedEffect(findOpen)).
    val openFindPanel: () -> Unit = { findPanelOpen = true }
    val closeFindPanel: () -> Unit = {
        AppLog.event(
            when (navState.top) {
                is Screen.Occur -> "ui.occur.find_close"
                is Screen.Editor -> "ui.editor.find_close"
                // S-058 FR-5 (T-312): isearch повестки и мини-панель версии.
                is Screen.Agenda -> "ui.agenda.search_close"
                is Screen.VersionView -> "ui.version.find_close"
                else -> "ui.outline.find_close"
            },
        )
        findPanelOpen = false
    }
    // Смена верхнего экрана закрывает панель поиска: запрос принадлежит экрану
    // (паттерн «панель не переживает навигацию»). Поворот top не меняет — панель
    // и запрос переживают конфигурацию.
    LaunchedEffect(top) { findPanelOpen = false }
    // On wide screens the drawer is permanent and has no hamburger.
    val drawerOnOpen: (() -> Unit)? = if (expandedDrawer) null else openDrawer

    val pop: () -> Unit = { navState = navState.pop() }
    val push: (Screen) -> Unit = { navState = navState.push(it) }
    // Контекстные «Назад» верхних экранов (S-026 FR-3): экран сообщает
    // диспетчеру, обработает ли нажатие сам.
    val outlineGuard = remember { ScreenBackGuard() }
    val editorGuard = remember { ScreenBackGuard() }
    // Undo повестки (S-039 FR-C7, T-224): «Назад» снимает активный запрос,
    // затем фильтр; чистая повестка — выход (S-022).
    val agendaGuard = remember { ScreenBackGuard() }

    // S-041 FR-O1 (T-239): публичный вход occur — диалог regex рендерят
    // роуты outline/редактора, M-x-диспетчер (T-240) откроет его через
    // колбэк onOccur. Holder hoisted здесь (паттерн quickPanelOpen): один
    // на экран-источник, переживает поворот, не смерть процесса.
    val outlineOccurController = remember { OccurController() }
    val editorOccurController = remember { OccurController() }

    val openFileFromDrawer: (String) -> Unit = { filePath ->
        val current = navState.top
        if (current is Screen.Outline && current.path == filePath) {
            closeDrawer()
        } else {
            AppLog.event(
                "ui.drawer.file_open",
                attributes = mapOf("file" to filePath),
            )
            captureResult = 0
            // Открытие файла панелью начинает новую ветку: под файлом
            // остаётся только домашний экран.
            navState = NavState.initial(homeScreen).push(Screen.Outline(filePath))
            closeDrawer()
        }
    }

    // --- Буферы: переключение и kill (S-041 FR-B3/B4, T-238) ----------------

    // FR-B3: тап по буферу → закрыть панель → lastView-экран; вершина
    // Outline/Editor → replace (Emacs switch-to-buffer замещает окно, стек не
    // растёт), иначе push. Тап по текущему буферу — просто закрыть панель.
    val switchToBuffer: (String) -> Unit = { path ->
        closeDrawer()
        val entry = bufferRegistry.state.value.entries.firstOrNull { it.path == path }
        if (entry != null) {
            navState = BufferNavigation.switchTo(navState, entry)
        }
    }
    val onBufferClick: (String) -> Unit = { path ->
        val current = navState.top
        val isCurrent = (current is Screen.Outline && current.path == path) ||
            (current is Screen.Editor && current.path == path) ||
            // S-041 FR-B3 (T-239): тап по текущему *Occur* — закрыть панель.
            (current is Screen.Occur && path == BufferListModel.OCCUR_PATH) ||
            // S-045 FR-C2.2 (T-258): тап по текущему *Clocktable* — то же.
            (current is Screen.Clocktable && path == BufferListModel.CLOCKTABLE_PATH)
        if (isCurrent) closeDrawer() else switchToBuffer(path)
    }

    // S-041 FR-M2 (T-240): текущий буфер для маркера `.` в sheet
    // switch-to-buffer (файловый экран — его path; *Occur* — специальный слот).
    val currentBufferPath: String? = when (top) {
        is Screen.Outline -> top.path
        is Screen.Editor -> top.path
        Screen.Occur -> BufferListModel.OCCUR_PATH
        Screen.Clocktable -> BufferListModel.CLOCKTABLE_PATH
        else -> null
    }
    // Тап по буферу в sheet: закрыть sheet → переключение по правилу FR-B3
    // (replace вершины-файлового экрана / push с прочих, BufferNavigation).
    // Тап по текущему буферу — просто закрыть sheet (паттерн onBufferClick).
    // Журнал ui.buffer.switch пишет единая точка регистрации на смене top.
    val onSheetBufferClick: (String) -> Unit = { path ->
        bufferSheetOpen = false
        if (path != currentBufferPath) {
            val entry = bufferRegistry.state.value.entries.firstOrNull { it.path == path }
            if (entry != null) {
                navState = BufferNavigation.switchTo(navState, entry)
            }
        }
    }

    // FR-B4: kill освобождает состояние (editor-VM/кэш outline/narrowing) и
    // НИКОГДА не трогает файл на диске. Kill текущего → следующий MRU-буфер,
    // буферов не осталось → домашний экран (BufferNavigation, JVM-тест).
    val killBuffer: (String) -> Unit = { path ->
        val wasDirty = path in bufferRegistry.state.value.dirtyPaths
        bufferRegistry.kill(path)
        AppLog.event(
            "ui.buffer.kill",
            attributes = mapOf("path" to path, "dirty" to wasDirty.toString()),
        )
        // S-041 FR-O5/O7 (T-239): kill *Occur* удаляет снапшот; экран на
        // вершине — pop (BufferNavigation.afterKill).
        if (path == BufferListModel.OCCUR_PATH) {
            AppLog.event("ui.occur.kill")
        }
        // S-045 FR-C2.2 (T-258): kill *Clocktable* — то же правило.
        if (path == BufferListModel.CLOCKTABLE_PATH) {
            AppLog.event("ui.clocktable.kill")
        }
        navState = BufferNavigation.afterKill(
            navState,
            path,
            bufferRegistry.state.value.entries,
            homeScreen,
        )
    }

    // Dirty-буфер: диалог «Буфер изменён» [Сохранить/Не сохранять/Отмена].
    // Сохранить — существующий save-pipeline editor-VM; ошибка/конфликт →
    // буфер НЕ закрывается (сообщение в диалоге). Не сохранять — release+kill.
    var killDialogPath by rememberSaveable { mutableStateOf<String?>(null) }
    var killSaving by remember { mutableStateOf(false) }
    var killSaveFailed by remember { mutableStateOf(false) }
    val onBufferKill: (String) -> Unit = { path ->
        if (path in bufferRegistry.state.value.dirtyPaths) {
            killSaveFailed = false
            killDialogPath = path
        } else {
            killBuffer(path)
        }
    }
    val saveAndKill: (String) -> Unit = { path ->
        val editorViewModel = bufferRegistry.editor(path)
        if (editorViewModel == null) {
            // Живого editor-VM нет (нечего сохранять) — обычное закрытие.
            killDialogPath = null
            killBuffer(path)
        } else if (!killSaving) {
            killSaving = true
            drawerScope.launch {
                editorViewModel.save()
                val outcome = editorViewModel.saveState.first { it !is EditorSaveState.Saving }
                killSaving = false
                if (outcome is EditorSaveState.Saved) {
                    killDialogPath = null
                    killBuffer(path)
                } else {
                    // Ошибка/конфликт/правка во время записи: буфер остаётся.
                    killSaveFailed = true
                }
            }
        }
    }

    val drawerContent: @Composable ColumnScope.() -> Unit = {
        FileDrawerContent(
            state = folderState,
            // S-041 FR-O9 (ред. M54 dogfood, T-242): на экране *Occur* текущий
            // буфер — специальный слот (строка *Occur* выделена), не файл под ним.
            // S-045 (T-258): *Clocktable* — тот же специальный слот.
            currentPath = when (top) {
                is Screen.Occur -> BufferListModel.OCCUR_PATH
                is Screen.Clocktable -> BufferListModel.CLOCKTABLE_PATH
                else -> currentFilePath
            },
            buffers = bufferState.entries,
            dirtyPaths = bufferState.dirtyPaths,
            onBufferClick = onBufferClick,
            onBufferKill = onBufferKill,
            onFileClick = openFileFromDrawer,
            onRefresh = {
                AppLog.event("ui.drawer.refresh")
                filesViewModel.refresh()
            },
            onChooseFolder = {
                closeDrawer()
                navState = NavState.initial(homeScreen)
            },
            onFolderScreen = {
                AppLog.event("ui.drawer.folder")
                closeDrawer()
                val current = navState.top
                navState = when {
                    current is Screen.Files -> navState
                    // Поиск остаётся верхним экраном: файлы встают под него,
                    // «Назад» из поиска вернёт на них.
                    current is Screen.Search -> NavState(
                        navState.stack.dropLast(1) + Screen.Files + current,
                    )
                    else -> navState.push(Screen.Files)
                }
            },
            onSearch = {
                closeDrawer()
                captureResult = 0
                AppLog.event("ui.drawer.search")
                if (navState.top !is Screen.Search) {
                    navState = navState.push(
                        Screen.Search(
                            origin = when (navState.top) {
                                is Screen.Agenda -> SearchOrigin.AGENDA
                                is Screen.Files -> SearchOrigin.FILES
                                else -> SearchOrigin.FILE
                            },
                            returnPath = currentFilePath,
                        ),
                    )
                }
            },
            onAgenda = {
                closeDrawer()
                captureResult = 0
                AppLog.event("ui.drawer.agenda")
                navState = navState.openAgenda()
            },
            onSettings = {
                closeDrawer()
                AppLog.event("ui.drawer.settings")
                navState = navState.push(Screen.Settings)
            },
        )
    }

    NavigationBackHandler(
        navState = navState,
        signals = BackSignals(
            filterPanelOpen = filterPanelOpen,
            // Сигнал скоуплен верхним outline/occur: hoisted-флаг переживает
            // навигацию, чужие экраны «Назад» не перехватываются (T-228;
            // S-041 FR-O9 ред. M54 dogfood, T-242 — *Occur* делит ту же панель).
            outlineQuickPanelOpen = quickPanelOpen && (top is Screen.Outline || top is Screen.Occur),
            drawerOpen = drawerOpen,
            // S-043 FR-5 (T-254): панель поиска скоуплена верхним буферным
            // экраном (outline/occur/editor); hoisted-флаг переживает навигацию,
            // чужие экраны «Назад» не перехватываются (паттерн quickPanelOpen).
            // S-058 FR-5 (T-312): +повестка (isearch по строкам) и просмотр
            // версии (мини-панель поиска по снимку).
            findPanelOpen = findPanelOpen &&
                (top is Screen.Outline || top is Screen.Occur || top is Screen.Editor ||
                    top is Screen.Agenda || top is Screen.VersionView),
            // S-041 FR-B7 (T-238): dirty больше не перехватывает «Назад»
            // (буфер жив); guard редактора сообщает только о конфликте сохранения.
            editorSaveConflict = editorGuard.active,
            outlineNarrowingActive = outlineGuard.active,
            agendaFilterUndoActive = agendaGuard.active,
        ),
        onCloseFilterPanel = closeFilterPanel,
        onCloseQuickPanel = closeQuickPanel,
        onCloseFindPanel = closeFindPanel,
        onCloseDrawer = closeDrawer,
        onHandledByScreen = {
            when (navState.top) {
                is Screen.Editor -> editorGuard.requestBack()
                is Screen.Outline -> outlineGuard.requestBack()
                is Screen.Agenda -> agendaGuard.requestBack()
                else -> Unit
            }
        },
        onPop = {
            // Экранные события «Назад» (S-013/T-074) остаются в журнале: их
            // раньше писали системные обработчики экранов.
            when (navState.top) {
                is Screen.Editor -> AppLog.event("ui.editor.back")
                is Screen.Outline -> AppLog.event("ui.outline.back")
                is Screen.Agenda -> AppLog.event("ui.agenda.back")
                is Screen.Search -> AppLog.event("ui.search.back")
                is Screen.Properties -> AppLog.event("ui.properties.back")
                is Screen.Refile -> AppLog.event("ui.refile.back")
                else -> Unit
            }
            navState = navState.pop()
        },
    )

    val screenContent: @Composable () -> Unit = {
        when (val screen = navState.top) {
            Screen.Agenda -> AgendaRoute(
                repository = container.agendaRepository,
                indexStatusStore = container.indexStatusStore,
                mirrorStatusStore = container.mirrorStatusStore,
                emacsAgendaSource = container.emacsAgendaSource,
                // Undo запроса/фильтра системной «Назад» (S-039 FR-C7, T-224).
                backGuard = agendaGuard,
                // null → домашний экран: «Назад» выходит из приложения.
                onBack = if (navState.canPop) pop else null,
                onOpenDrawer = drawerOnOpen,
                // T-302 (ревью M73 D-3): файловый drawer подавляет ввод/IME
                // повестки — клавиатура FR-9 не перекрывает низ панели.
                fileDrawerOpen = drawerOpen,
                // S-058 FR-5 (T-312): панель isearch по строкам повестки.
                findPanelOpen = findPanelOpen,
                onOpenFindPanel = openFindPanel,
                onCloseFindPanel = closeFindPanel,
                // T-322 (OQ-053): общий kill-ring приложения — M-w повестки
                // кладёт копию, редактор вставляет C-y.
                killRing = container.killRing,
                // Справка открывается поверх повестки: панель закрывается,
                // чтобы «Назад» из справки снимал экран, а не панель под ним.
                onOpenHelp = {
                    filterPanelOpen = false
                    push(Screen.AgendaHelp)
                },
                // S-038 FR-G2 (ред. M47, T-227): палитра M-x на повестке открывает
                // capture той же typed-навигацией, что и outline-роут (FR-T5).
                onOpenCapture = {
                    captureResult = 0
                    captureSession += 1
                    push(Screen.Capture(captureSession))
                },
                // S-041 FR-M2 (T-240): switch-to-buffer открывает hoisted
                // sheet; list-buffers использует onOpenDrawer (null на
                // широком экране — команда скрыта, паттерн FR-T5).
                onSwitchToBuffer = { bufferSheetOpen = true },
                // S-044 FR-R2/FR-R3 (T-257): проект-замена доступна с повестки
                // (общий диспетчер зеркала) — открывает hoisted-диалог ввода.
                onProjectReplace = { regex -> projectReplace.openInput(regex) },
                // S-045 FR-C2.1 (T-258): org-clocktable с повестки — текущий
                // файл стека (если есть), иначе область «все файлы».
                onClocktable = { clocktable.openInput(currentFilePath) },
                // S-051: edit actions of the pending-row. Every completed
                // call bumps agendaRefresh (the route reloads the list).
                onCycleTodo = { path, line ->
                    settingsScope.launch {
                        val saved = try {
                            container.todoCycleRepository.cycle(path, line) is
                                TodoCycleOutcome.Saved
                        } catch (cancellation: CancellationException) {
                            throw cancellation
                        } catch (_: Exception) {
                            false
                        }
                        if (!saved) logAgendaEditFailure(MxCommands.ORG_TODO)
                        agendaRefresh += 1
                    }
                },
                onClockIn = { path, line ->
                    settingsScope.launch {
                        val saved = try {
                            container.clockRepository.clockIn(path, line) is ClockOutcome.Saved
                        } catch (cancellation: CancellationException) {
                            throw cancellation
                        } catch (_: Exception) {
                            false
                        }
                        if (!saved) logAgendaEditFailure(MxCommands.ORG_CLOCK_IN)
                        agendaRefresh += 1
                    }
                },
                onCreateId = { path, line ->
                    settingsScope.launch {
                        var outcome = "failed"
                        try {
                            when (val load = container.propertiesRepository.load(path, line)) {
                                is PropertiesLoad.Loaded -> {
                                    val hasId = load.properties.any { row ->
                                        row.key.equals("ID", ignoreCase = true)
                                    }
                                    if (hasId) {
                                        outcome = "exists"
                                    } else {
                                        val properties = load.properties + PropertyRow(
                                            "ID",
                                            UUID.randomUUID().toString(),
                                        )
                                        when (
                                            container.propertiesRepository.save(
                                                path,
                                                line,
                                                load.raw,
                                                properties,
                                            )
                                        ) {
                                            PropertiesSave.Saved -> outcome = "created"
                                            is PropertiesSave.Failed -> Unit
                                        }
                                    }
                                }

                                is PropertiesLoad.Failed -> Unit
                            }
                        } catch (cancellation: CancellationException) {
                            throw cancellation
                        } catch (_: Exception) {
                            // outcome stays failed
                        }
                        if (outcome == "failed") {
                            logAgendaEditFailure(MxCommands.ORG_ID_GET_CREATE)
                        } else {
                            AppLog.event(
                                "ui.id.create",
                                attributes = mapOf("outcome" to outcome),
                            )
                        }
                        agendaRefresh += 1
                    }
                },
                onSetPlanning = { path, line, type, date ->
                    settingsScope.launch {
                        val saved = try {
                            container.planningRepository.setPlanning(path, line, type, date) is
                                PlanningOutcome.Saved
                        } catch (cancellation: CancellationException) {
                            throw cancellation
                        } catch (_: Exception) {
                            false
                        }
                        if (!saved) logAgendaEditFailure(
                            if (type == PlanningDate.Type.SCHEDULED) {
                                MxCommands.ORG_SCHEDULE
                            } else {
                                MxCommands.ORG_DEADLINE
                            },
                        )
                        agendaRefresh += 1
                    }
                },
                onClockOut = {
                    settingsScope.launch {
                        val saved = try {
                            container.clockRepository.clockOutAny() is ClockOutcome.Saved
                        } catch (cancellation: CancellationException) {
                            throw cancellation
                        } catch (_: Exception) {
                            false
                        }
                        if (!saved) logAgendaEditFailure(MxCommands.ORG_CLOCK_OUT)
                        agendaRefresh += 1
                    }
                },
                onReadPlanningDate = readPlanningDate,
                refreshKey = agendaRefresh,
                filterPanelOpen = filterPanelOpen,
                onOpenFilterPanel = openFilterPanel,
                onCloseFilterPanel = closeFilterPanel,
                onOpen = { filePath, startLine, focus ->
                    push(Screen.Outline(filePath, startLine, focus))
                },
                onRefile = { path, line ->
                    refileSession += 1
                    push(Screen.Refile(path, line, refileSession))
                },
                onProperties = { path, line ->
                    propertiesSession += 1
                    push(Screen.Properties(path, line, propertiesSession))
                },
            )

            Screen.Files -> FolderSetupRoute(
                viewModel = filesViewModel,
                onFileClick = { file ->
                    captureResult = 0
                    navState = NavState.initial(homeScreen)
                        .push(Screen.Outline(file.relativePath))
                },
                emacsEngine = emacsEngine,
                onSearch = {
                    captureResult = 0
                    push(Screen.Search(SearchOrigin.FILES))
                },
                onAgenda = {
                    captureResult = 0
                    push(Screen.Agenda)
                },
                onSettings = { push(Screen.Settings) },
                onCapture = {
                    captureResult = 0
                    captureSession += 1
                    push(Screen.Capture(captureSession))
                },
                captureCompletion = when (captureResult) {
                    1 -> CaptureCompletion(created = true)
                    2 -> CaptureCompletion(created = false)
                    else -> null
                },
            )

            Screen.AgendaHelp -> AgendaHelpScreen(onBack = pop)

            // S-041 FR-O3/O4 (T-239): *Occur* — снапшот в реестре, прыжок
            // push'ится поверх (FR-O4 ред.: scroll-only, «Назад» в один шаг).
            // FR-O9 (ред. M54 dogfood, T-242): паритет с обычным буфером — FAB/
            // палитра, левая панель (☰/свайп), правая панель-меню (hoisted
            // quickPanelOpen), switch-to-buffer (sheet) и kill-buffer (pop).
            Screen.Occur -> OccurRoute(
                registry = bufferRegistry,
                repository = container.outlineRepository,
                onBack = pop,
                onJump = { target -> push(target) },
                onOpenDrawer = drawerOnOpen,
                quickPanelOpen = quickPanelOpen,
                onOpenQuickPanel = openQuickPanel,
                onCloseQuickPanel = closeQuickPanel,
                findPanelOpen = findPanelOpen,
                onOpenFindPanel = openFindPanel,
                onCloseFindPanel = closeFindPanel,
                onSwitchToBuffer = { bufferSheetOpen = true },
                onKillBuffer = { onBufferKill(BufferListModel.OCCUR_PATH) },
                // S-052: global clock-out from the buffer screen.
                onClockOut = {
                    settingsScope.launch { container.clockRepository.clockOutAny() }
                },
                // S-049 FR-4: global commands from *Occur*. The clocktable
                // scope follows the file of the occur snapshot.
                onOpenCapture = {
                    captureResult = 0
                    captureSession += 1
                    push(Screen.Capture(captureSession))
                },
                onClocktable = { path -> clocktable.openInput(path) },
                onOpenAgenda = {
                    captureResult = 0
                    navState = navState.openAgenda()
                },
                onProjectReplace = { regex -> projectReplace.openInput(regex) },
                killRing = container.killRing,
                // S-065 FR-5 (T-368): file-path apply of occur-edit.
                fileStore = container.occurEditFileStore,
            )

            // S-045 FR-C2.2 (T-258): *Clocktable* — read-only отчёт в слоте
            // реестра (паттерн *Occur*): MRU/kill/switch, левая панель, M-x
            // FAB/палитра; повторный org-clocktable заменяет таблицу (US-88).
            Screen.Clocktable -> ClocktableRoute(
                registry = bufferRegistry,
                onBack = pop,
                onOpenDrawer = drawerOnOpen,
                onSwitchToBuffer = { bufferSheetOpen = true },
                onKillBuffer = { onBufferKill(BufferListModel.CLOCKTABLE_PATH) },
                onRerun = { clocktable.openInput(currentFilePath) },
                // S-052: global clock-out from the report screen.
                onClockOut = {
                    settingsScope.launch { container.clockRepository.clockOutAny() }
                },
                // S-049 FR-4: global capture/agenda/project from the report.
                onOpenCapture = {
                    captureResult = 0
                    captureSession += 1
                    push(Screen.Capture(captureSession))
                },
                onOpenAgenda = {
                    captureResult = 0
                    navState = navState.openAgenda()
                },
                onProjectReplace = { regex -> projectReplace.openInput(regex) },
                killRing = container.killRing,
            )

            Screen.CaptureTemplates -> CaptureTemplatesRoute(
                repository = container.captureTemplateRepository,
                onBack = pop,
            )

            Screen.Diagnostics -> DiagnosticsRoute(
                eventLog = container.eventLog,
                logPath = diagnosticsLogPath,
                // T-335: отчёт прикладывает хвост краш-лога (T-323), если
                // приложение падало с момента последней ротации.
                crashLogPath = diagnosticsCrashLogPath,
                onBack = pop,
            )

            is Screen.Properties -> PropertiesRoute(
                repository = container.propertiesRepository,
                relativePath = screen.path,
                startLine = screen.startLine,
                viewModelKey = "properties:${screen.session}",
                onBack = pop,
                onSaved = {
                    pop()
                    outlineRefresh += 1
                    agendaRefresh += 1
                },
            )

            is Screen.Refile -> RefileRoute(
                repository = container.refileRepository,
                sourcePath = screen.path,
                sourceStartLine = screen.startLine,
                viewModelKey = "refile:${screen.session}",
                onCancel = pop,
                onMoved = {
                    pop()
                    outlineRefresh += 1
                    agendaRefresh += 1
                },
                emacsEngine = emacsEngine,
                emacsWriter = container.emacsRefileWriter,
            )

            Screen.Settings -> SettingsRoute(
                settingsRepository = container.folderSettingsRepository,
                engines = container.emacsEngines,
                refreshEngine = { container.refreshEmacsEngine() },
                restartEngine = { container.restartEmacsEngine() },
                // A changed keyword set invalidates the cached index (S-021 FR-10).
                applyTodoKeywords = { container.applyTodoKeywords(it) },
                // A changed tag-exclusion list is re-sent to the engine (S-054 FR-5).
                applyTagsExcludeFromInheritance = {
                    container.applyTagsExcludeFromInheritance(it)
                },
                onOpenCaptureTemplates = { push(Screen.CaptureTemplates) },
                onOpenDiagnostics = { push(Screen.Diagnostics) },
                onBack = pop,
            )

            is Screen.Capture -> CaptureRoute(
                repository = container.captureRepository,
                templateRepository = container.captureTemplateRepository,
                templateWriter = container.captureTemplateWriter,
                emacsEngine = emacsEngine,
                emacsCaptureWriter = container.emacsCaptureWriter,
                viewModelKey = "capture:${screen.session}",
                onBack = pop,
                onSaved = { completion ->
                    captureResult = if (completion.created) 1 else 2
                    pop()
                    filesViewModel.refresh()
                },
            )

            is Screen.Search -> SearchRoute(
                repository = container.searchRepository,
                contentRepository = container.contentSearchRepository,
                indexStatusStore = container.indexStatusStore,
                onReindex = { container.indexScheduling.enqueue() },
                onBack = pop,
                onOpenDrawer = drawerOnOpen,
                currentFilePath = screen.returnPath,
                // S-058 FR-8 (T-310): буферные команды палитры поиска.
                onSwitchToBuffer = { bufferSheetOpen = true },
                onKillBuffer = { onBufferKill(screen.returnPath ?: "") },
                onOpen = { filePath, startLine ->
                    push(Screen.Outline(filePath, startLine))
                },
                // S-061 (T-353): общий kill-ring приложения — M-w региона
                // результатов кладёт копию в ring редактора (T-322).
                killRing = container.killRing,
            )

            is Screen.Editor -> EditorRoute(
                relativePath = screen.path,
                repository = container.editorRepository,
                saveRepository = container.editorSaveRepository,
                narrowingSession = container.narrowingSession,
                initialStartLine = screen.initialStartLine,
                // T-265 (S-044 FR-R4): вход из M-x outline — одноразовый
                // автодиалог замены (в encode/decode не пишется).
                initialReplaceRegex = screen.initialReplaceRegex,
                backGuard = editorGuard,
                onBack = pop,
                todoKeywords = todoKeywords,
                bufferRegistry = bufferRegistry,
                // T-322 (OQ-053): общий kill-ring приложения — один ring на
                // сессию, как в Emacs (AppContainer).
                killRing = container.killRing,
                onOpenDrawer = drawerOnOpen,
                findPanelOpen = findPanelOpen,
                onOpenFindPanel = openFindPanel,
                onCloseFindPanel = closeFindPanel,
                occurController = editorOccurController,
                onOpenOccur = { push(Screen.Occur) },
                // S-041 FR-M2 (T-240): sheet буферов и kill текущего буфера
                // (диалог T-238, если dirty) — те же колбэки, что у панели.
                onSwitchToBuffer = { bufferSheetOpen = true },
                onKillBuffer = { onBufferKill(screen.path) },
                // S-044 FR-R2/FR-R3 (T-257): сессия проект-замены — панель
                // подтверждения обхода и вход M-x рисует экран редактора.
                projectReplaceSession = projectReplace,
                // S-045 FR-C2.1 (T-258): org-clocktable из редактора.
                onClocktable = { clocktable.openInput(screen.path) },
                // S-050 FR-3: cross-screen M-x actions (clean buffer only —
                // the editor screen gates them before invoking).
                onOpenAgenda = {
                    captureResult = 0
                    navState = navState.openAgenda()
                },
                onOpenCapture = {
                    captureResult = 0
                    captureSession += 1
                    push(Screen.Capture(captureSession))
                },
                onRefile = { line ->
                    refileSession += 1
                    push(Screen.Refile(screen.path, line, refileSession))
                },
                onProperties = { line ->
                    propertiesSession += 1
                    push(Screen.Properties(screen.path, line, propertiesSession))
                },
                onOpenVersions = if (versionsAvailable) {
                    { push(Screen.FileVersions(screen.path)) }
                } else {
                    null
                },
                // S-050 FR-5: the outline export flow, keyed by editor path.
                exportRepository = container.emacsExportRepository,
                engine = { container.emacsEngine },
                // S-047 FR-5 (T-269): курсор-блок из настроек.
                blockCursorEnabled = blockCursorEnabled,
                // S-048 FR-3a (T-279): truncate-lines — живая настройка и
                // запись из M-x toggle-truncate-lines (флип текущего значения).
                truncateLinesEnabled = truncateLinesEnabled,
                onToggleTruncateLines = {
                    settingsScope.launch {
                        container.folderSettingsRepository.writeTruncateLines(
                            !truncateLinesEnabled,
                        )
                    }
                },
            )

            is Screen.FileVersions -> FileVersionsRoute(
                relativePath = screen.path,
                history = container.versionHistory,
                saveRepository = container.editorSaveRepository,
                onBack = pop,
                onOpenVersion = { hash ->
                    push(Screen.VersionView(screen.path, hash))
                },
                onOpenSettings = { push(Screen.Settings) },
            )

            is Screen.VersionView -> VersionViewRoute(
                relativePath = screen.path,
                hash = screen.hash,
                history = container.versionHistory,
                saveRepository = container.editorSaveRepository,
                onBack = pop,
                // S-058 FR-8 (T-310/T-316): буферные команды палитры просмотра
                // версии — поверхность клавиатурного слоя, не список версий.
                onSwitchToBuffer = { bufferSheetOpen = true },
                onKillBuffer = { onBufferKill(screen.path) },
                onOpenBuffers = drawerOnOpen,
                // S-058 FR-5 (T-312): мини-панель поиска по снимку.
                findPanelOpen = findPanelOpen,
                onOpenFindPanel = openFindPanel,
                onCloseFindPanel = closeFindPanel,
                // T-322 (OQ-053): общий kill-ring приложения — M-w снимка
                // кладёт копию, редактор вставляет C-y.
                killRing = container.killRing,
                onRestored = {
                    // Both the version view and the list are closed: the outline
                    // re-reads the file through the existing refresh mechanism
                    // (T-129, same as after the editor/properties/refile).
                    navState = navState.pop().pop()
                    outlineRefresh += 1
                },
            )

            is Screen.Outline -> OutlineRoute(
                relativePath = screen.path,
                repository = container.outlineRepository,
                narrowingSession = container.narrowingSession,
                clockRepository = container.clockRepository,
                todoCycleRepository = container.todoCycleRepository,
                planningRepository = container.planningRepository,
                // T-234 (S-009 §18): id-ссылки резолвятся через индекс Room;
                // переход — существующий onOpenFileLink ниже (навигация не меняется).
                idLinkRepository = container.idLinkRepository,
                // T-236 (S-009 §18 FR-ID7): org-id-get-create пишет :ID: через
                // существующий PropertiesRepository (save-pipeline, T-051).
                propertiesRepository = container.propertiesRepository,
                engine = { container.emacsEngine },
                foldingStore = container.foldingStore,
                backGuard = outlineGuard,
                bufferRegistry = bufferRegistry,
                onBack = pop,
                onEdit = { push(Screen.Editor(screen.path)) },
                onOpenDrawer = drawerOnOpen,
                // Быстрая панель-меню левого свайпа (S-038 FR-G3 ред. T-228):
                // состояние hoisted в AppRoot, как filterPanelOpen повестки.
                quickPanelOpen = quickPanelOpen,
                onOpenQuickPanel = openQuickPanel,
                onCloseQuickPanel = closeQuickPanel,
                findPanelOpen = findPanelOpen,
                onOpenFindPanel = openFindPanel,
                onCloseFindPanel = closeFindPanel,
                onSearch = {
                    captureResult = 0
                    push(Screen.Search(SearchOrigin.FILE, screen.path))
                },
                initialStartLine = screen.initialStartLine,
                initialFocus = screen.initialFocus,
                onRefile = { headline ->
                    refileSession += 1
                    push(Screen.Refile(screen.path, headline.startLine, refileSession))
                },
                onProperties = { headline ->
                    propertiesSession += 1
                    push(Screen.Properties(screen.path, headline.startLine, propertiesSession))
                },
                onOpenFileLink = { filePath, startLine ->
                    navState = navState.replace(Screen.Outline(filePath, startLine))
                },
                onOpenVersions = if (versionsAvailable) {
                    { push(Screen.FileVersions(screen.path)) }
                } else {
                    null
                },
                // S-038 FR-T5 (T-209): the M-x palette reaches the agenda and
                // the quick note through the same typed navigation as the
                // drawer/файлы screens (S-026).
                onOpenAgenda = {
                    captureResult = 0
                    navState = navState.openAgenda()
                },
                onOpenCapture = {
                    captureResult = 0
                    captureSession += 1
                    push(Screen.Capture(captureSession))
                },
                // Emacs-export (T-096, S-016 US-23): M-x org-export.
                exportRepository = container.emacsExportRepository,
                refreshKey = outlineRefresh,
                todoKeywords = todoKeywords,
                // S-061 (T-352): M-w outline кладёт регион в общий kill-ring.
                killRing = container.killRing,
                occurController = outlineOccurController,
                onOpenOccur = { push(Screen.Occur) },
                // S-041 FR-M2 (T-240): sheet буферов и kill текущего буфера
                // (диалог T-238, если dirty) — те же колбэки, что у панели.
                onSwitchToBuffer = { bufferSheetOpen = true },
                onKillBuffer = { onBufferKill(screen.path) },
                // S-044 FR-R2/FR-R3 (T-257): проект-замена из outline — тот же
                // общий диспетчер, что у повестки/редактора.
                onProjectReplace = { regex -> projectReplace.openInput(regex) },
                // S-044 FR-R4 (T-265): буферная пара из outline открывает
                // редактор того же файла на строке просмотра + автодиалог;
                // «Назад» возвращает в outline (push, стек растёт на один).
                onReplaceFromOutline = { startLine, regex ->
                    push(
                        Screen.Editor(
                            path = screen.path,
                            initialStartLine = startLine,
                            initialReplaceRegex = regex,
                        ),
                    )
                },
                // S-045 FR-C2.1 (T-258): org-clocktable из outline.
                onClocktable = { clocktable.openInput(screen.path) },
                // S-048 FR-8 (T-281): truncate-lines в outline — та же
                // настройка/запись, что у редактора (общий DataStore-поток).
                truncateLinesEnabled = truncateLinesEnabled,
                onToggleTruncateLines = {
                    settingsScope.launch {
                        container.folderSettingsRepository.writeTruncateLines(
                            !truncateLinesEnabled,
                        )
                    }
                },
            )
        }
    }

    if (showDrawer) {
        DrawerHost(
            drawerState = drawerState,
            drawerContent = drawerContent,
            content = screenContent,
            expanded = expandedDrawer,
        )
    } else {
        screenContent()
    }

    // Sheet switch-to-buffer (S-041 FR-M2/§7, T-240): отдельный composable в
    // стиле MxPaletteSheet (общий sheet не меняется). Список/маркеры — из
    // реестра; тап переключает буфер по правилу FR-B3 и закрывает sheet.
    // Системная «Назад» закрывает сам ModalBottomSheet (стандартное поведение,
    // BackRouting не меняется — FR-N2).
    if (bufferSheetOpen) {
        MxBufferSheet(
            buffers = bufferState.entries,
            dirtyPaths = bufferState.dirtyPaths,
            currentPath = currentBufferPath,
            onDismiss = { bufferSheetOpen = false },
            onBufferClick = onSheetBufferClick,
        )
    }

    // S-044 FR-R2 (T-257): диалоги проект-замены — ввод «что/чем», dry-run
    // превью (файл/строка/контекст + честный truncated) и итог обхода.
    // Отдельные окна (стандартные AlertDialog): системная «Назад» закрывает
    // сам диалог, BackRouting не меняется (паттерн kill-диалога T-238).
    when (projectReplaceState.phase) {
        ProjectReplacePhase.INPUT, ProjectReplacePhase.SCANNING -> ProjectReplaceInputDialog(
            regexMode = projectReplaceState.regexMode,
            pattern = projectReplacePattern,
            replacement = projectReplaceWith,
            error = projectReplaceState.inputError,
            noMatches = projectReplaceState.noMatches,
            scanError = projectReplaceState.scanError,
            scanning = projectReplaceState.phase == ProjectReplacePhase.SCANNING,
            onPatternChange = { projectReplacePattern = it },
            onReplacementChange = { projectReplaceWith = it },
            onRun = { projectReplace.run(projectReplacePattern, projectReplaceWith) },
            onDismiss = { projectReplace.dismissInput() },
        )
        ProjectReplacePhase.PREVIEW -> projectReplaceState.plan?.let { plan ->
            ProjectReplacePreviewDialog(
                plan = plan,
                onStart = {
                    // Гейт M81 (флоу 104, урок T-329): обход пушит редактор —
                    // уходящий host-экран должен погасить фокус ДО смерти:
                    // иначе initial-focus grant получает поле редактора
                    // (первый фокусируемый узел) и IME всплывает поверх
                    // walk-бара («Стоп (q)» под клавиатурой).
                    KeyHostRegistry.current()?.releaseFocusForNavigation()
                    projectReplace.startTraversal()
                },
                onDismiss = { projectReplace.cancelPreview() },
            )
        }
        ProjectReplacePhase.DONE -> ProjectReplaceDoneDialog(
            state = projectReplaceState,
            onDismiss = { projectReplace.dismissDone() },
        )
        else -> Unit
    }

    // S-045 FR-C2.1 (T-258): диалог scope/block org-clocktable — общий для
    // agenda/outline/editor (сессия activity-scoped). Отдельное окно
    // (стандартный AlertDialog): системная «Назад» закрывает сам диалог,
    // BackRouting не меняется (паттерн project-replace/kill-диалога).
    if (clocktableState.phase == ClocktablePhase.INPUT ||
        clocktableState.phase == ClocktablePhase.RUNNING
    ) {
        ClocktableDialog(
            state = clocktableState,
            onScopeChange = clocktable::selectScope,
            onBlockChange = clocktable::selectBlock,
            onRun = clocktable::run,
            onDismiss = clocktable::dismissInput,
        )
    }

    // Диалог kill dirty-буфера (S-041 FR-B4, T-238): системная «Назад» =
    // отмена (стандартный dialog, FR-N2). Ошибка сохранения оставляет буфер
    // открытым и показывает сообщение; кнопки блокируются на время записи.
    val killPath = killDialogPath
    if (killPath != null) {
        AlertDialog(
            onDismissRequest = { if (!killSaving) killDialogPath = null },
            title = { Text(stringResource(R.string.kill_dirty_title)) },
            text = {
                Column {
                    Text(
                        stringResource(
                            R.string.kill_dirty_message,
                            killPath.substringAfterLast('/'),
                        ),
                    )
                    if (killSaveFailed) {
                        Text(
                            text = stringResource(R.string.kill_save_failed),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { saveAndKill(killPath) },
                    enabled = !killSaving,
                ) {
                    Text(stringResource(R.string.kill_save))
                }
            },
            dismissButton = {
                Column {
                    TextButton(
                        onClick = {
                            killDialogPath = null
                            killBuffer(killPath)
                        },
                        enabled = !killSaving,
                    ) {
                        Text(stringResource(R.string.kill_discard))
                    }
                    TextButton(
                        onClick = { killDialogPath = null },
                        enabled = !killSaving,
                    ) {
                        Text(stringResource(R.string.kill_cancel))
                    }
                }
            },
        )
    }
}

/** Имя экрана для журнала `nav.*` (T-074): одна запись на смену экрана. */
private fun Screen.logName(): String = when (this) {
    Screen.Agenda -> "agenda"
    Screen.Files -> "files"
    is Screen.Outline -> "outline"
    is Screen.Editor -> "editor"
    is Screen.Search -> "search"
    Screen.Settings -> "settings"
    Screen.Diagnostics -> "diagnostics"
    Screen.CaptureTemplates -> "capture_templates"
    is Screen.Capture -> "capture"
    is Screen.Properties -> "properties"
    is Screen.Refile -> "refile"
    Screen.AgendaHelp -> "agenda_help"
    is Screen.FileVersions -> "file_versions"
    is Screen.VersionView -> "version_view"
    Screen.Occur -> "occur"
    Screen.Clocktable -> "clocktable"
}

/** S-051 §6: one failure record per failed agenda edit (no path/date/UUID). */
private fun logAgendaEditFailure(id: String) {
    AppLog.event(
        "ui.agenda.edit",
        attributes = mapOf("id" to id, "outcome" to "failed"),
    )
}

/** S-051 FR-3: recursive headline lookup by its document line. */
private fun findHeadlineAt(roots: List<Headline>, startLine: Int): Headline? {
    for (headline in roots) {
        if (headline.startLine == startLine) return headline
        findHeadlineAt(headline.children, startLine)?.let { return it }
    }
    return null
}

/** Верхний открытый файл стека (для подсветки панели и поиска). */
private fun NavState.currentFilePath(): String? =
    stack.asReversed().firstNotNullOfOrNull { screen ->
        when (screen) {
            is Screen.Outline -> screen.path
            is Screen.Editor -> screen.path
            else -> null
        }
    }
