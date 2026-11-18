//! Envelope to database to effects.
//!
//! <p>Keeping the routing here (instead of inside the JNI layer) means the whole records domain
//! can be exercised by tests that never touch `gate-native`. The JNI layer only decides
//! <em>how</em> to wait for the future; what the operation does is this file.</p>

use gate_protocol::records::{
    self, ack, arg_int, arg_text, assign_note, claim_report, clamp_page, complete_note,
    ensure_note_owner, ensure_removable, log_entry, missing_info, note_entry, note_info,
    page_effect, player_state, report_entry, report_info, set_note_status, valid_id, Filter, Kind,
    NoteStatus, Rejection, HISTORY_PAGE_SIZE,
};
use gate_protocol::wire::{Decision, Effect, Envelope};

use crate::notes::NewNote;
use crate::reports::NewReport;
use crate::{Store, StoreError};

/// Runs one records envelope. The caller must have checked [`records::is_store_kind`] first.
pub async fn handle(store: &Store, envelope: &Envelope) -> Decision {
    let seq = envelope.seq;
    let args = &envelope.args;
    let kind = envelope.kind;

    match kind {
        records::event::REPORT_SUBMIT => {
            let now = arg_int(args, 0);
            let reporter = arg_text(args, 1);
            let reported = arg_text(args, 2);
            let category = arg_text(args, 3);
            let explanation = arg_text(args, 4);
            if let Err(rejection) = records::validate_report(reporter, reported, category, explanation) {
                return refused(seq, rejection, "");
            }
            let draft = NewReport {
                reporter: reporter.to_owned(),
                reported: reported.to_owned(),
                category: category.to_owned(),
                explanation: explanation.to_owned(),
                created_at: now,
            };
            match store.publish_report(&draft).await {
                Ok(report) => accepted(seq, vec![ack("report.created", &report.id, report.numeric_id)]),
                Err(error) => failed(seq, error),
            }
        }

        records::event::REPORT_LIST => {
            let page = arg_int(args, 0);
            let filter = Filter::new(arg_text(args, 2), arg_int(args, 1));
            match store.page_reports(&filter, page).await {
                Ok(page) => {
                    let mut effects = vec![page_effect(
                        Kind::Report,
                        page.page,
                        page.total_pages,
                        page.total_items,
                        page.page_size,
                    )];
                    effects.extend(page.items.iter().map(report_entry));
                    accepted(seq, effects)
                }
                Err(error) => failed(seq, error),
            }
        }

        records::event::REPORT_GET => {
            let id = arg_text(args, 0);
            if !valid_id(id) {
                return refused(seq, Rejection::InvalidId, id);
            }
            match store.find_report(id).await {
                Ok(Some(report)) => accepted(seq, vec![report_info(&report)]),
                Ok(None) => accepted(seq, vec![missing_info(Kind::Report, id)]),
                Err(error) => failed(seq, error),
            }
        }

        records::event::REPORT_REMOVE => {
            let id = arg_text(args, 0);
            if !valid_id(id) {
                return refused(seq, Rejection::InvalidId, id);
            }
            match store.find_report(id).await {
                Ok(None) => refused(seq, Rejection::NotFound, id),
                Ok(Some(report)) => {
                    if let Err(rejection) = ensure_removable(&report) {
                        return refused(seq, rejection, report.staff.as_str());
                    }
                    match store.delete_report(id).await {
                        Ok(true) => accepted(seq, vec![ack("report.deleted", &report.id, report.numeric_id)]),
                        Ok(false) => refused(seq, Rejection::NotFound, id),
                        Err(error) => failed(seq, error),
                    }
                }
                Err(error) => failed(seq, error),
            }
        }

        records::event::REPORT_CLAIM => {
            let id = arg_text(args, 1);
            let staff = arg_text(args, 2);
            if !valid_id(id) {
                return refused(seq, Rejection::InvalidId, id);
            }
            match store.find_report(id).await {
                Ok(None) => refused(seq, Rejection::NotFound, id),
                Ok(Some(mut report)) => {
                    if let Err(rejection) = claim_report(&mut report, staff) {
                        return refused(seq, rejection, report.staff.as_str());
                    }
                    match store.store_report(&report).await {
                        Ok(()) => accepted(seq, vec![ack("report.claimed", &report.id, report.numeric_id)]),
                        Err(error) => failed(seq, error),
                    }
                }
                Err(error) => failed(seq, error),
            }
        }

        records::event::NOTE_SUBMIT => {
            let now = arg_int(args, 0);
            let target = arg_text(args, 1);
            let staff = arg_text(args, 2);
            let content = arg_text(args, 3);
            if let Err(rejection) = records::validate_note(target, staff, content) {
                return refused(seq, rejection, "");
            }
            let draft = NewNote {
                target: target.to_owned(),
                staff: staff.to_owned(),
                content: content.to_owned(),
                created_at: now,
            };
            match store.publish_note(&draft).await {
                Ok(note) => accepted(seq, vec![ack("note.created", &note.id, note.numeric_id)]),
                Err(error) => failed(seq, error),
            }
        }

        records::event::NOTE_LIST => {
            let page = arg_int(args, 0);
            let filter = Filter::new(arg_text(args, 2), arg_int(args, 1));
            match store.page_notes(&filter, page).await {
                Ok(page) => {
                    let mut effects = vec![page_effect(
                        Kind::Note,
                        page.page,
                        page.total_pages,
                        page.total_items,
                        page.page_size,
                    )];
                    effects.extend(page.items.iter().map(note_entry));
                    accepted(seq, effects)
                }
                Err(error) => failed(seq, error),
            }
        }

        records::event::NOTE_GET => {
            let id = arg_text(args, 0);
            if !valid_id(id) {
                return refused(seq, Rejection::InvalidId, id);
            }
            match store.find_note(id).await {
                Ok(Some(note)) => accepted(seq, vec![note_info(&note)]),
                Ok(None) => accepted(seq, vec![missing_info(Kind::Note, id)]),
                Err(error) => failed(seq, error),
            }
        }

        records::event::NOTE_REMOVE => {
            let id = arg_text(args, 0);
            let actor = arg_text(args, 1);
            let admin = arg_int(args, 2) != 0;
            if !valid_id(id) {
                return refused(seq, Rejection::InvalidId, id);
            }
            match store.find_note(id).await {
                Ok(None) => refused(seq, Rejection::NotFound, id),
                Ok(Some(note)) => {
                    if let Err(rejection) = ensure_note_owner(&note, actor, admin) {
                        return refused(seq, rejection, actor);
                    }
                    match store.delete_note(id).await {
                        Ok(true) => accepted(seq, vec![ack("note.deleted", &note.id, note.numeric_id)]),
                        Ok(false) => refused(seq, Rejection::NotFound, id),
                        Err(error) => failed(seq, error),
                    }
                }
                Err(error) => failed(seq, error),
            }
        }

        records::event::NOTE_STATUS => {
            let now = arg_int(args, 0);
            let id = arg_text(args, 1);
            let next = arg_int(args, 2);
            let actor = arg_text(args, 3);
            let admin = arg_int(args, 4) != 0;
            if !valid_id(id) {
                return refused(seq, Rejection::InvalidId, id);
            }
            match store.find_note(id).await {
                Ok(None) => refused(seq, Rejection::NotFound, id),
                Ok(Some(mut note)) => {
                    if let Err(rejection) = ensure_note_owner(&note, actor, admin) {
                        return refused(seq, rejection, actor);
                    }
                    if let Err(rejection) = set_note_status(&mut note, next, now) {
                        return refused(seq, rejection, id);
                    }
                    match store.store_note(&note).await {
                        Ok(()) => accepted(
                            seq,
                            vec![ack("note.status", &note.id, note.numeric_id)
                                .with_arg(gate_protocol::wire::Arg::Int(note.status.code()))],
                        ),
                        Err(error) => failed(seq, error),
                    }
                }
                Err(error) => failed(seq, error),
            }
        }

        records::event::NOTE_COMPLETE => {
            let now = arg_int(args, 0);
            let id = arg_text(args, 1);
            let actor = arg_text(args, 2);
            let admin = arg_int(args, 3) != 0;
            if !valid_id(id) {
                return refused(seq, Rejection::InvalidId, id);
            }
            match store.find_note(id).await {
                Ok(None) => refused(seq, Rejection::NotFound, id),
                Ok(Some(mut note)) => {
                    if let Err(rejection) = ensure_note_owner(&note, actor, admin) {
                        return refused(seq, rejection, actor);
                    }
                    if let Err(rejection) = complete_note(&mut note, now) {
                        return refused(seq, rejection, id);
                    }
                    match store.store_note(&note).await {
                        Ok(()) => accepted(
                            seq,
                            vec![ack("note.completed", &note.id, note.numeric_id)
                                .with_arg(gate_protocol::wire::Arg::Int(note.completed_at))],
                        ),
                        Err(error) => failed(seq, error),
                    }
                }
                Err(error) => failed(seq, error),
            }
        }

        records::event::NOTE_ASSIGN => {
            let id = arg_text(args, 0);
            let next_staff = arg_text(args, 1);
            let actor = arg_text(args, 2);
            let admin = arg_int(args, 3) != 0;
            if !valid_id(id) {
                return refused(seq, Rejection::InvalidId, id);
            }
            match store.find_note(id).await {
                Ok(None) => refused(seq, Rejection::NotFound, id),
                Ok(Some(mut note)) => {
                    if let Err(rejection) = ensure_note_owner(&note, actor, admin) {
                        return refused(seq, rejection, actor);
                    }
                    if let Err(rejection) = assign_note(&mut note, next_staff) {
                        return refused(seq, rejection, next_staff);
                    }
                    match store.store_note(&note).await {
                        Ok(()) => accepted(
                            seq,
                            vec![ack("note.assigned", &note.id, note.numeric_id)
                                .with_arg(gate_protocol::wire::Arg::Int(note.status.code()))],
                        ),
                        Err(error) => failed(seq, error),
                    }
                }
                Err(error) => failed(seq, error),
            }
        }

        records::event::NOTE_HISTORY => {
            let target = arg_text(args, 0);
            let requested = arg_int(args, 1);
            match store.completed_notes_for_target(target).await {
                Ok(notes) => {
                    let total = notes.len() as i64;
                    let (page, pages) = clamp_page(requested, total, HISTORY_PAGE_SIZE);
                    let start = (page * HISTORY_PAGE_SIZE) as usize;
                    let items: Vec<_> = notes
                        .into_iter()
                        .skip(start)
                        .take(HISTORY_PAGE_SIZE as usize)
                        .collect();
                    let mut effects = vec![page_effect(Kind::Note, page, pages, total, HISTORY_PAGE_SIZE)];
                    // `/note info` prints the whole body and the completion date, and a list row
                    // carries neither: ten detail rows still fit comfortably in one message.
                    effects.extend(items.iter().map(note_info));
                    accepted(seq, effects)
                }
                Err(error) => failed(seq, error),
            }
        }

        records::event::REPORT_IMPORT => {
            let report = gate_protocol::records::Report {
                id: arg_text(args, 0).to_owned(),
                numeric_id: arg_int(args, 1),
                reporter: arg_text(args, 2).to_owned(),
                reported: arg_text(args, 3).to_owned(),
                category: arg_text(args, 4).to_owned(),
                explanation: arg_text(args, 5).to_owned(),
                created_at: arg_int(args, 6),
                status: gate_protocol::records::ReportStatus::from_code(arg_int(args, 7))
                    .unwrap_or(gate_protocol::records::ReportStatus::Pending),
                staff: arg_text(args, 8).to_owned(),
            };
            match store.import_report(&report).await {
                Ok(_) => accepted(seq, Vec::new()),
                Err(error) => failed(seq, error),
            }
        }

        records::event::NOTE_IMPORT => {
            let note = gate_protocol::records::Note {
                id: arg_text(args, 0).to_owned(),
                numeric_id: arg_int(args, 1),
                target: arg_text(args, 2).to_owned(),
                staff: arg_text(args, 3).to_owned(),
                content: arg_text(args, 4).to_owned(),
                created_at: arg_int(args, 5),
                status: NoteStatus::from_code(arg_int(args, 6)).unwrap_or(NoteStatus::Pending),
                completed_at: arg_int(args, 7),
            };
            match store.import_note(&note).await {
                Ok(_) => accepted(seq, Vec::new()),
                Err(error) => failed(seq, error),
            }
        }

        records::event::LOG_ACTION => {
            let now = arg_int(args, 0);
            let uuid = arg_text(args, 1);
            let name = arg_text(args, 2);
            let action = arg_text(args, 3);
            let details = arg_text(args, 4);
            match store.log_action(uuid, name, action, details, now).await {
                Ok(()) => accepted(seq, vec![ack("log.saved", uuid, 0)]),
                Err(error) => failed(seq, error),
            }
        }

        records::event::STATE_LOAD => {
            let uuid = arg_text(args, 0);
            match store.load_player_state(uuid).await {
                Ok(Some(state)) => accepted(
                    seq,
                    vec![player_state(
                        true,
                        state.staff_mode,
                        state.vanish_mode,
                        state.freeze_mode,
                        &state.server_name,
                    )],
                ),
                Ok(None) => accepted(seq, vec![player_state(false, false, false, false, "")]),
                Err(error) => failed(seq, error),
            }
        }

        records::event::STATE_SAVE => {
            let uuid = arg_text(args, 0);
            let staff = arg_int(args, 1) != 0;
            let vanish = arg_int(args, 2) != 0;
            let freeze = arg_int(args, 3) != 0;
            let server = arg_text(args, 4);
            match store.save_player_state(uuid, staff, vanish, freeze, server).await {
                Ok(()) => accepted(seq, vec![ack("state.saved", uuid, 0)]),
                Err(error) => failed(seq, error),
            }
        }

        records::event::LOGS_PURGE => {
            let cutoff = arg_int(args, 0);
            match store.purge_logs(cutoff).await {
                Ok(removed) => accepted(seq, vec![ack("logs.purged", "", removed as i64)]),
                Err(error) => failed(seq, error),
            }
        }

        records::event::LOGS_LIST => {
            let limit = arg_int(args, 0);
            let offset = arg_int(args, 1);
            match store.logs(limit, offset).await {
                Ok(lines) => accepted(
                    seq,
                    lines
                        .iter()
                        .map(|line| {
                            log_entry(
                                line.id,
                                &line.player_uuid,
                                &line.player_name,
                                &line.action,
                                &line.details,
                                line.created_at,
                            )
                        })
                        .collect(),
                ),
                Err(error) => failed(seq, error),
            }
        }

        records::event::STORE_HEALTH => match store.health().await {
            Ok(()) => accepted(
                seq,
                vec![records::health(true, store.backend().code(), store.backend().label())],
            ),
            Err(error) => accepted(
                seq,
                vec![records::health(false, store.backend().code(), &error.to_string())],
            ),
        },

        _ => Decision::cancel(seq, "records.unknown-event"),
    }
}

