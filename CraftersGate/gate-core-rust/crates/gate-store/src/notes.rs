//! Notes repository.
//!
//! <p>A note is a case: it starts `PENDING`, a staff member takes it (`IN_PROGRESS`) and it ends
//! `COMPLETED` exactly once. `/note info` reads the completed ones of a player from here, so the
//! completion date is part of the row and never recomputed.</p>

use gate_protocol::records::{clamp_page, Filter, Note, NoteStatus, PAGE_SIZE};
use uuid::Uuid;

use crate::rows::{self, NOTE_COLUMNS};
use crate::{Page, Store, StoreError};

/// What the satellite sends on `/note add`.
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct NewNote {
    pub target: String,
    pub staff: String,
    pub content: String,
    pub created_at: i64,
}

impl Store {
    pub async fn count_notes(&self) -> Result<i64, StoreError> {
        let total: i64 = sqlx::query_scalar("SELECT COUNT(*) FROM notes")
            .fetch_one(&self.pool)
            .await?;
        Ok(total)
    }

    pub async fn publish_note(&self, draft: &NewNote) -> Result<Note, StoreError> {
        let note = Note {
            id: Uuid::new_v4().to_string(),
            numeric_id: self.next_numeric("notes").await?,
            target: draft.target.clone(),
            staff: draft.staff.clone(),
            content: draft.content.clone(),
            created_at: draft.created_at,
            status: NoteStatus::Pending,
            completed_at: 0,
        };
        sqlx::query(
            "INSERT INTO notes (id, numeric_id, target, staff, content, created_at, status, \
             completed_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
        )
        .bind(&note.id)
        .bind(note.numeric_id)
        .bind(&note.target)
        .bind(&note.staff)
        .bind(&note.content)
        .bind(note.created_at)
        .bind(note.status.code())
        .bind(note.completed_at)
        .execute(&self.pool)
        .await?;
        Ok(note)
    }

    /// Copies one note from `notes.yml`. Repeating the import is harmless.
    pub async fn import_note(&self, note: &Note) -> Result<bool, StoreError> {
        let verb = if self.backend() == crate::Backend::MySql {
            "INSERT IGNORE"
        } else {
            "INSERT OR IGNORE"
        };
        let statement = format!(
            "{verb} INTO notes (id, numeric_id, target, staff, content, created_at, status, \
             completed_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?)"
        );
        let result = sqlx::query(&statement)
            .bind(&note.id)
            .bind(note.numeric_id)
            .bind(&note.target)
            .bind(&note.staff)
            .bind(&note.content)
            .bind(note.created_at)
            .bind(note.status.code())
            .bind(note.completed_at)
            .execute(&self.pool)
            .await?;
        self.raise_numeric("notes", note.numeric_id).await?;
        Ok(result.rows_affected() > 0)
    }

    pub async fn all_notes(&self) -> Result<Vec<Note>, StoreError> {
        let statement = format!("SELECT {NOTE_COLUMNS} FROM notes ORDER BY created_at DESC, numeric_id DESC");
        let rows = sqlx::query(&statement).fetch_all(&self.pool).await?;
        Ok(rows.iter().map(rows::note).collect())
    }

    pub async fn page_notes(&self, filter: &Filter, page: i64) -> Result<Page<Note>, StoreError> {
        self.page_notes_with(filter, page, PAGE_SIZE).await
    }

    /// Same paging with an explicit size; `/note info` prints ten rows per page.
    pub async fn page_notes_with(&self, filter: &Filter, page: i64, page_size: i64) -> Result<Page<Note>, StoreError> {
        let matched: Vec<Note> = self
            .all_notes()
            .await?
            .into_iter()
            .filter(|note| filter.matches_note(note))
            .collect();
        let total_items = matched.len() as i64;
        let (page, total_pages) = clamp_page(page, total_items, page_size);
        let start = (page * page_size.max(1)) as usize;
        let items = matched
            .into_iter()
            .skip(start)
            .take(page_size.max(1) as usize)
            .collect();
        Ok(Page {
            items,
            page,
            total_pages,
            total_items,
            page_size,
        })
    }

    /// Completed notes of one player, newest completion first. The comparison is done in Rust so
    /// `Bob` never matches `Bobby`, which `LIKE` would.
    pub async fn completed_notes_for_target(&self, target: &str) -> Result<Vec<Note>, StoreError> {
        let mut notes: Vec<Note> = self
            .all_notes()
            .await?
            .into_iter()
            .filter(|note| {
                note.status == NoteStatus::Completed && note.target.eq_ignore_ascii_case(target.trim())
            })
            .collect();
        notes.sort_by(|left, right| {
            let left_key = if left.completed_at > 0 { left.completed_at } else { left.created_at };
            let right_key = if right.completed_at > 0 { right.completed_at } else { right.created_at };
            right_key.cmp(&left_key)
        });
        Ok(notes)
    }

    pub async fn find_note(&self, id: &str) -> Result<Option<Note>, StoreError> {
        let statement = format!("SELECT {NOTE_COLUMNS} FROM notes WHERE id = ?");
        let row = sqlx::query(&statement).bind(id).fetch_optional(&self.pool).await?;
        Ok(row.as_ref().map(rows::note))
    }

