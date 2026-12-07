package com.example.andromacs.app

import android.content.Context
import android.util.Log
import com.example.andromacs.BuildConfig
import com.example.andromacs.core.database.AppDatabase
import com.example.andromacs.core.database.IndexDao
import com.example.andromacs.core.database.RoomAgendaRepository
import com.example.andromacs.core.database.RoomIdLinkRepository
import com.example.andromacs.core.database.RoomSearchRepository
import com.example.andromacs.core.emacs.BundledEmacsInstall
import com.example.andromacs.core.emacs.BundledEmacsInstaller
import com.example.andromacs.core.emacs.EmacsAgendaSource
import com.example.andromacs.core.emacs.EmacsClocktableSource
import com.example.andromacs.core.emacs.ConfigSetParams
import com.example.andromacs.core.emacs.EmacsEngine
import com.example.andromacs.core.emacs.EmacsEngineConfig
import com.example.andromacs.core.emacs.EmacsEngineFactory
import com.example.andromacs.core.emacs.EmacsEngineProvider
import com.example.andromacs.core.emacs.EmacsExportSource
import com.example.andromacs.core.emacs.EmacsMirrorIndexer
import com.example.andromacs.core.emacs.EngineResult
import com.example.andromacs.core.emacs.InstrumentedEmacsEngine
import com.example.andromacs.core.emacs.MirrorEngineSyncOutcome
import com.example.andromacs.core.emacs.JvmProcessLauncher
import com.example.andromacs.core.emacs.NoopEmacsEngine
import com.example.andromacs.core.parser.OrgTagsExclusion
import com.example.andromacs.core.parser.RustParseCache
import com.example.andromacs.core.parser.TodoKeywordSet
import com.example.andromacs.core.parser.TodoKeywordSpec
import com.example.andromacs.core.index.IndexCoordinator
import com.example.andromacs.core.index.IndexInvalidateReason
import com.example.andromacs.core.index.IndexScheduling
import com.example.andromacs.core.index.IndexScheduler
import com.example.andromacs.core.index.IndexStatusStore
import com.example.andromacs.core.index.SafOrgIndexer
import com.example.andromacs.core.io.FolderAccess
import com.example.andromacs.core.io.MirrorContentSearch
import com.example.andromacs.core.io.FolderScanner
import com.example.andromacs.core.io.SafFolderAccess
import com.example.andromacs.core.io.SafFolderScanner
import com.example.andromacs.core.io.mirror.EmacsExportTemps
import com.example.andromacs.core.io.mirror.MirrorStore
import com.example.andromacs.core.git.GitVersioning
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.logging.EventKind
import com.example.andromacs.core.logging.EventLog
import com.example.andromacs.core.mirror.AndroidMirrorStore
import com.example.andromacs.core.mirror.ContentResolverObserverRegistrar
import com.example.andromacs.core.mirror.FolderObserver
import com.example.andromacs.core.mirror.MirrorScheduling
import com.example.andromacs.core.mirror.MirrorStatusStore
import com.example.andromacs.core.mirror.MirrorSyncScheduler
import com.example.andromacs.core.mirror.SafMirrorSyncEngine
import com.example.andromacs.core.mirror.SafSavePipeline
import com.example.andromacs.core.settings.DataStoreFolderSettingsRepository
import com.example.andromacs.core.settings.FontSize
import com.example.andromacs.core.settings.FolderSettingsRepository
import com.example.andromacs.core.settings.folderSettingsDataStore
import com.example.andromacs.feature.buffer.BufferRegistry
import com.example.andromacs.feature.capture.CaptureRepository
import com.example.andromacs.feature.capture.CaptureTemplateRepository
import com.example.andromacs.feature.capture.CaptureTemplateWriter
import com.example.andromacs.feature.capture.DataStoreCaptureTemplateRepository
import com.example.andromacs.feature.capture.EmacsCaptureWriter
import com.example.andromacs.feature.clocktable.ClocktableSession
import com.example.andromacs.feature.export.EmacsExportRepository
import com.example.andromacs.feature.export.MirrorEmacsExportRepository
import com.example.andromacs.feature.clock.ClockRepository
import com.example.andromacs.feature.clock.MirrorClockRepository
import com.example.andromacs.feature.todo.MirrorTodoCycleRepository
import com.example.andromacs.feature.planning.MirrorPlanningRepository
import com.example.andromacs.feature.planning.PlanningRepository
import com.example.andromacs.feature.todo.TodoCycleRepository
import com.example.andromacs.feature.agenda.AgendaRepository
import com.example.andromacs.feature.editor.EditorDocumentRepository
import com.example.andromacs.feature.editor.EditorSaveRepository
import com.example.andromacs.feature.editor.MirrorEditorDocumentRepository
import com.example.andromacs.feature.links.IdLinkRepository
import com.example.andromacs.feature.outline.FoldingStateStore
import com.example.andromacs.feature.outline.MirrorOutlineDocumentRepository
import com.example.andromacs.feature.outline.NarrowingSession
import com.example.andromacs.feature.outline.OutlineDocumentRepository
import com.example.andromacs.feature.properties.MirrorPropertiesRepository
import com.example.andromacs.feature.properties.PropertiesRepository
import com.example.andromacs.feature.projectreplace.ProjectReplaceSession
import com.example.andromacs.feature.refile.MirrorRefileRepository
import com.example.andromacs.feature.refile.RefileRepository
import com.example.andromacs.feature.search.ContentSearchRepository
import com.example.andromacs.feature.search.MirrorContentSearchRepository
import com.example.andromacs.feature.search.SearchRepository
import com.example.andromacs.feature.versions.GitVersioningHistory
import com.example.andromacs.feature.versions.VersionHistory
import com.example.andromacs.ui.edit.KillRing
import java.io.File
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex

