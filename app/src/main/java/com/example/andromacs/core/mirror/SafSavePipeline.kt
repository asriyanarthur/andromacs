package com.example.andromacs.core.mirror

import android.content.Context
import android.net.Uri
import com.example.andromacs.core.editor.CaptureFormat
import com.example.andromacs.core.editor.RefilePlanFormat
import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.mirror.FileStateStore
import com.example.andromacs.core.io.mirror.FileStateUpdate
import com.example.andromacs.core.io.mirror.MirrorStore
import com.example.andromacs.core.io.mirror.TrackedFile
import com.example.andromacs.core.io.save.CaptureOutcome
import com.example.andromacs.core.io.save.CapturePipeline
import com.example.andromacs.core.io.save.ConflictOutcome
import com.example.andromacs.core.io.save.ConflictResolution
import com.example.andromacs.core.io.save.RefileCommit
import com.example.andromacs.core.io.save.RefileCommitOutcome
import com.example.andromacs.core.io.save.RefileSaveTarget
import com.example.andromacs.core.io.save.SaveConflict
import com.example.andromacs.core.io.save.SaveErrorCode
import com.example.andromacs.core.io.save.SaveExternalFile
import com.example.andromacs.core.io.save.SaveMirror
import com.example.andromacs.core.io.save.SaveOutcome
import com.example.andromacs.core.io.save.SavePipeline
import com.example.andromacs.core.io.save.SavePreflight
import com.example.andromacs.core.io.save.SaveStateStore
import com.example.andromacs.core.settings.FolderSettingsRepository
import com.example.andromacs.core.editor.RenderedCapture
import com.example.andromacs.feature.capture.CaptureRepository
import com.example.andromacs.feature.capture.CaptureTemplateWriter
import com.example.andromacs.feature.capture.EmacsCaptureTarget
import com.example.andromacs.feature.capture.EmacsCaptureWriter
import com.example.andromacs.feature.editor.EditorSaveRepository
import com.example.andromacs.feature.refile.EmacsRefileFileState
import com.example.andromacs.feature.refile.EmacsRefileWriteRequest
import com.example.andromacs.feature.refile.EmacsRefileWriter
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Android wiring of the pure [SavePipeline] (S-005 FR-2…FR-5, T-029/T-030).
 *
 * Runs on [Dispatchers.IO] and takes the **shared mirror mutex** also used by
 * [SafMirrorSyncEngine], so a save cannot race a background/foreground sync.
 * The manifest is a [FileStateStore] adapter; the external file is
 * [SafExternalFile] over DocumentsContract. Not verified on a device (no SDK).
 */
