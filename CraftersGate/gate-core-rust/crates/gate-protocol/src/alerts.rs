//! CraftersStaff alerts: low TPS and suspicious mining.
//!
//! The previous build spread this domain over four Java classes - `TPSManager`, `TPSMonitorTask`,
//! `LagTask` and `MiningListener` - which meant three different code paths alerted about the same
//! low TPS, each with its own threshold and its own cooldown. Two of them read
//! `features.tps-alerts` and the third read `features.alerts.lag`, so a server with both blocks
//! enabled received two alerts per interval, and `LagTask` ran every tick.
//!
//! This module owns the whole decision: whether a sample is worth an alert, how often the alert
//! may repeat, how many blocks make a mining streak, and which message key the satellite should
//! render. Java keeps three jobs: sample, ship and render.
//!
//! ## Time
//!
//! Both samples carry the caller's clock in milliseconds. The core has no clock of its own on
//! purpose: the satellite already knows the server time, and a second source of truth would make
//! the throttling untestable.
//!
//! ## The mining repeat rule
//!
//! The previous listener *documented* "alert every 5 blocks after the threshold to prevent spam"
//! but sent the alert before the modulo check, so it alerted on every single block. This module
//! implements the documented rule: the threshold itself, then every fifth block past it.

use std::collections::HashMap;

use crate::staff::{StaffState, WithReason};
use crate::wire::{Arg, Decision, Effect, Envelope, Subject};

/// Pre-resolved conditions this module reads out of [`Envelope::flags`].
pub mod perm {
    /// The subject must not be counted: staff bypass or creative mode. Java folds both into this
    /// bit because the core never reads a game mode.
    pub const ALERT_BYPASS: u32 = 1 << 12;
}

/// Events owned by this module.
pub mod event {
    /// `args: Int(nowMillis), Text(material), Text(name)` - one watched block was broken.
    pub const ALERT_MINING: u16 = 0x0150;
    /// `args: Int(nowMillis), Int(tpsHundredths)`.
    pub const ALERT_TPS: u16 = 0x0151;
    /// `args: Int x9, Text(miningPermission), Text(tpsPermission), Text(watched)...`.
    pub const ALERT_CONFIG: u16 = 0x0152;
}

/// Effects this module asks the satellite to apply.
pub mod effect {
    /// `args: Text(kind), Text(audience), Text(permission), Text(key), Text(name), Text(k), Text(v)...`
    ///
    /// The core decides *what* to say and *to whom*; the satellite resolves the key against its
    /// own `messages.yml` and ships the webhook. `audience` is `staff`, `all` or `webhook`.
    pub const ALERT: u16 = 0x0130;
}

/// Decisions the core reaches on its own. They double as diagnostic reasons.
mod reason {
    pub const CONFIGURED: &str = "staff.alert.configured";
    pub const DISABLED: &str = "staff.alert.disabled";
    pub const BYPASSED: &str = "staff.alert.bypassed";
    pub const NOT_WATCHED: &str = "staff.alert.not_watched";
    pub const BELOW_THRESHOLD: &str = "staff.alert.below_threshold";
    pub const THROTTLED: &str = "staff.alert.throttled";
    pub const RAISED: &str = "staff.alert.raised";
    pub const UNKNOWN: &str = "staff.event.unknown";
}

/// Message keys resolved by the satellite against its own `messages.yml`.
mod key {
    /// `alerts.mining.alert-local` and `alerts.mining.alert-proxy`, matching the previous build.
    pub const MINING_LOCAL: &str = "alerts.mining.alert-local";
    pub const MINING_PROXY: &str = "alerts.mining.alert-proxy";
    pub const TPS: &str = "alerts.tps.alert";
}

/// Values carried by [`effect::ALERT`] in its `kind` slot. They select the webhook template.
mod kinds {
    pub const MINING: &str = "mining";
    pub const TPS: &str = "tps";
}

/// Values carried by [`effect::ALERT`] in its `audience` slot.
mod audience {
    /// Broadcast to whoever holds the permission.
    pub const STAFF: &str = "staff";
    /// Broadcast to the whole server, which is what `alert-staff: false` meant for TPS.
    pub const ALL: &str = "all";
    /// Only the webhook: `alert-staff: false` for mining never reached the chat.
    pub const WEBHOOK: &str = "webhook";
}

