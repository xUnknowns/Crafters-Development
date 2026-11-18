//! Reports, notes and the records domain.
//!
//! <p>Everything that decides <em>whether</em> a record may be written, deleted or moved to
//! another status lives here. The satellite captures the command or the menu click, fills an
//! envelope and applies the effects it gets back; it never validates a category, never assigns an
//! id and never keeps a cache of its own. Persistence is `gate-store`; this module is the policy
//! and the wire shape, so both sides can be tested without a database.</p>

use crate::wire::{Arg, Effect};

/// Event kinds owned by this domain. They start at `0x0160`, after the alarm sub-range.
pub mod event {
    /// `Int(backend), Text(host), Int(port), Text(database), Text(user), Text(password),`
    /// `Int(useSsl), Text(sqlitePath)` - credentials the satellite read from `config.yml`.
    pub const STORE_CONFIG: u16 = 0x0160;
    /// `Int(now), Text(reporter), Text(reported), Text(category), Text(explanation)`.
    pub const REPORT_SUBMIT: u16 = 0x0161;
    /// `Int(page), Int(status), Text(query)` - status `-1` means every status.
    pub const REPORT_LIST: u16 = 0x0162;
    /// `Text(id)`.
    pub const REPORT_GET: u16 = 0x0163;
    /// `Text(id)`.
    pub const REPORT_REMOVE: u16 = 0x0164;
    /// `Int(now), Text(id), Text(staff)`.
    pub const REPORT_CLAIM: u16 = 0x0165;
    /// `Int(now), Text(target), Text(staff), Text(content)`.
    pub const NOTE_SUBMIT: u16 = 0x0166;
    /// `Int(page), Int(status), Text(query)`.
    pub const NOTE_LIST: u16 = 0x0167;
    /// `Text(id)`.
    pub const NOTE_GET: u16 = 0x0168;
    /// `Text(id), Text(actor), Int(admin)`.
    pub const NOTE_REMOVE: u16 = 0x0169;
    /// `Int(now), Text(id), Int(status), Text(actor), Int(admin)`.
    pub const NOTE_STATUS: u16 = 0x016a;
    /// `Int(now), Text(id), Text(actor), Int(admin)`.
    pub const NOTE_COMPLETE: u16 = 0x016b;
    /// `Text(target), Int(page)` - completed notes of one player, ten per page.
    pub const NOTE_HISTORY: u16 = 0x016c;
    /// `Text(id), Int(numeric), Text(reporter), Text(reported), Text(category),`
    /// `Text(explanation), Int(created), Int(status), Text(staff)` - one-time YAML migration.
    pub const REPORT_IMPORT: u16 = 0x016d;
    /// `Text(id), Int(numeric), Text(target), Text(staff), Text(content), Int(created),`
    /// `Int(status), Int(completed)` - one-time YAML migration.
    pub const NOTE_IMPORT: u16 = 0x016e;
    /// `Int(now), Text(uuid), Text(name), Text(action), Text(details)`.
    pub const LOG_ACTION: u16 = 0x016f;
    /// `Text(uuid)`.
    pub const STATE_LOAD: u16 = 0x0170;
    /// `Text(uuid), Int(staff), Int(vanish), Int(freeze), Text(server)`.
    pub const STATE_SAVE: u16 = 0x0171;
    /// `Int(cutoff)` - drops log lines older than the cutoff.
    pub const LOGS_PURGE: u16 = 0x0172;
    /// `Int(limit), Int(offset)`.
    pub const LOGS_LIST: u16 = 0x0173;
    /// No arguments: reports whether the pool is ready and which backend it is.
    pub const STORE_HEALTH: u16 = 0x0174;
    /// `Text(id), Text(staff), Text(actor), Int(admin)` - hands a case to another staff
    /// member, which is what `/note accept` does. Appended after `STORE_HEALTH` because the
    /// range is append-only: a running satellite must keep decoding the older kinds.
    pub const NOTE_ASSIGN: u16 = 0x0175;
}

