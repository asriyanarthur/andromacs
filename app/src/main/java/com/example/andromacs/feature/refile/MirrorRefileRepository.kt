package com.example.andromacs.feature.refile

import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.editor.RefileEngine
import com.example.andromacs.core.editor.RefileRequest
import com.example.andromacs.core.editor.RefileResult
import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.mirror.FileState
import com.example.andromacs.core.io.mirror.FileStateStore
import com.example.andromacs.core.io.mirror.MirrorStore
import com.example.andromacs.core.io.save.RefileCommitOutcome
import com.example.andromacs.core.io.save.SaveErrorCode
import com.example.andromacs.core.io.save.SaveOutcome
import com.example.andromacs.core.io.save.SavePreflight
import com.example.andromacs.core.mirror.SafSavePipeline
import com.example.andromacs.core.parser.Headline
import com.example.andromacs.core.parser.OrgDocument
import com.example.andromacs.core.parser.OrgDocumentReader
import com.example.andromacs.core.settings.FolderSettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * Native refile over the private mirror and the existing save pipeline
 * (S-009 FR-1, T-050).
 *
 * Order:
 * 1. read both files from the mirror and verify their fingerprints still match
 *    the manifest ([RefileFailure.MIRROR_STALE] otherwise — no stale write);
 * 2. run the pure [RefileEngine] transformation;
 * 3. same file → one atomic `SavePipeline.save`; two files →
 *    [SafSavePipeline.refile] (preflight both, then write/rollback).
 *
 * The native path is the default write path (ADR-0023: the engine computes,
 * the app writes); `refile/run` through the engine is a separate proposal.
 *
 * **Not verified:** Android/SAF path has no SDK/device in this environment.
 */
