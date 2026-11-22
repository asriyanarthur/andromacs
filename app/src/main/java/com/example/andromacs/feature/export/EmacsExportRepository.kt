package com.example.andromacs.feature.export

import android.content.Context
import android.net.Uri
import com.example.andromacs.core.emacs.EmacsExportPath
import com.example.andromacs.core.emacs.EmacsExportRun
import com.example.andromacs.core.emacs.EmacsExportSource
import com.example.andromacs.core.emacs.ExportRunParams
import com.example.andromacs.core.io.mirror.EmacsExportTemps
import com.example.andromacs.core.io.mirror.MirrorStore
import com.example.andromacs.core.settings.FolderSettingsRepository
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Outcome of preparing and running one Emacs export (T-096, ADR-0023 §3). */
sealed interface EmacsExportOutcome {

    /** The engine wrote the temp file; [outputPath] is inside `.exports/`. */
    data class Exported(val outputPath: String) : EmacsExportOutcome

    /** No folder/root is configured — there is no mirror to export from. */
    data object NoFolder : EmacsExportOutcome

    /** Engine disabled/unavailable (FR-7, ADR-0005). */
    data object Unavailable : EmacsExportOutcome

    /** Engine did not answer in time (FR-9). */
    data object Timeout : EmacsExportOutcome

    /** Engine/protocol failure; [reason] is the wire message (FR-9). */
    data class Failed(val reason: String) : EmacsExportOutcome
}

/**
 * Export temp-file lifecycle over the mirror (T-096, S-016 US-23/FR-11).
 *
 * The app generates the unique `.exports/` path, the engine writes ONLY that
 * new file (ADR-0023 §3), and the app reads/copies/deletes it. No save
 * pipeline is involved: the source `.org` is never modified, so there is no
 * revision/CAS/conflict path here.
 */
interface EmacsExportRepository {

    /** Runs `export/run` for [relativePath] as [format] (`html`/`txt`). */
    suspend fun export(relativePath: String, format: String): EmacsExportOutcome

    /** Current bytes of an export temp file; `null` when absent/unreadable. */
    suspend fun readExport(outputPath: String): ByteArray?

    /** Best-effort deletion of an export temp file (after handoff/cancel). */
    suspend fun deleteExport(outputPath: String)

    /**
     * Copies the temp file into the SAF document [uri] the user created
     * (`ACTION_CREATE_DOCUMENT`); `true` on success. No new permissions are
     * needed — the URI carries the grant (ADR-0010/0002).
     */
    suspend fun copyToDocument(outputPath: String, uri: Uri): Boolean
}

/**
 * Mirror-backed [EmacsExportRepository] (T-096).
 *
 * Every method runs on [ioDispatcher]; the `.exports/` directory is created
 * on demand (the bridge refuses a missing directory — the app owns it).
 * On any engine failure/timeout the generated temp path is deleted
 * best-effort: the engine may have written the file before the timeout.
 */
class MirrorEmacsExportRepository(
    context: Context,
    private val settingsRepository: FolderSettingsRepository,
    private val mirrorStore: MirrorStore,
    private val source: EmacsExportSource,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : EmacsExportRepository {

    private val appContext = context.applicationContext

    override suspend fun export(relativePath: String, format: String): EmacsExportOutcome =
        withContext(ioDispatcher) {
            val rootId = rootId() ?: return@withContext EmacsExportOutcome.NoFolder
            if (!EmacsExportPath.isSupportedFormat(format)) {
                return@withContext EmacsExportOutcome.Failed("unsupported format: $format")
            }
            try {
                mirrorStore.ensureDir(rootId, EmacsExportTemps.DIRECTORY)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                return@withContext EmacsExportOutcome.Failed(
                    error.message ?: "cannot create ${EmacsExportTemps.DIRECTORY}/",
                )
            }
            val outputPath = EmacsExportPath.newPath(format, UUID.randomUUID().toString())
            when (val result = source.export(ExportRunParams(relativePath, format, outputPath))) {
                // The app owns the path (ADR-0023 §3): the bridge echoes it
                // back, but we keep the one we generated — never a path the
                // engine might have chosen.
                is EmacsExportRun.Exported -> EmacsExportOutcome.Exported(outputPath)

                EmacsExportRun.Unavailable -> {
                    deleteQuietly(rootId, outputPath)
                    EmacsExportOutcome.Unavailable
                }

                EmacsExportRun.Timeout -> {
                    deleteQuietly(rootId, outputPath)
                    EmacsExportOutcome.Timeout
                }

                is EmacsExportRun.Failed -> {
                    deleteQuietly(rootId, outputPath)
                    EmacsExportOutcome.Failed(result.reason)
                }
            }
        }

    override suspend fun readExport(outputPath: String): ByteArray? =
        withContext(ioDispatcher) {
            if (!EmacsExportPath.isInsideExports(outputPath)) return@withContext null
            val rootId = rootId() ?: return@withContext null
            try {
                mirrorStore.read(rootId, outputPath)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                null
            }
        }

    override suspend fun deleteExport(outputPath: String) {
        withContext(ioDispatcher) {
            if (!EmacsExportPath.isInsideExports(outputPath)) return@withContext
            val rootId = rootId() ?: return@withContext
            deleteQuietly(rootId, outputPath)
        }
    }

    override suspend fun copyToDocument(outputPath: String, uri: Uri): Boolean =
        withContext(ioDispatcher) {
            val bytes = readExport(outputPath) ?: return@withContext false
            try {
                appContext.contentResolver.openOutputStream(uri)?.use { output ->
                    output.write(bytes)
                    output.flush()
                } ?: return@withContext false
                true
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                false
            }
        }

    private suspend fun rootId(): String? = try {
        settingsRepository.readFolderSettings().folderRootId?.takeUnless { it.isBlank() }
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (_: Exception) {
        null
    }

    private fun deleteQuietly(rootId: String, outputPath: String) {
        try {
            mirrorStore.deletePath(rootId, outputPath)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            // Leftovers are removed by the app-start cleanup (T-096).
        }
    }
}
