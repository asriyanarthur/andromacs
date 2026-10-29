package com.example.andromacs.core.io.save

import com.example.andromacs.core.io.ConflictBackups
import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.ScanPath
import com.example.andromacs.core.io.conflictCopyName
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

/** User choice in T-030's conflict dialog. */
enum class ConflictResolution {
    USE_MINE,
    KEEP_THEIRS,
    SAVE_COPY,
}

/** Result of resolving a conflict (T-030). */
sealed interface ConflictOutcome {

    /** Mine was written; the external version is preserved at [recoveryPath]. */
    data class MineSaved(
        val result: SaveSuccess,
        val recoveryPath: String,
    ) : ConflictOutcome

    /** External bytes were loaded and the mirror/manifest were updated. */
    data class TheirsLoaded(
        val bytes: ByteArray,
        val fingerprint: FileFingerprint,
        val revision: Long,
    ) : ConflictOutcome

    /** Mine was saved next to the original as [fileName]; original untouched. */
    data class CopySaved(
        val fileName: String,
        val fingerprint: FileFingerprint,
    ) : ConflictOutcome

    /** External changed again between the dialog and the action. */
    data class ConflictAgain(val conflict: SaveConflict) : ConflictOutcome

    data class Error(
        val code: SaveErrorCode,
        val message: String? = null,
        val mirrorWritten: Boolean = false,
    ) : ConflictOutcome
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

    /** Current external bytes, or `null` when the document is missing (T-030). */
    fun readCurrentBytes(): ByteArray?

    /** Writes/replaces the external document, atomically when possible. */
    fun write(bytes: ByteArray): ExternalWriteResult

    /** Creates a new document at the target path (T-032). */
    fun create(bytes: ByteArray): ExternalWriteResult

    /** `true` when a sibling document with [fileName] already exists (T-030). */
    fun copyExists(fileName: String): Boolean

    /** Creates a sibling conflict copy; returns its actual file name. */
    fun createCopy(fileName: String, bytes: ByteArray): String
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

        when (decideSave(tracked, externalFingerprint)) {
            SaveDecision.EXTERNAL_DELETED -> return SaveOutcome.Error(
                code = SaveErrorCode.FILE_MISSING,
                message = "External file is missing: $relativePath",
            )

            SaveDecision.CONFLICT -> {
                val external = externalFingerprint
                    ?: return SaveOutcome.Error(
                        code = SaveErrorCode.FILE_MISSING,
                        message = "External file is missing: $relativePath",
                    )
                return SaveOutcome.Conflict(
                    SaveConflict(
                        relativePath = relativePath,
                        manifestFingerprint = tracked?.fingerprint,
                        externalFingerprint = external,
                    ),
                )
            }

            SaveDecision.NO_CONFLICT -> Unit
            // Unreachable: read failures return above before the decision.
            SaveDecision.SAVE_ERROR -> return SaveOutcome.Error(
                code = SaveErrorCode.PROVIDER_ERROR,
                message = "Cannot read manifest or external fingerprint",
            )
        }

