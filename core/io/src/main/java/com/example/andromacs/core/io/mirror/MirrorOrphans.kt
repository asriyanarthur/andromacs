package com.example.andromacs.core.io.mirror

import com.example.andromacs.core.io.ConflictBackups

/**
 * Orphan policy for the private mirror (S-003 FR-7/FR-8, T-019).
 *
 * A mirror file is an **orphan** when it exists on disk but has no manifest
 * entry. Orphans appear when:
 * - SAF deleted a file (T-018 removes the manifest entry but deliberately
 *   keeps the mirror copy for one sync, so a user can notice an accidental
 *   external deletion);
 * - a previous sync was interrupted after committing a file but before writing
 *   the manifest (the next sync re-copies/tracks it or cleans it);
 * - the manifest was lost/corrupted (rebuildable mirror).
 *
 * [find] is pure: the sync engine lists mirror files, passes tracked paths and
 * paths that must be kept this round (fresh deletions), and deletes the result.
 * The engine only runs this after a **complete** scan, because an unreadable
 * directory would otherwise make its files look orphaned.
 */
object MirrorOrphans {

    /**
     * @param mirrorFiles files present in the mirror (relative paths)
     * @param trackedPaths paths currently present in the manifest
     * @param keepPaths paths to preserve this round (fresh deletions, state file)
     * @return sorted relative paths safe to delete
     */
    fun find(
        mirrorFiles: Collection<String>,
        trackedPaths: Set<String>,
        keepPaths: Set<String> = emptySet(),
    ): List<String> = mirrorFiles
        .filter { path ->
            path !in trackedPaths &&
                path !in keepPaths &&
                // T-030: "use mine" recovery copies are intentionally outside
                // the manifest and must survive orphan cleanup.
                !path.startsWith("${ConflictBackups.DIRECTORY}/") &&
                // T-096 (ADR-0023 §3): Emacs export temp files are written by
                // the engine into `.exports/' and handed to the user through
                // SAF; they are deliberately untracked and must survive a
                // sync until the app deletes them.
                !path.startsWith("${EmacsExportTemps.DIRECTORY}/")
        }
        .sorted()
}
