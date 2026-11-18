//! Non-destructive YAML updater for the satellite files.
//!
//! <p>The satellite ships a default `config.yml`; the operator edits it. A new release usually
//! adds keys, and the old "delete and copy the resource again" behaviour silently destroys
//! whatever the operator wrote. This crate merges instead: it walks the packaged defaults, finds
//! every key the user file does not have yet, and inserts that key - with its leading `#` comment
//! block and its whole subtree - into the right section, leaving every other byte of the user file
//! untouched. A `.bak` copy of the previous file is written before anything is replaced.</p>
//!
//! <p>Parsing is line oriented and indentation driven on purpose. A real YAML round trip
//! (`serde_yaml`, `yaml-rust`) drops comments and reflows the document, which is exactly the
//! damage this module exists to avoid. Everything that is not a plain `key: value` line is copied
//! verbatim, so lists, anchors and multi-line strings survive.</p>

use std::fmt;
use std::fs;
use std::path::{Path, PathBuf};

/// Suffix of the copy taken before a merge that changes the file.
pub const BACKUP_SUFFIX: &str = ".bak";

/// One merge result: the merged document plus what was added to reach it.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct MergeOutcome {
    /// The merged document, using the same line ending as the input.
    pub text: String,
    /// Dotted paths of the keys that were inserted, in insertion order.
    pub added: Vec<String>,
}

impl MergeOutcome {
    /// `true` when at least one key was added.
    pub fn changed(&self) -> bool {
        !self.added.is_empty()
    }
}

/// Failures of the file-level entry point. The pure merge cannot fail.
#[derive(Debug)]
pub enum MergeError {
    Io(String),
}

impl fmt::Display for MergeError {
    fn fmt(&self, formatter: &mut fmt::Formatter<'_>) -> fmt::Result {
        match self {
            MergeError::Io(detail) => write!(formatter, "yaml merge i/o failure: {detail}"),
        }
    }
}

impl std::error::Error for MergeError {}

/// Merges `defaults` into `user`.
///
/// <p>The result is a fixed point: merging the same defaults twice adds nothing the second
/// time.</p>
pub fn merge(defaults: &str, user: &str) -> MergeOutcome {
    let line_ending = dominant_line_ending(user);
    let mut working = split_lines(user);
    let default_lines = split_lines(defaults);
    let default_doc = Document::parse(&default_lines);

    let mut added = Vec::new();
    let roots = default_doc.roots.clone();
    for root in roots {
        merge_node(
            &default_doc,
            &default_lines,
            root,
            &[],
            &mut working,
            &mut added,
        );
    }

    MergeOutcome {
        text: join_lines(&working, line_ending),
        added,
    }
}

/// Merges `defaults` into the file at `path`, backing the previous content up first.
///
/// <p>A missing file is created from the defaults. A file that already has every key is not
/// rewritten and produces no backup, so a read-only mount keeps working.</p>
pub fn merge_file(path: &Path, defaults: &str) -> Result<MergeOutcome, MergeError> {
    let existing = match fs::read_to_string(path) {
        Ok(text) => text,
        Err(error) if error.kind() == std::io::ErrorKind::NotFound => String::new(),
        Err(error) => return Err(MergeError::Io(error.to_string())),
    };

    if existing.trim().is_empty() {
        return write_atomically(path, defaults).map(|_| MergeOutcome {
            text: defaults.to_owned(),
            added: vec!["<file created>".to_owned()],
        });
    }

    let outcome = merge(defaults, &existing);
    if !outcome.changed() {
        return Ok(outcome);
    }

    backup(path, &existing)?;
    write_atomically(path, &outcome.text)?;
    Ok(outcome)
}

/// Path of the backup written next to `path`.
pub fn backup_path(path: &Path) -> PathBuf {
    let mut name = path.as_os_str().to_owned();
    name.push(BACKUP_SUFFIX);
    PathBuf::from(name)
}

fn backup(path: &Path, content: &str) -> Result<(), MergeError> {
    fs::write(backup_path(path), content).map_err(|error| MergeError::Io(error.to_string()))
}

fn write_atomically(path: &Path, content: &str) -> Result<(), MergeError> {
    if let Some(parent) = path.parent() {
        if !parent.as_os_str().is_empty() {
            fs::create_dir_all(parent).map_err(|error| MergeError::Io(error.to_string()))?;
        }
    }
    let temporary = path.with_extension("yml.gate-tmp");
    fs::write(&temporary, content).map_err(|error| MergeError::Io(error.to_string()))?;
    fs::rename(&temporary, path).map_err(|error| MergeError::Io(error.to_string()))
}

