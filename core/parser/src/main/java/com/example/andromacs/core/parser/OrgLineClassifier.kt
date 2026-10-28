package com.example.andromacs.core.parser

/**
 * Classifies a single Org line (S-004 FR-4, docs/08-local-org-parser.md).
 *
 * The classifier is intentionally stateless: it cannot know whether a
 * `:KEY: value` line is inside `:PROPERTIES:` or whether `SCHEDULED:` is inside
 * an src block. The document parser (T-022/T-024) applies block/drawer state on
 * top of this classification.
 *
 * Precedence: headline → src open/close → drawer close/open → planning →
 * property → keyword → comment → text.
 */
object OrgLineClassifier {

    /**
     * @param config TODO keyword configuration; headline recognition itself
     *   does not depend on it (the caller may still want a consistent config)
     */
    fun classify(
        line: String,
        config: OrgParseConfig = OrgParseConfig.DEFAULT,
    ): OrgLineType {
        // Raw CRLF lines may keep a trailing '\r'; headlines already handle it.
        val content = line.trimEnd('\r')
        return when {
            HeadlineParser.parseHeadline(content, config) != null -> OrgLineType.HEADLINE
            SRC_OPEN.containsMatchIn(content) -> OrgLineType.SRC_OPEN
            SRC_CLOSE.containsMatchIn(content) -> OrgLineType.SRC_CLOSE
            DRAWER_CLOSE.matches(content) -> OrgLineType.DRAWER_CLOSE
            DRAWER_OPEN.matches(content) -> OrgLineType.DRAWER_OPEN
            PLANNING.containsMatchIn(content) -> OrgLineType.PLANNING
            PROPERTY.matches(content) -> OrgLineType.PROPERTY
            KEYWORD.containsMatchIn(content) -> OrgLineType.KEYWORD
            COMMENT.containsMatchIn(content) -> OrgLineType.COMMENT
            else -> OrgLineType.TEXT
        }
    }

    private val SRC_OPEN = Regex("""^\s*#\+BEGIN_SRC(?:\s|$)""", RegexOption.IGNORE_CASE)
    private val SRC_CLOSE = Regex("""^\s*#\+END_SRC(?:\s|$)""", RegexOption.IGNORE_CASE)

    private val DRAWER_CLOSE = Regex("""^\s*:END:\s*$""", RegexOption.IGNORE_CASE)
    private val DRAWER_OPEN = Regex("""^\s*:[\p{L}\p{N}_@#%-]+:\s*$""")

    private val PLANNING = Regex(
        pattern = """^\s*(?:SCHEDULED|DEADLINE|CLOSED):""",
        option = RegexOption.IGNORE_CASE,
    )

    private val PROPERTY = Regex("""^\s*:([^\s:]+):(?:[ \t]+(.*))?$""")

    private val KEYWORD = Regex("""^\s*#\+[\p{L}\p{N}_-]+:""")

    private val COMMENT = Regex("""^\s*#""")
}
