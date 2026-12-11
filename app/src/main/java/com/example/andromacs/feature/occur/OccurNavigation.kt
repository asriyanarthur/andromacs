package com.example.andromacs.feature.occur

import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.parser.HeadlineOwner
import com.example.andromacs.core.parser.OrgDocument
import com.example.andromacs.feature.buffer.BufferView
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

    /**
     * Target screen of a tap on the match at [line] (absolute 0-based).
     *
     * - outline source: the deepest headline owning the line (the reused
     *   S-020 FR-B5 function [HeadlineOwner.ownerOf], model ranges — never
     *   recomputed), opened **scroll-only, WITHOUT narrowing**
     *   (`initialFocus = false`, S-032 FR-B2 precedent; S-041 FR-O4 ред. M54
     *   dogfood, T-242 — owner's remark: the auto-narrowing was visible and
     *   forced two «Назад» presses). With no narrowing the system Back pops
     *   straight to `*Occur*` in ONE step. A line outside every headline
     *   (preamble) opens the file WITHOUT a position;
     * - editor source: the editor at the match line — the existing
     *   `initialStartLine` mechanism centers the window and puts the cursor
     *   at the line start (S-029 FR-4);
     * - [document] is the CURRENT source document (outline source only);
     *   `null` (unreadable/killed source) falls back to no position —
     *   best-effort jump of a stale snapshot (FR-O6).
     */
    fun jumpTarget(snapshot: OccurSnapshot, line: Int, document: OrgDocument?): Screen =
        when (snapshot.sourceView) {
            BufferView.EDITOR -> Screen.Editor(snapshot.sourcePath, initialStartLine = line)
            BufferView.OUTLINE -> {
                val owner = document?.let { HeadlineOwner.ownerOf(it, line) }
                if (owner != null) {
                    Screen.Outline(
                        path = snapshot.sourcePath,
                        initialStartLine = owner.startLine,
                        initialFocus = false,
                    )
                } else {
                    Screen.Outline(snapshot.sourcePath)
                }
            }
        }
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
        if (snapshot.sourceView != BufferView.EDITOR) return false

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