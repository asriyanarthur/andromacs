package com.example.andromacs.core.io.mirror

import com.example.andromacs.core.io.ChangeType
import com.example.andromacs.core.io.FileChangeDetector
import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.OrgFileSummary
import com.example.andromacs.core.io.ScanPath
import kotlin.coroutines.cancellation.CancellationException

/**
 * Pure mirror synchronisation engine (S-003 FR-4…FR-7, T-018).
 *
 * One sync:
 * 1. loads the manifest ([FileStateStore]);
 * 2. for each scanned file with unchanged size+mtime (both known) reuses the
 *    stored fingerprint and does **not** read the content;
 * 3. for new/metadata-changed files streams SAF → a staged mirror copy while
 *    hashing (one SAF read), then compares the hash with the manifest;
 * 4. `FileChangeDetector` classifies ADDED/MODIFIED/UNCHANGED/DELETED;
 * 5. commits staged copies for ADDED/MODIFIED and upserts the manifest per
 *    file (atomic per file); hash-equal files discard the staged copy and only
 *    refresh mtime metadata; deleted files are removed from the manifest but
 *    kept in the mirror (policy T-019);
 * 6. reports external changes (`MODIFIED` with a previous manifest entry),
 *    warnings for unreadable/disappeared files, and per-file progress.
 *
 * Cancellation: [sync] calls [checkCancelled] between files and before
 * commits; a [CancellationException] propagates, staged temps are discarded
 * and already committed files remain consistent (per-file manifest upserts).
 *
 * @param scanComplete `false` when the folder scan had unreadable directories
 *   (S-002 warnings). In that case missing files are **not** treated as
 *   DELETED and no orphan cleanup is performed — their manifest entries and
 *   mirror copies stay until a complete scan confirms the deletion.
 *
 * Android-agnostic: SAF streams come from [MirrorContentSource], storage from
 * [MirrorStore]/[FileStateStore], so everything is JVM-tested.
 */