class SafSavePipeline(
    context: Context,
    private val settingsRepository: FolderSettingsRepository,
    private val mirrorStore: MirrorStore,
    private val mirrorMutex: Mutex,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val onIndexInvalidated: () -> Unit = {},
    /** Engine notification after a successful mirror write (T-049). */
    private val onMirrorChanged: suspend (rootId: String, relativePath: String) -> Unit =
        { _, _ -> },
) : EditorSaveRepository, CaptureRepository, CaptureTemplateWriter, EmacsCaptureWriter,
    EmacsRefileWriter {

    private val appContext = context.applicationContext

    override suspend fun save(relativePath: String, bytes: ByteArray): SaveOutcome =
        mirrorMutex.withLock {
            withContext(ioDispatcher) {
                when (val prepared = prepare(relativePath)) {
                    is Prepared.Ready -> {
                        val outcome = prepared.pipeline.save(relativePath, bytes)
                        if (outcome is SaveOutcome.Saved) {
                            notifyIndexInvalidated()
                            notifyMirrorChanged(prepared.rootId, relativePath)
                        }
                        outcome
                    }
                    is Prepared.Failure -> SaveOutcome.Error(prepared.code, prepared.message)
                }
            }
        }

    override suspend fun resolve(
        conflict: SaveConflict,
        resolution: ConflictResolution,
        bytes: ByteArray,
    ): ConflictOutcome = mirrorMutex.withLock {
        withContext(ioDispatcher) {
            when (val prepared = prepare(conflict.relativePath)) {
                is Prepared.Ready -> {
                    val outcome = prepared.pipeline.resolve(conflict, resolution, bytes)
                    if (outcome is ConflictOutcome.MineSaved ||
                        outcome is ConflictOutcome.TheirsLoaded ||
                        outcome is ConflictOutcome.CopySaved
                    ) {
                        notifyIndexInvalidated()
                        notifyMirrorChanged(prepared.rootId, conflict.relativePath)
                    }
                    outcome
                }
                is Prepared.Failure -> ConflictOutcome.Error(prepared.code, prepared.message)
            }
        }
    }

    override suspend fun saveCopy(relativePath: String, bytes: ByteArray): ConflictOutcome =
        mirrorMutex.withLock {
            withContext(ioDispatcher) {
                when (val prepared = prepare(relativePath)) {
                    is Prepared.Ready -> {
                        val outcome = prepared.pipeline.saveCopy(relativePath, bytes)
                        if (outcome is ConflictOutcome.CopySaved) {
                            notifyIndexInvalidated()
                            notifyMirrorChanged(prepared.rootId, relativePath)
                        }
                        outcome
                    }
                    is Prepared.Failure -> ConflictOutcome.Error(prepared.code, prepared.message)
                }
            }
        }

    override suspend fun capture(
        note: String,
        timestampEpochMillis: Long,
    ): CaptureOutcome = mirrorMutex.withLock {
        withContext(ioDispatcher) {
            when (val prepared = prepare(CaptureFormat.INBOX_RELATIVE_PATH)) {
                is Prepared.Ready -> {
                    val capturePipeline = CapturePipeline(
                        savePipeline = prepared.pipeline,
                        external = prepared.external,
                        append = { existing, text, timestamp ->
                            CaptureFormat.append(existing, text, timestamp)
                        },
                    )
                    capturePipeline.capture(
                        relativePath = CaptureFormat.INBOX_RELATIVE_PATH,
                        note = note,
                        timestampEpochMillis = timestampEpochMillis,
                    ).also { outcome ->
                        if (outcome is CaptureOutcome.Created || outcome is CaptureOutcome.Appended) {
                            notifyIndexInvalidated()
                            notifyMirrorChanged(
                                prepared.rootId,
                                CaptureFormat.INBOX_RELATIVE_PATH,
                            )
                        }
                    }
                }

                is Prepared.Failure -> CaptureOutcome.Error(prepared.code, prepared.message)
            }
        }
    }

    /**
     * Appends a rendered template entry (T-054). Custom templates require an
     * existing target file; the built-in inbox may be created like capture-lite.
     */
    override suspend fun captureTemplate(
        targetPath: String,
        rendered: RenderedCapture,
        timestampEpochMillis: Long,
    ): CaptureOutcome = mirrorMutex.withLock {
        withContext(ioDispatcher) {
            when (val prepared = prepare(targetPath)) {
                is Prepared.Ready -> {
                    val capturePipeline = CapturePipeline(
                        savePipeline = prepared.pipeline,
                        external = prepared.external,
                        append = { existing, _, _ ->
                            CaptureFormat.appendEntry(
                                existingBytes = existing,
                                heading = rendered.headline,
                                body = rendered.body,
                            )
                        },
                        createIfMissing = targetPath == CaptureFormat.INBOX_RELATIVE_PATH,
                    )
                    capturePipeline.capture(
                        relativePath = targetPath,
                        note = rendered.headline,
                        timestampEpochMillis = timestampEpochMillis,
                    ).also { outcome ->
                        if (outcome is CaptureOutcome.Created || outcome is CaptureOutcome.Appended) {
                            notifyIndexInvalidated()
                            notifyMirrorChanged(prepared.rootId, targetPath)
                        }
                    }
                }

                is Prepared.Failure -> CaptureOutcome.Error(prepared.code, prepared.message)
            }
        }
    }

    /**
     * Manifest revision/hash of a capture target (T-094): the CAS baseline the
     * app sends to `capture/render`. `null` when the file is not tracked (the
     * mirror has not synced it yet). Read under the shared mirror mutex.
     */
    override suspend fun targetState(relativePath: String): EmacsCaptureTarget? =
        mirrorMutex.withLock {
            withContext(ioDispatcher) {
                val rootId = try {
                    settingsRepository.readFolderSettings().folderRootId?.takeUnless { it.isBlank() }
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Exception) {
                    null
                } ?: return@withContext null
                val tracked = FileStateStore(mirrorStore, rootId).load()[relativePath]
                    ?: return@withContext null
                EmacsCaptureTarget(
                    revision = tracked.revision,
                    hash = tracked.fingerprint.sha256Hex,
                )
            }
        }

    /**
     * Applies an Emacs `capture/render` proposal (T-094, ADR-0023): inserts the
     * rendered fragment at the engine-computed line through the save pipeline.
     *
     * Double barrier (ADR-0023 §2): the bridge already did compare-and-swap at
     * render time; here, under the mirror mutex, the baseline is re-checked
     * against the manifest AND the current external bytes before inserting. A
     * stale baseline returns [SaveErrorCode.CONFLICT] and writes nothing, so the
     * UI marks the preview stale and offers a re-render (S-016 §8). On a clean
     * baseline the normal save runs (recovery copy, revision bump, conflict
     * detection); the engine itself never writes the file.
     */
    override suspend fun captureEmacs(
        targetPath: String,
        insert: String,
        line: Int,
        expectedRevision: Long,
        expectedHash: String,
    ): CaptureOutcome = mirrorMutex.withLock {
        withContext(ioDispatcher) {
            if (insert.isBlank()) {
                return@withContext CaptureOutcome.Error(
                    SaveErrorCode.PROVIDER_ERROR,
                    "Capture fragment is blank",
                )
            }
            when (val prepared = prepare(targetPath)) {
                is Prepared.Failure -> CaptureOutcome.Error(prepared.code, prepared.message)
                is Prepared.Ready -> {
                    val tracked = FileStateStore(mirrorStore, prepared.rootId).load()[targetPath]
                    val existing = try {
                        prepared.external.readCurrentBytes()
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (error: Exception) {
                        return@withContext CaptureOutcome.Error(
                            SaveErrorCode.PROVIDER_ERROR,
                            error.message,
                        )
                    }
                    if (existing == null) {
                        return@withContext CaptureOutcome.Error(
                            SaveErrorCode.FILE_MISSING,
                            "Capture target does not exist: $targetPath",
                        )
                    }
                    if (EmacsCaptureCas.isStale(tracked, expectedRevision, expectedHash, existing)) {
                        return@withContext CaptureOutcome.Error(
                            SaveErrorCode.CONFLICT,
                            "Capture preview is stale: $targetPath",
                        )
                    }
                    val bytes = CaptureFormat.insertAtLine(existing, line, insert)
                    when (val saved = prepared.pipeline.save(targetPath, bytes)) {
                        is SaveOutcome.Saved -> {
                            notifyIndexInvalidated()
                            notifyMirrorChanged(prepared.rootId, targetPath)
                            CaptureOutcome.Appended(saved.result)
                        }

                        is SaveOutcome.Conflict -> CaptureOutcome.Error(
                            SaveErrorCode.CONFLICT,
                            "Capture target changed: $targetPath",
                        )

                        is SaveOutcome.Error -> CaptureOutcome.Error(saved.code, saved.message)
                    }
                }
            }
        }
    }

    /**
     * Two-file refile commit (T-050): preflights both files, writes the source
     * then the target and rolls the source back when the target fails. Holds
     * the shared mirror mutex around both writes so a sync cannot interleave.
     */
    suspend fun refile(
        sourcePath: String,
        sourceBytes: ByteArray,
        targetPath: String,
        targetBytes: ByteArray,
        originalSourceBytes: ByteArray,
    ): RefileCommitOutcome = mirrorMutex.withLock {
        withContext(ioDispatcher) {
            refileLocked(sourcePath, sourceBytes, targetPath, targetBytes, originalSourceBytes)
        }
    }

    /** Manifest revision/hash of a refile file (T-095); `null` when untracked. */
    override suspend fun fileState(relativePath: String): EmacsRefileFileState? =
        targetState(relativePath)?.let { EmacsRefileFileState(it.revision, it.hash) }

    /** Current mirror bytes of a refile file (T-095 preview); `null` if absent. */
    override suspend fun readMirrorFile(relativePath: String): ByteArray? =
        mirrorMutex.withLock {
            withContext(ioDispatcher) {
                val rootId = try {
                    settingsRepository.readFolderSettings().folderRootId?.takeUnless { it.isBlank() }
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Exception) {
                    null
                } ?: return@withContext null
                try {
                    mirrorStore.read(rootId, relativePath)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Exception) {
                    null
                }
            }
        }

    /**
     * Applies an Emacs `refile/plan` proposal (T-095, ADR-0023) through the
     * existing two-file [refile] commit.
     *
     * Double barrier (ADR-0023 §2): the bridge already compare-and-swapped both
     * files at plan time; here, under the mirror mutex, BOTH baselines are
     * re-checked against the manifest AND the current external bytes. A stale
     * baseline returns [RefileCommitOutcome.Rejected] (conflict) and writes
     * nothing, so the UI marks the preview stale and offers a re-plan (S-016
     * §8). On a clean baseline the new bytes of both files are computed by the
     * pure [RefilePlanFormat] and committed with the standard preflight/rollback
     * ([RefileCommit]); the engine itself never writes either file.
     */
    override suspend fun refileEmacs(request: EmacsRefileWriteRequest): RefileCommitOutcome =
        mirrorMutex.withLock {
            withContext(ioDispatcher) {
                if (request.sourcePath == request.targetPath) {
                    return@withContext RefileCommitOutcome.Rejected(
                        relativePath = request.sourcePath,
                        reason = SavePreflight.Error(
                            SaveErrorCode.PROVIDER_ERROR,
                            "Emacs refile does not support same-file moves; use the native refile",
                        ),
                    )
                }
                val sourcePrepared = prepare(request.sourcePath)
                val targetPrepared = prepare(request.targetPath)
                if (sourcePrepared is Prepared.Failure) {
                    return@withContext RefileCommitOutcome.Rejected(
                        relativePath = request.sourcePath,
                        reason = SavePreflight.Error(sourcePrepared.code, sourcePrepared.message),
                    )
                }
                if (targetPrepared is Prepared.Failure) {
                    return@withContext RefileCommitOutcome.Rejected(
                        relativePath = request.targetPath,
                        reason = SavePreflight.Error(targetPrepared.code, targetPrepared.message),
                    )
                }
                val sourceReady = sourcePrepared as Prepared.Ready
                val targetReady = targetPrepared as Prepared.Ready
                val manifest = FileStateStore(mirrorStore, sourceReady.rootId).load()
                val sourceExisting = readExternal(sourceReady.external)
                    ?: return@withContext missingRefile(request.sourcePath)
                val targetExisting = readExternal(targetReady.external)
                    ?: return@withContext missingRefile(request.targetPath)
                val sourceTracked = manifest[request.sourcePath]
                if (EmacsCaptureCas.isStale(
                        sourceTracked, request.sourceRevision, request.sourceHash, sourceExisting,
                    )
                ) {
                    return@withContext staleRefile(request.sourcePath, sourceTracked, sourceExisting)
                }
                val targetTracked = manifest[request.targetPath]
                if (EmacsCaptureCas.isStale(
                        targetTracked, request.targetRevision, request.targetHash, targetExisting,
                    )
                ) {
                    return@withContext staleRefile(request.targetPath, targetTracked, targetExisting)
                }
                val applied = try {
                    RefilePlanFormat.apply(
                        sourceBytes = sourceExisting,
                        targetBytes = targetExisting,
                        rangeStart = request.rangeStart,
                        rangeEnd = request.rangeEnd,
                        targetLine = request.targetLine,
                        text = request.text,
                    )
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (error: IllegalArgumentException) {
                    return@withContext RefileCommitOutcome.Rejected(
                        relativePath = request.sourcePath,
                        reason = SavePreflight.Error(SaveErrorCode.PROVIDER_ERROR, error.message),
                    )
                }
                refileLocked(
                    sourcePath = request.sourcePath,
                    sourceBytes = applied.source,
                    targetPath = request.targetPath,
                    targetBytes = applied.target,
                    originalSourceBytes = sourceExisting,
                )
            }
        }

    private fun missingRefile(relativePath: String): RefileCommitOutcome.Rejected =
        RefileCommitOutcome.Rejected(
            relativePath = relativePath,
            reason = SavePreflight.Error(SaveErrorCode.FILE_MISSING, "Refile file does not exist: $relativePath"),
        )

    private fun staleRefile(
        relativePath: String,
        tracked: TrackedFile?,
        existing: ByteArray,
    ): RefileCommitOutcome.Rejected = RefileCommitOutcome.Rejected(
        relativePath = relativePath,
        reason = SavePreflight.Conflict(
            SaveConflict(
                relativePath = relativePath,
                manifestFingerprint = tracked?.fingerprint,
                externalFingerprint = FileFingerprint.of(existing),
            ),
        ),
    )

    private fun readExternal(external: SaveExternalFile): ByteArray? = try {
        external.readCurrentBytes()
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (_: Exception) {
        null
    }

    /** The two-file commit body; the caller holds the mirror mutex (T-050/T-095). */
    private suspend fun refileLocked(
        sourcePath: String,
        sourceBytes: ByteArray,
        targetPath: String,
        targetBytes: ByteArray,
        originalSourceBytes: ByteArray,
    ): RefileCommitOutcome {
        val sourcePrepared = prepare(sourcePath)
        val targetPrepared = prepare(targetPath)
        if (sourcePrepared is Prepared.Failure) {
            return RefileCommitOutcome.Rejected(
                relativePath = sourcePath,
                reason = SavePreflight.Error(sourcePrepared.code, sourcePrepared.message),
            )
        }
        if (targetPrepared is Prepared.Failure) {
            return RefileCommitOutcome.Rejected(
                relativePath = targetPath,
                reason = SavePreflight.Error(targetPrepared.code, targetPrepared.message),
            )
        }
        val sourceReady = sourcePrepared as Prepared.Ready
        val targetReady = targetPrepared as Prepared.Ready

        val outcome = RefileCommit(
            source = saveTarget(sourcePath, sourceReady.pipeline),
            target = saveTarget(targetPath, targetReady.pipeline),
        ).commit(
            sourceBytes = sourceBytes,
            targetBytes = targetBytes,
            originalSourceBytes = originalSourceBytes,
        )

        when (outcome) {
            is RefileCommitOutcome.Committed -> {
                notifyIndexInvalidated()
                notifyMirrorChanged(sourceReady.rootId, sourcePath)
                notifyMirrorChanged(targetReady.rootId, targetPath)
            }

            is RefileCommitOutcome.Partial -> if (outcome.rolledBack) {
                notifyIndexInvalidated()
                notifyMirrorChanged(sourceReady.rootId, sourcePath)
            }

            is RefileCommitOutcome.Rejected -> Unit
        }
        return outcome
    }

    private fun saveTarget(relativePath: String, pipeline: SavePipeline): RefileSaveTarget =
        object : RefileSaveTarget {
            override val relativePath: String = relativePath

            override fun preflight(): SavePreflight = pipeline.preflight(relativePath)

            override fun save(bytes: ByteArray): SaveOutcome = pipeline.save(relativePath, bytes)
        }

    private suspend fun prepare(relativePath: String): Prepared {
        val settings = try {
            settingsRepository.readFolderSettings()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            return Prepared.Failure(SaveErrorCode.PROVIDER_ERROR, error.message)
        }

        val rootId = settings.folderRootId?.takeUnless { it.isBlank() }
        val folderUri = settings.folderUri
        if (rootId == null || folderUri == null) {
            return Prepared.Failure(SaveErrorCode.PROVIDER_ERROR, "Folder is not configured")
        }

        val treeUri = try {
            Uri.parse(folderUri)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            return Prepared.Failure(SaveErrorCode.PROVIDER_ERROR, error.message)
        }

        val stateStore = FileStateStore(mirrorStore, rootId)
        val external = SafExternalFile(appContext, treeUri, relativePath)
        val pipeline = SavePipeline(
            stateStore = object : SaveStateStore {
                override fun load() = stateStore.load()

                override fun upsert(update: FileStateUpdate) =
                    stateStore.upsert(listOf(update)).files[update.relativePath]
                        ?: throw IOException("Manifest did not record ${update.relativePath}")
            },
            mirror = object : SaveMirror {
                override fun write(relativePath: String, bytes: ByteArray) {
                    mirrorStore.writeAtomically(rootId, relativePath, bytes)
                }
            },
            external = external,
        )
        return Prepared.Ready(rootId = rootId, pipeline = pipeline, external = external)
    }

    /** Best-effort engine notification; never fails the save (T-049). */
    private suspend fun notifyMirrorChanged(rootId: String, relativePath: String) {
        try {
            onMirrorChanged(rootId, relativePath)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            // Next sync/reconcile catches up; the save itself succeeded.
        }
    }

    private fun notifyIndexInvalidated() {
        // Indexing is a cache refresh; scheduling failure must never turn a
        // successful save into an error.
        runCatching { onIndexInvalidated() }
    }

    private sealed interface Prepared {
        data class Ready(
            val rootId: String,
            val pipeline: SavePipeline,
            val external: SaveExternalFile,
        ) : Prepared

        data class Failure(
            val code: SaveErrorCode,
            val message: String? = null,
        ) : Prepared
    }
}