/// Effect kinds produced by this domain. They start at `0x0140`, after the alert effect.
pub mod effect {
    /// `Int(kind), Int(page), Int(totalPages), Int(totalItems), Int(pageSize)`.
    pub const RECORDS_PAGE: u16 = 0x0140;
    /// Ten arguments, see [`super::report_entry`] and [`super::note_entry`].
    pub const RECORD_ENTRY: u16 = 0x0141;
    /// Twelve arguments, see [`super::report_info`] and [`super::note_info`].
    pub const RECORD_INFO: u16 = 0x0142;
    /// `Text(key), Text(id), Int(numeric)` - the write succeeded.
    pub const ACK: u16 = 0x0143;
    /// `Text(code), Text(detail)` - the record was rejected; the satellite maps the code.
    pub const FAILURE: u16 = 0x0144;
    /// `Int(found), Int(staff), Int(vanish), Int(freeze), Text(server)`.
    pub const PLAYER_STATE: u16 = 0x0145;
    /// `Int(id), Text(uuid), Text(name), Text(action), Text(details), Int(created)`.
    pub const LOG_ENTRY: u16 = 0x0146;
    /// `Int(ready), Int(backend), Text(detail)`.
    pub const HEALTH: u16 = 0x0147;
}

/// True for the whole records range. The router checks this before touching the staff state.
pub fn is_store_kind(kind: u16) -> bool {
    (0x0160..=0x017f).contains(&kind)
}

/// Rows the reports and notes menus show per page. Mirrors the 28 slots of `menus/*.yml`.
pub const PAGE_SIZE: i64 = 28;
/// Rows `/note info` prints per page.
pub const HISTORY_PAGE_SIZE: i64 = 10;

/// Longest player name a record accepts. Matches the Bukkit ceiling.
pub const MAX_NAME_CHARS: usize = 32;
/// Longest category name a record accepts.
pub const MAX_CATEGORY_CHARS: usize = 32;
/// Longest explanation a report accepts.
pub const MAX_EXPLANATION_CHARS: usize = 1024;
/// Longest body a note accepts.
pub const MAX_CONTENT_CHARS: usize = 1024;
/// Characters of free text a single menu row carries.
///
/// <p>A page of 28 rows must fit in `MAX_MESSAGE_BYTES`, so the list view ships a trimmed body
/// and the full one comes from the detail query. Trimming inside a UTF-8 string never splits a
/// character.</p>
pub const WIRE_TEXT_CHARS: usize = 320;

/// Which family a page or a record belongs to.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Kind {
    Report,
    Note,
}

impl Kind {
    pub fn code(self) -> i64 {
        match self {
            Self::Report => 1,
            Self::Note => 2,
        }
    }

    pub fn from_code(code: i64) -> Option<Self> {
        match code {
            1 => Some(Self::Report),
            2 => Some(Self::Note),
            _ => None,
        }
    }
}

/// Status of a report. `PENDING` and `INVESTIGATING` are the only two the menus know.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum ReportStatus {
    Pending,
    Investigating,
}

impl ReportStatus {
    pub fn code(self) -> i64 {
        match self {
            Self::Pending => 0,
            Self::Investigating => 1,
        }
    }

    pub fn from_code(code: i64) -> Option<Self> {
        match code {
            0 => Some(Self::Pending),
            1 => Some(Self::Investigating),
            _ => None,
        }
    }

    pub fn as_str(self) -> &'static str {
        match self {
            Self::Pending => "PENDING",
            Self::Investigating => "INVESTIGATING",
        }
    }
}

/// Status of a note. `Completed` is terminal: the history of a player is built from it.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum NoteStatus {
    Pending,
    InProgress,
    Completed,
}

impl NoteStatus {
    pub fn code(self) -> i64 {
        match self {
            Self::Pending => 0,
            Self::InProgress => 1,
            Self::Completed => 2,
        }
    }

    pub fn from_code(code: i64) -> Option<Self> {
        match code {
            0 => Some(Self::Pending),
            1 => Some(Self::InProgress),
            2 => Some(Self::Completed),
            _ => None,
        }
    }

    pub fn as_str(self) -> &'static str {
        match self {
            Self::Pending => "PENDING",
            Self::InProgress => "IN_PROGRESS",
            Self::Completed => "COMPLETED",
        }
    }
}

/// One report as stored. Field names follow the YAML so the migration is a straight copy.
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct Report {
    pub id: String,
    pub numeric_id: i64,
    pub reporter: String,
    pub reported: String,
    pub category: String,
    pub explanation: String,
    pub created_at: i64,
    pub status: ReportStatus,
    pub staff: String,
}

/// One note as stored.
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct Note {
    pub id: String,
    pub numeric_id: i64,
    pub target: String,
    pub staff: String,
    pub content: String,
    pub created_at: i64,
    pub status: NoteStatus,
    pub completed_at: i64,
}

/// Free-text and status filters the menus send down.
#[derive(Clone, Debug, Default, PartialEq, Eq)]
pub struct Filter {
    /// Case-insensitive substring matched against every visible field.
    pub query: String,
    /// `None` means every status.
    pub status: Option<i64>,
}

