#!/usr/bin/env python3
"""Fetch and stage the bundled Emacs distribution for the andromacs APK (ADR-0012).

The repository never contains third-party binaries.  This script:

1. reads the pinned package manifest (``app/emacs-dist/packages.tsv``),
2. downloads each Termux ``.deb`` into a cache outside the repository
   (``~/.gradle/caches/emacs-dist`` by default) and verifies its sha256,
3. extracts the Emacs binary and the shared libraries it needs (the closure is
   computed from the ELF ``DT_NEEDED`` entries, not guessed),
4. writes ``jniLibs/<abi>/libemacs.so`` plus the required libraries, with
   ``DT_RUNPATH`` rewritten to ``$ORIGIN`` (so the sidecar finds its own
   libraries in ``nativeLibraryDir`` and nowhere else) and library file names
   normalised to ``lib*.so`` (the Android build only packages that shape),
5. packs the Emacs Lisp/``etc`` tree into a single zip asset that the app
   extracts once into ``filesDir``.

Output layout (consumed by ``app/build.gradle.kts``)::

    <out>/jniLibs/arm64-v8a/libemacs.so
    <out>/jniLibs/arm64-v8a/lib*.so
    <out>/assets/emacs/emacs-<version>-data.zip

The script is idempotent and quiet on rebuilds: a stamp file records the hash of
the manifest, this script and the requested ABIs, and nothing is re-done when it
matches.  Downloads happen only here (build time); the app itself has no
network permission (ADR-0010).

Usage::

    python3 scripts/emacs-dist.py --out app/build/emacs-dist \
        --abi arm64-v8a
"""

from __future__ import annotations

import argparse
import hashlib
import io
import os
import shutil
import struct
import sys
import tempfile
import urllib.request
import zipfile

REPO_ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
DEFAULT_MANIFEST = os.path.join(REPO_ROOT, "app", "emacs-dist", "packages.tsv")
DEFAULT_CACHE = os.path.join(
    os.path.expanduser("~"), ".gradle", "caches", "emacs-dist"
)
DEFAULT_ABIS = "arm64-v8a"

ABI_TO_ARCH = {
    "arm64-v8a": "aarch64",
    # Not built by default (T-099); kept for reproducible pinning/history.
    "x86_64": "x86_64",
}

# Termux installs everything under this prefix; the values are baked into the
# binary and its libraries, so they are also what we rewrite.
TERMUX_PREFIX = "/data/data/com.termux/files/usr"

# Directories of Emacs' arch-independent data that are worth shipping to a
# headless engine.  GUI/help assets (images, refcards, tutorials, NEWS) are
# deliberately omitted: they cost megabytes and are unusable in batch mode.
KEPT_ETC = ("DOC", "themes", "charsets", "schema")

# Libraries provided by Android itself; never shipped from Termux.
SYSTEM_SONAMES = {
    "libc.so",
    "libm.so",
    "libdl.so",
    "liblog.so",
    "libandroid.so",
    "libstdc++.so",
    "libGLESv1_CM.so",
    "libGLESv2.so",
    "libEGL.so",
}


def log(message: str) -> None:
    print(f"[emacs-dist] {message}", flush=True)


def fail(message: str) -> "NoReturn":  # type: ignore[name-defined]
    print(f"[emacs-dist] ERROR: {message}", file=sys.stderr, flush=True)
    raise SystemExit(1)


# ---------------------------------------------------------------------------
# ELF helpers (64-bit little-endian, which is all we ship)
# ---------------------------------------------------------------------------

DT_NULL, DT_NEEDED, DT_STRTAB, DT_SONAME, DT_RPATH, DT_RUNPATH = 0, 1, 5, 14, 15, 29


