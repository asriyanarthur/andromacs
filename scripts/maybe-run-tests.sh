#!/usr/bin/env bash
#
# andromacs: run the JVM-only test suite (no Android SDK required).
#
# Falls back gracefully when Java is missing, printing installation hints
# instead of failing silently.
#
# Usage: ./scripts/maybe-run-tests.sh

set -uo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$REPO_ROOT" || exit 1

JAVA_BIN=""
for candidate in \
    "$(command -v java 2>/dev/null || true)" \
    /opt/homebrew/opt/openjdk@17/bin/java \
    /opt/homebrew/opt/openjdk@21/bin/java \
    /opt/homebrew/opt/openjdk/bin/java \
    /usr/local/opt/openjdk@17/bin/java \
    /usr/local/opt/openjdk/bin/java; do
    # Accept only candidates that really work: the macOS /usr/bin/java stub
    # exists without a JDK and must not be picked.
    if [ -n "$candidate" ] && [ -x "$candidate" ] && "$candidate" -version >/dev/null 2>&1; then
        JAVA_BIN="$candidate"
        break
    fi
done

if [ -z "$JAVA_BIN" ]; then
    echo "Java not found: cannot run tests."
    echo "Install a JDK 17+ (e.g. 'brew install openjdk@17') and re-run."
    exit 1
fi

JAVA_HOME_DIR="$(cd "$(dirname "$JAVA_BIN")/.." && pwd)"
export JAVA_HOME="$JAVA_HOME_DIR"
export PATH="$JAVA_HOME_DIR/bin:$PATH"

if [ ! -x ./gradlew ]; then
    echo "./gradlew is missing: generate it with 'gradle wrapper --gradle-version 8.14.6'."
    exit 1
fi

# JVM-only tests work without an Android SDK: the build configures fine
# (AGP is applied lazily per-task), and only :app task execution needs the SDK.
./gradlew :core:io:test :core:parser:test :core:editor:test :core:emacs:test :core:logging:test
