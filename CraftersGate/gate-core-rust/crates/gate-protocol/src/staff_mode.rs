//! CraftersStaff staff mode: activation, loadout, protections and the inventory lifecycle.
//!
//! Staff mode is the biggest state CraftersStaff keeps, and the previous build kept all of it in
//! Java: a `Set<UUID>` for who is on duty, a YAML file per player for the inventory, and eight
//! listeners each reading `config.yml` to decide whether an action was allowed. That spread is
//! what this module replaces.
//!
//! ## What moved here
//!
//! * Who is in staff mode, and since when.
//! * Which staff items the member was given and in which slot.
//! * Every protection: blocks, chests, item movement, damage, commands and physical interactions.
//! * The lifecycle: recover a leftover snapshot, snapshot the real inventory, apply the loadout,
//!   and on exit restore it. The *order* is policy and lives here; the file I/O stays in Java.
//!
//! ## What stayed in Java
//!
//! The item stacks themselves. `items.yml` is a Java resource, and serialising item stacks over
//! the wire would make the core depend on the server version. Java therefore registers the
//! loadout (`id:slot`) once, the core assigns it back as an effect, and Java builds the stacks.
//!
//! ## Ranges
//!
//! Events occupy `0x0140..=0x014F` and effects `0x0120..=0x0123`, both inside the Staff window
//! owned by [`crate::staff::is_staff_kind`], so routing is unchanged.

use std::collections::HashMap;

use crate::staff::{self, domain, StaffState, WithReason};
use crate::wire::{Arg, Decision, Effect, Envelope, Subject};

/// Pre-resolved conditions this module reads out of [`Envelope::flags`].
pub mod perm {
    /// The subject keeps its commands even when the staff-mode whitelist would block them.
    pub const WHITELIST_BYPASS: u32 = 1 << 11;
}

/// Events owned by this module.
pub mod event {
    /// `args: Int(enabled), Int(silent), Int(nowMillis), Text(name)`.
    pub const MODE_SET: u16 = 0x0140;
    /// `args: Int(enabled), Int(nowMillis), Text(name)` - records persisted state without
    /// touching the inventory, for the database hydration path.
    pub const MODE_ADOPT: u16 = 0x0141;
    /// `args: Int(silent), Text(name)` - re-applies the loadout to an active session.
    pub const MODE_RESTORE: u16 = 0x0142;
    /// `args: Int x11, Text(whitelistCsv), Text(id:slot)...`.
    pub const MODE_CONFIG: u16 = 0x0143;
    /// `args: Text(command)`.
    pub const MODE_COMMAND: u16 = 0x0144;
    /** No arguments: block break and block place. */
    pub const MODE_BUILD: u16 = 0x0145;
    /// `args: Int(container)` - the clicked block holds an inventory.
    pub const MODE_INTERACT: u16 = 0x0146;
    /// `args: Int(dealt)` - one for damage given, zero for damage taken.
    pub const MODE_DAMAGE: u16 = 0x0147;
    /// `args: Text(itemId)` - empty when the dropped stack is not a staff item.
    pub const MODE_DROP: u16 = 0x0148;
    /// `args: Int(currentIsStaff), Int(cursorIsStaff), Int(holderIsSelf), Int(holderInStaffMode)`.
    pub const MODE_INVENTORY: u16 = 0x0149;
    /** No arguments: pressure plates, tripwires and the rest of the physical triggers. */
    pub const MODE_PHYSICAL: u16 = 0x014a;
    /// `args: Text(name)`.
    pub const MODE_QUIT: u16 = 0x014b;
    /** No arguments: an item is about to be picked up by the subject. */
    pub const MODE_PICKUP: u16 = 0x014c;
}

/// Effects this module asks the satellite to apply.
pub mod effect {
    /** No arguments: write the inventory, the armour and the experience to the snapshot file. */
    pub const MODE_SNAPSHOT: u16 = 0x0120;
    /** No arguments: restore and discard a snapshot left behind by an unfinished session. */
    pub const MODE_RECOVER: u16 = 0x0121;
    /// `args: Int(gamemode), Int(flight), Int(nightVision), Text(name), Text(id:slot)...`.
    pub const MODE_ENTER: u16 = 0x0122;
    /// `args: Text(name)`.
    pub const MODE_EXIT: u16 = 0x0123;
}

/// Decisions the core reaches on its own. They double as diagnostic reasons.
mod reason {
    pub const ALREADY_TRUE: &str = "staff.mode.already_true";
    pub const ALREADY_FALSE: &str = "staff.mode.already_false";
    pub const NOT_ACTIVE: &str = "staff.mode.not_active";
    pub const COMMAND: &str = "staff.mode.command_blocked";
    pub const BUILD: &str = "staff.mode.build_blocked";
    pub const CHEST_LOCKED: &str = "staff.mode.chest_locked";
    pub const CHEST_SILENT: &str = "staff.mode.chest_silent";
    pub const DAMAGE: &str = "staff.mode.damage_blocked";
    pub const DROP: &str = "staff.mode.drop_protected";
    pub const ITEMS_LOCKED: &str = "staff.mode.items_locked";
    pub const ITEM_PROTECTED: &str = "staff.mode.item_protected";
    pub const PHYSICAL: &str = "staff.mode.physical_blocked";
    pub const PICKUP: &str = "staff.mode.pickup_blocked";
    pub const BYPASSED: &str = "staff.mode.whitelist_bypassed";
    pub const UNKNOWN: &str = "staff.event.unknown";
}

/// Message keys resolved by the satellite against its own `messages.yml`.
mod key {
    pub const ENABLED: &str = "staff-mode.enabled";
    pub const DISABLED: &str = "staff-mode.disabled";
    pub const CANNOT_DROP: &str = "staff-mode.cannot-drop-items";
    pub const CANNOT_MOVE: &str = "staff-mode.cannot-move-items";
    pub const ITEM_PROTECTED: &str = "staff-mode.item-protected";
    pub const SILENT_CHEST: &str = "staff-mode.silent-chest";
    pub const CANNOT_OPEN_CHESTS: &str = "staff-mode.cannot-open-chests";
    pub const COMMAND_BLOCKED: &str = "staff-mode.command-blocked";
}

