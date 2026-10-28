#!/usr/bin/env bash
#
# OrgDroid: run the JVM-only test suite (no Android SDK required).
#
# Falls back gracefully when Java is missing, printing installation hints
# instead of failing silently.
#
# Usage: ./scripts/maybe-run-tests.sh

set -uo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$REPO_ROOT" || exit 1

JAVA_BIN=""
if command -v java >/dev/null 2>&1; then
    JAVA_BIN="$(command -v java)"
else
    for candidate in \
        /opt/homebrew/opt/openjdk@17/bin/java \
        /opt/homebrew/opt/openjdk@21/bin/java \
        /opt/homebrew/opt/openjdk/bin/java \
        /usr/local/opt/openjdk@17/bin/java; do
        if [ -x "$candidate" ]; then
            JAVA_BIN="$candidate"
            break
        fi
    done
fi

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

# configure-on-demand keeps the :app module (AGP requires an Android SDK) out
# of configuration, so this works on machines without a SDK. See ADR-0009.
./gradlew -Dorg.gradle.configureondemand=true :core:io:test
