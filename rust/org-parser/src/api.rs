//! The UniFFI interface of the parser core.
//!
//! The interface is described with UniFFI so that the core stays portable: the
//! same functions can be bound for other platforms (the Kotlin bindings are
//! generated from this description).
//!
//! On Android and in the JVM tests the **JNI bridge** ([`crate::jni`]) is used
//! instead: the Kotlin bindings of UniFFI are built on JNA, which is not a
//! supported Android scenario (ADR-0016 §4). Both paths call the same Rust
//! functions, so the behaviour is identical.

use uniffi::Record;

use crate::flat::FlatDocument;
use crate::model::ParseConfig;

/// A property of a headline.
#[derive(Debug, Clone, Record)]
pub struct PropertyEntry {
    pub key: String,
    pub value: String,
}

/// A headline of a parsed document.
#[derive(Debug, Clone, Record)]
pub struct HeadlineEntry {
    pub level: u8,
    pub title: String,
    pub todo_keyword: Option<String>,
    /// The priority letter (`A`, `B`, `C`).
    pub priority: Option<String>,
    pub tags: Vec<String>,
    pub scheduled: Option<String>,
    pub deadline: Option<String>,
    pub closed: Option<String>,
    pub properties: Vec<PropertyEntry>,
    pub start_line: u32,
    pub end_line: u32,
    /// The index of the parent headline, `-1` for a root.
    pub parent: i32,
}

/// An opaque block of a parsed document.
#[derive(Debug, Clone, Record)]
pub struct BlockEntry {
    /// `DRAWER` or `SRC`.
    pub kind: String,
    pub start_line: u32,
    pub end_line: u32,
}

/// A parsed document.
#[derive(Debug, Clone, Record)]
pub struct DocumentEntry {
    pub path: String,
    pub lines: u32,
    pub headlines: Vec<HeadlineEntry>,
    pub blocks: Vec<BlockEntry>,
}

impl From<&FlatDocument> for DocumentEntry {
    fn from(flat: &FlatDocument) -> Self {
        Self {
            path: flat.path.clone(),
            lines: flat.lines,
            headlines: flat
                .headlines
                .iter()
                .map(|headline| HeadlineEntry {
                    level: headline.level,
                    title: headline.title.clone(),
                    todo_keyword: headline.todo_keyword.clone(),
                    priority: headline.priority.clone(),
                    tags: headline.tags.clone(),
                    scheduled: headline.scheduled.clone(),
                    deadline: headline.deadline.clone(),
                    closed: headline.closed.clone(),
                    properties: headline
                        .properties
                        .iter()
                        .map(|(key, value)| PropertyEntry {
                            key: key.clone(),
                            value: value.clone(),
                        })
                        .collect(),
                    start_line: headline.start_line,
                    end_line: headline.end_line,
                    parent: headline.parent,
                })
                .collect(),
            blocks: flat
                .blocks
                .iter()
                .map(|block| BlockEntry {
                    kind: block.kind.clone(),
                    start_line: block.start_line,
                    end_line: block.end_line,
                })
                .collect(),
        }
    }
}

/// Parses a document from its text.
#[uniffi::export]
pub fn parse_content(content: String, path: String, todo_keywords: Vec<String>) -> DocumentEntry {
    let config = if todo_keywords.is_empty() {
        ParseConfig::default_config()
    } else {
        ParseConfig::new(todo_keywords)
    };
    let document = crate::parse_bytes(&content, &path, &config);
    DocumentEntry::from(&FlatDocument::from_document(&document))
}

/// Parses a document from a file.
#[uniffi::export]
pub fn parse_file(path: String, todo_keywords: Vec<String>) -> Option<DocumentEntry> {
    let content = std::fs::read_to_string(&path).ok()?;
    Some(parse_content(content, path, todo_keywords))
}

/// The version of the parser core.
#[uniffi::export]
pub fn core_version() -> String {
    env!("CARGO_PKG_VERSION").to_string()
}
