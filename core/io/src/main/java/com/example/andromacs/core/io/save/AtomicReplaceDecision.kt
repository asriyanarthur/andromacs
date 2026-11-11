package com.example.andromacs.core.io.save

/**
 * Whether `DocumentsContract.renameDocument` actually replaced the original
 * document (S-005 FR-13/FR-14, S-017 AC-5/AC-10, T-105).
 *
 * Some SAF providers (e.g. DocumentsUI/ExternalStorageProvider) do not replace
 * an existing document on rename: they silently create a sibling copy with a
 * de-duplicated name (`demo (1).org`) and report success. Reporting
 * [REPLACED] in that case would tell the user "Saved" while their original
 * file is untouched.
 */
enum class AtomicReplaceOutcome {
    /** The provider really replaced the original document. */
    REPLACED,

    /** No replacement happened: duplicate name or unknown result. */
    NOT_REPLACED,
}

/**
 * Pure decision for the post-rename check (T-105).
 *
 * @param originalName name of the document being replaced (`demo.org`)
 * @param resultingName display name the provider gave the renamed document, or
 *   `null` when it could not be read
 * @return [AtomicReplaceOutcome.REPLACED] only when the resulting name is
 *   exactly the original; any other name (including `demo (1).org`) or an
 *   unknown (`null`) name means the original was **not** replaced
 */
fun decideAtomicReplace(
    originalName: String,
    resultingName: String?,
): AtomicReplaceOutcome =
    if (resultingName != null && resultingName == originalName) {
        AtomicReplaceOutcome.REPLACED
    } else {
        AtomicReplaceOutcome.NOT_REPLACED
    }
