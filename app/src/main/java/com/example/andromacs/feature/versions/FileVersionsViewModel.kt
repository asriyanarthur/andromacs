package com.example.andromacs.feature.versions

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.andromacs.core.git.CommitResult
import com.example.andromacs.core.git.ContentResult
import com.example.andromacs.core.git.HistoryResult
import com.example.andromacs.core.git.HistoryStatus
import com.example.andromacs.core.io.save.SaveOutcome
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.feature.editor.EditorSaveRepository
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One row of the versions list (S-035 FR-E/§7, T-194). */
data class VersionItem(
    val hash: String,
    val shortHash: String,
    val timeMillis: Long,
    val message: String,
    /** Local `dd.MM.yyyy HH:mm` of [timeMillis], pre-formatted for the UI. */
    val dateText: String,
)

/** State of the versions list (S-035 FR-E, T-194). */
sealed interface FileVersionsUiState {

    data object Loading : FileVersionsUiState

    data class Versions(
        val path: String,
        val items: List<VersionItem>,
    ) : FileVersionsUiState

    data class Empty(val path: String) : FileVersionsUiState

    /** `git_history_enabled` is off (FR-D): the screen offers to open settings. */
    data object Disabled : FileVersionsUiState

    /** No folder selected or the mirror is off/missing (edge case 1). */
    data object Unavailable : FileVersionsUiState

    /**
     * @property canReset `true` for a corrupt repository (FR-H): the user can
     *   recreate the history without touching any file
     */
    data class Error(
        val message: String?,
        val canReset: Boolean,
    ) : FileVersionsUiState
}

/** Text of the selected version (FR-F); read-only. */
sealed interface VersionContentState {

    data object Idle : VersionContentState

    data object Loading : VersionContentState

    data class Loaded(
        val item: VersionItem,
        val text: String,
    ) : VersionContentState

    /** The file did not exist in that commit (edge case 13). */
    data object Missing : VersionContentState

    data class Error(val message: String?) : VersionContentState
}

/** Transient result of a restore/reset action, shown above the content. */
sealed interface VersionsNotice {

    data object Restored : VersionsNotice

    data object RestoreConflict : VersionsNotice

    data object VersionMissing : VersionsNotice

    data class Failure(val message: String?) : VersionsNotice

    data class ResetFailed(val message: String?) : VersionsNotice
}

/** `dd.MM.yyyy HH:mm` in the given zone (S-035 §7). */
private val VERSION_DATE_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm", Locale.ROOT)

