package com.example.andromacs.core.parser

import java.io.BufferedReader

/**
 * Streaming, line-oriented Org parser v1 (S-004 FR-1…FR-6, T-022).
 *
 * The parser walks the source once, keeps a stack of open headlines and never
 * loads the whole file as one string. It never throws for arbitrary input:
 * unknown lines are plain text, malformed blocks close at EOF.
 *
 * v1 semantics (see docs/08-local-org-parser.md):
 * - headlines build a tree by level; `endLine` is exclusive and ends at the
 *   next headline of the same/smaller level or at EOF;
 * - `SCHEDULED:`/`DEADLINE:`/`CLOSED:` attach to the **nearest active
 *   headline**; the first value per kind wins. A planning line before the
 *   first headline is ignored (the model has no document-level planning);
 * - `:PROPERTIES:` attaches its values to the nearest headline (last duplicate
 *   key wins); without a headline it is treated as an ordinary opaque drawer;
 * - drawers other than `:PROPERTIES:` and `#+BEGIN_SRC` blocks are **opaque**:
 *   their lines are not classified, headlines inside are not recognized;
 * - `:END:` outside a drawer is ordinary text;
 * - an unclosed drawer/src block ends at EOF;
 * - nested drawers/src blocks are outside v1: the first matching close line
 *   closes the outer block.
 *
 * `#+TODO:` keyword lines are not applied automatically here; pass a ready
 * [OrgParseConfig] (the reader can pre-scan them).
 */
object OrgParser {

    /** Parses a whole document from a buffered reader; the reader is not closed. */
    fun parse(
        reader: BufferedReader,
        path: String = "",
        config: OrgParseConfig = OrgParseConfig.DEFAULT,
    ): OrgDocument = parse(reader.lineSequence(), path, config)

    /** Convenience overload for in-memory line lists. */
    fun parse(
        lines: Iterable<String>,
        path: String = "",
        config: OrgParseConfig = OrgParseConfig.DEFAULT,
    ): OrgDocument = parse(lines.asSequence(), path, config)

    fun parse(
        lines: Sequence<String>,
        path: String = "",
        config: OrgParseConfig = OrgParseConfig.DEFAULT,
    ): OrgDocument = parseInternal(lines, path, config, lineOffset = 0)

    /**
     * Parses with an explicit [dispatch] strategy (S-014, T-078).
     *
     * The production path uses [FastPath], which routes a line to the only
     * parser that can match it. Tests use it to run the pre-T-078 behaviour
     * (every parser on every line) and prove that both yield the same
     * document — the "fast path == full path" invariant of S-014 AC-1.
     */
    internal fun parseWithDispatch(
        lines: Sequence<String>,
        path: String = "",
        config: OrgParseConfig = OrgParseConfig.DEFAULT,
        dispatch: TextDispatch = FastPath,
    ): OrgDocument = parseInternal(lines, path, config, lineOffset = 0, dispatch = dispatch)

