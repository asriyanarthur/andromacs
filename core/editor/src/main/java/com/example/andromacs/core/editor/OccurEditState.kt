package com.example.andromacs.core.editor

import com.example.andromacs.core.parser.ContentMatch
import com.example.andromacs.core.parser.ContentSearch
import com.example.andromacs.core.parser.OccurMatch
import com.example.andromacs.core.parser.SearchMode
import com.example.andromacs.core.parser.SearchQuery

/**
 * occur-edit core (S-065 FR-2/FR-5, ADR-0026, T-366). Pure JVM.
 *
 * Batch model instead of Emacs live propagation (ADR-0026 §Decision п.1):
 * edits accumulate here keyed by the ABSOLUTE source line number
 * ([OccurMatch.line]); `C-c C-c` applies the whole package through
 * [OccurEditApply.planApply], `C-c C-k` discards it ([revert]).
 *
 * This state is the single owner of the edited texts in OCCUR_EDIT
 * (S-065 FR-2): the surface rebuilds its [ListBuffer] from [texts] on every
 * text change (rebuild itself — T-367). The editable unit is the line TEXT
 * ([OccurMatch.text]); the line number / UI prefix is never edited. Newline
 * insertion is truncated at the first `\n` (Emacs parity: no new records);
 * Backspace at column 0 never joins lines (ADR-0026 п.4).
 *
 * Immutable: every operation returns a new instance. A line is dirty while
 * its edited text differs from the snapshot text — typing back to the
 * original clears the dirty mark (same content-based semantics as
 * [EditorBuffer.isDirty]).
 */
class OccurEditState private constructor(
    /** Original snapshot matches (scan-time texts), in buffer order. */
    val matches: List<OccurMatch>,
    private val originals: Map<Int, String>,
    private val edits: Map<Int, String>,
    /** Absolute source line number under point (0 when the snapshot is empty). */
    val pointLine: Int,
    /** UTF-16 column inside the CURRENT text of [pointLine]. */
    val pointColumn: Int,
) {

    /** `true` when at least one line differs from the snapshot. */
    val isDirty: Boolean get() = edits.isNotEmpty()

    /** Absolute numbers of the dirty lines. */
    val dirtyLines: Set<Int> get() = edits.keys

    /** Edited texts of the dirty lines (input of [OccurEditApply.planApply]). */
    val editedTexts: Map<Int, String> get() = edits

    /** Current text of [line] (edited or original); `null` — not in the snapshot. */
    fun currentText(line: Int): String? = edits[line] ?: originals[line]

    /**
     * Current texts in snapshot order — the lines of the rebuilt [ListBuffer]
     * (S-065 FR-2, rebuild is T-367).
     */
    val texts: List<String> get() = matches.map { edits[it.line] ?: it.text }

    /**
     * Inserts [text] at point. A newline inside [text] truncates the insertion
     * at the first `\n` (FR-2, Emacs parity); a lone `\r` is treated the same
     * way (safety: [EditorBuffer] line content must stay single-line, and
     * `replaceRanges` would normalize `\r` into a line break). Point advances
     * past the inserted piece; an empty piece is a no-op. Point between the
     * halves of a surrogate pair moves to the START of the character first
     * (ревью M86, находка 2).
     */
    fun insert(text: String): OccurEditState {
        val current = currentText(pointLine) ?: return this
        val piece = truncateNewline(text)
        if (piece.isEmpty()) return this
        val col = charBoundary(current, pointColumn)
        val updated = current.substring(0, col) + piece + current.substring(col)
        return withEdit(pointLine, updated, col + piece.length)
    }

    /**
     * Deletes one CHARACTER before point — a code point, as Emacs
     * `delete-backward-char`: a surrogate pair (emoji and other non-BMP
     * characters) leaves whole, never as a lone half (an unpaired surrogate
     * would be written to the file as `?`; ревью M86, находка 2). At column
     * 0 the operation is INERT — lines are never joined (ADR-0026 п.4).
     */
    fun deleteBackward(): OccurEditState {
        val current = currentText(pointLine) ?: return this
        val col = charBoundary(current, pointColumn)
        if (col == 0) return this
        val start = if (
            col >= 2 &&
            current[col - 1].isLowSurrogate() &&
            current[col - 2].isHighSurrogate()
        ) {
            col - 2
        } else {
            col - 1
        }
        val updated = current.substring(0, start) + current.substring(col)
        return withEdit(pointLine, updated, start)
    }

    /**
     * Moves point to ([line], [column]); the column clamps to the current
     * text length of the line (FR-2: shrinking a line clamps point inside
     * it) and never sits between the halves of a surrogate pair. A line
     * outside the snapshot leaves the state unchanged.
     */
    fun withPoint(line: Int, column: Int): OccurEditState {
        val current = currentText(line) ?: return this
        return OccurEditState(matches, originals, edits, line, charBoundary(current, column))
    }

    /**
     * [column] clamped to [text] and moved to the start of the character when
     * it points between a high and a low surrogate: point is never inside a
     * character (Emacs parity). The motion layer counts UTF-16 units, so an
     * edit after `C-b`/`C-f` over a non-BMP character arrives here mid-pair.
     */
    private fun charBoundary(text: String, column: Int): Int {
        val col = column.coerceIn(0, text.length)
        val insidePair = col > 0 &&
            col < text.length &&
            text[col - 1].isHighSurrogate() &&
            text[col].isLowSurrogate()
        return if (insidePair) col - 1 else col
    }

    /**
     * Pure helper: the state with every edit discarded — texts revert to the
     * snapshot, point stays on its line and clamps to the ORIGINAL text
     * length. The product exits the edit mode by DROPPING the state (the
     * ViewModel, T-367/T-368) and clamps the screen point itself; this
     * value is used by tests only (ревью M86: KDoc described an exit path
     * that does not exist).
     */
    fun revert(): OccurEditState {
        if (edits.isEmpty()) return this
        val originalLength = originals[pointLine]?.length ?: 0
        return OccurEditState(
            matches, originals, emptyMap(), pointLine,
            pointColumn.coerceIn(0, originalLength),
        )
    }

    private fun withEdit(line: Int, updated: String, column: Int): OccurEditState {
        val original = originals.getValue(line)
        val newEdits = if (updated == original) edits - line else edits + (line to updated)
        return OccurEditState(
            matches, originals, newEdits, line, column.coerceIn(0, updated.length),
        )
    }

    companion object {

        /**
         * Enters the edit state over a snapshot (FR-1 `e`): texts are the
         * scan-time originals, point at column 0 of [pointLine] (default —
         * the first matched line). An empty snapshot yields an inert state.
         */
        fun enter(matches: List<OccurMatch>, pointLine: Int? = null): OccurEditState {
            val originals = matches.associate { it.line to it.text }
            val line = pointLine?.takeIf { it in originals } ?: matches.firstOrNull()?.line ?: 0
            return OccurEditState(matches.toList(), originals, emptyMap(), line, 0)
        }

        /** Keeps the prefix before the first `\n` or `\r` (FR-2 truncation). */
        private fun truncateNewline(text: String): String {
            val cut = text.indexOfFirst { it == '\n' || it == '\r' }
            return if (cut < 0) text else text.substring(0, cut)
        }
    }
}

