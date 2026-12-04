package com.example.andromacs.core.settings

/**
 * Persisted settings for the SAF folder selection (S-002 FR-3, T-012).
 *
 * The interface exists so that [com.example.andromacs.feature.files.FolderSetupViewModel]
 * can be tested on the JVM with an in-memory fake instead of DataStore
 * (see docs/13-testing-strategy.md).
 */
interface FolderSettingsRepository {

    /**
     * Reads the full snapshot: `folder_uri`, `folder_root_id`, `last_scan_at`.
     * Missing keys come back as `null`.
     */
    suspend fun readFolderSettings(): FolderSettings

    /**
     * Persists a folder selection: `folder_uri` and `folder_root_id`.
     *
     * `last_scan_at` is reset, because a newly selected folder has not been
     * scanned yet. [rootId] may be `null` when the provider does not expose a
     * tree document id; the folder is then identified by [uri] only.
     */
    suspend fun saveFolder(uri: String, rootId: String?)

    /**
     * Records the timestamp of the last successful scan of the current folder.
     *
     * Written by the scanner (T-013) and read by the UI/sync status (T-014+).
     */
    suspend fun writeLastScanAt(epochMillis: Long)

    /**
     * Enables/disables **background** mirror sync (`mirror_enabled`, T-020).
     * Foreground scans/refreshes keep syncing regardless; the worker returns
     * success without work when disabled.
     */
    suspend fun writeMirrorEnabled(enabled: Boolean)

    /**
     * Enables/disables the optional Emacs engine (`emacs_engine_enabled`, T-046).
     * Default is `false` (ADR-0005): base file/outline/editor/agenda flows never
     * depend on the engine.
     */
    suspend fun writeEmacsEngineEnabled(enabled: Boolean)

    /**
     * Stores the absolute executable path of the Emacs sidecar
     * (`emacs_engine_command`, T-046); `null` clears it. The value is never
     * interpreted by a shell.
     */
    suspend fun writeEmacsEngineCommand(command: String?)

    /**
     * Stores the TODO keyword set of the app (`todo_keywords`, S-021 FR-8).
     *
     * The value is the Emacs format: `TODO NEXT WAITING | DONE CANCELLED` —
     * the keywords before `|` are active, the ones after it are done. `null`
     * or an empty string restores the built-in set.
     */
    suspend fun writeTodoKeywords(keywords: String?)

    /**
     * Stores the tags that are **not** inherited by child headlines in org
     * queries (`tags_exclude_from_inheritance`, S-054 FR-2, T-300).
     *
     * The value is the Emacs format: `ARCHIVE project` — tags separated by
     * whitespace. `null` removes the key (the Org default `ARCHIVE` applies);
     * an **empty string is stored as is** and means "nothing is excluded"
     * (Org `nil`), unlike [writeTodoKeywords] where an empty string restores
     * the built-in set.
     */
    suspend fun writeTagsExcludeFromInheritance(value: String?)

    /**
     * Enables/disables the local git history of org files
     * (`git_history_enabled`, default `true`, S-035 FR-D, T-193).
     *
     * When off, no commits are created; the history screen shows the
     * "history is off" state. History is additionally unavailable while the
     * mirror is disabled or no folder is selected.
     */
    suspend fun writeGitHistoryEnabled(enabled: Boolean)

    /**
     * Stores the UI font size (`font_size`, S-043 FR-1, T-251). The theme
     * observes the DataStore and applies the new scale immediately, without a
     * restart; [FontSize.M] (the default look) removes the key.
     */
    suspend fun writeFontSize(size: FontSize)

    /**
     * Enables/disables the Emacs-style block cursor of the editor
     * (`emacs_block_cursor`, default `true`, S-047 FR-5, T-269). The editor
     * observes the DataStore and redraws the caret immediately; `true` (the
     * default look) removes the key.
     */
    suspend fun writeEmacsBlockCursor(enabled: Boolean)

    /**
     * Enables/disables the `truncate-lines` display mode of the editor
     * (`truncate_lines`, default `false` = wrap, S-048 FR-3, T-279). The
     * editor observes the DataStore and re-lays out long lines immediately;
     * `false` (the default look) removes the key.
     */
    suspend fun writeTruncateLines(enabled: Boolean)
}
