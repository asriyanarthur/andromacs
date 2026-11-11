//! The migration oracle: the Rust core must reproduce the Kotlin golden
//! snapshots **byte for byte** (S-015 AC-1).
//!
//! The snapshots live in the Kotlin module
//! (`core/parser/src/test/resources/snapshots/*.snap`) and were produced by
//! the Kotlin parser. They are the contract of the v1 semantics: if the Rust
//! core differs in a single byte, this test fails.

use std::fs;
use std::path::{Path, PathBuf};

use org_parser::{parse_bytes, snapshot, ParseConfig};

fn repo_root() -> PathBuf {
    Path::new(env!("CARGO_MANIFEST_DIR"))
        .join("../..")
        .canonicalize()
        .expect("the repository root must exist")
}

fn fixtures_dir() -> PathBuf {
    repo_root().join("test-fixtures/org")
}

fn snapshots_dir() -> PathBuf {
    repo_root().join("core/parser/src/test/resources/snapshots")
}

#[test]
fn golden_snapshots_match_kotlin() {
    let snapshots = snapshots_dir();
    let mut checked = 0;
    let mut entries: Vec<PathBuf> = fs::read_dir(&snapshots)
        .expect("the snapshot directory must exist")
        .filter_map(|entry| entry.ok().map(|entry| entry.path()))
        .filter(|path| path.extension().map(|ext| ext == "snap").unwrap_or(false))
        .collect();
    entries.sort();

    for snapshot_path in entries {
        let stem = snapshot_path
            .file_stem()
            .expect("a snapshot has a file name")
            .to_string_lossy()
            .to_string();
        let fixture = fixtures_dir().join(format!("{stem}.org"));
        assert!(
            fixture.exists(),
            "the fixture {fixture:?} of the snapshot {snapshot_path:?} is missing"
        );

        let content = fs::read_to_string(&fixture).expect("the fixture must be readable");
        let document = parse_bytes(&content, "", &ParseConfig::default_config());
        let actual = snapshot::encode(&document);
        let expected = fs::read_to_string(&snapshot_path).expect("the snapshot must be readable");

        assert_eq!(
            actual,
            expected,
            "the Rust snapshot of {stem}.org differs from the Kotlin one"
        );
        checked += 1;
    }

    assert!(checked >= 7, "expected at least 7 snapshots, checked {checked}");
}

#[test]
fn every_fixture_parses_without_panicking() {
    let mut entries: Vec<PathBuf> = fs::read_dir(fixtures_dir())
        .expect("the fixture directory must exist")
        .filter_map(|entry| entry.ok().map(|entry| entry.path()))
        .filter(|path| path.extension().map(|ext| ext == "org").unwrap_or(false))
        .collect();
    entries.sort();

    let mut checked = 0;
    for fixture in entries {
        let content = fs::read_to_string(&fixture).expect("the fixture must be readable");
        let document = parse_bytes(&content, "fixture.org", &ParseConfig::default_config());
        assert_eq!(
            document.lines as usize,
            org_parser::split_lines(&content).len(),
            "the line count of {:?} is wrong",
            fixture
        );
        checked += 1;
    }
    assert!(checked >= 10, "expected at least 10 fixtures, checked {checked}");
}