class MirrorSyncEngine(
    private val rootId: String,
    private val mirrorStore: MirrorStore,
    private val stateStore: FileStateStore,
    private val contentSource: MirrorContentSource,
    private val now: () -> Long = { System.currentTimeMillis() },
) {

    @Synchronized
    fun sync(
        current: List<OrgFileSummary>,
        scanComplete: Boolean = true,
        checkCancelled: () -> Unit = {},
        onProgress: (MirrorSyncProgress) -> Unit = {},
    ): MirrorSyncResult {
        checkCancelled()

        val warnings = mutableListOf<MirrorSyncWarning>()
        val filesByPath = normalizeCurrent(current, warnings)
        val previousState = stateStore.load()
        val previousFingerprints = previousState.files.mapValues { (_, tracked) ->
            tracked.fingerprint
        }

        val currentFingerprints = mutableMapOf<String, FileFingerprint>()
        val stagedWrites = linkedMapOf<String, StagedMirrorWrite>()
        val skipped = mutableSetOf<String>()

        try {
            for ((path, file) in filesByPath) {
                checkCancelled()
                val previous = previousState[path]?.fingerprint

                if (previous != null && metadataMatches(previous, file)) {
                    // Cheap path: content and mtime are unchanged — no read.
                    currentFingerprints[path] = previous
                    continue
                }

                val staged = try {
                    contentSource.open(file).use { input ->
                        mirrorStore.stageAtomically(rootId, path, input)
                    }
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (error: Exception) {
                    // Unreadable or disappeared between scan and copy: skip it,
                    // but keep the previous manifest entry so the detector does
                    // not misreport it as DELETED.
                    warnings += MirrorSyncWarning(
                        relativePath = path,
                        reason = "unreadable: ${error.message ?: error.javaClass.simpleName}",
                    )
                    if (previous != null) currentFingerprints[path] = previous
                    skipped += path
                    continue
                }

                stagedWrites[path] = staged
                currentFingerprints[path] = FileFingerprint(
                    sha256Hex = staged.digest.sha256Hex,
                    sizeBytes = staged.digest.sizeBytes,
                    lastModifiedEpochMillis = file.lastModifiedEpochMillis,
                )
            }

            val detectedChanges = FileChangeDetector.detect(
                previousFingerprints,
                currentFingerprints,
            )
            // An incomplete scan cannot prove that missing files were deleted:
            // an unreadable directory would look like a mass deletion.
            val changes = if (scanComplete) {
                detectedChanges
            } else {
                detectedChanges.filter { change -> change.type != ChangeType.DELETED }
            }

            val copied = mutableListOf<TrackedFile>()
            val unchanged = mutableListOf<String>()
            val deleted = mutableListOf<String>()
            val externalChanges = mutableListOf<MirrorExternalChange>()
            var processed = 0

            for (change in changes) {
                checkCancelled()
                val path = change.relativePath
                val staged = stagedWrites[path]

                when (change.type) {
                    ChangeType.ADDED, ChangeType.MODIFIED -> {
                        val currentFingerprint = requireNotNull(change.current) {
                            "Missing current fingerprint for $path"
                        }
                        val write = requireNotNull(staged) {
                            "Missing staged copy for ${change.type} $path"
                        }
                        checkCancelled()
                        write.commit()

                        val updatedState = stateStore.upsert(
                            listOf(
                                FileStateUpdate(
                                    relativePath = path,
                                    fingerprint = currentFingerprint,
                                    syncedAtEpochMillis = now(),
                                ),
                            ),
                        )
                        val tracked = requireNotNull(updatedState[path]) {
                            "Manifest did not record $path"
                        }
                        copied += tracked

                        if (change.type == ChangeType.MODIFIED) {
                            val previousFingerprint = change.previous
                            if (previousFingerprint != null) {
                                externalChanges += MirrorExternalChange(
                                    relativePath = path,
                                    previous = previousFingerprint,
                                    current = currentFingerprint,
                                )
                            }
                        }
                    }

                    ChangeType.UNCHANGED -> {
                        staged?.close()
                        if (path !in skipped) {
                            unchanged += path
                            val currentFingerprint = change.current
                            val previousFingerprint = change.previous
                            if (currentFingerprint != null &&
                                previousFingerprint != null &&
                                previousFingerprint.lastModifiedEpochMillis !=
                                currentFingerprint.lastModifiedEpochMillis
                            ) {
                                // mtime-only change: content is identical, only
                                // refresh metadata so the next sync stays on the
                                // cheap path; no revision bump.
                                stateStore.updateMetadata(path, currentFingerprint, now())
                            }
                        }
                    }

                    ChangeType.DELETED -> deleted += path
                }

                processed += 1
                onProgress(
                    MirrorSyncProgress(
                        processedFiles = processed,
                        totalFiles = changes.size,
                        copiedFiles = copied.size,
                        currentPath = path,
                    ),
                )
            }

            if (deleted.isNotEmpty()) {
                // One atomic manifest write; mirror files stay on disk (T-019).
                stateStore.removeAll(deleted)
            }

            // Orphans are mirror files without a manifest entry. Give fresh
            // deletions one more sync (recovery window) and never clean up
            // after an incomplete scan.
            val orphansDeleted = if (scanComplete) {
                cleanupOrphans(deleted, warnings, checkCancelled)
            } else {
                emptyList()
            }

            return MirrorSyncResult(
                changes = changes,
                copied = copied,
                unchanged = unchanged,
                deleted = deleted,
                externalChanges = externalChanges,
                warnings = warnings,
                orphansDeleted = orphansDeleted,
            )
        } finally {
            // Discard any staged copies that were not committed (normal
            // completion, exception or cancellation). Committed writes are
            // already finished, so close() is a no-op for them.
            stagedWrites.values.forEach { staged -> staged.close() }
        }
    }

    private fun cleanupOrphans(
        freshDeletions: List<String>,
        warnings: MutableList<MirrorSyncWarning>,
        checkCancelled: () -> Unit,
    ): List<String> {
        val trackedPaths = stateStore.load().files.keys
        val candidates = MirrorOrphans.find(
            mirrorFiles = mirrorStore.listRelativeFiles(rootId),
            trackedPaths = trackedPaths,
            keepPaths = freshDeletions.toSet() + FileStateStore.STATE_FILE_NAME,
        )

        val removed = mutableListOf<String>()
        for (relativePath in candidates) {
            checkCancelled()
            try {
                if (mirrorStore.deletePath(rootId, relativePath)) {
                    removed += relativePath
                }
            } catch (error: Exception) {
                warnings += MirrorSyncWarning(
                    relativePath = relativePath,
                    reason = "orphan cleanup failed: " +
                        (error.message ?: error.javaClass.simpleName),
                )
            }
        }
        return removed
    }

    private fun normalizeCurrent(
        current: List<OrgFileSummary>,
        warnings: MutableList<MirrorSyncWarning>,
    ): Map<String, OrgFileSummary> {
        val files = linkedMapOf<String, OrgFileSummary>()
        for (file in current) {
            val normalized = ScanPath.normalize(file.relativePath)
            if (normalized == null || normalized.isEmpty() || normalized != file.relativePath) {
                warnings += MirrorSyncWarning(
                    relativePath = file.relativePath,
                    reason = "unsafe path; skipped",
                )
                continue
            }
            if (files.put(normalized, file) != null) {
                warnings += MirrorSyncWarning(
                    relativePath = normalized,
                    reason = "duplicate path in scan; last entry used",
                )
            }
        }
        return files
    }

    private fun metadataMatches(previous: FileFingerprint, current: OrgFileSummary): Boolean {
        val currentSize = current.sizeBytes ?: return false
        val currentModified = current.lastModifiedEpochMillis ?: return false
        return previous.sizeBytes == currentSize &&
            previous.lastModifiedEpochMillis == currentModified
    }
}