/**
 * Kind of the apply target — context for the caller (T-368 resolves the
 * target and checks the stale token BEFORE calling the plan; the kind does
 * not change the pure plan itself, S-065 FR-5 / ред. F-10).
 */
enum class OccurApplyTargetKind { BUFFER, FILE }

/** Outcome of [OccurEditApply.planApply]; a refusal is a value, never an exception. */
sealed interface OccurApplyPlan {

    /**
     * The whole package applies: [buffer] carries the new lines with every
     * byte outside the dirty lines preserved (separators, BOM, final-newline
     * state — ADR-0020 §3); [appliedLines] are the absolute numbers, sorted.
     */
    data class Applied(val buffer: EditorBuffer, val appliedLines: List<Int>) : OccurApplyPlan

    /**
     * The package is refused ALL-OR-NOTHING (OQ-S065-3): [line] is the first
     * offending dirty line in sorted order. Nothing is written; the caller
     * (T-368) exits to read-only, discards edits with a message and refreshes
     * the snapshot (FR-5).
     */
    data class Refused(val reason: Refusal, val line: Int) : OccurApplyPlan

    /** Refusal reasons of the content guard (stale token / CAS — T-368). */
    enum class Refusal {
        /** Target line text differs from the snapshot text (guard mismatch). */
        LINE_CHANGED,

        /** Absolute line number is outside the target (source shrank). */
        LINE_MISSING,

        /**
         * The edited value carries a lone `\r` (inherited from an EDITOR-scan
         * line: [EditorBuffer] splits by `\n` only). The write primitive
         * would turn it into a line break, so the line is not editable here
         * (ревью M86, находка 8) — a value, not a caller-contract exception.
         */
        UNSUPPORTED_LINE,
    }
}

/**
 * Pure apply-plan of occur-edit (S-065 FR-5, ADR-0026 §Decision п.2/3,
 * T-366). Target RESOLUTION (open editor buffer vs mirror file vs
 * unavailable) and the stale-token check belong to T-368; this object only
 * guards the content and builds the byte-faithful replacement.
 */
object OccurEditApply {

