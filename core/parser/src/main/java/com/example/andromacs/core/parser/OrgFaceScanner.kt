package com.example.andromacs.core.parser

/**
 * Pure-JVM scanner for Org faces (S-030 FR-A, T-167).
 *
 * The scanner is the single source of syntax faces for the editor window and
 * the outline. It has no Android/Compose dependency (ADR-0009) and never
 * touches the document model (ADR-0017); it is a presentation pass over text
 * that is already loaded.
 *
 * Two entry points:
 * - [scanBlock] — line-oriented finite state machine over a fragment
 *   (`lines.joinToString("\n")`), with block / drawer / properties states;
 * - [scanInline] — emphasis, links and timestamps inside one line/fragment;
 * - [links] — the clickable targets of the same inline scan.
 *
 * Invariants (S-030 FR-A5, fuzzed in the tests): spans never intersect, all
 * offsets lie inside the scanned text, an empty or arbitrary input yields an
 * empty list rather than an exception, and the result is deterministic.
 *
 * ## Deliberate deviations from Org
 * - `_underline_` follows the same border rules as every other marker: an
 *   underscore inside a word (`snake_case_name`) is **not** a marker. Org
 *   additionally allows `_` in some word-adjacent positions; the approximation
 *   is documented here and covered by tests.
 * - Emphasis never spans a line break (the scanner is a per-line pass) and the
 *   body length is capped at [MAX_EMPHASIS_BODY] characters (ReDoS/DoS guard,
 *   S-030 NFR-2). Markers of emphasis stay in the text and are **not** part of
 *   the span (S-030 §3, `org-hide-emphasis-markers = nil`).
 * - A heading must start with `*` at column 0 (the Org `^\\*+` rule): an
 *   indented `* text` is not a heading, and `*bold*` at column 0 is not one
 *   either (no space after the stars, S-030 §8).
 * - A [OrgFace.HEADING] span is emitted as the star marker plus the gaps of the
 *   title around the more specific spans (TODO keyword, priority, tags,
 *   inline markup) — otherwise the "spans never intersect" invariant would be
 *   violated by nesting.
 * - A [OrgFace.LINK] span covers the whole construct (`[[target][label]]`,
 *   `<https://…>`, the bare URL) — markers are not hidden.
 */
object OrgFaceScanner {

    /** Highest heading level kept in [OrgFaceSpan.level] (S-030 §8). */
    const val MAX_HEADING_LEVEL: Int = 8

    /** Longest emphasis body the inline pass will look for (DoS guard). */
    const val MAX_EMPHASIS_BODY: Int = 2000

    /**
     * Longest line of a fragment that still gets its inline faces (S-030
     * FR-C4): a longer one keeps its face as a whole — heading, comment,
     * meta line, bullet — without links, timestamps and emphasis. A line
     * like that fills the viewport of the editor, and the band of faces has
     * to include it; its inline scan is skipped so that the layout of the
     * field never waits on it.
     */
    const val MAX_INLINE_LINE: Int = 10_000

    private const val MAX_TIMESTAMP_LENGTH = 80

    private val PLANNING_KEYS = listOf("SCHEDULED:", "DEADLINE:", "CLOSED:")

    /** Characters allowed before an opening emphasis marker (S-030 FR-A4). */
    private const val PRE_BOUNDARY = "([{<'\""

    /** Characters allowed after a closing emphasis marker (S-030 FR-A4). */
    private const val POST_BOUNDARY = ")]}'\".,;:!?\\-"

    /** Characters that may start a bare URL. */
    private const val URL_START_BOUNDARY = "([{<'\"-"

    /** Trailing punctuation stripped from a bare URL. */
    private const val URL_TRAILING = ".,;:!?)]}'\""

    // ------------------------------------------------------------------
    // Block scan
    // ------------------------------------------------------------------

    /**
     * Scans [lines] as the text `lines.joinToString("\n")` (the editor window,
     * S-030 FR-A2) and returns the faces of the whole fragment.
     *
     * The state machine keeps three states: inside a `#+BEGIN_…` block (case
     * insensitive, nesting counted), inside a drawer (`:NAME: … :END:`) and
     * inside a `:PROPERTIES:` drawer. An unterminated block or drawer keeps its
     * state to the end of the fragment (S-030 §8).
     *
     * @param todoKeywords the TODO keyword set used to recognise the
     *   `TODO_KEYWORD` / `DONE_KEYWORD` faces (S-021)
     */
    fun scanBlock(
        lines: List<String>,
        todoKeywords: TodoKeywordSet = TodoKeywordSet.DEFAULT,
    ): List<OrgFaceSpan> = scanLines(lines, 0, lines.size, todoKeywords)

