//! The Org line rules of the app — a direct port of the Kotlin parser
//! (`core/parser/src/main/java/com/example/andromacs/core/parser`).
//!
//! This module is the **source of truth for the v1 semantics** (ADR-0016 §2):
//! the `tree-sitter-org` grammar provides structure, this scanner provides the
//! values (TODO keyword, priority, tags, planning, properties, block spans).
//! Every rule below mirrors the Kotlin implementation one-to-one, including
//! its quirks (priority accepted as the last title token, tags as a trailing
//! block, planning keywords matched case-insensitively, ASCII-only case
//! folding).
//!
//! The parser never fails: any text is valid Org text.

use crate::model::{Block, BlockKind, Headline, OrgDocument, ParseConfig, Planning};

const BOM: char = '\u{FEFF}';

/// The `#+BEGIN_SRC` prefix (case-insensitive).
const BEGIN_SRC: &[u8] = b"#+begin_src";
/// The `#+END_SRC` prefix (case-insensitive).
const END_SRC: &[u8] = b"#+end_src";

/// Planning keyword of an Org planning line.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum PlanningKind {
    Scheduled,
    Deadline,
    Closed,
}

/// The parsed pieces of one headline line.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct HeadlineSpec {
    pub level: u8,
    pub todo_keyword: Option<String>,
    pub priority: Option<char>,
    pub title: String,
    pub tags: Vec<String>,
}

/// Context-free classification of a single line (port of `OrgLineClassifier`).
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum LineType {
    Headline,
    Planning,
    Property,
    DrawerOpen,
    DrawerClose,
    SrcOpen,
    SrcClose,
    Keyword,
    Comment,
    Text,
}

// ---------------------------------------------------------------------------
// character classes
// ---------------------------------------------------------------------------

/// `true` for the characters the regular expressions treat as `\s`.
fn is_regex_whitespace(c: char) -> bool {
    matches!(c, ' ' | '\t' | '\n' | '\u{000B}' | '\u{000C}' | '\r')
}

/// `true` for ' ' and '\t' — the Org separator.
fn is_separator(c: char) -> bool {
    c == ' ' || c == '\t'
}

/// `true` for ' ', '\t' and '\r' — trailing space of a raw line.
fn is_line_end_space(c: char) -> bool {
    c == ' ' || c == '\t' || c == '\r'
}

/// The Org tag character class: `[\p{L}\p{N}_@#%]`.
///
/// Rust's `is_alphanumeric` is the closest stable approximation of
/// `\p{L} ∪ \p{N}` (it also accepts a handful of `Other_Alphabetic` marks).
fn is_tag_char(c: char) -> bool {
    c == '_' || c == '@' || c == '#' || c == '%' || c.is_alphanumeric()
}

/// The drawer name character class: `[\p{L}\p{N}_@#%-]`.
fn is_drawer_char(c: char) -> bool {
    is_tag_char(c) || c == '-'
}

/// `char` at a byte offset, if the offset is on a character boundary.
fn char_at(s: &str, index: usize) -> Option<char> {
    if index >= s.len() {
        return None;
    }
    s[index..].chars().next()
}

/// Skips ' ' and '\t' from `from` up to `end`.
fn skip_separators(bytes: &[u8], from: usize, end: usize) -> usize {
    let mut index = from;
    while index < end && (bytes[index] == b' ' || bytes[index] == b'\t') {
        index += 1;
    }
    index
}

/// Index of the first non-whitespace character.
///
/// The Kotlin line parsers are regular expressions (`^\s*…`) and therefore do
/// **not** skip a BOM — only the headline parser does. Keeping the two apart
/// is what makes a BOM-prefixed drawer/planning line behave exactly as before.
fn first_non_whitespace_index(line: &str) -> Option<usize> {
    let mut index = 0;
    while let Some(c) = char_at(line, index) {
        if is_regex_whitespace(c) {
            index += c.len_utf8();
        } else {
            return Some(index);
        }
    }
    None
}

/// ASCII-only case-insensitive comparison, matching Java's
/// `RegexOption.IGNORE_CASE` without `UNICODE_CASE`.
fn matches_ignore_case(s: &str, index: usize, keyword: &str) -> bool {
    let bytes = s.as_bytes();
    if index + keyword.len() > s.len() {
        return false;
    }
    for (offset, expected) in keyword.bytes().enumerate() {
        let actual = bytes[index + offset];
        if actual != expected && actual != expected + 32 {
            return false;
        }
    }
    true
}

/// Trims Unicode whitespace at both ends (Kotlin's `String.trim()`).
fn trim_whitespace(value: &str) -> &str {
    value.trim()
}

// ---------------------------------------------------------------------------
// headline
// ---------------------------------------------------------------------------

