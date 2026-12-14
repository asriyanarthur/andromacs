#!/usr/bin/env bash
#
# Task-close helper (T-396, ADR-0028): mechanizes the SAFE part of the
# document contour required by docs/15 (p.7 / R-HANDOFF / R-DEPLOY):
#
#   1. update the status cell of a task row in docs/BACKLOG.md;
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

# --- 2. Update the BACKLOG status cell ---------------------------------------
BACKLOG="docs/BACKLOG.md"
ROW_COUNT="$(awk -F'|' -v id="$TASK_ID" '
    /^\|/ && $0 ~ id {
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
awk -F'|' -v id="$TASK_ID" -v st="$NEW_STATUS" '{
    if ($0 ~ /^\|/ && $0 ~ id) {
        s=$(NF-1); gsub(/^[ \t]+|[ \t]+$/, "", s);
        if (s ~ /^(todo|in-progress|blocked|done)/) $(NF-1)=" " st " ";
    }
    print
}' OFS='|' "$BACKLOG" > "$TMP"
mv "$TMP" "$BACKLOG"
echo "[ OK ] BACKLOG: $TASK_ID -> $NEW_STATUS"

# --- 3. STATE.md budget check -------------------------------------------------
STATE_LINES="$(wc -l < docs/STATE.md | tr -d ' ')"
if [ "$STATE_LINES" -ge 78 ]; then
    echo "[WARN] STATE.md is already $STATE_LINES lines (limit 80): compact it before adding a line" >&2
else
    echo "[ OK ] STATE.md: $STATE_LINES/80 lines (date line is updated manually)"
fi

# --- 4. Deployment registry row (R-DEPLOY) -----------------------------------
if [ -n "$APK_PATH" ]; then
    if [ ! -f "$APK_PATH" ]; then
        echo "task-close: APK not found: $APK_PATH" >&2
        exit 1
    fi
    SIZE="$(stat -f %z "$APK_PATH" 2>/dev/null || stat -c %s "$APK_PATH")"
    if command -v sha256sum >/dev/null 2>&1; then
        SHA="$(sha256sum "$APK_PATH" | cut -c1-16)"
    elif command -v shasum >/dev/null 2>&1; then
        SHA="$(shasum -a 256 "$APK_PATH" | cut -c1-16)"
    else
        echo "task-close: no sha256sum/shasum — compute the hash manually" >&2
        exit 1
    fi
    HEAD_SHORT="$(git rev-parse --short HEAD)"
    TODAY="$(date +%F)"
    echo
    echo "Ready deployment registry row (paste as the FIRST table row in docs/history/deployments.md):"
    echo "| $TODAY | $TASK_ID — <build summary> | \`$HEAD_SHORT\` | $SIZE | \`$SHA…\` | <gate evidence: check.sh, connected, Maestro, review, dogfood> |"
fi

# --- 5. Manual checklist ------------------------------------------------------
echo
echo "Remaining manual steps (narrative — the script never writes these):"
echo "  1. docs/tasks/${TASK_ID}-*.md — status, history, circles, evidence (the only full report)."
echo "  2. docs/STATE.md — date/status line (limit 80 lines)."
echo "  3. docs/HANDOFF.md — resume point; one line per closed task."
echo "  4. CHANGELOG.md — only if the change is user-visible (<=3 lines)."
echo "  5. docs/lessons.md — only if the task produced a lesson beyond itself."
echo "  6. docs/reviews/ — R-REVIEW-IND report link (required for M/L before done)."
echo "  7. For done: move the BACKLOG row to the milestone archive (done rows are forbidden in tables)."
