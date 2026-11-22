package com.example.andromacs.core.database

import com.example.andromacs.feature.links.IdLinkRepository
import com.example.andromacs.feature.links.IdResolution
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Room-backed `id:` link resolution (S-009 §18 FR-ID3/FR-ID4, T-234).
 *
 * The DAO returns the rows with the given `orgId` already ordered by
 * (filePath, headlineIndex); the first one is the target — duplicates are
 * resolved deterministically, without a chooser. A blank id never matches
 * (the mapper stores missing/blank `:ID:` as `null`).
 *
 * The query runs on [ioDispatcher] (the Room cache is disk-backed); the
 * pattern is [RoomAgendaRepository], but the dispatcher hop lives here so
 * every caller is off the main thread by construction.
 */
class RoomIdLinkRepository(
    private val dao: IndexDao,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : IdLinkRepository {

    override suspend fun resolve(id: String): IdResolution = withContext(ioDispatcher) {
        if (id.isBlank()) return@withContext IdResolution.NotFound
        val row = dao.findByOrgId(id).firstOrNull() ?: return@withContext IdResolution.NotFound
        IdResolution.Found(filePath = row.filePath, startLine = row.startLine)
    }
}