/** Local date/time of a commit for the versions list. */
fun versionDateText(timeMillis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
    VERSION_DATE_FORMATTER.format(Instant.ofEpochMilli(timeMillis).atZone(zone))

/**
 * Versions screen of one file (S-035 FR-E/FR-F/FR-G/FR-H, T-194).
 *
 * Two Compose routes share one instance (same `viewModel` key per path): the
 * list and the read-only view of a version. The restore flow follows FR-G
 * exactly: flush the current state (`pre-restore`) → read the version bytes →
 * write through [EditorSaveRepository] (the SAF pipeline keeps conflict
 * detection) → commit `restore: <path> @ <short>`. A conflict writes nothing.
 */
class FileVersionsViewModel(
    private val relativePath: String,
    private val history: VersionHistory,
    private val saveRepository: EditorSaveRepository,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val zone: ZoneId = ZoneId.systemDefault(),
) : ViewModel() {

    private val _state = MutableStateFlow<FileVersionsUiState>(FileVersionsUiState.Loading)
    val state: StateFlow<FileVersionsUiState> = _state.asStateFlow()

    private val _content = MutableStateFlow<VersionContentState>(VersionContentState.Idle)
    val content: StateFlow<VersionContentState> = _content.asStateFlow()

    private val _confirmRestore = MutableStateFlow<VersionItem?>(null)
    val confirmRestore: StateFlow<VersionItem?> = _confirmRestore.asStateFlow()

    private val _restoring = MutableStateFlow(false)
    val restoring: StateFlow<Boolean> = _restoring.asStateFlow()

    private val _notice = MutableStateFlow<VersionsNotice?>(null)
    val notice: StateFlow<VersionsNotice?> = _notice.asStateFlow()

    /** `true` once a restore succeeded: the screen closes back to the outline. */
    private val _restored = MutableStateFlow(false)
    val restored: StateFlow<Boolean> = _restored.asStateFlow()

    /** (Re)loads the list. Called on entering/re-entering the list screen. */
    fun load() {
        viewModelScope.launch {
            _state.value = FileVersionsUiState.Loading
            val status = try {
                history.status()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                _state.value = FileVersionsUiState.Error(error.message, canReset = false)
                return@launch
            }
            when (status) {
                HistoryStatus.DISABLED -> {
                    _state.value = FileVersionsUiState.Disabled
                    return@launch
                }

                HistoryStatus.UNAVAILABLE -> {
                    _state.value = FileVersionsUiState.Unavailable
                    return@launch
                }

                HistoryStatus.AVAILABLE -> Unit
            }
            _state.value = when (val result = loadHistory()) {
                null -> FileVersionsUiState.Error(null, canReset = false)
                is HistoryResult.Success -> {
                    val items = result.commits.map { commit ->
                        VersionItem(
                            hash = commit.hash,
                            shortHash = commit.shortHash,
                            timeMillis = commit.timeMillis,
                            message = commit.message,
                            dateText = versionDateText(commit.timeMillis, zone),
                        )
                    }
                    if (items.isEmpty()) {
                        FileVersionsUiState.Empty(relativePath)
                    } else {
                        FileVersionsUiState.Versions(relativePath, items)
                    }
                }

                is HistoryResult.Corrupt ->
                    FileVersionsUiState.Error(result.message, canReset = true)

                is HistoryResult.Failed ->
                    FileVersionsUiState.Error(result.message, canReset = false)
            }
        }
    }

    /**
     * Loads the text of [hash]; [item] is the row the user tapped (it supplies
     * the date/short hash for the header).
     */
    fun openVersion(hash: String, item: VersionItem? = null) {
        AppLog.event(
            "ui.versions.version_open",
            attributes = mapOf("hash" to hash.take(SHORT_HASH_LENGTH)),
        )
        _content.value = VersionContentState.Loading
        viewModelScope.launch {
            _content.value = when (val result = loadContent(hash)) {
                null -> VersionContentState.Error(null)
                is ContentResult.Success -> VersionContentState.Loaded(
                    item = item ?: fallbackItem(hash),
                    text = String(result.bytes, Charsets.UTF_8),
                )

                ContentResult.Missing -> VersionContentState.Missing
                is ContentResult.Corrupt -> VersionContentState.Error(result.message)
                is ContentResult.Failed -> VersionContentState.Error(result.message)
            }
        }
    }

    /** Opens the restore confirmation dialog (FR-F/FR-G). */
    fun requestRestore(item: VersionItem) {
        _notice.value = null
        _confirmRestore.value = item
    }

    fun dismissRestore() {
        _confirmRestore.value = null
    }

    /** Restores the version the confirmation dialog is showing (FR-G). */
    fun confirmRestore() {
        val item = _confirmRestore.value ?: return
        _confirmRestore.value = null
        restore(item)
    }

    /** Drops the repository and reloads the list (FR-H "Сбросить историю"). */
    fun resetHistory() {
        viewModelScope.launch {
            val result = try {
                history.resetHistory()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                _notice.value = VersionsNotice.ResetFailed(error.message)
                return@launch
            }
            AppLog.event("ui.versions.reset", attributes = mapOf("file" to relativePath))
            when (result) {
                is CommitResult.Failed ->
                    _notice.value = VersionsNotice.ResetFailed(result.message)

                is CommitResult.Corrupt ->
                    _notice.value = VersionsNotice.ResetFailed(result.message)

                else -> Unit
            }
            load()
        }
    }

    fun clearNotice() {
        _notice.value = null
    }

    /** Consumes the "restored" signal after the screen navigated back. */
    fun consumeRestored() {
        _restored.value = false
    }

    // --- internals ---------------------------------------------------------

    private suspend fun loadHistory(): HistoryResult? = try {
        history.history(relativePath, HISTORY_LIMIT)
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (error: Exception) {
        HistoryResult.Failed(error.message.orEmpty())
    }

    private suspend fun loadContent(hash: String): ContentResult? = try {
        history.content(relativePath, hash)
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (error: Exception) {
        ContentResult.Failed(error.message.orEmpty())
    }

    private fun fallbackItem(hash: String): VersionItem = VersionItem(
        hash = hash,
        shortHash = hash.take(SHORT_HASH_LENGTH),
        timeMillis = 0L,
        message = "",
        dateText = "",
    )

    private fun restore(item: VersionItem) {
        if (_restoring.value) return
        _notice.value = null
        viewModelScope.launch {
            _restoring.value = true
            try {
                // (1) FR-G: the current state must be in the history first, so
                // the restore itself can be undone.
                history.commitNowSync(TRIGGER_PRE_RESTORE, MESSAGE_PRE_RESTORE)

                // (2) bytes of the chosen version.
                val bytes = when (val content = loadContent(item.hash)) {
                    null -> {
                        _notice.value = VersionsNotice.Failure(null)
                        return@launch
                    }

                    is ContentResult.Success -> content.bytes

                    ContentResult.Missing -> {
                        _notice.value = VersionsNotice.VersionMissing
                        return@launch
                    }

                    is ContentResult.Corrupt -> {
                        _notice.value = VersionsNotice.Failure(content.message)
                        return@launch
                    }

                    is ContentResult.Failed -> {
                        _notice.value = VersionsNotice.Failure(content.message)
                        return@launch
                    }
                }

                // (3) write through the existing save pipeline (mirror + SAF +
                // manifest + index/agenda gates); conflict detection stays.
                val outcome = try {
                    withContext(ioDispatcher) { saveRepository.save(relativePath, bytes) }
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (error: Exception) {
                    _notice.value = VersionsNotice.Failure(error.message)
                    return@launch
                }

                when (outcome) {
                    is SaveOutcome.Saved -> {
                        // (4) journal + a commit of the restored state.
                        AppLog.event(
                            "ui.versions.restore",
                            attributes = mapOf(
                                "file" to relativePath,
                                "hash" to item.shortHash,
                            ),
                        )
                        history.commitNowSync(
                            TRIGGER_RESTORE,
                            "restore: $relativePath @ ${item.shortHash}",
                        )
                        _notice.value = VersionsNotice.Restored
                        _restored.value = true
                    }

                    is SaveOutcome.Conflict -> {
                        // FR-G: honest message, nothing was written.
                        AppLog.event(
                            "ui.versions.restore_conflict",
                            attributes = mapOf("file" to relativePath),
                        )
                        _notice.value = VersionsNotice.RestoreConflict
                    }

                    is SaveOutcome.Error -> {
                        _notice.value = VersionsNotice.Failure(outcome.message)
                    }
                }
            } finally {
                _restoring.value = false
            }
        }
    }

    companion object {
        /** S-035 FR-E: the list shows at most 100 commits (no paging in v1). */
        const val HISTORY_LIMIT: Int = 100

        private const val SHORT_HASH_LENGTH = 7
        private const val TRIGGER_PRE_RESTORE = "pre-restore"
        private const val MESSAGE_PRE_RESTORE = "pre-restore"
        private const val TRIGGER_RESTORE = "restore"

        /** `viewModel` key shared by the list and the version view of one file. */
        fun viewModelKey(relativePath: String): String = "versions:$relativePath"

        fun factory(
            relativePath: String,
            history: VersionHistory,
            saveRepository: EditorSaveRepository,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                require(modelClass.isAssignableFrom(FileVersionsViewModel::class.java)) {
                    "Unknown ViewModel class: ${modelClass.name}"
                }
                return FileVersionsViewModel(relativePath, history, saveRepository) as T
            }
        }
    }
}
