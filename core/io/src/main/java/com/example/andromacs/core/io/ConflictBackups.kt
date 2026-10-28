package com.example.andromacs.core.io

/**
 * Reserved mirror location for "use mine" recovery copies (T-030).
 *
 * When the user explicitly overwrites an externally changed file, the app
 * first stores the **external** version inside the private mirror so nothing
 * is silently lost. The directory is inside the mirror root but excluded from
 * orphan cleanup (it is not part of the synced manifest).
 */
object ConflictBackups {

    /** Reserved top-level mirror directory; never part of the SAF scan. */
    const val DIRECTORY: String = ".conflict-backups"

    /**
     * Mirror-relative path for a recovery copy:
     * `<DIRECTORY>/<dir>/<name>.conflict-<UTC>.org`.
     */
    fun relativePath(relativePath: String, timestampEpochMillis: Long): String {
        val safe = ScanPath.normalize(relativePath)
            ?: throw IllegalArgumentException("Unsafe relative path: $relativePath")
        require(safe.isNotEmpty()) { "Conflict backup path must not be empty" }
        val directory = safe.substringBeforeLast('/', "")
        val name = conflictCopyName(safe.substringAfterLast('/'), timestampEpochMillis)
        return if (directory.isEmpty()) {
            "$DIRECTORY/$name"
        } else {
            "$DIRECTORY/$directory/$name"
        }
    }
}
