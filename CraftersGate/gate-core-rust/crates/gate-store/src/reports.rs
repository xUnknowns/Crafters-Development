//! Reports repository.
//!
//! <p>Ids and ordering are decided here, not in the satellite: `numeric_id` comes from the
//! counter, the UUID from the core, and every listing is newest first so the menu is stable
//! across servers.</p>

use gate_protocol::records::{clamp_page, Filter, Report, ReportStatus, PAGE_SIZE};
use uuid::Uuid;

use crate::rows::{self, REPORT_COLUMNS};
use crate::{Page, Store, StoreError};

/// What the satellite sends when a player reports someone.
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct NewReport {
    pub reporter: String,
    pub reported: String,
    pub category: String,
    pub explanation: String,
    pub created_at: i64,
}

impl Store {
    pub async fn count_reports(&self) -> Result<i64, StoreError> {
        let total: i64 = sqlx::query_scalar("SELECT COUNT(*) FROM reports")
            .fetch_one(&self.pool)
            .await?;
        Ok(total)
    }

    /// Inserts a report and returns the stored row, numeric id included.
    pub async fn publish_report(&self, draft: &NewReport) -> Result<Report, StoreError> {
        let report = Report {
            id: Uuid::new_v4().to_string(),
            numeric_id: self.next_numeric("reports").await?,
            reporter: draft.reporter.clone(),
            reported: draft.reported.clone(),
            category: draft.category.clone(),
            explanation: draft.explanation.clone(),
            created_at: draft.created_at,
            status: ReportStatus::Pending,
            staff: "None".to_owned(),
        };
        sqlx::query(
            "INSERT INTO reports (id, numeric_id, reporter, reported, category, explanation, \
             created_at, status, staff) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
        )
        .bind(&report.id)
        .bind(report.numeric_id)
        .bind(&report.reporter)
        .bind(&report.reported)
        .bind(&report.category)
        .bind(&report.explanation)
        .bind(report.created_at)
        .bind(report.status.code())
        .bind(&report.staff)
        .execute(&self.pool)
        .await?;
        Ok(report)
    }

    /// Copies one report from `features.reports.yml`. Repeating the import is harmless: the
    /// primary key makes it a no-op and the counter is raised to the highest imported id.
    ///
    /// @return true when the row was actually inserted.
    pub async fn import_report(&self, report: &Report) -> Result<bool, StoreError> {
        let verb = if self.backend() == crate::Backend::MySql {
            "INSERT IGNORE"
        } else {
            "INSERT OR IGNORE"
        };
        let statement = format!(
            "{verb} INTO reports (id, numeric_id, reporter, reported, category, explanation, \
             created_at, status, staff) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)"
        );
        let result = sqlx::query(&statement)
            .bind(&report.id)
            .bind(report.numeric_id)
            .bind(&report.reporter)
            .bind(&report.reported)
            .bind(&report.category)
            .bind(&report.explanation)
            .bind(report.created_at)
            .bind(report.status.code())
            .bind(&report.staff)
            .execute(&self.pool)
            .await?;
        self.raise_numeric("reports", report.numeric_id).await?;
        Ok(result.rows_affected() > 0)
    }

    /// Newest first. The menus reverse the in-memory list, so the order is part of the contract.
    pub async fn all_reports(&self) -> Result<Vec<Report>, StoreError> {
        let statement = format!("SELECT {REPORT_COLUMNS} FROM reports ORDER BY created_at DESC, numeric_id DESC");
        let rows = sqlx::query(&statement).fetch_all(&self.pool).await?;
        Ok(rows.iter().map(rows::report).collect())
    }

    /// One menu page after the filter runs. Filtering in Rust keeps `Filter` behaviour identical
    /// on both engines (SQLite `LIKE` is case-insensitive only for ASCII).
    pub async fn page_reports(&self, filter: &Filter, page: i64) -> Result<Page<Report>, StoreError> {
        let matched: Vec<Report> = self
            .all_reports()
            .await?
            .into_iter()
            .filter(|report| filter.matches_report(report))
            .collect();
        let total_items = matched.len() as i64;
        let (page, total_pages) = clamp_page(page, total_items, PAGE_SIZE);
        let start = (page * PAGE_SIZE) as usize;
        let items = matched
            .into_iter()
            .skip(start)
            .take(PAGE_SIZE as usize)
            .collect();
        Ok(Page {
            items,
            page,
            total_pages,
            total_items,
            page_size: PAGE_SIZE,
        })
    }

    pub async fn find_report(&self, id: &str) -> Result<Option<Report>, StoreError> {
        let statement = format!("SELECT {REPORT_COLUMNS} FROM reports WHERE id = ?");
        let row = sqlx::query(&statement).bind(id).fetch_optional(&self.pool).await?;
        Ok(row.as_ref().map(rows::report))
    }

    /// Persists a status or staff change. Returns `NotFound` when the row vanished meanwhile.
    pub async fn store_report(&self, report: &Report) -> Result<(), StoreError> {
        let result = sqlx::query("UPDATE reports SET status = ?, staff = ? WHERE id = ?")
            .bind(report.status.code())
            .bind(&report.staff)
            .bind(&report.id)
            .execute(&self.pool)
            .await?;
        if result.rows_affected() == 0 {
            return Err(StoreError::NotFound);
        }
        Ok(())
    }

    /// @return true when a row was removed, false when it was already gone.
    pub async fn delete_report(&self, id: &str) -> Result<bool, StoreError> {
        let result = sqlx::query("DELETE FROM reports WHERE id = ?")
            .bind(id)
            .execute(&self.pool)
            .await?;
        Ok(result.rows_affected() > 0)
    }
}