impl Filter {
    pub fn new(query: impl Into<String>, status: i64) -> Self {
        Self {
            query: query.into().trim().to_lowercase(),
            status: if status < 0 { None } else { Some(status) },
        }
    }

    fn accepts(&self, status: i64, fields: &[&str]) -> bool {
        if let Some(wanted) = self.status {
            if wanted != status {
                return false;
            }
        }
        if self.query.is_empty() {
            return true;
        }
        fields
            .iter()
            .any(|field| field.to_lowercase().contains(&self.query))
    }

    pub fn matches_report(&self, report: &Report) -> bool {
        self.accepts(
            report.status.code(),
            &[
                &report.reporter,
                &report.reported,
                &report.category,
                &report.explanation,
                &report.staff,
                &report.numeric_id.to_string(),
            ],
        )
    }

    pub fn matches_note(&self, note: &Note) -> bool {
        self.accepts(
            note.status.code(),
            &[
                &note.target,
                &note.staff,
                &note.content,
                &note.numeric_id.to_string(),
            ],
        )
    }
}

/// Why a record operation was refused. The code is stable: the satellite maps it to a key of
/// `messages.yml`, which stays untouched.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Rejection {
    EmptyTarget,
    EmptyCategory,
    EmptyContent,
    SelfReport,
    SelfNote,
    TooLong,
    InvalidId,
    NotFound,
    UnderInvestigation,
    AlreadyInvestigating,
    NoteClosed,
    NotOwner,
    BadStatus,
    StoreOffline,
}

impl Rejection {
    pub fn code(self) -> &'static str {
        match self {
            Self::EmptyTarget => "records.empty-target",
            Self::EmptyCategory => "records.empty-category",
            Self::EmptyContent => "records.empty-content",
            Self::SelfReport => "records.self-report",
            Self::SelfNote => "records.self-note",
            Self::TooLong => "records.too-long",
            Self::InvalidId => "records.invalid-id",
            Self::NotFound => "records.not-found",
            Self::UnderInvestigation => "records.under-investigation",
            Self::AlreadyInvestigating => "records.already-investigating",
            Self::NoteClosed => "records.note-closed",
            Self::NotOwner => "records.not-owner",
            Self::BadStatus => "records.bad-status",
            Self::StoreOffline => "records.store-offline",
        }
    }

    /// The failure effect for this rejection, with an optional human detail.
    pub fn effect(self, detail: impl Into<String>) -> Effect {
        failure(self.code(), detail)
    }
}

/// Accepts the canonical 36-character hyphenated form only. Ids come from `UUID.randomUUID()`,
/// so anything else is a corrupted row or a forged menu payload.
pub fn valid_id(value: &str) -> bool {
    let bytes = value.as_bytes();
    if bytes.len() != 36 {
        return false;
    }
    bytes.iter().enumerate().all(|(index, byte)| match index {
        8 | 13 | 18 | 23 => *byte == b'-',
        _ => byte.is_ascii_hexdigit(),
    })
}

/// Clamps a request to a real page. Returns `(zero_based_page, total_pages)`.
///
/// <p>An empty result still reports one page so the menu can print "1/1" instead of "0/0".</p>
pub fn clamp_page(page: i64, total_items: i64, page_size: i64) -> (i64, i64) {
    let size = page_size.max(1);
    let total = total_items.max(0);
    let pages = ((total + size - 1) / size).max(1);
    (page.clamp(0, pages - 1), pages)
}

/// Cuts `value` to at most `max` characters, appending an ellipsis when it was trimmed.
pub fn truncate(value: &str, max: usize) -> String {
    if value.chars().count() <= max {
        return value.to_owned();
    }
    let mut out: String = value.chars().take(max.saturating_sub(1)).collect();
    out.push('\u{2026}');
    out
}

fn char_len(value: &str) -> usize {
    value.chars().count()
}

/// Validates a new report. The reporter cannot report itself and no field may be blank.
pub fn validate_report(reporter: &str, reported: &str, category: &str, explanation: &str) -> Result<(), Rejection> {
    if reported.trim().is_empty() {
        return Err(Rejection::EmptyTarget);
    }
    if category.trim().is_empty() {
        return Err(Rejection::EmptyCategory);
    }
    if reporter.eq_ignore_ascii_case(reported) {
        return Err(Rejection::SelfReport);
    }
    if char_len(reported) > MAX_NAME_CHARS
        || char_len(reporter) > MAX_NAME_CHARS
        || char_len(category) > MAX_CATEGORY_CHARS
        || char_len(explanation) > MAX_EXPLANATION_CHARS
    {
        return Err(Rejection::TooLong);
    }
    Ok(())
}