class MirrorRefileRepository(
    private val settingsRepository: FolderSettingsRepository,
    private val mirrorStore: MirrorStore,
    private val savePipeline: SafSavePipeline,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : RefileRepository {

    override suspend fun listFiles(): List<String> = withContext(ioDispatcher) {
        val rootId = currentRootId() ?: return@withContext emptyList()
        mirrorStore.listRelativeFiles(rootId)
            .filter { path -> path.endsWith(".org", ignoreCase = true) }
            .sorted()
    }

    override suspend fun loadOutline(relativePath: String): OrgDocument = withContext(ioDispatcher) {
        val rootId = currentRootId() ?: throw IOException("Folder is not configured")
        val bytes = mirrorStore.read(rootId, relativePath)
        OrgDocumentReader.read(bytes.inputStream(), path = relativePath)
    }

    override suspend fun refile(
        source: RefileSource,
        target: RefileTarget,
    ): RefileOutcome = withContext(ioDispatcher) {
        val rootId = currentRootId()
            ?: return@withContext RefileOutcome.Rejected(RefileFailure.FILE_MISSING)
        val manifest = FileStateStore(mirrorStore, rootId).load()

        val sourceBytes = readBytes(rootId, source.relativePath)
            ?: return@withContext RefileOutcome.Rejected(
                RefileFailure.SOURCE_NOT_FOUND,
                source.relativePath,
            )
        if (!isCurrent(manifest, source.relativePath, sourceBytes)) {
            return@withContext RefileOutcome.Rejected(
                RefileFailure.MIRROR_STALE,
                source.relativePath,
            )
        }
        val sourceDocument = parse(sourceBytes, source.relativePath)
        val sourceHeadline = findHeadline(sourceDocument, source.startLine)
            ?: return@withContext RefileOutcome.Rejected(
                RefileFailure.SOURCE_NOT_FOUND,
                source.relativePath,
            )
        val sourceBuffer = EditorBuffer.fromBytes(sourceBytes)

        if (target.relativePath == source.relativePath) {
            val targetHeadline = if (target.startLine < 0) {
                null
            } else {
                findHeadline(sourceDocument, target.startLine)
                    ?: return@withContext RefileOutcome.Rejected(
                        RefileFailure.TARGET_NOT_FOUND,
                        target.relativePath,
                    )
            }
            val request = requestFrom(
                sourceHeadline = sourceHeadline,
                targetHeadline = targetHeadline,
                targetLineCount = sourceBuffer.lineCount,
            )
            return@withContext when (val result = RefileEngine.refileWithin(sourceBuffer, request)) {
                is RefileResult.Success -> saveSingle(source.relativePath, result.target.toBytes())
                is RefileResult.Rejected -> mapRejection(result, source.relativePath)
            }
        }

        val targetBytes = readBytes(rootId, target.relativePath)
            ?: return@withContext RefileOutcome.Rejected(
                RefileFailure.TARGET_NOT_FOUND,
                target.relativePath,
            )
        if (!isCurrent(manifest, target.relativePath, targetBytes)) {
            return@withContext RefileOutcome.Rejected(
                RefileFailure.MIRROR_STALE,
                target.relativePath,
            )
        }
        val targetDocument = parse(targetBytes, target.relativePath)
        val targetHeadline = if (target.startLine < 0) {
            null
        } else {
            findHeadline(targetDocument, target.startLine)
                ?: return@withContext RefileOutcome.Rejected(
                    RefileFailure.TARGET_NOT_FOUND,
                    target.relativePath,
                )
        }
        val targetBuffer = EditorBuffer.fromBytes(targetBytes)
        val request = requestFrom(
            sourceHeadline = sourceHeadline,
            targetHeadline = targetHeadline,
            targetLineCount = targetBuffer.lineCount,
        )

        when (val result = RefileEngine.refileBetween(sourceBuffer, targetBuffer, request)) {
            is RefileResult.Rejected -> mapRejection(result, source.relativePath)
            is RefileResult.Success -> {
                val outcome = savePipeline.refile(
                    sourcePath = source.relativePath,
                    sourceBytes = result.origin.toBytes(),
                    targetPath = target.relativePath,
                    targetBytes = result.target.toBytes(),
                    originalSourceBytes = sourceBytes,
                )
                mapCommit(outcome)
            }
        }
    }

    private fun requestFrom(
        sourceHeadline: Headline,
        targetHeadline: Headline?,
        targetLineCount: Int,
    ): RefileRequest = RefileRequest(
        sourceStartLine = sourceHeadline.startLine,
        sourceEndLine = sourceHeadline.endLine,
        sourceLevel = sourceHeadline.level,
        targetInsertLine = targetHeadline?.endLine ?: targetLineCount,
        targetStartLine = targetHeadline?.startLine ?: -1,
        targetLevel = targetHeadline?.level ?: 0,
    )

    private suspend fun saveSingle(relativePath: String, bytes: ByteArray): RefileOutcome =
        when (val outcome = savePipeline.save(relativePath, bytes)) {
            is SaveOutcome.Saved -> RefileOutcome.Moved
            is SaveOutcome.Conflict -> RefileOutcome.Rejected(RefileFailure.CONFLICT, relativePath)
            is SaveOutcome.Error -> RefileOutcome.Rejected(
                if (outcome.code == SaveErrorCode.FILE_MISSING) {
                    RefileFailure.FILE_MISSING
                } else {
                    RefileFailure.SAVE_ERROR
                },
                relativePath,
            )
        }

    private fun mapCommit(outcome: RefileCommitOutcome): RefileOutcome = when (outcome) {
        is RefileCommitOutcome.Committed -> RefileOutcome.Moved

        is RefileCommitOutcome.Rejected -> when (val reason = outcome.reason) {
            is SavePreflight.Conflict -> RefileOutcome.Rejected(
                RefileFailure.CONFLICT,
                outcome.relativePath,
            )

            is SavePreflight.Error -> RefileOutcome.Rejected(
                if (reason.code == SaveErrorCode.FILE_MISSING) {
                    RefileFailure.FILE_MISSING
                } else {
                    RefileFailure.SAVE_ERROR
                },
                outcome.relativePath,
            )

            SavePreflight.Ready -> RefileOutcome.Rejected(
                RefileFailure.SAVE_ERROR,
                outcome.relativePath,
            )
        }

        is RefileCommitOutcome.Partial -> RefileOutcome.PartiallyWritten(
            failedPath = outcome.failedPath,
            rolledBack = outcome.rolledBack,
        )
    }

    private fun mapRejection(result: RefileResult.Rejected, path: String): RefileOutcome =
        when (result.reason) {
            RefileResult.Reason.INVALID_SOURCE_RANGE,
            RefileResult.Reason.NOT_A_HEADLINE,
            -> RefileOutcome.Rejected(RefileFailure.NOT_A_HEADLINE, path)

            RefileResult.Reason.TARGET_IS_SOURCE ->
                RefileOutcome.Rejected(RefileFailure.TARGET_IS_SOURCE, path)

            RefileResult.Reason.TARGET_INSIDE_SOURCE ->
                RefileOutcome.Rejected(RefileFailure.TARGET_INSIDE_SOURCE, path)

            RefileResult.Reason.INVALID_TARGET_LINE,
            RefileResult.Reason.INVALID_LEVEL,
            -> RefileOutcome.Rejected(RefileFailure.INVALID_TARGET, path)
        }

    private fun parse(bytes: ByteArray, path: String): OrgDocument =
        OrgDocumentReader.read(bytes.inputStream(), path = path)

    private fun isCurrent(manifest: FileState, path: String, bytes: ByteArray): Boolean {
        val tracked = manifest[path] ?: return false
        return tracked.fingerprint.sameContent(FileFingerprint.of(bytes))
    }

    private fun readBytes(rootId: String, path: String): ByteArray? = try {
        mirrorStore.read(rootId, path)
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (_: IOException) {
        null
    }

    private suspend fun currentRootId(): String? = try {
        settingsRepository.readFolderSettings().folderRootId?.takeUnless { it.isBlank() }
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (_: Exception) {
        null
    }

    private fun findHeadline(document: OrgDocument, startLine: Int): Headline? {
        fun walk(headlines: List<Headline>): Headline? {
            for (headline in headlines) {
                if (headline.startLine == startLine) return headline
                walk(headline.children)?.let { return it }
            }
            return null
        }
        return walk(document.roots)
    }
}
