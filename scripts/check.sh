#!/usr/bin/env bash
#
# andromacs repository check script (S-001, T-009).
#
# Runs as much of the verification suite as the environment allows:
#   - docs consistency: scripts/docs-lint.sh (T-396/ADR-0028)
#   - with an Android SDK: gradlew --version, tasks, test, lint, assembleDebug
#   - without an Android SDK: JVM-only tests (:core:io:test, :core:parser:test,
#     :core:editor:test, :core:emacs:test, :core:logging:test, :core:git:test)
#     and a clear, actionable report for the skipped Android part.
#
# The script never fakes success: skipped or failed steps are reported and
# reflected in the exit code.
#
# Usage: ./scripts/check.sh

set -uo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$REPO_ROOT" || exit 1

STATUS=0
FAILED_STEPS=()
SKIPPED_STEPS=()

step_ok()   { echo "[ OK ] $1"; }
step_fail() { echo "[FAIL] $1"; FAILED_STEPS+=("$1"); STATUS=1; }
step_skip() { echo "[SKIP] $1"; SKIPPED_STEPS+=("$1"); }

echo "== andromacs check =="
echo "Repo root: $REPO_ROOT"
echo

# ---------------------------------------------------------------------------
# 1. Java detection
#
# A candidate is accepted only if `java -version` actually succeeds:
# the macOS stub at /usr/bin/java exists even without a JDK and would hang
# (recursive exec) once JAVA_HOME points at /usr.
#
# An explicit JAVA_HOME wins over PATH: `command -v java` may resolve to the
# macOS stub, which blocks the script until its installer prompt is answered.
# ---------------------------------------------------------------------------
JAVA_BIN=""
for candidate in \
    "${JAVA_HOME:-}/bin/java" \
    "$(command -v java 2>/dev/null || true)" \
    /opt/homebrew/opt/openjdk@17/bin/java \
    /opt/homebrew/opt/openjdk@21/bin/java \
    /opt/homebrew/opt/openjdk/bin/java \
    /usr/local/opt/openjdk@17/bin/java \
    /usr/local/opt/openjdk/bin/java; do
    if [ -n "$candidate" ] && [ -x "$candidate" ] && "$candidate" -version >/dev/null 2>&1; then
        JAVA_BIN="$candidate"
        break
    fi
done

if [ -z "$JAVA_BIN" ]; then
    step_fail "Java not found"
    echo "  Install a JDK 17+, e.g.: brew install openjdk@17"
    echo "  Or put a working 'java' on PATH and re-run this script."
    exit "$STATUS"
fi

JAVA_HOME_DIR="$(cd "$(dirname "$JAVA_BIN")/.." && pwd)"
export JAVA_HOME="$JAVA_HOME_DIR"
export PATH="$JAVA_HOME_DIR/bin:$PATH"
echo "Java: $("$JAVA_BIN" -version 2>&1 | head -n 1)  [JAVA_HOME=$JAVA_HOME]"
echo

# ---------------------------------------------------------------------------
# 2. Documentation lint (T-396/ADR-0028): links, STATE/HANDOFF size limits,
# BACKLOG hygiene. Included here so local pre-push and CI verify the same
# set; python3 absence is an honest SKIP, as in docs-lint itself.
# ---------------------------------------------------------------------------
if [ -f scripts/docs-lint.sh ]; then
    echo "---- scripts/docs-lint.sh ----"
    if bash scripts/docs-lint.sh; then
        step_ok "docs-lint"
    else
        step_fail "docs-lint"
    fi
    echo
else
    step_fail "scripts/docs-lint.sh is missing"
fi

# ---------------------------------------------------------------------------
# 3. Gradle wrapper
# ---------------------------------------------------------------------------
if [ ! -x ./gradlew ]; then
    step_fail "./gradlew is missing"
    echo "  Generate it: gradle wrapper --gradle-version 8.14.6"
    exit "$STATUS"
fi

if ./gradlew --version >/dev/null 2>&1; then
    step_ok "gradlew --version"
else
    step_fail "gradlew --version"
fi
echo