/// The mining rule repeats on the threshold and then on every fifth block past it.
const MINING_REPEAT_EVERY: i64 = 5;

const DEFAULT_MINING_PERMISSION: &str = "craftersstaff.alerts.view";
const DEFAULT_TPS_PERMISSION: &str = "craftersstaff.use";

/// Everything the alert domain reads from `config.yml`.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct AlertConfig {
    /// `features.mining-alerts.enabled`.
    pub mining_enabled: bool,
    /// `features.mining-alerts.threshold`, blocks inside one interval.
    pub mining_threshold: i64,
    /// `features.mining-alerts.check-interval`, in milliseconds.
    pub mining_interval_ms: i64,
    /// `features.mining-alerts.alert-staff`.
    pub mining_alert_staff: bool,
    /// `proxy.enabled`: selects the proxy flavour of the mining message.
    pub mining_proxy: bool,
    /// `features.tps-alerts.enabled` or `features.alerts.lag.enabled`, whichever is set.
    pub tps_enabled: bool,
    /// `features.tps-alerts.threshold` in hundredths, so the wire stays integral.
    pub tps_threshold_x100: i64,
    /// `features.tps-alerts.check-interval`, in milliseconds.
    pub tps_interval_ms: i64,
    /// `features.tps-alerts.alert-staff`; false means "tell the whole server".
    pub tps_alert_staff: bool,
    /// Permission the satellite broadcasts to, resolved by the caller.
    pub mining_permission: String,
    pub tps_permission: String,
    /// `features.mining-alerts.watched-blocks`, upper-cased.
    pub watched: Vec<String>,
}

impl Default for AlertConfig {
    fn default() -> Self {
        Self {
            // The stock config.yml ships enabled: true with threshold 15 every 60 s.
            mining_enabled: true,
            mining_threshold: 15,
            mining_interval_ms: 60_000,
            mining_alert_staff: true,
            mining_proxy: false,
            // Both TPS blocks read false when absent, so a stock install stays quiet.
            tps_enabled: false,
            tps_threshold_x100: 1_800,
            tps_interval_ms: 60_000,
            tps_alert_staff: true,
            mining_permission: DEFAULT_MINING_PERMISSION.to_owned(),
            tps_permission: DEFAULT_TPS_PERMISSION.to_owned(),
            watched: Vec::new(),
        }
    }
}

impl AlertConfig {
    /// True when this material is one the operator asked to watch.
    pub fn is_watched(&self, material: &str) -> bool {
        self.watched.iter().any(|entry| entry == material)
    }
}

/// The sliding window of one miner.
#[derive(Debug, Clone)]
struct MiningWindow {
    /// Caller timestamp of the first block in this window.
    started_at: i64,
    /// Material -> blocks broken in this window.
    counts: HashMap<String, i64>,
}

/// Everything the alert domain remembers.
#[derive(Debug, Clone, Default)]
pub struct AlertState {
    config: AlertConfig,
    mining: HashMap<Subject, MiningWindow>,
    last_tps_alert: Option<i64>,
}

impl AlertState {
    pub fn config(&self) -> &AlertConfig {
        &self.config
    }

    pub(crate) fn config_mut(&mut self) -> &mut AlertConfig {
        &mut self.config
    }

    /// Blocks of one material counted inside the current window, for tests and diagnostics.
    pub fn mining_count(&self, subject: Subject, material: &str) -> i64 {
        self.mining
            .get(&subject)
            .and_then(|window| window.counts.get(material))
            .copied()
            .unwrap_or(0)
    }

    /// How many miners are being tracked right now.
    pub fn tracked_miners(&self) -> usize {
        self.mining.len()
    }
}

/// True for every kind this module answers.
pub fn owns(kind: u16) -> bool {
    (0x0150..=0x015f).contains(&kind)
}

/// Applies one envelope and returns what the satellite must do.
pub fn handle(state: &mut StaffState, envelope: &Envelope) -> Decision {
    match envelope.kind {
        event::ALERT_CONFIG => configure(state, envelope),
        event::ALERT_MINING => mining(state, envelope),
        event::ALERT_TPS => tps(state, envelope),
        _ => Decision::allow(envelope.seq).with_reason(reason::UNKNOWN),
    }
}

// ---------------------------------------------------------------------------------------------
// Configuration
// ---------------------------------------------------------------------------------------------

