package com.example.andromacs.core.settings

/**
 * Immutable snapshot of the folder-related settings (S-002 FR-3, T-012).
 *
 * @property folderUri selected SAF tree uri (`folder_uri`); `null` when the
 *   user has not chosen a folder yet.
 * @property folderRootId stable tree document id (`folder_root_id`), for
 *   example `primary:Org`. This is the **raw** `DocumentsContract` id and may
 *   contain `/`; mapping it to a mirror directory name is the mirror layer's
 *   job (T-016). `null` means it could not be derived — the folder is then
 *   identified by [folderUri] only (safe default, T-012).
 * @property lastScanAt epoch millis of the last successful scan
 *   (`last_scan_at`); `null` when the current folder has never been scanned.
 * @property mirrorEnabled background mirror sync switch (`mirror_enabled`,
 *   default `true`, T-020). Foreground scans/refreshes still sync the mirror.
 * @property emacsEngineEnabled optional Emacs engine switch (`emacs_engine_enabled`,
 *   default `false`, T-046). When off, the app uses `NoopEmacsEngine`.
 * @property emacsEngineCommand absolute executable path for the Emacs sidecar
 *   (`emacs_engine_command`, default `null` = not configured, T-046).
 * @property todoKeywords the TODO keyword set of the app in the Emacs format
 *   (`todo_keywords`, default `null` = the built-in set, S-021 FR-8): the
 *   keywords before the `|` separator are active, the ones after it are done.
 *   The file's own `#+TODO:` line wins over this value (S-021 FR-4).
 * @property tagsExcludeFromInheritance the tags that are **not** inherited by
 *   child headlines in org queries (`tags_exclude_from_inheritance`, S-054
 *   FR-2, T-300) — the Emacs format `org-tags-exclude-from-inheritance`
 *   (tags separated by whitespace). `null` (no key) = the Org default
 *   `ARCHIVE`; an empty string is a **valid** stored value and means "nothing
 *   is excluded, every tag is inherited" (Org `nil`) — unlike
 *   [todoKeywords] where an empty string means "the default".
 * @property gitHistoryEnabled local git history switch (`git_history_enabled`,
 *   default `true`, S-035 FR-D, T-193). Off means no auto-commits; the history
 *   is also unavailable while [mirrorEnabled] is off or no folder is selected.
 * @property fontSize UI font size (`font_size`, default [FontSize.M], S-043
 *   FR-1, T-251): scales the typography of every screen; M is the current
 *   look 1:1. Applied immediately and persisted across process death.
 * @property emacsBlockCursor block cursor of the editor (`emacs_block_cursor`,
 *   default `true`, S-047 FR-5, T-269): the caret is drawn as a translucent
 *   box over the character, like Emacs; off restores the thin Compose bar.
 *   Applied immediately and persisted across process death.
 * @property truncateLines editor long-line mode (`truncate_lines`, default
 *   `false` = wrap, S-048 FR-3, T-279): when on, long lines are not wrapped —
 *   the editor scrolls horizontally (`toggle-truncate-lines` in M-x), like
 *   Emacs `truncate-lines`. Applied immediately and persisted across process
 *   death.
 */
data class FolderSettings(
    val folderUri: String? = null,
    val folderRootId: String? = null,
    val lastScanAt: Long? = null,
    val mirrorEnabled: Boolean = true,
    val emacsEngineEnabled: Boolean = false,
    val emacsEngineCommand: String? = null,
    val todoKeywords: String? = null,
    val tagsExcludeFromInheritance: String? = null,
    val gitHistoryEnabled: Boolean = true,
    val fontSize: FontSize = FontSize.M,
    val emacsBlockCursor: Boolean = true,
    val truncateLines: Boolean = false,
) {
    /** `true` when a folder is selected (the root id may still be `null`). */
    val hasFolder: Boolean
        get() = folderUri != null
}