/// Parses one line as a headline, or returns `None` when it is not one.
///
/// Grammar (v1, docs/08-local-org-parser.md):
///
/// ```text
/// headline := stars SEP+ [TODO SEP+] [priority SEP+] title? [SEP+ tags]
/// stars    := '*'+
/// SEP      := ' ' | '\t'
/// priority := '[#' ('A'|'B'|'C') ']'
/// tags     := (':' tagchar+ ':')+
/// ```
pub fn parse_headline(line: &str, config: &ParseConfig) -> Option<HeadlineSpec> {
    let bytes = line.as_bytes();
    let line_start = if line.starts_with(BOM) { BOM.len_utf8() } else { 0 };

    let mut cursor = line_start;
    while cursor < bytes.len() && bytes[cursor] == b'*' {
        cursor += 1;
    }
    let level = cursor - line_start;
    if level == 0 {
        return None;
    }
    // The stars must be followed by at least one space/tab.
    if cursor >= bytes.len() || !is_separator(bytes[cursor] as char) {
        return None;
    }

    cursor = skip_separators(bytes, cursor, bytes.len());
    let content_start = cursor;

    // Ignore trailing spaces/tabs/CR (raw CRLF lines).
    let mut content_end = bytes.len();
    while content_end > content_start && is_line_end_space(bytes[content_end - 1] as char) {
        content_end -= 1;
    }

    let mut part_start = content_start;

    // TODO keyword: the first whitespace-delimited token, exact match.
    let mut todo_keyword = None;
    if part_start < content_end {
        let mut token_end = part_start;
        while token_end < content_end && !is_separator(bytes[token_end] as char) {
            token_end += 1;
        }
        let token = &line[part_start..token_end];
        if config.todo_keywords.iter().any(|keyword| keyword == token) {
            todo_keyword = Some(token.to_string());
            part_start = skip_separators(bytes, token_end, content_end);
        }
    }

    // Priority: a standalone `[#A]`..`[#C]` token in the canonical position.
    let mut priority = None;
    if has_priority_at(bytes, part_start, content_end) {
        priority = Some(bytes[part_start + 2] as char);
        part_start = skip_separators(bytes, part_start + 4, content_end);
    }

    // Title and the trailing tag block.
    let rest = &line[part_start..content_end];
    let (title, tags) = split_title_and_tags(rest);

    // v1 compatibility: the priority may sit at the end of the title
    // (`* TODO Fix it [#A] :home:`) instead of the canonical position.
    if priority.is_none() {
        if let Some((title_without_priority, priority_char)) = split_trailing_priority(&title) {
            priority = Some(priority_char);
            return Some(HeadlineSpec {
                level: level as u8,
                todo_keyword,
                priority,
                title: title_without_priority,
                tags,
            });
        }
    }

    Some(HeadlineSpec {
        level: level as u8,
        todo_keyword,
        priority,
        title,
        tags,
    })
}

/// `true` when a standalone `[#A]`..`[#C]` token starts at `start`.
fn has_priority_at(bytes: &[u8], start: usize, content_end: usize) -> bool {
    if start + 4 > content_end {
        return false;
    }
    if bytes[start] != b'[' || bytes[start + 1] != b'#' || bytes[start + 3] != b']' {
        return false;
    }
    if !matches!(bytes[start + 2], b'A' | b'B' | b'C') {
        return false;
    }
    // `[#A]Title` is not a priority token: Org requires whitespace after it.
    let after = start + 4;
    after == content_end || is_separator(bytes[after] as char)
}

/// Splits the headline content into the title and the trailing tag block.
///
/// Mirrors the Kotlin regexes `^(TAG_BLOCK)$` and `^(.*?)[ \t]+(TAG_BLOCK)$`:
/// the tag block must reach the end of the content, and the title is
/// everything before the whitespace run that precedes it.
fn split_title_and_tags(rest: &str) -> (String, Vec<String>) {
    if let Some((end, tags)) = parse_tag_block(rest, 0) {
        if end == rest.len() {
            // The whole content is a tag block — the title is empty.
            return (String::new(), tags);
        }
    }

    // `^(.*?)[ \t]+(TAG_BLOCK)$`: the first whitespace run whose end starts a
    // tag block that reaches the end of the content.
    let bytes = rest.as_bytes();
    let mut index = 0;
    while index < bytes.len() {
        if !is_separator(bytes[index] as char) {
            index += 1;
            continue;
        }
        let run_start = index;
        while index < bytes.len() && is_separator(bytes[index] as char) {
            index += 1;
        }
        let run_end = index;
        if let Some((end, tags)) = parse_tag_block(rest, run_end) {
            if end == rest.len() {
                return (rest[..run_start].to_string(), tags);
            }
        }
    }

    (rest.to_string(), Vec::new())
}