fn configure(state: &mut StaffState, envelope: &Envelope) -> Decision {
    let watched = envelope
        .args
        .iter()
        .skip(11)
        .filter_map(|arg| arg.as_text())
        .map(|entry| entry.trim().to_ascii_uppercase())
        .filter(|entry| !entry.is_empty())
        .collect();

    let config = AlertConfig {
        mining_enabled: int(envelope, 0) != 0,
        mining_threshold: int(envelope, 1),
        mining_interval_ms: int(envelope, 2),
        mining_alert_staff: int(envelope, 3) != 0,
        mining_proxy: int(envelope, 4) != 0,
        tps_enabled: int(envelope, 5) != 0,
        tps_threshold_x100: int(envelope, 6),
        tps_interval_ms: int(envelope, 7),
        tps_alert_staff: int(envelope, 8) != 0,
        mining_permission: permission(text(envelope, 9), DEFAULT_MINING_PERMISSION),
        tps_permission: permission(text(envelope, 10), DEFAULT_TPS_PERMISSION),
        watched,
    };
    *state.alerts.config_mut() = config;

    Decision::allow(envelope.seq).with_reason(reason::CONFIGURED)
}

// ---------------------------------------------------------------------------------------------
// Mining
// ---------------------------------------------------------------------------------------------

fn mining(state: &mut StaffState, envelope: &Envelope) -> Decision {
    let now = int(envelope, 0);
    let material = text(envelope, 1).to_ascii_uppercase();
    let name = text(envelope, 2);
    let config = state.alerts.config.clone();

    if !config.mining_enabled || config.mining_threshold <= 0 {
        return Decision::allow(envelope.seq).with_reason(reason::DISABLED);
    }
    if envelope.flags & perm::ALERT_BYPASS != 0 {
        return Decision::allow(envelope.seq).with_reason(reason::BYPASSED);
    }
    if material.is_empty() || !config.is_watched(&material) {
        return Decision::allow(envelope.seq).with_reason(reason::NOT_WATCHED);
    }

    let window = state
        .alerts
        .mining
        .entry(envelope.subject)
        .or_insert_with(|| MiningWindow {
            started_at: now,
            counts: HashMap::new(),
        });

    // A zero timestamp means the caller did not have a clock; never reset on it.
    if window.started_at == 0 {
        window.started_at = now;
    } else if now > window.started_at && now - window.started_at > config.mining_interval_ms {
        window.started_at = now;
        window.counts.clear();
    }

    let count = {
        let counter = window.counts.entry(material.clone()).or_insert(0);
        *counter += 1;
        *counter
    };

    if count < config.mining_threshold {
        return Decision::allow(envelope.seq).with_reason(reason::BELOW_THRESHOLD);
    }
    let over = count - config.mining_threshold;
    if over > 0 && over % MINING_REPEAT_EVERY != 0 {
        return Decision::allow(envelope.seq).with_reason(reason::THROTTLED);
    }

    let selected = if config.mining_proxy {
        key::MINING_PROXY
    } else {
        key::MINING_LOCAL
    };
    let reached = if config.mining_alert_staff {
        audience::STAFF
    } else {
        audience::WEBHOOK
    };

    let effect = alert_effect(
        kinds::MINING,
        reached,
        &config.mining_permission,
        selected,
        name,
        &[
            ("block", material),
            ("amount", count.to_string()),
            ("player_name", name.to_owned()),
        ],
    );

    Decision::allow(envelope.seq)
        .with_effect(effect)
        .with_reason(reason::RAISED)
}

// ---------------------------------------------------------------------------------------------
// TPS
// ---------------------------------------------------------------------------------------------

fn tps(state: &mut StaffState, envelope: &Envelope) -> Decision {
    let now = int(envelope, 0);
    let hundredths = int(envelope, 1);
    let config = state.alerts.config.clone();

    if !config.tps_enabled || config.tps_threshold_x100 <= 0 {
        return Decision::allow(envelope.seq).with_reason(reason::DISABLED);
    }
    if hundredths >= config.tps_threshold_x100 {
        return Decision::allow(envelope.seq).with_reason(reason::BELOW_THRESHOLD);
    }

    if let Some(last) = state.alerts.last_tps_alert {
        if now > last && now - last < config.tps_interval_ms {
            return Decision::allow(envelope.seq).with_reason(reason::THROTTLED);
        }
    }
    state.alerts.last_tps_alert = Some(now);

    let reached = if config.tps_alert_staff {
        audience::STAFF
    } else {
        audience::ALL
    };

    let effect = alert_effect(
        kinds::TPS,
        reached,
        &config.tps_permission,
        key::TPS,
        "",
        &[("tps", format!("{:.2}", hundredths as f64 / 100.0))],
    );

    Decision::allow(envelope.seq)
        .with_effect(effect)
        .with_reason(reason::RAISED)
}

