package com.example.andromacs.feature.editor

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

/** Why a parsed Org document could not be loaded from the mirror. */
enum class OrgDocumentErrorReason {
    ROOT_ID_MISSING,
    NOT_IN_MIRROR,
    READ_ERROR,
    PARSER_UNAVAILABLE,
}

/** Parsed document and the raw text decoded from the very same bytes. */
sealed interface OrgDocumentLoadResult {

    /**
     * @property document the parsed tree
     * @property rawText the very same bytes decoded as UTF-8 (BOM stripped);
     *   shared read-only consumers (for example occur) use this coherent snapshot
     */
    data class Loaded(
        val document: OrgDocument,
        val rawText: String,
    ) : OrgDocumentLoadResult

    data class Failure(
        val reason: OrgDocumentErrorReason,
        val message: String? = null,
    ) : OrgDocumentLoadResult
}

/**
 * Loads an `.org` document from the private mirror (T-025).
 *
 * An interface keeps consumers JVM-testable with fakes; the real implementation
 * is [MirrorOrgDocumentRepository]. It is not an editable buffer or write path.
 */
interface OrgDocumentRepository {

    /** Reads [relativePath] from the mirror and parses it. */
    suspend fun load(relativePath: String): OrgDocumentLoadResult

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
class MirrorOrgDocumentRepository(
    private val settingsRepository: FolderSettingsRepository,
    private val mirrorStore: MirrorStore,
    private val parseCache: RustParseCache? = null,
) : OrgDocumentRepository {

    override suspend fun load(relativePath: String): OrgDocumentLoadResult {
        val settings = try {
            settingsRepository.readFolderSettings()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            return OrgDocumentLoadResult.Failure(OrgDocumentErrorReason.READ_ERROR, error.message)
        }

        val rootId = settings.folderRootId
            ?.takeUnless { it.isBlank() }
            ?: return OrgDocumentLoadResult.Failure(OrgDocumentErrorReason.ROOT_ID_MISSING)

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
            return OrgDocumentLoadResult.Failure(OrgDocumentErrorReason.NOT_IN_MIRROR, error.message)
        } catch (error: Exception) {
            return OrgDocumentLoadResult.Failure(OrgDocumentErrorReason.READ_ERROR, error.message)
        }

        return try {
            // Parsed model and raw text come from the same bytes. A UTF-8 BOM
            // is not part of the first line; no editable UI copy is created here.
            val rawText = String(bytes, Charsets.UTF_8).removePrefix("\uFEFF")
            OrgDocumentLoadResult.Loaded(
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
            OrgDocumentLoadResult.Failure(OrgDocumentErrorReason.PARSER_UNAVAILABLE, error.message)
        } catch (error: Exception) {
            OrgDocumentLoadResult.Failure(OrgDocumentErrorReason.READ_ERROR, error.message)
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
