package com.example.andromacs.core.parser

/**
 * Pure mapping of a `#+STARTUP:` visibility to the initial [FoldingState]
 * (S-040 FR-2, T-231).
 *
 * - `null` / [StartupVisibility.Content] / [StartupVisibility.ShowAll] →
 *   expanded tree (`content` hides bodies in Emacs, but the app has no
 *   separate body hiding — S-040 §3, the body follows the row, S-018);
 * - [StartupVisibility.Overview] → [FoldingState.collapseAll] (every parent);
 * - [StartupVisibility.ShowLevels] with `n` → every **parent** with
 *   `level >= n` is collapsed, so headlines of levels 1…n stay visible.
 *
 * Leaves are never collapsed (they have nothing to hide). The function is
 * pure: it allocates only the key set and never mutates the document.
 */
object StartupFolding {

    fun initial(document: OrgDocument, visibility: StartupVisibility?): FoldingState =
        when (visibility) {
            null,
            StartupVisibility.Content,
            StartupVisibility.ShowAll,
            -> FoldingState()

            StartupVisibility.Overview -> FoldingState().collapseAll(document)

            is StartupVisibility.ShowLevels -> {
                val keys = mutableSetOf<FoldingKey>()
                fun visit(headline: Headline) {
                    if (headline.children.isNotEmpty() && headline.level >= visibility.levels) {
                        keys += FoldingKey.of(headline)
                    }
                    headline.children.forEach(::visit)
                }
                document.roots.forEach(::visit)
                FoldingState(collapsed = keys)
            }
        }
}