// ---------------------------------------------------------------------------------------------
// Helpers
// ---------------------------------------------------------------------------------------------

/// Builds the single effect every alert shares.
fn alert_effect(
    kind: &str,
    reached: &str,
    permission: &str,
    key: &str,
    name: &str,
    pairs: &[(&str, String)],
) -> Effect {
    let mut effect = Effect::new(effect::ALERT)
        .with_arg(Arg::Text(kind.to_owned()))
        .with_arg(Arg::Text(reached.to_owned()))
        .with_arg(Arg::Text(permission.to_owned()))
        .with_arg(Arg::Text(key.to_owned()))
        .with_arg(Arg::Text(name.to_owned()));

    for (slot, value) in pairs {
        effect = effect
            .with_arg(Arg::Text((*slot).to_owned()))
            .with_arg(Arg::Text(value.clone()));
    }
    effect
}

fn permission(raw: &str, fallback: &str) -> String {
    let trimmed = raw.trim();
    if trimmed.is_empty() {
        fallback.to_owned()
    } else {
        trimmed.to_owned()
    }
}

fn int(envelope: &Envelope, index: usize) -> i64 {
    envelope
        .args
        .get(index)
        .and_then(|arg| arg.as_int())
        .unwrap_or(0)
}

fn text(envelope: &Envelope, index: usize) -> &str {
    envelope
        .args
        .get(index)
        .and_then(|arg| arg.as_text())
        .unwrap_or("")
}

#[cfg(test)]
mod tests {
    use super::*;

    const PLAYER: Subject = Subject {
        high: 0x1111,
        low: 0x2222,
    };
    const OTHER: Subject = Subject {
        high: 0x3333,
        low: 0x4444,
    };

    fn int_arg(value: i64) -> Arg {
        Arg::Int(value)
    }

    fn text_arg(value: &str) -> Arg {
        Arg::Text(value.to_owned())
    }

    fn event(kind: u16, subject: Subject, args: &[Arg]) -> Envelope {
        Envelope {
            seq: 1,
            subject,
            kind,
            flags: 0,
            args: args.to_vec(),
        }
    }

    /// The stock `config.yml`: threshold 15 every 60 s, one watched ore.
    fn configure_stock(state: &mut StaffState) {
        configure(
            state,
            &event(
                event::ALERT_CONFIG,
                Subject::ZERO,
                &[
                    int_arg(1),
                    int_arg(15),
                    int_arg(60_000),
                    int_arg(1),
                    int_arg(0),
                    int_arg(1),
                    int_arg(1_800),
                    int_arg(60_000),
                    int_arg(1),
                    text_arg(DEFAULT_MINING_PERMISSION),
                    text_arg(DEFAULT_TPS_PERMISSION),
                    text_arg("DIAMOND_ORE"),
                ],
            ),
        );
    }

    fn mine(state: &mut StaffState, now: i64) -> Decision {
        mine_block(state, PLAYER, now, "DIAMOND_ORE", "Alex", 0)
    }

    fn mine_block(
        state: &mut StaffState,
        subject: Subject,
        now: i64,
        material: &str,
        name: &str,
        flags: u32,
    ) -> Decision {
        let envelope = event(
            event::ALERT_MINING,
            subject,
            &[int_arg(now), text_arg(material), text_arg(name)],
        )
        .with_flags(flags);
        handle(state, &envelope)
    }

    fn tps_sample(state: &mut StaffState, now: i64, hundredths: i64) -> Decision {
        handle(
            state,
            &event(
                event::ALERT_TPS,
                Subject::ZERO,
                &[int_arg(now), int_arg(hundredths)],
            ),
        )
    }

    fn alert_of(decision: &Decision) -> Option<&Effect> {
        decision.effects.iter().find(|e| e.kind == effect::ALERT)
    }

