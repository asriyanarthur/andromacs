//! # org-parser — the Rust core of the Andromacs Org parser
//!
//! The crate is split into two parts (ADR-0016 §2):
//!
//! * [`scanner`] — the **source of truth for the v1 semantics**: a direct port
//!   of the Kotlin line rules (headlines, TODO keywords, priority, tags,
//!   planning, `:PROPERTIES:`, opaque drawers and src blocks). Every quirk of
//!   the Kotlin implementation is preserved, because the committed golden
//!   snapshots are the migration oracle.
//! * [`syntax`] — the `tree-sitter-org` CST: structure (levels, section
//!   nesting, opaque block spans), incremental re-parsing and the groundwork
//!   for the fuller Org syntax (tables, directives).
//!
//! [`mapping`] joins the two: the tree provides the structure, the scanner
//! provides the values, and disagreements are reported as diagnostics instead
//! of failures.
//!
//! The crate is Android-free on purpose: it is a plain Rust library with a
//! JNI bridge ([`jni`]) and a UniFFI interface ([`api`]).

pub mod api;
pub mod cache;
pub mod flat;
pub mod jni;
pub mod mapping;
pub mod model;
pub mod reparse;
pub mod scanner;
pub mod snapshot;
pub mod syntax;

// The UniFFI scaffolding lives in the crate root: the generated code expects
// `UniFfiTag` and the FFI functions there.
uniffi::setup_scaffolding!();

pub use model::{
    flatten_headlines, for_each_headline, Block, BlockKind, Headline, OrgDocument, ParseConfig,
    Planning,
};
pub use scanner::{parse_document, parse_headline, parse_planning, parse_property};

/// Splits raw file bytes into lines the way the Kotlin reader does.
///
/// The Kotlin reader (`BufferedReader.lineSequence`) ends a line at `\n`, `\r`
/// or `\r\n` and drops the terminator. The parser itself is robust to a raw
/// trailing `\r` as well, but the reader never produces one.
pub fn split_lines(content: &str) -> Vec<&str> {
    let bytes = content.as_bytes();
    let mut lines = Vec::new();
    let mut start = 0;
    let mut index = 0;
    while index < bytes.len() {
        match bytes[index] {
            b'\n' => {
                lines.push(&content[start..index]);
                index += 1;
                start = index;
            }
            b'\r' => {
                lines.push(&content[start..index]);
                index += 1;
                if index < bytes.len() && bytes[index] == b'\n' {
                    index += 1;
                }
                start = index;
            }
            _ => index += 1,
        }
    }
    if start < content.len() {
        lines.push(&content[start..]);
    }
    lines
}

/// Parses a whole document from raw file bytes.
pub fn parse_bytes(content: &str, path: &str, config: &ParseConfig) -> OrgDocument {
    let lines = split_lines(content);
    let borrowed: Vec<&str> = lines.iter().copied().collect();
    parse_document(&borrowed, path, config)
}

/// Parses a document and additionally reports the syntax diagnostics.
pub fn parse_bytes_with_syntax(
    content: &str,
    path: &str,
    config: &ParseConfig,
) -> (OrgDocument, Vec<mapping::Diagnostic>) {
    let lines = split_lines(content);
    let borrowed: Vec<&str> = lines.iter().copied().collect();
    let document = parse_document(&borrowed, path, config);
    let facts = mapping::syntax_facts(content);
    let diagnostics = mapping::compare(&document, &facts);
    (document, diagnostics)
}