/// Parses `(:tagchar+)+:` starting at `start`; returns the end offset and the
/// tag names (without the colons).
fn parse_tag_block(s: &str, start: usize) -> Option<(usize, Vec<String>)> {
    let mut index = start;
    let mut groups: Vec<String> = Vec::new();
    loop {
        if char_at(s, index) != Some(':') {
            return None;
        }
        index += 1;
        let group_start = index;
        while let Some(c) = char_at(s, index) {
            if is_tag_char(c) {
                index += c.len_utf8();
            } else {
                break;
            }
        }
        if index == group_start {
            // An empty tag (`::`) invalidates the block.
            return None;
        }
        groups.push(s[group_start..index].to_string());

        if char_at(s, index) != Some(':') {
            return None;
        }
        // The colon either terminates the block or starts the next group.
        let next = char_at(s, index + 1);
        match next {
            None => {
                index += 1;
                return Some((index, groups));
            }
            Some(c) if is_tag_char(c) => {
                // Another group follows: the colon stays unconsumed.
                continue;
            }
            Some(_) => {
                index += 1;
                return Some((index, groups));
            }
        }
    }
}

/// Splits a trailing `[#A]`..`[#C]` token off the title.
fn split_trailing_priority(title: &str) -> Option<(String, char)> {
    let bytes = title.as_bytes();
    if bytes.len() < 4 {
        return None;
    }
    // The token is `[#A]` — four bytes at the end of the title.
    if bytes[bytes.len() - 1] != b']' || bytes[bytes.len() - 4] != b'[' {
        return None;
    }
    if bytes[bytes.len() - 3] != b'#' {
        return None;
    }
    let priority = bytes[bytes.len() - 2] as char;
    if !matches!(priority, 'A' | 'B' | 'C') {
        return None;
    }
    // The token must be preceded by whitespace: `^(.*?)[ \t]+(\[#[A-C]])$`.
    let mut index = bytes.len() - 4;
    if index == 0 {
        return None;
    }
    if !is_separator(bytes[index - 1] as char) {
        return None;
    }
    while index > 0 && is_separator(bytes[index - 1] as char) {
        index -= 1;
    }
    Some((title[..index].to_string(), priority))
}

// ---------------------------------------------------------------------------
// planning / properties / drawers / src blocks
// ---------------------------------------------------------------------------

/// Parses a `SCHEDULED:` / `DEADLINE:` / `CLOSED:` line.
///
/// The keyword is matched case-insensitively; the value is the raw remainder
/// of the line up to the next planning keyword, trimmed. Org allows SEVERAL
/// planning keywords on one line (`SCHEDULED: <…> DEADLINE: <…>` — Emacs
/// writes them together and `PlanningEdit.set` appends the second type to the
/// same line); this returns the FIRST entry — [parse_planning_all] returns
/// every entry (T-359).
pub fn parse_planning(line: &str) -> Option<(PlanningKind, String)> {
    parse_planning_all(line).into_iter().next()
}

/// Every planning entry of a line, in order (T-359).
///
/// The first keyword starts at the first non-whitespace character; a next
/// keyword counts only after a separator (space/tab) and with its own ':'.
/// Each value runs up to the next keyword (or the end of the line) and is
/// trimmed exactly like the single-keyword parse — a lone keyword keeps the
/// byte-for-byte previous behavior.
pub fn parse_planning_all(line: &str) -> Vec<(PlanningKind, String)> {
    let content = line.trim_end_matches('\r');
    let Some(mut index) = first_non_whitespace_index(content) else {
        return Vec::new();
    };
    let mut entries = Vec::new();
    loop {
        let Some((kind, keyword_len)) = planning_keyword_at(content, index) else {
            break;
        };
        let colon = index + keyword_len;
        if char_at(content, colon) != Some(':') {
            break;
        }
        let value_start = colon + 1;
        let next = next_planning_keyword(content, value_start);
        let raw_end = next.map(|(start, _, _)| start).unwrap_or(content.len());
        let mut value_end = raw_end;
        while value_end > value_start && is_separator(content.as_bytes()[value_end - 1] as char) {
            value_end -= 1;
        }
        entries.push((
            kind,
            trim_whitespace(&content[value_start..value_end]).to_string(),
        ));
        match next {
            Some((start, _, _)) => index = start,
            None => break,
        }
    }
    entries
}

/// The planning keyword at [index], if any (ASCII case-insensitive).
fn planning_keyword_at(content: &str, index: usize) -> Option<(PlanningKind, usize)> {
    if matches_ignore_case(content, index, "SCHEDULED") {
        Some((PlanningKind::Scheduled, "SCHEDULED".len()))
    } else if matches_ignore_case(content, index, "DEADLINE") {
        Some((PlanningKind::Deadline, "DEADLINE".len()))
    } else if matches_ignore_case(content, index, "CLOSED") {
        Some((PlanningKind::Closed, "CLOSED".len()))
    } else {
        None
    }
}

