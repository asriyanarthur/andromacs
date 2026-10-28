package com.example.andromacs.core.database

import com.example.andromacs.core.io.mirror.FileStateStore
import com.example.andromacs.core.io.mirror.MirrorStore
import com.example.andromacs.core.parser.OrgSearch
import com.example.andromacs.core.parser.SearchQuery
import com.example.andromacs.core.settings.FolderSettingsRepository
import com.example.andromacs.feature.search.SearchRepository
import com.example.andromacs.feature.search.SearchResults

/**
 * Room/mirror implementation of [SearchRepository] (T-035).
 *
 * The DAO supplies candidate headlines using the existing LIKE query; the pure
 * [OrgSearch] applies case-insensitive Unicode matching, filters and stable
 * ranking. If the DAO's ASCII-only LIKE finds nothing (possible for uppercase
 * Cyrillic), a bounded scan of indexed headlines is used as a fallback.
 *
 * A fingerprint comparison against the mirror manifest marks results as stale;
 * the UI can prompt a refresh (T-036). Search never reads Org bodies in M5.
 */
class RoomSearchRepository(
    private val dao: IndexDao,
    private val mirrorStore: MirrorStore,
    private val settingsRepository: FolderSettingsRepository,
) : SearchRepository {

    override suspend fun search(query: SearchQuery): SearchResults {
        if (query.isEmpty) {
            return SearchResults(results = emptyList(), indexStale = isIndexStale())
        }

        val candidates = dao.searchByTitle(query.normalizedText, CANDIDATE_LIMIT)
        val rows = if (candidates.isEmpty()) {
            // SQLite LIKE is case-insensitive for ASCII only; fall back to a
            // bounded in-memory pass for Unicode case folding.
            dao.getAllHeadlines(CANDIDATE_LIMIT).map { it.toRow() }
        } else {
            candidates.map { it.toRow() }
        }
        return SearchResults(
            results = OrgSearch.search(rows, query),
            indexStale = isIndexStale(),
        )
    }

    private suspend fun isIndexStale(): Boolean {
        val settings = try {
            settingsRepository.readFolderSettings()
        } catch (error: Exception) {
            return true
        }
        val rootId = settings.folderRootId?.takeUnless { it.isBlank() } ?: return true
        val manifest = try {
            FileStateStore(mirrorStore, rootId).load()
        } catch (error: Exception) {
            return true
        }
        val indexed = try {
            dao.getAllFiles().associateBy { it.relativePath }
        } catch (error: Exception) {
            return true
        }
        if (manifest.files.size != indexed.size) return true
        return manifest.files.values.any { tracked ->
            val cached = indexed[tracked.relativePath] ?: return@any true
            cached.sha256Hex != tracked.fingerprint.sha256Hex ||
                cached.sizeBytes != tracked.fingerprint.sizeBytes
        }
    }

    private companion object {
        const val CANDIDATE_LIMIT = 10_000
    }
}
