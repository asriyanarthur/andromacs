//! The golden-snapshot encoder — the Rust twin of the Kotlin `SnapshotCodec`.
//!
//! The snapshot is the **normalized outline**: the line count, the headline
//! tree (with positions, planning and properties) and the opaque blocks. The
//! path is omitted and property keys are sorted, so that formatting changes do
//! not create noise.
//!
//! The encoder is byte-compatible with the Kotlin one: the cargo test
//! `golden_snapshots_match_kotlin` compares the produced text with the
//! committed `.snap` files — that is the migration oracle (S-015 AC-1).

use crate::model::{Headline, OrgDocument};

/// Encodes a document into the normalized snapshot text.
pub fn encode(doc: &OrgDocument) -> String {
    let mut out = String::new();
    out.push_str("{\n");
    out.push_str(&format!("  \"lines\": {},\n", doc.lines));
    out.push_str("  \"roots\": ");
    append_headlines(&mut out, &doc.roots, 1);
    out.push_str(",\n");
    out.push_str("  \"blocks\": ");
    append_blocks(&mut out, &doc.blocks, 1);
    out.push_str("\n}\n");
    out
}

fn append_headlines(out: &mut String, headlines: &[Headline], indent_level: usize) {
    if headlines.is_empty() {
        out.push_str("[]");
        return;
    }
    out.push_str("[\n");
    let last = headlines.len() - 1;
    for (index, headline) in headlines.iter().enumerate() {
        out.push_str(&indent(indent_level + 1));
        append_headline(out, headline, indent_level + 1);
        if index != last {
            out.push(',');
        }
        out.push('\n');
    }
    out.push_str(&indent(indent_level));
    out.push(']');
}

fn append_headline(out: &mut String, headline: &Headline, level: usize) {
    out.push_str("{\n");
    append_field(out, level + 1, "level", &headline.level.to_string(), true);
    append_field(out, level + 1, "startLine", &headline.start_line.to_string(), true);
    append_field(out, level + 1, "endLine", &headline.end_line.to_string(), true);
    append_string_field(out, level + 1, "title", &headline.title);
    append_nullable_string_field(out, level + 1, "todoKeyword", headline.todo_keyword.as_deref(), true);
    append_nullable_string_field(
        out,
        level + 1,
        "priority",
        headline.priority.map(|c| c.to_string()).as_deref(),
        true,
    );

    out.push_str(&indent(level + 1));
    out.push_str("\"tags\": ");
    append_string_array(out, &headline.tags);
    out.push_str(",\n");

    out.push_str(&indent(level + 1));
    out.push_str("\"planning\": ");
    match &headline.planning {
        None => out.push_str("null"),
        Some(planning) => {
            out.push_str("{\n");
            append_nullable_string_field(out, level + 2, "scheduled", planning.scheduled.as_deref(), true);
            append_nullable_string_field(out, level + 2, "deadline", planning.deadline.as_deref(), true);
            append_nullable_string_field(out, level + 2, "closed", planning.closed.as_deref(), false);
            out.push_str(&indent(level + 1));
            out.push('}');
        }
    }
    out.push_str(",\n");

    out.push_str(&indent(level + 1));
    out.push_str("\"properties\": ");
    append_properties(out, &headline.properties, level + 1);
    out.push_str(",\n");

    append_string_field(out, level + 1, "body", &headline.body);

    out.push_str(&indent(level + 1));
    out.push_str("\"children\": ");
    append_headlines(out, &headline.children, level + 1);
    out.push('\n');
    out.push_str(&indent(level));
    out.push('}');
}

fn append_properties(out: &mut String, properties: &[(String, String)], level: usize) {
    if properties.is_empty() {
        out.push_str("{}");
        return;
    }
    out.push_str("{\n");
    let mut keys: Vec<&(String, String)> = properties.iter().collect();
    keys.sort_by(|a, b| a.0.cmp(&b.0));
    let last = keys.len() - 1;
    for (index, (key, value)) in keys.iter().enumerate() {
        out.push_str(&indent(level + 1));
        append_json_string(out, key);
        out.push_str(": ");
        append_json_string(out, value);
        if index != last {
            out.push(',');
        }
        out.push('\n');
    }
    out.push_str(&indent(level));
    out.push('}');
}

fn append_blocks(out: &mut String, blocks: &[crate::model::Block], indent_level: usize) {
    if blocks.is_empty() {
        out.push_str("[]");
        return;
    }
    out.push_str("[\n");
    let last = blocks.len() - 1;
    for (index, block) in blocks.iter().enumerate() {
        out.push_str(&indent(indent_level + 1));
        out.push_str("{\n");
        append_string_field(out, indent_level + 2, "kind", block.kind.name());
        append_field(out, indent_level + 2, "startLine", &block.start_line.to_string(), true);
        append_field(
            out,
            indent_level + 2,
            "endLine",
            &block.end_line.to_string(),
            false,
        );
        out.push_str(&indent(indent_level + 1));
        out.push('}');
        if index != last {
            out.push(',');
        }
        out.push('\n');
    }
    out.push_str(&indent(indent_level));
    out.push(']');
}

fn append_field(out: &mut String, level: usize, name: &str, value: &str, trailing_comma: bool) {
    out.push_str(&indent(level));
    append_json_string(out, name);
    out.push_str(": ");
    out.push_str(value);
    if trailing_comma {
        out.push(',');
    }
    out.push('\n');
}

fn append_string_field(out: &mut String, level: usize, name: &str, value: &str) {
    out.push_str(&indent(level));
    append_json_string(out, name);
    out.push_str(": ");
    append_json_string(out, value);
    out.push(',');
    out.push('\n');
}

fn append_nullable_string_field(
    out: &mut String,
    level: usize,
    name: &str,
    value: Option<&str>,
    trailing_comma: bool,
) {
    out.push_str(&indent(level));
    append_json_string(out, name);
    out.push_str(": ");
    match value {
        None => out.push_str("null"),
        Some(value) => append_json_string(out, value),
    }
    if trailing_comma {
        out.push(',');
    }
    out.push('\n');
}

fn append_string_array(out: &mut String, values: &[String]) {
    out.push('[');
    for (index, value) in values.iter().enumerate() {
        if index > 0 {
            out.push_str(", ");
        }
        append_json_string(out, value);
    }
    out.push(']');
}

/// Appends a JSON string literal, escaping exactly like the Kotlin encoder.
fn append_json_string(out: &mut String, value: &str) {
    out.push('"');
    for c in value.chars() {
        match c {
            '"' => out.push_str("\\\""),
            '\\' => out.push_str("\\\\"),
            '\n' => out.push_str("\\n"),
            '\r' => out.push_str("\\r"),
            '\t' => out.push_str("\\t"),
            '\u{0008}' => out.push_str("\\b"),
            '\u{000C}' => out.push_str("\\f"),
            c if (c as u32) < 0x20 => {
                out.push_str("\\u");
                out.push_str(&format!("{:04x}", c as u32));
            }
            c => out.push(c),
        }
    }
    out.push('"');
}

fn indent(level: usize) -> String {
    "  ".repeat(level)
}