    /**
     * Incrementally re-parses the affected top-level section (S-004 TC-6,
     * T-024).
     *
     * Contract:
     * - [changedRange] is the range **in the new document** occupied by
     *   [newLines] (inclusive, 0-based). An empty range (`first..first-1`)
     *   denotes a deletion or a zero-length edit; insertions use a non-empty
     *   range covering the inserted lines.
     * - [totalLines] is the number of lines in the new document;
     * - [source] must expose the **new** document lines (same version);
     * - [newLines] are used directly instead of re-reading the changed lines;
     *   unchanged context is read from [source] only.
     *
     * The algorithm re-parses the level-1 section containing the change up to
     * the next level-1 heading, stitches it with untouched prefix roots and
     * shifted suffix roots, and falls back to a full parse when the edit can
     * invalidate that boundary (a document without level-1 headings, changed
     * header levels across the suffix, or an unclosed block that would swallow
     * the suffix). The result is always identical to a full [parse]; tests
     * assert this on fixtures and randomized edits.
     */
    fun reparse(
        doc: OrgDocument,
        changedRange: IntRange,
        newLines: List<String>,
        totalLines: Int,
        source: OrgDocumentSource,
        config: OrgParseConfig = OrgParseConfig.DEFAULT,
    ): OrgDocument {
        fun fullParse(): OrgDocument = source.fullParse(doc.path, config)

        if (source.lineCount != totalLines) return fullParse()

        val first = changedRange.first
        val last = changedRange.last
        val rangeValid = totalLines >= 0 &&
            first >= 0 &&
            first <= totalLines &&
            last >= first - 1 &&
            last < totalLines
        if (!rangeValid) return fullParse()

        val occupied = if (last >= first) last - first + 1 else 0
        if (newLines.size != occupied) return fullParse()

        val delta = totalLines - doc.lines
        val oldCount = occupied - delta
        if (oldCount < 0) return fullParse()
        val oldSuffixStart = first + oldCount
        if (oldSuffixStart > doc.lines) return fullParse()

        // A level-1 anchor makes stitching safe: suffix roots are always roots,
        // and changed heading levels cannot re-parent them. Documents without
        // level-1 headings are rare; use the full parser for them.
        val level1Roots = doc.roots.filter { it.level == 1 }
        if (doc.roots.isEmpty() || level1Roots.isEmpty()) return fullParse()

        // Use the level-1 section **containing** the edit. When the edit starts
        // exactly at a root boundary (insertion/modification of that root), the
        // previous section must be included: the new lines may belong to its
        // subtree, and the previous root's trailing end must be recomputed.
        val start = level1Roots.lastOrNull { it.startLine < first }?.startLine ?: 0
        val endOld = level1Roots.firstOrNull { it.startLine >= oldSuffixStart }?.startLine
            ?: doc.lines
        val endNew = endOld + delta
        if (start > totalLines || endNew < start || endNew > totalLines) return fullParse()

        val before = if (start < first) source.readLines(start until first) else emptyList()
        val afterStart = last + 1
        val after = if (afterStart < endNew) source.readLines(afterStart until endNew) else emptyList()
        if (before.size + newLines.size + after.size != endNew - start) return fullParse()

        val windowLines = ArrayList<String>(before.size + newLines.size + after.size)
        windowLines.addAll(before)
        windowLines.addAll(newLines)
        windowLines.addAll(after)

        val windowDoc = parseInternal(windowLines.asSequence(), doc.path, config, lineOffset = start)

        // An opaque block left open at the window end would swallow the suffix
        // headings in the full document. Check the kind of the boundary block:
        // an `:END:` line closes a DRAWER, but not an SRC block.
        val boundaryBlock = windowDoc.blocks.lastOrNull { block -> block.endLine == endNew }
        if (endNew < totalLines && boundaryBlock != null) {
            val lastLine = windowLines.lastOrNull()
            val closedAtBoundary = when (boundaryBlock.kind) {
                BlockKind.SRC -> lastLine != null && SrcBlockParser.isClose(lastLine)
                BlockKind.DRAWER -> lastLine != null && DrawerParser.isClose(lastLine)
            }
            if (!closedAtBoundary) return fullParse()
        }

        val prefix = doc.roots.takeWhile { headline -> headline.startLine < start }
        val suffix = doc.roots
            .dropWhile { headline -> headline.startLine < endOld }
            .map { headline -> headline.shifted(delta) }

        val prefixBlocks = doc.blocks.filter { block -> block.endLine <= start }
        val suffixBlocks = doc.blocks
            .filter { block -> block.startLine >= endOld }
            .map { block ->
                block.copy(
                    startLine = block.startLine + delta,
                    endLine = block.endLine + delta,
                )
            }

        // `start` is a level-1 root strictly before the edit, so the window
        // always begins with an unchanged level-1 heading; prefix roots keep
        // their positions/endLine and window roots are all top-level roots.
        return OrgDocument(
            path = doc.path,
            lines = totalLines,
            roots = prefix + windowDoc.roots + suffix,
            blocks = prefixBlocks + windowDoc.blocks + suffixBlocks,
        )
    }

