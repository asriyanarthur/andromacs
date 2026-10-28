package com.example.andromacs.feature.editor

import com.example.andromacs.core.editor.EditorBuffer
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
}