class Elf:
    """Minimal dynamic-section view of an ELF64 LE shared object."""

    def __init__(self, path: str) -> None:
        self.path = path
        with open(path, "rb") as handle:
            self.data = bytearray(handle.read())
        if self.data[:4] != b"\x7fELF" or self.data[4] != 2 or self.data[5] != 1:
            fail(f"not an ELF64 little-endian file: {path}")
        (e_shoff,) = struct.unpack_from("<Q", self.data, 0x28)
        (e_shentsize, e_shnum) = struct.unpack_from("<HH", self.data, 0x3A)
        # Prefer section headers: they give exact string-table offsets, while
        # program headers would require mapping vaddrs to file offsets.
        self.dynstr_offset = None
        self.dynstr_size = 0
        self.dynamic = []
        for index in range(e_shnum):
            base = e_shoff + index * e_shentsize
            (sh_type,) = struct.unpack_from("<I", self.data, base + 4)
            (sh_offset, sh_size) = struct.unpack_from("<QQ", self.data, base + 24)
            (sh_link,) = struct.unpack_from("<I", self.data, base + 40)
            (sh_entsize,) = struct.unpack_from("<Q", self.data, base + 56)
            if sh_type == 6 and self.dynstr_offset is None:  # SHT_DYNAMIC
                self.dynamic_offset = sh_offset
                count = sh_size // (sh_entsize or 16)
                for entry in range(count):
                    offset = sh_offset + entry * (sh_entsize or 16)
                    (tag, value) = struct.unpack_from("<qQ", self.data, offset)
                    self.dynamic.append((tag, value))
                link = sh_link
                link_base = e_shoff + link * e_shentsize
                (self.dynstr_offset, self.dynstr_size) = struct.unpack_from(
                    "<QQ", self.data, link_base + 24
                )
        if not self.dynamic or self.dynstr_offset is None:
            fail(f"no dynamic section in {path}")

    def _string(self, offset: int) -> str:
        start = self.dynstr_offset + offset
        end = self.data.index(b"\x00", start)
        return self.data[start:end].decode("utf-8", "replace")

    def needed(self) -> list[str]:
        return [self._string(value) for tag, value in self.dynamic if tag == DT_NEEDED]

    def soname(self) -> str | None:
        for tag, value in self.dynamic:
            if tag == DT_SONAME:
                return self._string(value)
        return None

    def runpath(self) -> str | None:
        for tag, value in self.dynamic:
            if tag in (DT_RUNPATH, DT_RPATH):
                return self._string(value)
        return None

    def replace_string(self, old: str, new: str) -> bool:
        """Overwrite the dynamic string OLD with NEW in place.

        Only shrinking is possible without rewriting the ELF; caller checks it.
        """
        encoded_old = old.encode() + b"\x00"
        encoded_new = new.encode() + b"\x00"
        if len(encoded_new) > len(encoded_old):
            fail(f"{self.path}: cannot grow dynamic string {old!r} to {new!r}")
        if not encoded_old.startswith(encoded_new):
            # Overwrite all bytes of the entry: new name, then NUL padding.
            encoded_new = encoded_new + b"\x00" * (len(encoded_old) - len(encoded_new))
        patched = False
        for tag, value in self.dynamic:
            if tag not in (DT_NEEDED, DT_SONAME, DT_RPATH, DT_RUNPATH):
                continue
            if self._string(value) != old:
                continue
            start = self.dynstr_offset + value
            self.data[start : start + len(encoded_new)] = encoded_new
            patched = True
        return patched

    def save(self, path: str) -> None:
        os.makedirs(os.path.dirname(path), exist_ok=True)
        with open(path, "wb") as handle:
            handle.write(self.data)


# ---------------------------------------------------------------------------
# Manifest / download
# ---------------------------------------------------------------------------


def sha256_file(path: str) -> str:
    digest = hashlib.sha256()
    with open(path, "rb") as handle:
        for chunk in iter(lambda: handle.read(1 << 20), b""):
            digest.update(chunk)
    return digest.hexdigest()


def read_manifest(path: str) -> list[dict]:
    rows = []
    with open(path, "r", encoding="utf-8") as handle:
        for number, line in enumerate(handle, start=1):
            line = line.strip()
            if not line or line.startswith("#"):
                continue
            fields = line.split("\t")
            if len(fields) != 6:
                fail(f"{path}:{number}: expected 6 tab-separated fields")
            arch, package, version, url, sha256, size = fields
            rows.append(
                {
                    "arch": arch,
                    "package": package,
                    "version": version,
                    "url": url,
                    "sha256": sha256,
                    "size": int(size),
                }
            )
    if not rows:
        fail(f"{path}: no packages pinned")
    return rows