/**
 * Manual dependency container (OQ-009: no DI framework yet).
 *
 * Owned by [com.example.andromacs.AndromacsApplication], so the activity and
 * the WorkManager worker share the same engine, mutex and status flow (T-020).
 */
class AppContainer(context: Context) {

    private val appContext: Context = context.applicationContext

    /**
     * Application-lifetime scope for background wiring (T-046/T-049): the
     * optional engine and its mirror notifications must never outlive the app
     * process or block the caller.
     */
    val applicationScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /**
     * The journal installed by [com.example.andromacs.AndromacsApplication]
     * (T-073). Reading through [AppLog] keeps the Application the single owner;
     * the container only exposes it for explicit DI users.
     */
    val eventLog: EventLog get() = AppLog.log

    val folderSettingsRepository: FolderSettingsRepository =
        DataStoreFolderSettingsRepository(appContext.folderSettingsDataStore)

    /**
     * The persisted UI font size as a live flow (S-043 FR-1, T-251): the
     * activity collects it into [com.example.andromacs.ui.theme.AndromacsTheme],
     * so a settings change rescales every screen immediately and the value
     * survives process death (DataStore is the source).
     */
    val fontSizeChanges: Flow<FontSize> = appContext.folderSettingsDataStore.data
        .map { preferences ->
            FontSize.fromStorageName(preferences[DataStoreFolderSettingsRepository.Keys.FONT_SIZE])
        }
        .distinctUntilChanged()

    /**
     * The persisted editor block-cursor switch as a live flow (S-047 FR-5,
     * T-269): AppRoot collects it into the editor route, so a settings change
     * redraws the caret immediately and survives process death.
     */
    val blockCursorChanges: Flow<Boolean> = appContext.folderSettingsDataStore.data
        .map { preferences ->
            preferences[DataStoreFolderSettingsRepository.Keys.EMACS_BLOCK_CURSOR] ?: true
        }
        .distinctUntilChanged()

    /**
     * The persisted editor `truncate-lines` switch as a live flow (S-048 FR-3a,
     * T-279): AppRoot collects it into the editor route, so the M-x
     * `toggle-truncate-lines` command re-lays out long lines immediately and
     * the value survives process death (DataStore is the source).
     */
    val truncateLinesChanges: Flow<Boolean> = appContext.folderSettingsDataStore.data
        .map { preferences ->
            preferences[DataStoreFolderSettingsRepository.Keys.TRUNCATE_LINES] ?: false
        }
        .distinctUntilChanged()

    val folderAccess: FolderAccess = SafFolderAccess(appContext)

    val folderScanner: FolderScanner = SafFolderScanner(appContext)

    /** Private mirror under `filesDir/mirror` (S-003); created on first use from T-017. */
    val mirrorStore: MirrorStore by lazy { AndroidMirrorStore.create(appContext) }

    /** Cross-session folding snapshot store (S-046, T-264): the app-private
     * `filesDir/andromacs-folding.el` file, GC'ed against live mirror paths
     * (FR-6). One instance per container; per-path snapshots inside it. */
    val foldingStore: FoldingStateStore by lazy {
        FoldingStateStore(
            file = File(appContext.filesDir, FoldingStateStore.FILE_NAME),
            livePaths = { liveMirrorPaths() },
            scope = applicationScope,
        )
    }

