//! The `tree-sitter-org` syntax layer.
//!
//! The grammar is vendored in `vendor/tree-sitter-org/` (MIT) and compiled by
//! `build.rs`. It provides the *structure* of an Org document — headline
//! levels and nesting, opaque drawers and src blocks, property drawers,
//! planning entries, tables and directives — and the incremental re-parsing
//! machinery (`Tree::edit` + re-parse).
//!
//! The grammar differs from the app's v1 model in a few places (planning
//! without a timestamp, an unclosed drawer, an empty `:PROPERTIES:` drawer,
//! the tag character set). Those differences are reconciled by
//! [`crate::mapping`]: the tree decides the structure, the scanner decides the
//! values.

use tree_sitter::{InputEdit, Language, Node, Parser, Point, Tree};
use tree_sitter_language::LanguageFn;

extern "C" {
    fn tree_sitter_org() -> *const ();
}

/// The vendored `tree-sitter-org` grammar.
pub const ORG_LANGUAGE: LanguageFn = unsafe { LanguageFn::from_raw(tree_sitter_org) };

/// The grammar as a `tree_sitter::Language`.
pub fn org_language() -> Language {
    ORG_LANGUAGE.into()
}

/// A parsed syntax tree plus the text it was parsed from.
pub struct Syntax {
    parser: Parser,
    tree: Option<Tree>,
}

impl Default for Syntax {
    fn default() -> Self {
        Self::new()
    }
}

impl Syntax {
    /// Creates a parser with the Org grammar.
    pub fn new() -> Self {
        let mut parser = Parser::new();
        parser
            .set_language(&org_language())
            .expect("the vendored tree-sitter-org grammar must load");
        Self {
            parser,
            tree: None,
        }
    }

    /// Parses a document from scratch.
    pub fn parse(&mut self, source: &str) -> &Tree {
        self.tree = Some(
            self.parser
                .parse(source, None)
                .expect("tree-sitter always returns a tree"),
        );
        self.tree.as_ref().expect("the tree was just parsed")
    }

    /// Re-parses a document after an edit, reusing the old tree.
    ///
    /// `edit` describes the change in the **new** document; the byte offsets
    /// are those of the old and the new text, exactly like `tree_sitter`'s
    /// `InputEdit`.
    pub fn reparse(&mut self, old_source: &str, new_source: &str, edit: &InputEdit) -> &Tree {
        if let Some(tree) = self.tree.as_mut() {
            tree.edit(edit);
        }
        self.tree = Some(
            self.parser
                .parse(new_source, self.tree.as_ref())
                .expect("tree-sitter always returns a tree"),
        );
        let _ = old_source;
        self.tree.as_ref().expect("the tree was just parsed")
    }

    /// The current tree, if the document was parsed.
    pub fn tree(&self) -> Option<&Tree> {
        self.tree.as_ref()
    }
}

/// A byte/point range of the document.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct Range {
    pub start_byte: usize,
    pub end_byte: usize,
    pub start_line: u32,
    pub end_line: u32,
}

impl Range {
    fn of(node: &Node) -> Self {
        Self {
            start_byte: node.start_byte(),
            end_byte: node.end_byte(),
            start_line: node.start_position().row as u32,
            end_line: node.end_position().row as u32,
        }
    }
}

/// A headline found in the syntax tree.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct HeadlineFact {
    pub range: Range,
    /// The heading level (1 for `*`, 2 for `**`, …).
    pub level: u8,
    /// The headline text without the stars.
    pub text: String,
}

/// An opaque block found in the syntax tree.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct BlockFact {
    pub range: Range,
    /// The drawer name (`LOGBOOK`, `PROPERTIES`, …) or the block name (`SRC`).
    pub name: String,
    /// `true` for a `:PROPERTIES:` drawer.
    pub is_properties: bool,
}

/// A planning entry found in the syntax tree.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct PlanningFact {
    pub range: Range,
    /// `SCHEDULED`, `DEADLINE` or `CLOSED`.
    pub keyword: String,
}

/// A table found in the syntax tree (T-084).
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct TableFact {
    pub range: Range,
}

/// A list found in the syntax tree (T-084): bullets, checkboxes and nested
/// items; the fact carries the whole span.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct ListFact {
    pub range: Range,
}

/// An export keyword (`#+TITLE: …`) found in the syntax tree (T-085).
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct DirectiveFact {
    pub range: Range,
    /// The keyword without `#+` and `:`, as written (`TITLE`).
    pub name: String,
    /// The raw value after the colon (may be empty).
    pub value: String,
}

