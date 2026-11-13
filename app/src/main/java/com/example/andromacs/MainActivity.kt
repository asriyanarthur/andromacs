package com.example.andromacs

import android.os.Bundle
import androidx.activity.ComponentActivity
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
import com.example.andromacs.ui.navigation.DrawerHost
import com.example.andromacs.ui.navigation.isExpandedDrawer
import com.example.andromacs.ui.theme.AndromacsTheme
import kotlinx.coroutines.launch

/**
 * Single activity (docs/10-ui-flows.md). M1 shows the folder picker and the
 * `.org` file list; T-025 adds the file → outline transition; T-028 adds the
 * outline → editor screen.
 *
 * Navigation is a minimal in-memory back stack: optional opened file + an
 * `editing` flag on top of the file list. This avoids a new Compose Navigation
 * dependency (and an ADR) for a three-screen flow; M4+ can introduce a real
 * back stack when editor/search/agenda make it worthwhile. `rememberSaveable`
 * keeps the opened path and editor flag across configuration changes/process
 * recreation.
 *
 * The ViewModel is activity-scoped so [onResume] can re-check folder access
 * (T-015) without adding a Compose lifecycle dependency. Files and settings
 * are never deleted when the grant is revoked; the UI switches to
 * "folder unavailable".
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
                var agenda by rememberSaveable { mutableStateOf(false) }
                var openedFromAgenda by rememberSaveable { mutableStateOf(false) }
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
                // The TODO keyword set of the app (S-021 FR-7): the badges in
                // the outline. Re-read when a file is opened and when the
                // settings screen is closed.
                var todoKeywords by remember { mutableStateOf(TodoKeywordSet.DEFAULT) }
                val path = openedFilePath
                LaunchedEffect(path, outlineRefresh, settings) {
                    todoKeywords = container.todoKeywords()
                }
                // Derived from the exact same flags that pick the branch below,
                // so the logged screen always matches what is on screen.
                val screenName = when {
                    captureTemplates -> "capture_templates"
                    diagnostics -> "diagnostics"
                    propertiesPath != null -> "properties"
                    refilePath != null -> "refile"
                    settings -> "settings"
                    capturing -> "capture"
                    searching -> "search"
                    agenda -> "agenda"
                    path == null -> "files"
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
                val folderState by filesViewModel.state.collectAsState()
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
                        openedFilePath = filePath
                        openAtLine = null
                        editing = false
                        searching = false
                        agenda = false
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
                        },
                        onSearch = {
                            closeDrawer()
                            captureResult = 0
                            // AC-2: «Назад» из поиска возвращает на экран, откуда
                            // пришли, а не на список файлов. Outline/файлы
                            // восстанавливаются сами (открытый файл или его
                            // отсутствие), agenda требует явного флага.
                            searchReturnAgenda = screenName == "agenda"
                            searchReturnPath = openedFilePath
                            openedFromAgenda = false
                            agenda = false
                            searching = true
                        },
                        onAgenda = {
                            closeDrawer()
                            captureResult = 0
                            openedFromSearch = false
                            searching = false
                            agenda = true
                        },
                        onSettings = {
                            closeDrawer()
                            settings = true
                        },
                    )
                }
                val screenContent: @Composable () -> Unit = {
                if (captureTemplates) {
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
                            if (searchReturnAgenda) {
                                searchReturnAgenda = false
                                agenda = true
                            } else {
                                // null → search was opened from the files screen;
                                // a result opened meanwhile must not keep the
                                // file open behind the search.
                                openedFilePath = searchReturnPath
                                openAtLine = null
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
                } else if (agenda) {
                    AgendaRoute(
                        repository = container.agendaRepository,
                        indexStatusStore = container.indexStatusStore,
                        mirrorStatusStore = container.mirrorStatusStore,
                        emacsAgendaSource = container.emacsAgendaSource,
                        onBack = { agenda = false },
                        onOpenDrawer = drawerOnOpen,
                        onOpen = { filePath, startLine ->
                            agenda = false
                            openedFromAgenda = true
                            openedFromSearch = false
                            openedFilePath = filePath
                            openAtLine = startLine
                            editing = false
                        },
                    )
                } else if (path == null) {
                    val emacsEngine by container.emacsEngines.collectAsState()
                    FolderSetupRoute(
                        viewModel = filesViewModel,
                        onFileClick = { file ->
                            captureResult = 0
                            openedFromSearch = false
                            openedFromAgenda = false
                            openedFilePath = file.relativePath
                            openAtLine = null
                            editing = false
                        },
                        emacsEngine = emacsEngine,
                        onSearch = {
                            captureResult = 0
                            searchReturnAgenda = false
                            searchReturnPath = null
                            openedFromAgenda = false
                            searching = true
                        },
                        onAgenda = {
                            captureResult = 0
                            openedFromSearch = false
                            agenda = true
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
                } else if (editing) {
                    EditorRoute(
                        relativePath = path,
                        repository = container.editorRepository,
                        saveRepository = container.editorSaveRepository,
                        narrowingSession = container.narrowingSession,
                        onBack = { editing = false },
                    )
                } else {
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
    }

    override fun onStop() {
        AppLog.event("lifecycle.app.background", EventKind.LIFECYCLE)
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        // Cheap access re-check on returning to the app (S-002 US-19).
        // While the first scan is running the ViewModel ignores this call.
        filesViewModel.recheckAccess()
    }
}