    /** FR-6 GC source for [foldingStore]: every live mirror file key
     * (root-relative `<key>`, e.g. "notes.org"; S-003 layout is
     * `mirror/<rootIdDir>/<key>`, MirrorStore.kt:28) as the STORE KEY space.
     * [MirrorStore.listRelativeFiles] returns exactly these keys but per single
     * rootId, so the one-per-app store walks the mirror base and strips the
     * first path segment instead of guessing rootId hashes (works across all
     * roots and hashed dir names). Keys whose mirror file was deleted fall out
     * of the snapshot on the next write (entries are never resurrected). */
    private fun liveMirrorPaths(): Set<String> = mirrorLiveKeys(emacsWorkingDirectory)

    /** Shared foreground/background mirror sync status (T-020). */
    val mirrorStatusStore: MirrorStatusStore = MirrorStatusStore()
    /** Mirror base (`filesDir/mirror`); the engine's working directory (ADR-0006). */
    private val emacsWorkingDirectory: File =
        File(appContext.filesDir, AndroidMirrorStore.MIRROR_DIR_NAME)

    /**
     * Optional engine holder (T-046): starts as Noop and swaps to
     * `EmacsEngineClient` only when `emacs_engine_enabled` is on **and** a
     * command is configured. Base flows never depend on it (ADR-0005).
     *
     * Reads `System.getenv()` for the child process; `ProcessSpecBuilder` keeps
     * only `PATH/HOME/LANG/LC_ALL/TMPDIR` (T-045).
     *
     * Real engines are wrapped in [InstrumentedEmacsEngine] (T-091, FR-12), so
     * every consumer of [emacsEngine]/[emacsEngines] — agenda, outline, mirror
     * reconciliation, settings probes — gets journalled calls transparently.
     */
    val emacsEngineProvider: EmacsEngineProvider by lazy {
        EmacsEngineProvider(emacsEngineConfig(enabled = false, command = null)) { config ->
            val engine = EmacsEngineFactory.create(config, JvmProcessLauncher())
            // T-091 (S-016 FR-12): every real engine call is journalled by the
            // decorator. The Noop fallback stays bare: `activateEmacsEngine`
            // and SettingsViewModel guard on `is NoopEmacsEngine`, and no
            // consumer calls an UNAVAILABLE engine (availability is checked
            // first), so no engine call escapes the journal.
            if (engine is NoopEmacsEngine) engine else InstrumentedEmacsEngine(engine)
        }
    }

    private companion object {
        private const val TAG = "AndromacsEmacs"
    }

    /** Latest engine instance; prefer [emacsEngineProvider] for updates. */
    val emacsEngine: EmacsEngine get() = emacsEngineProvider.engine.value

    /**
     * Bundled Emacs distribution (ADR-0012): data tree in `filesDir/emacs`,
     * executable in `nativeLibraryDir` (`libemacs.so`).
     */
    val bundledEmacsInstaller: BundledEmacsInstaller by lazy { BundledEmacsInstaller(appContext) }

    /**
     * Mirror→engine revision reconciliation (T-049): only path/hash/revision
     * are sent, never file contents (ADR-0006).
     */
    val emacsMirrorIndexer: EmacsMirrorIndexer by lazy {
        EmacsMirrorIndexer(
            settingsRepository = folderSettingsRepository,
            mirrorStore = mirrorStore,
            engine = { emacsEngine },
        )
    }

    /**
     * Engine-first agenda with native fallback (T-048). The engine is resolved
     * per call, so a settings change/restart is picked up automatically. The
     * freshness check prevents stale agenda requests on an unsynchronized
     * mirror (T-049).
     */
    val emacsAgendaSource: EmacsAgendaSource by lazy {
        EmacsAgendaSource(
            engine = { emacsEngine },
            freshness = { emacsMirrorIndexer.isAgendaFresh() },
        )
    }

    /**
     * `export/run` source (T-096, S-016 US-23). The engine is resolved per
     * call, so a settings change/restart is picked up automatically.
     */
    val emacsExportSource: EmacsExportSource by lazy {
        EmacsExportSource(engine = { emacsEngine })
    }

    /**
     * `clock/table` source (T-258, S-045 FR-C1). The engine is resolved per
     * call, so a settings change/restart is picked up automatically.
     */
    val emacsClocktableSource: EmacsClocktableSource by lazy {
        EmacsClocktableSource(engine = { emacsEngine })
    }

    /**
     * Export temp-file lifecycle over the mirror (T-096, ADR-0023 §3): the
     * app generates the `.exports/` path, the engine writes only that new
     * file, and the app hands it to SAF and deletes it. No save pipeline is
     * involved — the source `.org` is never modified.
     */
    val emacsExportRepository: EmacsExportRepository by lazy {
        MirrorEmacsExportRepository(
            context = appContext,
            settingsRepository = folderSettingsRepository,
            mirrorStore = mirrorStore,
            source = emacsExportSource,
        )
    }

