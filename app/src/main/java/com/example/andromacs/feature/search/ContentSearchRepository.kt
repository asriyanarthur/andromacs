package com.example.andromacs.feature.search

import com.example.andromacs.core.io.ContentSearchScanResult
import com.example.andromacs.core.io.MirrorContentSearch
import com.example.andromacs.core.parser.SearchQuery
import com.example.andromacs.core.settings.FolderSettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

/**
 * Outcome of a «Текст файлов» search (S-020 FR-B4…B8, T-113).
 *
 * The regex error travels inside [ContentSearchScanResult.invalidRegexMessage];
 * the other failures are structural (no folder/current file, unreadable
 * mirror) and do not crash the screen.
 */
sealed interface ContentSearchOutcome {

    data class Success(val result: ContentSearchScanResult) : ContentSearchOutcome

    /** No folder is configured yet. */
    data object NoFolder : ContentSearchOutcome

    /** «Текущий файл» was requested, but no file is open. */
    data object NoCurrentFile : ContentSearchOutcome

    data class Failure(val message: String? = null) : ContentSearchOutcome
}

/**
 * Search over the text of the mirrored `.org` files (S-020 FR-B4).
 *
 * The headline corpus keeps using [SearchRepository]/`RoomSearchRepository`
 * unchanged (AC-11); this interface only covers the line scan.
 */
interface ContentSearchRepository {

    /**
     * Scans the whole mirror when [currentFile] is `null`, or only that
     * relative path («Текущий файл»).
     */
    suspend fun scan(query: SearchQuery, currentFile: String? = null): ContentSearchOutcome
}

/**
 * Production implementation: settings → mirror root → [MirrorContentSearch].
 *
 * The scan runs on [ioDispatcher]; cancellation between files stops the pass
 * (the ViewModel also cancels the job, so no stale result is published).
 */
class MirrorContentSearchRepository(
    private val settingsRepository: FolderSettingsRepository,
    private val search: MirrorContentSearch,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ContentSearchRepository {

    override suspend fun scan(
        query: SearchQuery,
        currentFile: String?,
    ): ContentSearchOutcome {
        val rootId = try {
            settingsRepository.readFolderSettings().folderRootId?.takeUnless { it.isBlank() }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            return ContentSearchOutcome.Failure(error.message)
        } ?: return ContentSearchOutcome.NoFolder

        if (currentFile != null && currentFile.isBlank()) {
            return ContentSearchOutcome.NoCurrentFile
        }

        return withContext(ioDispatcher) {
            try {
                val scope = this
                val cancelled = { !scope.isActive }
                val result = if (currentFile != null) {
                    search.scanFile(rootId, currentFile, query, cancelled)
                } else {
                    search.scanAll(rootId, query, cancelled)
                }
                ContentSearchOutcome.Success(result)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                ContentSearchOutcome.Failure(error.message)
            }
        }
    }
}
