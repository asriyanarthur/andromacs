package com.example.andromacs.feature.buffer

import com.example.andromacs.core.io.FileListFilter

/**
 * Pure filtering of the drawer buffer section (S-041 FR-B2 ред. M54 dogfood,
 * T-242): the panel filter filters BOTH sections — buffers use the very same
 * name-or-path predicate as the folder files ([FileListFilter.matches]), so a
 * buffer matches by its file name **or** its relative path, case-insensitively.
 *
 * The special `*Occur*` buffer has no folder path (name == path == the slot
 * string), so it matches «occur». The MRU input order is preserved; an empty
 * query keeps the whole list. No matches — the caller hides the section.
 */
object BufferListFilter {

    fun filter(buffers: List<BufferEntry>, query: String): List<BufferEntry> {
        val needle = query.trim()
        if (needle.isEmpty()) return buffers
        return buffers.filter { entry ->
            FileListFilter.matches(entry.path.substringAfterLast('/'), entry.path, needle)
        }
    }
}