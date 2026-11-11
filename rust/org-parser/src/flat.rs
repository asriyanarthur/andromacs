//! The flat wire format between Rust and Kotlin.
//!
//! The document model is a tree; crossing the JNI boundary with a tree would
//! mean one call per node. Instead the tree is flattened into a **pre-order**
//! list where every headline knows the index of its parent, so Kotlin can
//! rebuild the tree with a single pass over an array.
//!
//! The encoding is `bincode` with the standard configuration (fixed-width
//! little-endian integers), which the Kotlin side decodes with a small
//! hand-written reader (`FlatDocumentCodec` in `:core:parser`). The same
//! encoding is used for the parse cache.

use serde::{Deserialize, Serialize};

use crate::model::{Block, BlockKind, Headline, OrgDocument};

/// A headline in the flat representation.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct FlatHeadline {
    pub level: u8,
    pub title: String,
    pub todo_keyword: Option<String>,
    /// The priority letter (`A`, `B`, `C`) — a string to keep the format
    /// primitive for the Kotlin decoder.
    pub priority: Option<String>,
    pub tags: Vec<String>,
    pub scheduled: Option<String>,
    pub deadline: Option<String>,
    pub closed: Option<String>,
    pub properties: Vec<(String, String)>,
    pub start_line: u32,
    pub end_line: u32,
    /// Index of the parent headline in the flat list, `-1` for a root.
    pub parent: i32,
}

/// An opaque block in the flat representation.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct FlatBlock {
    /// `DRAWER` or `SRC`.
    pub kind: String,
    pub start_line: u32,
    pub end_line: u32,
}

/// A whole document in the flat representation.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct FlatDocument {
    pub path: String,
    pub lines: u32,
    pub headlines: Vec<FlatHeadline>,
    pub blocks: Vec<FlatBlock>,
}

impl FlatDocument {
    /// Flattens a document model.
    pub fn from_document(document: &OrgDocument) -> Self {
        let mut headlines = Vec::new();
        flatten_into(&document.roots, None, &mut headlines);
        let blocks = document
            .blocks
            .iter()
            .map(|block| FlatBlock {
                kind: block.kind.name().to_string(),
                start_line: block.start_line,
                end_line: block.end_line,
            })
            .collect();
        Self {
            path: document.path.clone(),
            lines: document.lines,
            headlines,
            blocks,
        }
    }

    /// Rebuilds the document model.
    pub fn to_document(&self) -> OrgDocument {
        let count = self.headlines.len();
        // Children are collected while walking the flat list backwards, so a
        // parent is complete before it is attached to its own parent.
        let mut pending: Vec<Vec<Headline>> = vec![Vec::new(); count];
        let mut roots: Vec<Headline> = Vec::new();

        for index in (0..count).rev() {
            let flat = &self.headlines[index];
            let mut children = std::mem::take(&mut pending[index]);
            children.reverse();
            let node = Headline {
                level: flat.level,
                title: flat.title.clone(),
                todo_keyword: flat.todo_keyword.clone(),
                priority: flat.priority.as_ref().and_then(|p| p.chars().next()),
                tags: flat.tags.clone(),
                planning: if flat.scheduled.is_none()
                    && flat.deadline.is_none()
                    && flat.closed.is_none()
                {
                    None
                } else {
                    Some(crate::model::Planning {
                        scheduled: flat.scheduled.clone(),
                        deadline: flat.deadline.clone(),
                        closed: flat.closed.clone(),
                    })
                },
                properties: flat.properties.clone(),
                start_line: flat.start_line,
                end_line: flat.end_line,
                children,
            };
            let parent = flat.parent;
            if parent < 0 || parent as usize >= count {
                roots.push(node);
            } else {
                pending[parent as usize].push(node);
            }
        }
        // The roots were collected back-to-front; restore the source order.
        roots.reverse();

        let blocks = self
            .blocks
            .iter()
            .map(|block| Block {
                start_line: block.start_line,
                end_line: block.end_line,
                kind: if block.kind == "SRC" {
                    BlockKind::Src
                } else {
                    BlockKind::Drawer
                },
            })
            .collect();

        OrgDocument {
            path: self.path.clone(),
            lines: self.lines,
            roots,
            blocks,
        }
    }
}

/// Flattens a headline tree in pre-order.
fn flatten_into(
    headlines: &[Headline],
    parent: Option<i32>,
    out: &mut Vec<FlatHeadline>,
) {
    for headline in headlines {
        let index = out.len() as i32;
        out.push(FlatHeadline {
            level: headline.level,
            title: headline.title.clone(),
            todo_keyword: headline.todo_keyword.clone(),
            priority: headline.priority.map(|c| c.to_string()),
            tags: headline.tags.clone(),
            scheduled: headline
                .planning
                .as_ref()
                .and_then(|planning| planning.scheduled.clone()),
            deadline: headline
                .planning
                .as_ref()
                .and_then(|planning| planning.deadline.clone()),
            closed: headline
                .planning
                .as_ref()
                .and_then(|planning| planning.closed.clone()),
            properties: headline.properties.clone(),
            start_line: headline.start_line,
            end_line: headline.end_line,
            parent: parent.unwrap_or(-1),
        });
        flatten_into(&headline.children, Some(index), out);
    }
}

/// The wire format: bincode with fixed-width little-endian integers.
///
/// The Kotlin decoder (`FlatDocumentCodec`) mirrors this layout byte by byte:
/// `u32` is four bytes, a length prefix is a `u64`, an `Option` is a one-byte
/// tag. The format is pinned by the test `the_wire_format_is_stable`.
pub fn config() -> bincode::config::Configuration<bincode::config::LittleEndian, bincode::config::Fixint> {
    bincode::config::standard().with_fixed_int_encoding()
}

/// Encodes a flat document with bincode (fixed-width little-endian).
pub fn encode(document: &FlatDocument) -> Result<Vec<u8>, bincode::error::EncodeError> {
    bincode::serde::encode_to_vec(document, config())
}

/// Decodes a flat document from bincode.
pub fn decode(bytes: &[u8]) -> Result<FlatDocument, bincode::error::DecodeError> {
    bincode::serde::decode_from_slice(bytes, config()).map(|(value, _)| value)
}
