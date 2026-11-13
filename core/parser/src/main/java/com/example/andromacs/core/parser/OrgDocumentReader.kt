package com.example.andromacs.core.parser

import java.io.BufferedReader
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path

/**
 * Random-access view over the **current** lines of an Org document (T-024).
 *
 * The source is used by the outline reader for lazy line ranges. The document is
 * always parsed by [OrgDocumentReader.engine] (the Rust core, ADR-0017).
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

    /** Parses the whole current document. */
    fun readDocument(keywords: TodoKeywordSet = TodoKeywordSet.DEFAULT): OrgDocument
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

    override fun readDocument(keywords: TodoKeywordSet): OrgDocument =
        OrgDocumentReader.read(file, path, keywords)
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

    override fun readDocument(keywords: TodoKeywordSet): OrgDocument {
        val text = TextLines.join(lines)
        val effective = OrgTodoKeywords.effectiveSet(text, keywords)
        return OrgDocumentReader.engine.parseText(text, path, effective.parseConfig)
    }
}

/**
 * Преобразование списка строк в текст для Rust-ядра.
 *
 * `joinToString("\n")` теряет **завершающую пустую строку**: `[a, b, ""]`
 * превратилось бы в `"a\nb\n"`, а это по правилам читателя две строки, не три.
 * Пустой документ (`[]`) остаётся пустым текстом (`0` строк), а документ из
 * одной пустой строки — это `"\n"` (одна строка).
 */
internal object TextLines {

    fun join(lines: List<String>): String {
        if (lines.isEmpty()) return ""
        val text = lines.joinToString("\n")
        return if (lines.last().isEmpty()) "$text\n" else text
    }
}

/**
 * Reads Org documents from paths/streams/readers (S-004 FR-9, T-024).
 *
 * The **engine** decides which parser builds the model (ADR-0016): the Rust
 * core when its native library is available, otherwise
 * [UnavailableOrgParserEngine], which throws [ParserUnavailableException]
 * (ADR-0017). There is no Kotlin fallback any more: the golden snapshots are
 * the semantic oracle, and both the cargo test and the JVM
 * [RustParserEngineTest] check the Rust output against them.
 *
 * All entry points read the complete content into memory and parse it with the
 * Rust core: a 1 MiB file takes 7–8 ms (ADR-0016), so the streaming Kotlin path
 * is gone. [read] for paths closes the reader it opened; the
 * `InputStream`/`BufferedReader` overloads leave ownership to the caller. Use
 * [source] when lazy line ranges are needed.
 */
object OrgDocumentReader {

    /**
     * The parser used by the app.
     *
     * Defaults to the Rust core when the native library could be loaded and
     * answers the probe, and to [UnavailableOrgParserEngine] otherwise (NFR-14 —
     * the app must not fall over when the library is missing). Tests may
     * replace it.
     */
    @Volatile
    var engine: OrgParserEngine = preferredEngine()
        set(value) {
            field = value
        }

    /** The engine the app starts with: Rust when it is available **and** works. */
    fun preferredEngine(): OrgParserEngine {
        if (!RustOrgParserEngine.isAvailable) return UnavailableOrgParserEngine
        // A library that loads but does not answer would break every parse:
        // probe it once with a tiny document and report unavailability
        // otherwise (NFR-14).
        return try {
            RustOrgParserEngine.parseText("* probe\n", "<probe>", OrgParseConfig.DEFAULT)
            RustOrgParserEngine
        } catch (_: Throwable) {
            UnavailableOrgParserEngine
        }
    }

    fun read(
        path: Path,
        documentPath: String = path.toString(),
        keywords: TodoKeywordSet = TodoKeywordSet.DEFAULT,
    ): OrgDocument {
        val text = String(Files.readAllBytes(path), StandardCharsets.UTF_8)
        val effective = OrgTodoKeywords.effectiveSet(text, keywords)
        return engine.parseText(text, documentPath, effective.parseConfig)
    }

    /** The input stream is **not** closed by this call. */
    fun read(
        input: InputStream,
        path: String = "",
        keywords: TodoKeywordSet = TodoKeywordSet.DEFAULT,
    ): OrgDocument {
        val text = String(input.readBytes(), StandardCharsets.UTF_8)
        val effective = OrgTodoKeywords.effectiveSet(text, keywords)
        return engine.parseText(text = text, path = path, config = effective.parseConfig)
    }

    /**
     * Reads and parses through the parse cache (S-015 FR-5).
     *
     * A cache hit skips the parse entirely; a miss parses and stores. When the
     * engine is unavailable the call throws [ParserUnavailableException] from
     * the engine itself.
     */
    fun readCached(
        input: InputStream,
        path: String,
        cache: RustParseCache,
        keywords: TodoKeywordSet = TodoKeywordSet.DEFAULT,
    ): OrgDocument {
        val current = engine
        val bytes = input.readBytes()
        val text = String(bytes, StandardCharsets.UTF_8)
        val effective = OrgTodoKeywords.effectiveSet(text, keywords)
        return if (current is RustOrgParserEngine) {
            current.parseCached(cache, bytes, path, effective.parseConfig)
        } else {
            current.parseText(text, path, effective.parseConfig)
        }
    }

    /** The reader is **not** closed by this call. */
    fun read(
        reader: BufferedReader,
        path: String = "",
        keywords: TodoKeywordSet = TodoKeywordSet.DEFAULT,
    ): OrgDocument {
        val text = reader.readText()
        val effective = OrgTodoKeywords.effectiveSet(text, keywords)
        return engine.parseText(text, path, effective.parseConfig)
    }

    /** Creates a lazy, re-opening source for [path]. */
    fun source(
        path: Path,
        documentPath: String = path.toString(),
    ): OrgDocumentSource = PathOrgDocumentSource(path, documentPath)
}
