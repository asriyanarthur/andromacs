//! The syntax facts of the tree-sitter layer (T-084/T-085): tables, lists
//! and export keywords — the structure the grammar knows beyond the v1 model.
//!
//! The facts are additive: the document model (and the golden snapshots) do
//! not change; the facts are what a future editor UI can request separately.

use std::fs;
use std::path::{Path, PathBuf};

use org_parser::flat::{decode_facts, encode_facts, FlatSyntaxFacts};

fn fixture(name: &str) -> String {
    let root = Path::new(env!("CARGO_MANIFEST_DIR"))
        .join("../..")
        .canonicalize()
        .unwrap();
    let path: PathBuf = root.join("test-fixtures/org").join(name);
    fs::read_to_string(path).unwrap()
}

#[test]
fn tables_lists_and_directives_are_found() {
    let content = fixture("tables-and-lists.org");
    let facts = FlatSyntaxFacts::of(&content);

    assert_eq!(facts.tables.len(), 1, "one table: {facts:?}");
    let table = &facts.tables[0];
    assert_eq!(table.start_line, 4, "the table starts at its first row");
    assert!(table.end_line > table.start_line, "the table spans its rows");

    assert!(
        !facts.lists.is_empty(),
        "the plain and the checkbox lists must be found: {facts:?}"
    );

    let title = facts
        .directives
        .iter()
        .find(|directive| directive.name == "TITLE")
        .expect("the #+TITLE directive must be found");
    assert_eq!(title.value, "Tables and Lists");
    assert_eq!(title.start_line, 0);

    let author = facts
        .directives
        .iter()
        .find(|directive| directive.name == "AUTHOR")
        .expect("the #+AUTHOR directive must be found");
    assert_eq!(author.value, "fixture");
}

#[test]
fn the_facts_wire_format_round_trips() {
    let content = fixture("tables-and-lists.org");
    let facts = FlatSyntaxFacts::of(&content);
    let bytes = encode_facts(&facts).unwrap();
    let decoded = decode_facts(&bytes).unwrap();
    assert_eq!(facts, decoded);
}

#[test]
fn a_plain_document_has_no_facts() {
    let facts = FlatSyntaxFacts::of("just text\n* headline\n");
    assert!(facts.tables.is_empty());
    assert!(facts.lists.is_empty());
    assert!(facts.directives.is_empty());
}