    /**
     * Scans [lines] as the text `lines.joinToString("\n")` and returns the
     * faces of the lines `[firstLine, lastLineExclusive)` only — a band of the
     * editor window (T-395).
     *
     * The faces of a line depend on the lines above it: a block or a drawer
     * opened above the band stays open (S-030 §8). The lines above the band
     * are therefore walked too, but only to carry the block / drawer /
     * properties state — their inline markup is not scanned. The lines below
     * the band are not read.
     *
     * The result equals [scanBlock] with the spans of the other lines removed:
     * spans never cross a line boundary (S-030 FR-A5). [firstLine] and
     * [lastLineExclusive] are clamped to the list; an empty band yields an
     * empty list. The lines above the band are read for their first
     * characters and their length only, so they may be cheap views of a text
     * ([CharSequence]) instead of strings.
     *
     * @param todoKeywords the TODO keyword set used to recognise the
     *   `TODO_KEYWORD` / `DONE_KEYWORD` faces (S-021)
     */
    fun scanBand(
        lines: List<CharSequence>,
        firstLine: Int,
        lastLineExclusive: Int,
        todoKeywords: TodoKeywordSet = TodoKeywordSet.DEFAULT,
    ): List<OrgFaceSpan> {
        if (lines.isEmpty()) return emptyList()
        val first = firstLine.coerceIn(0, lines.size)
        val last = lastLineExclusive.coerceIn(first, lines.size)
        return scanLines(lines, first, last, todoKeywords)
    }

    private fun scanLines(
        lines: List<CharSequence>,
        first: Int,
        last: Int,
        todoKeywords: TodoKeywordSet,
    ): List<OrgFaceSpan> {
        if (lines.isEmpty() || first >= last) return emptyList()
        val spans = ArrayList<OrgFaceSpan>()
        var blockDepth = 0
        var drawer = DrawerState.closed
        var lineStart = 0

        for (index in lines.indices) {
            val line = lines[index]
            if (index < first) {
                // Above the band: carry the state, scan nothing.
                when {
                    blockDepth > 0 -> if (isBlockDelimiter(line)) {
                        blockDepth += if (isBlockBegin(line)) 1 else -1
                    }

                    drawer.open -> drawer = scanDrawerLine(line, drawer.properties).drawer
                    isBlockDelimiter(line) -> if (isBlockBegin(line)) blockDepth = 1
                    else -> drawer = drawerAfterNormalLine(line)
                }
            } else {
                if (index >= last) break
                when {
                    blockDepth > 0 -> {
                        if (isBlockDelimiter(line)) {
                            add(spans, lineStart, 0, line.length, OrgFace.BLOCK_DELIM)
                            blockDepth += if (isBlockBegin(line)) 1 else -1
                        } else {
                            add(spans, lineStart, 0, line.length, OrgFace.BLOCK_BODY)
                        }
                    }

                    drawer.open -> {
                        val scan = scanDrawerLine(line, drawer.properties)
                        spans.addAll(shift(scan.spans, lineStart))
                        drawer = scan.drawer
                    }

                    isBlockDelimiter(line) -> {
                        add(spans, lineStart, 0, line.length, OrgFace.BLOCK_DELIM)
                        if (isBlockBegin(line)) blockDepth = 1
                    }

                    else -> {
                        // A table row (`| a | b |`) is one TABLE face over the whole
                        // line; inline markup inside cells is not scanned (S-033 FR-C1).
                        if (isTableRow(line)) {
                            add(spans, lineStart, 0, line.length, OrgFace.TABLE)
                        } else {
                            val scan = scanNormalLine(line, todoKeywords)
                            spans.addAll(shift(scan.spans, lineStart))
                            drawer = scan.drawer
                        }
                    }
                }
            }
            lineStart += line.length + 1
        }
        spans.sortBy { it.start }
        return spans
    }

    /** Drawer/properties state of the block scan. */
    private data class DrawerState(val open: Boolean, val properties: Boolean) {
        companion object {
            val closed = DrawerState(open = false, properties = false)
        }
    }

