package com.example.andromacs.feature.files

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.andromacs.core.io.FolderAccess
import com.example.andromacs.core.io.FolderAccessCheck
import com.example.andromacs.core.io.FolderAccessErrors
import com.example.andromacs.core.io.FolderAccessProblem
import com.example.andromacs.core.io.FolderScanner
import com.example.andromacs.core.io.OrgFileSorting
import com.example.andromacs.core.index.IndexScheduling
import com.example.andromacs.core.index.NoOpIndexScheduling
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.logging.EventKind
import com.example.andromacs.core.mirror.FolderSync
import com.example.andromacs.core.mirror.MirrorScheduling
import com.example.andromacs.core.mirror.MirrorStatus
import com.example.andromacs.core.mirror.MirrorStatusStore
import com.example.andromacs.core.mirror.toMirrorStatus
import com.example.andromacs.core.settings.FolderSettings
import com.example.andromacs.core.settings.FolderSettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Owns the folder + file list flow of S-002 (T-011…T-015):
 *
 * 1. on start, read `folder_uri`/`folder_root_id`, check access and scan;
 * 2. when the SAF picker returns a uri, persist READ|WRITE permission, derive
 *    the tree id, store the selection and scan;
 * 3. [refresh] re-checks access and re-scans the current folder;
 * 4. [recheckAccess] is called from `MainActivity.onResume` and reacts to a
 *    revoked grant/removed volume without deleting settings (OQ-011);
 * 5. a cancelled picker (`null` uri) changes nothing.
 *
 * Access failures (revoked permission, missing tree, provider errors) map to
 * [FolderSetupState.FolderUnavailable] via the pure [FolderAccessErrors]
 * classifier; only unrelated failures use [FolderSetupState.Error].
 *
 * The file list lives here too: there is one screen and one lifecycle, and a
 * separate `FilesViewModel` would duplicate the scan/folder state until
 * navigation to outline/editor exists (M3). See T-014.
 *
 * Since T-019 each scan is followed by a mirror sync through [FolderSync];
 * the informational result is exposed as [mirrorStatus] (external changes,
 * copied/deleted counts, warnings). The full conflict dialog is M4.
 */