def fetch(rows: list[dict], cache: str, offline: bool) -> dict[str, str]:
    os.makedirs(cache, exist_ok=True)
    paths = {}
    for row in rows:
        name = os.path.basename(row["url"])
        target = os.path.join(cache, name)
        if os.path.exists(target) and sha256_file(target) == row["sha256"]:
            paths[row["package"] + "/" + row["arch"]] = target
            continue
        if os.path.exists(target):
            log(f"checksum mismatch in cache, re-downloading {name}")
            os.remove(target)
        if offline:
            fail(
                f"{name} is not in the cache ({cache}); "
                "run the build once with network access"
            )
        log(f"download {name}")
        with urllib.request.urlopen(row["url"], timeout=120) as response:
            payload = response.read()
        if len(payload) != row["size"]:
            fail(f"{name}: expected {row['size']} bytes, got {len(payload)}")
        actual = hashlib.sha256(payload).hexdigest()
        if actual != row["sha256"]:
            fail(f"{name}: sha256 mismatch (expected {row['sha256']}, got {actual})")
        with open(target + ".part", "wb") as handle:
            handle.write(payload)
        os.replace(target + ".part", target)
        paths[row["package"] + "/" + row["arch"]] = target
    return paths


def extract_deb(deb: str, destination: str) -> None:
    """Unpack a .deb (ar archive) into DESTINATION without external tools."""
    with open(deb, "rb") as handle:
        magic = handle.read(8)
        if magic != b"!<arch>\n":
            fail(f"{deb}: not an ar archive")
        while True:
            header = handle.read(60)
            if len(header) < 60:
                break
            name = header[:16].decode("ascii", "replace").strip()
            (size,) = struct.unpack_from("<10s", header, 48)
            length = int(size.decode().strip() or 0)
            payload = handle.read(length)
            if length % 2:
                handle.read(1)
            if not name.rstrip("/").startswith("data.tar"):
                continue
            # macOS' bsdtar reads ar members, but the data member may be
            # compressed with xz/zstd/gzip; use tarfile when possible.
            import tarfile

            with tarfile.open(fileobj=io.BytesIO(payload), mode="r:*") as archive:
                try:
                    archive.extractall(destination, filter="data")
                except TypeError:  # Python < 3.12 has no extraction filters
                    archive.extractall(destination)
            return
    fail(f"{deb}: no data.tar member")


def collect_library_files(root: str) -> dict[str, str]:
    """Map every basename/symlink name under ``*/usr/lib`` to a real file."""
    found = {}
    for directory, _dirs, files in os.walk(root):
        if os.path.basename(os.path.dirname(directory)) != "usr" or (
            os.path.basename(directory) != "lib"
        ):
            continue
        for name in files:
            if ".so" not in name:
                continue
            path = os.path.join(directory, name)
            real = os.path.realpath(path)
            if os.path.isfile(real):
                found[name] = real
    return found


def normalized_name(soname: str) -> str:
    """Android only packages ``lib*.so``; drop the ELF version suffix.

    ``libz.so.1`` -> ``libz1.so``, ``libncursesw.so.6`` -> ``libncursesw6.so``.
    The replacement never grows the string, so it fits into the existing
    ``.dynstr`` entry (required for in-place patching).
    """
    if soname.endswith(".so"):
        return soname
    base, _, version = soname.partition(".so")
    version = version.strip(".")
    return f"{base}{version.replace('.', '')}.so"


