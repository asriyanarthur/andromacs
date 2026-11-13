package com.example.andromacs.core.parser

import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest

/**
 * Движок разбора, за которым стоит [OrgDocumentReader] (ADR-0016, ADR-0017, S-015 FR-6).
 *
 * Движок ровно один — Rust-ядро [RustOrgParserEngine] (`liborg_parser`): это
 * единственный источник модели [OrgDocument] (ADR-0017). Отката на Kotlin-парсер
 * больше нет: если нативная библиотека не загрузилась, используется
 * [UnavailableOrgParserEngine], который бросает [ParserUnavailableException]
 * вместо падения с `UnsatisfiedLinkError` (NFR-14 — приложение не падает и не
 * теряет данные, `.org`-файлы остаются источником правды, ADR-0003).
 *
 * Движок выбирается один раз при старте и может быть подменён в тестах.
 */
interface OrgParserEngine {

    /** Короткое имя для журнала диагностики (`rust`, `unavailable`). */
    val name: String

    /** `true`, когда движок можно использовать прямо сейчас. */
    val isAvailable: Boolean get() = true

    /** Разбирает весь текст документа. */
    fun parseText(text: String, path: String, config: OrgParseConfig): OrgDocument

    /** Разбирает файл; движок может прочитать его сам. */
    fun parseFile(file: Path, documentPath: String, config: OrgParseConfig): OrgDocument =
        parseText(Files.readString(file, StandardCharsets.UTF_8), documentPath, config)
}

/**
 * Разбор Org запрошен, но нативное ядро недоступно.
 *
 * Понятное исключение вместо падения с `UnsatisfiedLinkError`: вызывающий код
 * (UI, индексатор) может перехватить его и показать пользователю сообщение
 * (NFR-14, ADR-0017 §2).
 */
class ParserUnavailableException(
    message: String = DEFAULT_MESSAGE,
    cause: Throwable? = null,
) : Exception(message, cause) {

    companion object {
        /** Сообщение по умолчанию для пользователя и журнала. */
        const val DEFAULT_MESSAGE = "Разбор Org недоступен: не загрузилась нативная библиотека"
    }
}

/**
 * The parse cache location (S-015 FR-5).
 *
 * The cache holds **derived** data only: deleting it never loses anything
 * (ADR-0004). Entries are keyed by the content hash, so an edited file simply
 * misses; the format version invalidates old entries after an update.
 *
 * @param directory where the cache files live (the app passes `cacheDir`).
 */
class RustParseCache(val directory: File) {

    /** The cache file for a document path. */
    fun fileFor(path: String): File {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(path.toByteArray(StandardCharsets.UTF_8))
        val name = digest.joinToString("") { "%02x".format(it) }
        return File(directory, "$name.bin")
    }

    companion object {
        /** SHA-256 of the content bytes, hex-encoded — the cache key. */
        fun hashOf(content: ByteArray): String = hashOf(content, emptyList())

        /**
         * SHA-256 of the content bytes **and** the TODO keyword set, hex-encoded
         * (S-021 FR-10).
         *
         * The keyword set is part of the key: the stored document was parsed
         * with the keywords of that moment, so a changed set must miss the
         * cache (the file is simply parsed again).
         */
        fun hashOf(content: ByteArray, todoKeywords: List<String>): String {
            val digest = MessageDigest.getInstance("SHA-256")
            digest.update(content)
            if (todoKeywords.isNotEmpty()) {
                digest.update(KEYWORD_SEPARATOR)
                digest.update(
                    todoKeywords.joinToString("\u0000")
                        .toByteArray(StandardCharsets.UTF_8),
                )
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }

        /** Separator between the content and the keyword list in the hash. */
        private val KEYWORD_SEPARATOR = byteArrayOf(0)
    }
}

/**
 * The syntax facts of a document (T-084/T-085): tables, lists and export
 * keywords from the `tree-sitter-org` tree. Additive to the document model —
 * the model (and the golden snapshots) do not change.
 */
data class OrgSyntaxFacts(
    val tables: List<IntRange>,
    val lists: List<IntRange>,
    val directives: List<OrgDirective>,
) {
    /** An export keyword (`#+TITLE: …`) with its line. */
    data class OrgDirective(val name: String, val value: String, val startLine: Int)
}

/**
 * Rust-ядро разбора Org — **единственный** движок (ADR-0016, ADR-0017).
 *
 * Нативная библиотека необязательна для запуска приложения: когда её нет,
 * [isAvailable] равен `false`, и [OrgDocumentReader] подставляет
 * [UnavailableOrgParserEngine] (NFR-14). Отдельного «запасного» парсера больше
 * нет — иначе снова появился бы дубликат модели.
 */
object RustOrgParserEngine : OrgParserEngine {

    override val name: String = "rust"

    override val isAvailable: Boolean get() = NativeOrgParser.isAvailable

