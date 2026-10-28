package com.example.andromacs.core.io.mirror

import com.example.andromacs.core.io.ScanPath
import com.example.andromacs.core.io.StreamCopy
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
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
 * the byte-array methods stay for small payloads and tests.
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
     * Writes [content] to `relativePath` atomically: a temporary sibling is
     * written, flushed and moved over the target (with a non-atomic fallback
     * for filesystems that do not support atomic moves).
     *
     * @return the written file
     */
    fun writeAtomically(rootId: String, relativePath: String, content: ByteArray): File =
        writeAtomically(rootId, relativePath) { output -> output.write(content) }

    /**
     * Streams [input] into the mirror atomically (8 KiB buffer). The input
     * stream is **not** closed — the caller owns it.
     *
     * On any read/write failure the previous target is untouched: the copy goes
     * to a temporary sibling which is deleted (S-003 §6, T-017).
     *
     * @return the written file
     */
    fun writeAtomically(rootId: String, relativePath: String, input: InputStream): File =
        writeAtomically(rootId, relativePath) { output -> StreamCopy.copy(input, output) }

    private fun writeAtomically(
        rootId: String,
        relativePath: String,
        writeBody: (OutputStream) -> Unit,
    ): File {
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
            FileOutputStream(temporary).use { output ->
                writeBody(output)
                output.flush()
                // Best-effort durability before the rename; the mirror is
                // rebuildable (S-003), so a failure here still fails loudly.
                output.fd.sync()
            }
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
            return target
        } finally {
            if (temporary.exists()) {
                Files.deleteIfExists(temporary.toPath())
            }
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
