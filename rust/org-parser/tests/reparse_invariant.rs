//! The incremental re-parse invariant (S-015 FR-4/AC-5):
//! `reparse(document, edit) == parse(new document)` — always, including the
//! cases where the algorithm falls back to a full parse.
//!
//! Mirrors `IncrementalReparseTest` of the Kotlin parser: targeted edits on
//! every fixture plus deterministic randomized edit sequences.

use std::fs;
use std::path::{Path, PathBuf};

use org_parser::model::ParseConfig;
use org_parser::reparse;
use org_parser::{parse_bytes, split_lines};

fn repo_root() -> PathBuf {
    Path::new(env!("CARGO_MANIFEST_DIR"))
        .join("../..")
        .canonicalize()
        .unwrap()
}

fn fixtures() -> Vec<PathBuf> {
    let mut entries: Vec<PathBuf> = fs::read_dir(repo_root().join("test-fixtures/org"))
        .unwrap()
        .filter_map(|entry| entry.ok().map(|entry| entry.path()))
        .filter(|path| path.extension().map(|ext| ext == "org").unwrap_or(false))
        .collect();
    entries.sort();
    entries
}

fn assert_invariant(
    name: &str,
    old_lines: &[String],
    first: usize,
    old_count: usize,
    new_lines: &[&str],
) {
    let config = ParseConfig::default_config();
    let old_owned: Vec<&str> = old_lines.iter().map(String::as_str).collect();
    let old_document = org_parser::scanner::parse_document(&old_owned, name, &config);

    // The new document and the changed range **in the new document**.
    let mut new_source: Vec<String> = Vec::new();
    new_source.extend_from_slice(&old_lines[..first]);
    new_source.extend(new_lines.iter().map(|s| s.to_string()));
    new_source.extend_from_slice(&old_lines[first + old_count..]);
    let new_owned: Vec<&str> = new_source.iter().map(String::as_str).collect();

    let changed_last = if new_lines.is_empty() {
        first as i64 - 1
    } else {
        (first + new_lines.len() - 1) as i64
    };

    let reparsed = reparse::reparse(
        &old_document,
        first as i64,
        changed_last,
        new_lines,
        &new_owned,
        &config,
    );
    let expected = org_parser::scanner::parse_document(&new_owned, name, &config);

    assert_eq!(
        reparsed, expected,
        "reparse != parse for {name}: edit at {first} (+{} lines replaced by {})",
        old_count,
        new_lines.len()
    );
}

#[test]
fn targeted_edits_keep_the_invariant() {
    for fixture in fixtures() {
        let name = fixture.file_name().unwrap().to_string_lossy().to_string();
        let content = fs::read_to_string(&fixture).unwrap();
        let lines: Vec<String> = split_lines(&content).iter().map(|s| s.to_string()).collect();

        // A headline inserted in the middle.
        let mid = lines.len() / 2;
        assert_invariant(
            &name,
            &lines,
            mid,
            0,
            &["** Inserted by the test :tag:", "SCHEDULED: <2026-05-01 Fri>"],
        );

        // A headline replaced by a deeper one.
        if let Some(index) = lines.iter().position(|line| line.starts_with("* ")) {
            assert_invariant(&name, &lines, index, 1, &["*** Deeper now"]);
        }

        // A headline promoted to level 1 near other level-1 sections.
        if let Some(index) = lines.iter().position(|line| line.starts_with("** ")) {
            assert_invariant(&name, &lines, index, 1, &["* Promoted"]);
        }

        // Deleting a run of lines.
        if lines.len() > 4 {
            assert_invariant(&name, &lines, 1, 3, &[]);
        }

        // An edit at the very first line.
        if !lines.is_empty() {
            assert_invariant(&name, &lines, 0, 1, &["#+TITLE: replaced"]);
        }

        // An edit at the very last line.
        if !lines.is_empty() {
            let last = lines.len() - 1;
            assert_invariant(&name, &lines, last, 1, &["tail edit"]);
        }

        // Growing a line into several (a drawer opening inside a section).
        if let Some(index) = lines.iter().position(|line| line.starts_with("* ")) {
            assert_invariant(
                &name,
                &lines,
                index + 1,
                0,
                &[":LOGBOOK:", "- note", ":END:"],
            );
        }

        // A src block opened but not closed before the next section — the
        // algorithm must fall back to a full parse, not corrupt the suffix.
        if let Some(index) = lines.iter().position(|line| line.starts_with("* ")) {
            assert_invariant(&name, &lines, index + 1, 0, &["#+BEGIN_SRC kotlin"]);
        }
    }
}

