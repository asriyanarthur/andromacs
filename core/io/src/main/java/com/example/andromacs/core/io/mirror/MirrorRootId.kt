package com.example.andromacs.core.io.mirror

import java.security.MessageDigest

private const val MAX_PREFIX_LENGTH = 40
private const val HASH_HEX_LENGTH = 24

/**
 * Maps the raw `folder_root_id` (T-012) to a safe single directory name for
 * the private mirror (S-003 FR-1, T-016).
 *
 * The raw id comes from `DocumentsContract.getTreeDocumentId` and may contain
 * `:` and `/` (for example `primary:Org/Sub`) plus arbitrary provider-specific
 * characters, so it cannot be used as a path segment directly.
 *
 * Scheme: `<readable-ascii-prefix>-<sha256-prefix>`.
 * - only `[A-Za-z0-9._-]` survive in the prefix; everything else becomes `_`;
 * - the prefix is trimmed of leading/trailing separators and capped at
 *   [MAX_PREFIX_LENGTH] characters, so the result stays well below the 255-byte
 *   file-name limit;
 * - the first [HASH_HEX_LENGTH] hex chars of the SHA-256 of the **full** raw id
 *   disambiguate sanitized collisions (`primary:Org` vs `primary/Org`) and keep
 *   the mapping deterministic across processes and devices.
 *
 * The name is not reversible: the raw id stays in DataStore; only the mirror
 * directory is derived. Different ids practically never collide (96-bit hash
 * prefix) and the same id always produces the same name.
 *
 * @return a safe single path segment, or `null` when [rootId] is blank (no
 *   mirror can be created without a tree id)
 */
fun rootIdToDirName(rootId: String): String? {
    if (rootId.isBlank()) return null

    val sanitized = buildString(rootId.length) {
        for (char in rootId) {
            append(if (char.isSafePrefixChar()) char else '_')
        }
    }
    val prefix = sanitized
        .trim('.', '_', '-')
        .take(MAX_PREFIX_LENGTH)
        .trimEnd('.', '_', '-')
        .ifEmpty { "root" }

    return "$prefix-${sha256Hex(rootId).take(HASH_HEX_LENGTH)}"
}

private fun Char.isSafePrefixChar(): Boolean =
    this in 'a'..'z' ||
        this in 'A'..'Z' ||
        this in '0'..'9' ||
        this == '.' ||
        this == '_' ||
        this == '-'

private fun sha256Hex(value: String): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
    return digest.joinToString(separator = "") { byte -> "%02x".format(byte) }
}
