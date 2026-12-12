package com.example.andromacs.feature.occur

import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.feature.buffer.OccurSnapshot
import com.example.andromacs.ui.navigation.Screen

/**
 * Pure jump mapping of an occur match (S-041 FR-O4, T-239). JVM-tested
 * without Compose; the source buffer being killed does NOT change the
 * target — the pushed screen reopens the file at the line (FR-O6 default,
 * OQ-S041-6): the outline/editor routes load from the mirror and AppRoot
 * re-registers the buffer on the top change.
 */
object OccurNavigation {

    /** Every match opens the same editor at its source line, without narrowing. */
    fun jumpTarget(snapshot: OccurSnapshot, line: Int): Screen =
        Screen.Editor(snapshot.sourcePath, initialStartLine = line, initialFocus = false)
}

/**
 * Freshness probe of an occur snapshot (S-041 FR-O6, T-239): the results are
 * a STATIC snapshot; the banner «Результаты могли устареть — повторите
 * occur» shows when the source changed after the scan. Pure, JVM-tested.
 *
 * Rules (no false positives from a mere outline refresh — only a moved
 * mirror revision counts, and a save legitimately moves it):
 * 1. the mirror revision moved since the scan (both known) → stale;
 * 2. editor source only:
 *    - the live buffer is gone (kill/eviction): a dirty scan can no longer
 *      be verified → stale; a clean scan stays fresh only while the current
 *      revision is known (rule 1 already caught a move);
 *    - the dirty flag flipped since the scan (save/discard of a dirty scan,
 *      new edits after a clean scan) → stale;
 *    - a dirty scan whose buffer is still dirty: any matched line that no
 *      longer reads the same (edits shifted/changed the results) → stale.
 *
 * @param currentRevision current mirror revision of the source file
 *   (`null` — unknown: no revision-based staleness, avoid false positives)
 * @param editorBuffer the LIVE editor buffer of the source (editor source
 *   only; `null` — no live buffer / outline source)
 */
object OccurFreshness {

    fun isStale(
        snapshot: OccurSnapshot,
        currentRevision: Long?,
        editorBuffer: EditorBuffer?,
    ): Boolean {
        // S-065 FR-5 (T-368): отказ apply без доступного источника для
        // перескана — снапшот явно помечен, баннер показывают старые строки.
        if (snapshot.stale) return true
        val scanRevision = snapshot.sourceRevision
        if (scanRevision != null && currentRevision != null && scanRevision != currentRevision) {
            return true
        }
        val scanWasDirty = scanRevision == null
        if (editorBuffer == null) {
            return scanWasDirty || currentRevision == null
        }
        if (editorBuffer.isDirty != scanWasDirty) return true
        if (scanWasDirty) {
            return snapshot.matches.any { match ->
                // T-376 partial narrowing: text is only the visible prefix;
                // freshness guards the COMPLETE scan-time source line, so an
                // unchanged partial row is fresh and a hidden-tail edit is stale.
                editorBuffer.lines.getOrNull(match.line) != match.sourceText
            }
        }
        return false
    }
}