    /** The spans of one line (relative offsets) plus the drawer state after it. */
    private data class LineScan(val spans: List<OrgFaceSpan>, val drawer: DrawerState)

    /** Classifies one line of the fragment when no block/drawer is open. */
    private fun scanNormalLine(line: CharSequence, todoKeywords: TodoKeywordSet): LineScan {
        if (line.isBlank()) return LineScan(emptyList(), DrawerState.closed)
        // S-030 FR-C4: a line above MAX_INLINE_LINE keeps its block faces and
        // gets none inside — no links, timestamps or emphasis are looked for.
        val inline = line.length <= MAX_INLINE_LINE

        // Fast path 1: a heading starts with `*` at column 0 (Org `^\*+`).
        if (line[0] == '*') {
            // Only a line of the band gets here: its string is made once.
            val heading = scanHeading(line.toString(), todoKeywords, inline)
            if (heading != null) return LineScan(heading, DrawerState.closed)
        }

        val first = firstNonSpace(line)

        // Fast path 2: `#`-lines.
        if (line.startsWith("#+", first)) {
            return LineScan(listOf(OrgFaceSpan(0, line.length, OrgFace.META_LINE)), DrawerState.closed)
        }
        if (line[first] == '#') {
            return LineScan(listOf(OrgFaceSpan(0, line.length, OrgFace.COMMENT)), DrawerState.closed)
        }

        // Fast path 3: planning line (`SCHEDULED:` / `DEADLINE:` / `CLOSED:`).
        for (key in PLANNING_KEYS) {
            if (line.startsWith(key, first, ignoreCase = true)) {
                val spans = ArrayList<OrgFaceSpan>(4)
                spans += OrgFaceSpan(first, first + key.length, OrgFace.SPECIAL_KEYWORD)
                val rest = first + key.length
                if (inline) spans += shift(scanInline(line.substring(rest)), rest)
                return LineScan(spans, DrawerState.closed)
            }
        }

        // Fast path 4: a drawer delimiter.
        val delimiter = drawerDelimiter(line)
        if (delimiter != null) {
            val name = line.substring(delimiter.first + 1, delimiter.last)
            val span = OrgFaceSpan(delimiter.first, delimiter.last + 1, OrgFace.DRAWER)
            if (name.equals("END", ignoreCase = true)) {
                return LineScan(listOf(span), DrawerState.closed)
            }
            val properties = name.equals("PROPERTIES", ignoreCase = true)
            return LineScan(listOf(span), DrawerState(open = true, properties = properties))
        }

        // Fast path 5: a list bullet (`- `, `+ `, `1. `, `1) `).
        val bullet = listBullet(line)
        if (bullet != null) {
            val spans = ArrayList<OrgFaceSpan>(4)
            spans += OrgFaceSpan(bullet.first, bullet.last + 1, OrgFace.LIST_BULLET)
            val rest = bullet.last + 1
            if (inline) spans += shift(scanInline(line.substring(rest)), rest)
            return LineScan(spans, DrawerState.closed)
        }

        // No marker of inline markup: the line is not even copied (T-395: the
        // scan runs inside the layout of the field).
        if (!inline || !mayHoldInlineMarkup(line)) return LineScan(emptyList(), DrawerState.closed)
        return LineScan(shift(scanInline(line.toString()), 0), DrawerState.closed)
    }

    /**
     * The drawer state after a normal line (no block or drawer open), without
     * scanning its markup: only a drawer delimiter opens or closes a drawer;
     * every other line leaves it closed — the same state [scanNormalLine]
     * returns.
     */
    private fun drawerAfterNormalLine(line: CharSequence): DrawerState {
        val delimiter = drawerDelimiter(line) ?: return DrawerState.closed
        val name = line.substring(delimiter.first + 1, delimiter.last)
        if (name.equals("END", ignoreCase = true)) return DrawerState.closed
        return DrawerState(open = true, properties = name.equals("PROPERTIES", ignoreCase = true))
    }

