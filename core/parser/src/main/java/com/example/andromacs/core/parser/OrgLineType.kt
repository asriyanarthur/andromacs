package com.example.andromacs.core.parser

/**
 * Kind of a single Org line (S-004 FR-4, docs/08-local-org-parser.md).
 *
 * Classification is **context-free**: [PROPERTY] vs [DRAWER_OPEN] is decided by
 * syntax only. Drawer/properties/src state and block nesting are tracked by the
 * document parser (T-022/T-024), not here.
 *
 * [KEYWORD] covers `#+TITLE:`-style keyword lines; [COMMENT] covers every other
 * line whose first non-space character is `#` (including unknown `#+BEGIN_*`
 * blocks, which T-022 will type more precisely).
 */
enum class OrgLineType {
    HEADLINE,
    PLANNING,
    PROPERTY,
    DRAWER_OPEN,
    DRAWER_CLOSE,
    SRC_OPEN,
    SRC_CLOSE,
    KEYWORD,
    COMMENT,
    TEXT,
}
