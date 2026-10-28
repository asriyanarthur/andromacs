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
 * [OrgParseConfig] (T-024's reader can pre-scan them).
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
            val index = lineCount
            lineCount++

            when (mode) {
                Mode.SRC -> {
                    if (SrcBlockParser.isClose(line)) {
                        blocks += Block(blockStart, index + 1, BlockKind.SRC)
                        mode = Mode.TEXT
                    }
                }

                Mode.DRAWER -> {
                    if (DrawerParser.isClose(line)) {
                        blocks += Block(blockStart, index + 1, BlockKind.DRAWER)
                        mode = Mode.TEXT
                    }
                }

                Mode.PROPERTIES -> {
                    if (DrawerParser.isClose(line)) {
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
                    val spec = HeadlineParser.parseHeadline(line, config)
                    if (spec != null) {
                        openHeadline(spec, index)
                    } else if (SrcBlockParser.parseOpen(line) != null) {
                        blockStart = index
                        mode = Mode.SRC
                    } else {
                        val drawerName = DrawerParser.openName(line)
                        if (drawerName != null) {
                            blockStart = index
                            if (stack.isNotEmpty() && drawerName.equals(PROPERTIES, ignoreCase = true)) {
                                propertiesNode = stack.last()
                                mode = Mode.PROPERTIES
                            } else {
                                mode = Mode.DRAWER
                            }
                        } else if (!DrawerParser.isClose(line)) {
                            // `:END:` outside a drawer is plain text.
                            PlanningParser.parse(line)?.let { planning ->
                                stack.lastOrNull()?.let { node -> attachPlanning(node, planning) }
                            }
                        }
                    }
                }
            }
        }

        when (mode) {
            Mode.SRC -> blocks += Block(blockStart, lineCount, BlockKind.SRC)
            Mode.DRAWER, Mode.PROPERTIES -> blocks += Block(blockStart, lineCount, BlockKind.DRAWER)
            Mode.TEXT -> Unit
        }
        while (stack.isNotEmpty()) {
            stack.removeLast().endLine = lineCount
        }

        return OrgDocument(
            path = path,
            lines = lineCount,
            roots = roots.map { node -> node.toHeadline() },
            blocks = blocks,
        )
    }

    /**
     * Re-parses a document after a line range changed (S-004 TC-6, T-022).
     *
     * **v1 position:** correctness first — the outline is rebuilt from [lines]
     * (the full current source), so the result is always identical to a full
     * [parse]. [changedRange] is accepted as a hint and currently only
     * documented; range-limited incremental merging is deferred until the
     * outline reader/perf work (T-024). It may be safely called for any range.
     */
    @Suppress("UNUSED_PARAMETER")
    fun reparse(
        doc: OrgDocument,
        changedRange: IntRange,
        lines: Sequence<String>,
        config: OrgParseConfig = OrgParseConfig.DEFAULT,
    ): OrgDocument = parse(lines, doc.path, config)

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
}
