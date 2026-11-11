package com.example.andromacs.core.parser

import java.io.BufferedReader
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path

/**
 * Random-access view over the **current** lines of an Org document (T-024).
 *
 * The source is used by the outline reader for lazy line ranges and by
 * [OrgParser.reparse] to read only the unchanged context around an edit.
 * Implementations must be backed by the same document version the caller
 * describes with [lineCount].
 */
interface OrgDocumentSource {

    /** Mirrored/document path, used as [OrgDocument.path]. */
    val path: String

    /** Number of lines in the current document (empty file = 0). */
    val lineCount: Int

    /**
     * Reads an inclusive line range `[first, last]`.
     *
     * @throws IllegalArgumentException when the range is outside the document
     */
    fun readLines(range: IntRange): List<String>

    /** Parses the whole current document (streaming, does not load one big string). */
    fun readDocument(config: OrgParseConfig = OrgParseConfig.DEFAULT): OrgDocument
}

/**
 * [OrgDocumentSource] over an on-disk file (or fixture).
 *
 * [readLines] **reopens** the file with a buffered reader for every request, so
 * a UI can lazily fetch a viewport without keeping the whole file in memory.
 * The line count is computed once (streaming) on first use.
 *
 * The source is a snapshot: if the file changes on disk, create a new source
 * rather than mixing reads from different versions.
 */
class PathOrgDocumentSource(
    private val file: Path,
    override val path: String = file.toString(),
) : OrgDocumentSource {

    override val lineCount: Int by lazy {
        Files.newBufferedReader(file, StandardCharsets.UTF_8).use { reader ->
            reader.lineSequence().count()
        }
    }

    override fun readLines(range: IntRange): List<String> {
        if (range.isEmpty()) return emptyList()
        require(range.first >= 0) { "first line must be >= 0: ${range.first}" }
        require(range.last < lineCount) {
            "line range ${range.first}..${range.last} is outside 0..${lineCount - 1}"
        }

        val expected = range.last - range.first + 1
        Files.newBufferedReader(file, StandardCharsets.UTF_8).use { reader ->
            var skipped = 0
            while (skipped < range.first) {
                if (reader.readLine() == null) break
                skipped++
            }
            val result = ArrayList<String>(expected)
            while (result.size < expected) {
                result += reader.readLine() ?: break
            }
            check(result.size == expected) {
                "File $file changed while reading lines ${range.first}..${range.last}"
            }
            return result
        }
    }

    override fun readDocument(config: OrgParseConfig): OrgDocument =
        OrgDocumentReader.read(file, path, config)
}

/**
 * [OrgDocumentSource] over an already materialized list of lines.
 *
 * Useful for tests, for in-memory edits and for callers that already hold the
 * complete content (for example a small document).
 */
class LinesOrgDocumentSource(
    private val lines: List<String>,
    override val path: String = "",
) : OrgDocumentSource {

    override val lineCount: Int get() = lines.size

    override fun readLines(range: IntRange): List<String> {
        if (range.isEmpty()) return emptyList()
        require(range.first >= 0) { "first line must be >= 0: ${range.first}" }
        require(range.last < lines.size) {
            "line range ${range.first}..${range.last} is outside 0..${lines.size - 1}"
        }
        return lines.subList(range.first, range.last + 1).toList()
    }

    override fun readDocument(config: OrgParseConfig): OrgDocument =
        OrgParser.parse(lines, path, config)
}

/**
 * Reads Org documents from paths/streams/readers (S-004 FR-9, T-024).
 *
 * The **engine** decides which parser builds the model (ADR-0016): the Rust
 * core when its native library is available, the Kotlin parser otherwise. Both
 * produce the same document — the golden snapshots and the parity test prove
 * it — so the choice only affects speed and memory, never the result.
 *
 * All entry points are streaming (`BufferedReader.lineSequence()`): a large
 * file is never loaded as one string. [read] for paths closes the reader it
 * opened; the `InputStream`/`BufferedReader` overloads leave ownership to the
 * caller. Use [source] when lazy line ranges are needed.
 */
object OrgDocumentReader {

    /**
     * The parser used by the app.
     *
     * Defaults to the Rust core when the native library could be loaded and to
     * the Kotlin parser otherwise (NFR-14 — the app must not fall over when
     * the library is missing). Tests may replace it.
     */
    @Volatile
    var engine: OrgParserEngine = preferredEngine()
        set(value) {
            field = value
        }

    /** The engine the app starts with: Rust when it is available **and** works. */
    fun preferredEngine(): OrgParserEngine {
        if (!RustOrgParserEngine.isAvailable) return KotlinOrgParserEngine
        // A library that loads but does not answer would break every parse:
        // probe it once with a tiny document and fall back when it fails
        // (NFR-14).
        return try {
            RustOrgParserEngine.parseText("* probe\n", "<probe>", OrgParseConfig.DEFAULT)
            RustOrgParserEngine
        } catch (_: Throwable) {
            KotlinOrgParserEngine
        }
    }

    fun read(
        path: Path,
        documentPath: String = path.toString(),
        config: OrgParseConfig = OrgParseConfig.DEFAULT,
    ): OrgDocument = engine.parseFile(path, documentPath, config)

    /** The input stream is **not** closed by this call. */
    fun read(
        input: InputStream,
        path: String = "",
        config: OrgParseConfig = OrgParseConfig.DEFAULT,
    ): OrgDocument = when (val current = engine) {
        is RustOrgParserEngine -> {
            val bytes = input.readBytes()
            current.parseText(String(bytes, StandardCharsets.UTF_8), path, config)
        }

        else -> OrgParser.parse(input.bufferedReader(StandardCharsets.UTF_8), path, config)
    }

    /**
     * Reads and parses through the parse cache (S-015 FR-5).
     *
     * A cache hit skips the parse entirely; a miss parses and stores. The
     * Kotlin engine ignores the cache (it is fast enough not to need one and
     * stays the plain reference path).
     */
    fun readCached(
        input: InputStream,
        path: String,
        cache: RustParseCache,
        config: OrgParseConfig = OrgParseConfig.DEFAULT,
    ): OrgDocument = when (val current = engine) {
        is RustOrgParserEngine -> {
            val bytes = input.readBytes()
            current.parseCached(cache, bytes, path, config)
        }

        else -> read(input, path, config)
    }

    /** The reader is **not** closed by this call. */
    fun read(
        reader: BufferedReader,
        path: String = "",
        config: OrgParseConfig = OrgParseConfig.DEFAULT,
    ): OrgDocument = OrgParser.parse(reader, path, config)

    /** Creates a lazy, re-opening source for [path]. */
    fun source(
        path: Path,
        documentPath: String = path.toString(),
    ): OrgDocumentSource = PathOrgDocumentSource(path, documentPath)
}
