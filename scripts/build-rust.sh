#!/usr/bin/env bash
#
# Builds the Rust parser core (ADR-0016, S-015).
#
#   host    → rust/target/release/liborg_parser.dylib   (JVM tests)
#   android → rust/target/android/<abi>/liborg_parser.so (the APK's jniLibs)
#
# Usage:
#   scripts/build-rust.sh [--host-only] [--skip-tests] [--out <dir>] [--abi a,b]
#
# The default ABI set is arm64-v8a only (T-099).  Other ABIs are still wired in
# the `case` below but are built only when passed explicitly via --abi.
#
# The Android build needs the NDK ($ANDROID_HOME/ndk/<version>, or $NDK).
# --host-only skips it entirely (no NDK required) — the app then falls back to
# the Kotlin parser (NFR-14), which is why the Gradle build never requires this
# script to succeed for anything but the packaged library.
#
set -euo pipefail

cd "$(dirname "$0")/.."

HOST_ONLY=0
SKIP_TESTS=0
OUT_DIR="rust/target/android"
ABIS="arm64-v8a"

while [[ $# -gt 0 ]]; do
  case "$1" in
    --host-only) HOST_ONLY=1 ;;
    --skip-tests) SKIP_TESTS=1 ;;
    --out) OUT_DIR="$2"; shift ;;
    --abi) ABIS="$2"; shift ;;
    *) echo "unknown argument: $1" >&2; exit 2 ;;
  esac
  shift
done

# cargo lives in ~/.cargo/bin unless the user changed it; the Gradle daemon
# does not inherit an interactive shell's PATH.
if ! command -v cargo >/dev/null 2>&1 && [[ -x "$HOME/.cargo/bin/cargo" ]]; then
  export PATH="$HOME/.cargo/bin:$PATH"
fi

if ! command -v cargo >/dev/null 2>&1; then
  echo "cargo is not installed (https://rustup.rs); the Rust core is skipped" >&2
  exit 3
fi

# Resolve the output directory before changing into the workspace.
mkdir -p "$OUT_DIR"
OUT_DIR="$(cd "$OUT_DIR" && pwd)"

cd rust

# --- host -------------------------------------------------------------------
cargo build --release
if [[ "$SKIP_TESTS" -ne 1 ]]; then
  cargo test --release --quiet
fi

if [[ "$HOST_ONLY" -eq 1 ]]; then
  exit 0
fi

# --- android ----------------------------------------------------------------
NDK_DIR="${NDK:-}"
if [[ -z "$NDK_DIR" ]]; then
  ANDROID_HOME="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
  CANDIDATE="$(ls -1 "$ANDROID_HOME/ndk" 2>/dev/null | sort -V | tail -1 || true)"
  if [[ -n "$CANDIDATE" ]]; then
    NDK_DIR="$ANDROID_HOME/ndk/$CANDIDATE"
  fi
fi
if [[ -z "$NDK_DIR" || ! -d "$NDK_DIR" ]]; then
  echo "the Android NDK was not found; pass --host-only or install it (sdkmanager --install 'ndk;27.2.12479018')" >&2
  exit 3
fi
echo "using NDK: $NDK_DIR"

TOOLCHAIN="$NDK_DIR/toolchains/llvm/prebuilt/darwin-x86_64"
if [[ ! -d "$TOOLCHAIN" ]]; then
  TOOLCHAIN="$NDK_DIR/toolchains/llvm/prebuilt/linux-x86_64"
fi
API=26

mkdir -p "$OUT_DIR"
mkdir -p "$OUT_DIR"
IFS=',' read -ra ABI_LIST <<< "$ABIS"
for ABI in "${ABI_LIST[@]}"; do
  case "$ABI" in
    arm64-v8a) TARGET=aarch64-linux-android ;;
    x86_64) TARGET=x86_64-linux-android ;;  # not built by default (T-099)
    armeabi-v7a) TARGET=armv7-linux-androideabi ;;
    *) echo "unsupported ABI: $ABI" >&2; exit 2 ;;
  esac

  CLANG="$TOOLCHAIN/bin/${TARGET}${API}-clang"
  CXX="$TOOLCHAIN/bin/${TARGET}${API}-clang++"
  AR="$TOOLCHAIN/bin/llvm-ar"
  export "CC_${TARGET//-/_}"="$CLANG"
  export "CXX_${TARGET//-/_}"="$CXX"
  export "AR_${TARGET//-/_}"="$AR"
  export "RANLIB_${TARGET//-/_}"="$TOOLCHAIN/bin/llvm-ranlib"
  export "CARGO_TARGET_$(echo "${TARGET//-/_}" | tr '[:lower:]' '[:upper:]')_LINKER"="$CLANG"

  cargo build --release --target "$TARGET"
  mkdir -p "$OUT_DIR/$ABI"
  cp -f "target/$TARGET/release/liborg_parser.so" "$OUT_DIR/$ABI/liborg_parser.so"
  echo "staged: $OUT_DIR/$ABI/liborg_parser.so"
done
