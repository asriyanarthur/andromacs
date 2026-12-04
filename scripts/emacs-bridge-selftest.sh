#!/usr/bin/env bash
#
# Run the andromacs bridge self-check against the real bundled Emacs sidecar on
# a connected device/emulator (S-011, T-062).
#
# The script needs a debug build of the app installed (so `run-as` works) and
# copies the fixture mirror into the app's private files dir; nothing outside
# the app sandbox is kept (the temporary directory is removed afterwards).
#
# Usage:
#   ./scripts/emacs-bridge-selftest.sh [--serial SERIAL] [--keep]
#
# Environment (optional):
#   ANDROID_HOME   Android SDK root (default: /opt/homebrew/share/android-commandlinetools)
#   APP_ID         application id (default: com.example.andromacs)
#   ABI            app ABI directory under lib/ (default: arm64)
#
# Exit code: 0 when every check passed, 1 otherwise.

set -uo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$REPO_ROOT" || exit 1

SERIAL=()
KEEP=0
while [ $# -gt 0 ]; do
    case "$1" in
        --serial) SERIAL=(-s "$2"); shift 2 ;;
        --keep) KEEP=1; shift ;;
        *) echo "unknown argument: $1" >&2; exit 2 ;;
    esac
done

ANDROID_HOME="${ANDROID_HOME:-/opt/homebrew/share/android-commandlinetools}"
ADB="$ANDROID_HOME/platform-tools/adb"
APP_ID="${APP_ID:-com.example.andromacs}"
ABI="${ABI:-arm64}"

BRIDGE="app/src/main/assets/emacs/andromacs-bridge.el"
SELFTEST="emacs/tests/andromacs-bridge-self-test.el"
FIXTURES="test-fixtures/org"
# Capture/refile/export/agenda fixtures live outside test-fixtures/org: the
# Rust golden tests scan that whole directory, these files are bridge-only.
CAPTURE_FIXTURES="emacs/tests/fixtures"

for file in "$ADB" "$BRIDGE" "$SELFTEST" "$CAPTURE_FIXTURES/capture-olp.org" \
            "$CAPTURE_FIXTURES/refile-source.org" "$CAPTURE_FIXTURES/refile-target.org" \
            "$CAPTURE_FIXTURES/refile-last.org" "$CAPTURE_FIXTURES/refile-empty.org" \
            "$CAPTURE_FIXTURES/export-source.org" "$CAPTURE_FIXTURES/agenda-mtime.org" \
            "$CAPTURE_FIXTURES/clock-basic.org" "$CAPTURE_FIXTURES/clock-empty.org" \
            "$CAPTURE_FIXTURES/clock-compact.org" "$CAPTURE_FIXTURES/tags-inherit.org"; do
    [ -e "$file" ] || { echo "missing $file" >&2; exit 2; }
done

"$ADB" ${SERIAL[@]+"${SERIAL[@]}"} get-state >/dev/null 2>&1 || {
    echo "no device/emulator attached (adb get-state)" >&2
    exit 2
}

adb_shell() { "$ADB" ${SERIAL[@]+"${SERIAL[@]}"} shell "$@"; }
adb_push() { "$ADB" ${SERIAL[@]+"${SERIAL[@]}"} push "$1" "$2" >/dev/null || exit 2; }

# --- resolve installed app paths -------------------------------------------
APK_PATH="$(adb_shell pm path "$APP_ID" | sed -n 's/^package://p' | head -1 | tr -d '\r')"
[ -n "$APK_PATH" ] || { echo "$APP_ID is not installed" >&2; exit 2; }
LIB_FILE="${APK_PATH%/base.apk}/lib/$ABI/libemacs.so"

