package com.example.andromacs.core.parser

import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest

/**
 * The parser implementation behind [OrgDocumentReader] (ADR-0016, S-015 FR-6).
 *
 * Two implementations exist:
 *
 * * [KotlinOrgParserEngine] — the historical Kotlin parser; it stays the
 *   reference implementation and the fallback when the native library is not
 *   available;
 * * [RustOrgParserEngine] — the Rust core (`liborg_parser`): the same
 *   semantics, a fraction of the time and memory on ART.
 *
 * Both produce **the same** document — the golden snapshots and the parity
 * test prove it. The engine is chosen once at startup and can be replaced in
 * tests.
 */
interface OrgParserEngine {

    /** A short name for the diagnostics log (`kotlin`, `rust`). */
    val name: String

    /** `true` when the engine can be used right now. */
    val isAvailable: Boolean get() = true

    /** Parses the whole text of a document. */
    fun parseText(text: String, path: String, config: OrgParseConfig): OrgDocument

    /** Parses a file; the engine may read it itself. */
    fun parseFile(file: Path, documentPath: String, config: OrgParseConfig): OrgDocument =
        parseText(Files.readString(file, StandardCharsets.UTF_8), documentPath, config)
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
        fun hashOf(content: ByteArray): String =
            MessageDigest.getInstance("SHA-256").digest(content)
                .joinToString("") { "%02x".format(it) }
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

/** The Kotlin parser (the reference implementation). */
object KotlinOrgParserEngine : OrgParserEngine {

    override val name: String = "kotlin"

    override fun parseText(text: String, path: String, config: OrgParseConfig): OrgDocument =
        OrgParser.parse(splitLines(text), path, config)

    /**
     * Splits the text into lines the way `BufferedReader.readLine()` does: a
     * line ends at `\r\n`, `\n` or `\r`, and a trailing terminator does not
     * produce an extra empty line.
     *
     * `String.lineSequence()` cannot be used here: it keeps the empty tail
     * after the last terminator, so a CRLF file would get one line more than
     * the file reader sees.
     */
    internal fun splitLines(text: String): List<String> {
        val lines = mutableListOf<String>()
        var start = 0
        var index = 0
        while (index < text.length) {
            when (text[index]) {
                '\n' -> {
                    lines.add(text.substring(start, index))
                    index++
                    start = index
                }

                '\r' -> {
                    lines.add(text.substring(start, index))
                    index++
                    if (index < text.length && text[index] == '\n') index++
                    start = index
                }

                else -> index++
            }
        }
        if (start < text.length) lines.add(text.substring(start))
        return lines
    }
}

/**
 * The Rust parser core.
 *
 * The native library is optional: when it is missing, [isAvailable] is `false`
 * and the app falls back to [KotlinOrgParserEngine] (NFR-14).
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
            contentHash = RustParseCache.hashOf(content),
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
