package com.example.andromacs.feature.editor

import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.io.mirror.FileStateStore
import com.example.andromacs.core.io.mirror.MirrorStore
import com.example.andromacs.core.settings.FolderSettingsRepository
import java.io.IOException
import kotlinx.coroutines.CancellationException

/** Result of loading an editable document, separate from UI state. */
sealed interface EditorLoadResult {

    data class Loaded(val buffer: EditorBuffer) : EditorLoadResult

    data class Failure(
        val reason: EditorErrorReason,
        val message: String? = null,
    ) : EditorLoadResult
}

/**
 * Loads raw bytes of an `.org` file from the private mirror and wraps them in
 * an [EditorBuffer] (T-028). Interface for JVM ViewModel tests.
 */
interface EditorDocumentRepository {

    suspend fun load(relativePath: String): EditorLoadResult

    /**
     * Mirror revision of [relativePath] from the manifest (S-041 FR-B5,
     * T-238): re-entering the editor reloads only a CLEAN buffer whose
     * revision moved. `null` — unknown: no reload (the live buffer wins).
     * Default keeps existing fakes source-compatible.
     */
    suspend fun revision(relativePath: String): Long? = null
}

/**
 * Production implementation: settings → mirror root id → `MirrorStore.read` →
 * `EditorBuffer.fromBytes`. SAF is not touched while editing; save-back is T-029.
 */
class MirrorEditorDocumentRepository(
    private val settingsRepository: FolderSettingsRepository,
    private val mirrorStore: MirrorStore,
) : EditorDocumentRepository {

    override suspend fun load(relativePath: String): EditorLoadResult {
        val settings = try {
            settingsRepository.readFolderSettings()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            return EditorLoadResult.Failure(EditorErrorReason.READ_ERROR, error.message)
        }

        val rootId = settings.folderRootId
            ?.takeUnless { it.isBlank() }
            ?: return EditorLoadResult.Failure(EditorErrorReason.ROOT_ID_MISSING)

        val bytes = try {
            mirrorStore.read(rootId, relativePath)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: IOException) {
            return EditorLoadResult.Failure(EditorErrorReason.NOT_IN_MIRROR, error.message)
        } catch (error: Exception) {
            return EditorLoadResult.Failure(EditorErrorReason.READ_ERROR, error.message)
        }

        return try {
            EditorLoadResult.Loaded(EditorBuffer.fromBytes(bytes))
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            EditorLoadResult.Failure(EditorErrorReason.READ_ERROR, error.message)
        }
    }

    override suspend fun revision(relativePath: String): Long? {
        val rootId = try {
            settingsRepository.readFolderSettings().folderRootId
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            null
        }?.takeUnless { it.isBlank() } ?: return null
        return try {
            FileStateStore(mirrorStore, rootId).load()[relativePath]?.revision
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            null
        }
    }
}
