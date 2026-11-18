//! Row decoding shared by every repository.
//!
//! <p>One pool answers for both engines, so a column can arrive as `INT`, `BIGINT`, `BOOLEAN` or
//! `TINYINT(1)` depending on which engine created the table - and `staff_data` is inherited from
//! the previous manager, which used `BOOLEAN`. These helpers widen whatever arrives instead of
//! failing the whole page because one legacy column was stored in its natural width.</p>

use gate_protocol::records::{Note, NoteStatus, Report, ReportStatus};
use sqlx::any::AnyRow;
use sqlx::Row;

/// Reads an integer column whatever width the engine used.
pub fn int(row: &AnyRow, column: &str) -> i64 {
    if let Ok(value) = row.try_get::<i64, _>(column) {
        return value;
    }
    if let Ok(value) = row.try_get::<i32, _>(column) {
        return i64::from(value);
    }
    if let Ok(value) = row.try_get::<bool, _>(column) {
        return i64::from(value);
    }
    0
}

/// Reads a text column, falling back to an empty string instead of failing the row.
pub fn text(row: &AnyRow, column: &str) -> String {
    row.try_get::<String, _>(column).unwrap_or_default()
}

/// Reads a nullable text column.
pub fn opt_text(row: &AnyRow, column: &str) -> Option<String> {
    row.try_get::<Option<String>, _>(column).unwrap_or(None)
}

pub fn report(row: &AnyRow) -> Report {
    Report {
        id: text(row, "id"),
        numeric_id: int(row, "numeric_id"),
        reporter: text(row, "reporter"),
        reported: text(row, "reported"),
        category: text(row, "category"),
        explanation: text(row, "explanation"),
        created_at: int(row, "created_at"),
        status: ReportStatus::from_code(int(row, "status")).unwrap_or(ReportStatus::Pending),
        staff: text(row, "staff"),
    }
}

pub fn note(row: &AnyRow) -> Note {
    Note {
        id: text(row, "id"),
        numeric_id: int(row, "numeric_id"),
        target: text(row, "target"),
        staff: text(row, "staff"),
        content: text(row, "content"),
        created_at: int(row, "created_at"),
        status: NoteStatus::from_code(int(row, "status")).unwrap_or(NoteStatus::Pending),
        completed_at: int(row, "completed_at"),
    }
}

/// One `staff_data` row. `uuid` is carried separately because every caller already has it.
pub fn staff_state(row: &AnyRow) -> (bool, bool, bool, String) {
    (
        int(row, "staff_mode") != 0,
        int(row, "vanish_mode") != 0,
        int(row, "freeze_mode") != 0,
        text(row, "server_name"),
    )
}

pub const REPORT_COLUMNS: &str =
    "id, numeric_id, reporter, reported, category, explanation, created_at, status, staff";
pub const NOTE_COLUMNS: &str =
    "id, numeric_id, target, staff, content, created_at, status, completed_at";