    override fun parseText(text: String, path: String, config: OrgParseConfig): OrgDocument {
        val blob = NativeOrgParser.parseToBlob(
            content = text.toByteArray(StandardCharsets.UTF_8),
            path = path,
            todoKeywords = config.todoKeywords,
        )
        return FlatDocumentCodec.decode(blob).toOrgDocument()
    }

    override fun parseFile(file: Path, documentPath: String, config: OrgParseConfig): OrgDocument {
        val blob = NativeOrgParser.parseFileToBlob(
            filePath = file.toString(),
            documentPath = documentPath,
            todoKeywords = config.todoKeywords,
        )
        return FlatDocumentCodec.decode(blob).toOrgDocument()
    }

    /**
     * Parses through the cache (S-015 FR-5): a hit returns the stored
     * document, a miss parses and stores it.
     */
    fun parseCached(
        cache: RustParseCache,
        content: ByteArray,
        path: String,
        config: OrgParseConfig,
    ): OrgDocument {
        val blob = NativeOrgParser.parseCachedToBlob(
            cacheFile = cache.fileFor(path).absolutePath,
            content = content,
            contentHash = RustParseCache.hashOf(content, config.todoKeywords),
            path = path,
            todoKeywords = config.todoKeywords,
        )
        return FlatDocumentCodec.decode(blob).toOrgDocument()
    }

    /**
     * Incrementally re-parses after the inclusive range `[first, last]` of the
     * **new** document was replaced by [newLines] (S-015 FR-4).
     */
    fun reparse(
        oldBlob: ByteArray,
        first: Int,
        last: Int,
        newLines: List<String>,
        sourceLines: List<String>,
        path: String,
        config: OrgParseConfig,
    ): OrgDocument {
        val blob = NativeOrgParser.reparseToBlob(
            oldBlob = oldBlob,
            first = first,
            last = last,
            newLines = newLines,
            sourceLines = sourceLines,
            path = path,
            todoKeywords = config.todoKeywords,
        )
        return FlatDocumentCodec.decode(blob).toOrgDocument()
    }

    /** The tables/lists/export-keyword facts of a document (T-084/T-085). */
    fun syntaxFacts(content: ByteArray): OrgSyntaxFacts =
        FlatDocumentCodec.decodeSyntaxFacts(NativeOrgParser.syntaxFactsToBlob(content))
}

/**
 * Движок-заглушка, когда нативная библиотека недоступна (NFR-14, ADR-0017).
 *
 * Ничего не разбирает: любой вызов даёт [ParserUnavailableException] с понятным
 * сообщением. Приложение обязано перехватить его и показать пользователю
 * сообщение, а не упасть.
 */
object UnavailableOrgParserEngine : OrgParserEngine {

    override val name: String = "unavailable"

    override val isAvailable: Boolean = false

    override fun parseText(text: String, path: String, config: OrgParseConfig): OrgDocument =
        throw unavailable()

    override fun parseFile(file: Path, documentPath: String, config: OrgParseConfig): OrgDocument =
        throw unavailable()

    private fun unavailable(): ParserUnavailableException {
        val reason = NativeOrgParser.loadFailure
        val message = if (reason.isNullOrBlank()) {
            ParserUnavailableException.DEFAULT_MESSAGE
        } else {
            "${ParserUnavailableException.DEFAULT_MESSAGE} ($reason)"
        }
        return ParserUnavailableException(message)
    }
}

/**
 * Rebuilds the document model from the flat representation.
 *
 * The flat list is in pre-order and every headline knows the index of its
 * parent, so the tree is restored in one pass.
 */
internal fun FlatDocumentCodec.FlatDocument.toOrgDocument(): OrgDocument {
    val count = headlines.size
    val pending = ArrayList<MutableList<Headline>>(count)
    repeat(count) { pending.add(mutableListOf()) }
    val roots = mutableListOf<Headline>()

    for (index in count - 1 downTo 0) {
        val flat = headlines[index]
        val children = pending[index].toList().asReversed()
        pending[index].clear()
        val headline = Headline(
            level = flat.level,
            title = flat.title,
            todoKeyword = flat.todoKeyword,
            priority = flat.priority?.firstOrNull(),
            tags = flat.tags,
            planning = if (flat.scheduled == null && flat.deadline == null && flat.closed == null) {
                null
            } else {
                Planning(
                    scheduled = flat.scheduled,
                    deadline = flat.deadline,
                    closed = flat.closed,
                )
            },
            properties = flat.properties.toMap(),
            body = flat.body,
            startLine = flat.startLine,
            endLine = flat.endLine,
            children = children,
        )
        val parent = flat.parent
        if (parent < 0 || parent >= count) {
            roots.add(headline)
        } else {
            pending[parent].add(headline)
        }
    }
    roots.reverse()

    val blocks = blocks.map { block ->
        Block(
            startLine = block.startLine,
            endLine = block.endLine,
            kind = if (block.kind == "SRC") BlockKind.SRC else BlockKind.DRAWER,
        )
    }

    return OrgDocument(
        path = path,
        lines = lines,
        roots = roots,
        blocks = blocks,
    )
}
