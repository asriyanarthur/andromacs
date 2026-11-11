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

    cc::Build::new()
        .include(&src)
        .file(&scanner_cc)
        .cpp(true)
        .warnings(false)
        .compile("tree-sitter-org-scanner");

    // The tree-sitter runtime is compiled by the `tree-sitter` crate itself.
    println!("cargo:rustc-link-lib=static=tree-sitter-org-parser");
    println!("cargo:rustc-link-lib=static=tree-sitter-org-scanner");
}