/// The next planning keyword after `from` that starts right after a separator
/// and carries its own ':' — the boundary of the current entry's value.
fn next_planning_keyword(content: &str, from: usize) -> Option<(usize, PlanningKind, usize)> {
    let bytes = content.as_bytes();
    let mut index = from;
    while index < bytes.len() {
        if is_separator(bytes[index] as char) {
            let start = skip_separators(bytes, index, bytes.len());
            if let Some((kind, len)) = planning_keyword_at(content, start) {
                if char_at(content, start + len) == Some(':') {
                    return Some((start, kind, len));
                }
            }
            index = start.max(index + 1);
        } else {
            index += 1;
        }
    }
    None
}

/// Parses a `:KEY: value` property line.
pub fn parse_property(line: &str) -> Option<(String, String)> {
    let content = line.trim_end_matches('\r');
    let index = first_non_whitespace_index(content)?;
    if char_at(content, index) != Some(':') {
        return None;
    }
    let key_start = index + 1;
    let mut key_end = key_start;
    while let Some(c) = char_at(content, key_end) {
        if is_regex_whitespace(c) || c == ':' {
            break;
        }
        key_end += c.len_utf8();
    }
    if key_end == key_start {
        return None;
    }
    if char_at(content, key_end) != Some(':') {
        return None;
    }
    let key = content[key_start..key_end].to_string();
    if key.eq_ignore_ascii_case("END") {
        // `:END:` terminates the drawer, it is not a property.
        return None;
    }
    let value_start = key_end + 1;
    Some((key, trim_whitespace(&content[value_start..]).to_string()))
}

/// The drawer name of a `:NAME:` line, or `None` for a non-drawer / `:END:`.
pub fn drawer_open_name(line: &str) -> Option<String> {
    let content = line.trim_end_matches('\r');
    let index = first_non_whitespace_index(content)?;
    if char_at(content, index) != Some(':') {
        return None;
    }
    let name_start = index + 1;
    let mut name_end = name_start;
    while let Some(c) = char_at(content, name_end) {
        if is_drawer_char(c) {
            name_end += c.len_utf8();
        } else {
            break;
        }
    }
    if name_end == name_start {
        return None;
    }
    if char_at(content, name_end) != Some(':') {
        return None;
    }
    // Only trailing whitespace may follow the closing colon.
    let mut rest = name_end + 1;
    while let Some(c) = char_at(content, rest) {
        if is_regex_whitespace(c) {
            rest += c.len_utf8();
        } else {
            return None;
        }
    }
    let name = content[name_start..name_end].to_string();
    if name.eq_ignore_ascii_case("END") {
        return None;
    }
    Some(name)
}

/// `true` for a `:END:` line (case-insensitive).
pub fn drawer_is_close(line: &str) -> bool {
    let content = line.trim_end_matches('\r');
    let Some(index) = first_non_whitespace_index(content) else {
        return false;
    };
    let rest = &content[index..];
    let bytes = rest.as_bytes();
    if bytes.len() < 5 {
        return false;
    }
    if bytes[0] != b':' || !bytes[1..4].eq_ignore_ascii_case(b"end") || bytes[4] != b':' {
        return false;
    }
    // Only whitespace may follow the closing colon.
    bytes[5..]
        .iter()
        .all(|b| is_regex_whitespace(*b as char))
}

/// The language of a `#+BEGIN_SRC` line, or `None` when the line does not open
/// a src block. `Some(None)` means "no language given".
pub fn src_block_open(line: &str) -> Option<Option<String>> {
    let content = line.trim_end_matches('\r');
    let Some(index) = first_non_whitespace_index(content) else {
        return None;
    };
    let rest = &content[index..];
    let bytes = rest.as_bytes();
    if bytes.len() < BEGIN_SRC.len() {
        return None;
    }
    if !bytes[..BEGIN_SRC.len()].eq_ignore_ascii_case(BEGIN_SRC) {
        return None;
    }
    let tail = &rest[BEGIN_SRC.len()..];
    if tail.is_empty() {
        return Some(None);
    }
    if !is_regex_whitespace(tail.chars().next().unwrap()) {
        return None;
    }
    let language = tail.split_whitespace().next().map(|s| s.to_string());
    Some(language)
}

/// `true` for a `#+END_SRC` line (case-insensitive).
pub fn src_block_is_close(line: &str) -> bool {
    let content = line.trim_end_matches('\r');
    let Some(index) = first_non_whitespace_index(content) else {
        return false;
    };
    let rest = &content[index..];
    let bytes = rest.as_bytes();
    if bytes.len() < END_SRC.len() {
        return false;
    }
    if !bytes[..END_SRC.len()].eq_ignore_ascii_case(END_SRC) {
        return false;
    }
    // `\b` — the next character must not be a word character.
    match bytes.get(END_SRC.len()) {
        None => true,
        Some(byte) => !(byte.is_ascii_alphanumeric() || *byte == b'_'),
    }
}