fn accepted(seq: u64, effects: Vec<Effect>) -> Decision {
    effects
        .into_iter()
        .fold(Decision::allow(seq), |decision, effect| decision.with_effect(effect))
}

fn refused(seq: u64, rejection: Rejection, detail: &str) -> Decision {
    Decision::deny(seq, rejection.code()).with_effect(rejection.effect(detail))
}

fn failed(seq: u64, error: StoreError) -> Decision {
    Decision::deny(seq, error.code()).with_effect(records::failure(error.code(), error.to_string()))
}

/// Envelope for a report page. Kept here so the satellite and the tests build the same bytes.
pub fn report_list_envelope(seq: u64, page: i64, status: i64, query: &str) -> Envelope {
    Envelope::new(seq, records::event::REPORT_LIST, gate_protocol::wire::Subject::ZERO)
        .with_arg(gate_protocol::wire::Arg::Int(page))
        .with_arg(gate_protocol::wire::Arg::Int(status))
        .with_arg(gate_protocol::wire::Arg::Text(query.to_owned()))
}

#[cfg(test)]
mod tests {
    use super::*;
    use gate_protocol::records::{effect as effect_kind, event};
    use gate_protocol::wire::{verdict, Arg, Subject};

    fn envelope(seq: u64, kind: u16, args: Vec<Arg>) -> Envelope {
        let mut envelope = Envelope::new(seq, kind, Subject::ZERO);
        for arg in args {
            envelope = envelope.with_arg(arg);
        }
        envelope
    }

