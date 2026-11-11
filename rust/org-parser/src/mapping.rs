//! The mapping layer: the syntax tree and the scanner meet here.
//!
//! The **scanner** is the source of truth for the v1 model; the **tree**
//! provides the structure. This module compares the two and reports the
//! differences as diagnostics — it never changes the model and never fails.
//!
//! A difference is not necessarily a bug: the grammar and the app's v1 model
//! disagree on purpose in a few places (an unclosed drawer, a planning line
//! without a timestamp, an empty `:PROPERTIES:` drawer). The diagnostics make
//! those places visible instead of silent.

use crate::model::{BlockKind, OrgDocument};
use crate::syntax::{self, SyntaxFacts};

/// A difference between the tree and the model.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Diagnostic {
    /// The line the difference was found on.
    pub line: u32,
    /// A short machine-readable kind.
    pub kind: DiagnosticKind,
    /// A human-readable explanation.
    pub message: String,
}

/// The kind of a difference.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum DiagnosticKind {
    /// The tree knows a headline the model does not.
    HeadlineOnlyInTree,
    /// The model knows a headline the tree does not.
    HeadlineOnlyInModel,
    /// The headline levels differ.
    LevelMismatch,
    /// The tree knows a block the model does not.
    BlockOnlyInTree,
    /// The model knows a block the tree does not.
    BlockOnlyInModel,
    /// The tree could not parse a region.
    SyntaxError,
}

/// Parses the document with the tree-sitter grammar and returns the facts.
pub fn syntax_facts(content: &str) -> SyntaxFacts {
    let mut syntax = syntax::Syntax::new();
    let tree = syntax.parse(content);
    syntax::facts(tree, content)
}

/// Compares the model with the syntax facts.
pub fn compare(document: &OrgDocument, facts: &SyntaxFacts) -> Vec<Diagnostic> {
    let mut diagnostics = Vec::new();

    for error in &facts.errors {
        diagnostics.push(Diagnostic {
            line: error.start_line,
            kind: DiagnosticKind::SyntaxError,
            message: format!(
                "tree-sitter-org could not parse lines {}..{}",
                error.start_line, error.end_line
            ),
        });
    }

    // Headlines: compare the (line, level) pairs.
    let model_headlines: Vec<(u32, u8)> = crate::model::flatten_headlines(document)
        .iter()
        .map(|headline| (headline.start_line, headline.level))
        .collect();
    let tree_headlines: Vec<(u32, u8)> = facts
        .headlines
        .iter()
        .map(|fact| (fact.range.start_line, fact.level))
        .collect();

    for (line, level) in &tree_headlines {
        match model_headlines.iter().find(|(model_line, _)| model_line == line) {
            None => diagnostics.push(Diagnostic {
                line: *line,
                kind: DiagnosticKind::HeadlineOnlyInTree,
                message: format!("the tree sees a level-{level} headline, the model does not"),
            }),
            Some((_, model_level)) if model_level != level => diagnostics.push(Diagnostic {
                line: *line,
                kind: DiagnosticKind::LevelMismatch,
                message: format!(
                    "the tree sees level {level}, the model sees level {model_level}"
                ),
            }),
            Some(_) => {}
        }
    }
    for (line, level) in &model_headlines {
        if !tree_headlines.iter().any(|(tree_line, _)| tree_line == line) {
            diagnostics.push(Diagnostic {
                line: *line,
                kind: DiagnosticKind::HeadlineOnlyInModel,
                message: format!("the model sees a level-{level} headline, the tree does not"),
            });
        }
    }

    // Blocks: compare the spans.
    for fact in &facts.blocks {
        let kind = if fact.is_properties {
            BlockKind::Drawer
        } else if fact.name.eq_ignore_ascii_case("SRC") {
            BlockKind::Src
        } else {
            BlockKind::Drawer
        };
        let known = document.blocks.iter().any(|block| {
            block.kind == kind
                && block.start_line <= fact.range.start_line
                && block.end_line >= fact.range.end_line
        });
        if !known {
            diagnostics.push(Diagnostic {
                line: fact.range.start_line,
                kind: DiagnosticKind::BlockOnlyInTree,
                message: format!("the tree sees a `{}` block", fact.name),
            });
        }
    }
    for block in &document.blocks {
        let known = facts.blocks.iter().any(|fact| {
            fact.range.start_line <= block.start_line && fact.range.end_line >= block.end_line
        });
        if !known {
            diagnostics.push(Diagnostic {
                line: block.start_line,
                kind: DiagnosticKind::BlockOnlyInModel,
                message: format!("the model sees a `{}` block", block.kind.name()),
            });
        }
    }

    diagnostics
}