    /** Classifies one line while a drawer is open; the body of a drawer is plain. */
    private fun scanDrawerLine(line: CharSequence, inProperties: Boolean): LineScan {
        val delimiter = drawerDelimiter(line)
        if (delimiter != null) {
            val name = line.substring(delimiter.first + 1, delimiter.last)
            val span = OrgFaceSpan(delimiter.first, delimiter.last + 1, OrgFace.DRAWER)
            if (name.equals("END", ignoreCase = true)) {
                return LineScan(listOf(span), DrawerState.closed)
            }
            val properties = inProperties || name.equals("PROPERTIES", ignoreCase = true)
            return LineScan(listOf(span), DrawerState(open = true, properties = properties))
        }
        if (inProperties) {
            val key = propertyKey(line)
            if (key != null) {
                return LineScan(
                    listOf(OrgFaceSpan(key.first, key.last + 1, OrgFace.DRAWER)),
                    DrawerState(open = true, properties = true),
                )
            }
        }
        return LineScan(emptyList(), DrawerState(open = true, properties = inProperties))
    }

    /**
     * Heading spans of [line], or `null` when the line is not a heading.
     * [inline] is `false` for a line above [MAX_INLINE_LINE]: the title is
     * then one HEADING face (FR-C4).
     */
    private fun scanHeading(line: String, todoKeywords: TodoKeywordSet, inline: Boolean): List<OrgFaceSpan>? {
        var stars = 0
        while (stars < line.length && line[stars] == '*') stars++
        // Org requires a space/tab/end-of-line after the stars (`^\\*+ `).
        if (stars < line.length && !line[stars].isWhitespace()) return null

        val level = minOf(stars, MAX_HEADING_LEVEL)
        val spans = ArrayList<OrgFaceSpan>(8)
        spans += OrgFaceSpan(0, stars, OrgFace.HEADING, level)

        var index = stars
        while (index < line.length && line[index].isWhitespace()) index++

        val keyword = readWord(line, index)
        if (keyword != null) {
            val face = when {
                todoKeywords.isDone(line.substring(keyword.first, keyword.last + 1)) -> OrgFace.DONE_KEYWORD
                todoKeywords.isActive(line.substring(keyword.first, keyword.last + 1)) -> OrgFace.TODO_KEYWORD
                else -> null
            }
            if (face != null) {
                spans += OrgFaceSpan(keyword.first, keyword.last + 1, face)
                index = keyword.last + 1
            }
        }

        while (index < line.length && line[index].isWhitespace()) index++

        // `[#A]` priority cookie right after the keyword.
        if (index + 3 < line.length &&
            line[index] == '[' && line[index + 1] == '#' && line[index + 3] == ']' &&
            line[index + 2].isLetterOrDigit()
        ) {
            spans += OrgFaceSpan(index, index + 4, OrgFace.PRIORITY)
            index += 4
        }

        val tags = tagsRange(line, index)
        val titleEnd = tags?.first ?: line.length

        var titleStart = index
        while (titleStart < titleEnd && line[titleStart].isWhitespace()) titleStart++
        var trimmedEnd = titleEnd
        while (trimmedEnd > titleStart && line[trimmedEnd - 1].isWhitespace()) trimmedEnd--

        if (titleStart < trimmedEnd) {
            val inside = if (inline) scanInline(line.substring(titleStart, trimmedEnd)) else emptyList()
            var cursor = titleStart
            for (span in inside) {
                val start = span.start + titleStart
                val end = span.end + titleStart
                if (start > cursor) spans += OrgFaceSpan(cursor, start, OrgFace.HEADING, level)
                spans += span.copy(start = start, end = end)
                cursor = end
            }
            if (cursor < trimmedEnd) spans += OrgFaceSpan(cursor, trimmedEnd, OrgFace.HEADING, level)
        }

        if (tags != null) {
            var tagsEnd = line.length
            while (tagsEnd > tags.first && line[tagsEnd - 1].isWhitespace()) tagsEnd--
            spans += OrgFaceSpan(tags.first, tagsEnd, OrgFace.TAGS)
        }
        return spans
    }

    // ------------------------------------------------------------------
    // Inline scan
    // ------------------------------------------------------------------

    /**
     * Inline faces of [text]: emphasis (`*bold*`, `/italic/`, `_under_`,
     * `+strike+`, `~code~`, `=verbatim=`), links and timestamps (S-030 FR-A4).
     *
     * Emphasis markers are not part of the span; there is no nesting — links
     * and timestamps win over emphasis that would cross them, and the
     * leftmost accepted emphasis wins over anything inside it.
     */
    fun scanInline(text: String): List<OrgFaceSpan> {
        if (text.isEmpty() || !mayHoldInlineMarkup(text)) return emptyList()
        val spans = ArrayList<OrgFaceSpan>(8)
        for (link in collectLinks(text)) {
            spans += OrgFaceSpan(link.start, link.end, OrgFace.LINK)
        }
        spans += timestampSpans(text, spans)
        collectEmphasis(text, spans)
        spans.sortBy { it.start }
        return spans
    }