    fn submit(seq: u64, reporter: &str, reported: &str) -> Envelope {
        envelope(
            seq,
            event::REPORT_SUBMIT,
            vec![
                Arg::Int(1_700_000_000_000),
                Arg::Text(reporter.to_owned()),
                Arg::Text(reported.to_owned()),
                Arg::Text("cheating".to_owned()),
                Arg::Text("x-ray".to_owned()),
            ],
        )
    }

    fn effect_of(decision: &Decision, kind: u16) -> Option<&Effect> {
        decision.effects.iter().find(|effect| effect.kind == kind)
    }

    #[tokio::test]
    async fn submitting_a_report_answers_with_the_assigned_id() {
        let (store, path) = crate::reports::test_store("events-submit").await;
        let decision = handle(&store, &submit(1, "Alice", "Bob")).await;
        assert_eq!(verdict::ALLOW, decision.verdict);
        let ack = effect_of(&decision, effect_kind::ACK).expect("ack");
        assert_eq!(Some("report.created"), ack.args[0].as_text());
        assert_eq!(Some(1), ack.args[2].as_int());
        assert_eq!(1, store.count_reports().await.expect("count"));
        store.close().await;
        let _ = std::fs::remove_dir_all(path);
    }

    #[tokio::test]
    async fn reporting_yourself_is_refused_by_the_core() {
        let (store, path) = crate::reports::test_store("events-self").await;
        let decision = handle(&store, &submit(2, "Alice", "alice")).await;
        assert_eq!(verdict::DENY, decision.verdict);
        assert_eq!(Some("records.self-report"), decision.reason.as_deref());
        let failure = effect_of(&decision, effect_kind::FAILURE).expect("failure");
        assert_eq!(Some("records.self-report"), failure.args[0].as_text());
        assert_eq!(0, store.count_reports().await.expect("nothing written"));
        store.close().await;
        let _ = std::fs::remove_dir_all(path);
    }