/// Classifies a line without any block context (port of `OrgLineClassifier`).
pub fn classify(line: &str, config: &ParseConfig) -> LineType {
    let content = line.trim_end_matches('\r');
    if parse_headline(content, config).is_some() {
        return LineType::Headline;
    }
    if content
        .to_ascii_lowercase()
        .contains("#+begin_src")
        && src_block_open(content).is_some()
    {
        return LineType::SrcOpen;
    }
    if content.to_ascii_lowercase().contains("#+end_src") && src_block_is_close(content) {
        return LineType::SrcClose;
    }
    if drawer_is_close(content) {
        return LineType::DrawerClose;
    }
    if drawer_open_name(content).is_some() {
        return LineType::DrawerOpen;
    }
    if parse_planning(content).is_some() {
        return LineType::Planning;
    }
    if parse_property(content).is_some() {
        return LineType::Property;
    }
    if is_keyword_line(content) {
        return LineType::Keyword;
    }
    if first_non_whitespace_index(content)
        .map(|index| content[index..].starts_with('#'))
        .unwrap_or(false)
    {
        return LineType::Comment;
    }
    LineType::Text
}

/// `true` when the line is a comment (`# …`) or a keyword (`#+NAME: …`).
///
/// Such lines are metadata, not entry content, so they never become the body
/// of a headline.
fn is_comment_line(line: &str) -> bool {
    let content = line.trim_end_matches('\r');
    first_non_whitespace_index(content)
        .map(|index| content[index..].starts_with('#'))
        .unwrap_or(false)
}

/// `true` for `#+TITLE:`-style keyword lines.
fn is_keyword_line(content: &str) -> bool {
    let Some(index) = first_non_whitespace_index(content) else {
        return false;
    };
    let rest = &content[index..];
    let Some(after) = rest.strip_prefix("#+") else {
        return false;
    };
    let mut chars = after.chars();
    let mut seen = false;
    for c in chars.by_ref() {
        if c.is_alphanumeric() || c == '_' || c == '-' {
            seen = true;
        } else {
            break;
        }
    }
    seen && chars.next() == Some(':')
}

// ---------------------------------------------------------------------------
// document
// ---------------------------------------------------------------------------

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum Mode {
    Text,
    Properties,
    Drawer,
    Src,
}

struct Node {
    spec: HeadlineSpec,
    start_line: u32,
    end_line: i64,
    scheduled: Option<String>,
    deadline: Option<String>,
    closed: Option<String>,
    properties: Vec<(String, String)>,
    /// The headline's own text lines (plain lines only), see [Headline::body].
    body: String,
    children: Vec<Node>,
}

impl Node {
    fn set_property(&mut self, key: String, value: String) {
        // LinkedHashMap semantics: a duplicate key keeps its position and takes
        // the last value.
        for entry in self.properties.iter_mut() {
            if entry.0 == key {
                entry.1 = value;
                return;
            }
        }
        self.properties.push((key, value));
    }

    /// Appends one plain text line to the headline's own body.
    fn push_body(&mut self, line: &str) {
        if !self.body.is_empty() {
            self.body.push('\n');
        }
        self.body.push_str(line);
    }

    fn to_headline(&self) -> Headline {
        let planning = if self.scheduled.is_none() && self.deadline.is_none() && self.closed.is_none()
        {
            None
        } else {
            Some(Planning {
                scheduled: self.scheduled.clone(),
                deadline: self.deadline.clone(),
                closed: self.closed.clone(),
            })
        };
        Headline {
            level: self.spec.level,
            title: self.spec.title.clone(),
            todo_keyword: self.spec.todo_keyword.clone(),
            priority: self.spec.priority,
            tags: self.spec.tags.clone(),
            planning,
            properties: self.properties.clone(),
            body: trim_body(&self.body),
            start_line: self.start_line,
            end_line: self.end_line.max(0) as u32,
            children: self.children.iter().map(Node::to_headline).collect(),
        }
    }
}

/// Trims the body of a headline.
///
/// Empty lines at the edges are dropped (a heading is usually followed by a
/// blank line), the inner ones are kept as they are.
fn trim_body(body: &str) -> String {
    let lines: Vec<&str> = body.lines().collect();
    let start = lines
        .iter()
        .position(|line| !line.trim().is_empty())
        .unwrap_or(lines.len());
    let end = lines
        .iter()
        .rposition(|line| !line.trim().is_empty())
        .map(|index| index + 1)
        .unwrap_or(start);
    lines[start..end].join("\n")
}

