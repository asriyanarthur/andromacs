package com.example.andromacs

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModelProvider
import com.example.andromacs.app.AppContainer
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.logging.EventKind
import com.example.andromacs.core.parser.TodoKeywordSet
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
import com.example.andromacs.ui.navigation.AgendaBack
import com.example.andromacs.ui.navigation.DrawerHost
import com.example.andromacs.ui.navigation.HomeScreen
import com.example.andromacs.ui.navigation.StartDestination
import com.example.andromacs.ui.navigation.isExpandedDrawer
import com.example.andromacs.ui.theme.AndromacsTheme
import kotlinx.coroutines.launch

/**
 * Single activity (docs/10-ui-flows.md).
 *
 * **Домашний экран — повестка** (S-022): приложение открывается на списке
 * дел («Сегодня»/«Неделя»), а выбор конкретного `.org`-файла делается из
 * панели слева (свайп с левого края или «☰»). Экран «Файлы .org» (папка,
 * синхронизация, быстрая заметка) остаётся доступен из той же панели и
 * показывается сам, когда папка ещё не выбрана или недоступна.
 *
 * Навигация — минимальный in-memory back stack: открытый файл, флаг
 * редактора и флаги экранов (`rememberSaveable` держит их при повороте
 * экрана и при пересоздании процесса). Это позволяет не заводить Compose
 * Navigation (и ADR) ради набора экранов; когда понадобится глубокая
 * история — вернуться к вопросу.
 *
 * ViewModel — activity-scoped, чтобы `onResume` мог перепроверить доступ к
 * папке (T-015). Файлы и настройки при отзыве разрешения не удаляются: UI
 * показывает «Папка недоступна».
 */
class MainActivity : ComponentActivity() {

    private val container: AppContainer get() = (application as AndromacsApplication).container

