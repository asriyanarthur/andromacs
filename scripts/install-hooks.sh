#!/usr/bin/env bash
#
# Installs the repository's git hooks (T-141).
#
# What it does:
#   1. points git at the tracked hook directory: git config core.hooksPath .githooks
#   2. makes every hook in .githooks/ executable (chmod +x)
#   3. verifies that the pre-push hook is present and executable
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

# 3. Verify the hook we rely on.
if [ ! -x "$HOOKS_DIR/pre-push" ]; then
    echo "install-hooks: $HOOKS_DIR/pre-push is missing or not executable" >&2
    exit 1
fi

echo "install-hooks: core.hooksPath=$(git config --get core.hooksPath)"
echo "install-hooks: hooks are executable in $HOOKS_DIR/"
echo "install-hooks: done (pre-push runs scripts/check.sh; bypass: git push --no-verify)"