    #[tokio::test]
    async fn a_page_returns_its_header_and_one_effect_per_row() {
        let (store, path) = crate::reports::test_store("events-page").await;
        for index in 0..3 {
            handle(&store, &submit(index + 1, "Alice", "Bob")).await;
        }
        let request = report_list_envelope(9, 0, -1, "");
        let decision = handle(&store, &request).await;
        assert_eq!(verdict::ALLOW, decision.verdict);

        let header = effect_of(&decision, effect_kind::RECORDS_PAGE).expect("header");
        assert_eq!(Some(1), header.args[0].as_int(), "report kind");
        assert_eq!(Some(3), header.args[3].as_int(), "total rows");

        let rows: Vec<&Effect> = decision
            .effects
            .iter()
            .filter(|effect| effect.kind == effect_kind::RECORD_ENTRY)
            .collect();
        assert_eq!(3, rows.len());
        assert_eq!(Some(3), rows[0].args[2].as_int(), "newest first");

        store.close().await;
        let _ = std::fs::remove_dir_all(path);
    }

    #[tokio::test]
    async fn claiming_twice_is_refused_with_the_holder_name() {
        let (store, path) = crate::reports::test_store("events-claim").await;
        let created = handle(&store, &submit(1, "Alice", "Bob")).await;
        let ack = effect_of(&created, effect_kind::ACK).expect("ack");
        let id = ack.args[1].as_text().expect("id").to_owned();

        let first = handle(&store, &envelope(2, event::REPORT_CLAIM, vec![Arg::Int(5), Arg::Text(id.clone()), Arg::Text("Carol".to_owned())])).await;
        assert_eq!(verdict::ALLOW, first.verdict);

        let second = handle(&store, &envelope(3, event::REPORT_CLAIM, vec![Arg::Int(6), Arg::Text(id.clone()), Arg::Text("Dave".to_owned())])).await;
        assert_eq!(verdict::DENY, second.verdict);
        assert_eq!(Some("records.already-investigating"), second.reason.as_deref());
        let failure = effect_of(&second, effect_kind::FAILURE).expect("failure");
        assert_eq!(Some("Carol"), failure.args[1].as_text(), "the holder is reported");

        store.close().await;
        let _ = std::fs::remove_dir_all(path);
    }