    private val filesViewModel: FolderSetupViewModel by lazy {
        ViewModelProvider(
            this,
            FolderSetupViewModel.factory(
                settingsRepository = container.folderSettingsRepository,
                folderAccess = container.folderAccess,
                folderScanner = container.folderScanner,
                folderSync = container.mirrorSyncEngine,
                mirrorStatusStore = container.mirrorStatusStore,
                mirrorScheduling = container.mirrorScheduling,
                indexScheduling = container.indexScheduling,
            ),
        )[FolderSetupViewModel::class.java]
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AndromacsTheme {
                var openedFilePath by rememberSaveable { mutableStateOf<String?>(null) }
                var openAtLine by rememberSaveable { mutableStateOf<Int?>(null) }
                var editing by rememberSaveable { mutableStateOf(false) }
                var searching by rememberSaveable { mutableStateOf(false) }
                var openedFromSearch by rememberSaveable { mutableStateOf(false) }
                var searchReturnAgenda by rememberSaveable { mutableStateOf(false) }
                var searchReturnPath by rememberSaveable { mutableStateOf<String?>(null) }
                // Поиск открыт с экрана «Файлы .org» — «Назад» возвращает туда.
                var searchReturnFiles by rememberSaveable { mutableStateOf(false) }
                // Повестка открыта явно (не как домашний экран) — например, из
                // панели при открытом файле.
                var agenda by rememberSaveable { mutableStateOf(false) }
                // Откуда повестка попала в текущий экран: определяет «Назад».
                var agendaBack by rememberSaveable { mutableStateOf(AgendaBack.HOME) }
                var openedFromAgenda by rememberSaveable { mutableStateOf(false) }
                // Экран «Файлы .org» открыт явно (из панели или с повестки).
                var filesScreen by rememberSaveable { mutableStateOf(false) }
                var capturing by rememberSaveable { mutableStateOf(false) }
                var captureSession by rememberSaveable { mutableStateOf(0) }
                var captureResult by rememberSaveable { mutableStateOf(0) }
                var settings by rememberSaveable { mutableStateOf(false) }
                var refilePath by rememberSaveable { mutableStateOf<String?>(null) }
                var refileStartLine by rememberSaveable { mutableStateOf(0) }
                var refileSession by rememberSaveable { mutableStateOf(0) }
                var propertiesPath by rememberSaveable { mutableStateOf<String?>(null) }
                var propertiesStartLine by rememberSaveable { mutableStateOf(0) }
                var propertiesSession by rememberSaveable { mutableStateOf(0) }
                var outlineRefresh by rememberSaveable { mutableStateOf(0) }
                var captureTemplates by rememberSaveable { mutableStateOf(false) }
                var diagnostics by rememberSaveable { mutableStateOf(false) }
                var agendaHelp by rememberSaveable { mutableStateOf(false) }
                // The TODO keyword set of the app (S-021 FR-7): the badges in
                // the outline. Re-read when a file is opened and when the
                // settings screen is closed.
                var todoKeywords by remember { mutableStateOf(TodoKeywordSet.DEFAULT) }
                val path = openedFilePath
                LaunchedEffect(path, outlineRefresh, settings) {
                    todoKeywords = container.todoKeywords()
                }
                // Домашний экран (S-022): повестка, если с папкой всё в порядке;
                // экран «Файлы .org» — если папку ещё не выбрали или она
                // недоступна (там объяснение и действия).
                val folderState by filesViewModel.state.collectAsState()
                // Проблема с папкой помнит, что экран файлов уже показывался:
                // пересканирование после «Повторить» (и первый скан после
                // выбора папки) не должно переключать экран на пустую
                // повестку.
                var folderProblem by remember { mutableStateOf(false) }
                val homeScreen = StartDestination.home(folderState, folderProblem)
                LaunchedEffect(homeScreen) {
                    folderProblem = homeScreen == HomeScreen.FILES
                }
                val showFiles = filesScreen ||
                    (homeScreen == HomeScreen.FILES && openedFilePath == null)
                val showAgenda = !showFiles && (agenda || openedFilePath == null)
                // Derived from the exact same flags that pick the branch below,
                // so the logged screen always matches what is on screen.
                val screenName = when {
                    agendaHelp -> "agenda_help"
                    captureTemplates -> "capture_templates"
                    diagnostics -> "diagnostics"
                    propertiesPath != null -> "properties"
                    refilePath != null -> "refile"
                    settings -> "settings"
                    capturing -> "capture"
                    searching -> "search"
                    showFiles -> "files"
                    showAgenda -> "agenda"
                    editing -> "editor"
                    else -> "outline"
                }
                // Keyed by name: one navigation record per screen change, not
                // per recomposition (S-013 edge cases).
                LaunchedEffect(screenName) {
                    AppLog.event("nav.$screenName", EventKind.NAVIGATION)
                }

                // File drawer (S-020, T-114): state is shared by the screens
                // that expose it; the files screen and the editor never show it.
                val drawerState = rememberDrawerState(DrawerValue.Closed)
                val drawerScope = rememberCoroutineScope()
                val expandedDrawer = isExpandedDrawer()
                val emacsEngine by container.emacsEngines.collectAsState()
                val showDrawer = screenName == "outline" ||
                    screenName == "agenda" ||
                    screenName == "search"
                val openDrawer: () -> Unit = {
                    AppLog.event("ui.drawer.open")
                    drawerScope.launch { drawerState.open() }
                    Unit
                }
                val closeDrawer: () -> Unit = {
                    AppLog.event("ui.drawer.close")
                    drawerScope.launch { drawerState.close() }
                    Unit
                }
                // On wide screens the drawer is permanent and has no hamburger.
                val drawerOnOpen: (() -> Unit)? = if (expandedDrawer) null else openDrawer
                val openFileFromDrawer: (String) -> Unit = { filePath ->
                    if (screenName != "outline" || filePath != openedFilePath) {
                        AppLog.event(
                            "ui.drawer.file_open",
                            attributes = mapOf("file" to filePath),
                        )
                        captureResult = 0
                        openedFromSearch = false
                        openedFromAgenda = false
                        searchReturnAgenda = false
                        searchReturnFiles = false
                        openedFilePath = filePath
                        openAtLine = null
                        editing = false
                        searching = false
                        agenda = false
                        filesScreen = false
                    }
                    closeDrawer()
                }
                val drawerContent: @Composable ColumnScope.() -> Unit = {
                    FileDrawerContent(
                        state = folderState,
                        currentPath = openedFilePath,
                        onFileClick = openFileFromDrawer,
                        onRefresh = {
                            AppLog.event("ui.drawer.refresh")
                            filesViewModel.refresh()
                        },
                        onChooseFolder = {
                            closeDrawer()
                            openedFilePath = null
                            openAtLine = null
                            editing = false
                            openedFromSearch = false
                            openedFromAgenda = false
                            searching = false
                            agenda = false
                            filesScreen = false
                        },
                        onFolderScreen = {
                            AppLog.event("ui.drawer.folder")
                            closeDrawer()
                            filesScreen = true
                        },
                        onSearch = {
                            closeDrawer()
                            captureResult = 0
                            AppLog.event("ui.drawer.search")
                            // AC-2: «Назад» из поиска возвращает на экран, откуда
                            // пришли, а не на список файлов. Outline/файлы
                            // восстанавливаются сами (открытый файл или его
                            // отсутствие), agenda требует явного флага.
                            searchReturnAgenda = screenName == "agenda"
                            searchReturnFiles = false
                            searchReturnPath = openedFilePath
                            openedFromAgenda = false
                            agenda = false
                            searching = true
                        },
                        onAgenda = {
                            closeDrawer()
                            captureResult = 0
                            AppLog.event("ui.drawer.agenda")
                            openedFromSearch = false
                            searching = false
                            agenda = true
                            agendaBack = StartDestination.agendaBack(
                                fileOpen = openedFilePath != null,
                            )
                        },
                        onSettings = {
                            closeDrawer()
                            AppLog.event("ui.drawer.settings")
                            settings = true
                        },
                    )
                }
                // «Назад» из повестки: домашняя повестка — выход из приложения;
                // повестка с экрана файлов — назад на него; повестка при
                // открытом файле — назад в outline.
                val agendaBackAction: (() -> Unit)? = when (agendaBack) {
                    AgendaBack.HOME -> null
                    AgendaBack.FILES -> {
                        {
                            agenda = false
                            filesScreen = true
                        }
                    }

                    AgendaBack.FILE -> {
                        {
                            agenda = false
                        }
                    }
                }
                val agendaContent: @Composable () -> Unit = {
                    AgendaRoute(
                        repository = container.agendaRepository,
                        indexStatusStore = container.indexStatusStore,
                        mirrorStatusStore = container.mirrorStatusStore,
                        emacsAgendaSource = container.emacsAgendaSource,
                        // null → домашний экран: «Назад» выходит из приложения.
                        onBack = agendaBackAction,
                        onOpenDrawer = drawerOnOpen,
                        onOpenHelp = { agendaHelp = true },
                        onOpen = { filePath, startLine ->
                            agenda = false
                            openedFromAgenda = true
                            openedFromSearch = false
                            openedFilePath = filePath
                            openAtLine = startLine
                            editing = false
                        },
                        onRefile = { path, line ->
                            refileSession += 1
                            refilePath = path
                            refileStartLine = line
                        },
                        onProperties = { path, line ->
                            propertiesSession += 1
                            propertiesPath = path
                            propertiesStartLine = line
                        },
                    )
                }
                val screenContent: @Composable () -> Unit = {
                if (agendaHelp) {
                    AgendaHelpScreen(onBack = { agendaHelp = false })
                } else if (captureTemplates) {
                    CaptureTemplatesRoute(
                        repository = container.captureTemplateRepository,
                        onBack = { captureTemplates = false },
                    )
                } else if (diagnostics) {
                    DiagnosticsRoute(
                        eventLog = container.eventLog,
                        logPath = (application as AndromacsApplication).diagnosticsLogPath,
                        onBack = { diagnostics = false },
                    )
                } else if (propertiesPath != null) {
                    PropertiesRoute(
                        repository = container.propertiesRepository,
                        relativePath = propertiesPath.orEmpty(),
                        startLine = propertiesStartLine,
                        viewModelKey = "properties:$propertiesSession",
                        onBack = { propertiesPath = null },
                        onSaved = {
                            propertiesPath = null
                            outlineRefresh += 1
                        },
                    )
                } else if (refilePath != null) {
                    RefileRoute(
                        repository = container.refileRepository,
                        sourcePath = refilePath.orEmpty(),
                        sourceStartLine = refileStartLine,
                        viewModelKey = "refile:$refileSession",
                        onCancel = { refilePath = null },
                        onMoved = {
                            refilePath = null
                            outlineRefresh += 1
                        },
                    )
                } else if (settings) {
                    SettingsRoute(
                        settingsRepository = container.folderSettingsRepository,
                        engines = container.emacsEngines,
                        refreshEngine = { container.refreshEmacsEngine() },
                        restartEngine = { container.restartEmacsEngine() },
                        // A changed keyword set invalidates the cached index
                        // (S-021 FR-10).
                        applyTodoKeywords = { container.applyTodoKeywords(it) },
                        bundledStatus = { container.bundledEmacsInstaller.status() },
                        onOpenCaptureTemplates = { captureTemplates = true },
                        onOpenDiagnostics = { diagnostics = true },
                        onBack = { settings = false },
                    )
                } else if (capturing) {
                    CaptureRoute(
                        repository = container.captureRepository,
                        templateRepository = container.captureTemplateRepository,
                        templateWriter = container.captureTemplateWriter,
                        viewModelKey = "capture:$captureSession",
                        onBack = { capturing = false },
                        onSaved = { completion ->
                            captureResult = if (completion.created) 1 else 2
                            capturing = false
                            filesViewModel.refresh()
                        },
                    )
                } else if (searching) {
                    SearchRoute(
                        repository = container.searchRepository,
                        contentRepository = container.contentSearchRepository,
                        indexStatusStore = container.indexStatusStore,
                        onReindex = { container.indexScheduling.enqueue() },
                        onBack = {
                            searching = false
                            // AC-2: return to the screen the search was opened from.
                            when {
                                searchReturnAgenda -> {
                                    searchReturnAgenda = false
                                    agenda = true
                                }

                                searchReturnFiles -> {
                                    searchReturnFiles = false
                                    filesScreen = true
                                }

                                else -> {
                                    // null → search was opened from the files screen;
                                    // a result opened meanwhile must not keep the
                                    // file open behind the search.
                                    openedFilePath = searchReturnPath
                                    openAtLine = null
                                }
                            }
                            searchReturnPath = null
                        },
                        onOpenDrawer = drawerOnOpen,
                        currentFilePath = path,
                        onOpen = { filePath, startLine ->
                            searching = false
                            openedFromSearch = true
                            openedFilePath = filePath
                            openAtLine = startLine
                            editing = false
                        },
                    )
                } else if (showFiles) {
                    // Экран «Файлы .org»: точка входа при первом запуске и
                    // доступ из панели слева. «Назад» возвращает на домашний
                    // экран (повестку); при первом запуске «Назад» закрывает
                    // приложение — возвращаться некуда.
                    BackHandler(enabled = filesScreen) {
                        filesScreen = false
                    }
                    FolderSetupRoute(
                        viewModel = filesViewModel,
                        onFileClick = { file ->
                            captureResult = 0
                            openedFromSearch = false
                            openedFromAgenda = false
                            openedFilePath = file.relativePath
                            openAtLine = null
                            editing = false
                            agenda = false
                            filesScreen = false
                        },
                        emacsEngine = emacsEngine,
                        onSearch = {
                            captureResult = 0
                            searchReturnAgenda = false
                            searchReturnFiles = true
                            searchReturnPath = null
                            openedFromAgenda = false
                            agenda = false
                            searching = true
                        },
                        onAgenda = {
                            captureResult = 0
                            openedFromSearch = false
                            agenda = true
                            agendaBack = AgendaBack.FILES
                            filesScreen = false
                        },
                        onSettings = { settings = true },
                        onCapture = {
                            captureResult = 0
                            captureSession += 1
                            capturing = true
                        },
                        captureCompletion = when (captureResult) {
                            1 -> CaptureCompletion(created = true)
                            2 -> CaptureCompletion(created = false)
                            else -> null
                        },
                    )
                } else if (showAgenda) {
                    agendaContent()
                } else if (editing && path != null) {
                    EditorRoute(
                        relativePath = path,
                        repository = container.editorRepository,
                        saveRepository = container.editorSaveRepository,
                        narrowingSession = container.narrowingSession,
                        onBack = { editing = false },
                    )
                } else if (path != null) {
                    OutlineRoute(
                        relativePath = path,
                        repository = container.outlineRepository,
                        narrowingSession = container.narrowingSession,
                        clockRepository = container.clockRepository,
                        engine = { container.emacsEngine },
                        onBack = {
                            openAtLine = null
                            if (openedFromAgenda) {
                                openedFromAgenda = false
                                openedFilePath = null
                                agenda = true
                            } else if (openedFromSearch) {
                                openedFromSearch = false
                                openedFilePath = null
                                searching = true
                            } else {
                                openedFilePath = null
                            }
                        },
                        onEdit = { editing = true },
                        onOpenDrawer = drawerOnOpen,
                        // FR-B1: «Поиск» из шапки outline. openedFromSearch is
                        // reset later by onOpen; «Назад» из поиска вернётся
                        // сюда же — файл остаётся открытым.
                        onSearch = {
                            searchReturnAgenda = false
                            searchReturnFiles = false
                            searchReturnPath = openedFilePath
                            captureResult = 0
                            openedFromAgenda = false
                            searching = true
                        },
                        initialStartLine = openAtLine,
                        onRefile = { headline ->
                            refileSession += 1
                            refilePath = path
                            refileStartLine = headline.startLine
                        },
                        onProperties = { headline ->
                            propertiesSession += 1
                            propertiesPath = path
                            propertiesStartLine = headline.startLine
                        },
                        onOpenFileLink = { filePath, startLine ->
                            openedFromSearch = false
                            openedFromAgenda = false
                            openedFilePath = filePath
                            openAtLine = startLine
                            editing = false
                        },
                        refreshKey = outlineRefresh,
                        todoKeywords = todoKeywords,
                    )
                } else {
                    // Файла нет — домашний экран (повестка, FR-A1).
                    agendaContent()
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
        }
    }

    override fun onStart() {
        super.onStart()
        AppLog.event("lifecycle.app.foreground", EventKind.LIFECYCLE)
        // T-128: правка .org-файла вне приложения видна повестке только после
        // sync — при выходе на передний план сверяем папку в фоне.
        filesViewModel.syncInBackground()
    }

    override fun onStop() {
        super.onStop()
        AppLog.event("lifecycle.app.background", EventKind.LIFECYCLE)
    }

    override fun onResume() {
        super.onResume()
        // Cheap access re-check on returning to the app (S-002 US-19).
        // While the first scan is running the ViewModel ignores this call.
        filesViewModel.recheckAccess()
    }
}
