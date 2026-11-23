package com.example.andromacs.ui

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.example.andromacs.app.AppContainer
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.logging.EventKind
import com.example.andromacs.core.parser.TodoKeywordSet
import com.example.andromacs.core.git.HistoryStatus
import com.example.andromacs.feature.agenda.AgendaHelpScreen
import com.example.andromacs.feature.agenda.AgendaRoute
import com.example.andromacs.feature.capture.CaptureCompletion
import com.example.andromacs.feature.capture.CaptureRoute
import com.example.andromacs.feature.capture.CaptureTemplatesRoute
import com.example.andromacs.feature.diagnostics.DiagnosticsRoute
import com.example.andromacs.feature.editor.EditorRoute
import com.example.andromacs.feature.files.FileDrawerContent
import com.example.andromacs.feature.files.FolderSetupRoute
import com.example.andromacs.feature.files.FolderSetupViewModel
import com.example.andromacs.feature.outline.OutlineRoute
import com.example.andromacs.feature.properties.PropertiesRoute
import com.example.andromacs.feature.refile.RefileRoute
import com.example.andromacs.feature.search.SearchRoute
import com.example.andromacs.feature.settings.SettingsRoute
import com.example.andromacs.feature.versions.FileVersionsRoute
import com.example.andromacs.feature.versions.VersionViewRoute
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
import kotlinx.coroutines.launch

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
    val expandedDrawer = isExpandedDrawer()
    val drawerOpen = drawerState.targetValue == DrawerValue.Open
    // Правая панель фильтров повестки (S-039 FR-C5/FR-C6): открытость hoisted
    // здесь, переживает поворот, но не смерть процесса. Одновременно открыт
    // только один drawer: открытие левого закрывает правый и наоборот.
    var filterPanelOpen by rememberSaveable { mutableStateOf(false) }
    // Правая быстрая панель-меню outline (S-038 FR-G3 ред. T-228): открытость
    // hoisted здесь (паттерн filterPanelOpen), переживает поворот.
    var quickPanelOpen by rememberSaveable { mutableStateOf(false) }
    val emacsEngine by container.emacsEngines.collectAsState()
    val showDrawer = top is Screen.Outline ||
        top is Screen.Agenda ||
        top is Screen.Search
    val openDrawer: () -> Unit = {
        AppLog.event("ui.drawer.open")
        filterPanelOpen = false
        quickPanelOpen = false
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
        AppLog.event("ui.outline.quick_panel.close")
        quickPanelOpen = false
    }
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
    val drawerContent: @Composable ColumnScope.() -> Unit = {
        FileDrawerContent(
            state = folderState,
            currentPath = currentFilePath,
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
            // Сигнал скоуплен верхним outline: hoisted-флаг переживает
            // навигацию, чужие экраны «Назад» не перехватываются (T-228).
            outlineQuickPanelOpen = quickPanelOpen && top is Screen.Outline,
            drawerOpen = drawerOpen,
            editorDirty = editorGuard.active,
            outlineNarrowingActive = outlineGuard.active,
            agendaFilterUndoActive = agendaGuard.active,
        ),
        onCloseFilterPanel = closeFilterPanel,
        onCloseQuickPanel = closeQuickPanel,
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

            Screen.CaptureTemplates -> CaptureTemplatesRoute(
                repository = container.captureTemplateRepository,
                onBack = pop,
            )

            Screen.Diagnostics -> DiagnosticsRoute(
                eventLog = container.eventLog,
                logPath = diagnosticsLogPath,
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
                bundledStatus = { container.bundledEmacsInstaller.status() },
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
                onOpen = { filePath, startLine ->
                    push(Screen.Outline(filePath, startLine))
                },
            )

            is Screen.Editor -> EditorRoute(
                relativePath = screen.path,
                repository = container.editorRepository,
                saveRepository = container.editorSaveRepository,
                narrowingSession = container.narrowingSession,
                initialStartLine = screen.initialStartLine,
                backGuard = editorGuard,
                onBack = pop,
                todoKeywords = todoKeywords,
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
                backGuard = outlineGuard,
                onBack = pop,
                onEdit = { push(Screen.Editor(screen.path)) },
                onOpenDrawer = drawerOnOpen,
                // Быстрая панель-меню левого свайпа (S-038 FR-G3 ред. T-228):
                // состояние hoisted в AppRoot, как filterPanelOpen повестки.
                quickPanelOpen = quickPanelOpen,
                onOpenQuickPanel = openQuickPanel,
                onCloseQuickPanel = closeQuickPanel,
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
