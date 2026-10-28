package com.example.andromacs.core.parser

/**
 * Pure, allocation-light parser for a single Org headline line (S-004 FR-1,
 * T-021).
 *
 * Grammar (v1, docs/08-local-org-parser.md):
 *
 * ```
 * headline := stars SEP+ [TODO SEP+] [priority SEP+] title? [SEP+ tags]
 * stars    := '*'+
 * SEP      := ' ' | '\t'
 * priority := '[#' ('A'|'B'|'C') ']'
 * tags     := (':' tagchar+ ':')+
 * ```
 *
 * Rules worth knowing:
 * - the line must start at column 0 and the stars must be followed by at least
 *   one space/tab: `*TODO` and `*bold*` are **not** headlines; indented `*`
 *   bullets are not headlines either (they do not start at column 0);
 * - the TODO keyword must be the first whitespace-delimited token and match
 *   [OrgParseConfig.todoKeywords] exactly (case-sensitive);
 * - the priority must be a standalone `[#A]`..`[#C]` token. It is accepted in
 *   the canonical position right after the stars/keyword, **and** (v1
 *   compatibility with the golden fixtures) as the last title token before the
 *   trailing tag block/end of line, e.g. `* TODO Fix it [#A] :home:`.
 *   `[#D]`, `[#a]`, `TODO[#A]` and `[#A]Title` are plain title text;
 * - tags are a trailing whitespace-separated `:a:b:` block; tag characters are
 *   Unicode letters/digits plus `_@#%` (this also covers Cyrillic tags from the
 *   fixtures). Empty tags (`::`) make the block invalid, so it stays title text;
 * - the title is trimmed at both ends, but inner whitespace is preserved
 *   verbatim;
 * - a leading BOM is ignored (the parser starts after it);
 * - a trailing `\r` (raw CRLF line) is treated as line-ending whitespace.
 *
 * The parser never throws for any input line and is deterministic.
 */
object HeadlineParser {

    /** Parses [line] as a headline, or returns `null` when it is not one. */
    fun parseHeadline(
        line: String,
        config: OrgParseConfig = OrgParseConfig.DEFAULT,
    ): HeadlineSpec? {
        val lineStart = if (line.startsWith(BOM)) 1 else 0

        var cursor = lineStart
        while (cursor < line.length && line[cursor] == '*') cursor++
        val level = cursor - lineStart
        if (level == 0) return null
        if (!hasSeparatorAt(line, cursor)) return null

        val stars = TextRange(lineStart, cursor)
        cursor = skipSeparators(line, cursor, line.length)
        val contentStart = cursor

        // Ignore trailing spaces/tabs/CR: safe for raw CRLF lines.
        var contentEnd = line.length
        while (contentEnd > contentStart && line[contentEnd - 1].isLineEndSpace()) {
            contentEnd--
        }

        var partStart = contentStart

        var todoRange: TextRange? = null
        if (partStart < contentEnd) {
            var tokenEnd = partStart
            while (tokenEnd < contentEnd && !line[tokenEnd].isSeparator()) tokenEnd++
            val token = line.substring(partStart, tokenEnd)
            if (token in config.todoKeywords) {
                todoRange = TextRange(partStart, tokenEnd)
                partStart = skipSeparators(line, tokenEnd, contentEnd)
            }
        }

        var priorityRange: TextRange? = null
        if (hasPriorityAt(line, partStart, contentEnd)) {
            priorityRange = TextRange(partStart, partStart + PRIORITY_LENGTH)
            partStart = skipSeparators(line, partStart + PRIORITY_LENGTH, contentEnd)
        }

        val rest = line.substring(partStart, contentEnd)
        var titleEnd = contentEnd
        var tagsRange: TextRange? = null
        var tags: List<String> = emptyList()

        val tagsOnly = TAGS_ONLY.matchEntire(rest)
        if (tagsOnly != null) {
            val group = tagsOnly.groups[1]!!
            tagsRange = TextRange(partStart + group.range.first, partStart + group.range.last + 1)
            tags = splitTags(group.value)
            titleEnd = partStart
        } else {
            val withTitle = TAGS_AT_END.matchEntire(rest)
            if (withTitle != null) {
                val titleGroup = withTitle.groups[1]!!
                val tagsGroup = withTitle.groups[2]!!
                titleEnd = partStart + titleGroup.range.last + 1
                tagsRange = TextRange(
                    partStart + tagsGroup.range.first,
                    partStart + tagsGroup.range.last + 1,
                )
                tags = splitTags(tagsGroup.value)
            }
        }

        // v1 compatibility: fixtures place the priority after the title
        // (`* TODO Fix it [#A] :home:`) instead of the canonical position.
        if (priorityRange == null) {
            val titleCandidate = line.substring(partStart, titleEnd)
            val trailingPriority = TRAILING_PRIORITY.matchEntire(titleCandidate)
            if (trailingPriority != null) {
                val titlePrefix = trailingPriority.groups[1]!!
                val priorityToken = trailingPriority.groups[2]!!
                priorityRange = TextRange(
                    partStart + priorityToken.range.first,
                    partStart + priorityToken.range.last + 1,
                )
                titleEnd = partStart + titlePrefix.range.last + 1
            }
        }

        val title = line.substring(partStart, titleEnd)
        return HeadlineSpec(
            level = level,
            todoKeyword = todoRange?.let { range -> line.substring(range.start, range.end) },
            priority = priorityRange?.let { range -> line[range.start + 2] },
            title = title,
            tags = tags,
            positions = HeadlinePositions(
                stars = stars,
                todoKeyword = todoRange,
                priority = priorityRange,
                title = TextRange(partStart, titleEnd),
                tags = tagsRange,
            ),
        )
    }

    private fun hasSeparatorAt(line: String, index: Int): Boolean =
        index < line.length && line[index].isSeparator()

    private fun hasPriorityAt(line: String, start: Int, contentEnd: Int): Boolean {
        if (start + PRIORITY_LENGTH > contentEnd) return false
        if (line[start] != '[' || line[start + 1] != '#') return false
        if (line[start + 3] != ']') return false
        if (line[start + 2] !in 'A'..'C') return false
        // `[#A]Title` is not a priority token: Org requires whitespace after it.
        val after = start + PRIORITY_LENGTH
        return after == contentEnd || line[after].isSeparator()
    }

    private fun skipSeparators(line: String, from: Int, contentEnd: Int): Int {
        var index = from
        while (index < contentEnd && line[index].isSeparator()) index++
        return index
    }

    private fun splitTags(block: String): List<String> =
        block.split(':').filter { tag -> tag.isNotEmpty() }

    private fun Char.isSeparator(): Boolean = this == ' ' || this == '\t'

    private fun Char.isLineEndSpace(): Boolean =
        this == ' ' || this == '\t' || this == '\r'

    private const val BOM = '\uFEFF'
    private const val PRIORITY_LENGTH = 4

    private const val TAG_CHARS = """[\p{L}\p{N}_@#%]+"""
    private const val TAG_BLOCK = "(?::$TAG_CHARS)+:"

    private val TAGS_ONLY = Regex("^($TAG_BLOCK)$")
    private val TAGS_AT_END = Regex("^(.*?)[ \t]+($TAG_BLOCK)$")
    private val TRAILING_PRIORITY = Regex("""^(.*?)[ \t]+(\[#[A-C]])$""")
}
