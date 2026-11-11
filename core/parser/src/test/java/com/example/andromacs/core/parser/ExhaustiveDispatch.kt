package com.example.andromacs.core.parser

/**
 * The pre-T-078 dispatch: every parser is tried on every line (S-014, T-078).
 *
 * This is the oracle for the "fast path == full path" invariant (S-014 AC-1).
 * It reproduces the branch order of the parser before the fast path was
 * introduced:
 *
 * 1. a headline wins over everything else;
 * 2. then a `#+BEGIN_SRC` block;
 * 3. then a drawer name;
 * 4. and only if the line is not a drawer close — a planning line.
 */
internal object ExhaustiveDispatch : TextDispatch {

    override fun classify(line: String, config: OrgParseConfig): TextKind = when {
        HeadlineParser.parseHeadline(line, config) != null -> TextKind.HEADLINE
        SrcBlockParser.parseOpen(line) != null -> TextKind.SRC_BLOCK
        DrawerParser.openName(line) != null -> TextKind.DRAWER
        !DrawerParser.isClose(line) && PlanningParser.parse(line) != null -> TextKind.PLANNING
        else -> TextKind.PLAIN
    }

    override fun mayCloseSrcBlock(line: String): Boolean = true

    override fun mayCloseDrawer(line: String): Boolean = true
}