def build_jni_libs(rows: list[dict], cache: str, abi: str, destination: str) -> None:
    arch = ABI_TO_ARCH[abi]
    arch_rows = [row for row in rows if row["arch"] == arch]
    emacs_row = next((row for row in arch_rows if row["package"] == "emacs"), None)
    if emacs_row is None:
        fail(f"manifest has no emacs package for {arch}")

    with tempfile.TemporaryDirectory(prefix="emacs-dist-") as work:
        extracted = os.path.join(work, "deb")
        for row in arch_rows:
            deb = os.path.join(cache, os.path.basename(row["url"]))
            extract_deb(deb, extracted)

        # Termux ships `emacs' as a symlink to emacs-<version>; take the real file.
        emacs_binaries = []
        for directory, _dirs, files in os.walk(extracted):
            if not directory.endswith("/usr/bin"):
                continue
            for name in files:
                if name.startswith("emacs-"):
                    emacs_binaries.append(os.path.join(directory, name))
        if len(emacs_binaries) != 1:
            fail(f"{arch}: expected one emacs-<version> binary, found {emacs_binaries}")
        emacs_binary = emacs_binaries[0]

        libraries = collect_library_files(extracted)
        binary = Elf(emacs_binary)

        # --- ELF dependency closure -------------------------------------
        closure: dict[str, str] = {}
        pending = list(binary.needed())
        missing = []
        while pending:
            name = pending.pop()
            if name in closure:
                continue
            if name in SYSTEM_SONAMES:
                closure[name] = ""
                continue
            real = libraries.get(name)
            if real is None:
                missing.append(name)
                continue
            closure[name] = real
            pending.extend(Elf(real).needed())
        if missing:
            fail(
                f"{arch}: missing shared libraries {sorted(set(missing))}; "
                "add the providing Termux package to app/emacs-dist/packages.tsv"
            )

        # --- rewrite names + runpath ------------------------------------
        renames = {
            name: normalized_name(name)
            for name, real in closure.items()
            if real and name != normalized_name(name)
        }
        targets = {name: renames.get(name, name) for name in closure if closure[name]}
        if len(set(targets.values())) != len(targets):
            fail(f"{arch}: normalized library names collide: {targets}")

        os.makedirs(destination, exist_ok=True)

        def patch(elf: Elf) -> None:
            for old, new in renames.items():
                elf.replace_string(old, new)
            runpath = elf.runpath()
            if runpath == "$ORIGIN":
                return
            if runpath is None:
                fail(
                    f"{elf.path}: no DT_RUNPATH to rewrite; the sidecar would not "
                    "find its libraries in nativeLibraryDir"
                )
            if not elf.replace_string(runpath, "$ORIGIN"):
                fail(f"{elf.path}: cannot rewrite runpath {runpath!r}")

        binary_elf = Elf(emacs_binary)
        patch(binary_elf)
        # libemacs.so is an executable, not a loadable library: keep it and make
        # sure it is executable inside the APK extraction dir.
        binary_elf.save(os.path.join(destination, "libemacs.so"))
        os.chmod(os.path.join(destination, "libemacs.so"), 0o755)

        written = {}
        for name, real in sorted(closure.items()):
            if not real:
                continue
            elf = Elf(real)
            patch(elf)
            out = os.path.join(destination, targets[name])
            elf.save(out)
            os.chmod(out, 0o644)
            written[targets[name]] = os.path.getsize(out)

        log(
            f"{arch}: {len(written) + 1} files in jniLibs "
            f"({(sum(written.values()) + os.path.getsize(os.path.join(destination, 'libemacs.so'))) // 1024} KiB)"
        )


# ---------------------------------------------------------------------------
# Assets (Lisp + etc)
# ---------------------------------------------------------------------------