/// Game modes, matching Bukkit's ordinals so the satellite can map them one to one.
mod gamemode {
    pub const UNCHANGED: i64 = -1;
    pub const CREATIVE: i64 = 1;
    pub const SPECTATOR: i64 = 3;
}

/// One entry of the staff loadout: the id from `items.yml` and the hotbar slot it occupies.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct LoadoutItem {
    pub id: String,
    pub slot: i64,
}

impl LoadoutItem {
    /// The wire form, `id:slot`, also used as the registry key.
    fn encoded(&self) -> String {
        format!("{}:{}", self.id, self.slot)
    }
}

/// Rules Java cannot own because they come from `config.yml`.
///
/// Defaults match a fresh `config.yml`: the file never defined the build, damage or chest keys,
/// so the previous build read `false` for all of them and blocked those actions.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct ModeConfig {
    /// `features.staff-mode.can-break-blocks`, used for placing too, as the previous build did.
    pub can_build: bool,
    /// `features.staff-mode.can-damage-entities`.
    pub can_damage_entities: bool,
    /// `features.staff-mode.can-open-chests`.
    pub can_open_chests: bool,
    /// `features.staff-mode.silent-chest-opening`.
    pub silent_chest_opening: bool,
    /// `features.staff-mode.auto-spectator`.
    pub auto_spectator: bool,
    /// `features.staff-mode.auto-nightvision`.
    pub auto_night_vision: bool,
    /// `features.staff-mode.restore-on-rejoin`.
    pub restore_on_rejoin: bool,
    /// `features.command-whitelist.enabled`.
    pub whitelist_enabled: bool,
    /// `features.staff-mode.change-to-creative`.
    pub change_to_creative: bool,
    /// `features.vanish.persist-on-staff-disable`.
    pub persist_vanish: bool,
    /// `features.vanish.auto-enable-on-staff-disable`.
    pub auto_vanish: bool,
    /// Normalised command tokens from `features.command-whitelist.allowed-commands`.
    pub whitelist: Vec<String>,
    /// `id:slot` entries from `items.yml`, in slot order.
    pub loadout: Vec<LoadoutItem>,
}

impl Default for ModeConfig {
    fn default() -> Self {
        Self {
            can_build: false,
            can_damage_entities: false,
            can_open_chests: false,
            silent_chest_opening: false,
            auto_spectator: false,
            auto_night_vision: true,
            restore_on_rejoin: true,
            whitelist_enabled: true,
            change_to_creative: true,
            persist_vanish: true,
            auto_vanish: false,
            whitelist: Vec::new(),
            loadout: Vec::new(),
        }
    }
}

/// One staff member on duty.
#[derive(Debug, Clone, PartialEq, Eq)]
struct Session {
    /// Copied at enable time, so a reload never rearranges an inventory that is already in use.
    loadout: Vec<LoadoutItem>,
    /// Caller timestamp in milliseconds; the satellite renders the duration.
    started_at: i64,
}

/// Everything the staff-mode domain remembers.
#[derive(Debug, Clone, Default)]
pub struct ModeState {
    sessions: HashMap<Subject, Session>,
    config: ModeConfig,
}

impl ModeState {
    /// True when this subject is on duty.
    pub fn is_active(&self, subject: Subject) -> bool {
        self.sessions.contains_key(&subject)
    }

    /// The loadout the subject was given, or an empty slice when they are not on duty.
    pub fn loadout_of(&self, subject: Subject) -> &[LoadoutItem] {
        self.sessions
            .get(&subject)
            .map(|session| session.loadout.as_slice())
            .unwrap_or(&[])
    }

    /// When the subject entered staff mode, as handed over by the satellite.
    pub fn started_at(&self, subject: Subject) -> Option<i64> {
        self.sessions.get(&subject).map(|session| session.started_at)
    }

    /// Number of members on duty, for tests and diagnostics.
    pub fn active_count(&self) -> usize {
        self.sessions.len()
    }

    pub fn config(&self) -> &ModeConfig {
        &self.config
    }

    pub(crate) fn config_mut(&mut self) -> &mut ModeConfig {
        &mut self.config
    }
}

/// True for every kind this module answers.
pub fn owns(kind: u16) -> bool {
    (0x0140..=0x014f).contains(&kind)
}

/// Applies one envelope and returns what the satellite must do.
pub fn handle(state: &mut StaffState, envelope: &Envelope) -> Decision {
    match envelope.kind {
        event::MODE_SET => set_mode(
            state,
            envelope,
            int(envelope, 0) != 0,
            int(envelope, 1) != 0,
        ),
        event::MODE_ADOPT => adopt(state, envelope, int(envelope, 0) != 0),
        event::MODE_RESTORE => restore(state, envelope, int(envelope, 0) != 0),
        event::MODE_CONFIG => configure(state, envelope),
        event::MODE_COMMAND => command_rule(state, envelope),
        event::MODE_BUILD => build_rule(state, envelope),
        event::MODE_INTERACT => interact_rule(state, envelope),
        event::MODE_DAMAGE => damage_rule(state, envelope),
        event::MODE_DROP => drop_rule(state, envelope),
        event::MODE_INVENTORY => inventory_rule(state, envelope),
        event::MODE_PHYSICAL => physical_rule(state, envelope),
        event::MODE_PICKUP => pickup_rule(state, envelope),
        event::MODE_QUIT => quit(state, envelope),
        _ => Decision::allow(envelope.seq).with_reason(reason::UNKNOWN),
    }
}

// ---------------------------------------------------------------------------------------------
// Lifecycle
// ---------------------------------------------------------------------------------------------

