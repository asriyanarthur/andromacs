#!/usr/bin/env bash
#
# Installs the repository's git hooks (T-141).
#
# What it does:
#   1. points git at the tracked hook directory: git config core.hooksPath .githooks
#   2. makes every hook in .githooks/ executable (chmod +x)
#   3. verifies pre-push (check.sh), pre-commit (docs-lint) and commit-msg
#      (Conventional Commits + task-guard + fixture-guard, T-396) are
#      present and executable
#
# It is idempotent: running it again changes nothing and succeeds.
#
# Activate once per clone:
#   scripts/install-hooks.sh
#
# Pre-push hook bypass (when needed):
#   git push --no-verify
#
# Usage: scripts/install-hooks.sh
#
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$REPO_ROOT"

if ! git rev-parse --is-inside-work-tree >/dev/null 2>&1; then
    echo "install-hooks: $REPO_ROOT is not a git working tree" >&2
    exit 1
fi

HOOKS_DIR=".githooks"
if [ ! -d "$HOOKS_DIR" ]; then
    echo "install-hooks: $HOOKS_DIR/ not found (run from a full checkout)" >&2
    exit 1
fi

# 1. Tracked hook directory. Idempotent: same value written again.
git config core.hooksPath "$HOOKS_DIR"

# 2. Executable bits. `find` covers every hook, including ones added later.
find "$HOOKS_DIR" -maxdepth 1 -type f ! -name '*.md' -exec chmod +x {} +

# 3. Verify the hooks we rely on (pre-push T-141; pre-commit/commit-msg T-296).
for hook in pre-push pre-commit commit-msg; do
    if [ ! -x "$HOOKS_DIR/$hook" ]; then
        echo "install-hooks: $HOOKS_DIR/$hook is missing or not executable" >&2
        exit 1
    fi
done

echo "install-hooks: core.hooksPath=$(git config --get core.hooksPath)"
echo "install-hooks: hooks are executable in $HOOKS_DIR/"
echo "install-hooks: done (pre-push → check.sh; pre-commit → docs-lint; commit-msg → Conventional Commits + task-guard + fixture-guard; bypass: --no-verify)"