class FolderSetupViewModel(
    private val settingsRepository: FolderSettingsRepository,
    private val folderAccess: FolderAccess,
    private val folderScanner: FolderScanner,
    private val folderSync: FolderSync,
    private val mirrorStatusStore: MirrorStatusStore,
    private val mirrorScheduling: MirrorScheduling,
    private val indexScheduling: IndexScheduling = NoOpIndexScheduling,
    private val now: () -> Long = { System.currentTimeMillis() },
) : ViewModel() {

    private val _state = MutableStateFlow<FolderSetupState>(FolderSetupState.Loading())

    val state: StateFlow<FolderSetupState> = _state.asStateFlow()

    /** Informational status of the last mirror sync, shared with the worker (T-019/T-020). */
    val mirrorStatus: StateFlow<MirrorStatus?> = mirrorStatusStore.status

    private val _mirrorEnabled = MutableStateFlow(true)

    /** Background mirror sync switch (`mirror_enabled`, T-020). */
    val mirrorEnabled: StateFlow<Boolean> = _mirrorEnabled.asStateFlow()

    /** Only one restore/pick/scan/recheck chain may run at a time. */
    private var stateJob: Job? = null

    /**
     * Guards progress callbacks from a superseded scan: the scanner may invoke
     * them from an IO thread after a newer operation has started.
     */
    @Volatile
    private var scanToken: Int = 0

    /**
     * When the last scan/sync started (epoch millis): the foreground sync
     * (T-128) is throttled by it, so switching apps or rotating the screen
     * does not scan the folder again.
     */
    private var lastSyncAtMillis: Long = 0L

    init {
        restoreSavedFolder()
    }

    /** Re-reads the saved folder, checks access and scans it. */
    fun restoreSavedFolder() {
        launchStateWork {
            _state.value = FolderSetupState.Loading()
            mirrorStatusStore.clear()
            val settings = readFolderSettings()
            _mirrorEnabled.value = settings.mirrorEnabled
            val savedUri = settings.folderUri
            if (savedUri == null) {
                mirrorScheduling.onFolderCleared()
                _state.value = FolderSetupState.NoFolder()
                return@launchStateWork
            }
            // Nothing is written when access is lost: uri, root id and last
            // scan time are intentionally kept (OQ-011).
            when (val check = checkFolderAccess(savedUri)) {
                is FolderAccessCheck.Inaccessible -> {
                    // Do not keep a background worker retrying a dead folder.
                    mirrorScheduling.onFolderCleared()
                    _state.value = FolderSetupState.FolderUnavailable(
                        folderUri = savedUri,
                        rootId = settings.folderRootId,
                        problem = check.problem,
                    )
                }

                FolderAccessCheck.Accessible -> {
                    applyScheduling(enabled = settings.mirrorEnabled, hasFolder = true)
                    scanFolder(savedUri, settings.folderRootId)
                }
            }
        }
    }

    /**
     * Фоновая сверка папки, когда приложение выходит на передний план (T-128).
     *
     * Правка `.org`-файла **вне приложения** (другой редактор, синхронизация с
     * настольным Org) видна повестке только после `sync`: зеркало и индекс Room
     * хранят прежние даты, и задача остаётся в «Просрочено», хотя в файле
     * `SCHEDULED` уже стоит завтра (S-007 FR-5, AC-3).
     *
     * Сверка фоновая:
     * - экран файлов не уходит в «Сканирование…», список файлов обновляется
     *   на месте;
     * - статус зеркала публикуется, индекс перестраивается — повестка
     *   обновляется сама (S-007 FR-5).
     *
     * Пауза между сверками — [FOREGROUND_SYNC_THROTTLE_MS]: смена приложения
     * или поворот экрана не должны приводить к повторному сканированию.
     *
     * @param force сверка по явному внешнему сигналу (S-027: ContentObserver
     *   сообщил о правке файла) — пауза не применяется, иначе правка в первые
     *   30 с после выхода на передний план терялась бы. Остальные вызовы
     *   (`onStart`, T-128) паузу сохраняют.
     */
    fun syncInBackground(force: Boolean = false) {
        if (_state.value !is FolderSetupState.Loaded) return
        val timestamp = now()
        if (!force && timestamp - lastSyncAtMillis < FOREGROUND_SYNC_THROTTLE_MS) return
        lastSyncAtMillis = timestamp
        viewModelScope.launch {
            val settings = readFolderSettings()
            val folderUri = settings.folderUri ?: return@launch
            val rootId = settings.folderRootId ?: return@launch
            val scan = try {
                AppLog.measureSuspend(PERF_FOLDER_SCAN) {
                    folderScanner.scan(folderUri, rootId) { }
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                // Фоновая сверка не должна ломать UI: ошибка — в журнал, экран
                // остаётся как есть (доступ проверяется отдельно, T-015).
                AppLog.event("error.folder.scan", EventKind.ERROR)
                return@launch
            }
            val status = try {
                AppLog.measureSuspend(PERF_FOLDER_SYNC) {
                    folderSync.sync(
                        folderUri = folderUri,
                        rootId = rootId,
                        files = scan.files,
                        scanComplete = scan.warnings.isEmpty(),
                    ).toMirrorStatus()
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                MirrorStatus(errorMessage = error.message ?: error.javaClass.simpleName)
            }
            mirrorStatusStore.publish(status)
            // Индекс перестраивается по новому содержимому — повестка видит
            // новые даты (S-007 FR-5).
            indexScheduling.enqueue()
            val current = _state.value
            if (current is FolderSetupState.Loaded && current.folderUri == folderUri) {
                _state.value = current.copy(
                    files = OrgFileSorting.sorted(scan.files),
                    lastScanAtEpochMillis = timestamp,
                    warnings = scan.warnings,
                )
            }
        }
    }

    /**
     * Result of [androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree].
     * `null` means the user cancelled the system dialog — the state is untouched.
     */
    fun onFolderPicked(uri: String?) {
        if (uri == null) return

        launchStateWork {
            _state.value = FolderSetupState.Loading()
            mirrorStatusStore.clear()
            val granted = persistFolderPermission(uri) &&
                checkFolderAccess(uri) == FolderAccessCheck.Accessible
            if (!granted) {
                _state.value = FolderSetupState.NoFolder(accessFailed = true)
                return@launchStateWork
            }
            // A provider may reject DocumentsContract for a tree uri; then the
            // root id stays null and the folder is selected by uri only.
            val rootId = resolveRootId(uri)
            if (!saveFolder(uri, rootId)) {
                _state.value = FolderSetupState.NoFolder(accessFailed = true)
                return@launchStateWork
            }
            applyScheduling(enabled = _mirrorEnabled.value, hasFolder = true)
            scanFolder(uri, rootId)
        }
    }

    /**
     * Manual "Обновить": re-checks access and re-scans the current folder.
     * Without a selected folder it falls back to restoring the saved selection.
     */
    fun refresh() {
        val current = currentFolder()
        if (current == null) {
            restoreSavedFolder()
            return
        }
        launchStateWork {
            _state.value = FolderSetupState.Loading()
            mirrorStatusStore.clear()
            when (val check = checkFolderAccess(current.folderUri)) {
                is FolderAccessCheck.Inaccessible -> {
                    // A background worker must not keep retrying a dead folder.
                    mirrorScheduling.onFolderCleared()
                    _state.value = FolderSetupState.FolderUnavailable(
                        folderUri = current.folderUri,
                        rootId = current.rootId,
                        problem = check.problem,
                    )
                }

                FolderAccessCheck.Accessible -> scanFolder(current.folderUri, current.rootId)
            }
        }
    }

    /**
     * Background-sync switch (T-020). Foreground scans keep syncing the mirror;
     * this only controls WorkManager work. Enabling triggers one immediate
     * background sync when a folder is selected.
     */
    fun setMirrorEnabled(enabled: Boolean) {
        if (_mirrorEnabled.value == enabled) return
        _mirrorEnabled.value = enabled

        viewModelScope.launch {
            try {
                settingsRepository.writeMirrorEnabled(enabled)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                // Keep the optimistic UI value; the next restore re-reads it.
            }
            mirrorScheduling.onMirrorEnabledChanged(enabled)
            if (enabled && currentFolder() != null) {
                mirrorScheduling.enqueueManualSync()
            }
        }
    }

    /**
     * Lightweight access re-check for `MainActivity.onResume` (T-015): a
     * revoked grant or removed volume must not leave a stale file list on
     * screen. Does nothing while a scan is running.
     *
     * If the folder is still accessible the current state is kept (no rescan);
     * if it was [FolderSetupState.FolderUnavailable] and access is back, the
     * folder is scanned again.
     */
    fun recheckAccess() {
        if (_state.value is FolderSetupState.Loading) return
        val current = currentFolder() ?: return

        launchStateWork {
            when (val check = checkFolderAccess(current.folderUri)) {
                is FolderAccessCheck.Inaccessible -> {
                    mirrorStatusStore.clear()
                    mirrorScheduling.onFolderCleared()
                    _state.value = FolderSetupState.FolderUnavailable(
                        folderUri = current.folderUri,
                        rootId = current.rootId,
                        problem = check.problem,
                    )
                }

                FolderAccessCheck.Accessible -> {
                    if (_state.value is FolderSetupState.FolderUnavailable) {
                        applyScheduling(enabled = _mirrorEnabled.value, hasFolder = true)
                        _state.value = FolderSetupState.Loading()
                        scanFolder(current.folderUri, current.rootId)
                    }
                }
            }
        }
    }

    private fun applyScheduling(enabled: Boolean, hasFolder: Boolean) {
        if (!enabled) {
            mirrorScheduling.onMirrorEnabledChanged(false)
        } else if (hasFolder) {
            mirrorScheduling.onFolderSelected()
        }
    }

    private suspend fun scanFolder(folderUri: String, rootId: String?) {
        val token = scanToken
        mirrorStatusStore.clear()
        try {
            val result = AppLog.measureSuspend(PERF_FOLDER_SCAN) {
                folderScanner.scan(folderUri, rootId) { progress ->
                    if (token == scanToken) {
                        _state.value = FolderSetupState.Loading(progress)
                    }
                }
            }
            val scannedAt = now()
            persistLastScanAt(scannedAt)
            _state.value = FolderSetupState.Loaded(
                folderUri = folderUri,
                rootId = rootId,
                files = OrgFileSorting.sorted(result.files),
                lastScanAtEpochMillis = scannedAt,
                warnings = result.warnings,
            )

            if (rootId == null) {
                mirrorStatusStore.publish(MirrorStatus(rootIdMissing = true))
                return
            }

            val status = try {
                AppLog.measureSuspend(PERF_FOLDER_SYNC) {
                    folderSync.sync(
                        folderUri = folderUri,
                        rootId = rootId,
                        files = result.files,
                        scanComplete = result.warnings.isEmpty(),
                    ).toMirrorStatus()
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                // The SAF list is already on screen; only the mirror status failed.
                MirrorStatus(
                    errorMessage = error.message ?: error.javaClass.simpleName,
                )
            }
            mirrorStatusStore.publish(status)
            indexScheduling.enqueue()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            AppLog.event("error.folder.scan", EventKind.ERROR)
            val problem = FolderAccessErrors.classify(error)
            _state.value = if (problem == null) {
                FolderSetupState.Error(
                    folderUri = folderUri,
                    rootId = rootId,
                    message = error.message,
                )
            } else {
                // Access was lost mid-scan: stop background retries as well.
                mirrorScheduling.onFolderCleared()
                FolderSetupState.FolderUnavailable(
                    folderUri = folderUri,
                    rootId = rootId,
                    problem = problem,
                )
            }
        }
    }

    private suspend fun persistLastScanAt(epochMillis: Long) {
        try {
            settingsRepository.writeLastScanAt(epochMillis)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            // The scan itself succeeded; a settings write failure must not
            // discard its result (the timestamp is informational).
        }
    }

    private fun launchStateWork(block: suspend () -> Unit) {
        stateJob?.cancel()
        // Invalidate progress from any superseded scan before the new one runs.
        scanToken++
        // Сверка уже идёт — фоновая сверка (T-128) сразу после неё не нужна.
        lastSyncAtMillis = now()
        stateJob = viewModelScope.launch { block() }
    }

    private fun currentFolder(): SelectedFolder? = when (val state = _state.value) {
        is FolderSetupState.Loaded -> SelectedFolder(state.folderUri, state.rootId)
        is FolderSetupState.Error -> SelectedFolder(state.folderUri, state.rootId)
        is FolderSetupState.FolderUnavailable -> SelectedFolder(state.folderUri, state.rootId)
        else -> null
    }

    private suspend fun readFolderSettings(): FolderSettings =
        try {
            settingsRepository.readFolderSettings()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            FolderSettings()
        }

    private suspend fun persistFolderPermission(uri: String): Boolean =
        try {
            folderAccess.persistPermission(uri)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            false
        }

    private suspend fun checkFolderAccess(uri: String): FolderAccessCheck =
        try {
            folderAccess.checkAccess(uri)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            FolderAccessCheck.Inaccessible(
                FolderAccessErrors.classify(error) ?: FolderAccessProblem.PROVIDER_ERROR,
            )
        }

    private suspend fun resolveRootId(uri: String): String? =
        try {
            folderAccess.treeDocumentId(uri)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            null
        }

    private suspend fun saveFolder(uri: String, rootId: String?): Boolean =
        try {
            settingsRepository.saveFolder(uri, rootId)
            true
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            false
        }

    private data class SelectedFolder(
        val folderUri: String,
        val rootId: String?,
    )

    companion object {
        private const val PERF_FOLDER_SCAN = "perf.folder.scan"
        private const val PERF_FOLDER_SYNC = "perf.folder.sync"

        /**
         * Пауза между фоновыми сверками папки (T-128).
         *
         * Приложение выходит на передний план часто (смена приложения, rotation);
         * без паузы каждое такое событие сканировало бы папку заново. Пауза
         * короче, чем обычный интервал фонового sync'а (6 ч), поэтому правка
         * файла видна в повестке сразу, как только пользователь вернулся в
         * приложение.
         */
        const val FOREGROUND_SYNC_THROTTLE_MS: Long = 30_000L

        /** Manual DI (OQ-009): build the ViewModel from an activity-level container. */
        fun factory(
            settingsRepository: FolderSettingsRepository,
            folderAccess: FolderAccess,
            folderScanner: FolderScanner,
            folderSync: FolderSync,
            mirrorStatusStore: MirrorStatusStore,
            mirrorScheduling: MirrorScheduling,
            indexScheduling: IndexScheduling = NoOpIndexScheduling,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                require(modelClass.isAssignableFrom(FolderSetupViewModel::class.java)) {
                    "Unknown ViewModel class: ${modelClass.name}"
                }
                return FolderSetupViewModel(
                    settingsRepository = settingsRepository,
                    folderAccess = folderAccess,
                    folderScanner = folderScanner,
                    folderSync = folderSync,
                    mirrorStatusStore = mirrorStatusStore,
                    mirrorScheduling = mirrorScheduling,
                    indexScheduling = indexScheduling,
                ) as T
            }
        }
    }
}
