package com.example.andromacs.feature.editor

import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.editor.MotionDocument
import com.example.andromacs.core.parser.Headline
import com.example.andromacs.core.parser.OrgDocument

/**
 * Outcome of the explicit subtree commands of the editor (T-388 AC-5,
 * S-066 FR-13): [OK] — one buffer change (or, for a copy, none);
 * [NO_HEADLINE] — the point is before the first headline or the tree has no
 * such headline, the buffer is untouched; [NO_SIBLING] — nothing to swap
 * with in that direction; [STALE_PARSE] — the buffer changed while the
 * command waited for its parse, ADR-0027 §5 refuses a stale operation.
 */
enum class OrgSubtreeResult { OK, NO_HEADLINE, NO_SIBLING, STALE_PARSE }

/**
 * The explicit Org subtree commands of the editor (T-388, S-066 FR-13,
 * ADR-0027 §5). Deleting or moving a subtree — folded or not — is allowed
 * only through these commands and only on the parse of the current buffer
 * version; they use the canonical subtree source range and the ordinary
 * buffer/undo/save path. Pure lookups over the parse, no I/O.
 */
internal object EditorOrgSubtree {

    /** The headline of [document] that starts on [headlineLine], or `null`. */
    fun headlineAt(document: OrgDocument, headlineLine: Int): Headline? {
        fun find(headlines: List<Headline>): Headline? {
            for (headline in headlines) {
                if (headline.startLine == headlineLine) return headline
                find(headline.children)?.let { return it }
            }
            return null
        }
        return find(document.roots)
    }

    /** Siblings of [headline] in document order: the children of its parent, or the roots. */
    fun siblings(document: OrgDocument, headline: Headline): List<Headline> {
        fun find(parent: Headline): List<Headline>? {
            val direct = parent.children
            if (direct.any { it.startLine == headline.startLine && it.level == headline.level }) return direct
            return direct.firstNotNullOfOrNull { find(it) }
        }
        if (document.roots.any { it.startLine == headline.startLine && it.level == headline.level }) return document.roots
        return document.roots.firstNotNullOfOrNull { find(it) } ?: emptyList()
    }

    /**
     * Canonical source range of the subtree of [headline]: `[startLine,
     * endLine)` in LF offsets of [motion] — every hidden byte included, the
     * decoration «…» never (it is not in the source).
     */
    fun range(headline: Headline, lineCount: Int, motion: MotionDocument): IntRange {
        val from = motion.lineStartOffset(headline.startLine)
        val to = motion.lineStartOffset(headline.endLine.coerceAtMost(lineCount))
        return from until to
    }

    fun text(buffer: EditorBuffer, range: IntRange): String =
        buffer.editableTextView().subSequence(range.first, range.last + 1).toString()

    /**
     * The edit of one move: the moved subtree swaps places with its
     * [sibling] — adjacent siblings are contiguous, so the union of the two
     * ranges is replaced by the same two blocks in the other order. ONE
     * range edit, hence one undo step.
     */
    fun swapEdit(buffer: EditorBuffer, moved: Headline, sibling: Headline, motion: MotionDocument): EditorBuffer.RangeEdit {
        val first = if (moved.startLine < sibling.startLine) moved else sibling
        val second = if (first === moved) sibling else moved
        val firstRange = range(first, buffer.lineCount, motion)
        val secondRange = range(second, buffer.lineCount, motion)
        val secondText = text(buffer, secondRange)
        val firstText = text(buffer, firstRange)
        // The old second block may be EOF WITHOUT a final newline. Once another
        // block follows it, it needs a separator; the moved first block must then
        // give up its old trailing LF, or the swap would invent a final newline.
        val needsSeparator = secondText.isNotEmpty() && !secondText.endsWith('\n')
        val movedFirst = if (needsSeparator && firstText.endsWith('\n')) {
            firstText.dropLast(1)
        } else {
            firstText
        }
        return EditorBuffer.RangeEdit(
            firstRange.first,
            // Adjacent siblings are contiguous: the union is one span.
            (secondRange.last + 1).coerceAtLeast(firstRange.last + 1),
            secondText + (if (needsSeparator) "\n" else "") + movedFirst,
        )
    }

    /**
     * Line the moved headline starts on after [swapEdit]. Moving up it takes
     * the sibling's place; moving down it lands right after the sibling's
     * block, which now comes first.
     */
    fun movedLine(moved: Headline, sibling: Headline): Int =
        if (moved.startLine < sibling.startLine) {
            moved.startLine + (sibling.endLine - sibling.startLine)
        } else {
            sibling.startLine
        }
}

/**
 * The screen-side half of the structural commands (T-388, S-066 FR-5/FR-13):
 * one parameter through the composable layers. The view model owns the
 * buffer and the parse; the subtree commands suspend on that parse.
 */
class OrgStructuralBinding(
    /** `org-cut-subtree` under the absolute point. */
    val cut: suspend (Int) -> OrgSubtreeResult,
    /** `org-copy-subtree` under the absolute point. */
    val copy: suspend (Int) -> OrgSubtreeResult,
    /** `org-move-subtree-up` (`up = true`) / `-down` under the absolute point. */
    val move: suspend (point: Int, up: Boolean) -> OrgSubtreeResult,
    /** `org-set-property` on the headline under the absolute point. */
    val setProperty: (point: Int, key: String, value: String) -> MxSetPropertyResult,
    /** Canonical text just put into the shared kill ring by cut/copy. */
    val killRingHead: () -> String?,
)
