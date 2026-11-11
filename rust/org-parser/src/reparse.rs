//! Incremental re-parse (S-015 FR-4): a port of the level-1-window algorithm
//! of `OrgParser.reparse` (`:core:parser`, T-024).
//!
//! Only the level-1 section containing the edit is re-scanned; the prefix
//! roots keep their positions, the suffix is shifted by the line delta. When
//! the edit can invalidate the window boundary (a document without level-1
//! headings, an impossible range, or an unclosed block that would swallow the
//! suffix) the function falls back to a full parse — the result is therefore
//! **always identical** to a full parse; the tests assert exactly that.

use crate::model::{Block, OrgDocument, ParseConfig};
use crate::scanner::parse_document;

/// Re-parses a document after `new_lines` replaced the inclusive range
/// `[changed_first, changed_last]` of the **new** document.
///
/// * `changed_last == changed_first - 1` denotes an empty range (a pure
///   deletion or a zero-length edit);
/// * `new_lines` are the replaced lines — their count must match the range;
/// * `source` is the complete new document (`source.len()` is `total_lines`).
///
/// The invariant `reparse(..) == parse(source)` always holds.
pub fn reparse(
    document: &OrgDocument,
    changed_first: i64,
    changed_last: i64,
    new_lines: &[&str],
    source: &[&str],
    config: &ParseConfig,
) -> OrgDocument {
    let total_lines = source.len() as i64;
    let full_parse = || parse_document(source, &document.path, config);

    let first = changed_first;
    let last = changed_last;
    let range_valid = total_lines >= 0
        && first >= 0
        && first <= total_lines
        && last >= first - 1
        && last < total_lines;
    if !range_valid {
        return full_parse();
    }

    let occupied = if last >= first { last - first + 1 } else { 0 };
    if new_lines.len() as i64 != occupied {
        return full_parse();
    }

    let delta = total_lines - document.lines as i64;
    let old_count = occupied - delta;
    if old_count < 0 {
        return full_parse();
    }
    let old_suffix_start = first + old_count;
    if old_suffix_start > document.lines as i64 {
        return full_parse();
    }

    // A level-1 anchor makes stitching safe: suffix roots stay roots and
    // changed heading levels cannot re-parent them.
    let has_level1 = document.roots.iter().any(|root| root.level == 1);
    if document.roots.is_empty() || !has_level1 {
        return full_parse();
    }

    // The level-1 section **containing** the edit. When the edit starts exactly
    // at a root boundary, the previous section is included: its trailing end
    // must be recomputed.
    let start = document
        .roots
        .iter()
        .rev()
        .find(|root| root.level == 1 && (root.start_line as i64) < first)
        .map(|root| root.start_line as i64)
        .unwrap_or(0);
    let end_old = document
        .roots
        .iter()
        .find(|root| root.level == 1 && (root.start_line as i64) >= old_suffix_start)
        .map(|root| root.start_line as i64)
        .unwrap_or(document.lines as i64);
    let end_new = end_old + delta;
    if start > total_lines || end_new < start || end_new > total_lines {
        return full_parse();
    }

    // The window: unchanged prefix + the changed lines + unchanged suffix,
    // all read from the new document.
    let mut window: Vec<&str> = Vec::with_capacity((end_new - start) as usize);
    if start < first {
        window.extend_from_slice(&source[start as usize..first as usize]);
    }
    window.extend_from_slice(new_lines);
    let after_start = last + 1;
    if after_start < end_new {
        window.extend_from_slice(&source[after_start as usize..end_new as usize]);
    }
    if window.len() as i64 != end_new - start {
        return full_parse();
    }

    let window_doc = parse_document_with_offset(&window, &document.path, config, start as u32);

    // An opaque block left open at the window end would swallow the suffix
    // headlines of the full document; only a properly closed block is safe.
    if end_new < total_lines {
        if let Some(boundary) = window_doc
            .blocks
            .iter()
            .rev()
            .find(|block| block.end_line as i64 == end_new)
        {
            let closed_at_boundary = match boundary.kind {
                crate::model::BlockKind::Src => window
                    .last()
                    .map(|line| crate::scanner::src_block_is_close(line))
                    .unwrap_or(false),
                crate::model::BlockKind::Drawer => window
                    .last()
                    .map(|line| crate::scanner::drawer_is_close(line))
                    .unwrap_or(false),
            };
            if !closed_at_boundary {
                return full_parse();
            }
        }
    }

    // Stitch: prefix roots, the re-parsed window, the shifted suffix.
    let mut roots = Vec::new();
    roots.extend(
        document
            .roots
            .iter()
            .take_while(|root| (root.start_line as i64) < start)
            .cloned(),
    );
    roots.extend(window_doc.roots.iter().cloned());
    roots.extend(
        document
            .roots
            .iter()
            .skip_while(|root| (root.start_line as i64) < end_old)
            .map(|root| shifted(root, delta)),
    );

    let mut blocks: Vec<Block> = Vec::new();
    blocks.extend(
        document
            .blocks
            .iter()
            .filter(|block| (block.end_line as i64) <= start)
            .cloned(),
    );
    blocks.extend(window_doc.blocks.iter().cloned());
    blocks.extend(document.blocks.iter().filter_map(|block| {
        if (block.start_line as i64) >= end_old {
            Some(Block {
                start_line: (block.start_line as i64 + delta) as u32,
                end_line: (block.end_line as i64 + delta) as u32,
                kind: block.kind,
            })
        } else {
            None
        }
    }));

    OrgDocument {
        path: document.path.clone(),
        lines: total_lines as u32,
        roots,
        blocks,
    }
}

/// Parses with a line offset so that the window lands at its true position.
///
/// The scanner counts lines from zero, so the offset is applied to the
/// headline/block start lines and the document line count afterwards.
fn parse_document_with_offset(
    lines: &[&str],
    path: &str,
    config: &ParseConfig,
    offset: u32,
) -> OrgDocument {
    let mut document = parse_document(lines, path, config);
    if offset == 0 {
        return document;
    }
    fn shift_headline(headline: &mut crate::model::Headline, offset: u32) {
        headline.start_line += offset;
        headline.end_line += offset;
        for child in headline.children.iter_mut() {
            shift_headline(child, offset);
        }
    }
    for root in document.roots.iter_mut() {
        shift_headline(root, offset);
    }
    for block in document.blocks.iter_mut() {
        block.start_line += offset;
        block.end_line += offset;
    }
    document.lines += offset;
    document
}

/// Shifts a headline (and its children) by the line delta.
fn shifted(headline: &crate::model::Headline, delta: i64) -> crate::model::Headline {
    if delta == 0 {
        return headline.clone();
    }
    let mut copy = headline.clone();
    copy.start_line = (copy.start_line as i64 + delta) as u32;
    copy.end_line = (copy.end_line as i64 + delta) as u32;
    copy.children = copy
        .children
        .iter()
        .map(|child| shifted(child, delta))
        .collect();
    copy
}