/// Validates a new note.
pub fn validate_note(target: &str, staff: &str, content: &str) -> Result<(), Rejection> {
    if target.trim().is_empty() {
        return Err(Rejection::EmptyTarget);
    }
    if content.trim().is_empty() {
        return Err(Rejection::EmptyContent);
    }
    if staff.eq_ignore_ascii_case(target) {
        return Err(Rejection::SelfNote);
    }
    if char_len(target) > MAX_NAME_CHARS
        || char_len(staff) > MAX_NAME_CHARS
        || char_len(content) > MAX_CONTENT_CHARS
    {
        return Err(Rejection::TooLong);
    }
    Ok(())
}

/// Moves a report to `INVESTIGATING` and records who took it.
pub fn claim_report(report: &mut Report, staff: &str) -> Result<(), Rejection> {
    if report.status == ReportStatus::Investigating {
        return Err(Rejection::AlreadyInvestigating);
    }
    report.status = ReportStatus::Investigating;
    report.staff = staff.to_owned();
    Ok(())
}

/// A report under investigation is evidence: it cannot be deleted from the menu.
pub fn ensure_removable(report: &Report) -> Result<(), Rejection> {
    if report.status == ReportStatus::Investigating {
        return Err(Rejection::UnderInvestigation);
    }
    Ok(())
}

/// Ownership rule shared by removal and status changes: the author or an admin.
pub fn ensure_note_owner(note: &Note, actor: &str, admin: bool) -> Result<(), Rejection> {
    if admin || note.staff.eq_ignore_ascii_case(actor) {
        return Ok(());
    }
    Err(Rejection::NotOwner)
}

/// Applies an explicit status change. `COMPLETED` never reopens: the history would lose the
/// completion date that `/note info` prints.
pub fn set_note_status(note: &mut Note, next: i64, now: i64) -> Result<(), Rejection> {
    let next = NoteStatus::from_code(next).ok_or(Rejection::BadStatus)?;
    if note.status == NoteStatus::Completed || next == NoteStatus::Completed {
        return Err(Rejection::NoteClosed);
    }
    note.status = next;
    if note.completed_at == 0 {
        note.completed_at = 0;
    }
    let _ = now;
    Ok(())
}

/// Marks a note as resolved. Any open status may be completed exactly once.
pub fn complete_note(note: &mut Note, now: i64) -> Result<(), Rejection> {
    if note.status == NoteStatus::Completed {
        return Err(Rejection::NoteClosed);
    }
    note.status = NoteStatus::Completed;
    note.completed_at = if now > 0 { now } else { note.completed_at };
    Ok(())
}

/// Hands an open case to another staff member and moves it to `IN PROGRESS`.
///
/// <p>`/note accept` is a transfer, not a status change: the accepting owner leaves the case
/// and the requester takes it over, so the new author is part of the same decision. A completed
/// note is closed for good, exactly like [`set_note_status`].</p>
pub fn assign_note(note: &mut Note, staff: &str) -> Result<(), Rejection> {
    let name = truncate(staff, MAX_NAME_CHARS);
    if name.trim().is_empty() {
        return Err(Rejection::EmptyTarget);
    }
    if note.status == NoteStatus::Completed {
        return Err(Rejection::NoteClosed);
    }
    note.staff = name;
    note.status = NoteStatus::InProgress;
    Ok(())
}

/* ---------------------------------------------------------------------------------------------
 * Effects
 * ------------------------------------------------------------------------------------------- */

/// Header of a menu page.
pub fn page_effect(kind: Kind, page: i64, total_pages: i64, total_items: i64, page_size: i64) -> Effect {
    Effect::new(effect::RECORDS_PAGE)
        .with_arg(Arg::Int(kind.code()))
        .with_arg(Arg::Int(page))
        .with_arg(Arg::Int(total_pages))
        .with_arg(Arg::Int(total_items))
        .with_arg(Arg::Int(page_size))
}

/// One row of a menu page: ten arguments, well inside `MAX_ARGS`.
///
/// <p>Layout: `kind, id, numeric, primary, secondary, tertiary, body, created, status, staff`.
/// For a report `primary` is the reporter, `secondary` the reported player, `tertiary` the
/// category and `body` the trimmed explanation; for a note `primary` is the target,
/// `secondary` and `staff` the author, `tertiary` is empty and `body` the trimmed content.</p>
pub fn report_entry(report: &Report) -> Effect {
    record_entry(
        Kind::Report,
        &report.id,
        report.numeric_id,
        [
            report.reporter.clone(),
            report.reported.clone(),
            report.category.clone(),
            truncate(&report.explanation, WIRE_TEXT_CHARS),
        ],
        report.created_at,
        report.status.code(),
        &report.staff,
    )
}