    pub async fn store_note(&self, note: &Note) -> Result<(), StoreError> {
        let result = sqlx::query(
            "UPDATE notes SET status = ?, staff = ?, completed_at = ?, content = ? WHERE id = ?",
        )
        .bind(note.status.code())
        .bind(&note.staff)
        .bind(note.completed_at)
        .bind(&note.content)
        .bind(&note.id)
        .execute(&self.pool)
        .await?;
        if result.rows_affected() == 0 {
            return Err(StoreError::NotFound);
        }
        Ok(())
    }

    pub async fn delete_note(&self, id: &str) -> Result<bool, StoreError> {
        let result = sqlx::query("DELETE FROM notes WHERE id = ?")
            .bind(id)
            .execute(&self.pool)
            .await?;
        Ok(result.rows_affected() > 0)
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn draft(target: &str) -> NewNote {
        NewNote {
            target: target.to_owned(),
            staff: "Carol".to_owned(),
            content: "watch the base".to_owned(),
            created_at: 1_700_000_000_000,
        }
    }

    #[tokio::test]
    async fn notes_use_their_own_counter() {
        let (store, path) = super::super::reports::test_store("notes-seq").await;
        assert_eq!(0, store.count_notes().await.expect("count"));
        let first = store.publish_note(&draft("Bob")).await.expect("first");
        let second = store.publish_note(&draft("Eve")).await.expect("second");
        assert_eq!(1, first.numeric_id);
        assert_eq!(2, second.numeric_id);
        assert_eq!(NoteStatus::Pending, first.status);
        assert_eq!(0, first.completed_at);
        assert_eq!(0, store.count_reports().await.expect("reports untouched"));
        store.close().await;
        let _ = std::fs::remove_dir_all(path);
    }

    #[tokio::test]
    async fn completing_a_note_keeps_the_date_and_closes_it() {
        let (store, path) = super::super::reports::test_store("notes-complete").await;
        let mut note = store.publish_note(&draft("Bob")).await.expect("publish");
        note.status = NoteStatus::Completed;
        note.completed_at = 1_700_000_500_000;
        store.store_note(&note).await.expect("store");

        let reloaded = store.find_note(&note.id).await.expect("find").expect("row");
        assert_eq!(NoteStatus::Completed, reloaded.status);
        assert_eq!(1_700_000_500_000, reloaded.completed_at);
        store.close().await;
        let _ = std::fs::remove_dir_all(path);
    }

    #[tokio::test]
    async fn history_only_lists_completed_notes_of_that_player() {
        let (store, path) = super::super::reports::test_store("notes-history").await;
        let open = store.publish_note(&draft("Bob")).await.expect("open");
        let mut done = store.publish_note(&draft("bob")).await.expect("done");
        done.status = NoteStatus::Completed;
        done.completed_at = 2_000;
        store.store_note(&done).await.expect("store");
        let mut other = store.publish_note(&draft("Bobby")).await.expect("other");
        other.status = NoteStatus::Completed;
        other.completed_at = 3_000;
        store.store_note(&other).await.expect("store");

        let history = store.completed_notes_for_target("Bob").await.expect("history");
        assert_eq!(1, history.len(), "Bobby is another player");
        assert_eq!(done.id, history[0].id);

        let open_history = store.completed_notes_for_target("Eve").await.expect("empty");
        assert!(open_history.is_empty());
        let _ = open;
        store.close().await;
        let _ = std::fs::remove_dir_all(path);
    }

    #[tokio::test]
    async fn history_is_newest_completion_first_and_pages_by_ten() {
        let (store, path) = super::super::reports::test_store("notes-paging").await;
        for index in 0..12 {
            let mut note = store.publish_note(&draft("Bob")).await.expect("publish");
            note.status = NoteStatus::Completed;
            note.completed_at = 1_000 + index;
            store.store_note(&note).await.expect("store");
        }
        let history = store.completed_notes_for_target("Bob").await.expect("history");
        assert_eq!(12, history.len());
        assert_eq!(1_011, history[0].completed_at, "newest completion first");

        let page = store
            .page_notes_with(&Filter::new("", 2), 0, 10)
            .await
            .expect("page");
        assert_eq!(10, page.items.len());
        assert_eq!(2, page.total_pages);

        store.close().await;
        let _ = std::fs::remove_dir_all(path);
    }

    #[tokio::test]
    async fn importing_notes_is_idempotent() {
        let (store, path) = super::super::reports::test_store("notes-import").await;
        let imported = Note {
            id: "3f2504e0-4f89-11d3-9a0c-0305e82c3309".to_owned(),
            numeric_id: 4,
            target: "Bob".to_owned(),
            staff: "Carol".to_owned(),
            content: "from yaml".to_owned(),
            created_at: 1_500,
            status: NoteStatus::Completed,
            completed_at: 1_600,
        };
        assert!(store.import_note(&imported).await.expect("first"));
        assert!(!store.import_note(&imported).await.expect("second"));
        let next = store.publish_note(&draft("Eve")).await.expect("next");
        assert_eq!(5, next.numeric_id);
        store.close().await;
        let _ = std::fs::remove_dir_all(path);
    }

    #[tokio::test]
    async fn deleting_a_note_reports_whether_it_existed() {
        let (store, path) = super::super::reports::test_store("notes-delete").await;
        let note = store.publish_note(&draft("Bob")).await.expect("publish");
        assert!(store.delete_note(&note.id).await.expect("delete"));
        assert!(!store.delete_note(&note.id).await.expect("delete twice"));
        store.close().await;
        let _ = std::fs::remove_dir_all(path);
    }
}