/// Parses a whole document from its lines.
///
/// Mirrors `OrgParser.parseInternal`: headlines build a tree by level, planning
/// attaches to the nearest open headline, `:PROPERTIES:` values attach to the
/// headline that was open when the drawer started, and drawers/src blocks are
/// opaque.
pub fn parse_document(lines: &[&str], path: &str, config: &ParseConfig) -> OrgDocument {
    let mut roots: Vec<Node> = Vec::new();
    let mut stack: Vec<Node> = Vec::new();
    let mut blocks: Vec<Block> = Vec::new();

    let mut mode = Mode::Text;
    let mut block_start: u32 = 0;
    let mut properties_node: Option<usize> = None;

    for (offset, line) in lines.iter().enumerate() {
        let index = offset as u32;

        match mode {
            Mode::Src => {
                if src_block_is_close(line) {
                    blocks.push(Block {
                        start_line: block_start,
                        end_line: index + 1,
                        kind: BlockKind::Src,
                    });
                    mode = Mode::Text;
                }
            }
            Mode::Drawer => {
                if drawer_is_close(line) {
                    blocks.push(Block {
                        start_line: block_start,
                        end_line: index + 1,
                        kind: BlockKind::Drawer,
                    });
                    mode = Mode::Text;
                }
            }
            Mode::Properties => {
                if drawer_is_close(line) {
                    blocks.push(Block {
                        start_line: block_start,
                        end_line: index + 1,
                        kind: BlockKind::Drawer,
                    });
                    properties_node = None;
                    mode = Mode::Text;
                } else if let Some(spec) = parse_headline(line, config) {
                    // Malformed (unterminated) properties drawer: do not swallow
                    // the following headline.
                    blocks.push(Block {
                        start_line: block_start,
                        end_line: index,
                        kind: BlockKind::Drawer,
                    });
                    properties_node = None;
                    mode = Mode::Text;
                    open_headline(&mut roots, &mut stack, spec, index);
                } else if let Some((key, value)) = parse_property(line) {
                    if let Some(node_index) = properties_node {
                        if let Some(node) = stack.get_mut(node_index) {
                            node.set_property(key, value);
                        }
                    }
                }
            }
            Mode::Text => {
                if let Some(spec) = parse_headline(line, config) {
                    open_headline(&mut roots, &mut stack, spec, index);
                } else if src_block_open(line).is_some() {
                    block_start = index;
                    mode = Mode::Src;
                } else if let Some(drawer_name) = drawer_open_name(line) {
                    block_start = index;
                    if !stack.is_empty() && drawer_name.eq_ignore_ascii_case("PROPERTIES") {
                        properties_node = Some(stack.len() - 1);
                        mode = Mode::Properties;
                    } else {
                        mode = Mode::Drawer;
                    }
                } else {
                    // T-359: a planning line may carry SEVERAL keywords
                    // (`SCHEDULED: … DEADLINE: …`); every entry is metadata.
                    let planning_entries = parse_planning_all(line);
                    if !planning_entries.is_empty() {
                        if let Some(node) = stack.last_mut() {
                            for (kind, value) in planning_entries {
                                match kind {
                                    PlanningKind::Scheduled => {
                                        if node.scheduled.is_none() {
                                            node.scheduled = Some(value);
                                        }
                                    }
                                    PlanningKind::Deadline => {
                                        if node.deadline.is_none() {
                                            node.deadline = Some(value);
                                        }
                                    }
                                    PlanningKind::Closed => {
                                        if node.closed.is_none() {
                                            node.closed = Some(value);
                                        }
                                    }
                                }
                            }
                        }
                    } else if !is_comment_line(line) {
                        // Plain text belongs to the innermost open headline: its
                        // own content ends where the first sub-headline starts
                        // (Org semantics of an entry body).
                        if let Some(node) = stack.last_mut() {
                            node.push_body(line);
                        }
                    }
                }
            }
        }
    }

    let end_line_exclusive = lines.len() as u32;
    match mode {
        Mode::Src => blocks.push(Block {
            start_line: block_start,
            end_line: end_line_exclusive,
            kind: BlockKind::Src,
        }),
        Mode::Drawer | Mode::Properties => blocks.push(Block {
            start_line: block_start,
            end_line: end_line_exclusive,
            kind: BlockKind::Drawer,
        }),
        Mode::Text => {}
    }

    // The headlines that are still open end at EOF. They are closed from the
    // deepest to the outermost one, so that every node is attached to its
    // parent.
    let mut pending: Option<Node> = None;
    while let Some(mut node) = stack.pop() {
        node.end_line = end_line_exclusive as i64;
        if let Some(child) = pending.take() {
            node.children.push(child);
        }
        pending = Some(node);
    }
    if let Some(outermost) = pending {
        roots.push(outermost);
    }

    OrgDocument {
        path: path.to_string(),
        lines: lines.len() as u32,
        roots: roots.iter().map(Node::to_headline).collect(),
        blocks,
    }
}