pub fn note_entry(note: &Note) -> Effect {
    record_entry(
        Kind::Note,
        &note.id,
        note.numeric_id,
        [
            note.target.clone(),
            note.staff.clone(),
            String::new(),
            truncate(&note.content, WIRE_TEXT_CHARS),
        ],
        note.created_at,
        note.status.code(),
        &note.staff,
    )
}

fn record_entry(
    kind: Kind,
    id: &str,
    numeric: i64,
    fields: [String; 4],
    created: i64,
    status: i64,
    staff: &str,
) -> Effect {
    let mut effect = Effect::new(effect::RECORD_ENTRY)
        .with_arg(Arg::Int(kind.code()))
        .with_arg(Arg::Text(id.to_owned()))
        .with_arg(Arg::Int(numeric));
    for field in fields {
        effect = effect.with_arg(Arg::Text(field));
    }
    effect
        .with_arg(Arg::Int(created))
        .with_arg(Arg::Int(status))
        .with_arg(Arg::Text(staff.to_owned()))
}

/// Full record for the detail view, with the untrimmed body.
///
/// <p>Layout: `kind, found, id, numeric, created, status, completed, primary, secondary,
/// tertiary, body, staff`. `found` is 0 when the id no longer exists, which lets the menu tell
/// a stale click from a database error without a second round trip.</p>
pub fn report_info(report: &Report) -> Effect {
    record_info(
        Kind::Report,
        &report.id,
        report.numeric_id,
        report.created_at,
        report.status.code(),
        0,
        [
            report.reporter.clone(),
            report.reported.clone(),
            report.category.clone(),
            report.explanation.clone(),
            report.staff.clone(),
        ],
    )
}

pub fn note_info(note: &Note) -> Effect {
    record_info(
        Kind::Note,
        &note.id,
        note.numeric_id,
        note.created_at,
        note.status.code(),
        note.completed_at,
        [
            note.target.clone(),
            note.staff.clone(),
            note.content.clone(),
            String::new(),
            String::new(),
        ],
    )
}

/// "No record with this id" answer. `kind` and `id` let the caller tell which menu went stale.
pub fn missing_info(kind: Kind, id: &str) -> Effect {
    record_info(kind, id, 0, 0, -1, 0, Default::default())
}

fn record_info(
    kind: Kind,
    id: &str,
    numeric: i64,
    created: i64,
    status: i64,
    completed: i64,
    fields: [String; 5],
) -> Effect {
    let found = if status >= 0 { 1 } else { 0 };
    let mut effect = Effect::new(effect::RECORD_INFO)
        .with_arg(Arg::Int(kind.code()))
        .with_arg(Arg::Int(found))
        .with_arg(Arg::Text(id.to_owned()))
        .with_arg(Arg::Int(numeric))
        .with_arg(Arg::Int(created))
        .with_arg(Arg::Int(status))
        .with_arg(Arg::Int(completed));
    for field in fields {
        effect = effect.with_arg(Arg::Text(field));
    }
    effect
}

/// Write confirmation. `key` is stable (`report.created`, `note.completed`, ...).
pub fn ack(key: &str, id: &str, numeric: i64) -> Effect {
    Effect::new(effect::ACK)
        .with_arg(Arg::Text(key.to_owned()))
        .with_arg(Arg::Text(id.to_owned()))
        .with_arg(Arg::Int(numeric))
}

pub fn failure(code: &str, detail: impl Into<String>) -> Effect {
    Effect::new(effect::FAILURE)
        .with_arg(Arg::Text(code.to_owned()))
        .with_arg(Arg::Text(detail.into()))
}

/// Persisted staff state read back on login or when another server asks.
pub fn player_state(found: bool, staff: bool, vanish: bool, freeze: bool, server: &str) -> Effect {
    Effect::new(effect::PLAYER_STATE)
        .with_arg(Arg::Int(i64::from(found)))
        .with_arg(Arg::Int(i64::from(staff)))
        .with_arg(Arg::Int(i64::from(vanish)))
        .with_arg(Arg::Int(i64::from(freeze)))
        .with_arg(Arg::Text(server.to_owned()))
}

