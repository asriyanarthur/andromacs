#!/usr/bin/env bash
#
# Task-close helper (T-396, ADR-0028): mechanizes the SAFE part of the
# document contour required by docs/15 (p.7 / R-HANDOFF / R-DEPLOY):
#
#   1. update the status cell of a task row in docs/BACKLOG.md
#      (for done: REMOVE the row — done rows are forbidden in tables,
#      docs/15 p.7a; archiving the task is a manual narrative step);
#   2. check the STATE.md 80-line budget before you edit it manually;
#   3. with --apk <path>: print a ready-to-paste row for
#      docs/history/deployments.md (date, HEAD, size, sha256 first 16 chars);
#   4. print the remaining manual checklist (parts that need judgment).
#
# The script NEVER edits STATE.md, HANDOFF.md, task files or lessons.md:
# those carry narrative that only the executor can write honestly.
#
# Usage:
#   scripts/task-close.sh <T-XXX> <new-status> [--apk <path>]
#   statuses: todo | in-progress | blocked | done
#   done = the BACKLOG row is removed; the task file is the full report,
#   and the closed task is mentioned in BACKLOG/archive narrative manually.
#
# The script fails closed on unknown inputs; no bypass needed.

set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$REPO_ROOT" || exit 1

usage() {
    echo "Usage: scripts/task-close.sh <T-XXX> <todo|in-progress|blocked|done> [--apk <path>]" >&2
    exit 2
}

[ $# -ge 2 ] || usage
TASK_ID="$1"
NEW_STATUS="$2"
shift 2

case "$TASK_ID" in
    T-[0-9][0-9][0-9]*) ;;
    *) echo "task-close: ID must look like T-XXX, got: $TASK_ID" >&2; exit 2 ;;
esac
case "$NEW_STATUS" in
    todo|in-progress|blocked|done) ;;
    *) echo "task-close: unknown status: $NEW_STATUS" >&2; exit 2 ;;
esac

APK_PATH=""
while [ $# -gt 0 ]; do
    case "$1" in
        --apk) [ $# -ge 2 ] || usage; APK_PATH="$2"; shift 2 ;;
        *) usage ;;
    esac
done

# --- 1. Task file must exist -------------------------------------------------
if ! ls "docs/tasks/${TASK_ID}"-*.md >/dev/null 2>&1; then
    echo "task-close: task file not found: docs/tasks/${TASK_ID}-*.md" >&2
    exit 1
fi

# --- 2. --apk validation BEFORE any BACKLOG mutation (D-5: atomic failure) ----
APK_SIZE=""
APK_SHA=""
if [ -n "$APK_PATH" ]; then
    if [ ! -f "$APK_PATH" ]; then
        echo "task-close: APK not found: $APK_PATH" >&2
        exit 1
    fi
    APK_SIZE="$(stat -f %z "$APK_PATH" 2>/dev/null || stat -c %s "$APK_PATH")"
    if command -v sha256sum >/dev/null 2>&1; then
        APK_SHA="$(sha256sum "$APK_PATH" | cut -c1-16)"
    elif command -v shasum >/dev/null 2>&1; then
        APK_SHA="$(shasum -a 256 "$APK_PATH" | cut -c1-16)"
    else
        echo "task-close: no sha256sum/shasum — compute the hash manually" >&2
        exit 1
    fi
fi

# --- 3. Update the BACKLOG row ------------------------------------------------
# Anchor on the table-link form "[T-396]": a bare ID would also match as a
# substring of another ID or a mention in prose/description cells.
BACKLOG="docs/BACKLOG.md"
ANCHOR="[$TASK_ID]"
ROW_COUNT="$(awk -F'|' -v id="$ANCHOR" '
    /^\|/ && index($0, id) > 0 {
        s=$(NF-1); gsub(/^[ \t]+|[ \t]+$/, "", s);
        if (s ~ /^(todo|in-progress|blocked|done)/) n++
    } END { print n + 0 }' "$BACKLOG")"
if [ "$ROW_COUNT" -eq 0 ]; then
    echo "task-close: task $TASK_ID row not found in $BACKLOG (add it manually)" >&2
    exit 1
fi
if [ "$ROW_COUNT" -gt 1 ]; then
    echo "task-close: task $TASK_ID matches $ROW_COUNT BACKLOG rows — update manually" >&2
    exit 1
fi

TMP="$(mktemp)"
if [ "$NEW_STATUS" = "done" ]; then
    # docs-lint forbids done rows in BACKLOG tables (docs/15 p.7a, T-296):
    # remove the row; the closed task goes to the milestone archive or the
    # narrative — the task file remains the only full report.
    awk -F'|' -v id="$ANCHOR" '
        /^\|/ && index($0, id) > 0 {
            s=$(NF-1); gsub(/^[ \t]+|[ \t]+$/, "", s);
            if (s ~ /^(todo|in-progress|blocked|done)/) next;
        }
        { print }' "$BACKLOG" > "$TMP"
    mv "$TMP" "$BACKLOG"
    echo "[ OK ] BACKLOG: row $TASK_ID removed (done rows are forbidden in tables; archive per docs/15 p.7a)"
else
    awk -F'|' -v id="$ANCHOR" -v st="$NEW_STATUS" '{
        if ($0 ~ /^\|/ && index($0, id) > 0) {
            s=$(NF-1); gsub(/^[ \t]+|[ \t]+$/, "", s);
            if (s ~ /^(todo|in-progress|blocked|done)/) $(NF-1)=" " st " ";
        }
        print
    }' OFS='|' "$BACKLOG" > "$TMP"
    mv "$TMP" "$BACKLOG"
    echo "[ OK ] BACKLOG: $TASK_ID -> $NEW_STATUS"
fi

# --- 4. STATE.md budget check -------------------------------------------------
STATE_LINES="$(wc -l < docs/STATE.md | tr -d ' ')"
if [ "$STATE_LINES" -ge 78 ]; then
    echo "[WARN] STATE.md is already $STATE_LINES lines (limit 80): compact it before adding a line" >&2
else
    echo "[ OK ] STATE.md: $STATE_LINES/80 lines (date line is updated manually)"
fi

# --- 5. Deployment registry row (R-DEPLOY) -----------------------------------
if [ -n "$APK_PATH" ]; then
    HEAD_SHORT="$(git rev-parse --short HEAD)"
    TODAY="$(date +%F)"
    echo
    echo "Ready deployment registry row (paste as the FIRST table row in docs/history/deployments.md):"
    echo "| $TODAY | $TASK_ID — <build summary> | \`$HEAD_SHORT\` | $APK_SIZE | \`${APK_SHA}…\` | <gate evidence: check.sh, connected, Maestro, review, dogfood> |"
fi

# --- 6. Manual checklist ------------------------------------------------------
echo
echo "Remaining manual steps (narrative — the script never writes these):"
echo "  1. docs/tasks/${TASK_ID}-*.md — status, history, circles, evidence (the only full report)."
echo "  2. docs/STATE.md — date/status line (limit 80 lines)."
echo "  3. docs/HANDOFF.md — resume point; one line per closed task."
echo "  4. CHANGELOG.md — only if the change is user-visible (<=3 lines)."
echo "  5. docs/lessons.md — only if the task produced a lesson beyond itself."
echo "  6. docs/reviews/ — R-REVIEW-IND report link (required for M/L before done)."
echo "  7. For done: the BACKLOG row is already removed — add the closed task to the"
echo "     milestone archive (or a narrative line in BACKLOG) and keep the task file as the full report."
