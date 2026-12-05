package com.example.andromacs.core.parser

/**
 * An Org *face* — the semantic unit the UI paints (S-030 §5.5, T-167).
 *
 * The face is a presentation-level concept only: it never changes the model
 * (ADR-0017) and never changes the text (S-030 §3). The scanner in
 * [OrgFaceScanner] produces the faces of [OrgFaceSpan]; the palette in `:app`
 * (T-168) maps a face (plus [OrgFaceSpan.level] for [HEADING]) to a style.
 *
 * Order of the entries below follows the palette table (S-030 §5.5):
 * document structure first, then inline markup.
 */
enum class OrgFace {
    /** Heading stars and its title (`level` — 1…[OrgFaceScanner.MAX_HEADING_LEVEL]). */
    HEADING,

    /** An active TODO keyword inside a heading (`TODO`, `NEXT`, …). */
    TODO_KEYWORD,

    /** A done TODO keyword inside a heading (`DONE`, `CANCELLED`, …). */
    DONE_KEYWORD,

    /** Trailing `:tag1:tag2:` of a heading (and of a planning line). */
    TAGS,

    /** An Org timestamp: `<2026-11-14 Fri>` or `[2026-11-14 Fri 10:00]`. */
    TIMESTAMP,

    /** A planning keyword: `SCHEDULED:`, `DEADLINE:`, `CLOSED:` (any case). */
    SPECIAL_KEYWORD,

    /** An Org link (`[[target][label]]`, `<https://…>`, a bare `https://…`). */
    LINK,

    /** A `#` comment line. */
    COMMENT,

    /** A `#+KEYWORD:` line that is not a block delimiter. */
    META_LINE,

    /** A drawer delimiter (`:LOGBOOK:`, `:END:`) or a property key. */
    DRAWER,

    /** A `#+BEGIN_…` / `#+END_…` line. */
    BLOCK_DELIM,

    /** A line inside a `#+BEGIN_… … #+END_…` block. */
    BLOCK_BODY,

    /** Inline `~code~` content (markers excluded). */
    CODE,

    /** Inline `=verbatim=` content (markers excluded). */
    VERBATIM,

    /**
     * A whole line of an Org table — a line that starts with `|` after
     * `trimStart()` (S-033 FR-C1, `org-table`).
     */
    TABLE,

    /** A list bullet: `-`, `+`, `1.`, `1)` (the marker only, no trailing space). */
    LIST_BULLET,

    /** A `[#A]` priority cookie of a heading. */
    PRIORITY,

    /** Inline `*bold*` content (markers excluded). */
    BOLD,

    /** Inline `/italic/` content (markers excluded). */
    ITALIC,

    /** Inline `_underline_` content (markers excluded). */
    UNDERLINE,

    /** Inline `+strike+` content (markers excluded). */
    STRIKE,

    // ------------------------------------------------------------------
    // UI-only faces (S-030 §5.5, S-031). The scanner never produces them:
    // the outline (T-169) decides HEADLINE_DONE from the headline's TODO
    // state, the agenda (S-031) — WARNING / SCHED / UPCOMING_DEADLINE /
    // AGENDA_STRUCTURE. They live here so a single enum drives the palette.
    // ------------------------------------------------------------------

    /** A headline whose task is done (`org-agenda-done`). */
    HEADLINE_DONE,

    /** A warning: an overdue scheduled/deadline date (`org-warning`). */
    WARNING,

    /** The `Scheduled:` agenda tag (`org-sched`). */
    SCHED,

    /** A deadline that is coming up soon (`org-upcoming-deadline`). */
    UPCOMING_DEADLINE,

    /** Agenda structural text: dates, file names, `org-agenda-structure`. */
    AGENDA_STRUCTURE,

    /** A time-grid line of the week agenda (`org-time-grid`, S-055 FR-R5). */
    TIME_GRID,

    /** The `now` line of the time grid (`org-agenda-current-time`, S-055). */
    AGENDA_CURRENT_TIME,
}

/**
 * One half-open `[start, end)` face range in the coordinates of the scanned
 * text (S-030 FR-A1, T-167).
 *
 * @property start inclusive offset into the scanned text
 * @property end exclusive offset into the scanned text (`end > start`)
 * @property face the face to paint over `[start, end)`
 * @property level heading level (1…8) — meaningful for [OrgFace.HEADING] only
 */
data class OrgFaceSpan(
    val start: Int,
    val end: Int,
    val face: OrgFace,
    val level: Int = 0,
) {
    init {
        require(start >= 0) { "start must be >= 0: $start" }
        require(end > start) { "end must be > start: $end" }
    }
}

/**
 * One clickable link of a scanned text (S-030 FR-A4, T-167).
 *
 * @property start inclusive offset of the whole link construct
 * @property end exclusive offset just after the construct
 * @property target link target as written: `https://example.com`, `file:a.org`,
 *   `*Heading` — no scheme stripping, no brackets
 */
data class OrgInlineLink(
    val start: Int,
    val end: Int,
    val target: String,
)