FILES_DIR="$(adb_shell run-as "$APP_ID" pwd | tr -d '\r')/files"
case "$FILES_DIR" in
    /data/*) ;;
    *) echo "cannot resolve the app files dir (got '$FILES_DIR')" >&2; exit 2 ;;
esac

DATA_VERSION="$(adb_shell run-as "$APP_ID" ls files/emacs | tr -d '\r' | head -1)"
[ -n "$DATA_VERSION" ] || {
    echo "bundled Emacs data is not extracted: open the app, enable the engine once" >&2
    exit 2
}
DATA_DIR="$FILES_DIR/emacs/$DATA_VERSION"

# --- stage the mirror and the scripts inside the app sandbox ---------------
STAGE_LOCAL="$(mktemp -d)"
trap 'rm -rf "$STAGE_LOCAL"' EXIT

mkdir -p "$STAGE_LOCAL/mirror/root/sub" "$STAGE_LOCAL/mirror/root/.conflict-backups"
cp "$FIXTURES"/*.org "$STAGE_LOCAL/mirror/root/"
cp "$CAPTURE_FIXTURES/capture-olp.org" "$STAGE_LOCAL/mirror/root/"
cp "$CAPTURE_FIXTURES/refile-source.org" "$STAGE_LOCAL/mirror/root/"
cp "$CAPTURE_FIXTURES/refile-target.org" "$STAGE_LOCAL/mirror/root/"
cp "$CAPTURE_FIXTURES/refile-last.org" "$STAGE_LOCAL/mirror/root/"
cp "$CAPTURE_FIXTURES/refile-empty.org" "$STAGE_LOCAL/mirror/root/"
cp "$CAPTURE_FIXTURES/export-source.org" "$STAGE_LOCAL/mirror/root/"
cp "$CAPTURE_FIXTURES/agenda-mtime.org" "$STAGE_LOCAL/mirror/root/"
cp "$CAPTURE_FIXTURES/tags-inherit.org" "$STAGE_LOCAL/mirror/root/"
# clock/table fixtures (T-258, S-045): bridge-only, like the capture ones.
for f in "$CAPTURE_FIXTURES"/clock-*.org; do
    cp "$f" "$STAGE_LOCAL/mirror/root/"
done
cp "$FIXTURES/nested.org" "$STAGE_LOCAL/mirror/root/sub/copy.org"
cp "$FIXTURES/simple.org" "$STAGE_LOCAL/mirror/root/.conflict-backups/ignored.org"
: >"$STAGE_LOCAL/mirror/root/state.tsv"
cp "$BRIDGE" "$STAGE_LOCAL/bridge.el"
cp "$SELFTEST" "$STAGE_LOCAL/self-test.el"
tar cf "$STAGE_LOCAL/stage.tar" -C "$STAGE_LOCAL" mirror bridge.el self-test.el

cat >"$STAGE_LOCAL/run.sh" <<EOF
#!/system/bin/sh
set -e
cd \$1
rm -rf selftest
mkdir -p selftest
cd selftest
tar xf /data/local/tmp/andromacs-selftest.tar
cd mirror
TMPDIR=\$1/selftest/tmp \\
ANDROMACS_SELF_TEST_MIRROR=\$1/selftest/mirror \\
EMACSLOADPATH=$DATA_DIR/lisp \\
EMACSDATA=$DATA_DIR/etc \\
$LIB_FILE -Q --batch \\
  --eval '(setq andromacs-bridge-autostart nil)' \\
  -l \$1/selftest/bridge.el \\
  -l \$1/selftest/self-test.el
EOF

adb_push "$STAGE_LOCAL/stage.tar" /data/local/tmp/andromacs-selftest.tar
adb_push "$STAGE_LOCAL/run.sh" /data/local/tmp/andromacs-selftest-run.sh

# --- run --------------------------------------------------------------------
echo "== bridge self-test =="
echo "app:     $APP_ID"
echo "library: $LIB_FILE"
echo "data:    $DATA_DIR"
echo

adb_shell run-as "$APP_ID" sh /data/local/tmp/andromacs-selftest-run.sh "$FILES_DIR" 2>/dev/null
STATUS=$?

if [ "$KEEP" -eq 0 ]; then
    adb_shell run-as "$APP_ID" rm -rf files/selftest >/dev/null 2>&1
fi

echo
if [ "$STATUS" -eq 0 ]; then
    echo "self-test: PASS"
else
    echo "self-test: FAIL (exit $STATUS)"
fi
exit "$STATUS"