    /** Engine instances published through [refreshEmacsEngine]. */
    val emacsEngines: StateFlow<EmacsEngine> get() = emacsEngineProvider.engine

    /**
     * Re-reads `emacs_engine_enabled`/`emacs_engine_command` and swaps the engine.
     * Call it at app start and after the settings screen stores a change (T-047).
     *
     * An empty command means "use the bundled Emacs" (ADR-0012): the data tree
     * is unpacked lazily here (IO), so the first enable costs a one-off
     * extraction instead of blocking the UI. A configured command always wins.
     *
     * @return `true` when the engine instance changed
     */
    suspend fun refreshEmacsEngine(): Boolean {
        val settings = folderSettingsRepository.readFolderSettings()
        val bundled = if (settings.emacsEngineEnabled && settings.emacsEngineCommand.isNullOrBlank()) {
            val startedAt = System.currentTimeMillis()
            val install = bundledEmacsInstaller.ensureInstalled()
            Log.i(
                TAG,
                "bundled Emacs ${BuildConfig.EMACS_DIST_VERSION}: " +
                    (install?.let { "ready at ${it.dataDirectory} (${it.executable})" }
                        ?: "unavailable"),
            )
            if (install != null) {
                Log.i(TAG, "bundled data ready in ${System.currentTimeMillis() - startedAt} ms")
            }
            install
        } else {
            null
        }
        val changed = emacsEngineProvider.reconfigure(
            emacsEngineConfig(
                enabled = settings.emacsEngineEnabled,
                command = settings.emacsEngineCommand,
                bundled = bundled,
            ),
        )
        if (changed) activateEmacsEngine()
        return changed
    }

    /** Recreates the engine from the saved settings (T-047 retry after a crash). */
    suspend fun restartEmacsEngine(): Boolean {
        val restarted = emacsEngineProvider.restart()
        if (restarted) activateEmacsEngine()
        return restarted
    }

