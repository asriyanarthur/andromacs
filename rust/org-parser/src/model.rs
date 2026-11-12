//! The Org document model — the Rust twin of `:core:parser`'s `OrgDocument`.
//!
//! The shapes match the Kotlin model field by field (docs/06-data-model.md):
//! headlines nest by level, `end_line` is **exclusive**, blocks are opaque
//! drawer/src ranges `[start_line, end_line)` in source order.

use serde::{Deserialize, Serialize};

/// Kind of an opaque block tracked by the parser.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
pub enum BlockKind {
    Drawer,
    Src,
}

impl BlockKind {
    /// Stable name used in the wire format and in the golden snapshots.
    pub fn name(&self) -> &'static str {
        match self {
            BlockKind::Drawer => "DRAWER",
            BlockKind::Src => "SRC",
        }
    }
}

/// A drawer or src block in document coordinates.
///
/// Positions are 0-based and half-open: `[start_line, end_line)`. `end_line` is
/// one past the closing `:END:` / `#+END_SRC` line; a block that is not closed
/// before EOF ends at the document line count. The opening line is included,
/// the closing line is included as the last line of the range.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct Block {
    pub start_line: u32,
    pub end_line: u32,
    pub kind: BlockKind,
}

/// Planning data of a headline; the values are raw v1 text.
#[derive(Debug, Clone, Default, PartialEq, Eq, Serialize, Deserialize)]
pub struct Planning {
    pub scheduled: Option<String>,
    pub deadline: Option<String>,
    pub closed: Option<String>,
}

impl Planning {
    /// `true` when no planning keyword was present.
    pub fn is_empty(&self) -> bool {
        self.scheduled.is_none() && self.deadline.is_none() && self.closed.is_none()
    }
}

/// One headline of an Org document.
///
/// The `body` is the headline's **own** content: the plain text lines that
/// follow the headline line and belong to it — before the first sub-headline.
/// Planning lines, the `:PROPERTIES:` drawer, other drawers and source blocks
/// are metadata/opaque and are **not** part of it. The text of a sub-headline
/// belongs to that sub-headline.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct Headline {
    pub level: u8,
    pub title: String,
    pub todo_keyword: Option<String>,
    /// `A`, `B` or `C`.
    pub priority: Option<char>,
    pub tags: Vec<String>,
    pub planning: Option<Planning>,
    /// Source order is preserved; a duplicate key keeps the last value.
    pub properties: Vec<(String, String)>,
    /// The headline's own content (plain text lines only).
    pub body: String,
    pub start_line: u32,
    /// Exclusive end line.
    pub end_line: u32,
    pub children: Vec<Headline>,
}

impl Headline {
    /// Looks a property up by key.
    pub fn property(&self, key: &str) -> Option<&str> {
        self.properties
            .iter()
            .rev()
            .find(|(k, _)| k == key)
            .map(|(_, v)| v.as_str())
    }
}

/// Parsed outline of an Org file.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct OrgDocument {
    pub path: String,
    pub lines: u32,
    pub roots: Vec<Headline>,
    pub blocks: Vec<Block>,
}

/// Parser configuration: the TODO keyword list of the document.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct ParseConfig {
    pub todo_keywords: Vec<String>,
}

impl ParseConfig {
    /// The v1 default keyword set; a file may override it with `#+TODO:`.
    pub fn default_keywords() -> Vec<String> {
        vec![
            "TODO".to_string(),
            "DONE".to_string(),
            "NEXT".to_string(),
            "WAITING".to_string(),
        ]
    }

    pub fn new(todo_keywords: Vec<String>) -> Self {
        Self { todo_keywords }
    }

    pub fn default_config() -> Self {
        Self::new(Self::default_keywords())
    }
}

impl Default for ParseConfig {
    fn default() -> Self {
        Self::default_config()
    }
}

/// Walks the headline tree in pre-order and calls `visit` for every headline.
pub fn for_each_headline<'a, F>(doc: &'a OrgDocument, mut visit: F)
where
    F: FnMut(&'a Headline),
{
    fn walk<'a, F>(headlines: &'a [Headline], visit: &mut F)
    where
        F: FnMut(&'a Headline),
    {
        for headline in headlines {
            visit(headline);
            walk(&headline.children, visit);
        }
    }
    walk(&doc.roots, &mut visit);
}

/// Flattens the headline tree into pre-order.
pub fn flatten_headlines(doc: &OrgDocument) -> Vec<&Headline> {
    let mut out = Vec::new();
    for_each_headline(doc, |headline| out.push(headline));
    out
}