    fn effect_text(effect: &Effect, index: usize) -> &str {
        effect
            .args
            .get(index)
            .and_then(|arg| arg.as_text())
            .unwrap_or("")
    }

    fn pair_value(effect: &Effect, slot: &str) -> String {
        let mut index = 5;
        while index + 1 < effect.args.len() {
            if effect_text(effect, index) == slot {
                return effect_text(effect, index + 1).to_owned();
            }
            index += 2;
        }
        String::new()
    }

    #[test]
    fn the_stock_configuration_lands_in_the_expected_fields() {
        let mut state = StaffState::default();
        configure_stock(&mut state);

        let config = state.alerts.config();
        assert!(config.mining_enabled);
        assert_eq!(15, config.mining_threshold);
        assert_eq!(60_000, config.mining_interval_ms);
        assert!(config.mining_alert_staff);
        assert!(!config.mining_proxy);
        assert!(config.tps_enabled);
        assert_eq!(1_800, config.tps_threshold_x100);
        assert_eq!(60_000, config.tps_interval_ms);
        assert!(config.tps_alert_staff);
        assert_eq!(DEFAULT_MINING_PERMISSION, config.mining_permission);
        assert_eq!(DEFAULT_TPS_PERMISSION, config.tps_permission);
        assert!(config.is_watched("DIAMOND_ORE"));
        assert!(!config.is_watched("diamond_ore"), "the list is upper-cased");
        assert!(!config.is_watched("COBBLESTONE"));
    }

    #[test]
    fn blank_permissions_fall_back_to_the_previous_defaults() {
        let mut state = StaffState::default();
        configure(
            &mut state,
            &event(
                event::ALERT_CONFIG,
                Subject::ZERO,
                &[
                    int_arg(1),
                    int_arg(15),
                    int_arg(60_000),
                    int_arg(1),
                    int_arg(0),
                    int_arg(0),
                    int_arg(1_800),
                    int_arg(60_000),
                    int_arg(1),
                    text_arg("   "),
                    text_arg(""),
                ],
            ),
        );

        let config = state.alerts.config();
        assert_eq!(DEFAULT_MINING_PERMISSION, config.mining_permission);
        assert_eq!(DEFAULT_TPS_PERMISSION, config.tps_permission);
        assert!(config.watched.is_empty());
    }

    #[test]
    fn mining_alerts_exactly_at_the_threshold() {
        let mut state = StaffState::default();
        configure_stock(&mut state);

        for block in 1..15 {
            let decision = mine(&mut state, 1_000 + block);
            assert!(
                alert_of(&decision).is_none(),
                "block {block} must stay silent"
            );
            assert_eq!(reason::BELOW_THRESHOLD, decision.reason.as_deref().unwrap());
        }

        let decision = mine(&mut state, 1_015);
        let effect = alert_of(&decision).expect("the fifteenth block raises the alert");

        assert_eq!(reason::RAISED, decision.reason.as_deref().unwrap());
        assert_eq!(kinds::MINING, effect_text(effect, 0));
        assert_eq!(audience::STAFF, effect_text(effect, 1));
        assert_eq!(DEFAULT_MINING_PERMISSION, effect_text(effect, 2));
        assert_eq!(key::MINING_LOCAL, effect_text(effect, 3));
        assert_eq!("Alex", effect_text(effect, 4));
        assert_eq!("DIAMOND_ORE", pair_value(effect, "block"));
        assert_eq!("15", pair_value(effect, "amount"));
        assert_eq!("Alex", pair_value(effect, "player_name"));
    }

    #[test]
    fn mining_repeats_every_fifth_block_past_the_threshold() {
        let mut state = StaffState::default();
        configure_stock(&mut state);

        for block in 1..=19 {
            mine(&mut state, 1_000 + block);
        }
        assert_eq!(19, state.alerts.mining_count(PLAYER, "DIAMOND_ORE"));

        let twentieth = mine(&mut state, 1_020);
        let effect = alert_of(&twentieth).expect("the twentieth block repeats the alert");
        assert_eq!("20", pair_value(effect, "amount"));

        // The four blocks before it were silent even though they were past the threshold.
        for offset in 0..4 {
            let decision = mine(&mut state, 1_100 + offset);
            assert!(
                alert_of(&decision).is_none(),
                "block {} must stay silent",
                16 + offset
            );
        }
    }