fn set_mode(state: &mut StaffState, envelope: &Envelope, enabled: bool, silent: bool) -> Decision {
    if state.mode.is_active(envelope.subject) == enabled {
        // Idempotent: a repeated toggle must not snapshot or restore twice.
        return Decision::allow(envelope.seq).with_reason(if enabled {
            reason::ALREADY_TRUE
        } else {
            reason::ALREADY_FALSE
        });
    }

    let name = text(envelope, 3);
    if enabled {
        enter(state, envelope, name, int(envelope, 2), silent)
    } else {
        leave(state, envelope, name, silent)
    }
}

fn enter(
    state: &mut StaffState,
    envelope: &Envelope,
    name: &str,
    now: i64,
    silent: bool,
) -> Decision {
    let config = state.mode.config().clone();
    let loadout = config.loadout.clone();
    state
        .mode
        .sessions
        .insert(envelope.subject, Session { loadout: loadout.clone(), started_at: now });

    let (gamemode_id, flight) = if config.auto_spectator {
        (gamemode::SPECTATOR, 0)
    } else if config.change_to_creative {
        (gamemode::CREATIVE, 1)
    } else {
        (gamemode::UNCHANGED, 0)
    };
    let night_vision = if config.auto_night_vision { 1 } else { 0 };

    let mut decision = Decision::allow(envelope.seq);
    // Recover first: a snapshot left behind by a crash holds the *real* inventory, so saving on
    // top of it would lose the player's items for good.
    decision.effects.push(Effect::new(effect::MODE_RECOVER));
    decision.effects.push(Effect::new(effect::MODE_SNAPSHOT));
    decision
        .effects
        .push(enter_effect(gamemode_id, flight, night_vision, name, &loadout));

    // Staff mode vanished the member even when nobody asked, and the previous build never
    // un-vanished someone who had been invisible before joining the duty.
    if !state.is_vanished(envelope.subject) {
        decision.effects.extend(state.publish_vanish(envelope.subject, true));
    }

    if !silent {
        decision.effects.push(staff::message_effect(key::ENABLED, name));
    }
    // The detail carries the start timestamp: the satellite renders "on duty for 2h 10m" from the
    // same number the core uses, so no second source of truth appears on the Java side.
    decision.effects.push(staff::state_effect(
        domain::STAFF_MODE,
        1,
        envelope.subject,
        &now.to_string(),
    ));

    decision
}

fn leave(state: &mut StaffState, envelope: &Envelope, name: &str, silent: bool) -> Decision {
    let config = state.mode.config().clone();
    state.mode.sessions.remove(&envelope.subject);

    let mut decision = Decision::allow(envelope.seq);
    decision
        .effects
        .push(Effect::new(effect::MODE_EXIT).with_arg(Arg::Text(name.to_owned())));

    // Vanish outlives staff mode only when the server asked it to. The previous build made that
    // choice from `features.vanish`, so it is still the configuration that decides.
    let was_vanished = state.is_vanished(envelope.subject);
    let target = if was_vanished {
        config.persist_vanish
    } else {
        config.auto_vanish
    };
    if was_vanished != target {
        decision
            .effects
            .extend(state.publish_vanish(envelope.subject, target));
    }

    if !silent {
        decision
            .effects
            .push(staff::message_effect(key::DISABLED, name));
    }
    decision
        .effects
        .push(staff::state_effect(domain::STAFF_MODE, 0, envelope.subject, ""));

    decision
}

/// Records the state the database remembers without touching the inventory.
///
/// The rejoin path needs both halves: this one publishes the bit so the rest of the plugin sees
/// the member on duty, and the listener then decides between re-applying the loadout and dropping
/// it, which is a separate envelope ([`event::MODE_RESTORE`]).
fn adopt(state: &mut StaffState, envelope: &Envelope, enabled: bool) -> Decision {
    let started_at = int(envelope, 1);
    if enabled {
        if !state.mode.is_active(envelope.subject) {
            let loadout = state.mode.config().loadout.clone();
            state.mode.sessions.insert(
                envelope.subject,
                Session {
                    loadout,
                    started_at,
                },
            );
        }
    } else {
        state.mode.sessions.remove(&envelope.subject);
    }

    Decision::allow(envelope.seq).with_effect(staff::state_effect(
        domain::STAFF_MODE,
        if enabled { 1 } else { 0 },
        envelope.subject,
        &if enabled {
            started_at.to_string()
        } else {
            String::new()
        },
    ))
}

fn restore(state: &mut StaffState, envelope: &Envelope, silent: bool) -> Decision {
    let subject = envelope.subject;
    let Some(session) = state.mode.sessions.get(&subject).cloned() else {
        return Decision::allow(envelope.seq).with_reason(reason::NOT_ACTIVE);
    };

    let config = state.mode.config().clone();
    let name = text(envelope, 1);
    let night_vision = if config.auto_night_vision { 1 } else { 0 };
    let (gamemode_id, flight) = if config.auto_spectator {
        (gamemode::SPECTATOR, 0)
    } else if config.change_to_creative {
        (gamemode::CREATIVE, 1)
    } else {
        (gamemode::UNCHANGED, 0)
    };

    let mut decision = Decision::allow(envelope.seq);
    decision
        .effects
        .push(enter_effect(gamemode_id, flight, night_vision, name, &session.loadout));

    if state.is_vanished(subject) {
        decision.effects.extend(state.publish_vanish(subject, true));
    }
    if !silent {
        decision
            .effects
            .push(staff::message_effect(key::ENABLED, name));
    }
    decision.effects.push(staff::state_effect(
        domain::STAFF_MODE,
        1,
        subject,
        &session.started_at.to_string(),
    ));

    decision
}

fn quit(state: &mut StaffState, envelope: &Envelope) -> Decision {
    // No inventory work: the player is already gone. The snapshot file stays on disk and is
    // consumed by the rejoin path, which is what keeps the real inventory recoverable.
    state.mode.sessions.remove(&envelope.subject);

    Decision::allow(envelope.seq).with_effect(staff::state_effect(
        domain::STAFF_MODE,
        0,
        envelope.subject,
        "",
    ))
}