    #[tokio::test]
    async fn an_investigated_report_cannot_be_removed() {
        let (store, path) = crate::reports::test_store("events-remove").await;
        let created = handle(&store, &submit(1, "Alice", "Bob")).await;
        let id = effect_of(&created, effect_kind::ACK).expect("ack").args[1]
            .as_text()
            .expect("id")
            .to_owned();
        handle(&store, &envelope(2, event::REPORT_CLAIM, vec![Arg::Int(5), Arg::Text(id.clone()), Arg::Text("Carol".to_owned())])).await;

        let refused = handle(&store, &envelope(3, event::REPORT_REMOVE, vec![Arg::Text(id.clone())])).await;
        assert_eq!(Some("records.under-investigation"), refused.reason.as_deref());
        assert_eq!(1, store.count_reports().await.expect("still there"));

        store.close().await;
        let _ = std::fs::remove_dir_all(path);
    }

    #[tokio::test]
    async fn the_history_pages_by_ten_and_only_returns_completed_notes() {
        let (store, path) = crate::reports::test_store("events-history").await;
        for index in 0..12 {
            let note = store
                .publish_note(&crate::notes::NewNote {
                    target: "Bob".to_owned(),
                    staff: "Carol".to_owned(),
                    content: "body".to_owned(),
                    created_at: 1_000 + index,
                })
                .await
                .expect("note");
            let id = note.id.clone();
            let done = handle(
                &store,
                &envelope(1, event::NOTE_COMPLETE, vec![Arg::Int(5_000 + index), Arg::Text(id), Arg::Text("Carol".to_owned()), Arg::Int(0)]),
            )
            .await;
            assert_eq!(verdict::ALLOW, done.verdict, "note {index}");
        }

        let decision = handle(&store, &envelope(2, event::NOTE_HISTORY, vec![Arg::Text("Bob".to_owned()), Arg::Int(0)])).await;
        let header = effect_of(&decision, effect_kind::RECORDS_PAGE).expect("header");
        assert_eq!(Some(12), header.args[3].as_int());
        assert_eq!(Some(2), header.args[2].as_int(), "two pages of ten");
        assert_eq!(Some(10), header.args[4].as_int());
        // `/note info` needs the whole body and the completion date, so history ships detail
        // rows: a list row carries neither.
        let rows: Vec<_> = decision
            .effects
            .iter()
            .filter(|effect| effect.kind == effect_kind::RECORD_INFO)
            .collect();
        assert_eq!(10, rows.len());
        assert_eq!(Some("body"), rows[0].args[9].as_text());
        assert!(
            rows[0].args[6].as_int().unwrap_or(0) > 0,
            "the row carries the date the case was closed"
        );

        store.close().await;
        let _ = std::fs::remove_dir_all(path);
    }