    /**
     * `true` when [text] holds a character an inline face can start with:
     * `[` or `<` of a link or a timestamp, `h`/`H` of a bare `http(s)://`,
     * an emphasis marker. A line without any of them has no inline faces,
     * and the three passes of [scanInline] are skipped for it (T-395: the
     * scan runs on the UI thread, and most lines are plain).
     */
    private fun mayHoldInlineMarkup(text: CharSequence): Boolean {
        val length = text.length
        for (index in 0 until length) {
            when (text[index]) {
                '[', '<', '*', '/', '_', '+', '~', '=', 'h', 'H' -> return true
            }
        }
        return false
    }

    /**
     * The clickable links of [text] with their targets (S-030 FR-A4):
     * `[[target][label]]`, `[[target]]`, `<http(s)://…>` and bare
     * `http(s)://…`. Links never intersect and follow the text order.
     */
    fun links(text: String): List<OrgInlineLink> = collectLinks(text)

    // ------------------------------------------------------------------
    // Links
    // ------------------------------------------------------------------

    private fun collectLinks(text: String): List<OrgInlineLink> {
        val links = ArrayList<OrgInlineLink>(4)
        // Index of a `]]` that is still ahead of the text to scan, `-2` when
        // none was looked for yet, `-1` once a search found none: no later
        // `[[` closes then, and the rest of the line is not searched again
        // for each of them (NFR-2: a line of `[[` stays linear).
        var knownClose = -2
        var index = 0
        while (index < text.length) {
            val char = text[index]
            if (char == '[') {
                if (index + 1 < text.length && text[index + 1] == '[') {
                    val close = when {
                        knownClose == -1 -> -1
                        knownClose >= index + 2 -> knownClose
                        else -> text.indexOf("]]", index + 2).also { knownClose = it }
                    }
                    val link = if (close < 0) null else bracketLink(text, index, close)
                    if (link != null) {
                        links += link
                        index = link.end
                        continue
                    }
                    index += 2
                    continue
                }
                index++
                continue
            }
            if (char == '<') {
                val link = angleLink(text, index)
                if (link != null) {
                    links += link
                    index = link.end
                    continue
                }
                index++
                continue
            }
            if (startsWithHttpScheme(text, index) && isUrlStart(text, index)) {
                val link = bareLink(text, index)
                if (link != null) {
                    links += link
                    index = link.end
                    continue
                }
            }
            index++
        }
        return links
    }

    /**
     * `[[target][label]]` / `[[target]]` starting at [open] and closing at
     * [close], the `]]` the caller found; the span is the whole construct.
     */
    private fun bracketLink(text: String, open: Int, close: Int): OrgInlineLink? {
        val body = text.substring(open + 2, close)
        if ('\n' in body) return null
        val separator = body.indexOf("][")
        val target = if (separator >= 0) body.substring(0, separator) else body
        val label = if (separator >= 0) body.substring(separator + 2) else null
        if (target.isEmpty() || '[' in target || ']' in target) return null
        if (label != null && ('[' in label || ']' in label)) return null
        return OrgInlineLink(start = open, end = close + 2, target = target)
    }

    /** `<https://…>` starting at [open]. */
    private fun angleLink(text: String, open: Int): OrgInlineLink? {
        val start = open + 1
        if (!startsWithHttpScheme(text, start)) return null
        var end = start
        while (end < text.length) {
            val char = text[end]
            if (char == '>' || char == '\n' || char.isWhitespace() || char == '<') break
            end++
        }
        if (end >= text.length || text[end] != '>') return null
        return OrgInlineLink(start = open, end = end + 1, target = text.substring(start, end))
    }

