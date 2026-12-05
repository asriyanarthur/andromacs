package com.example.andromacs.core.index

import com.example.andromacs.core.database.IndexDao
import com.example.andromacs.core.database.toEntities
import com.example.andromacs.core.database.toRow
import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.mirror.FileStateStore
import com.example.andromacs.core.io.mirror.MirrorStore
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.parser.IndexFile
import com.example.andromacs.core.parser.IndexError
import com.example.andromacs.core.parser.IndexMappingStats
import com.example.andromacs.core.parser.IndexResult
import com.example.andromacs.core.parser.OrgDocumentReader
import com.example.andromacs.core.parser.OrgFileIndexRow
import com.example.andromacs.core.parser.OrgIndexDocument
import com.example.andromacs.core.parser.OrgIndexDocumentReader
import com.example.andromacs.core.parser.OrgIndexFingerprintSource
import com.example.andromacs.core.parser.OrgIndexRows
import com.example.andromacs.core.parser.OrgIndexStore
import com.example.andromacs.core.parser.OrgIndexer
import com.example.andromacs.core.parser.OrgTodoKeywords
import com.example.andromacs.core.parser.TodoKeywordSpec
import com.example.andromacs.core.settings.FolderSettingsRepository
import java.io.ByteArrayInputStream
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext

/**
 * Android wiring of the pure [OrgIndexer] (S-006 FR-2/FR-3, T-034).
 *
 * Input files/metadata come from the mirror manifest ([FileStateStore]);
 * documents are read from the mirror (never directly from SAF). The Room DAO is
 * the persistent store; the indexer itself is fully JVM-tested.
 *
 * This class is the pass **body** only (S-025 FR-2/FR-4): execution, the shared
 * mirror mutex, coalescing and the publication of [IndexStatus] belong to
 * [IndexCoordinator]. Progress is reported through the `onStatus` callback the
 * coordinator supplies.
 *
 * Not verified on a device (no SDK).
 */
