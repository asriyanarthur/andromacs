package com.example.andromacs.core.io.mirror

import com.example.andromacs.core.io.ScanPath
import com.example.andromacs.core.io.StreamCopy
import com.example.andromacs.core.io.StreamDigest
import java.io.BufferedReader
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.BasicFileAttributes
import java.util.UUID

/**
 * File-based private mirror (S-003 FR-1/FR-8, T-016).
 *
 * Layout: `mirrorBaseDir/<rootIdToDirName(rootId)>/<relativePath>`.
 * Created with the app's `filesDir/mirror` in [com.example.andromacs.core.mirror.AndroidMirrorStore];
 * plain `java.io`/`java.nio` only, so it is fully unit-tested on the JVM
 * (ADR-0009).
 *
 * Safety contract:
 * - every relative path goes through [ScanPath.normalize] (`..`, absolute
 *   paths, empty segments, `\`, NUL are rejected);
 * - the canonical target must stay inside the canonical mirror root
 *   (defence in depth, also catches escaping symlinks);
 * - [clearAll] deletes only the computed root directory below the base;
 * - recursive deletion never follows symlinks.
 *
 * [writeAtomically]/[read] have streaming variants for large files (T-017);
 * [stageAtomically] lets the sync engine hash a copy before deciding whether
 * to replace the target (T-018).
 *
 * Not thread-safe: a sync worker should call it from one coroutine/thread.
 */
class MirrorStore(private val mirrorBaseDir: File) {

    init {
        if (mirrorBaseDir.exists()) {
            if (!mirrorBaseDir.isDirectory) {
                throw IOException("Mirror base is not a directory: $mirrorBaseDir")
            }
        } else if (!mirrorBaseDir.mkdirs() && !mirrorBaseDir.isDirectory) {
            throw IOException("Cannot create mirror base: $mirrorBaseDir")
        }
    }

    /** The (possibly not yet existing) mirror directory for [rootId]. */
    fun rootDir(rootId: String): File = rootDirFor(rootId)

    /** Creates and returns `mirror/<rootDir>/`, if needed. */
    fun ensureRoot(rootId: String): File = ensureDir(rootId, relativePath = "")

    /**
     * Creates [relativePath] as a directory below the root (empty path means
     * the root itself) and returns it.
     */
    fun ensureDir(rootId: String, relativePath: String): File {
        val target = resolve(rootId, relativePath, allowRoot = true)
        if (target.exists()) {
            if (!target.isDirectory) throw IOException("Mirror path is not a directory: $target")
            return target
        }
        if (!target.mkdirs() && !target.isDirectory) {
            throw IOException("Cannot create mirror directory: $target")
        }
        return target
    }

    /** Reads a mirrored file; the path must be a validated non-root path. */
    fun read(rootId: String, relativePath: String): ByteArray {
        val target = resolve(rootId, relativePath, allowRoot = false)
        if (!target.isFile) throw IOException("Mirror file not found: $target")
        return target.readBytes()
    }

    /**
     * Opens a mirrored file as UTF-8 text (T-113), without loading it into
     * memory (NFR-07). A leading BOM is skipped, as in
     * `EditorBuffer.fromBytes`; malformed UTF-8 is reported as an
     * [IOException] instead of being silently replaced.
     *
     * The caller owns the reader and must close it (prefer `use { }`).
     */
    fun openReader(rootId: String, relativePath: String): BufferedReader {
        val target = resolve(rootId, relativePath, allowRoot = false)
        if (!target.isFile) throw IOException("Mirror file not found: $target")
        val decoder = StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        val reader = BufferedReader(InputStreamReader(FileInputStream(target), decoder))
        reader.skipBom()
        return reader
    }

    /**
     * Streams the lines of a mirrored file (UTF-8, BOM skipped), mirroring the
     * streaming write variant (T-113). The reader is closed when the sequence
     * is exhausted or the consuming loop stops.
     */
    fun readLines(rootId: String, relativePath: String): Sequence<String> = sequence {
        openReader(rootId, relativePath).use { reader ->
            reader.lineSequence().forEach { line -> yield(line) }
        }
    }