    /**
     * Full-source convenience overload kept for callers that already have the
     * complete new lines (T-022 API). It still uses the incremental merge; only
     * the line list is materialized.
     */
    fun reparse(
        doc: OrgDocument,
        changedRange: IntRange,
        lines: Sequence<String>,
        config: OrgParseConfig = OrgParseConfig.DEFAULT,
    ): OrgDocument {
        val allLines = lines.toList()
        val first = changedRange.first
        val last = changedRange.last
        val valid = first in 0..allLines.size &&
            last >= first - 1 &&
            last < allLines.size
        if (!valid) return parse(allLines, doc.path, config)

        val newLines = if (last >= first) {
            allLines.subList(first, last + 1).toList()
        } else {
            emptyList()
        }
        return reparse(
            doc = doc,
            changedRange = changedRange,
            newLines = newLines,
            totalLines = allLines.size,
            source = LinesOrgDocumentSource(allLines, doc.path),
            config = config,
        )
    }

    private fun parseInternal(
        lines: Sequence<String>,
        path: String,
        config: OrgParseConfig,
        lineOffset: Int,
        dispatch: TextDispatch = FastPath,
    ): OrgDocument {
        val roots = mutableListOf<Node>()
        val stack = ArrayDeque<Node>()
        val blocks = mutableListOf<Block>()

        var lineCount = 0
        var mode = Mode.TEXT
        var blockStart = 0
        var propertiesNode: Node? = null

        fun closeProperties(endLineExclusive: Int) {
            blocks += Block(blockStart, endLineExclusive, BlockKind.DRAWER)
            propertiesNode = null
            mode = Mode.TEXT
        }

        fun openHeadline(spec: HeadlineSpec, index: Int) {
            while (stack.isNotEmpty() && stack.last().spec.level >= spec.level) {
                stack.removeLast().endLine = index
            }
            val node = Node(spec, index)
            if (stack.isEmpty()) roots += node else stack.last().children += node
            stack.addLast(node)
        }

        for (line in lines) {
            val index = lineOffset + lineCount
            lineCount++

            when (mode) {
                Mode.SRC -> {
                    if (dispatch.mayCloseSrcBlock(line) && SrcBlockParser.isClose(line)) {
                        blocks += Block(blockStart, index + 1, BlockKind.SRC)
                        mode = Mode.TEXT
                    }
                }

                Mode.DRAWER -> {
                    if (dispatch.mayCloseDrawer(line) && DrawerParser.isClose(line)) {
                        blocks += Block(blockStart, index + 1, BlockKind.DRAWER)
                        mode = Mode.TEXT
                    }
                }

                Mode.PROPERTIES -> {
                    if (dispatch.mayCloseDrawer(line) && DrawerParser.isClose(line)) {
                        closeProperties(index + 1)
                    } else {
                        val spec = HeadlineParser.parseHeadline(line, config)
                        if (spec != null) {
                            // Malformed (unterminated) properties drawer: do not
                            // swallow the following headline.
                            closeProperties(index)
                            openHeadline(spec, index)
                        } else {
                            PropertyParser.parse(line)?.let { entry ->
                                propertiesNode?.properties?.put(entry.key, entry.value)
                            }
                        }
                    }
                }

                Mode.TEXT -> {
                    // Fast path (S-014 §5.1): the line parsers are mutually
                    // exclusive by their first meaningful character, so only one
                    // of them can match — the others are not called at all.
                    when (dispatch.classify(line, config)) {
                        TextKind.HEADLINE -> {
                            HeadlineParser.parseHeadline(line, config)?.let { spec ->
                                openHeadline(spec, index)
                            }
                        }

                        TextKind.SRC_BLOCK -> {
                            if (SrcBlockParser.parseOpen(line) != null) {
                                blockStart = index
                                mode = Mode.SRC
                            }
                        }

                        TextKind.DRAWER -> {
                            val drawerName = DrawerParser.openName(line)
                            if (drawerName != null) {
                                blockStart = index
                                if (stack.isNotEmpty() && drawerName.equals(PROPERTIES, ignoreCase = true)) {
                                    propertiesNode = stack.last()
                                    mode = Mode.PROPERTIES
                                } else {
                                    mode = Mode.DRAWER
                                }
                            }
                            // `:END:` outside a drawer is plain text; a drawer
                            // name and a planning line can never be the same
                            // line, so nothing else can match here.
                        }

                        TextKind.PLANNING -> {
                            PlanningParser.parse(line)?.let { planning ->
                                stack.lastOrNull()?.let { node -> attachPlanning(node, planning) }
                            }
                        }

                        TextKind.PLAIN -> Unit
                    }
                }
            }
        }

        val endLineExclusive = lineOffset + lineCount
        when (mode) {
            Mode.SRC -> blocks += Block(blockStart, endLineExclusive, BlockKind.SRC)
            Mode.DRAWER, Mode.PROPERTIES ->
                blocks += Block(blockStart, endLineExclusive, BlockKind.DRAWER)

            Mode.TEXT -> Unit
        }
        while (stack.isNotEmpty()) {
            stack.removeLast().endLine = endLineExclusive
        }

        return OrgDocument(
            path = path,
            lines = lineCount,
            roots = roots.map { node -> node.toHeadline() },
            blocks = blocks,
        )
    }

