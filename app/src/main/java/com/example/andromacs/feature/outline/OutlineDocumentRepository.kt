package com.example.andromacs.feature.outline

import com.example.andromacs.core.io.mirror.FileStateStore
import com.example.andromacs.core.io.mirror.MirrorStore
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.logging.EventKind
import com.example.andromacs.core.parser.OrgDocument
import com.example.andromacs.core.parser.OrgDocumentReader
import com.example.andromacs.core.parser.ParserUnavailableException
import com.example.andromacs.core.parser.RustParseCache
import com.example.andromacs.core.parser.TodoKeywordSpec
import com.example.andromacs.core.settings.FolderSettingsRepository
import java.io.ByteArrayInputStream
import java.io.IOException
import kotlinx.coroutines.CancellationException

/** Result of loading an outline, kept separate from UI state for testability. */
sealed interface OutlineLoadResult {

    /**
     * @property document the parsed tree
     * @property rawText the very same bytes decoded as UTF-8 (BOM stripped);
     *   the outline rows draw their raw slices from it (S-033 FR-D1)
     */
    data class Loaded(
        val document: OrgDocument,
        val rawText: String,
    ) : OutlineLoadResult

    data class Failure(
        val reason: OutlineErrorReason,
        val message: String? = null,
    ) : OutlineLoadResult
}

/**
 * Loads an `.org` document from the private mirror (T-025).
 *
 * An interface so [OutlineViewModel] can be JVM-tested with a fake; the real
 * implementation is [MirrorOutlineDocumentRepository].
 */
interface OutlineDocumentRepository {

    /** Reads [relativePath] from the mirror and parses it. */
    suspend fun load(relativePath: String): OutlineLoadResult

    /**
     * Mirror revision of [relativePath] from the manifest (S-041 FR-B5,
     * T-238): the reload-skip probe when returning to a live buffer. `null`
     * — unknown (no manifest entry / test fake): the caller must NOT skip
     * the reload. Default keeps existing fakes source-compatible.
     */
    suspend fun revision(relativePath: String): Long? = null
}

/**
 * Production implementation: settings → mirror root id → `MirrorStore.read` →
 * [OrgDocumentReader]. The mirror store already returns bytes; the reader owns
 * parsing, so the UI never touches SAF here (the mirror was synced in M2).
 */
class MirrorOutlineDocumentRepository(
    private val settingsRepository: FolderSettingsRepository,
    private val mirrorStore: MirrorStore,
    private val parseCache: RustParseCache? = null,
) : OutlineDocumentRepository {

    override suspend fun load(relativePath: String): OutlineLoadResult {
        val settings = try {
            settingsRepository.readFolderSettings()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            return OutlineLoadResult.Failure(OutlineErrorReason.READ_ERROR, error.message)
        }

        val rootId = settings.folderRootId
            ?.takeUnless { it.isBlank() }
            ?: return OutlineLoadResult.Failure(OutlineErrorReason.ROOT_ID_MISSING)

        // The TODO keyword set of the app (S-021 FR-9): the file's own
        // `#+TODO:` line wins over it (inside the reader).
        val keywords = TodoKeywordSpec.fromTextOrDefault(settings.todoKeywords)

        val bytes = try {
            AppLog.measureSuspend(PERF_OUTLINE_READ) {
                mirrorStore.read(rootId, relativePath)
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: IOException) {
            // MirrorStore reports a missing file as IOException; the UI asks the
            // user to refresh/sync rather than showing a raw path error.
            return OutlineLoadResult.Failure(OutlineErrorReason.NOT_IN_MIRROR, error.message)
        } catch (error: Exception) {
            return OutlineLoadResult.Failure(OutlineErrorReason.READ_ERROR, error.message)
        }

        return try {
            // S-033 FR-D1: the outline rows draw the raw org lines, so the
            // very same bytes go to the reader and to the UI. A UTF-8 BOM is
            // not part of the first line.
            val rawText = String(bytes, Charsets.UTF_8).removePrefix("\uFEFF")
            OutlineLoadResult.Loaded(
                document = AppLog.measureSuspend(PERF_OUTLINE_PARSE) {
                    val cache = parseCache
                    if (cache != null) {
                        // The parse cache (S-015 FR-5): a hit skips the parse;
                        // the content hash invalidates the entry on any edit.
                        OrgDocumentReader.readCached(
                            input = ByteArrayInputStream(bytes),
                            path = relativePath,
                            cache = cache,
                            keywords = keywords,
                        )
                    } else {
                        OrgDocumentReader.read(
                            input = ByteArrayInputStream(bytes),
                            path = relativePath,
                            keywords = keywords,
                        )
                    }
                },
                rawText = rawText,
            )
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: ParserUnavailableException) {
            // Нативное ядро не загрузилось (ADR-0017): не падаем, а показываем
            // пользователю понятное сообщение и пишем причину в журнал.
            AppLog.event(
                name = NATIVE_ERROR_EVENT,
                kind = EventKind.ERROR,
                attributes = mapOf("reason" to (error.message ?: "").take(200)),
            )
            OutlineLoadResult.Failure(OutlineErrorReason.PARSER_UNAVAILABLE, error.message)
        } catch (error: Exception) {
            OutlineLoadResult.Failure(OutlineErrorReason.READ_ERROR, error.message)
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

    private companion object {
        /** Чтение байтов из зеркала — отдельно от разбора (S-013: где тормозит). */
        const val PERF_OUTLINE_READ = "perf.outline.read"
        const val PERF_OUTLINE_PARSE = "perf.outline.parse"

        /** Тот же журнал-событие, что пишет прогрев парсера (T-098). */
        const val NATIVE_ERROR_EVENT = "error.parser.native"
    }
}
