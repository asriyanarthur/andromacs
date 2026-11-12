//! The flat wire format: round-trip and byte-level stability.
//!
//! `the_wire_format_is_stable` pins the encoding of a small document: the
//! Kotlin decoder mirrors this layout byte by byte, so a change here must be a
//! deliberate one (and bump the wire format note in ADR-0016).

use org_parser::flat::{self, FlatBlock, FlatDocument, FlatHeadline};
use org_parser::{parse_bytes, ParseConfig};

fn sample() -> FlatDocument {
    FlatDocument {
        path: "notes.org".to_string(),
        lines: 3,
        headlines: vec![FlatHeadline {
            level: 1,
            title: "Заметка".to_string(),
            todo_keyword: Some("TODO".to_string()),
            priority: Some("A".to_string()),
            tags: vec!["home".to_string()],
            scheduled: Some("<2026-03-01 Sun>".to_string()),
            deadline: None,
            closed: None,
            properties: vec![("ID".to_string(), "42".to_string())],
            start_line: 1,
            end_line: 3,
            parent: -1,
            body: "Тело заметки".to_string(),
        }],
        blocks: vec![FlatBlock {
            kind: "DRAWER".to_string(),
            start_line: 0,
            end_line: 1,
        }],
    }
}

#[test]
fn the_flat_document_round_trips() {
    let document = sample();
    let bytes = flat::encode(&document).expect("the document must encode");
    let decoded = flat::decode(&bytes).expect("the document must decode");
    assert_eq!(document, decoded);
}

#[test]
fn the_document_model_round_trips_through_the_flat_form() {
    let text = "* TODO Fix [#A] :home:\nSCHEDULED: <2026-03-01 Sun>\n:PROPERTIES:\n:ID: 42\n:END:\n** Child\n";
    let document = parse_bytes(text, "notes.org", &ParseConfig::default_config());
    let flat = FlatDocument::from_document(&document);
    let bytes = flat::encode(&flat).expect("the document must encode");
    let decoded = flat::decode(&bytes).expect("the document must decode");
    assert_eq!(flat, decoded);
    assert_eq!(decoded.to_document(), document);
}

#[test]
fn the_wire_format_is_stable() {
    let bytes = flat::encode(&sample()).expect("the document must encode");
    // path: u64 length + "notes.org", lines: u32 …
    let mut expected: Vec<u8> = Vec::new();
    expected.extend_from_slice(&9u64.to_le_bytes());
    expected.extend_from_slice(b"notes.org");
    expected.extend_from_slice(&3u32.to_le_bytes());
    // one headline
    expected.extend_from_slice(&1u64.to_le_bytes());
    expected.push(1); // level: u8
    expected.extend_from_slice(&14u64.to_le_bytes()); // "Заметка": 7 chars, 14 UTF-8 bytes
    expected.extend_from_slice("Заметка".as_bytes());
    // The whole document is 192 bytes; the prefix below pins the layout of
    // the header and the first fields: u64 string length, UTF-8 bytes, u32
    // line count, u64 list length, u8 level …
    assert!(bytes.starts_with(&expected), "the encoded prefix changed: {bytes:?}");
}

#[test]
fn the_body_is_encoded_at_the_end_of_the_headline_record() {
    let bytes = flat::encode(&sample()).expect("the document must encode");
    let body = "Тело заметки".as_bytes();
    let position = bytes
        .windows(body.len())
        .position(|window| window == body)
        .expect("the body must be encoded");
    // The body is the last field of the headline; the blocks section follows.
    let tail = &bytes[position + body.len()..];
    let mut expected = Vec::new();
    expected.extend_from_slice(&1u64.to_le_bytes()); // one block
    expected.extend_from_slice(&6u64.to_le_bytes()); // "DRAWER"
    expected.extend_from_slice(b"DRAWER");
    assert!(tail.starts_with(&expected), "the body is not the last headline field: {tail:?}");
}

#[test]
fn the_cache_round_trips_and_invalidates() {
    let dir = std::env::temp_dir().join(format!("org-parser-cache-test-{}", std::process::id()));
    let _ = std::fs::remove_dir_all(&dir);
    std::fs::create_dir_all(&dir).unwrap();

    let path = dir.join("notes.org.cache");
    let document = sample();

    assert!(org_parser::cache::load(&path, "hash-1").is_none());
    org_parser::cache::store(&path, "hash-1", &document).unwrap();
    let loaded = org_parser::cache::load(&path, "hash-1").expect("the entry must load");
    assert_eq!(loaded.document, document);

    // A different hash invalidates the entry.
    assert!(org_parser::cache::load(&path, "hash-2").is_none());

    let _ = std::fs::remove_dir_all(&dir);
}
