# Bundled Emacs distribution — provenance and licence notices

This directory pins the third-party Emacs distribution that
`scripts/emacs-dist.py` downloads and stages into the APK (ADR-0012, S-010).
**No third-party binary is committed to git**; only this manifest, the machine
readable pins (`packages.tsv`) and the GPL text live in the repository.

## What is bundled

| Item | Value |
|---|---|
| Upstream | GNU Emacs 31.1 (`https://www.gnu.org/software/emacs/`) |
| Distribution | Termux `emacs` package **31.1-3**, Android/bionic aarch64 (x86_64 rows are kept for pin history only) |
| Repository | `https://packages.termux.dev/apt/termux-main` (pinned in `packages.tsv`) |
| Emacs package URL | `https://packages.termux.dev/apt/termux-main/pool/main/e/emacs/emacs_31.1-3_aarch64.deb` |
| Emacs package sha256 (aarch64) | `034ee6dc2c4d8663660934700fc4d922061868711fe7c9008f1e292151a61b12` |
| Emacs package sha256 (x86_64) | `655ceec04b62e1d83d6188fa378e077675f62cb2fec6f0c898dbe736373a976f` (not built since 2026-11-11, T-099) |
| Licence | GNU GPL v3 or later (see `COPYING-GPL-3.0.txt`) |
| ABIs shipped | `arm64-v8a` only (one APK; x86_64 dropped in T-099) |

Package metadata (`Version`, `Depends`) is recorded verbatim in `packages.tsv`;
every downloaded `.deb` is verified against the pinned sha256 before use, and a
mismatch aborts the build.

## What the build does with it

1. Downloads the pinned `.deb` files into `~/.gradle/caches/emacs-dist/`
   (outside the repository) and verifies sha256/size.
2. Extracts `usr/bin/emacs-31.1` into `jniLibs/<abi>/libemacs.so`, together
   with the shared libraries its ELF `DT_NEEDED` closure requires
   (`libgnutls`, `libxml2`, `libncursesw`, `libsqlite3`, `libtree-sitter`,
   `libgmp`, `libz`, `libzstd`, `libiconv`, `libffi`, `libidn2`, `libp11-kit`,
   `libtasn1`, `libunistring`, `libacl`, `libattr`, `libandroid-support`).
   `DT_RUNPATH` is rewritten to `$ORIGIN` so the sidecar resolves **only** its
   own libraries in `nativeLibraryDir`; version suffixes are dropped from file
   names (`libz.so.1` → `libz1.so`) because Android only packages `lib*.so`,
   and the `DT_NEEDED` strings are rewritten to match.
3. Packs Emacs' arch-independent data (`lisp/`, `site-lisp/`, and
   `etc/{DOC,themes,charsets,schema}`) into `assets/emacs/emacs-31.1-3-data.zip`.
   Byte-code sources (`*.el.gz`) that have a compiled `.elc` counterpart and the
   GUI/help assets (`etc/images`, `etc/refcards`, `etc/tutorials`, NEWS files)
   are dropped: they cost ~20 MB and are unusable in batch mode.

Nothing is downloaded at runtime; the app has no `INTERNET` permission
(ADR-0010).

## Licence and attribution (GPLv3)

GNU Emacs is free software under the **GNU General Public License, version 3 or
later**. It is bundled as a separate program and is driven over JSON-RPC on
stdio, which the andromacs app talks to as an external process; the app itself
remains under Apache-2.0. The bridge module
(`app/src/main/assets/emacs/andromacs-bridge.el`) is loaded *into* Emacs and is
therefore additionally licensed GPL-3.0-or-later (its header says so).

Redistribution obligations that this repository satisfies:

- **Licence text** — `COPYING-GPL-3.0.txt` (copied verbatim from the Emacs
  source distribution), shipped to users on request and included in the
  documentation bundle.
- **Notice of modification** — andromacs modifies the binaries only in their
  ELF dynamic metadata (`DT_RUNPATH`, `DT_NEEDED` strings) so that they run from
  an Android app sandbox. The Emacs and library *sources* are unmodified.
- **Offer of source** — the exact upstream sources are publicly available:
  - GNU Emacs 31.1: `https://ftp.gnu.org/gnu/emacs/emacs-31.1.tar.xz`
  - Emacs git: `https://git.savannah.gnu.org/cgit/emacs.git`
  - Termux package build recipes: `https://github.com/termux/termux-packages/tree/master/packages/emacs`
  - The exact patches/versions used by Termux are pinned by the package version
    `31.1-3` in `packages.tsv`.
- **Third-party licences of the libraries** — the shipped libraries come from
  the Termux packages listed in `packages.tsv` (GPL/LGPL/BSD-style; each
  package's `copyright` file is part of the `.deb` in the build cache). The
  licence of every shipped library is available from
  `https://github.com/termux/termux-packages`.

Legal review before a public release is still required (tracked in ADR-0012 /
S-010); this file records the facts, it is not legal advice.

## Build prerequisites

`scripts/emacs-dist.py` needs **Python 3.8+** (stdlib only; `.deb` is an `ar`
archive with `tar.xz` payload) and network access on the first build. Artifacts
are cached in `~/.gradle/caches/emacs-dist/`, so later builds work offline; pass
`-PemacsDistOffline=true` to forbid downloads or `-PskipEmacsDist=true` to build
without the bundled engine at all.

## How to update

1. Pick the new Termux package versions and refresh `packages.tsv` (URL,
   version, sha256, size for every package and ABI).
2. Bump `emacsDist` in `gradle/libs.versions.toml`.
3. Rebuild (`./gradlew assembleDebug`) and run the emulator handshake
   (`hello`/`status`) on arm64 before releasing — see S-010 AC-5.
4. Update this file's table.