    private fun attachPlanning(node: Node, planning: PlanningLine) {
        when (planning.kind) {
            PlanningKind.SCHEDULED ->
                if (node.scheduled == null) node.scheduled = planning.value

            PlanningKind.DEADLINE ->
                if (node.deadline == null) node.deadline = planning.value

            PlanningKind.CLOSED ->
                if (node.closed == null) node.closed = planning.value
        }
    }

    private fun OrgDocumentSource.fullParse(
        path: String,
        config: OrgParseConfig,
    ): OrgDocument {
        val lines = sequence {
            var index = 0
            while (index < lineCount) {
                val end = minOf(index + READ_CHUNK_LINES, lineCount) - 1
                yieldAll(readLines(index..end))
                index = end + 1
            }
        }
        return parse(lines, path, config)
    }

    private fun Headline.shifted(delta: Int): Headline {
        if (delta == 0) return this
        return copy(
            startLine = startLine + delta,
            endLine = endLine + delta,
            children = children.map { child -> child.shifted(delta) },
        )
    }

    private enum class Mode {
        TEXT,
        PROPERTIES,
        DRAWER,
        SRC,
    }

    private class Node(
        val spec: HeadlineSpec,
        val startLine: Int,
    ) {
        var endLine: Int = -1
        var scheduled: String? = null
        var deadline: String? = null
        var closed: String? = null
        val properties = LinkedHashMap<String, String>()
        val children = mutableListOf<Node>()

        fun toHeadline(): Headline {
            check(endLine >= 0) { "endLine was not assigned for line $startLine" }
            val planning = if (scheduled == null && deadline == null && closed == null) {
                null
            } else {
                Planning(
                    scheduled = scheduled,
                    deadline = deadline,
                    closed = closed,
                )
            }
            return Headline(
                level = spec.level,
                title = spec.title,
                todoKeyword = spec.todoKeyword,
                priority = spec.priority,
                tags = spec.tags,
                planning = planning,
                properties = properties.toMap(),
                startLine = startLine,
                endLine = endLine,
                children = children.map { child -> child.toHeadline() },
            )
        }
    }

    private const val PROPERTIES = "PROPERTIES"
    private const val READ_CHUNK_LINES = 4_096
}