    #[tokio::test]
    async fn a_note_cannot_be_completed_by_a_stranger() {
        let (store, path) = crate::reports::test_store("events-owner").await;
        let note = store
            .publish_note(&crate::notes::NewNote {
                target: "Bob".to_owned(),
                staff: "Carol".to_owned(),
                content: "body".to_owned(),
                created_at: 1_000,
            })
            .await
            .expect("note");

        let refused = handle(
            &store,
            &envelope(1, event::NOTE_COMPLETE, vec![Arg::Int(2_000), Arg::Text(note.id.clone()), Arg::Text("Dave".to_owned()), Arg::Int(0)]),
        )
        .await;
        assert_eq!(Some("records.not-owner"), refused.reason.as_deref());

        let allowed = handle(
            &store,
            &envelope(2, event::NOTE_COMPLETE, vec![Arg::Int(2_000), Arg::Text(note.id.clone()), Arg::Text("Dave".to_owned()), Arg::Int(1)]),
        )
        .await;
        assert_eq!(verdict::ALLOW, allowed.verdict, "an admin may close any case");

        store.close().await;
        let _ = std::fs::remove_dir_all(path);
    }

    #[tokio::test]
    async fn a_forged_id_is_refused_before_the_database_is_touched() {
        let (store, path) = crate::reports::test_store("events-forged").await;
        let decision = handle(&store, &envelope(1, event::REPORT_GET, vec![Arg::Text("'; DROP TABLE reports; --".to_owned())])).await;
        assert_eq!(verdict::DENY, decision.verdict);
        assert_eq!(Some("records.invalid-id"), decision.reason.as_deref());
        assert_eq!(0, store.count_reports().await.expect("table intact"));
        store.close().await;
        let _ = std::fs::remove_dir_all(path);
    }