    private fun BufferedReader.skipBom() {
        mark(1)
        val first = read()
        if (first != BOM_CODE_POINT) reset()
    }

    /**
     * Lists regular files in the mirror root as `/`-separated relative paths
     * (T-019 orphan cleanup). Symlinks and directories are not returned;
     * the manifest (`state.tsv`) and temp files are included, so callers decide
     * what to keep.
     *
     * @return sorted paths; empty when the root does not exist
     */
    fun listRelativeFiles(rootId: String): List<String> {
        val root = rootDirFor(rootId)
        if (!root.exists()) return emptyList()

        val rootPath = root.toPath()
        val files = mutableListOf<String>()
        Files.walkFileTree(
            rootPath,
            object : SimpleFileVisitor<Path>() {
                override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                    if (attrs.isRegularFile) {
                        val relative = rootPath.relativize(file).toString()
                            .replace(File.separatorChar, '/')
                        if (ScanPath.normalize(relative) == relative) {
                            files += relative
                        }
                    }
                    return FileVisitResult.CONTINUE
                }
            },
        )
        return files.sorted()
    }

    /**
     * Writes [content] to `relativePath` atomically.
     *
     * @return the written file
     */
    fun writeAtomically(rootId: String, relativePath: String, content: ByteArray): File =
        writeAtomically(rootId, relativePath, ByteArrayInputStream(content))

    /**
     * Streams [input] into the mirror atomically (8 KiB buffer). The input
     * stream is **not** closed — the caller owns it.
     *
     * On any read/write failure the previous target is untouched.
     *
     * @return the written file
     */
    fun writeAtomically(rootId: String, relativePath: String, input: InputStream): File =
        stageAtomically(rootId, relativePath, input).use { staged -> staged.commit() }

    /**
     * Streams [input] to a temporary sibling and computes its SHA-256/size,
     * **without touching the target** (T-018). The caller must call
     * [StagedMirrorWrite.commit] to atomically replace the target, or
     * [StagedMirrorWrite.close] to discard the staged copy.
     *
     * This lets the sync engine hash a copy once and decide whether the
     * content actually changed; an interrupted stage leaves the old mirror
     * file intact.
     *
     * The input stream is not closed.
     */
    fun stageAtomically(
        rootId: String,
        relativePath: String,
        input: InputStream,
    ): StagedMirrorWrite {
        val root = rootDirFor(rootId)
        val target = resolve(rootId, relativePath, allowRoot = false)
        val parent = target.parentFile
            ?: throw IllegalArgumentException("Mirror file has no parent: $target")
        if (!parent.exists() && !parent.mkdirs() && !parent.isDirectory) {
            throw IOException("Cannot create mirror directory: $parent")
        }

        val temporary = File(parent, ".${target.name}.tmp-${UUID.randomUUID()}")
        ensureInsideRoot(root, temporary)
        try {
            val digest = FileOutputStream(temporary).use { output ->
                val result = StreamCopy.copyHashing(input, output)
                output.flush()
                // Best-effort durability before the rename; the mirror is
                // rebuildable (S-003), so a failure here still fails loudly.
                output.fd.sync()
                result
            }
            return StagedMirrorWrite(temporary = temporary, target = target, digest = digest)
        } catch (error: Throwable) {
            Files.deleteIfExists(temporary.toPath())
            throw error
        }
    }

    /**
     * Deletes a file or a directory (recursively, without following symlinks).
     * The mirror root itself cannot be deleted this way — use [clearAll].
     *
     * @return `true` when something existed and was deleted
     */
    fun deletePath(rootId: String, relativePath: String): Boolean {
        val target = resolve(rootId, relativePath, allowRoot = false)
        if (!target.exists()) return false
        deleteRecursively(target)
        return true
    }

    /**
     * Deletes the whole mirror directory for [rootId] (S-003 FR-8, rebuildable
     * mirror). Only the computed directory below [mirrorBaseDir] is touched.
     *
     * @return `true` when a mirror existed and was deleted
     */
    fun clearAll(rootId: String): Boolean {
        val root = rootDirFor(rootId)
        if (!root.exists()) return false
        deleteRecursively(root)
        return true
    }

    private fun resolve(rootId: String, relativePath: String, allowRoot: Boolean): File {
        val root = rootDirFor(rootId)
        val normalized = ScanPath.normalize(relativePath)
            ?: throw IllegalArgumentException("Unsafe mirror path: $relativePath")
        if (normalized.isEmpty()) {
            if (!allowRoot) {
                throw IllegalArgumentException("Mirror path must not be the root")
            }
            return root
        }

        var target = root
        for (segment in normalized.split('/')) {
            target = File(target, segment)
        }
        ensureInsideRoot(root, target)
        return target
    }

    private fun rootDirFor(rootId: String): File {
        val dirName = rootIdToDirName(rootId)
            ?: throw IllegalArgumentException("Blank mirror root id")
        val root = File(mirrorBaseDir, dirName)
        ensureInsideBase(root)
        return root
    }

    private fun ensureInsideBase(candidate: File) {
        val base = mirrorBaseDir.canonicalFile
        val canonical = candidate.canonicalFile
        if (canonical != base && !canonical.path.startsWith(base.path + File.separator)) {
            throw IllegalArgumentException("Mirror root escapes base: $candidate")
        }
    }

    private fun ensureInsideRoot(root: File, candidate: File) {
        val canonicalRoot = root.canonicalFile
        val canonicalCandidate = candidate.canonicalFile
        if (canonicalCandidate != canonicalRoot &&
            !canonicalCandidate.path.startsWith(canonicalRoot.path + File.separator)
        ) {
            throw IllegalArgumentException("Mirror path escapes root: $candidate")
        }
    }

    /**
     * Deletes [target] recursively. `Files.walkFileTree` without `FOLLOW_LINKS`
     * visits symlinks as files, so links are removed but their targets are not.
     */
    private fun deleteRecursively(target: File) {
        Files.walkFileTree(
            target.toPath(),
            object : SimpleFileVisitor<Path>() {
                override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                    Files.deleteIfExists(file)
                    return FileVisitResult.CONTINUE
                }

                override fun postVisitDirectory(
                    directory: Path,
                    error: IOException?,
                ): FileVisitResult {
                    if (error != null) throw error
                    Files.deleteIfExists(directory)
                    return FileVisitResult.CONTINUE
                }
            },
        )
    }
}