    #[test]
    fn the_window_resets_after_the_interval() {
        let mut state = StaffState::default();
        configure_stock(&mut state);

        for block in 0..14 {
            mine(&mut state, 1_000 + block);
        }
        assert_eq!(14, state.alerts.mining_count(PLAYER, "DIAMOND_ORE"));

        // 61 s after the window opened: the streak restarts in both material and count.
        let late = mine(&mut state, 62_000);
        assert!(alert_of(&late).is_none());
        assert_eq!(1, state.alerts.mining_count(PLAYER, "DIAMOND_ORE"));
    }

    #[test]
    fn mining_ignores_blocks_nobody_asked_to_watch() {
        let mut state = StaffState::default();
        configure_stock(&mut state);

        for block in 0..40 {
            let decision = mine_block(&mut state, PLAYER, 1_000 + block, "COBBLESTONE", "Alex", 0);
            assert!(alert_of(&decision).is_none());
            assert_eq!(reason::NOT_WATCHED, decision.reason.as_deref().unwrap());
        }
        assert_eq!(0, state.alerts.tracked_miners(), "nothing was counted");
    }

    #[test]
    fn mining_ignores_bypassed_subjects() {
        let mut state = StaffState::default();
        configure_stock(&mut state);

        for block in 0..40 {
            let decision = mine_block(
                &mut state,
                PLAYER,
                1_000 + block,
                "DIAMOND_ORE",
                "Alex",
                perm::ALERT_BYPASS,
            );
            assert!(alert_of(&decision).is_none());
            assert_eq!(reason::BYPASSED, decision.reason.as_deref().unwrap());
        }
    }

    #[test]
    fn the_previous_build_bypassed_creative_players_the_same_way() {
        // Documented contract: Java folds "has permission or creative" into the flag, so the core
        // never needs a game mode.
        let mut state = StaffState::default();
        configure_stock(&mut state);

        let player = mine_block(
            &mut state,
            PLAYER,
            1_000,
            "DIAMOND_ORE",
            "Alex",
            perm::ALERT_BYPASS,
        );
        assert!(alert_of(&player).is_none());
        assert_eq!(
            0,
            state.alerts.tracked_miners(),
            "a bypassed subject opens no window"
        );

        let staff = mine_block(&mut state, OTHER, 1_000, "DIAMOND_ORE", "Bea", 0);
        assert!(alert_of(&staff).is_none());
        assert_eq!(
            1,
            state.alerts.tracked_miners(),
            "the counted subject does open one"
        );
    }

    #[test]
    fn mining_runs_one_window_per_miner() {
        let mut state = StaffState::default();
        configure_stock(&mut state);

        for block in 0..15 {
            mine_block(&mut state, PLAYER, 1_000 + block, "DIAMOND_ORE", "Alex", 0);
        }
        let decision = mine_block(&mut state, OTHER, 1_015, "DIAMOND_ORE", "Bea", 0);

        assert!(alert_of(&decision).is_none(), "Bea is on her first block");
        assert_eq!(15, state.alerts.mining_count(PLAYER, "DIAMOND_ORE"));
        assert_eq!(1, state.alerts.mining_count(OTHER, "DIAMOND_ORE"));
        assert_eq!(2, state.alerts.tracked_miners());
    }

    #[test]
    fn mining_is_silent_when_disabled() {
        let mut state = StaffState::default();
        configure_stock(&mut state);
        configure(
            &mut state,
            &event(
                event::ALERT_CONFIG,
                Subject::ZERO,
                &[
                    int_arg(0),
                    int_arg(15),
                    int_arg(60_000),
                    int_arg(1),
                    int_arg(0),
                    int_arg(1),
                    int_arg(1_800),
                    int_arg(60_000),
                    int_arg(1),
                    text_arg(""),
                    text_arg(""),
                    text_arg("DIAMOND_ORE"),
                ],
            ),
        );

        for block in 0..20 {
            let decision = mine(&mut state, 1_000 + block);
            assert!(alert_of(&decision).is_none());
            assert_eq!(reason::DISABLED, decision.reason.as_deref().unwrap());
        }
    }

