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
import com.example.andromacs.core.parser.IndexResult
import com.example.andromacs.core.parser.OrgDocumentReader
import com.example.andromacs.core.parser.OrgFileIndexRow
import com.example.andromacs.core.parser.OrgIndexDocumentReader
import com.example.andromacs.core.parser.OrgIndexFingerprintSource
import com.example.andromacs.core.parser.OrgIndexRows
import com.example.andromacs.core.parser.IndexMappingStats
import com.example.andromacs.core.parser.OrgIndexStore
import com.example.andromacs.core.parser.OrgIndexer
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Android wiring of the pure [OrgIndexer] (S-006 FR-2/FR-3, T-034).
 *
 * Input files/metadata come from the mirror manifest ([FileStateStore]);
 * documents are read from the mirror (never directly from SAF). The shared
 * application mirror mutex serializes indexing with sync/save. The Room DAO is
 * the persistent store; the indexer itself is fully JVM-tested.
 *
 * Not verified on a device (no SDK).
 */
class SafOrgIndexer(
    private val settingsRepository: FolderSettingsRepository,
    private val mirrorStore: MirrorStore,
    private val indexDao: IndexDao,
    private val statusStore: IndexStatusStore,
    private val mirrorMutex: Mutex,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val now: () -> Long = { System.currentTimeMillis() },
) {

    suspend fun index(): IndexResult = mirrorMutex.withLock {
        AppLog.measureSuspend(PERF_INDEX_PASS) {
            withContext(ioDispatcher) {
                indexLocked()
            }
        }
    }

    private suspend fun indexLocked(): IndexResult {
        val settings = try {
            settingsRepository.readFolderSettings()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            return failure(error.message ?: error.javaClass.simpleName)
        }

        val rootId = settings.folderRootId?.takeUnless { it.isBlank() }
            ?: return failure("Folder is not configured")

        // The TODO keyword set of the app (S-021 FR-9): the file's own
        // `#+TODO:` line wins over it (inside the reader).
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

        statusStore.publish(
            IndexStatus(running = true, total = files.size),
        )

        val cancellationContext = currentCoroutineContext()
        // T-131: accumulate per-file mapping stats for the pass summary.
        var passStats = IndexMappingStats()
        val indexer = OrgIndexer(
            store = RoomOrgIndexStore(indexDao),
            reader = OrgIndexDocumentReader { file ->
                val bytes = mirrorStore.read(rootId, file.relativePath)
                OrgDocumentReader.read(
                    input = ByteArrayInputStream(bytes),
                    path = file.relativePath,
                    keywords = keywords,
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
                    statusStore.publish(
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
                            ),
                        )
                    }
                },
            )
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            return failure(error.message ?: error.javaClass.simpleName)
        }

        AppLog.event(
            "perf.index.pass",
            attributes = mapOf(
                "files" to files.size.toString(),
                "indexed" to result.indexed.toString(),
                "skipped" to result.skipped.toString(),
                "headlines" to passStats.headlinesTotal.toString(),
                "with_date" to passStats.withPlannedDate.toString(),
                "null_date" to passStats.nullDateCount.toString(),
            ),
        )

        statusStore.publish(
            IndexStatus(
                running = false,
                processed = files.size,
                total = files.size,
                indexed = result.indexed,
                skipped = result.skipped,
                removed = result.removed,
                errors = result.errors.size,
                errorMessage = result.errors.firstOrNull()?.message,
                finishedAtMillis = now(),
            ),
        )
        return result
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

    private fun currentMirrorFile(rootId: String, relativePath: String): IndexFile? {        val file = File(mirrorStore.rootDir(rootId), relativePath)
        if (!file.isFile) return null
        val fingerprint = FileFingerprint.of(file.toPath())
        return IndexFile(
            relativePath = relativePath,
            sha256Hex = fingerprint.sha256Hex,
            sizeBytes = fingerprint.sizeBytes,
            mtimeMillis = fingerprint.lastModifiedEpochMillis,
        )
    }

    private fun failure(message: String): IndexResult {
        statusStore.publish(
            IndexStatus(
                running = false,
                errorMessage = message,
                finishedAtMillis = now(),
            ),
        )
        return IndexResult(errors = listOf(IndexError("", message)))
    }

    private companion object {
        const val PERF_INDEX_PASS = "perf.index.pass"
    }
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