    /** A bare `http(s)://…` starting at [start]; trailing punctuation is stripped. */
    private fun bareLink(text: String, start: Int): OrgInlineLink? {
        var end = start
        while (end < text.length) {
            val char = text[end]
            if (char.isWhitespace() || char == '<' || char == '>' || char == '"' || char == '\'') break
            end++
        }
        while (end > start && text[end - 1] in URL_TRAILING) end--
        if (end <= start) return null
        val url = text.substring(start, end)
        if (url.length <= HTTP_SCHEME.length) return null
        return OrgInlineLink(start = start, end = end, target = url)
    }

    private fun isUrlStart(text: String, index: Int): Boolean {
        if (index == 0) return true
        val previous = text[index - 1]
        return previous.isWhitespace() || previous in URL_START_BOUNDARY
    }

    private fun startsWithHttpScheme(text: String, index: Int): Boolean =
        text.startsWith("https://", index, ignoreCase = true) ||
            text.startsWith(HTTP_SCHEME, index, ignoreCase = true)

    // ------------------------------------------------------------------
    // Timestamps
    // ------------------------------------------------------------------

    /**
     * `<…>` / `[…]` timestamps; [reserved] (the links already found, in text
     * order and never overlapping) always wins. The scan moves forward only,
     * so a cursor walks the links once (NFR-2: linear in the length of the
     * text, whatever the number of links).
     */
    private fun timestampSpans(text: String, reserved: List<OrgFaceSpan>): List<OrgFaceSpan> {
        val spans = ArrayList<OrgFaceSpan>(2)
        var cursor = 0
        var index = 0
        while (index < text.length) {
            while (cursor < reserved.size && reserved[cursor].end <= index) cursor++
            val char = text[index]
            if ((char == '<' || char == '[') && isDateAt(text, index + 1)) {
                val closeChar = if (char == '<') '>' else ']'
                var end = index + 11 // right after the `YYYY-MM-DD` prefix
                val limit = minOf(text.length, index + MAX_TIMESTAMP_LENGTH)
                var found = -1
                while (end < limit) {
                    val current = text[end]
                    if (current == '\n' || current == '<' || current == '[') break
                    if (current == closeChar) {
                        found = end
                        break
                    }
                    end++
                }
                // The first link that ends after `index` is the only one the
                // timestamp could meet.
                val meets = reserved.getOrNull(cursor)?.let { it.start < found + 1 } ?: false
                if (found >= 0 && !meets) {
                    spans += OrgFaceSpan(index, found + 1, OrgFace.TIMESTAMP)
                    index = found + 1
                    continue
                }
            }
            index++
        }
        return spans
    }

    /** `true` when a `YYYY-MM-DD` date starts at [at]. */
    private fun isDateAt(text: String, at: Int): Boolean {
        if (at + 10 > text.length) return false
        for (digit in 0..3) {
            if (!text[at + digit].isDigit()) return false
        }
        if (text[at + 4] != '-') return false
        if (!text[at + 5].isDigit() || !text[at + 6].isDigit()) return false
        if (text[at + 7] != '-') return false
        if (!text[at + 8].isDigit() || !text[at + 9].isDigit()) return false
        val next = at + 10
        if (next >= text.length) return true
        val after = text[next]
        return after.isWhitespace() || after == '>' || after == ']'
    }

    // ------------------------------------------------------------------
    // Emphasis
    // ------------------------------------------------------------------

    /**
     * Emphasis over [text], skipping the regions already covered by links and
     * timestamps (the outer span wins, S-030 §8).
     */
    private fun collectEmphasis(text: String, spans: MutableList<OrgFaceSpan>) {
        // The links and timestamps found so far do not overlap; sorted by
        // start, a cursor walks them once instead of searching the whole
        // list for every character (NFR-2: a line dense with links stays
        // linear). An emphasis found here lies behind the scan and can
        // never cover it.
        val reserved = spans.sortedBy { it.start }
        // Every position that may close an emphasis, per marker, found in one
        // pass: a marker left open then costs a search among the candidates,
        // not a walk over the next 2,000 characters (NFR-2: a line of
        // unclosed markers stays linear — T-395, review round 2, n-1).
        val closes = closeCandidates(text)
        var cursor = 0
        var index = 0
        while (index < text.length) {
            while (cursor < reserved.size && reserved[cursor].end <= index) cursor++
            val covering = reserved.getOrNull(cursor)?.takeIf { it.start <= index }
            if (covering != null) {
                index = covering.end
                continue
            }
            val face = emphasisFace(text[index])
            if (face != null && isOpenBoundary(text, index)) {
                val close = findClosingMarker(text, index, reserved, cursor, closes)
                if (close > 0) {
                    spans += OrgFaceSpan(index + 1, close, face)
                    index = close + 1
                    continue
                }
            }
            index++
        }
    }