    #[test]
    fn mining_goes_to_the_webhook_when_staff_alerts_are_off() {
        let mut state = StaffState::default();
        configure(
            &mut state,
            &event(
                event::ALERT_CONFIG,
                Subject::ZERO,
                &[
                    int_arg(1),
                    int_arg(1),
                    int_arg(60_000),
                    int_arg(0),
                    int_arg(0),
                    int_arg(0),
                    int_arg(1_800),
                    int_arg(60_000),
                    int_arg(1),
                    text_arg(""),
                    text_arg(""),
                    text_arg("DIAMOND_ORE"),
                ],
            ),
        );

        let decision = mine(&mut state, 1_000);
        let effect = alert_of(&decision).expect("the webhook still receives the alert");
        assert_eq!(audience::WEBHOOK, effect_text(effect, 1));
    }

    #[test]
    fn the_proxy_flag_selects_the_proxy_message() {
        let mut state = StaffState::default();
        configure(
            &mut state,
            &event(
                event::ALERT_CONFIG,
                Subject::ZERO,
                &[
                    int_arg(1),
                    int_arg(1),
                    int_arg(60_000),
                    int_arg(1),
                    int_arg(1),
                    int_arg(0),
                    int_arg(1_800),
                    int_arg(60_000),
                    int_arg(1),
                    text_arg(""),
                    text_arg(""),
                    text_arg("DIAMOND_ORE"),
                ],
            ),
        );

        let decision = mine(&mut state, 1_000);
        let effect = alert_of(&decision).expect("first block reaches the threshold of one");
        assert_eq!(key::MINING_PROXY, effect_text(effect, 3));
    }

    #[test]
    fn tps_alerts_below_the_threshold() {
        let mut state = StaffState::default();
        configure_stock(&mut state);

        let decision = tps_sample(&mut state, 1_000, 1_711);
        let effect = alert_of(&decision).expect("17.11 is below 18.00");

        assert_eq!(reason::RAISED, decision.reason.as_deref().unwrap());
        assert_eq!(kinds::TPS, effect_text(effect, 0));
        assert_eq!(audience::STAFF, effect_text(effect, 1));
        assert_eq!(DEFAULT_TPS_PERMISSION, effect_text(effect, 2));
        assert_eq!(key::TPS, effect_text(effect, 3));
        assert_eq!("17.11", pair_value(effect, "tps"));
    }

    #[test]
    fn tps_stays_silent_while_the_server_is_healthy() {
        let mut state = StaffState::default();
        configure_stock(&mut state);

        assert!(alert_of(&tps_sample(&mut state, 1_000, 1_800)).is_none());
        let decision = tps_sample(&mut state, 2_000, 2_000);
        assert!(alert_of(&decision).is_none());
        assert_eq!(
            reason::BELOW_THRESHOLD,
            decision.reason.as_deref().unwrap()
        );
    }

    #[test]
    fn tps_is_throttled_inside_the_interval() {
        let mut state = StaffState::default();
        configure_stock(&mut state);

        assert!(alert_of(&tps_sample(&mut state, 1_000, 1_000)).is_some());

        let throttled = tps_sample(&mut state, 30_000, 900);
        assert!(alert_of(&throttled).is_none());
        assert_eq!(reason::THROTTLED, throttled.reason.as_deref().unwrap());
    }

    #[test]
    fn tps_alerts_again_after_the_interval() {
        let mut state = StaffState::default();
        configure_stock(&mut state);

        assert!(alert_of(&tps_sample(&mut state, 1_000, 1_000)).is_some());
        let again = tps_sample(&mut state, 61_000, 800);

        assert!(alert_of(&again).is_some());
        assert_eq!(reason::RAISED, again.reason.as_deref().unwrap());
    }

    #[test]
    fn tps_reaches_the_whole_server_when_staff_alerts_are_off() {
        let mut state = StaffState::default();
        configure(
            &mut state,
            &event(
                event::ALERT_CONFIG,
                Subject::ZERO,
                &[
                    int_arg(0),
                    int_arg(15),
                    int_arg(60_000),
                    int_arg(1),
                    int_arg(0),
                    int_arg(1),
                    int_arg(1_800),
                    int_arg(60_000),
                    int_arg(0),
                    text_arg(""),
                    text_arg(""),
                ],
            ),
        );

        let decision = tps_sample(&mut state, 1_000, 1_000);
        let effect = alert_of(&decision).expect("the low sample still alerts");
        assert_eq!(audience::ALL, effect_text(effect, 1));
    }