/**
 * A mirror write staged in a temporary sibling (T-018).
 *
 * The copy is already flushed to disk and hashed ([digest]). Call [commit] to
 * atomically replace the target, or [close] to discard the staged copy. The
 * class is an [AutoCloseable], so `use { }` discards on exceptions and
 * cancellation unless [commit] was called.
 */
class StagedMirrorWrite internal constructor(
    private val temporary: File,
    private val target: File,
    val digest: StreamDigest,
) : AutoCloseable {

    /** The final mirror file (not updated until [commit]). */
    val file: File
        get() = target

    private var finished = false

    /** Atomically replaces the target with the staged copy. */
    fun commit(): File {
        check(!finished) { "Staged mirror write is already finished: $target" }
        moveAtomically(temporary, target)
        finished = true
        return target
    }

    /** Discards the staged copy; harmless after [commit]. */
    override fun close() {
        if (!finished) {
            Files.deleteIfExists(temporary.toPath())
            finished = true
        }
    }
}

/** Unicode byte-order mark (`U+FEFF`); UTF-8 encodes it as `EF BB BF`. */
private const val BOM_CODE_POINT = 0xFEFF

private fun moveAtomically(temporary: File, target: File) {
    try {
        Files.move(
            temporary.toPath(),
            target.toPath(),
            StandardCopyOption.ATOMIC_MOVE,
            StandardCopyOption.REPLACE_EXISTING,
        )
    } catch (unsupported: AtomicMoveNotSupportedException) {
        Files.move(
            temporary.toPath(),
            target.toPath(),
            StandardCopyOption.REPLACE_EXISTING,
        )
    }
}