fn configure(state: &mut StaffState, envelope: &Envelope) -> Decision {
    let whitelist = text(envelope, 11)
        .split(',')
        .map(normalise_command)
        .filter(|entry| !entry.is_empty())
        .collect::<Vec<_>>();

    let loadout = envelope
        .args
        .iter()
        .skip(12)
        .filter_map(Arg::as_text)
        .filter_map(parse_loadout)
        .collect::<Vec<_>>();

    let config = state.mode.config_mut();
    config.can_build = int(envelope, 0) != 0;
    config.can_damage_entities = int(envelope, 1) != 0;
    config.can_open_chests = int(envelope, 2) != 0;
    config.silent_chest_opening = int(envelope, 3) != 0;
    config.auto_spectator = int(envelope, 4) != 0;
    config.auto_night_vision = int(envelope, 5) != 0;
    config.restore_on_rejoin = int(envelope, 6) != 0;
    config.whitelist_enabled = int(envelope, 7) != 0;
    config.change_to_creative = int(envelope, 8) != 0;
    config.persist_vanish = int(envelope, 9) != 0;
    config.auto_vanish = int(envelope, 10) != 0;
    config.whitelist = whitelist;
    config.loadout = loadout;

    Decision::allow(envelope.seq)
}

// ---------------------------------------------------------------------------------------------
// Protections
// ---------------------------------------------------------------------------------------------

fn command_rule(state: &StaffState, envelope: &Envelope) -> Decision {
    if !state.mode.is_active(envelope.subject) {
        return Decision::allow(envelope.seq);
    }
    let config = state.mode.config();
    if !config.whitelist_enabled {
        return Decision::allow(envelope.seq);
    }

    let command = text(envelope, 0);
    if is_allowed_command(command, &config.whitelist) {
        return Decision::allow(envelope.seq);
    }
    if envelope.flags & perm::WHITELIST_BYPASS != 0 {
        return Decision::allow(envelope.seq).with_reason(reason::BYPASSED);
    }

    Decision::cancel(envelope.seq, reason::COMMAND)
        .with_effect(staff::message_effect(key::COMMAND_BLOCKED, ""))
}

fn build_rule(state: &StaffState, envelope: &Envelope) -> Decision {
    if state.mode.is_active(envelope.subject) && !state.mode.config().can_build {
        // The previous build cancelled silently here: the messages exist, but the servers that
        // run it never saw one, and turning the notice on now would spam creative builders.
        return Decision::cancel(envelope.seq, reason::BUILD);
    }
    Decision::allow(envelope.seq)
}

fn interact_rule(state: &StaffState, envelope: &Envelope) -> Decision {
    if !state.mode.is_active(envelope.subject) || int(envelope, 0) == 0 {
        return Decision::allow(envelope.seq);
    }

    let config = state.mode.config();
    if config.silent_chest_opening {
        // The satellite opens the container itself; it only needs to know which rule won.
        return Decision::cancel(envelope.seq, reason::CHEST_SILENT)
            .with_effect(staff::message_effect(key::SILENT_CHEST, ""));
    }
    if !config.can_open_chests {
        return Decision::cancel(envelope.seq, reason::CHEST_LOCKED)
            .with_effect(staff::message_effect(key::CANNOT_OPEN_CHESTS, ""));
    }
    Decision::allow(envelope.seq)
}

fn damage_rule(state: &StaffState, envelope: &Envelope) -> Decision {
    if !state.mode.is_active(envelope.subject) {
        return Decision::allow(envelope.seq);
    }

    let dealt = int(envelope, 0) != 0;
    if dealt && state.mode.config().can_damage_entities {
        return Decision::allow(envelope.seq);
    }
    // A staff member on duty neither deals nor takes damage, which is what the creative game
    // mode already gave them and what the old listener only half enforced.
    Decision::cancel(envelope.seq, reason::DAMAGE)
}

fn drop_rule(state: &StaffState, envelope: &Envelope) -> Decision {
    if !state.mode.is_active(envelope.subject) || text(envelope, 0).is_empty() {
        return Decision::allow(envelope.seq);
    }

    Decision::cancel(envelope.seq, reason::DROP)
        .with_effect(staff::message_effect(key::CANNOT_DROP, ""))
}

fn inventory_rule(state: &StaffState, envelope: &Envelope) -> Decision {
    let current_is_staff = int(envelope, 0) != 0;
    let cursor_is_staff = int(envelope, 1) != 0;
    let holder_is_self = int(envelope, 2) != 0;
    let holder_in_mode = int(envelope, 3) != 0;

    if state.mode.is_active(envelope.subject) && (current_is_staff || cursor_is_staff) {
        return Decision::cancel(envelope.seq, reason::ITEMS_LOCKED)
            .with_effect(staff::message_effect(key::CANNOT_MOVE, ""));
    }
    if holder_in_mode && !holder_is_self && current_is_staff {
        // Somebody is looking into a staff member's inventory: the gear is protected both ways.
        return Decision::cancel(envelope.seq, reason::ITEM_PROTECTED)
            .with_effect(staff::message_effect(key::ITEM_PROTECTED, ""));
    }
    Decision::allow(envelope.seq)
}

fn physical_rule(state: &StaffState, envelope: &Envelope) -> Decision {
    if state.mode.is_active(envelope.subject) {
        return Decision::cancel(envelope.seq, reason::PHYSICAL);
    }
    Decision::allow(envelope.seq)
}

/// A member on duty does not swallow dropped items while invisible.
///
/// The previous build cancelled the pickup when the player was both in staff mode and vanished,
/// and [`enter`] vanishes them, so the two halves still have to agree: a member who un-vanished on
/// purpose sees the flag cleared and therefore keeps picking items up.
fn pickup_rule(state: &StaffState, envelope: &Envelope) -> Decision {
    if state.mode.is_active(envelope.subject) && state.is_vanished(envelope.subject) {
        return Decision::cancel(envelope.seq, reason::PICKUP);
    }
    Decision::allow(envelope.seq)
}

