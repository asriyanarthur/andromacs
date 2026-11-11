//! Builds the vendored `tree-sitter-org` grammar.
//!
//! The grammar sources live in `vendor/tree-sitter-org/` (MIT, upstream:
//! milisims/tree-sitter-org) and were regenerated with the tree-sitter CLI
//! 0.25.10 — see `vendor/tree-sitter-org/README.md`.
//!
//! `parser.c` is C, `scanner.cc` is C++ (the grammar uses an external scanner),
//! so they are compiled by two separate `cc` invocations.

use std::path::PathBuf;

fn main() {
    let vendor: PathBuf = PathBuf::from(env!("CARGO_MANIFEST_DIR")).join("vendor/tree-sitter-org");
    let src = vendor.join("src");

    let parser_c = src.join("parser.c");
    let scanner_cc = src.join("scanner.cc");

    println!("cargo:rerun-if-changed={}", parser_c.display());
    println!("cargo:rerun-if-changed={}", scanner_cc.display());
    println!("cargo:rerun-if-changed={}", src.join("tree_sitter/parser.h").display());
    println!("cargo:rerun-if-changed=build.rs");

    cc::Build::new()
        .include(&src)
        .file(&parser_c)
        .warnings(false)
        .compile("tree-sitter-org-parser");

    // The external scanner is C++. On Android the C++ runtime must be linked
    // **statically**: a dynamic libc++_shared.so would have to be shipped in
    // the APK as well, and `dlopen` fails without it (T-089 finding). The
    // host (macOS) keeps the system libc++.
    let android = std::env::var("CARGO_CFG_TARGET_OS")
        .map(|os| os == "android")
        .unwrap_or(false);
    let mut scanner = cc::Build::new();
    scanner
        .include(&src)
        .file(&scanner_cc)
        .cpp(true)
        .warnings(false);
    if android {
        // The NDK's static libc++ archive is `libc++_static.a` — a self-contained
        // library, at the cost of ~0.5 MB per ABI. Its ABI half (exception
        // typeinfo & Co.) lives in a separate archive, so it is linked
        // explicitly (cc-rs docs §"If libc++ is linked statically").
        scanner.cpp_link_stdlib("c++_static").cpp_link_stdlib_static(true);
        println!("cargo:rustc-link-lib=static:-bundle=c++abi");
    }
    scanner.compile("tree-sitter-org-scanner");

    // The tree-sitter runtime is compiled by the `tree-sitter` crate itself.
    println!("cargo:rustc-link-lib=static=tree-sitter-org-parser");
    println!("cargo:rustc-link-lib=static=tree-sitter-org-scanner");
}