/// Opens a headline: closes the headlines of the same or a deeper level and
/// pushes the new one.
fn open_headline(roots: &mut Vec<Node>, stack: &mut Vec<Node>, spec: HeadlineSpec, index: u32) {
    // The closed headlines are collected from the deepest to the outermost one.
    let mut closed: Vec<Node> = Vec::new();
    while let Some(last) = stack.last() {
        if last.spec.level >= spec.level {
            let mut node = stack.pop().expect("the stack is not empty");
            node.end_line = index as i64;
            closed.push(node);
        } else {
            break;
        }
    }

    // The outermost closed headline is attached to the headline that is still
    // open (or to the roots); the deeper ones become its children.
    let mut pending: Option<Node> = None;
    for mut node in closed {
        if let Some(child) = pending.take() {
            node.children.push(child);
        }
        pending = Some(node);
    }
    if let Some(outermost) = pending {
        if let Some(parent) = stack.last_mut() {
            parent.children.push(outermost);
        } else {
            roots.push(outermost);
        }
    }

    let node = Node {
        spec,
        start_line: index,
        end_line: -1,
        scheduled: None,
        deadline: None,
        closed: None,
        properties: Vec::new(),
        body: String::new(),
        children: Vec::new(),
    };
    stack.push(node);
}

/// Reads the TODO keyword list of a `#+TODO:`-style directive line.
pub fn todo_keywords_from_line(line: &str) -> Option<Vec<String>> {
    let content = line.trim_end_matches('\r');
    let index = first_non_whitespace_index(content)?;
    let rest = &content[index..];
    let lowered = rest.to_ascii_lowercase();
    let body = if lowered.starts_with("#+todo:") {
        &rest[6..]
    } else if lowered.starts_with("#+seq_todo:") {
        &rest[10..]
    } else if lowered.starts_with("#+typ_todo:") {
        &rest[10..]
    } else {
        return None;
    };
    Some(
        body.split_whitespace()
            .map(|token| strip_fast_key_suffix(token))
            .filter(|token| !token.is_empty() && *token != "|")
            .map(|token| token.to_string())
            .collect(),
    )
}

