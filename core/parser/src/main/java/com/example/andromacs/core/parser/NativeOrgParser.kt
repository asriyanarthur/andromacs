package com.example.andromacs.core.parser

/**
 * The JNI bridge to the Rust parser core (ADR-0016, S-015 FR-6).
 *
 * The native library is `liborg_parser.so` (Android) / `liborg_parser.dylib`
 * (JVM tests). There is no Kotlin fallback any more (ADR-0017): when the library
 * cannot be loaded, [OrgDocumentReader] uses [UnavailableOrgParserEngine] and
 * the reason is recorded in the diagnostics log (NFR-14).
 *
 * The document travels as one binary blob (bincode, fixed-width little-endian)
 * — see [FlatDocumentCodec] for the format. One call, one array: the tree
 * never crosses the boundary node by node.
 */
object NativeOrgParser {

    private const val LIBRARY_NAME = "org_parser"

    /**
     * The absolute path of the native library, used by the JVM tests (the
     * library is built by cargo, outside the Gradle build).
     */
    const val EXPLICIT_LIBRARY_PROPERTY = "andromacs.native.lib"

    @Volatile
    private var loaded: Boolean = false

    @Volatile
    private var failure: String? = null

    /** `true` when the native core is loaded and can be used. */
    val isAvailable: Boolean
        get() = load()

    /** The reason the library could not be loaded, if any. */
    val loadFailure: String?
        get() {
            load()
            return failure
        }

    /** The version of the native core, or `null` when it is not available. */
    fun version(): String? = if (load()) nativeVersion() else null

    private fun load(): Boolean {
        if (loaded) return true
        failure?.let { return false }
        synchronized(this) {
            if (loaded) return true
            failure?.let { return false }
            return try {
                // On Android the library comes from the APK (`jniLibs`); in the
                // JVM tests it is built by cargo and pointed at by a system
                // property, because `java.library.path` cannot be changed after
                // the JVM has started.
                val explicit = System.getProperty(EXPLICIT_LIBRARY_PROPERTY)
                if (explicit.isNullOrBlank()) {
                    System.loadLibrary(LIBRARY_NAME)
                } else {
                    loadExplicit(explicit)
                }
                loaded = true
                true
            } catch (error: UnsatisfiedLinkError) {
                failure = error.message ?: "the native parser library could not be loaded"
                false
            }
        }
    }

    /**
     * Загружает host-библиотеку по явному пути (JVM-тесты).
     *
     * Robolectric запускает тесты в собственном classloader'е: JVM разрешает
     * загрузить один и тот же файл библиотеки только один раз, поэтому вторая
     * загрузка падает с «already loaded in another classloader». Для тестов это
     * лечится копией файла с уникальным именем — у каждого classloader'а свой
     * экземпляр. В приложении (одна копия класса) конфликта не бывает.
     */
    private fun loadExplicit(path: String) {
        try {
            System.load(path)
        } catch (conflict: UnsatisfiedLinkError) {
            if (conflict.message?.contains("already loaded in another classloader") != true) {
                throw conflict
            }
            val source = java.nio.file.Path.of(path)
            val suffix = source.fileName.toString().substringAfterLast('.', "tmp")
            val copy = java.nio.file.Files.createTempFile("liborg_parser-", ".$suffix")
            java.nio.file.Files.copy(
                source,
                copy,
                java.nio.file.StandardCopyOption.REPLACE_EXISTING,
            )
            copy.toFile().deleteOnExit()
            System.load(copy.toAbsolutePath().toString())
        }
    }

    /**
     * Parses UTF-8 [content] and returns the flat document blob.
     *
     * @throws UnsatisfiedLinkError when the native core is not available.
     */
    fun parseToBlob(content: ByteArray, path: String, todoKeywords: List<String>): ByteArray {
        check(load()) { "the native parser library is not available" }
        return nativeParse(content, path, todoKeywords.toTypedArray())
    }

    /** Parses the file at [filePath] and returns the flat document blob. */
    fun parseFileToBlob(
        filePath: String,
        documentPath: String,
        todoKeywords: List<String>,
    ): ByteArray {
        check(load()) { "the native parser library is not available" }
        return nativeParseFile(filePath, documentPath, todoKeywords.toTypedArray())
    }

    /**
     * Parses UTF-8 [content] through the parse cache (S-015 FR-5): a hit
     * returns the stored document, a miss parses and stores it. The cache is
     * derived data — a failed write never fails the call.
     */
    fun parseCachedToBlob(
        cacheFile: String,
        content: ByteArray,
        contentHash: String,
        path: String,
        todoKeywords: List<String>,
    ): ByteArray {
        check(load()) { "the native parser library is not available" }
        return nativeParseCached(
            cacheFile,
            content,
            contentHash,
            path,
            todoKeywords.toTypedArray(),
        )
    }

    /**
     * Incrementally re-parses after the inclusive range `[first, last]` of the
     * **new** document was replaced by [newLines]; [sourceLines] is the
     * complete new document (S-015 FR-4).
     */
    fun reparseToBlob(
        oldBlob: ByteArray,
        first: Int,
        last: Int,
        newLines: List<String>,
        sourceLines: List<String>,
        path: String,
        todoKeywords: List<String>,
    ): ByteArray {
        check(load()) { "the native parser library is not available" }
        return nativeReparse(
            oldBlob,
            first,
            last,
            newLines.toTypedArray(),
            sourceLines.toTypedArray(),
            path,
            todoKeywords.toTypedArray(),
        )
    }

    /** The tables/lists/export-keyword facts of a document (T-084/T-085). */
    fun syntaxFactsToBlob(content: ByteArray): ByteArray {
        check(load()) { "the native parser library is not available" }
        return nativeSyntaxFacts(content)
    }

    private external fun nativeParse(
        content: ByteArray,
        path: String,
        todoKeywords: Array<String>,
    ): ByteArray

    private external fun nativeParseFile(
        filePath: String,
        documentPath: String,
        todoKeywords: Array<String>,
    ): ByteArray

    private external fun nativeParseCached(
        cacheFile: String,
        content: ByteArray,
        contentHash: String,
        path: String,
        todoKeywords: Array<String>,
    ): ByteArray

    private external fun nativeReparse(
        oldBlob: ByteArray,
        first: Int,
        last: Int,
        newLines: Array<String>,
        sourceLines: Array<String>,
        path: String,
        todoKeywords: Array<String>,
    ): ByteArray

    private external fun nativeSyntaxFacts(content: ByteArray): ByteArray

    private external fun nativeVersion(): String
}
