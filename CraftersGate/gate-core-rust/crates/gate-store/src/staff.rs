//! Persisted staff state and the audit log.
//!
//! <p>These are the three responsibilities the previous HikariCP manager had besides reports and
//! notes: `staff_data` (what a player was doing when the server stopped), `staff_logs` (the audit
//! trail the menu reads) and the cleanup that keeps it bounded. `stafflog_tokens` is created by
//! the schema and left alone until the proxy handshake needs it.</p>

use crate::rows;
use crate::{Store, StoreError};

/// One `staff_data` row.
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct PlayerState {
    pub uuid: String,
    pub staff_mode: bool,
    pub vanish_mode: bool,
    pub freeze_mode: bool,
    pub server_name: String,
}

/// One `staff_logs` row.
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct LogLine {
    pub id: i64,
    pub player_uuid: String,
    pub player_name: String,
    pub action: String,
    pub details: String,
    pub created_at: i64,
}

impl Store {
    /// Writes or replaces the persisted state of one player.
    pub async fn save_player_state(
        &self,
        uuid: &str,
        staff_mode: bool,
        vanish_mode: bool,
        freeze_mode: bool,
        server_name: &str,
    ) -> Result<(), StoreError> {
        let statement = crate::schema::staff_data_upsert(self.backend());
        sqlx::query(statement)
            .bind(uuid)
            .bind(i64::from(staff_mode))
            .bind(i64::from(vanish_mode))
            .bind(i64::from(freeze_mode))
            .bind(server_name)
            .execute(&self.pool)
            .await?;
        Ok(())
    }

    pub async fn load_player_state(&self, uuid: &str) -> Result<Option<PlayerState>, StoreError> {
        let row = sqlx::query(
            "SELECT staff_mode, vanish_mode, freeze_mode, server_name FROM staff_data WHERE uuid = ?",
        )
        .bind(uuid)
        .fetch_optional(&self.pool)
        .await?;
        Ok(row.as_ref().map(|row| {
            let (staff_mode, vanish_mode, freeze_mode, server_name) = rows::staff_state(row);
            PlayerState {
                uuid: uuid.to_owned(),
                staff_mode,
                vanish_mode,
                freeze_mode,
                server_name,
            }
        }))
    }

    /// Appends one audit line. Never blocks the caller: the satellite sends it from a worker.
    pub async fn log_action(
        &self,
        uuid: &str,
        name: &str,
        action: &str,
        details: &str,
        created_at: i64,
    ) -> Result<(), StoreError> {
        sqlx::query(
            "INSERT INTO staff_logs (player_uuid, player_name, action, details, timestamp) \
             VALUES (?, ?, ?, ?, ?)",
        )
        .bind(uuid)
        .bind(name)
        .bind(action)
        .bind(details)
        .bind(created_at)
        .execute(&self.pool)
        .await?;
        Ok(())
    }

    /// Newest first, as the logs menu prints them.
    pub async fn logs(&self, limit: i64, offset: i64) -> Result<Vec<LogLine>, StoreError> {
        let rows = sqlx::query(
            "SELECT id, player_uuid, player_name, action, details, timestamp FROM staff_logs \
             ORDER BY timestamp DESC LIMIT ? OFFSET ?",
        )
        .bind(limit.clamp(1, 512))
        .bind(offset.max(0))
        .fetch_all(&self.pool)
        .await?;
        Ok(rows
            .iter()
            .map(|row| LogLine {
                id: rows::int(row, "id"),
                player_uuid: rows::text(row, "player_uuid"),
                player_name: rows::text(row, "player_name"),
                action: rows::text(row, "action"),
                details: rows::opt_text(row, "details").unwrap_or_default(),
                created_at: rows::int(row, "timestamp"),
            })
            .collect())
    }

    /// Drops lines older than `cutoff`.
    ///
    /// @return how many rows were removed.
    pub async fn purge_logs(&self, cutoff: i64) -> Result<u64, StoreError> {
        let result = sqlx::query("DELETE FROM staff_logs WHERE timestamp < ?")
            .bind(cutoff)
            .execute(&self.pool)
            .await?;
        Ok(result.rows_affected())
    }
}

#[cfg(test)]
mod tests {
    const UUID: &str = "3f2504e0-4f89-11d3-9a0c-0305e82c3301";

    #[tokio::test]
    async fn state_is_upserted_not_duplicated() {
        let (store, path) = super::super::reports::test_store("staff-state").await;
        assert_eq!(None, store.load_player_state(UUID).await.expect("empty"));

        store
            .save_player_state(UUID, true, false, false, "lobby")
            .await
            .expect("insert");
        let first = store
            .load_player_state(UUID)
            .await
            .expect("load")
            .expect("row");
        assert!(first.staff_mode);
        assert_eq!("lobby", first.server_name);

        store
            .save_player_state(UUID, false, true, true, "survival")
            .await
            .expect("update");
        let second = store
            .load_player_state(UUID)
            .await
            .expect("load")
            .expect("row");
        assert!(!second.staff_mode);
        assert!(second.vanish_mode);
        assert!(second.freeze_mode);
        assert_eq!("survival", second.server_name);

        store.close().await;
        let _ = std::fs::remove_dir_all(path);
    }

    #[tokio::test]
    async fn logs_are_written_read_newest_first_and_purged() {
        let (store, path) = super::super::reports::test_store("staff-logs").await;
        store
            .log_action(UUID, "Alice", "ADD_NOTE", "first", 1_000)
            .await
            .expect("first");
        store
            .log_action(UUID, "Alice", "REMOVE_NOTE", "", 2_000)
            .await
            .expect("second");
        store
            .log_action(UUID, "Bob", "STAFF_MODE", "entered", 3_000)
            .await
            .expect("third");

        let all = store.logs(10, 0).await.expect("logs");
        assert_eq!(3, all.len());
        assert_eq!("STAFF_MODE", all[0].action);
        assert_eq!("REMOVE_NOTE", all[1].action);
        assert_eq!(
            "", all[1].details,
            "an empty detail is stored as an empty string"
        );
        assert_eq!("first", all[2].details);

        let page = store.logs(1, 1).await.expect("offset");
        assert_eq!(1, page.len());
        assert_eq!("REMOVE_NOTE", page[0].action);

        assert_eq!(2, store.purge_logs(2_500).await.expect("purge"));
        assert_eq!(1, store.logs(10, 0).await.expect("remaining").len());

        store.close().await;
        let _ = std::fs::remove_dir_all(path);
    }

    #[tokio::test]
    async fn the_log_page_cannot_be_asked_for_a_million_rows() {
        let (store, path) = super::super::reports::test_store("staff-log-limit").await;
        for index in 0..3 {
            store
                .log_action(UUID, "Alice", "TICK", "", 1_000 + index)
                .await
                .expect("log");
        }
        assert_eq!(3, store.logs(1_000_000, -5).await.expect("clamped").len());
        store.close().await;
        let _ = std::fs::remove_dir_all(path);
    }
}