/// Shared by every repository that needs a temporary database.
#[cfg(test)]
pub(crate) async fn test_store(name: &str) -> (Store, std::path::PathBuf) {
    let directory = std::env::temp_dir().join(format!(
        "gate-store-{name}-{}-{:?}",
        std::process::id(),
        std::thread::current().id()
    ));
    let _ = std::fs::remove_dir_all(&directory);
    let config = crate::sqlite_config(directory.join("test.db"));
    let store = Store::connect(&config).await.expect("connect");
    store.migrate().await.expect("migrate");
    (store, directory)
}

#[cfg(test)]
mod tests {
    use super::*;

    fn draft(reported: &str) -> NewReport {
        NewReport {
            reporter: "Alice".to_owned(),
            reported: reported.to_owned(),
            category: "cheating".to_owned(),
            explanation: "x-ray".to_owned(),
            created_at: 1_700_000_000_000,
        }
    }

    #[tokio::test]
    async fn publishing_assigns_sequential_ids() {
        let (store, path) = test_store("reports-seq").await;
        let first = store.publish_report(&draft("Bob")).await.expect("first");
        let second = store.publish_report(&draft("Eve")).await.expect("second");
        assert_eq!(1, first.numeric_id);
        assert_eq!(2, second.numeric_id);
        assert_ne!(first.id, second.id);
        assert_eq!(ReportStatus::Pending, first.status);
        assert_eq!("None", first.staff);
        assert_eq!(2, store.count_reports().await.expect("count"));
        store.close().await;
        let _ = std::fs::remove_dir_all(path);
    }

    #[tokio::test]
    async fn listing_is_newest_first_and_filters_apply() {
        let (store, path) = test_store("reports-list").await;
        let mut older = draft("Bob");
        older.created_at = 1_000;
        let mut newer = draft("Eve");
        newer.created_at = 2_000;
        store.publish_report(&older).await.expect("older");
        store.publish_report(&newer).await.expect("newer");

        let all = store.all_reports().await.expect("all");
        assert_eq!("Eve", all[0].reported);
        assert_eq!("Bob", all[1].reported);

        let page = store.page_reports(&Filter::new("bob", -1), 0).await.expect("page");
        assert_eq!(1, page.total_items);
        assert_eq!(1, page.total_pages);
        assert_eq!("Bob", page.items[0].reported);

        let empty = store.page_reports(&Filter::new("", 1), 0).await.expect("page");
        assert_eq!(0, empty.total_items, "no report is investigating yet");
        assert_eq!(1, empty.total_pages, "an empty page still reports 1/1");

        store.close().await;
        let _ = std::fs::remove_dir_all(path);
    }

    #[tokio::test]
    async fn a_page_holds_twenty_eight_rows_and_clamps_the_index() {
        let (store, path) = test_store("reports-page").await;
        for index in 0..30 {
            let mut entry = draft("Bob");
            entry.created_at = 1_000 + index;
            store.publish_report(&entry).await.expect("publish");
        }
        let first = store.page_reports(&Filter::default(), 0).await.expect("page 0");
        assert_eq!(28, first.items.len());
        assert_eq!(2, first.total_pages);
        assert_eq!(30, first.total_items);

        let second = store.page_reports(&Filter::default(), 1).await.expect("page 1");
        assert_eq!(2, second.items.len());

        let beyond = store.page_reports(&Filter::default(), 9).await.expect("clamped");
        assert_eq!(1, beyond.page, "an out-of-range request lands on the last page");

        store.close().await;
        let _ = std::fs::remove_dir_all(path);
    }

    #[tokio::test]
    async fn status_and_staff_changes_persist() {
        let (store, path) = test_store("reports-store").await;
        let mut report = store.publish_report(&draft("Bob")).await.expect("publish");
        report.status = ReportStatus::Investigating;
        report.staff = "Carol".to_owned();
        store.store_report(&report).await.expect("store");

        let reloaded = store.find_report(&report.id).await.expect("find").expect("row");
        assert_eq!(ReportStatus::Investigating, reloaded.status);
        assert_eq!("Carol", reloaded.staff);

        report.id = "00000000-0000-0000-0000-000000000000".to_owned();
        assert!(matches!(
            store.store_report(&report).await,
            Err(StoreError::NotFound)
        ));
        store.close().await;
        let _ = std::fs::remove_dir_all(path);
    }

    #[tokio::test]
    async fn deleting_is_reported_honestly() {
        let (store, path) = test_store("reports-delete").await;
        let report = store.publish_report(&draft("Bob")).await.expect("publish");
        assert!(store.delete_report(&report.id).await.expect("delete"));
        assert!(!store.delete_report(&report.id).await.expect("delete twice"));
        assert_eq!(None, store.find_report(&report.id).await.expect("find"));
        store.close().await;
        let _ = std::fs::remove_dir_all(path);
    }

    #[tokio::test]
    async fn importing_is_idempotent_and_raises_the_counter() {
        let (store, path) = test_store("reports-import").await;
        let imported = Report {
            id: "3f2504e0-4f89-11d3-9a0c-0305e82c3301".to_owned(),
            numeric_id: 9,
            reporter: "Alice".to_owned(),
            reported: "Bob".to_owned(),
            category: "cheating".to_owned(),
            explanation: "from yaml".to_owned(),
            created_at: 1_500,
            status: ReportStatus::Investigating,
            staff: "Carol".to_owned(),
        };
        assert!(store.import_report(&imported).await.expect("first"));
        assert!(!store.import_report(&imported).await.expect("second"));

        let next = store.publish_report(&draft("Eve")).await.expect("next");
        assert_eq!(
            10, next.numeric_id,
            "the counter jumps past the imported id"
        );
        assert_eq!(2, store.count_reports().await.expect("count"));
        store.close().await;
        let _ = std::fs::remove_dir_all(path);
    }
}