    private fun emphasisFace(marker: Char): OrgFace? = when (marker) {
        '*' -> OrgFace.BOLD
        '/' -> OrgFace.ITALIC
        '_' -> OrgFace.UNDERLINE
        '+' -> OrgFace.STRIKE
        '~' -> OrgFace.CODE
        '=' -> OrgFace.VERBATIM
        else -> null
    }

    private fun isOpenBoundary(text: String, index: Int): Boolean {
        if (index == 0) return true
        val previous = text[index - 1]
        return previous.isWhitespace() || previous in PRE_BOUNDARY
    }

    private fun isCloseBoundary(text: String, index: Int): Boolean {
        val next = index + 1
        if (next >= text.length) return true
        val char = text[next]
        return char.isWhitespace() || char in POST_BOUNDARY
    }

    private const val MARKERS = "*/_+~="

    /** No candidate to close anything: for a text without a single one. */
    private val NO_CLOSES: Array<MutableList<Int>?> = arrayOfNulls(MARKERS.length)

    private fun markerOrdinal(marker: Char): Int = MARKERS.indexOf(marker)

    /**
     * For every emphasis marker, the positions of the text that may close an
     * emphasis opened before them — the marker itself, not after whitespace
     * or the same marker, on a closing boundary — in text order, and only up
     * to the first line break. One pass over the text.
     */
    private fun closeCandidates(text: String): Array<MutableList<Int>?> {
        var closes: Array<MutableList<Int>?>? = null
        for (index in 1 until text.length) {
            val marker = text[index]
            if (marker == '\n') break
            val ordinal = markerOrdinal(marker)
            if (ordinal < 0) continue
            val before = text[index - 1]
            if (before.isWhitespace() || before == marker) continue
            if (!isCloseBoundary(text, index)) continue
            if (closes == null) closes = arrayOfNulls(MARKERS.length)
            val list = closes[ordinal] ?: ArrayList<Int>(4).also { closes[ordinal] = it }
            list += index
        }
        return closes ?: NO_CLOSES
    }

    /**
     * Index of the marker closing an emphasis opened at [open], or `-1`.
     *
     * The body must be non-empty, must not start or end with whitespace or
     * with the marker itself (Org border rules), must stay on one line, must
     * not cross a link/timestamp and must not exceed [MAX_EMPHASIS_BODY].
     *
     * [reserved] holds the links and timestamps in text order; [cursor] is
     * the index of the first one that ends after [open] — the only one an
     * emphasis opened here could cross. [closes] are the positions that may
     * close an emphasis ([closeCandidates]): the first one after the body's
     * first character that neither crosses a link nor lies beyond the limit
     * closes it.
     */
    private fun findClosingMarker(
        text: String,
        open: Int,
        reserved: List<OrgFaceSpan>,
        cursor: Int,
        closes: Array<MutableList<Int>?>,
    ): Int {
        val marker = text[open]
        val bodyStart = open + 1
        if (bodyStart >= text.length) return -1
        if (text[bodyStart].isWhitespace() || text[bodyStart] == marker) return -1

        val candidates = closes[markerOrdinal(marker)] ?: return -1
        val limit = minOf(text.length, open + MAX_EMPHASIS_BODY)
        val crossing = reserved.getOrNull(cursor)?.takeIf { it.start < open + MAX_EMPHASIS_BODY }
        // Binary search: the first candidate after the body's first character.
        var low = 0
        var high = candidates.size
        while (low < high) {
            val middle = (low + high) / 2
            if (candidates[middle] <= bodyStart) low = middle + 1 else high = middle
        }
        for (position in low until candidates.size) {
            val index = candidates[position]
            if (index >= limit) break
            val crosses = crossing != null && crossing.start < index + 1 && open < crossing.end
            if (!crosses) return index
        }
        return -1
    }

    // ------------------------------------------------------------------
    // Line helpers
    // ------------------------------------------------------------------

    private fun firstNonSpace(line: CharSequence): Int {
        var index = 0
        while (index < line.length && (line[index] == ' ' || line[index] == '\t')) index++
        return index
    }