def build_assets(rows: list[dict], cache: str, abi: str, destination: str) -> str:
    arch = ABI_TO_ARCH[abi]
    emacs_row = next(
        (row for row in rows if row["arch"] == arch and row["package"] == "emacs"),
        None,
    )
    if emacs_row is None:
        fail(f"manifest has no emacs package for {arch}")

    with tempfile.TemporaryDirectory(prefix="emacs-assets-") as work:
        extracted = os.path.join(work, "deb")
        extract_deb(os.path.join(cache, os.path.basename(emacs_row["url"])), extracted)
        prefix = os.path.join(extracted, TERMUX_PREFIX.lstrip("/"))
        source_root = os.path.join(prefix, "share", "emacs")
        if not os.path.isdir(source_root):
            fail(f"{arch}: share/emacs not found in the package")
        version_dir = sorted(os.listdir(source_root))[0]

        # Copy the tree without byte-code sources: the .elc files are what Emacs
        # loads, and dropping the .el.gz sources saves ~20 MB per APK.  Files
        # that exist only as sources are kept.
        # Entries are relative to the data directory the app extracts into:
        # filesDir/emacs/<version>/{lisp,etc,site-lisp}.
        staging = os.path.join(work, "staging")
        elapsed_sources = 0
        for directory, _dirs, files in os.walk(source_root):
            relative = os.path.relpath(directory, source_root)
            if relative.split(os.sep)[0] not in (version_dir,):
                continue
            for name in files:
                source = os.path.join(directory, name)
                target_relative = os.path.relpath(
                    source, os.path.join(source_root, version_dir)
                )
                top = target_relative.split(os.sep)[0]
                if top == "etc":
                    if target_relative.split(os.sep)[1] not in KEPT_ETC:
                        continue
                if name.endswith(".el.gz"):
                    compiled = source[: -len(".gz")] + "c"
                    if os.path.exists(compiled):
                        elapsed_sources += 1
                        continue
                target = os.path.join(staging, target_relative)
                os.makedirs(os.path.dirname(target), exist_ok=True)
                shutil.copy2(source, target)

        zip_name = f"emacs-{emacs_row['version']}-data.zip"
        os.makedirs(destination, exist_ok=True)
        zip_path = os.path.join(destination, zip_name)
        with zipfile.ZipFile(zip_path, "w", zipfile.ZIP_DEFLATED, compresslevel=6) as archive:
            for directory, _dirs, files in os.walk(staging):
                for name in sorted(files):
                    path = os.path.join(directory, name)
                    relative = os.path.relpath(path, staging).replace(os.sep, "/")
                    archive.write(path, relative)
        log(
            f"assets: {zip_name} ({os.path.getsize(zip_path) // 1024} KiB, "
            f"{elapsed_sources} byte-code sources dropped)"
        )
        return zip_name


# ---------------------------------------------------------------------------
# Entry point
# ---------------------------------------------------------------------------


def stamp_value(manifest: str, abis: list[str]) -> str:
    digest = hashlib.sha256()
    with open(manifest, "rb") as handle:
        digest.update(handle.read())
    with open(os.path.abspath(__file__), "rb") as handle:
        digest.update(handle.read())
    bridge = os.path.join(REPO_ROOT, "app", "src", "main", "assets", "emacs", "andromacs-bridge.el")
    if os.path.exists(bridge):
        with open(bridge, "rb") as handle:
            digest.update(handle.read())
    digest.update(",".join(sorted(abis)).encode())
    return digest.hexdigest()


def main() -> None:
    parser = argparse.ArgumentParser(description="Stage the bundled Emacs distribution")
    parser.add_argument("--out", required=True, help="output directory (build/emacs-dist)")
    parser.add_argument("--manifest", default=DEFAULT_MANIFEST)
    parser.add_argument("--cache", default=DEFAULT_CACHE)
    parser.add_argument("--abi", default=DEFAULT_ABIS)
    parser.add_argument("--offline", action="store_true", help="never download")
    parser.add_argument("--force", action="store_true", help="ignore the stamp")
    arguments = parser.parse_args()

    abis = [abi.strip() for abi in arguments.abi.split(",") if abi.strip()]
    unknown = [abi for abi in abis if abi not in ABI_TO_ARCH]
    if unknown:
        fail(f"unsupported ABI(s) {unknown}; supported: {sorted(ABI_TO_ARCH)}")

    rows = read_manifest(arguments.manifest)
    out = os.path.abspath(arguments.out)
    stamp_path = os.path.join(out, ".stamp")
    expected = stamp_value(arguments.manifest, abis)
    if not arguments.force and os.path.exists(stamp_path):
        with open(stamp_path, "r", encoding="utf-8") as handle:
            if handle.read().strip() == expected:
                print("[emacs-dist] up to date", flush=True)
                return

    if os.path.isdir(out):
        shutil.rmtree(out)
    os.makedirs(out)

    fetch(rows, arguments.cache, arguments.offline)
    for abi in abis:
        build_jni_libs(rows, arguments.cache, abi, os.path.join(out, "jniLibs", abi))

    # Lisp data is architecture independent: one zip per distribution.
    build_assets(rows, arguments.cache, abis[0], os.path.join(out, "assets", "emacs"))

    with open(stamp_path, "w", encoding="utf-8") as handle:
        handle.write(expected + "\n")
    log(f"staged into {out}")


if __name__ == "__main__":
    main()
