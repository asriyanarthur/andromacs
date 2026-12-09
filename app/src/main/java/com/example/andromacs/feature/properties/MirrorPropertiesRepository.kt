package com.example.andromacs.feature.properties

import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.editor.PropertiesEditResult
import com.example.andromacs.core.editor.PropertiesEditor
import com.example.andromacs.core.editor.PropertiesTarget
import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.mirror.FileState
import com.example.andromacs.core.io.mirror.FileStateStore
import com.example.andromacs.core.io.mirror.MirrorStore
import com.example.andromacs.core.io.save.SaveErrorCode
import com.example.andromacs.core.io.save.SaveOutcome
import com.example.andromacs.core.mirror.SafSavePipeline
import com.example.andromacs.core.parser.Headline
import com.example.andromacs.core.parser.OrgDocument
import com.example.andromacs.core.parser.OrgDocumentReader
import com.example.andromacs.core.settings.FolderSettingsRepository
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Native properties editing over the mirror + save pipeline (S-009 FR-2,
 * T-051). No engine is involved (ADR-0017 §4).
 *
 * Saving applies the row diff to the original snapshot:
 * - removed keys → [PropertiesEditor.removeProperty];
 * - every desired row → [PropertiesEditor.setProperty] (idempotent).
 *
 * The file is written once through [SafSavePipeline], so revisions/conflicts
 * behave exactly like the editor (M4). Before writing, the mirror bytes are
 * compared with the manifest fingerprint — a stale mirror is rejected instead
 * of overwriting newer SAF content.
 *
 * **Not verified:** Android/SAF path has no SDK/device here.
 */
class MirrorPropertiesRepository(
    private val settingsRepository: FolderSettingsRepository,
    private val mirrorStore: MirrorStore,
    private val saveRepository: SafSavePipeline,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : PropertiesRepository {

    override suspend fun load(
        relativePath: String,
        startLine: Int,
    ): PropertiesLoad = withContext(ioDispatcher) {
        val rootId = currentRootId()
            ?: return@withContext PropertiesLoad.Failed(PropertiesFailure.NOT_FOUND)
        val bytes = readBytes(rootId, relativePath)
            ?: return@withContext PropertiesLoad.Failed(PropertiesFailure.NOT_FOUND)
        val headline = findHeadline(bytes, relativePath, startLine)
            ?: return@withContext PropertiesLoad.Failed(PropertiesFailure.NOT_FOUND)
        val buffer = EditorBuffer.fromBytes(bytes)
        val properties = PropertiesEditor.read(buffer, headline.propertiesTarget())
            .map { (key, value) -> PropertyRow(key, value) }
        PropertiesLoad.Loaded(
            title = headline.title.ifEmpty { relativePath.substringAfterLast('/') },
            properties = properties,
            raw = bytes,
        )
    }

    override suspend fun save(
        relativePath: String,
        startLine: Int,
        raw: ByteArray,
        properties: List<PropertyRow>,
    ): PropertiesSave = withContext(ioDispatcher) {
        val rootId = currentRootId()
            ?: return@withContext PropertiesSave.Failed(PropertiesFailure.FILE_MISSING)
        val manifest = FileStateStore(mirrorStore, rootId).load()
        if (!isCurrent(manifest, relativePath, raw)) {
            return@withContext PropertiesSave.Failed(PropertiesFailure.MIRROR_STALE)
        }
        val headline = findHeadline(raw, relativePath, startLine)
            ?: return@withContext PropertiesSave.Failed(PropertiesFailure.NOT_FOUND)

        var buffer = EditorBuffer.fromBytes(raw)
        // Positions below the drawer shift after every removal/insertion, and a
        // headline at EOF shrinks; re-derive the range from the current text.
        fun currentTarget(): PropertiesTarget? =
            findHeadline(buffer.toBytes(), relativePath, startLine)?.propertiesTarget()

        var target = currentTarget()
            ?: return@withContext PropertiesSave.Failed(PropertiesFailure.NOT_FOUND)
        val desired = properties
            .map { row -> PropertyRow(row.key.trim(), row.value) }
            .filter { row -> row.key.isNotEmpty() || row.value.isNotEmpty() }
        for (row in desired) {
            if (!PropertiesEditor.isValidKey(row.key)) {
                return@withContext PropertiesSave.Failed(
                    PropertiesFailure.INVALID_KEY,
                    row.key,
                )
            }
        }

        val current = PropertiesEditor.read(buffer, target)
        for (key in current.keys) {
            if (desired.none { row -> row.key.equals(key, ignoreCase = true) }) {
                buffer = when (
                    val result = PropertiesEditor.removeProperty(buffer, target, key)
                ) {
                    is PropertiesEditResult.Success -> {
                        buffer = result.buffer
                        target = currentTarget()
                            ?: return@withContext PropertiesSave.Failed(PropertiesFailure.NOT_FOUND)
                        buffer
                    }

                    PropertiesEditResult.MalformedBlock ->
                        return@withContext PropertiesSave.Failed(PropertiesFailure.MALFORMED_BLOCK)

                    is PropertiesEditResult.InvalidKey ->
                        return@withContext PropertiesSave.Failed(
                            PropertiesFailure.INVALID_KEY,
                            result.key,
                        )

                    is PropertiesEditResult.InvalidValue,
                    PropertiesEditResult.HeadlineMissing,
                    -> return@withContext PropertiesSave.Failed(PropertiesFailure.SAVE_ERROR)
                }
            }
        }

        for (row in desired) {
            buffer = when (
                val result = PropertiesEditor.setProperty(buffer, target, row.key, row.value)
            ) {
                is PropertiesEditResult.Success -> {
                    buffer = result.buffer
                    target = currentTarget()
                        ?: return@withContext PropertiesSave.Failed(PropertiesFailure.NOT_FOUND)
                    buffer
                }
                PropertiesEditResult.MalformedBlock ->
                    return@withContext PropertiesSave.Failed(PropertiesFailure.MALFORMED_BLOCK)

                is PropertiesEditResult.InvalidKey ->
                    return@withContext PropertiesSave.Failed(
                        PropertiesFailure.INVALID_KEY,
                        result.key,
                    )

                is PropertiesEditResult.InvalidValue ->
                    return@withContext PropertiesSave.Failed(
                        PropertiesFailure.SAVE_ERROR,
                        result.key,
                    )

                PropertiesEditResult.HeadlineMissing ->
                    return@withContext PropertiesSave.Failed(PropertiesFailure.SAVE_ERROR)
            }
        }

        when (val outcome = saveRepository.save(relativePath, buffer.toBytes())) {
            is SaveOutcome.Saved -> PropertiesSave.Saved
            is SaveOutcome.Conflict ->
                PropertiesSave.Failed(PropertiesFailure.CONFLICT)

            is SaveOutcome.Error -> PropertiesSave.Failed(
                if (outcome.code == SaveErrorCode.FILE_MISSING) {
                    PropertiesFailure.FILE_MISSING
                } else {
                    PropertiesFailure.SAVE_ERROR
                },
            )
        }
    }

    private fun Headline.propertiesTarget(): PropertiesTarget =
        PropertiesTarget(startLine = startLine, endLineExclusive = endLine)

    private fun findHeadline(bytes: ByteArray, path: String, startLine: Int): Headline? {
        val document: OrgDocument = OrgDocumentReader.read(bytes.inputStream(), path = path)
        fun walk(headlines: List<Headline>): Headline? {
            for (headline in headlines) {
                if (headline.startLine == startLine) return headline
                walk(headline.children)?.let { return it }
            }
            return null
        }
        return walk(document.roots)
    }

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
}