class SafOrgIndexer(
    private val settingsRepository: FolderSettingsRepository,
    private val mirrorStore: MirrorStore,
    private val indexDao: IndexDao,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val now: () -> Long = { System.currentTimeMillis() },
) : IndexPassRunner {

    override suspend fun run(onStatus: (IndexStatus) -> Unit): IndexPassReport =
        withContext(ioDispatcher) {
            indexPass(onStatus)
        }

    /**
     * Convenience entry for tests/diagnostics: the pass result without a
     * coordinator (no status publication, no coalescing, no mutex).
     */
    suspend fun index(): IndexResult = run {}.result

    private suspend fun indexPass(onStatus: (IndexStatus) -> Unit): IndexPassReport {
        val settings = try {
            settingsRepository.readFolderSettings()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            return failure(error.message ?: error.javaClass.simpleName)
        }

        val rootId = settings.folderRootId?.takeUnless { it.isBlank() }
            ?: return failure("Folder is not configured")

        // The TODO keyword fallback of the app (S-021 FR-9 ред. M50, T-232):
        // each file's own `#+TODO:` directive wins over it; the effective set
        // is resolved per file below and drives the per-row done flag.
        val keywords = TodoKeywordSpec.fromTextOrDefault(settings.todoKeywords)

        val manifest = try {
            FileStateStore(mirrorStore, rootId).load()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            return failure(error.message ?: error.javaClass.simpleName)
        }

        val files = manifest.files.values.map { tracked ->
            IndexFile(
                relativePath = tracked.relativePath,
                sha256Hex = tracked.fingerprint.sha256Hex,
                sizeBytes = tracked.fingerprint.sizeBytes,
                mtimeMillis = tracked.fingerprint.lastModifiedEpochMillis,
            )
        }

        onStatus(IndexStatus(running = true, total = files.size))

        val cancellationContext = currentCoroutineContext()
        // T-131: accumulate per-file mapping stats for the pass summary.
        var passStats = IndexMappingStats()
        val indexer = OrgIndexer(
            store = RoomOrgIndexStore(indexDao),
            reader = OrgIndexDocumentReader { file ->
                val bytes = mirrorStore.read(rootId, file.relativePath)
                // T-232 (S-021 FR-9): the effective set of THIS file — its own
                // `#+TODO:` directive, else the configured fallback — decides
                // the per-row done flag; the reader parses with the same set.
                val effective = OrgTodoKeywords.effectiveSet(
                    text = String(bytes, Charsets.UTF_8),
                    configured = keywords,
                )
                OrgIndexDocument(
                    document = OrgDocumentReader.read(
                        input = ByteArrayInputStream(bytes),
                        path = file.relativePath,
                        keywords = effective,
                    ),
                    keywords = effective,
                )
            },
            currentFingerprint = OrgIndexFingerprintSource { relativePath ->
                currentMirrorFile(rootId, relativePath)
            },
            now = now,
        )

        val result = try {
            indexer.index(
                files = files,
                onProgress = { progress ->
                    onStatus(
                        IndexStatus(
                            running = true,
                            processed = progress.processed,
                            total = progress.total,
                        ),
                    )
                },
                isCancelled = { !cancellationContext.isActive },
                onFileIndexed = { rows ->
                    passStats = passStats.merge(rows.stats)
                    if (rows.stats.headlinesTotal > 0) {
                        AppLog.event(
                            "perf.index.file",
                            attributes = mapOf(
                                "file" to rows.file.relativePath,
                                "headlines" to rows.stats.headlinesTotal.toString(),
                                "with_date" to rows.stats.withPlannedDate.toString(),
                                "scheduled" to rows.stats.withScheduled.toString(),
                                "deadline" to rows.stats.withDeadline.toString(),
                                "body_date" to rows.stats.withBodyDate.toString(),
                            ),
                        )
                    }
                },
            )
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            return failure(error.message ?: error.javaClass.simpleName, files.size)
        }

        return IndexPassReport(
            result = result,
            files = files.size,
            headlines = passStats.headlinesTotal,
            withDate = passStats.withPlannedDate,
            nullDate = passStats.nullDateCount,
            finishedAtMillis = now(),
        )
    }

    /**
     * Drops the cached index rows (S-021 FR-10).
     *
     * The index is derived data (ADR-0004): after a change of the TODO keyword
     * set the stored keywords are stale, so the next pass rebuilds them.
     */
    suspend fun reset() {
        indexDao.clear()
    }

    private fun currentMirrorFile(rootId: String, relativePath: String): IndexFile? {
        val file = File(mirrorStore.rootDir(rootId), relativePath)
        if (!file.isFile) return null
        val fingerprint = FileFingerprint.of(file.toPath())
        return IndexFile(
            relativePath = relativePath,
            sha256Hex = fingerprint.sha256Hex,
            sizeBytes = fingerprint.sizeBytes,
            mtimeMillis = fingerprint.lastModifiedEpochMillis,
        )
    }

    private fun failure(message: String, files: Int = 0): IndexPassReport = IndexPassReport(
        result = IndexResult(errors = listOf(IndexError("", message))),
        files = files,
        finishedAtMillis = now(),
    )
}

/** Room-backed [OrgIndexStore]; the DAO transaction is `replaceFile`. */
private class RoomOrgIndexStore(
    private val dao: IndexDao,
) : OrgIndexStore {

    override fun getFile(relativePath: String): OrgFileIndexRow? =
        runBlocking { dao.getFile(relativePath) }?.toRow()

    override fun listFiles(): List<OrgFileIndexRow> =
        runBlocking { dao.getAllFiles() }.map { it.toRow() }

    override fun replaceFile(rows: OrgIndexRows) {
        val entities = rows.toEntities()
        runBlocking { dao.replaceFile(entities.file, entities.headlines) }
    }

    override fun deleteFile(relativePath: String) {
        runBlocking { dao.deleteFile(relativePath) }
    }
}