    /**
     * Handshake after a (re)start, then catch up the engine's known revisions.
     * The client only becomes AVAILABLE after its first successful call, and
     * the mirror reconciler only speaks to an AVAILABLE engine (T-049).
     */
    private suspend fun activateEmacsEngine() {
        val engine = emacsEngine
        if (engine is NoopEmacsEngine) return
        // A cold bundled Emacs loads its Lisp at startup (~1-3 s on a phone),
        // so the handshake gets the engine's default budget, not the 2 s probe.
        val hello = try {
            engine.hello(EmacsEngine.DEFAULT_TIMEOUT)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            null
        }
        when (hello) {
            is EngineResult.Success -> {
                Log.i(
                    TAG,
                    "emacs engine ready: ${hello.value.engineVersion} " +
                        "(protocol ${hello.value.protocolVersion})",
                )
                // S-054 FR-5 (T-300): the engine starts with its own defaults;
                // the app's non-inherited tag list is applied BEFORE the mirror
                // is reconciled, so every query of this session sees it. A
                // failure is only logged (the bridge keeps its current list).
                try {
                    applyTagsExcludeFromInheritance(
                        folderSettingsRepository.readFolderSettings()
                            .tagsExcludeFromInheritance,
                    )
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (error: Exception) {
                    Log.w(TAG, "cannot apply tagsExcludeFromInheritance: ${error.message}")
                }
                try {
                    when (val outcome = emacsMirrorIndexer.reconcileCurrent()) {
                        is MirrorEngineSyncOutcome.Synced -> Log.i(
                            TAG,
                            "mirror reconciled: file/index=${outcome.indexed} " +
                                "file/changed=${outcome.changed}",
                        )

                        MirrorEngineSyncOutcome.EngineUnavailable ->
                            Log.w(TAG, "mirror not reconciled: engine unavailable")

                        is MirrorEngineSyncOutcome.Failed ->
                            Log.w(TAG, "mirror reconciliation failed: ${outcome.reason}")

                        null -> Unit
                    }
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Exception) {
                    // Best-effort; the agenda falls back to native when stale.
                }
            }

            is EngineResult.Failure -> Log.w(TAG, "emacs engine hello failed: ${hello.error.message}")
            else -> Unit
        }
    }

    /** Logs what the engine accepted from the mirror (T-049, S-011 evidence). */
    private fun logReconcile(trigger: String, outcome: MirrorEngineSyncOutcome?) {
        when (outcome) {
            is MirrorEngineSyncOutcome.Synced -> Log.i(
                TAG,
                "mirror reconciled ($trigger): file/index=${outcome.indexed} " +
                    "file/changed=${outcome.changed}",
            )

            MirrorEngineSyncOutcome.EngineUnavailable ->
                Log.i(TAG, "mirror not reconciled ($trigger): engine unavailable")

            is MirrorEngineSyncOutcome.Failed ->
                Log.w(TAG, "mirror reconciliation failed ($trigger): ${outcome.reason}")

            null -> Unit
        }
    }

    /**
     * Applies the non-inherited tag list to the engine (S-054 FR-5, T-300).
     *
     * The effective list (`null` → the Org default `ARCHIVE`, `""` → nothing
     * is excluded) is sent with `config/set`; the engine then uses it in the
     * next MATCH scan (`agenda/build` with a query, `outline/query`). No
     * re-index is needed: the wire agenda entries carry no tags and MATCH
     * re-reads the files.
     *
     * Best-effort: a failed call is logged and the previous list stays in
     * effect; the value is re-sent after the next handshake (FR-5).
     */
    suspend fun applyTagsExcludeFromInheritance(value: String?) {
        val engine = emacsEngine
        // The engine is optional (ADR-0005): with no engine the setting is
        // only stored and will be applied by `activateEmacsEngine` later.
        if (engine is NoopEmacsEngine) return
        val effective = OrgTagsExclusion.fromStorageOrDefault(value)
        try {
            when (val result = engine.configSet(ConfigSetParams(effective))) {
                is EngineResult.Success -> Log.i(
                    TAG,
                    "config/set tagsExcludeFromInheritance: ${effective.size} tag(s)",
                )

                is EngineResult.Failure -> Log.w(
                    TAG,
                    "config/set tagsExcludeFromInheritance failed: ${result.error.message}",
                )
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            Log.w(TAG, "config/set tagsExcludeFromInheritance failed: ${error.message}")
        }
    }

    /** Shuts the sidecar down (process death/close) without touching user data. */
    suspend fun closeEmacsEngine() = emacsEngineProvider.close()

    private fun emacsEngineConfig(
        enabled: Boolean,
        command: String?,
        bundled: BundledEmacsInstall? = null,
    ) = EmacsEngineConfig(
        enabled = enabled,
        command = command,
        workingDirectory = emacsWorkingDirectory.toPath(),
        allowedRoot = emacsWorkingDirectory.toPath(),
        environment = System.getenv(),
        bundled = bundled,
    )

    /** Rebuildable Room index cache (S-006, T-033); not a source of truth. */
    val appDatabase: AppDatabase by lazy { AppDatabase.create(appContext) }

    val indexDao: IndexDao get() = appDatabase.indexDao()

    /**
     * Agenda candidates from the Room index; grouping is pure (T-038). The
     * per-file done flag lives in the index rows (T-232) — no keyword setting
     * is read here.
     */
    val agendaRepository: AgendaRepository by lazy {
        RoomAgendaRepository(dao = indexDao)
    }

    /**
     * `[[id:…]]` link resolution through the Room index (S-009 §18 FR-ID3,
     * T-234): the first row with the `:ID:` in (filePath, headlineIndex)
     * order; the query runs on the IO dispatcher inside the repository.
     */
    val idLinkRepository: IdLinkRepository by lazy {
        RoomIdLinkRepository(dao = indexDao)
    }

    /**
     * The TODO keyword FALLBACK of the app (S-021 FR-9 ред. M50, T-232): the
     * built-in set unless the user configured another one in the settings.
     * Files with their own `#+TODO:` directive use that instead.
     */
    suspend fun todoKeywords(): TodoKeywordSet {
        val keywords = TodoKeywordSpec.fromTextOrDefault(
            folderSettingsRepository.readFolderSettings().todoKeywords,
        )
        todoKeywordsCache = keywords
        return keywords
    }

    /**
     * The last known TODO keyword set — a cheap, non-suspend view for the
     * places that cannot read the settings (the content search runs in a
     * worker thread). Refreshed by [todoKeywords] and [applyTodoKeywords].
     */
    @Volatile
    var todoKeywordsCache: TodoKeywordSet = TodoKeywordSet.DEFAULT
        private set

    /**
     * Applies a changed TODO keyword set (S-021 FR-10).
     *
     * The index stores the keywords of the headlines, so a changed set makes
     * the cached rows stale: they are dropped (derived data, ADR-0004) and the
     * index pass is queued again.
     */
    suspend fun applyTodoKeywords(keywords: String?) {
        todoKeywordsCache = TodoKeywordSpec.fromTextOrDefault(keywords)
        orgIndexer.reset()
        // The stored rows were built with the old keyword set (S-021 FR-10):
        // one coordinated pass rebuilds them (S-025).
        indexCoordinator.invalidate(IndexInvalidateReason.KEYWORDS)
    }

    /** Search over the Room index; marks results stale when mirror differs (T-035). */
    val searchRepository: SearchRepository by lazy {
        RoomSearchRepository(
            dao = indexDao,
            mirrorStore = mirrorStore,
            settingsRepository = folderSettingsRepository,
        )
    }

    /** Line scan over the mirrored `.org` files («Текст файлов», S-020/T-113). */
    val contentSearchRepository: ContentSearchRepository by lazy {
        MirrorContentSearchRepository(
            settingsRepository = folderSettingsRepository,
            search = MirrorContentSearch.forMirror(
                store = mirrorStore,
                parseCache = RustParseCache(File(appContext.cacheDir, "parser-cache")),
                // The same keyword set as in the outline: both share the
                // entries of the parse cache (S-021 FR-9).
                keywords = { todoKeywordsCache },
            ),
        )
    }

    /** Background index progress/status shared with T-036. */
    val indexStatusStore: IndexStatusStore = IndexStatusStore()

    /**
     * Process-wide narrowing state per file (S-017 FR-1, T-101). In memory
     * only: it survives screen changes and ViewModel recreation but not an app
     * restart (OQ-017). One instance per process, like [mirrorStatusStore].
     */
    val narrowingSession: NarrowingSession = NarrowingSession()

    /**
     * Session buffer registry (S-041 FR-B1, T-238): MRU list of open buffers,
     * dirty markers, per-buffer outline UI cache and the `*Occur*` slot.
     * Activity-scoped holder like [narrowingSession]; kill/eviction releases
     * the editor VM buffer and the caches (NFR-4). The list (path/order/
     * lastView) survives process death through `BufferListSaver` in AppRoot.
     */
    val bufferRegistry: BufferRegistry = BufferRegistry(narrowingSession)

    /**
     * Session kill-ring shared by all surfaces (S-059 FR-4/FR-6, NFR-2,
     * T-322): the editor yanks from it, agenda/version `M-w` push into it —
     * one ring per session, like Emacs. In memory only: it survives screen
     * and buffer changes but not an app restart; the system clipboard is not
     * imported into it (S-059 §3). One instance per process, like
     * [narrowingSession].
     */
    val killRing: KillRing = KillRing()

    /**
     * Project-replace session (S-044 FR-R2/FR-R3, T-257): activity-scoped
     * holder like [bufferRegistry] — the M-x `project-replace` pair dispatches
     * here from agenda/outline/editor; the traversal drives the editor VMs
     * and writes through the EXISTING save pipeline. The orchestration scope
     * is Main.immediate so the VM calls stay on the main thread (the editor
     * action rule); the scan itself runs on IO inside the search repository.
     */
    val projectReplaceSession: ProjectReplaceSession by lazy {
        ProjectReplaceSession(
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
            search = contentSearchRepository,
        )
    }

    /**
     * Clocktable session (S-045 FR-C2, T-258): activity-scoped holder like
     * [bufferRegistry]/[projectReplaceSession] — the M-x `org-clocktable`
     * dispatcher of agenda/outline/editor opens the hoisted scope/block
     * dialog; a successful report fills the `*Clocktable*` slot of the
     * registry (read-only, no save pipeline). The orchestration scope is
     * Main.immediate; the engine call suspends on the transport inside the
     * source (the UI stays responsive).
     */
    val clocktableSession: ClocktableSession by lazy {
        ClocktableSession(
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
            registry = bufferRegistry,
            source = emacsClocktableSource,
            engine = { emacsEngine },
        )
    }

    /** Unique WorkManager scheduling for incremental indexing (T-034). */
    val indexScheduling: IndexScheduling by lazy { IndexScheduler(appContext) }

    /** Android wiring of the pure indexer; the pass body (S-025). */
    val orgIndexer: SafOrgIndexer by lazy {
        SafOrgIndexer(
            settingsRepository = folderSettingsRepository,
            mirrorStore = mirrorStore,
            indexDao = indexDao,
        )
    }

    /**
     * The single execution point of the index pass (S-025 FR-2): the save hook,
     * the TODO keyword reset and `IndexWorker` all invalidate through it. It
     * takes [mirrorMutex] for the pass and coalesces bursts.
     */
    val indexCoordinator: IndexCoordinator by lazy {
        IndexCoordinator(
            scope = applicationScope,
            statusStore = indexStatusStore,
            mirrorMutex = mirrorMutex,
            pass = orgIndexer,
        )
    }

    /**
     * The index is stale after a save/capture — rebuild it (T-129).
     *
     * The pass starts immediately through [indexCoordinator] on the application
     * scope (M27): WorkManager starts work with a delay (and can skip it
     * entirely when the work is replaced while it runs), so the agenda could
     * keep the old date for a long time. The coordinator takes the mirror
     * mutex itself; the save releases it when it returns, so there is no
     * deadlock. The durable path (process death, periodic sync) remains
     * `IndexWorker` via [IndexScheduling] — it goes through the same
     * coordinator, so a burst still produces one pass (S-025 FR-3/FR-5).
     */
    private fun indexInvalidated() {
        indexCoordinator.invalidate(IndexInvalidateReason.SAVE)
    }

    /** Serializes mirror sync and editor save-back within the process (T-029). */
    val mirrorMutex: Mutex = Mutex()

    /** SAF → mirror sync wiring; one instance serializes all syncs (T-018…T-020). */
    val mirrorSyncEngine: SafMirrorSyncEngine by lazy {
        SafMirrorSyncEngine(
            context = appContext,
            folderScanner = folderScanner,
            mirrorStore = mirrorStore,
            syncMutex = mirrorMutex,
            onSynced = { rootId ->
                // Fire-and-forget: engine notification must not delay the sync
                // result/UI (T-049).
                applicationScope.launch {
                    logReconcile("sync", emacsMirrorIndexer.onMirrorSynced(rootId))
                }
                // S-035 FR-C (T-193): an immediate `sync` commit of the mirror.
                // Schedules on its own scope, so the sync caller is not delayed;
                // it runs outside mirrorMutex (already released here).
                gitVersioning.onSynced(rootId)
            },
        )
    }

    /** WorkManager scheduling for background sync (T-020). */
    val mirrorScheduling: MirrorScheduling by lazy { MirrorSyncScheduler(appContext) }

    /**
     * Local git history of the org mirror (S-035, T-193; ADR-0022).
     *
     * Owns its own git mutex and scope job; the save/sync hooks only feed it.
     * The versions screen (T-194) reads `history`/`content` through the
     * public getter below.
     */
    private val gitVersioningService: GitVersioning by lazy {
        GitVersioning(
            filesDir = appContext.filesDir,
            settingsRepository = folderSettingsRepository,
            scope = applicationScope,
        )
    }

    /** Exposed for T-194 (versions screen); everything else goes through hooks. */
    val gitVersioning: GitVersioning get() = gitVersioningService

    /** Versions-screen API over [gitVersioning] (S-035 FR-E, T-194). */
    val versionHistory: VersionHistory by lazy { GitVersioningHistory(gitVersioning) }

    /**
     * ContentObserver on the selected folder (S-027, T-148).
     *
     * An accelerator for external edits while the UI is open; the polling
     * paths (onStart T-128, periodic 6 h, manual refresh) are untouched.
     * [com.example.andromacs.MainActivity] starts/stops it with its lifecycle
     * and passes the existing `syncInBackground()` as the change handler.
     * `folder_uri` is observed so a changed/cleared folder re-registers or
     * unregisters the observer immediately (S-027 FR-5).
     */
    val folderObserver: FolderObserver by lazy {
        FolderObserver(
            registrar = ContentResolverObserverRegistrar(appContext.contentResolver),
            folderAccess = folderAccess,
            folderChanges = appContext.folderSettingsDataStore.data
                .map { preferences ->
                    preferences[DataStoreFolderSettingsRepository.Keys.FOLDER_URI]
                }
                .distinctUntilChanged(),
            scope = applicationScope,
        )
    }

    /** Outline loading from the private mirror (T-025). */
    val outlineRepository: OutlineDocumentRepository by lazy {
        MirrorOutlineDocumentRepository(
            settingsRepository = folderSettingsRepository,
            mirrorStore = mirrorStore,
            parseCache = RustParseCache(File(appContext.cacheDir, "parser-cache")),
        )
    }

    /** Editor loading from the private mirror (T-028). Save-back is T-029. */
    val editorRepository: EditorDocumentRepository by lazy {
        MirrorEditorDocumentRepository(
            settingsRepository = folderSettingsRepository,
            mirrorStore = mirrorStore,
        )
    }

    /** Editor save pipeline (mirror → revision → SAF) with the shared mutex (T-029). */
    private val safSavePipeline: SafSavePipeline by lazy {
        SafSavePipeline(
            context = appContext,
            settingsRepository = folderSettingsRepository,
            mirrorStore = mirrorStore,
            mirrorMutex = mirrorMutex,
            onIndexInvalidated = { indexInvalidated() },
            onMirrorChanged = { rootId, relativePath ->
                applicationScope.launch {
                    logReconcile("save", emacsMirrorIndexer.onFileSaved(rootId))
                }
                // S-035 FR-B (T-193): only marks the path and (re)starts the
                // debounce — no git work inside the mirror mutex (NFR-1).
                runCatching { gitVersioning.onSaved(rootId, relativePath) }
                    .onFailure { AppLog.event("git.error", EventKind.ERROR) }
            },
        )
    }

    val editorSaveRepository: EditorSaveRepository get() = safSavePipeline

    /** Capture templates in DataStore (T-054); the built-in inbox is implicit. */
    val captureTemplateRepository: CaptureTemplateRepository by lazy {
        DataStoreCaptureTemplateRepository(appContext.folderSettingsDataStore)
    }

    /** Renders and appends template entries through the save pipeline. */
    val captureTemplateWriter: CaptureTemplateWriter get() = safSavePipeline

    /** Applies Emacs capture proposals through the save pipeline (T-094). */
    val emacsCaptureWriter: EmacsCaptureWriter get() = safSavePipeline

    /** Applies Emacs refile plans through the two-file save pipeline (T-095). */
    val emacsRefileWriter: com.example.andromacs.feature.refile.EmacsRefileWriter
        get() = safSavePipeline

    /** Clocking over the mirror + save pipeline (T-052). */
    val clockRepository: ClockRepository by lazy {
        MirrorClockRepository(
            settingsRepository = folderSettingsRepository,
            mirrorStore = mirrorStore,
            saveRepository = safSavePipeline,
        )
    }

    /** TODO/DONE cycle over the mirror + save pipeline (S-037, T-204). */
    val todoCycleRepository: TodoCycleRepository by lazy {
        MirrorTodoCycleRepository(
            settingsRepository = folderSettingsRepository,
            mirrorStore = mirrorStore,
            saveRepository = safSavePipeline,
            // The app-wide S-021 set; a changed setting applies immediately.
            keywords = { todoKeywordsCache },
        )
    }

    /** SCHEDULED/DEADLINE editing over the mirror + save pipeline (S-038, T-210). */
    val planningRepository: PlanningRepository by lazy {
        MirrorPlanningRepository(
            settingsRepository = folderSettingsRepository,
            mirrorStore = mirrorStore,
            saveRepository = safSavePipeline,
            keywords = { todoKeywordsCache },
        )
    }

    /** Properties drawer editor over the mirror + save pipeline (T-051). */
    val propertiesRepository: PropertiesRepository by lazy {
        MirrorPropertiesRepository(
            settingsRepository = folderSettingsRepository,
            mirrorStore = mirrorStore,
            saveRepository = safSavePipeline,
        )
    }

    /** Native refile over the mirror + save pipeline (S-009 FR-1, T-050). */
    val refileRepository: RefileRepository by lazy {
        MirrorRefileRepository(
            settingsRepository = folderSettingsRepository,
            mirrorStore = mirrorStore,
            savePipeline = safSavePipeline,
        )
    }

    /** Capture-lite uses the same save pipeline/mutex (T-032). */
    val captureRepository: CaptureRepository get() = safSavePipeline

    init {
        // T-096 (ADR-0023 §3): remove export temp leftovers of an interrupted
        // session at app start. Background, off the UI path; only `.exports/'
        // directories below the mirror roots are touched — never user files.
        applicationScope.launch {
            val deleted = EmacsExportTemps.cleanup(emacsWorkingDirectory)
            if (deleted > 0) {
                AppLog.event(
                    "mirror.exports_cleanup",
                    attributes = mapOf("roots" to deleted.toString()),
                )
            }
        }
    }
}

/** JVM-testable core of [AppContainer.liveMirrorPaths]: walk [mirrorBase]
 * top-down, keep regular files, strip the first path segment (the root dir)
 * so the result is the folding-store key space (root-relative keys). Top-level
 * so it is unit-testable without an Android [Context] (layout is
 * `mirror/<rootIdDir>/<key>`, MirrorStore.kt:28; dir names are hashed). */
internal fun mirrorLiveKeys(mirrorBase: File): Set<String> =
    mirrorBase.walkTopDown()
        .filter { it.isFile }
        .mapNotNull { file ->
            val rel = file.relativeTo(mirrorBase).path.replace(File.separatorChar, '/')
            val slash = rel.indexOf('/')
            if (slash < 0) null else rel.substring(slash + 1)
        }
        .toSet()