// ---------------------------------------------------------------------------------------------
// Recursive merge
// ---------------------------------------------------------------------------------------------

fn merge_node(
    default_doc: &Document,
    default_lines: &[String],
    node: usize,
    parent: &[String],
    working: &mut Vec<String>,
    added: &mut Vec<String>,
) {
    let entry = &default_doc.nodes[node];
    let mut path = parent.to_vec();
    path.push(entry.key.clone());

    let user_doc = Document::parse(working);
    match user_doc.find(&path) {
        Some(existing) => {
            let user_node = &user_doc.nodes[existing];
            // The operator may have turned a section into a scalar or the other way round.
            // Either choice is theirs to make; only a section-to-section match is descended.
            if !entry.leaf && !user_node.leaf {
                for child in entry.children.clone() {
                    merge_node(default_doc, default_lines, child, &path, working, added);
                }
            }
        }
        None => {
            let block = block_of(default_lines, entry);
            // The block is inserted inside the parent section, so the anchor is the parent path
            // and not the full path of the key being added.
            insert_block(working, parent, &block);
            added.push(path.join("."));
        }
    }
}

/// Raw lines of a default node: leading comments, the key and its whole subtree.
fn block_of(default_lines: &[String], node: &Node) -> Vec<String> {
    default_lines[node.start..=node.end].to_vec()
}

/// Inserts `block` under the user's `parent` section, re-indenting it to match the siblings.
fn insert_block(working: &mut Vec<String>, parent: &[String], block: &[String]) {
    let base_indent = block
        .iter()
        .filter(|line| !line.trim().is_empty())
        .map(|line| indent_of(line))
        .min()
        .unwrap_or(0);

    let document = Document::parse(working);
    let anchor = if parent.is_empty() {
        None
    } else {
        document.find(parent).map(|id| &document.nodes[id])
    };

    let (insert_at, shift) = match anchor {
        Some(node) => {
            let target_indent = node
                .children
                .first()
                .map(|child| document.nodes[*child].indent)
                .unwrap_or(node.indent + 2);
            (node.end + 1, target_indent as i32 - base_indent as i32)
        }
        None => {
            let at = working
                .iter()
                .rposition(|line| !line.trim().is_empty())
                .map(|index| index + 1)
                .unwrap_or(working.len());
            (at, 0)
        }
    };

    let mut adjusted: Vec<String> = block.iter().map(|line| reindent(line, shift)).collect();

    // Keep a breathing line between the previous block and the inserted one.
    let needs_gap = insert_at > 0 && !working[insert_at - 1].trim().is_empty() && parent.is_empty();
    if needs_gap {
        adjusted.insert(0, String::new());
    }

    working.splice(insert_at..insert_at, adjusted);
}

fn reindent(line: &str, shift: i32) -> String {
    if shift == 0 || line.trim().is_empty() {
        return line.to_owned();
    }
    let current = line.len() - line.trim_start_matches(' ').len();
    let target = (current as i32 + shift).max(0) as usize;
    format!("{}{}", " ".repeat(target), line.trim_start_matches(' '))
}

// ---------------------------------------------------------------------------------------------
// Line oriented document model
// ---------------------------------------------------------------------------------------------

#[derive(Debug, Clone)]
struct Node {
    key: String,
    indent: usize,
    /// First line of the node, including the `#` block that documents it.
    start: usize,
    /// The `key:` line itself.
    line: usize,
    /// Last line that belongs to the node, children included.
    end: usize,
    leaf: bool,
    children: Vec<usize>,
}

#[derive(Debug, Clone, Default)]
struct Document {
    nodes: Vec<Node>,
    roots: Vec<usize>,
}