        val newFingerprint = FileFingerprint.of(bytes)
        return writeMine(relativePath, bytes, newFingerprint)
    }

    /**
     * Checks the save precondition without writing anything (T-050).
     *
     * Mirrors the conflict checks in [save]; used to preflight both sides of a
     * refile before the first write.
     */
    fun preflight(relativePath: String): SavePreflight {
        if (!isSafePath(relativePath)) {
            return SavePreflight.Error(
                code = SaveErrorCode.PROVIDER_ERROR,
                message = "Unsafe relative path: $relativePath",
            )
        }
        val state = try {
            stateStore.load()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            return errorOutcome(error, mirrorWritten = false).toPreflight()
        }

        val tracked = state[relativePath]
        val externalFingerprint = try {
            external.currentFingerprint()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            return errorOutcome(error, mirrorWritten = false).toPreflight()
        }

        return when (decideSave(tracked, externalFingerprint)) {
            SaveDecision.EXTERNAL_DELETED -> SavePreflight.Error(
                code = SaveErrorCode.FILE_MISSING,
                message = "External file is missing: $relativePath",
            )

            SaveDecision.CONFLICT -> SavePreflight.Conflict(
                SaveConflict(
                    relativePath = relativePath,
                    manifestFingerprint = tracked?.fingerprint,
                    externalFingerprint = requireNotNull(externalFingerprint),
                ),
            )

            SaveDecision.NO_CONFLICT -> SavePreflight.Ready

            SaveDecision.SAVE_ERROR -> SavePreflight.Error(
                code = SaveErrorCode.PROVIDER_ERROR,
                message = "Cannot read manifest or external fingerprint",
            )
        }
    }

    private fun SaveOutcome.Error.toPreflight(): SavePreflight =
        SavePreflight.Error(code = code, message = message)

    /**
     * Creates a previously missing external document and records it in the
     * manifest (T-032 capture inbox).
     *
     * If the file appeared in the meantime, returns [SaveOutcome.Conflict] and
     * writes nothing; callers re-read and decide (capture appends to the latest
     * version through [resolve]).
     */
    fun create(relativePath: String, bytes: ByteArray): SaveOutcome {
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
        val externalFingerprint = try {
            external.currentFingerprint()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            return errorOutcome(error, mirrorWritten = false)
        }
        if (externalFingerprint != null) {
            return SaveOutcome.Conflict(
                SaveConflict(
                    relativePath = relativePath,
                    manifestFingerprint = state[relativePath]?.fingerprint,
                    externalFingerprint = externalFingerprint,
                ),
            )
        }

        return writeMine(
            relativePath = relativePath,
            bytes = bytes,
            fingerprint = FileFingerprint.of(bytes),
            create = true,
        )
    }

    /**
     * Resolves a T-030 conflict according to the user's explicit choice.
     *
     * - [ConflictResolution.USE_MINE] saves the external bytes into the
     *   reserved mirror backup directory **before** overwriting the external
     *   file, then performs a normal save;
     * - [ConflictResolution.KEEP_THEIRS] reloads the external bytes and updates
     *   the mirror/manifest to that external version (no external write);
     * - [ConflictResolution.SAVE_COPY] creates a sibling conflict copy and
     *   leaves the original untouched.
     */
    fun resolve(
        conflict: SaveConflict,
        resolution: ConflictResolution,
        bytes: ByteArray,
    ): ConflictOutcome {
        if (!isSafePath(conflict.relativePath)) {
            return ConflictOutcome.Error(
                code = SaveErrorCode.PROVIDER_ERROR,
                message = "Unsafe relative path: ${conflict.relativePath}",
            )
        }
        return when (resolution) {
            ConflictResolution.USE_MINE -> useMine(conflict, bytes)
            ConflictResolution.KEEP_THEIRS -> keepTheirs(conflict)
            ConflictResolution.SAVE_COPY -> saveCopy(conflict.relativePath, bytes)
        }
    }

    /**
     * Saves [bytes] as a conflict copy next to the original (T-030).
     *
     * Also used for FILE_MISSING recovery in the editor. The original is never
     * touched. If a generated name already exists, the next `-1`, `-2`… suffix
     * is tried; an existing copy is never overwritten.
     */
    fun saveCopy(relativePath: String, bytes: ByteArray): ConflictOutcome {
        if (!isSafePath(relativePath)) {
            return ConflictOutcome.Error(
                code = SaveErrorCode.PROVIDER_ERROR,
                message = "Unsafe relative path: $relativePath",
            )
        }
        val originalName = relativePath.substringAfterLast('/')
        val timestamp = now()
        var attempt = 0
        while (attempt < MAX_COPY_ATTEMPTS) {
            val candidate = conflictCopyName(originalName, timestamp, attempt)
            val exists = try {
                external.copyExists(candidate)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                return conflictError(error, mirrorWritten = false)
            }
            if (!exists) {
                val actualName = try {
                    external.createCopy(candidate, bytes)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (error: Exception) {
                    return conflictError(error, mirrorWritten = false)
                }
                return ConflictOutcome.CopySaved(
                    fileName = actualName,
                    fingerprint = FileFingerprint.of(bytes),
                )
            }
            attempt++
        }
        return ConflictOutcome.Error(
            code = SaveErrorCode.PROVIDER_ERROR,
            message = "Cannot choose a unique conflict copy name",
        )
    }

    private fun useMine(conflict: SaveConflict, bytes: ByteArray): ConflictOutcome {
        val currentFingerprint = try {
            external.currentFingerprint()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            return conflictError(error, mirrorWritten = false)
        } ?: return ConflictOutcome.Error(SaveErrorCode.FILE_MISSING)

        val externalBytes = try {
            external.readCurrentBytes()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            return conflictError(error, mirrorWritten = false)
        } ?: return ConflictOutcome.Error(SaveErrorCode.FILE_MISSING)

        val externalBytesFingerprint = FileFingerprint.of(externalBytes)
        if (!currentFingerprint.sameContent(conflict.externalFingerprint) ||
            !externalBytesFingerprint.sameContent(currentFingerprint)
        ) {
            return ConflictOutcome.ConflictAgain(
                SaveConflict(
                    relativePath = conflict.relativePath,
                    manifestFingerprint = conflict.manifestFingerprint,
                    externalFingerprint = externalBytesFingerprint,
                ),
            )
        }

        val recoveryPath = try {
            ConflictBackups.relativePath(conflict.relativePath, now())
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            return conflictError(error, mirrorWritten = false)
        }

        try {
            mirror.write(recoveryPath, externalBytes)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            return conflictError(error, mirrorWritten = false)
        }

        return when (val result = writeMine(conflict.relativePath, bytes, FileFingerprint.of(bytes))) {
            is SaveOutcome.Saved -> ConflictOutcome.MineSaved(result.result, recoveryPath)
            is SaveOutcome.Error -> ConflictOutcome.Error(
                code = result.code,
                message = result.message,
                mirrorWritten = result.mirrorWritten,
            )

            is SaveOutcome.Conflict -> ConflictOutcome.ConflictAgain(result.conflict)
        }
    }

    private fun keepTheirs(conflict: SaveConflict): ConflictOutcome {
        val externalBytes = try {
            external.readCurrentBytes()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            return conflictError(error, mirrorWritten = false)
        } ?: return ConflictOutcome.Error(SaveErrorCode.FILE_MISSING)

        val fingerprint = FileFingerprint.of(externalBytes)
        try {
            mirror.write(conflict.relativePath, externalBytes)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            return conflictError(error, mirrorWritten = false)
        }

        val recorded = try {
            stateStore.upsert(
                FileStateUpdate(
                    relativePath = conflict.relativePath,
                    fingerprint = fingerprint,
                    syncedAtEpochMillis = now(),
                ),
            )
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            return conflictError(error, mirrorWritten = true)
        }

        return ConflictOutcome.TheirsLoaded(
            bytes = externalBytes,
            fingerprint = fingerprint,
            revision = recorded.revision,
        )
    }

    private fun writeMine(
        relativePath: String,
        bytes: ByteArray,
        fingerprint: FileFingerprint,
        create: Boolean = false,
    ): SaveOutcome {
        try {
            mirror.write(relativePath, bytes)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            return errorOutcome(error, mirrorWritten = false)
        }

        val externalWrite = try {
            if (create) external.create(bytes) else external.write(bytes)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            return errorOutcome(error, mirrorWritten = true)
        }

        val recorded = try {
            stateStore.upsert(
                FileStateUpdate(
                    relativePath = relativePath,
                    fingerprint = fingerprint,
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
                fingerprint = fingerprint,
                revision = recorded.revision,
                usedFallback = externalWrite.usedFallback,
            ),
        )
    }

    private fun isSafePath(relativePath: String): Boolean {
        val safe = ScanPath.normalize(relativePath) ?: return false
        return safe == relativePath && safe.isNotEmpty()
    }

    private fun conflictError(error: Exception, mirrorWritten: Boolean): ConflictOutcome.Error {
        val code = when (error) {
            is SaveException -> error.code
            is SecurityException -> SaveErrorCode.PERMISSION_DENIED
            is FileNotFoundException -> SaveErrorCode.FILE_MISSING
            is IOException -> SaveErrorCode.PROVIDER_ERROR
            else -> SaveErrorCode.PROVIDER_ERROR
        }
        return ConflictOutcome.Error(
            code = code,
            message = error.message ?: error.javaClass.simpleName,
            mirrorWritten = mirrorWritten,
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

    private companion object {
        const val MAX_COPY_ATTEMPTS = 100
    }
}