/// Removes a fast-access suffix (`TODO(t)`, `DONE(d!)`, …).
fn strip_fast_key_suffix(token: &str) -> &str {
    if token.ends_with(')') {
        if let Some(open) = token.rfind('(') {
            return &token[..open];
        }
    }
    token
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn trailing_priority_is_split_off() {
        assert_eq!(
            split_trailing_priority("Fix [#A]"),
            Some(("Fix".to_string(), 'A'))
        );
        assert_eq!(split_trailing_priority("Fix"), None);
    }

    /// The body of a headline is the plain text that follows it, up to the
    /// first sub-headline.
    #[test]
    fn the_body_belongs_to_the_headline_it_follows() {
        let document = parse_document(
            &[
                "* First",
                "text of the first",
                "",
                "** Child",
                "text of the child",
                "* Second",
                "text of the second",
            ],
            "test.org",
            &ParseConfig::default_config(),
        );

        assert_eq!(document.roots[0].body, "text of the first");
        assert_eq!(document.roots[0].children[0].body, "text of the child");
        assert_eq!(document.roots[1].body, "text of the second");
    }

    /// Planning lines and the property drawer are metadata, not content.
    #[test]
    fn planning_and_properties_are_not_part_of_the_body() {
        let document = parse_document(
            &[
                "* Task",
                "SCHEDULED: <2026-03-01 Sun>",
                ":PROPERTIES:",
                ":ID: 42",
                ":END:",
                "the actual text",
            ],
            "test.org",
            &ParseConfig::default_config(),
        );

        assert_eq!(document.roots[0].body, "the actual text");
        assert_eq!(
            document.roots[0]
                .planning
                .as_ref()
                .and_then(|planning| planning.scheduled.as_deref()),
            Some("<2026-03-01 Sun>")
        );
        assert_eq!(
            document.roots[0].property("ID"),
            Some("42"),
        );
    }

    /// T-359: Org allows several planning keywords on one line — Emacs writes
    /// `SCHEDULED: … DEADLINE: …` together and `PlanningEdit.set` appends the
    /// second type to the same line. Every entry must reach the model.
    #[test]
    fn planning_line_with_several_keywords_yields_every_entry() {
        let entries = parse_planning_all(
            "SCHEDULED: 2019-06-01 Sat DEADLINE: <2026-12-10 Thu>",
        );
        assert_eq!(
            entries,
            vec![
                (PlanningKind::Scheduled, "2019-06-01 Sat".to_string()),
                (PlanningKind::Deadline, "<2026-12-10 Thu>".to_string()),
            ]
        );
        // CLOSED + both types (a DONE task), case-insensitive, repeater kept.
        let entries = parse_planning_all(
            "closed: [2026-01-05 Mon] scheduled: <2026-01-01 Thu +1w> DEADLINE: <2026-02-01 Sun>",
        );
        assert_eq!(
            entries,
            vec![
                (PlanningKind::Closed, "[2026-01-05 Mon]".to_string()),
                (PlanningKind::Scheduled, "<2026-01-01 Thu +1w>".to_string()),
                (PlanningKind::Deadline, "<2026-02-01 Sun>".to_string()),
            ]
        );
        // A lone keyword keeps the whole remainder (previous behavior).
        assert_eq!(
            parse_planning_all("SCHEDULED: <2026-03-01 Sun> trailing note"),
            vec![(PlanningKind::Scheduled, "<2026-03-01 Sun> trailing note".to_string())]
        );
        // A keyword without a separator before it is part of the value.
        assert_eq!(
            parse_planning_all("SCHEDULED: <2026-03-01 Sun>DEADLINE: <2026-04-01 Wed>"),
            vec![(
                PlanningKind::Scheduled,
                "<2026-03-01 Sun>DEADLINE: <2026-04-01 Wed>".to_string()
            )]
        );
        assert_eq!(parse_planning_all("plain text"), Vec::new());
        assert_eq!(
            parse_planning("SCHEDULED: <2026-03-01 Sun> DEADLINE: <2026-04-01 Wed>"),
            Some((PlanningKind::Scheduled, "<2026-03-01 Sun>".to_string()))
        );
        // T-3 (ревью M84): tab-сепаратор, leading whitespace, пустое значение,
        // ключ без ':' на границе — часть значения, дубль ключа в строке.
        assert_eq!(
            parse_planning_all("SCHEDULED: <2026-03-01 Sun>\tDEADLINE: <2026-04-01 Wed>"),
            vec![
                (PlanningKind::Scheduled, "<2026-03-01 Sun>".to_string()),
                (PlanningKind::Deadline, "<2026-04-01 Wed>".to_string()),
            ]
        );
        assert_eq!(
            parse_planning_all("  SCHEDULED: <2026-03-01 Sun>  DEADLINE: <2026-04-01 Wed>  "),
            vec![
                (PlanningKind::Scheduled, "<2026-03-01 Sun>".to_string()),
                (PlanningKind::Deadline, "<2026-04-01 Wed>".to_string()),
            ]
        );
        assert_eq!(
            parse_planning_all("SCHEDULED: DEADLINE: <2026-04-01 Wed>"),
            vec![
                (PlanningKind::Scheduled, String::new()),
                (PlanningKind::Deadline, "<2026-04-01 Wed>".to_string()),
            ]
        );
        assert_eq!(
            parse_planning_all("SCHEDULED: x DEADLINE y"),
            vec![(PlanningKind::Scheduled, "x DEADLINE y".to_string())]
        );
        assert_eq!(
            parse_planning_all("SCHEDULED: <a> SCHEDULED: <b>"),
            vec![
                (PlanningKind::Scheduled, "<a>".to_string()),
                (PlanningKind::Scheduled, "<b>".to_string()),
            ]
        );
    }

    /// T-3 (ревью M84): first-wins по полю — дубль ключа в строке и между
    /// строками не перезаписывает первое значение.
    #[test]
    fn duplicate_planning_keywords_keep_the_first_value() {
        let document = parse_document(
            &[
                "* Task",
                "SCHEDULED: <2026-03-01 Sun> SCHEDULED: <2026-04-01 Wed>",
                "DEADLINE: <2026-05-01 Fri>",
                "DEADLINE: <2026-06-01 Mon>",
            ],
            "test.org",
            &ParseConfig::default_config(),
        );
        let planning = document.roots[0].planning.as_ref().expect("planning");
        assert_eq!(planning.scheduled.as_deref(), Some("<2026-03-01 Sun>"));
        assert_eq!(planning.deadline.as_deref(), Some("<2026-05-01 Fri>"));
    }

    /// T-359: the document model carries both dates of a merged planning line;
    /// the body stays untouched.
    #[test]
    fn merged_planning_line_sets_scheduled_and_deadline() {
        let document = parse_document(
            &[
                "* TODO Task",
                "SCHEDULED: 2019-06-01 Sat DEADLINE: <2026-12-10 Thu>",
                "the actual text",
            ],
            "test.org",
            &ParseConfig::default_config(),
        );

        let planning = document.roots[0].planning.as_ref().expect("planning");
        assert_eq!(planning.scheduled.as_deref(), Some("2019-06-01 Sat"));
        assert_eq!(planning.deadline.as_deref(), Some("<2026-12-10 Thu>"));
        assert_eq!(document.roots[0].body, "the actual text");
    }

    /// Drawers and source blocks are opaque: their content is not body text.
    #[test]
    fn drawers_and_source_blocks_are_opaque() {
        let document = parse_document(
            &[
                "* Section",
                "#+BEGIN_SRC kotlin",
                "println(\"not a headline\")",
                "#+END_SRC",
                ":LOGBOOK:",
                "- note",
                ":END:",
                "",
            ],
            "test.org",
            &ParseConfig::default_config(),
        );

        assert_eq!(document.roots[0].body, "");
        assert_eq!(document.blocks.len(), 2);
    }

    /// Comments and keyword lines are not content either.
    #[test]
    fn comments_and_keywords_are_not_part_of_the_body() {
        let document = parse_document(
            &[
                "#+TITLE: Example",
                "* Section",
                "# a comment",
                "the actual text",
            ],
            "test.org",
            &ParseConfig::default_config(),
        );

        assert_eq!(document.roots[0].body, "the actual text");
    }
}