/// Everything the syntax tree knows about a document.
#[derive(Debug, Clone, Default, PartialEq, Eq)]
pub struct SyntaxFacts {
    pub headlines: Vec<HeadlineFact>,
    pub blocks: Vec<BlockFact>,
    pub planning: Vec<PlanningFact>,
    pub tables: Vec<TableFact>,
    pub lists: Vec<ListFact>,
    pub directives: Vec<DirectiveFact>,
    /// Line ranges the parser could not make sense of.
    pub errors: Vec<Range>,
}

/// Collects the facts of a parsed tree.
pub fn facts(tree: &Tree, source: &str) -> SyntaxFacts {
    let mut facts = SyntaxFacts::default();
    walk(tree.root_node(), source, &mut facts);
    facts
}

fn walk(node: Node, source: &str, facts: &mut SyntaxFacts) {
    if node.is_error() || node.is_missing() {
        facts.errors.push(Range::of(&node));
    }

    match node.kind() {
        "headline" => {
            let level = node
                .child_by_field_name("stars")
                .map(|stars| {
                    stars
                        .utf8_text(source.as_bytes())
                        .unwrap_or("")
                        .bytes()
                        .filter(|b| *b == b'*')
                        .count()
                })
                .unwrap_or(0);
            let text = node
                .child_by_field_name("item")
                .map(|item| item.utf8_text(source.as_bytes()).unwrap_or("").to_string())
                .unwrap_or_default();
            facts.headlines.push(HeadlineFact {
                range: Range::of(&node),
                level: level as u8,
                text,
            });
        }
        "drawer" => {
            let name = node
                .child_by_field_name("name")
                .map(|n| n.utf8_text(source.as_bytes()).unwrap_or("").to_string())
                .unwrap_or_default();
            facts.blocks.push(BlockFact {
                range: Range::of(&node),
                name,
                is_properties: false,
            });
        }
        "property_drawer" => {
            facts.blocks.push(BlockFact {
                range: Range::of(&node),
                name: "PROPERTIES".to_string(),
                is_properties: true,
            });
        }
        "block" => {
            let name = node
                .child_by_field_name("name")
                .map(|n| n.utf8_text(source.as_bytes()).unwrap_or("").to_string())
                .unwrap_or_default();
            facts.blocks.push(BlockFact {
                range: Range::of(&node),
                name,
                is_properties: false,
            });
        }
        "entry" => {
            let keyword = node
                .child_by_field_name("name")
                .map(|n| n.utf8_text(source.as_bytes()).unwrap_or("").to_string())
                .unwrap_or_default();
            facts.planning.push(PlanningFact {
                range: Range::of(&node),
                keyword,
            });
        }
        "table" => {
            facts.tables.push(TableFact {
                range: Range::of(&node),
            });
        }
        "list" => {
            facts.lists.push(ListFact {
                range: Range::of(&node),
            });
        }
        "directive" => {
            let name = node
                .child_by_field_name("name")
                .map(|n| n.utf8_text(source.as_bytes()).unwrap_or("").to_string())
                .unwrap_or_default();
            let value = node
                .child_by_field_name("value")
                .map(|n| n.utf8_text(source.as_bytes()).unwrap_or("").to_string())
                .unwrap_or_default();
            facts.directives.push(DirectiveFact {
                range: Range::of(&node),
                name,
                value,
            });
        }
        _ => {}
    }

    let mut cursor = node.walk();
    if cursor.goto_first_child() {
        loop {
            walk(cursor.node(), source, facts);
            if !cursor.goto_next_sibling() {
                break;
            }
        }
    }
}

/// Builds a `tree_sitter::InputEdit` for a replaced line range.
///
/// `start_line` / `old_end_line` / `new_end_line` are 0-based line numbers,
/// `start_byte` / `old_end_byte` / `new_end_byte` the corresponding byte
/// offsets.
#[allow(clippy::too_many_arguments)]
pub fn input_edit(
    start_byte: usize,
    old_end_byte: usize,
    new_end_byte: usize,
    start: Point,
    old_end: Point,
    new_end: Point,
) -> InputEdit {
    InputEdit {
        start_byte,
        old_end_byte,
        new_end_byte,
        start_position: start,
        old_end_position: old_end,
        new_end_position: new_end,
    }
}