# ---------------------------------------------------------------------------
# 4. Rust core (ADR-0016, ADR-0017): cargo tests + the host library for the JVM
# tests. The Rust core is the only parser, so the JVM parser tests
# (:core:parser, :app) need `rust/target/release/liborg_parser.{dylib,so}`.
# Skipped (not failed) when cargo is not installed — the JVM tests then skip
# themselves via `assumeTrue` and this script says so explicitly.
# ---------------------------------------------------------------------------
if ! command -v cargo >/dev/null 2>&1 && [ -x "$HOME/.cargo/bin/cargo" ]; then
    export PATH="$HOME/.cargo/bin:$PATH"
fi

if command -v cargo >/dev/null 2>&1; then
    echo "---- cargo build --release (host library for the JVM tests) ----"
    if (cd rust && cargo build --release); then
        step_ok "cargo build --release (host)"
    else
        step_fail "cargo build --release (host)"
    fi
    echo

    echo "---- cargo test (rust/org-parser) ----"
    if (cd rust && cargo test --quiet); then
        step_ok "cargo test"
    else
        step_fail "cargo test"
    fi
    echo
else
    step_skip "cargo not found — cargo tests are skipped and the JVM parser tests will be SKIPPED (no Rust core)"
    echo
fi

# ---------------------------------------------------------------------------
# 5. Android SDK detection
# ---------------------------------------------------------------------------
SDK_DIR="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [ -z "$SDK_DIR" ] && [ -f local.properties ]; then
    SDK_DIR="$(grep -E '^sdk\.dir=' local.properties | cut -d= -f2-)"
fi
if [ -z "$SDK_DIR" ] && [ -d "$HOME/Library/Android/sdk" ]; then
    SDK_DIR="$HOME/Library/Android/sdk"
fi

SDK_FOUND=0
if [ -n "$SDK_DIR" ] && [ -d "$SDK_DIR" ] && [ -d "$SDK_DIR/platforms" ]; then
    SDK_FOUND=1
fi

if [ "$SDK_FOUND" -eq 1 ]; then
    export ANDROID_HOME="$SDK_DIR"
    echo "Android SDK: $SDK_DIR"
    echo

    echo "---- ./gradlew tasks ----"
    ./gradlew tasks || step_fail "./gradlew tasks"
    echo

    echo "---- ./gradlew test ----"
    ./gradlew test || step_fail "./gradlew test"
    echo

    echo "---- ./gradlew lint ----"
    ./gradlew lint || step_fail "./gradlew lint"
    echo

    echo "---- ./gradlew assembleDebug ----"
    ./gradlew assembleDebug || step_fail "./gradlew assembleDebug"
    echo
else
    step_skip "Android SDK not found — Android build, lint and :app tests are skipped"
    echo
    echo "  This is expected if the machine has no Android SDK installed."
    echo "  To run the full suite:"
    echo "    1. Install Android Studio (or cmdline-tools) and the SDK:"
    echo "       platforms;android-36, build-tools;36.0.0"
    echo "    2. Point the build at it (one of):"
    echo "       export ANDROID_HOME=\"\$HOME/Library/Android/sdk\""
    echo "       or create local.properties with: sdk.dir=/path/to/sdk"
    echo "    3. Re-run: ./scripts/check.sh"
    echo
    echo "  Running the JVM-only test suite instead (no SDK required):"
    echo "---- ./gradlew :core:io:test :core:parser:test :core:editor:test :core:emacs:test :core:logging:test :core:git:test ----"
    ./gradlew :core:io:test :core:parser:test :core:editor:test :core:emacs:test :core:logging:test :core:git:test || step_fail ":core:io:test :core:parser:test :core:editor:test :core:emacs:test :core:logging:test :core:git:test"
    echo
fi

# ---------------------------------------------------------------------------
# 6. Summary
# ---------------------------------------------------------------------------
echo "== Summary =="
if [ "$STATUS" -eq 0 ]; then
    echo "Result: SUCCESS"
else
    echo "Result: FAILURE"
fi
if [ "${#FAILED_STEPS[@]}" -gt 0 ]; then
    echo "Failed steps:"
    for s in "${FAILED_STEPS[@]}"; do echo "  - $s"; done
fi
if [ "${#SKIPPED_STEPS[@]}" -gt 0 ]; then
    echo "Skipped steps:"
    for s in "${SKIPPED_STEPS[@]}"; do echo "  - $s"; done
fi

exit "$STATUS"