    #[tokio::test]
    async fn missing_rows_answer_with_an_empty_detail_instead_of_failing() {
        let (store, path) = crate::reports::test_store("events-missing").await;
        let id = "3f2504e0-4f89-11d3-9a0c-0305e82c3301".to_owned();
        let decision = handle(&store, &envelope(1, event::REPORT_GET, vec![Arg::Text(id.clone())])).await;
        assert_eq!(verdict::ALLOW, decision.verdict, "a stale menu is not an error");
        let info = effect_of(&decision, effect_kind::RECORD_INFO).expect("info");
        assert_eq!(Some(0), info.args[1].as_int(), "found flag");
        assert_eq!(Some(id.as_str()), info.args[2].as_text());
        store.close().await;
        let _ = std::fs::remove_dir_all(path);
    }

    #[tokio::test]
    async fn state_round_trips_through_the_bus() {
        let (store, path) = crate::reports::test_store("events-state").await;
        let uuid = "3f2504e0-4f89-11d3-9a0c-0305e82c3301";
        let saved = handle(
            &store,
            &envelope(1, event::STATE_SAVE, vec![Arg::Text(uuid.to_owned()), Arg::Int(1), Arg::Int(0), Arg::Int(1), Arg::Text("lobby".to_owned())]),
        )
        .await;
        assert_eq!(verdict::ALLOW, saved.verdict);

        let loaded = handle(&store, &envelope(2, event::STATE_LOAD, vec![Arg::Text(uuid.to_owned())])).await;
        let state = effect_of(&loaded, effect_kind::PLAYER_STATE).expect("state");
        assert_eq!(Some(1), state.args[0].as_int(), "found");
        assert_eq!(Some(1), state.args[1].as_int(), "staff");
        assert_eq!(Some(0), state.args[2].as_int(), "vanish");
        assert_eq!(Some(1), state.args[3].as_int(), "freeze");
        assert_eq!(Some("lobby"), state.args[4].as_text());

        let unknown = handle(&store, &envelope(3, event::STATE_LOAD, vec![Arg::Text("unknown".to_owned())])).await;
        let state = effect_of(&unknown, effect_kind::PLAYER_STATE).expect("state");
        assert_eq!(Some(0), state.args[0].as_int(), "not found is a normal answer");

        store.close().await;
        let _ = std::fs::remove_dir_all(path);
    }

    #[tokio::test]
    async fn health_reports_the_backend() {
        let (store, path) = crate::reports::test_store("events-health").await;
        let decision = handle(&store, &envelope(1, event::STORE_HEALTH, Vec::new())).await;
        let health = effect_of(&decision, effect_kind::HEALTH).expect("health");
        assert_eq!(Some(1), health.args[0].as_int(), "ready");
        assert_eq!(Some(crate::Backend::Sqlite.code()), health.args[1].as_int());
        assert_eq!(Some("sqlite"), health.args[2].as_text());
        store.close().await;
        let _ = std::fs::remove_dir_all(path);
    }

    #[tokio::test]
    async fn unknown_kinds_are_cancelled_not_applied() {
        let (store, path) = crate::reports::test_store("events-unknown").await;
        let decision = handle(&store, &envelope(1, 0x017f, Vec::new())).await;
        assert_eq!(verdict::CANCEL, decision.verdict);
        assert_eq!(Some("records.unknown-event"), decision.reason.as_deref());
        store.close().await;
        let _ = std::fs::remove_dir_all(path);
    }
}