/// T-359/T-3 (ревью M84): edits of a MERGED planning line (`SCHEDULED: …
/// DEADLINE: …` on one line) keep `reparse == parse`.
#[test]
fn merged_planning_line_edits_keep_the_invariant() {
    let lines: Vec<String> = vec![
        "* TODO Task".to_string(),
        "SCHEDULED: <2026-03-01 Sun> DEADLINE: <2026-04-30 Thu>".to_string(),
        "body".to_string(),
    ];

    // The second keyword's date replaced in place.
    assert_invariant(
        "merged.org",
        &lines,
        1,
        1,
        &["SCHEDULED: <2026-03-01 Sun> DEADLINE: <2026-05-15 Fri>"],
    );
    // A third keyword line inserted after the merged one.
    assert_invariant(
        "merged.org",
        &lines,
        2,
        0,
        &["CLOSED: [2026-04-01 Wed]"],
    );
    // The merged line removed entirely.
    assert_invariant("merged.org", &lines, 1, 1, &[]);
}

/// A tiny deterministic generator — the same idea as the Kotlin fuzz-lite.
struct Lcg(u64);

impl Lcg {
    fn next(&mut self) -> u64 {
        self.0 = self
            .0
            .wrapping_mul(6_364_136_223_846_793_005)
            .wrapping_add(1_442_695_040_888_963_407);
        self.0 >> 16
    }

    fn below(&mut self, bound: usize) -> usize {
        if bound == 0 {
            0
        } else {
            (self.next() % bound as u64) as usize
        }
    }
}

const EDIT_SNIPPETS: &[&str] = &[
    "* New section",
    "** TODO Child [#A] :tag:",
    "plain text",
    ":PROPERTIES:",
    ":ID: 17",
    ":END:",
    "#+BEGIN_SRC kotlin",
    "#+END_SRC",
    "SCHEDULED: <2026-06-01 Mon>",
    "",
    "*",
    ":LOGBOOK:",
];

#[test]
fn randomized_edits_keep_the_invariant() {
    let mut rng = Lcg(0x5EED);
    for fixture in fixtures() {
        let name = fixture.file_name().unwrap().to_string_lossy().to_string();
        let content = fs::read_to_string(&fixture).unwrap();
        let mut lines: Vec<String> = split_lines(&content).iter().map(|s| s.to_string()).collect();

        // Twelve consecutive edits per fixture: each one is applied to the
        // document produced by the previous edit and checked against a full
        // parse of the same state.
        for _ in 0..12 {
            let first = rng.below(lines.len() + 1);
            let old_count = rng.below((lines.len() - first.min(lines.len())).min(4) + 1);
            let inserted = rng.below(3);
            let new_lines: Vec<String> = (0..inserted)
                .map(|_| EDIT_SNIPPETS[rng.below(EDIT_SNIPPETS.len())].to_string())
                .collect();
            let new_borrowed: Vec<&str> = new_lines.iter().map(String::as_str).collect();

            let mut next: Vec<String> = Vec::new();
            next.extend_from_slice(&lines[..first]);
            next.extend(new_borrowed.iter().map(|s| s.to_string()));
            next.extend_from_slice(&lines[first + old_count..]);

            assert_invariant(&name, &lines, first, old_count, &new_borrowed);
            lines = next;
        }
    }
}

#[test]
fn a_document_without_level1_headings_falls_back_to_a_full_parse() {
    let content = "just text\n** a level-2 heading\nmore text\n";
    let config = ParseConfig::default_config();
    let document = parse_bytes(content, "plain.org", &config);
    let new_source = ["just text", "** a level-2 heading", "more text", "added"];
    let reparsed = reparse::reparse(&document, 3, 2, &["added"], &new_source, &config);
    let expected = org_parser::scanner::parse_document(&new_source, "plain.org", &config);
    assert_eq!(reparsed, expected);
}

/// Регрессия (T-098): окно должно заканчиваться на следующем **level-1**
/// заголовке, а не на любом корне. Иначе level-2 заголовок, бывший корнем
/// старого документа, остаётся корнем и после правки, хотя в новом документе
/// он — ребёнок свежего level-1 заголовка (инвариант `reparse == parse`).
#[test]
fn a_level2_root_before_the_next_level1_section_is_reparented() {
    let config = ParseConfig::default_config();
    let old_lines = [
        "SCHEDULED: <2026-03-02 Mon>",
        "#+END_SRC",
        "#+BEGIN_SRC kotlin",
        ":ID: id-1",
        "* TODO T10",
        "#+END_SRC",
        "SCHEDULED: <2026-03-02 Mon>",
        "",
        "** H2",
        "body 11",
        ":END:",
        "* TODO T13",
        "#+BEGIN_SRC kotlin",
    ];
    let old: Vec<&str> = old_lines.to_vec();
    let old_document = org_parser::scanner::parse_document(&old, "case.org", &config);

    let new_lines = ["", "#+END_SRC"];
    let mut new_source: Vec<&str> = Vec::new();
    new_source.extend_from_slice(&old_lines[..2]);
    new_source.extend_from_slice(&new_lines);
    new_source.extend_from_slice(&old_lines[3..]);

    let reparsed = reparse::reparse(&old_document, 2, 3, &new_lines, &new_source, &config);
    let expected = org_parser::scanner::parse_document(&new_source, "case.org", &config);
    assert_eq!(reparsed, expected);
}
