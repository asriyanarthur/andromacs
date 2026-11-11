package com.example.andromacs

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModelProvider
import com.example.andromacs.app.AppContainer
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.logging.EventKind
import com.example.andromacs.feature.agenda.AgendaRoute
import com.example.andromacs.feature.capture.CaptureCompletion
import com.example.andromacs.feature.capture.CaptureRoute
import com.example.andromacs.feature.capture.CaptureTemplatesRoute
import com.example.andromacs.feature.diagnostics.DiagnosticsRoute
import com.example.andromacs.feature.editor.EditorRoute
import com.example.andromacs.feature.files.FolderSetupRoute
import com.example.andromacs.feature.files.FolderSetupViewModel
import com.example.andromacs.feature.outline.OutlineRoute
import com.example.andromacs.feature.properties.PropertiesRoute
import com.example.andromacs.feature.refile.RefileRoute
import com.example.andromacs.feature.search.SearchRoute
import com.example.andromacs.feature.settings.SettingsRoute
import com.example.andromacs.ui.theme.AndromacsTheme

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
                val path = openedFilePath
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
                        indexStatusStore = container.indexStatusStore,
                        onReindex = { container.indexScheduling.enqueue() },
                        onBack = { searching = false },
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
                            openedFilePath = null
                            openAtLine = null
                            if (openedFromAgenda) {
                                openedFromAgenda = false
                                agenda = true
                            } else if (openedFromSearch) {
                                openedFromSearch = false
                                searching = true
                            }
                        },
                        onEdit = { editing = true },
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
                    )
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