    /**
     * Plans the apply of [edits] (absolute line → edited text, from
     * [OccurEditState.editedTexts]) over [snapshot] (scan-time matches)
     * against [target] — the current lines of the resolved target
     * (`target.lines`; an [EditorBuffer] carries the separators/BOM needed
     * for byte fidelity).
     *
     * Content guard (FR-5 step 2): EVERY dirty line's current target text
     * must equal the SNAPSHOT [OccurMatch.sourceText] — comparing against the
     * edited text would let a second apply pass silently. Any mismatch refuses
     * the whole package before a single byte is changed.
     *
     * The write itself is one [EditorBuffer.replaceRanges] pass: each dirty
     * line is replaced WITHOUT its separator, so separators of changed and
     * untouched lines, mixed line endings, BOM and the final-newline state
     * stay byte-for-byte identical outside the edited text. Under partial
     * narrowing (T-376) only the visible [OccurMatch.text] prefix is replaced;
     * the guarded hidden suffix is preserved.
     *
     * Caller contract (programming errors throw [IllegalArgumentException]):
     * edit keys are snapshot lines; edit values contain no `\n`
     * ([OccurEditState] truncates newlines). A lone `\r` inherited from the
     * source line is a [OccurApplyPlan.Refused] value
     * ([OccurApplyPlan.Refusal.UNSUPPORTED_LINE]) — it cannot be written back
     * whole. Empty [edits] return [target] unchanged with no applied lines.
     */
    fun planApply(
        snapshot: List<OccurMatch>,
        edits: Map<Int, String>,
        targetKind: OccurApplyTargetKind,
        target: EditorBuffer,
    ): OccurApplyPlan {
        if (edits.isEmpty()) return OccurApplyPlan.Applied(target, emptyList())
        val originals = snapshot.associateBy { it.line }
        val sorted = edits.toSortedMap()

        // Guard pass FIRST — all-or-nothing (FR-5, OQ-S065-3). Partial narrowing
        // (T-376): match.text is the visible prefix, while sourceText guards the
        // COMPLETE source line, including its hidden suffix. A hidden-tail edit
        // since the scan therefore refuses the package instead of passing as a
        // mere prefix match.
        for ((line, text) in sorted) {
            val original = originals[line]
            require(original != null) { "edit line $line is not in the snapshot" }
            require(original.sourceText.startsWith(original.text)) {
                "partial match text must be a prefix of sourceText: line $line"
            }
            require(!text.contains('\n')) {
                "edit value must be single-line (OccurEditState truncates newlines): line $line"
            }
            if (text.contains('\r')) {
                return OccurApplyPlan.Refused(OccurApplyPlan.Refusal.UNSUPPORTED_LINE, line)
            }
            if (line !in target.lines.indices) {
                return OccurApplyPlan.Refused(OccurApplyPlan.Refusal.LINE_MISSING, line)
            }
            if (target.lines[line] != original.sourceText) {
                return OccurApplyPlan.Refused(OccurApplyPlan.Refusal.LINE_CHANGED, line)
            }
        }

        // One pass over the target lines: LF offsets of the dirty lines feed
        // a single replaceRanges (T-362 primitive, byte-faithful).
        val rangeEdits = ArrayList<EditorBuffer.RangeEdit>(sorted.size)
        val keys = sorted.keys.toList()
        var next = 0
        var offset = 0
        for (index in target.lines.indices) {
            if (next < keys.size && keys[next] == index) {
                // Ordinary match: text == the whole source line. Partial EGV:
                // replace ONLY its visible prefix; the guarded hidden suffix
                // stays byte-for-byte untouched (T-376 AC-3).
                val visibleLength = originals.getValue(index).text.length
                rangeEdits += EditorBuffer.RangeEdit(
                    offset,
                    offset + visibleLength,
                    sorted.getValue(index),
                )
                next++
            }
            offset += target.lines[index].length + 1
        }
        return OccurApplyPlan.Applied(target.replaceRanges(rangeEdits), keys)
    }

    /**
     * Rescans the spans of the EDITED lines with the same query (FR-5
     * success path, ADR-0026 п.7): the regex compiles once and runs only
     * over dirty lines (O(dirty) matching); lines that stopped matching
     * STAY in the list with empty spans (Emacs parity). Untouched matches
     * are returned as-is. The result feeds the updated snapshot (T-368).
     */
    fun rescanMatches(
        query: String,
        matches: List<OccurMatch>,
        edits: Map<Int, String>,
    ): List<OccurMatch> {
        if (edits.isEmpty()) return matches
        val matcher = ContentSearch.matcher(SearchQuery(query, mode = SearchMode.REGEX))
        return matches.map { match ->
            val edited = edits[match.line] ?: return@map match
            val spans = (matcher.match(edited) as? ContentMatch.Found)?.spans ?: emptyList()
            // Keep the hidden suffix in the source-side guard/text while the
            // visible row and its spans contain only the edited accessible
            // prefix (T-376 partial narrowing).
            val hiddenSuffix = match.sourceText.substring(match.text.length)
            match.copy(text = edited, spans = spans, sourceText = edited + hiddenSuffix)
        }
    }
}