// ---------------------------------------------------------------------------------------------
// Effect and argument helpers
// ---------------------------------------------------------------------------------------------

fn enter_effect(
    gamemode: i64,
    flight: i64,
    night_vision: i64,
    name: &str,
    loadout: &[LoadoutItem],
) -> Effect {
    let mut effect = Effect::new(effect::MODE_ENTER)
        .with_arg(Arg::Int(gamemode))
        .with_arg(Arg::Int(flight))
        .with_arg(Arg::Int(night_vision))
        .with_arg(Arg::Text(name.to_owned()));
    for item in loadout {
        effect = effect.with_arg(Arg::Text(item.encoded()));
    }
    effect
}

fn int(envelope: &Envelope, index: usize) -> i64 {
    envelope
        .args
        .get(index)
        .and_then(Arg::as_int)
        .unwrap_or(0)
}

fn text(envelope: &Envelope, index: usize) -> &str {
    envelope
        .args
        .get(index)
        .and_then(Arg::as_text)
        .unwrap_or("")
}

/// Parses the `id:slot` form the satellite registers. Slots go up to 35 so a server that moved an
/// item out of the hotbar still gets it, but anything outside the inventory is dropped.
fn parse_loadout(entry: &str) -> Option<LoadoutItem> {
    let (id, slot) = entry.rsplit_once(':')?;
    let id = id.trim();
    if id.is_empty() {
        return None;
    }
    let slot: i64 = slot.trim().parse().ok()?;
    if !(0..=35).contains(&slot) {
        return None;
    }
    Some(LoadoutItem {
        id: id.to_owned(),
        slot,
    })
}

/// Strips the leading slash and lowercases, which is the form both sides compare.
fn normalise_command(command: &str) -> String {
    command
        .trim()
        .trim_start_matches('/')
        .to_ascii_lowercase()
}

