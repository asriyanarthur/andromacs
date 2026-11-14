package com.example.andromacs.core.editor

/**
 * Size policy for the whole-file editor (T-154, guard before S-029).
 *
 * The current editor keeps the whole document in one immutable [EditorBuffer]
 * and shows it in a single `BasicTextField`. On a file of 399 KiB handing the
 * text over to the platform view layer crashes the process
 * (`TransactionTooLargeException` in the autofill binder: the text is sent as a
 * `Parcel` when the field is filled/saved; observed payload 409 388 bytes,
 * 2/2 on the emulator — T-150/T-151). Point fixes did not remove the crash, so
 * until the windowed editor (S-029, M36) lands the user is warned and must
 * confirm the risk explicitly.
 *
 * Threshold rationale: **150 KiB**. The crash was observed at 409 388 bytes of
 * parcel payload for a 399 KiB file; 150 KiB leaves a ×2.7 headroom below that
 * point, and it also stays clear of the ANR cost of laying out a multi-megabyte
 * string in one text field. The value is a plain constant so S-029/ADR-0020 can
 * revisit it from measurements rather than from guesswork.
 *
 * T-160 adds the long-line predicate ([shouldConfirmLongLine]) that replaced
 * the file-size rule for the editor dialog in T-164 (windowed editor is green,
 * S-029 AC-5); [shouldConfirm] is no longer the dialog rule but the size
 * threshold constant still selects the windowed mode in the ViewModel
 * (ADR-0020 §2).
 */
object LargeFileEditPolicy {

    /** Files larger than this many bytes trigger a confirmation dialog. */
    const val EDITOR_SIZE_WARNING_BYTES: Long = 150L * 1024L

    /**
     * A single line longer than this many UTF-8 bytes is a binder hazard even
     * in the windowed editor (S-029, ADR-0020 §9, T-160).
     *
     * The window bounds the text field by **lines**, so a normal 400–1000 line
     * window is ~15–64 KiB. One pathological line, however, is handed to the
     * field (and to autofill/semantics) whole: the crash of T-150/T-151 was a
     * 409 388-byte binder parcel. 96 KiB keeps a wide margin under the ~1 MiB
     * binder transaction limit even after the UTF-16 string and platform
     * bookkeeping are added on top of the UTF-8 count.
     */
    const val LONG_LINE_WARNING_BYTES: Long = 96L * 1024L

    /**
     * `true` when opening a document of [sizeBytes] should first ask the user
     * to confirm the risk of hangs/crashes with unsaved input.
     *
     * The boundary itself is not warned about (`size == 150 KiB` is still
     * below the danger zone), so the rule is strictly greater-than. Negative
     * sizes mean "unknown" and never warn: a guard must not block editing just
     * because a size could not be determined.
     */
    fun shouldConfirm(sizeBytes: Long): Boolean = sizeBytes > EDITOR_SIZE_WARNING_BYTES

    /**
     * `true` when the document's longest line exceeds [LONG_LINE_WARNING_BYTES]
     * (S-029 FR-7 residual risk, ADR-0020 §9, T-160).
     *
     * **Wired by T-164** (windowed-editor gate T-161 green): the editor dialog
     * guards on this predicate, not on the whole-file size ([shouldConfirm]).
     * The window bounds the field by lines, so a normal 400 KiB document is
     * safe, while one huge line is still handed to the field whole. Negative/
     * unknown lengths never warn, matching [shouldConfirm]. The boundary itself
     * is allowed (strictly greater-than), like [EDITOR_SIZE_WARNING_BYTES].
     */
    fun shouldConfirmLongLine(maxLineBytes: Long): Boolean =
        maxLineBytes > LONG_LINE_WARNING_BYTES
}
