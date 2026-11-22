package com.example.andromacs.core.io.mirror

import java.io.File
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes

/**
 * The mirror's Emacs export temp directory (ADR-0023 §3, T-096).
 *
 * `export/run` writes its result into a NEW file inside `<root>/.exports/`
 * (the app generates the unique name); the app hands the file to the user
 * through SAF and deletes it afterwards. The directory is deliberately
 * outside the manifest: [MirrorOrphans] keeps it, the engine's file scan
 * skips dot-directories, and [cleanup] removes leftovers at app start.
 *
 * Pure `java.io`/`java.nio` (ADR-0009), JVM-testable without Android.
 */
object EmacsExportTemps {

    /** Directory name below every mirror root; the only place export writes. */
    const val DIRECTORY: String = ".exports"

    /**
     * Deletes the `.exports/` directory of every mirror root below
     * [mirrorBaseDir] (app-start cleanup of interrupted exports, T-096).
     *
     * Only computed `.exports` directories are touched — never a user file,
     * never the mirror roots themselves; recursive deletion does not follow
     * symlinks (same rule as [MirrorStore]). A missing base is a no-op.
     *
     * @return the number of `.exports` directories deleted
     */
    fun cleanup(mirrorBaseDir: File): Int {
        if (!mirrorBaseDir.isDirectory) return 0
        val roots = mirrorBaseDir.listFiles { file -> file.isDirectory } ?: return 0
        var deleted = 0
        for (root in roots) {
            val exports = File(root, DIRECTORY)
            if (!exports.exists()) continue
            try {
                deleteRecursively(exports)
                deleted++
            } catch (_: IOException) {
                // Best-effort: a locked/undeletable leftover must not block
                // app start; the next cleanup retries.
            }
        }
        return deleted
    }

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