    private fun readWord(line: String, from: Int): IntRange? {
        if (from >= line.length) return null
        var end = from
        while (end < line.length && !line[end].isWhitespace()) end++
        if (end == from) return null
        return from until end
    }

    /** `true` when the line is `#+BEGIN_…` or `#+END_…` (any case, any indent). */
    private fun isBlockDelimiter(line: CharSequence): Boolean = isBlockBegin(line) || isBlockEnd(line)

    private fun isBlockBegin(line: CharSequence): Boolean {
        val start = firstNonSpace(line)
        return line.startsWith("#+begin_", start, ignoreCase = true)
    }

    private fun isBlockEnd(line: CharSequence): Boolean {
        val start = firstNonSpace(line)
        return line.startsWith("#+end_", start, ignoreCase = true)
    }

    /**
     * `true` when the line is a table row — starts with `|` after the leading
     * whitespace (S-033 FR-C1, only this check; the closing `|` is not required
     * for the face). Called only in the "plain line" state: blocks and drawers
     * win over it.
     */
    private fun isTableRow(line: CharSequence): Boolean {
        val start = firstNonSpace(line)
        return start < line.length && line[start] == '|'
    }

    /** `:NAME:` spanning the whole (trimmed) line, or `null`. */
    private fun drawerDelimiter(line: CharSequence): IntRange? {
        val start = firstNonSpace(line)
        if (start >= line.length || line[start] != ':') return null
        var end = start + 1
        while (end < line.length && line[end] != ':' && !line[end].isWhitespace()) end++
        if (end >= line.length || line[end] != ':') return null
        if (end == start + 1) return null
        var trailing = end + 1
        while (trailing < line.length && line[trailing].isWhitespace()) trailing++
        if (trailing != line.length) return null
        return start until end + 1
    }

    /** The `:KEY:` part of a `:KEY: value` property line, or `null`. */
    private fun propertyKey(line: CharSequence): IntRange? {
        val start = firstNonSpace(line)
        if (start >= line.length || line[start] != ':') return null
        var end = start + 1
        while (end < line.length && line[end] != ':' && !line[end].isWhitespace()) end++
        if (end >= line.length || line[end] != ':') return null
        if (end == start + 1) return null
        return start until end + 1
    }

    /** The list bullet (`-`, `+`, `1.`, `1)`) at the start of the line, or `null`. */
    private fun listBullet(line: CharSequence): IntRange? {
        val start = firstNonSpace(line)
        if (start >= line.length) return null
        val char = line[start]
        if (char == '-' || char == '+') {
            if (start + 1 < line.length && line[start + 1].isWhitespace()) return start until start + 1
            return null
        }
        if (!char.isDigit()) return null
        var end = start
        while (end < line.length && line[end].isDigit()) end++
        if (end >= line.length) return null
        if (line[end] != '.' && line[end] != ')') return null
        if (end + 1 >= line.length || !line[end + 1].isWhitespace()) return null
        return start until end + 1
    }

    /** The trailing `:tag1:tag2:` token of a heading, or `null`. */
    private fun tagsRange(line: String, from: Int): IntRange? {
        var end = line.length
        while (end > from && line[end - 1].isWhitespace()) end--
        if (end <= from) return null
        var start = end
        while (start > from && !line[start - 1].isWhitespace()) start--
        val token = line.substring(start, end)
        if (token.length < 3 || token[0] != ':' || token[token.length - 1] != ':') return null

        var segments = 0
        var segmentStart = 1
        var index = 1
        while (index < token.length) {
            if (token[index] == ':') {
                if (index == segmentStart) return null
                segments++
                segmentStart = index + 1
            }
            index++
        }
        if (segments == 0) return null
        return start until end
    }

    // ------------------------------------------------------------------
    // Small utilities
    // ------------------------------------------------------------------

    private fun add(
        target: MutableList<OrgFaceSpan>,
        base: Int,
        start: Int,
        end: Int,
        face: OrgFace,
        level: Int = 0,
    ) {
        if (end > start) target += OrgFaceSpan(base + start, base + end, face, level)
    }

    private fun shift(spans: List<OrgFaceSpan>, offset: Int): List<OrgFaceSpan> {
        if (offset == 0 || spans.isEmpty()) return spans
        return spans.map { span -> span.copy(start = span.start + offset, end = span.end + offset) }
    }

    private const val HTTP_SCHEME = "http://"
}