pub fn log_entry(id: i64, uuid: &str, name: &str, action: &str, details: &str, created: i64) -> Effect {
    Effect::new(effect::LOG_ENTRY)
        .with_arg(Arg::Int(id))
        .with_arg(Arg::Text(uuid.to_owned()))
        .with_arg(Arg::Text(name.to_owned()))
        .with_arg(Arg::Text(action.to_owned()))
        .with_arg(Arg::Text(details.to_owned()))
        .with_arg(Arg::Int(created))
}

pub fn health(ready: bool, backend: i64, detail: &str) -> Effect {
    Effect::new(effect::HEALTH)
        .with_arg(Arg::Int(i64::from(ready)))
        .with_arg(Arg::Int(backend))
        .with_arg(Arg::Text(detail.to_owned()))
}

/* ---------------------------------------------------------------------------------------------
 * Argument helpers. Kept here so the core reads every records envelope the same way.
 * ------------------------------------------------------------------------------------------- */

pub fn arg_text(args: &[Arg], index: usize) -> &str {
    args.get(index).and_then(Arg::as_text).unwrap_or("")
}

pub fn arg_int(args: &[Arg], index: usize) -> i64 {
    args.get(index).and_then(Arg::as_int).unwrap_or(0)
}

pub fn arg_flag(args: &[Arg], index: usize) -> bool {
    arg_int(args, index) != 0
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::wire::MAX_ARGS;

    // Effects must start after the last staff effect, so no router can mistake one for the other.
    const _: () = assert!(effect::RECORDS_PAGE > 0x0130);

    fn report() -> Report {
        Report {
            id: "3f2504e0-4f89-11d3-9a0c-0305e82c3301".to_owned(),
            numeric_id: 7,
            reporter: "Alice".to_owned(),
            reported: "Bob".to_owned(),
            category: "cheating".to_owned(),
            explanation: "x-ray in the nether".to_owned(),
            created_at: 1_700_000_000_000,
            status: ReportStatus::Pending,
            staff: "None".to_owned(),
        }
    }

    fn note() -> Note {
        Note {
            id: "3f2504e0-4f89-11d3-9a0c-0305e82c3302".to_owned(),
            numeric_id: 12,
            target: "Bob".to_owned(),
            staff: "Carol".to_owned(),
            content: "watch the base".to_owned(),
            created_at: 1_700_000_000_000,
            status: NoteStatus::Pending,
            completed_at: 0,
        }
    }

    #[test]
    fn the_records_range_never_collides_with_the_neighbours() {
        assert!(is_store_kind(event::STORE_CONFIG));
        assert!(is_store_kind(event::STORE_HEALTH));
        assert!(!is_store_kind(0x0152), "alerts must stay out");
        assert!(!is_store_kind(0x0180));
        assert!(
            !crate::staff::is_staff_kind(event::STORE_CONFIG),
            "the staff pass must not answer a records envelope"
        );
        assert!(crate::staff::is_staff_kind(0x0152), "alerts stay in the staff window");
    }

    #[test]
    fn a_report_entry_fits_the_argument_ceiling() {
        let effect = report_entry(&report());
        assert_eq!(effect::RECORD_ENTRY, effect.kind);
        assert_eq!(10, effect.args.len());
        assert!(effect.args.len() <= MAX_ARGS);
        assert_eq!(Some(1), effect.args[0].as_int());
        assert_eq!(Some("3f2504e0-4f89-11d3-9a0c-0305e82c3301"), effect.args[1].as_text());
        assert_eq!(Some(7), effect.args[2].as_int());
        assert_eq!(Some("Alice"), effect.args[3].as_text());
        assert_eq!(Some("Bob"), effect.args[4].as_text());
        assert_eq!(Some("cheating"), effect.args[5].as_text());
        assert_eq!(Some("x-ray in the nether"), effect.args[6].as_text());
        assert_eq!(Some(1_700_000_000_000), effect.args[7].as_int());
        assert_eq!(Some(0), effect.args[8].as_int());
        assert_eq!(Some("None"), effect.args[9].as_text());
    }

    #[test]
    fn a_note_entry_carries_the_target_first() {
        let effect = note_entry(&note());
        assert_eq!(Some(2), effect.args[0].as_int());
        assert_eq!(Some("Bob"), effect.args[3].as_text());
        assert_eq!(Some("Carol"), effect.args[4].as_text());
        assert_eq!(Some(""), effect.args[5].as_text(), "a note has no category");
        assert_eq!(Some("watch the base"), effect.args[6].as_text());
    }

    #[test]
    fn a_missing_record_says_so_instead_of_looking_pending() {
        let effect = missing_info(Kind::Report, "3f2504e0-4f89-11d3-9a0c-0305e82c3301");
        assert_eq!(effect::RECORD_INFO, effect.kind);
        assert_eq!(Some(0), effect.args[1].as_int(), "found must be false");
        assert_eq!(Some(-1), effect.args[5].as_int(), "no status is ever -1");
    }

    #[test]
    fn a_full_page_fits_the_message_budget() {
        let mut long = report();
        long.explanation = "e".repeat(MAX_EXPLANATION_CHARS);
        let decision = (0..PAGE_SIZE as usize).map(|_| report_entry(&long)).fold(
            crate::wire::Decision::allow(1).with_effect(page_effect(
                Kind::Report,
                0,
                1,
                PAGE_SIZE,
                PAGE_SIZE,
            )),
            |acc, effect| acc.with_effect(effect),
        );
        let bytes = decision.encode().expect("a full page must encode");
        assert!(
            bytes.len() <= crate::wire::MAX_MESSAGE_BYTES,
            "page of {} bytes exceeds the wire budget",
            bytes.len()
        );
        assert_eq!(PAGE_SIZE as usize + 1, decision.effects.len());
        assert!(decision.effects.len() <= crate::wire::MAX_EFFECTS);
    }

    #[test]
    fn pages_clamp_instead_of_going_out_of_range() {
        assert_eq!((0, 1), clamp_page(0, 0, PAGE_SIZE));
        assert_eq!((0, 1), clamp_page(5, 3, PAGE_SIZE));
        assert_eq!((0, 1), clamp_page(-4, 3, PAGE_SIZE));
        assert_eq!((1, 2), clamp_page(1, 30, PAGE_SIZE));
        assert_eq!((1, 2), clamp_page(99, 30, PAGE_SIZE));
    }

    #[test]
    fn ids_must_be_canonical_uuids() {
        assert!(valid_id("3f2504e0-4f89-11d3-9a0c-0305e82c3301"));
        assert!(!valid_id("not-a-uuid"));
        assert!(!valid_id("3f2504e04f8911d39a0c0305e82c3301"));
        assert!(!valid_id("3f2504e0-4f89-11d3-9a0c-0305e82c330"));
    }

    #[test]
    fn trimming_never_splits_a_character() {
        assert_eq!("short", truncate("short", 10));
        assert_eq!("abcd\u{2026}", truncate("abcdef", 5));
        let emoji = "🛡".repeat(40);
        let cut = truncate(&emoji, 5);
        assert_eq!(5, cut.chars().count());
        assert!(cut.ends_with('\u{2026}'));
    }

    #[test]
    fn a_report_cannot_target_its_own_author() {
        assert_eq!(Err(Rejection::SelfReport), validate_report("Bob", "bob", "cheating", "x"));
        assert_eq!(Err(Rejection::EmptyTarget), validate_report("Bob", "  ", "cheating", "x"));
        assert_eq!(Err(Rejection::EmptyCategory), validate_report("Bob", "Ann", "", "x"));
        assert_eq!(Ok(()), validate_report("Bob", "Ann", "cheating", "x"));
    }

    #[test]
    fn oversized_fields_are_rejected_not_truncated() {
        let long = "a".repeat(MAX_EXPLANATION_CHARS + 1);
        assert_eq!(Err(Rejection::TooLong), validate_report("Bob", "Ann", "cheating", &long));
        let body = "n".repeat(MAX_CONTENT_CHARS + 1);
        assert_eq!(Err(Rejection::TooLong), validate_note("Ann", "Bob", &body));
    }

    #[test]
    fn a_note_needs_a_target_and_a_body() {
        assert_eq!(Err(Rejection::EmptyTarget), validate_note(" ", "Bob", "x"));
        assert_eq!(Err(Rejection::EmptyContent), validate_note("Ann", "Bob", " "));
        assert_eq!(Err(Rejection::SelfNote), validate_note("Bob", "bob", "x"));
        assert_eq!(Ok(()), validate_note("Ann", "Bob", "x"));
    }

    #[test]
    fn claiming_a_report_twice_is_refused() {
        let mut report = report();
        assert_eq!(Ok(()), claim_report(&mut report, "Carol"));
        assert_eq!(ReportStatus::Investigating, report.status);
        assert_eq!("Carol", report.staff);
        assert_eq!(Err(Rejection::AlreadyInvestigating), claim_report(&mut report, "Dave"));
        assert_eq!("Carol", report.staff, "a second claim must not steal the case");
    }

    #[test]
    fn an_investigated_report_cannot_be_deleted() {
        let mut report = report();
        assert_eq!(Ok(()), ensure_removable(&report));
        claim_report(&mut report, "Carol").expect("claim");
        assert_eq!(Err(Rejection::UnderInvestigation), ensure_removable(&report));
    }

    #[test]
    fn only_the_author_or_an_admin_may_touch_a_note() {
        let note = note();
        assert_eq!(Ok(()), ensure_note_owner(&note, "Carol", false));
        assert_eq!(Err(Rejection::NotOwner), ensure_note_owner(&note, "Dave", false));
        assert_eq!(Ok(()), ensure_note_owner(&note, "Dave", true));
    }

    #[test]
    fn a_completed_note_is_closed_forever() {
        let mut note = note();
        assert_eq!(Ok(()), complete_note(&mut note, 1_700_000_111_000));
        assert_eq!(NoteStatus::Completed, note.status);
        assert_eq!(1_700_000_111_000, note.completed_at);
        assert_eq!(Err(Rejection::NoteClosed), complete_note(&mut note, 0));
        assert_eq!(Err(Rejection::NoteClosed), set_note_status(&mut note, 0, 0));
        assert_eq!(1_700_000_111_000, note.completed_at, "history keeps the first date");
    }

    #[test]
    fn accepting_a_case_transfers_it_and_reopens_it() {
        let mut note = note();
        assert_eq!(Ok(()), assign_note(&mut note, "Dave"));
        assert_eq!("Dave", note.staff);
        assert_eq!(NoteStatus::InProgress, note.status);
        assert_eq!(0, note.completed_at, "a transfer is not a completion");
    }

    #[test]
    fn a_transfer_needs_a_name_and_an_open_case() {
        let mut note = note();
        assert_eq!(Err(Rejection::EmptyTarget), assign_note(&mut note, "   "));
        assert_eq!("Carol", note.staff, "a refused transfer changes nothing");

        assert_eq!(Ok(()), complete_note(&mut note, 1_700_000_111_000));
        assert_eq!(Err(Rejection::NoteClosed), assign_note(&mut note, "Dave"));
        assert_eq!("Carol", note.staff);
    }

    #[test]
    fn explicit_status_changes_refuse_anything_unknown() {
        let mut note = note();
        assert_eq!(Err(Rejection::BadStatus), set_note_status(&mut note, 9, 0));
        assert_eq!(Ok(()), set_note_status(&mut note, 1, 0));
        assert_eq!(NoteStatus::InProgress, note.status);
        assert_eq!(Ok(()), set_note_status(&mut note, 0, 0));
        assert_eq!(NoteStatus::Pending, note.status);
        assert_eq!(Err(Rejection::NoteClosed), set_note_status(&mut note, 2, 0));
    }

    #[test]
    fn filters_are_case_insensitive_and_status_aware() {
        let report = report();
        assert!(Filter::new("alice", -1).matches_report(&report));
        assert!(Filter::new("X-RAY", -1).matches_report(&report));
        assert!(Filter::new("", 0).matches_report(&report));
        assert!(!Filter::new("", 1).matches_report(&report));
        assert!(!Filter::new("zoe", -1).matches_report(&report));

        let note = note();
        assert!(Filter::new("base", -1).matches_note(&note));
        assert!(Filter::new("", 2).status.is_some());
        assert!(!Filter::new("", 2).matches_note(&note));
    }

    #[test]
    fn every_rejection_has_a_distinct_code() {
        let all = [
            Rejection::EmptyTarget,
            Rejection::EmptyCategory,
            Rejection::EmptyContent,
            Rejection::SelfReport,
            Rejection::SelfNote,
            Rejection::TooLong,
            Rejection::InvalidId,
            Rejection::NotFound,
            Rejection::UnderInvestigation,
            Rejection::AlreadyInvestigating,
            Rejection::NoteClosed,
            Rejection::NotOwner,
            Rejection::BadStatus,
            Rejection::StoreOffline,
        ];
        let mut codes: Vec<&str> = all.iter().map(|rejection| rejection.code()).collect();
        codes.sort_unstable();
        codes.dedup();
        assert_eq!(all.len(), codes.len());
        assert!(codes.iter().all(|code| code.starts_with("records.")));
    }

    #[test]
    fn argument_helpers_never_panic_on_short_payloads() {
        let args = vec![Arg::Int(3), Arg::Text("hello".to_owned())];
        assert_eq!(3, arg_int(&args, 0));
        assert_eq!("hello", arg_text(&args, 1));
        assert_eq!("", arg_text(&args, 9));
        assert_eq!(0, arg_int(&args, 9));
        assert!(!arg_flag(&args, 9));
        assert!(arg_flag(&[Arg::Int(1)], 0));
    }
}