    #[test]
    fn disabled_alerts_do_not_emit() {
        let mut state = StaffState::default();
        configure(
            &mut state,
            &event(
                event::ALERT_CONFIG,
                Subject::ZERO,
                &[
                    int_arg(0),
                    int_arg(15),
                    int_arg(60_000),
                    int_arg(1),
                    int_arg(0),
                    int_arg(0),
                    int_arg(1_800),
                    int_arg(60_000),
                    int_arg(1),
                ],
            ),
        );

        let mining = mine(&mut state, 1_000);
        let tps = tps_sample(&mut state, 1_000, 100);

        assert!(alert_of(&mining).is_none());
        assert!(alert_of(&tps).is_none());
        assert_eq!(reason::DISABLED, tps.reason.as_deref().unwrap());
    }

    #[test]
    fn a_zero_threshold_is_treated_as_disabled() {
        let mut state = StaffState::default();
        configure(
            &mut state,
            &event(
                event::ALERT_CONFIG,
                Subject::ZERO,
                &[
                    int_arg(1),
                    int_arg(0),
                    int_arg(60_000),
                    int_arg(1),
                    int_arg(0),
                    int_arg(1),
                    int_arg(0),
                    int_arg(60_000),
                    int_arg(1),
                    text_arg(""),
                    text_arg(""),
                    text_arg("DIAMOND_ORE"),
                ],
            ),
        );

        assert!(alert_of(&mine(&mut state, 1_000)).is_none());
        assert!(alert_of(&tps_sample(&mut state, 1_000, 1_000)).is_none());
    }

    #[test]
    fn a_missing_clock_never_resets_the_window() {
        let mut state = StaffState::default();
        configure_stock(&mut state);

        let mut raised = 0;
        for _ in 0..15 {
            if alert_of(&mine(&mut state, 0)).is_some() {
                raised += 1;
            }
        }

        // Fifteen samples with no clock form one streak: the threshold is crossed exactly once.
        assert_eq!(15, state.alerts.mining_count(PLAYER, "DIAMOND_ORE"));
        assert_eq!(1, raised, "a zero timestamp must not split the streak");
    }

    #[test]
    fn the_staff_domain_routes_alert_kinds_here() {
        let mut state = StaffState::default();
        configure_stock(&mut state);

        let envelope = event(
            event::ALERT_MINING,
            PLAYER,
            &[int_arg(1_000), text_arg("DIAMOND_ORE"), text_arg("Alex")],
        );
        let decision = crate::staff::handle(&mut state, &envelope);

        assert_eq!(reason::BELOW_THRESHOLD, decision.reason.as_deref().unwrap());
        assert!(owns(event::ALERT_CONFIG));
        assert!(!owns(0x014f), "staff mode keeps its own range");
        assert!(!owns(0x0160), "the alert range is closed");
    }

    #[test]
    fn unknown_kinds_inside_the_range_still_pass_through() {
        let mut state = StaffState::default();
        let decision = handle(
            &mut state,
            &event(0x015f, PLAYER, &[int_arg(1)]),
        );

        assert_eq!(reason::UNKNOWN, decision.reason.as_deref().unwrap());
        assert!(decision.effects.is_empty());
        assert_eq!(crate::wire::verdict::ALLOW, decision.verdict);
    }

    #[test]
    fn two_miners_never_share_a_streak() {
        let mut state = StaffState::default();
        configure_stock(&mut state);

        for block in 0..15 {
            mine_block(&mut state, PLAYER, 1_000 + block, "DIAMOND_ORE", "Alex", 0);
        }

        // Bea's first block is her own first block, not Alex's sixteenth.
        let other = mine_block(&mut state, OTHER, 5_000, "DIAMOND_ORE", "Bea", 0);
        assert!(alert_of(&other).is_none());

        let alex = mine_block(&mut state, PLAYER, 1_016, "DIAMOND_ORE", "Alex", 0);
        assert!(
            alert_of(&alex).is_none(),
            "block sixteen is throttled, not repeated"
        );
        assert_eq!(16, state.alerts.mining_count(PLAYER, "DIAMOND_ORE"));
        assert_eq!(1, state.alerts.mining_count(OTHER, "DIAMOND_ORE"));
    }
}