impl Document {
    fn parse(lines: &[String]) -> Document {
        let mut document = Document::default();
        let mut stack: Vec<usize> = Vec::new();

        for (index, line) in lines.iter().enumerate() {
            if !is_key_line(line) {
                continue;
            }
            let indent = indent_of(line);
            let key = key_of(line).unwrap_or_default();
            // The block of the key that opens here starts at its own comment header, so a
            // previous node must stop before that header rather than before the key line.
            let mut start = comment_block_start(lines, index);
            // A comment run that reaches line 0 above the very first key is the file header, not
            // documentation of that key. Copying it along with a late insertion would duplicate
            // it in the middle of the file.
            if document.nodes.is_empty() && start == 0 {
                start = index;
            }

            while let Some(top) = stack.last().copied() {
                if document.nodes[top].indent >= indent {
                    document.nodes[top].end = previous_content(lines, start);
                    stack.pop();
                } else {
                    break;
                }
            }

            let parent = stack.last().copied();

            document.nodes.push(Node {
                key,
                indent,
                start,
                line: index,
                end: index,
                leaf: is_leaf(line),
                children: Vec::new(),
            });
            let id = document.nodes.len() - 1;

            match parent {
                Some(parent_id) => document.nodes[parent_id].children.push(id),
                None => document.roots.push(id),
            }
            stack.push(id);
        }

        let last = previous_content(lines, lines.len());
        while let Some(top) = stack.pop() {
            document.nodes[top].end = last.max(document.nodes[top].line);
        }

        document
    }

    fn find(&self, path: &[String]) -> Option<usize> {
        let mut current: Option<usize> = None;
        for (depth, segment) in path.iter().enumerate() {
            let candidates: &[usize] = match current {
                Some(id) => &self.nodes[id].children,
                None => &self.roots,
            };
            let next = candidates
                .iter()
                .copied()
                .find(|id| self.nodes[*id].key == *segment)?;
            current = Some(next);
            if depth + 1 == path.len() {
                return current;
            }
        }
        current
    }
}

fn previous_content(lines: &[String], before: usize) -> usize {
    let mut cursor = before.min(lines.len());
    while cursor > 0 {
        cursor -= 1;
        if !lines[cursor].trim().is_empty() {
            return cursor;
        }
    }
    0
}

/// Walks up over the contiguous `#` lines that document a key.
fn comment_block_start(lines: &[String], key_line: usize) -> usize {
    let mut start = key_line;
    while start > 0 {
        let previous = lines[start - 1].trim();
        if previous.starts_with('#') && !previous.starts_with("#!") {
            start -= 1;
        } else {
            break;
        }
    }
    start
}

fn indent_of(line: &str) -> usize {
    line.len() - line.trim_start_matches(' ').len()
}

fn is_key_line(line: &str) -> bool {
    let trimmed = line.trim_start();
    if trimmed.is_empty()
        || trimmed.starts_with('#')
        || trimmed.starts_with('-')
        || trimmed.starts_with('%')
        || trimmed.starts_with("---")
        || trimmed.starts_with("...")
    {
        return false;
    }
    find_separator(trimmed).is_some()
}

fn key_of(line: &str) -> Option<String> {
    let trimmed = line.trim_start();
    let separator = find_separator(trimmed)?;
    let raw = trimmed[..separator].trim();
    Some(raw.trim_matches(|c| c == '"' || c == '\'').to_owned())
}

/// `true` when the key carries a scalar instead of opening a section.
fn is_leaf(line: &str) -> bool {
    let trimmed = line.trim_start();
    let Some(separator) = find_separator(trimmed) else {
        return false;
    };
    let rest = trimmed[separator + 1..].trim();
    !rest.is_empty() && !rest.starts_with('#')
}

/// Index of the `:` that separates key from value, ignoring quoted text.
fn find_separator(text: &str) -> Option<usize> {
    let mut quote: Option<char> = None;
    for (index, character) in text.char_indices() {
        match character {
            '"' | '\'' if quote.is_none() => quote = Some(character),
            '"' | '\'' if quote == Some(character) => quote = None,
            ':' if quote.is_none() => return Some(index),
            _ => {}
        }
    }
    None
}

// ---------------------------------------------------------------------------------------------
// Line endings
// ---------------------------------------------------------------------------------------------

fn dominant_line_ending(text: &str) -> &'static str {
    if text.contains("\r\n") {
        "\r\n"
    } else {
        "\n"
    }
}

fn split_lines(text: &str) -> Vec<String> {
    text.replace("\r\n", "\n")
        .split('\n')
        .map(str::to_owned)
        .collect()
}

fn join_lines(lines: &[String], ending: &str) -> String {
    let joined = lines.join("\n");
    if ending == "\n" {
        joined
    } else {
        joined.replace('\n', ending)
    }
}

#[cfg(test)]
mod tests;
