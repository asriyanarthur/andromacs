package com.example.andromacs.core.io.save

import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.ScanPath
import com.example.andromacs.core.io.mirror.FileState
import com.example.andromacs.core.io.mirror.FileStateUpdate
import com.example.andromacs.core.io.mirror.TrackedFile
import java.io.FileNotFoundException
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException

/** UI-facing save failure categories (S-005 FR-4, T-029). */
enum class SaveErrorCode {
    PERMISSION_DENIED,
    PROVIDER_ERROR,
    FILE_MISSING,

    /** External content diverged from the manifest; no write was performed. */
    CONFLICT,
}

/**
 * Details for T-030's conflict dialog.
 *
 * @property manifestFingerprint last fingerprint known to the app; `null` when
 *   the file is not tracked in the manifest (unknown local baseline)
 * @property externalFingerprint current fingerprint read from SAF
 */
data class SaveConflict(
    val relativePath: String,
    val manifestFingerprint: FileFingerprint?,
    val externalFingerprint: FileFingerprint,
)

data class SaveSuccess(
    val relativePath: String,
    val fingerprint: FileFingerprint,
    val revision: Long,
    /** Provider did not support atomic replace; direct write was used. */
    val usedFallback: Boolean,
)

sealed interface SaveOutcome {

    data class Saved(val result: SaveSuccess) : SaveOutcome

    data class Conflict(val conflict: SaveConflict) : SaveOutcome

    /**
     * @property mirrorWritten the new bytes already reached the private mirror
     *   (the recovery copy); the external file was not updated
     */
    data class Error(
        val code: SaveErrorCode,
        val message: String? = null,
        val mirrorWritten: Boolean = false,
    ) : SaveOutcome
}

/** Result of the external (SAF) write; lets the pipeline expose fallback usage. */
data class ExternalWriteResult(
    val usedFallback: Boolean,
)

/** Thrown by external-store adapters to map provider failures precisely. */
class SaveException(
    val code: SaveErrorCode,
    message: String? = null,
    cause: Throwable? = null,
) : Exception(message, cause)

/** Manifest adapter; the real implementation wraps `FileStateStore`. */
interface SaveStateStore {
    fun load(): FileState

    /** Upserts one file and returns the assigned revision metadata. */
    fun upsert(update: FileStateUpdate): TrackedFile
}

/** Private mirror adapter; the real implementation uses `MirrorStore.writeAtomically`. */
interface SaveMirror {
    fun write(relativePath: String, bytes: ByteArray)
}

/** External file adapter; the real implementation uses SAF/DocumentsContract. */
interface SaveExternalFile {
    /** Current SAF fingerprint, or `null` when the document is missing. */
    fun currentFingerprint(): FileFingerprint?

    /** Writes/replaces the external document, atomically when possible. */
    fun write(bytes: ByteArray): ExternalWriteResult
}

/**
 * Pure save pipeline (S-005 FR-2/FR-3/FR-5, T-029).
 *
 * Order:
 * 1. read the manifest entry and the current external fingerprint;
 * 2. missing external → [SaveOutcome.Error] `FILE_MISSING`;
 * 3. untracked or different content → [SaveOutcome.Conflict] and **no writes**;
 * 4. write the recovery copy atomically into the private mirror;
 * 5. write through the external adapter (atomic or fallback);
 * 6. on success bump the manifest/revision via [SaveStateStore.upsert]
 *    (`updateMetadata` is only for mtime-only syncs, not a content save).
 *
 * If step 5/6 fails the mirror copy stays (recoverable), the manifest stays at
 * the old revision and the outcome reports `mirrorWritten`. Cancellation is
 * never converted into a save error.
 */
class SavePipeline(
    private val stateStore: SaveStateStore,
    private val mirror: SaveMirror,
    private val external: SaveExternalFile,
    private val now: () -> Long = { System.currentTimeMillis() },
) {

    fun save(relativePath: String, bytes: ByteArray): SaveOutcome {
        val safePath = ScanPath.normalize(relativePath)
        if (safePath == null || safePath.isEmpty()) {
            return SaveOutcome.Error(
                code = SaveErrorCode.PROVIDER_ERROR,
                message = "Unsafe relative path: $relativePath",
            )
        }
        if (safePath != relativePath) {
            return SaveOutcome.Error(
                code = SaveErrorCode.PROVIDER_ERROR,
                message = "Path is not normalized: $relativePath",
            )
        }

        val state = try {
            stateStore.load()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            return errorOutcome(error, mirrorWritten = false)
        }

        val tracked = state[relativePath]

        val externalFingerprint = try {
            external.currentFingerprint()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            return errorOutcome(error, mirrorWritten = false)
        }

        if (externalFingerprint == null) {
            return SaveOutcome.Error(
                code = SaveErrorCode.FILE_MISSING,
                message = "External file is missing: $relativePath",
            )
        }

        if (tracked == null) {
            return SaveOutcome.Conflict(
                SaveConflict(
                    relativePath = relativePath,
                    manifestFingerprint = null,
                    externalFingerprint = externalFingerprint,
                ),
            )
        }

        if (!tracked.fingerprint.sameContent(externalFingerprint)) {
            return SaveOutcome.Conflict(
                SaveConflict(
                    relativePath = relativePath,
                    manifestFingerprint = tracked.fingerprint,
                    externalFingerprint = externalFingerprint,
                ),
            )
        }

        val newFingerprint = FileFingerprint.of(bytes)
        try {
            mirror.write(relativePath, bytes)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            return errorOutcome(error, mirrorWritten = false)
        }

        val externalWrite = try {
            external.write(bytes)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            return errorOutcome(error, mirrorWritten = true)
        }

        val recorded = try {
            stateStore.upsert(
                FileStateUpdate(
                    relativePath = relativePath,
                    fingerprint = newFingerprint,
                    syncedAtEpochMillis = now(),
                ),
            )
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            return errorOutcome(error, mirrorWritten = true)
        }

        return SaveOutcome.Saved(
            SaveSuccess(
                relativePath = relativePath,
                fingerprint = newFingerprint,
                revision = recorded.revision,
                usedFallback = externalWrite.usedFallback,
            ),
        )
    }

    private fun errorOutcome(error: Exception, mirrorWritten: Boolean): SaveOutcome.Error {
        val code = when (error) {
            is SaveException -> error.code
            is SecurityException -> SaveErrorCode.PERMISSION_DENIED
            is FileNotFoundException -> SaveErrorCode.FILE_MISSING
            is IOException -> SaveErrorCode.PROVIDER_ERROR
            else -> SaveErrorCode.PROVIDER_ERROR
        }
        return SaveOutcome.Error(
            code = code,
            message = error.message ?: error.javaClass.simpleName,
            mirrorWritten = mirrorWritten,
        )
    }
}