/// The rule the previous build applied, minus its dead `startsWith` branch: a command is allowed
/// when its name is whitelisted or when it is one of the three the plugin itself owns.
fn is_allowed_command(raw: &str, whitelist: &[String]) -> bool {
    let token = raw.split_whitespace().next().unwrap_or("");
    let token = normalise_command(token);
    if token.is_empty() {
        // An empty command never reaches the server; letting it pass keeps the veto meaningful.
        return true;
    }

    const ESSENTIAL: [&str; 3] = ["staff", "craftersstaff", "mod"];
    ESSENTIAL.contains(&token.as_str()) || whitelist.contains(&token)
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::staff::effect as staff_effect;
    use crate::wire::verdict;

    const PLAYER: Subject = Subject { high: 0x1111, low: 0x2222 };
    const OTHER: Subject = Subject { high: 0x3333, low: 0x4444 };

    fn text_arg(value: &str) -> Arg {
        Arg::Text(value.to_owned())
    }

    fn int_arg(value: i64) -> Arg {
        Arg::Int(value)
    }

    fn event(kind: u16, subject: Subject, args: &[Arg]) -> Envelope {
        let mut envelope = Envelope::new(21, kind, subject);
        envelope.args.extend_from_slice(args);
        envelope
    }

    fn with_flags(mut envelope: Envelope, flags: u32) -> Envelope {
        envelope.flags = flags;
        envelope
    }

    fn has(decision: &Decision, kind: u16) -> bool {
        decision.effects.iter().any(|effect| effect.kind == kind)
    }

    fn index_of(decision: &Decision, kind: u16) -> Option<usize> {
        decision
            .effects
            .iter()
            .position(|effect| effect.kind == kind)
    }

    fn first(decision: &Decision, kind: u16) -> &Effect {
        decision
            .effects
            .iter()
            .find(|effect| effect.kind == kind)
            .unwrap_or_else(|| panic!("missing effect {kind:#06x}"))
    }

    fn state_value(decision: &Decision, domain_id: i64) -> Option<i64> {
        decision
            .effects
            .iter()
            .filter(|effect| effect.kind == staff_effect::STATE)
            .find(|effect| effect.args[0].as_int() == Some(domain_id))
            .and_then(|effect| effect.args[1].as_int())
    }

    /// Sends the configuration Java pushes on enable: eleven switches, the whitelist and the
    /// loadout, in exactly that order.
    fn configure(
        state: &mut StaffState,
        switches: [i64; 11],
        whitelist: &str,
        loadout: &[&str],
    ) {
        let mut args = switches.iter().map(|value| int_arg(*value)).collect::<Vec<_>>();
        args.push(text_arg(whitelist));
        args.extend(loadout.iter().map(|entry| text_arg(entry)));
        handle(state, &event(event::MODE_CONFIG, PLAYER, &args));
    }

    /// The eleven switches in wire order. One parameter per switch is deliberate: a positional
    /// array in the tests would hide exactly the swap these tests exist to catch.
    #[allow(clippy::too_many_arguments)]
    fn switches(
        can_build: i64,
        can_damage: i64,
        can_open_chests: i64,
        silent_chests: i64,
        spectator: i64,
        night_vision: i64,
        restore: i64,
        whitelist: i64,
        creative: i64,
        persist_vanish: i64,
        auto_vanish: i64,
    ) -> [i64; 11] {
        [
            can_build,
            can_damage,
            can_open_chests,
            silent_chests,
            spectator,
            night_vision,
            restore,
            whitelist,
            creative,
            persist_vanish,
            auto_vanish,
        ]
    }

    fn defaults() -> [i64; 11] {
        // Same values a fresh config.yml produces.
        switches(0, 0, 0, 0, 0, 1, 1, 1, 1, 1, 0)
    }

    fn enable(state: &mut StaffState) -> Decision {
        handle(
            state,
            &event(
                event::MODE_SET,
                PLAYER,
                &[int_arg(1), int_arg(0), int_arg(1_000), text_arg("Alex")],
            ),
        )
    }

    #[test]
    fn enabling_recovers_then_snapshots_then_applies_the_loadout() {
        let mut state = StaffState::default();
        configure(&mut state, defaults(), "/staff", &["freeze:1", "vanish:4"]);

        let decision = enable(&mut state);

        assert!(decision.is_allowed());
        assert!(state.mode.is_active(PLAYER));
        assert_eq!(state.mode.started_at(PLAYER), Some(1_000));
        assert_eq!(state.mode.loadout_of(PLAYER).len(), 2);

        let recover = index_of(&decision, effect::MODE_RECOVER).expect("recover");
        let snapshot = index_of(&decision, effect::MODE_SNAPSHOT).expect("snapshot");
        let enter = index_of(&decision, effect::MODE_ENTER).expect("enter");
        assert!(recover < snapshot, "a leftover snapshot must be recovered first");
        assert!(snapshot < enter, "the real inventory is saved before it is replaced");

        let enter = first(&decision, effect::MODE_ENTER);
        assert_eq!(enter.args[0].as_int(), Some(gamemode::CREATIVE));
        assert_eq!(enter.args[1].as_int(), Some(1));
        assert_eq!(enter.args[2].as_int(), Some(1));
        assert_eq!(enter.args[4].as_text(), Some("freeze:1"));
        assert_eq!(enter.args[5].as_text(), Some("vanish:4"));

        assert_eq!(state_value(&decision, domain::STAFF_MODE), Some(1));
        // Staff mode used to vanish the member on the way in.
        assert!(state.is_vanished(PLAYER));
        assert_eq!(state_value(&decision, domain::VANISH), Some(1));
        assert_eq!(
            first(&decision, staff_effect::MESSAGE).args[1].as_text(),
            Some(key::ENABLED)
        );
    }

    #[test]
    fn auto_spectator_wins_over_creative() {
        let mut state = StaffState::default();
        configure(
            &mut state,
            switches(0, 0, 0, 0, 1, 0, 1, 1, 1, 1, 0),
            "",
            &[],
        );

        let decision = enable(&mut state);

        let enter = first(&decision, effect::MODE_ENTER);
        assert_eq!(enter.args[0].as_int(), Some(gamemode::SPECTATOR));
        assert_eq!(enter.args[1].as_int(), Some(0), "spectators need no flight flag");
        assert_eq!(enter.args[2].as_int(), Some(0));
    }

    #[test]
    fn enabling_twice_is_a_no_op() {
        let mut state = StaffState::default();
        configure(&mut state, defaults(), "", &[]);
        enable(&mut state);

        let repeated = enable(&mut state);

        assert!(repeated.is_allowed());
        assert!(repeated.effects.is_empty(), "a repeated toggle must not re-snapshot");
        assert_eq!(repeated.reason.as_deref(), Some(reason::ALREADY_TRUE));
        assert_eq!(state.mode.active_count(), 1);
    }

    #[test]
    fn leaving_restores_the_snapshot_and_applies_the_vanish_policy() {
        let mut state = StaffState::default();
        configure(&mut state, defaults(), "", &[]);
        enable(&mut state);

        let decision = handle(
            &mut state,
            &event(
                event::MODE_SET,
                PLAYER,
                &[int_arg(0), int_arg(0), int_arg(2_000), text_arg("Alex")],
            ),
        );

        assert!(!state.mode.is_active(PLAYER));
        assert!(has(&decision, effect::MODE_EXIT));
        assert_eq!(
            first(&decision, effect::MODE_EXIT).args[0].as_text(),
            Some("Alex")
        );
        assert_eq!(state_value(&decision, domain::STAFF_MODE), Some(0));
        // persist-on-staff-disable defaults to true, so vanish survives the shift.
        assert!(state.is_vanished(PLAYER));
        assert!(!has(&decision, staff_effect::VANISH_SHOW));
    }

    #[test]
    fn vanish_is_dropped_when_the_server_stops_persisting_it() {
        let mut state = StaffState::default();
        configure(
            &mut state,
            switches(0, 0, 0, 0, 0, 1, 1, 1, 1, 0, 0),
            "",
            &[],
        );
        enable(&mut state);

        let decision = handle(
            &mut state,
            &event(
                event::MODE_SET,
                PLAYER,
                &[int_arg(0), int_arg(1), int_arg(2_000), text_arg("Alex")],
            ),
        );

        assert!(!state.is_vanished(PLAYER));
        assert!(has(&decision, staff_effect::VANISH_SHOW));
        assert_eq!(state_value(&decision, domain::VANISH), Some(0));
        assert!(decision.effects.iter().all(|effect| {
            effect.kind != staff_effect::MESSAGE || effect.args[1].as_text() != Some(key::DISABLED)
        }));
    }

    #[test]
    fn adopting_from_the_database_never_touches_the_inventory() {
        let mut state = StaffState::default();
        configure(&mut state, defaults(), "", &["freeze:1"]);

        let decision = handle(
            &mut state,
            &event(
                event::MODE_ADOPT,
                PLAYER,
                &[int_arg(1), int_arg(5_000), text_arg("Alex")],
            ),
        );

        assert!(state.mode.is_active(PLAYER));
        assert_eq!(state.mode.started_at(PLAYER), Some(5_000));
        assert_eq!(state_value(&decision, domain::STAFF_MODE), Some(1));
        assert!(!has(&decision, effect::MODE_SNAPSHOT));
        assert!(!has(&decision, effect::MODE_ENTER));
    }

    #[test]
    fn restoring_a_session_reapplies_the_loadout_silently() {
        let mut state = StaffState::default();
        configure(&mut state, defaults(), "", &["compass:8"]);
        enable(&mut state);

        let decision = handle(
            &mut state,
            &event(
                event::MODE_RESTORE,
                PLAYER,
                &[int_arg(1), text_arg("Alex")],
            ),
        );

        let enter = first(&decision, effect::MODE_ENTER);
        assert_eq!(enter.args[4].as_text(), Some("compass:8"));
        assert!(!has(&decision, staff_effect::MESSAGE));
        assert!(has(&decision, staff_effect::VANISH_HIDE));

        let unknown = handle(
            &mut state,
            &event(event::MODE_RESTORE, OTHER, &[int_arg(1), text_arg("Robin")]),
        );
        assert!(!has(&unknown, effect::MODE_ENTER));
        assert_eq!(unknown.reason.as_deref(), Some(reason::NOT_ACTIVE));
    }

    #[test]
    fn the_whitelist_blocks_foreign_commands_and_keeps_its_own() {
        let mut state = StaffState::default();
        configure(
            &mut state,
            defaults(),
            "/staff,/login",
            &[],
        );
        enable(&mut state);

        for allowed in ["/staff", "/craftersstaff reload", "/mod list", "/login", "STAFF"] {
            let decision = handle(
                &mut state,
                &event(event::MODE_COMMAND, PLAYER, &[text_arg(allowed)]),
            );
            assert!(
                decision.is_allowed(),
                "{allowed} should stay available in staff mode"
            );
        }

        let blocked = handle(
            &mut state,
            &event(event::MODE_COMMAND, PLAYER, &[text_arg("/gamemode creative")]),
        );
        assert_eq!(blocked.verdict, verdict::CANCEL);
        assert_eq!(
            first(&blocked, staff_effect::MESSAGE).args[1].as_text(),
            Some(key::COMMAND_BLOCKED)
        );

        let bypass = handle(
            &mut state,
            &with_flags(
                event(event::MODE_COMMAND, PLAYER, &[text_arg("/gamemode creative")]),
                perm::WHITELIST_BYPASS,
            ),
        );
        assert!(bypass.is_allowed());
        assert_eq!(bypass.reason.as_deref(), Some(reason::BYPASSED));
    }

    #[test]
    fn the_whitelist_can_be_switched_off_and_does_not_apply_off_duty() {
        let mut state = StaffState::default();
        configure(
            &mut state,
            switches(0, 0, 0, 0, 0, 1, 1, 0, 1, 1, 0),
            "/staff",
            &[],
        );
        enable(&mut state);
        assert!(handle(
            &mut state,
            &event(event::MODE_COMMAND, PLAYER, &[text_arg("/gamemode creative")])
        )
        .is_allowed());

        configure(
            &mut state,
            switches(0, 0, 0, 0, 0, 1, 1, 1, 1, 1, 0),
            "/staff",
            &[],
        );
        assert!(handle(
            &mut state,
            &event(event::MODE_COMMAND, OTHER, &[text_arg("/gamemode creative")])
        )
        .is_allowed());
    }

    #[test]
    fn building_is_blocked_by_default_and_allowed_when_configured() {
        let mut state = StaffState::default();
        configure(&mut state, defaults(), "", &[]);
        enable(&mut state);

        let blocked = handle(&mut state, &event(event::MODE_BUILD, PLAYER, &[]));
        assert_eq!(blocked.verdict, verdict::CANCEL);
        assert_eq!(blocked.reason.as_deref(), Some(reason::BUILD));

        configure(
            &mut state,
            switches(1, 0, 0, 0, 0, 1, 1, 1, 1, 1, 0),
            "",
            &[],
        );
        assert!(handle(&mut state, &event(event::MODE_BUILD, PLAYER, &[])).is_allowed());
        assert_eq!(
            handle(&mut state, &event(event::MODE_BUILD, OTHER, &[])).verdict,
            verdict::ALLOW
        );
    }

    #[test]
    fn chests_follow_the_silent_and_open_switches() {
        let mut state = StaffState::default();
        configure(&mut state, defaults(), "", &[]);
        enable(&mut state);

        let locked = handle(
            &mut state,
            &event(event::MODE_INTERACT, PLAYER, &[int_arg(1)]),
        );
        assert_eq!(locked.verdict, verdict::CANCEL);
        assert_eq!(locked.reason.as_deref(), Some(reason::CHEST_LOCKED));
        assert_eq!(
            first(&locked, staff_effect::MESSAGE).args[1].as_text(),
            Some(key::CANNOT_OPEN_CHESTS)
        );

        configure(
            &mut state,
            switches(0, 0, 0, 1, 0, 1, 1, 1, 1, 1, 0),
            "",
            &[],
        );
        let silent = handle(
            &mut state,
            &event(event::MODE_INTERACT, PLAYER, &[int_arg(1)]),
        );
        assert_eq!(silent.reason.as_deref(), Some(reason::CHEST_SILENT));

        configure(
            &mut state,
            switches(0, 0, 1, 0, 0, 1, 1, 1, 1, 1, 0),
            "",
            &[],
        );
        assert!(handle(
            &mut state,
            &event(event::MODE_INTERACT, PLAYER, &[int_arg(1)])
        )
        .is_allowed());
        assert!(handle(
            &mut state,
            &event(event::MODE_INTERACT, PLAYER, &[int_arg(0)])
        )
        .is_allowed());
    }

    #[test]
    fn a_member_on_duty_neither_deals_nor_takes_damage() {
        let mut state = StaffState::default();
        configure(&mut state, defaults(), "", &[]);
        enable(&mut state);

        for dealt in [1, 0] {
            let decision = handle(
                &mut state,
                &event(event::MODE_DAMAGE, PLAYER, &[int_arg(dealt)]),
            );
            assert_eq!(decision.verdict, verdict::CANCEL);
            assert_eq!(decision.reason.as_deref(), Some(reason::DAMAGE));
        }

        configure(
            &mut state,
            switches(0, 1, 0, 0, 0, 1, 1, 1, 1, 1, 0),
            "",
            &[],
        );
        assert!(handle(
            &mut state,
            &event(event::MODE_DAMAGE, PLAYER, &[int_arg(1)])
        )
        .is_allowed());
        // Taking damage stays blocked even when the member may hit back.
        assert_eq!(
            handle(&mut state, &event(event::MODE_DAMAGE, PLAYER, &[int_arg(0)])).verdict,
            verdict::CANCEL
        );
    }

    #[test]
    fn staff_items_cannot_be_dropped_but_ordinary_ones_can() {
        let mut state = StaffState::default();
        configure(&mut state, defaults(), "", &[]);
        enable(&mut state);

        let dropped = handle(
            &mut state,
            &event(event::MODE_DROP, PLAYER, &[text_arg("freeze")]),
        );
        assert_eq!(dropped.verdict, verdict::CANCEL);
        assert_eq!(
            first(&dropped, staff_effect::MESSAGE).args[1].as_text(),
            Some(key::CANNOT_DROP)
        );

        assert!(handle(
            &mut state,
            &event(event::MODE_DROP, PLAYER, &[text_arg("")])
        )
        .is_allowed());
    }

    #[test]
    fn inventory_rules_protect_the_member_and_anyone_looking_at_them() {
        let mut state = StaffState::default();
        configure(&mut state, defaults(), "", &[]);
        enable(&mut state);

        let own = handle(
            &mut state,
            &event(
                event::MODE_INVENTORY,
                PLAYER,
                &[int_arg(1), int_arg(1), int_arg(1), int_arg(1)],
            ),
        );
        assert_eq!(own.verdict, verdict::CANCEL);
        assert_eq!(own.reason.as_deref(), Some(reason::ITEMS_LOCKED));

        let peeked = handle(
            &mut state,
            &event(
                event::MODE_INVENTORY,
                OTHER,
                &[int_arg(1), int_arg(0), int_arg(0), int_arg(1)],
            ),
        );
        assert_eq!(peeked.verdict, verdict::CANCEL);
        assert_eq!(peeked.reason.as_deref(), Some(reason::ITEM_PROTECTED));

        assert!(handle(
            &mut state,
            &event(
                event::MODE_INVENTORY,
                OTHER,
                &[int_arg(0), int_arg(0), int_arg(0), int_arg(1)],
            )
        )
        .is_allowed());
        // A normal player moving a normal item is not the core's business.
        assert!(handle(
            &mut state,
            &event(
                event::MODE_INVENTORY,
                OTHER,
                &[int_arg(1), int_arg(0), int_arg(1), int_arg(0)],
            )
        )
        .is_allowed());
    }

    #[test]
    fn physical_triggers_are_blocked_on_duty_only() {
        let mut state = StaffState::default();
        configure(&mut state, defaults(), "", &[]);
        enable(&mut state);

        assert_eq!(
            handle(&mut state, &event(event::MODE_PHYSICAL, PLAYER, &[])).verdict,
            verdict::CANCEL
        );
        assert_eq!(
            handle(&mut state, &event(event::MODE_PHYSICAL, OTHER, &[])).verdict,
            verdict::ALLOW
        );
    }

    #[test]
    fn pickups_follow_the_vanish_bit_while_on_duty() {
        let mut state = StaffState::default();
        configure(&mut state, defaults(), "", &[]);
        enable(&mut state);
        assert!(state.is_vanished(PLAYER));

        // Staff mode vanishes the member on entry, so an item on the floor stays there.
        assert_eq!(
            handle(&mut state, &event(event::MODE_PICKUP, PLAYER, &[])).verdict,
            verdict::CANCEL
        );
        assert_eq!(
            handle(&mut state, &event(event::MODE_PICKUP, OTHER, &[])).verdict,
            verdict::ALLOW
        );

        // A member who chose to be visible again picks items up like anyone else.
        state.publish_vanish(PLAYER, false);
        assert_eq!(
            handle(&mut state, &event(event::MODE_PICKUP, PLAYER, &[])).verdict,
            verdict::ALLOW
        );
    }

    #[test]
    fn quitting_releases_the_mode_without_touching_the_inventory() {
        let mut state = StaffState::default();
        configure(&mut state, defaults(), "", &[]);
        enable(&mut state);

        let quit = handle(
            &mut state,
            &event(event::MODE_QUIT, PLAYER, &[text_arg("Alex")]),
        );

        assert!(!state.mode.is_active(PLAYER));
        assert_eq!(state_value(&quit, domain::STAFF_MODE), Some(0));
        assert!(!has(&quit, effect::MODE_SNAPSHOT));
        assert!(!has(&quit, effect::MODE_EXIT));
    }

    #[test]
    fn only_members_on_duty_are_restricted() {
        let mut state = StaffState::default();
        configure(&mut state, defaults(), "/staff", &[]);

        for kind in [
            event::MODE_COMMAND,
            event::MODE_BUILD,
            event::MODE_DAMAGE,
            event::MODE_DROP,
            event::MODE_PHYSICAL,
            event::MODE_PICKUP,
        ] {
            let decision = handle(&mut state, &event(kind, OTHER, &[text_arg("freeze")]));
            assert_eq!(decision.verdict, verdict::ALLOW, "kind {kind:#06x}");
        }
    }

    #[test]
    fn staff_mode_kinds_are_routed_and_unknown_ones_pass_through() {
        assert!(owns(event::MODE_SET));
        assert!(owns(event::MODE_CONFIG));
        assert!(owns(event::MODE_QUIT));
        assert!(!owns(staff::event::SET_VANISH));
        assert!(staff::is_staff_kind(event::MODE_SET), "interval must stay inside Staff");

        let mut state = StaffState::default();
        let decision = handle(&mut state, &event(0x014f, PLAYER, &[]));
        assert!(decision.is_allowed());
        assert_eq!(decision.reason.as_deref(), Some(reason::UNKNOWN));
    }

    #[test]
    fn the_loadout_registry_ignores_malformed_entries() {
        let mut state = StaffState::default();
        configure(
            &mut state,
            defaults(),
            "",
            &["freeze:1", "broken", "vanish:-2", "compass:8", "nocolon"],
        );

        let loadout = &state.mode.config().loadout;
        assert_eq!(loadout.len(), 2);
        assert_eq!(loadout[0].encoded(), "freeze:1");
        assert_eq!(loadout[1].encoded(), "compass:8");
    }
}
