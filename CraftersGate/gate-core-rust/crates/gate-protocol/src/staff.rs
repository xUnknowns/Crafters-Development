//! CraftersStaff domain: vanish, freeze, staff chat and freeze chat.
//!
//! This module owns the *state* those three features need. Java keeps no authority: it captures
//! the event, ships an envelope and applies whatever comes back. Everything that decides whether
//! something is blocked (or who has to see a message) lives here.
//!
//! ## Why the state is here
//!
//! Vanish, freeze and staff chat are all "remember who is in which set" problems, and a set that
//! lives in two places drifts. Keeping the sets in the core also means the rules that read them
//! (a frozen player cannot move, a vanished player cannot be targeted) are unit-testable without
//! a server, which is the whole point of the bridge.
//!
//! ## What Java still owns
//!
//! Two things, both infrastructure rather than policy:
//!
//! * Turning a `flags` bit into a decision input. Permissions are resolved once by Java, so the
//!   core never calls back into Bukkit.
//! * Applying effects. The core returns [`Effect`] values and never touches the world, which is
//!   what keeps every server mutation on the main thread.
//!
//! The one piece of state Java mirrors is a read-only cache used by code that must answer
//! synchronously (`isVanished` in a menu render). It is fed exclusively by [`effect::STATE`]
//! effects, so it can lag a tick but it can never disagree.

use std::collections::{HashMap, HashSet};

use crate::wire::{Arg, Decision, Effect, Envelope, Subject};

/// Pre-resolved conditions this domain reads out of [`Envelope::flags`].
///
/// Bits start at 8 so they can share a word with `engine::flags`, whose bits 0..2 mean something
/// else entirely. A collision would silently freeze a vanished player.
pub mod perm {
    /// The subject is allowed to see vanished players.
    pub const VANISH_VIEW: u32 = 1 << 8;
    /// The subject hides even from holders of [`VANISH_VIEW`].
    pub const VANISH_TOTAL: u32 = 1 << 9;
    /// The subject cannot be frozen.
    pub const FREEZE_BYPASS: u32 = 1 << 10;
}

/// Events owned by this domain. The range starts at `0x0100` so it never overlaps the base
/// engine, and it is contiguous so routing is a single range test.
pub mod event {
    /// `args: Int(enabled), Int(silent), Text(name)`.
    pub const SET_VANISH: u16 = 0x0100;
    /// `args: Int(silent), Text(name)`.
    pub const TOGGLE_VANISH: u16 = 0x0101;
    /// `args: Int(enabled), Text(staffUuid), Text(staffName), Text(targetName)`.
    pub const SET_FREEZE: u16 = 0x0102;
    /// `args: Int(enabled), Text(name)`.
    pub const SET_STAFF_CHAT: u16 = 0x0103;
    /// `args: Text(name)`.
    pub const TOGGLE_STAFF_CHAT: u16 = 0x0104;
    /// `args: Text(message), Text(name)`.
    pub const STAFF_CHAT_MESSAGE: u16 = 0x0105;
    /// `args: Text(targetUuid), Text(targetName), Text(message), Text(name)`.
    pub const FREEZE_CHAT: u16 = 0x0106;
    /// No arguments: drops the subject's binding to a frozen player.
    pub const CLEAR_CHAT_TARGET: u16 = 0x0107;

    /// `args: Text(name)`.
    pub const PLAYER_JOIN: u16 = 0x0110;
    /// `args: Text(name)`.
    pub const PLAYER_QUIT: u16 = 0x0111;
    /// No arguments: the caller already holds both positions.
    pub const MOVE: u16 = 0x0112;
    pub const INTERACT: u16 = 0x0113;
    pub const BLOCK_BREAK: u16 = 0x0114;
    pub const BLOCK_PLACE: u16 = 0x0115;
    pub const DAMAGE_TAKEN: u16 = 0x0116;
    /// `args: Text(name)`.
    pub const DAMAGE_DEALT: u16 = 0x0117;
    /// `args: Text(command)`.
    pub const COMMAND: u16 = 0x0118;
    /// `args: Text(message), Text(name)`.
    pub const CHAT: u16 = 0x0119;
    pub const PICKUP: u16 = 0x011a;
    pub const MOB_TARGET: u16 = 0x011b;
    /// `args: Int(vanished), Text(name)` - rehydrates persisted state on login.
    pub const RESTORE: u16 = 0x011c;

    /// `args: Int(invisibleToMobs), Int(banOnQuit), Text(banCommand)`.
    pub const CONFIG: u16 = 0x0130;
}

/// Effects this domain asks the satellite to apply.
pub mod effect {
    /// `args: Text(recipient), Text(key), Text(target), Text(staff), Text(body)`.
    ///
    /// The recipient is an empty string for "the subject" and a UUID otherwise, so one handler
    /// covers both the direct and the addressed form. Resolved by the satellite against its own
    /// `messages.yml`, so the core never owns a user-facing string.
    pub const MESSAGE: u16 = 0x0100;
    /// Same payload, addressed to `args[0]`. Kept as its own kind so a satellite can tell them
    /// apart when debugging a payload; the two share a handler.
    pub const MESSAGE_TO: u16 = 0x0101;
    /// Hide the subject from everyone who may not see vanished players.
    pub const VANISH_HIDE: u16 = 0x0102;
    /// Show the subject again to everyone.
    pub const VANISH_SHOW: u16 = 0x0103;
    /// Hide every currently vanished player from the subject, who just joined.
    pub const VANISH_SYNC_ON_JOIN: u16 = 0x0104;
    /// `args: Text(staffName)` - block flight, lock the position, start the recurring notice.
    pub const FREEZE_LOCK: u16 = 0x0110;
    /// `args: Text(staffName)` - release the position and stop the recurring notice.
    pub const FREEZE_UNLOCK: u16 = 0x0111;
    /// `args: Text(speaker), Text(message), Text(other), Text(mode)`.
    ///
    /// `mode` is `to_freezer` (the frozen player speaks, only the staff reads it) or `to_both`
    /// (the staff speaks, both read it). `other` may be empty, which is the "staff is gone"
    /// case the satellite resolves with its own fallback message.
    pub const FREEZE_CHAT_ROUTE: u16 = 0x0112;
    /// `args: Text(message), Text(name)`.
    pub const STAFF_CHAT_BROADCAST: u16 = 0x0113;
    /// `args: Int(domain), Int(value), Text(uuid), Text(detail)` - mirrors one state bit into
    /// the satellite cache. A decision that changes state must carry one.
    pub const STATE: u16 = 0x0114;
    /// `args: Text(command)` - dispatched by the console, on the main thread.
    pub const RUN_CONSOLE_COMMAND: u16 = 0x0115;
}

/// Domains carried by [`effect::STATE`].
pub mod domain {
    pub const VANISH: i64 = 1;
    pub const FROZEN: i64 = 2;
    pub const STAFF_CHAT: i64 = 3;
    /// `detail` holds the frozen player the staff is talking to.
    pub const CHAT_TARGET: i64 = 4;
    /// The subject is on duty. Owned by [`crate::staff_mode`], published through this effect so
    /// the satellite has a single place to mirror state from.
    pub const STAFF_MODE: i64 = 5;
}

/// Message keys used by this domain. They map one to one onto `CraftersStaff/messages.yml`;
/// nothing here is a sentence.
mod key {
    pub const VANISH_ENABLED: &str = "vanish.enabled";
    pub const VANISH_DISABLED: &str = "vanish.disabled";
    pub const FREEZE_FROZEN: &str = "freeze.frozen";
    pub const FREEZE_UNFROZEN: &str = "freeze.unfrozen";
    pub const FREEZE_ALREADY: &str = "freeze.already-frozen";
    pub const FREEZE_NOT_FROZEN: &str = "freeze.not-frozen";
    pub const FREEZE_BYPASS: &str = "freeze.bypass";
    pub const FREEZE_ATTACK: &str = "freeze.attempt-attack";
    pub const FREEZE_COMMAND: &str = "freeze.attempt-command";
    pub const FREEZE_NOT_FREEZER: &str = "freeze.freezerchat-not-freezer";
    pub const FREEZE_CHAT_ENTERED: &str = "freeze-chat.entered";
    pub const FREEZE_CHAT_LEFT: &str = "freeze-chat.target-left";
    pub const STAFF_CHAT_ENABLED: &str = "staff-chat.enabled";
    pub const STAFF_CHAT_DISABLED: &str = "staff-chat.disabled";
}

/// Decisions the core can reach on its own. They double as diagnostic reasons.
mod reason {
    pub const ALREADY_TRUE: &str = "staff.state.already_true";
    pub const ALREADY_FALSE: &str = "staff.state.already_false";
    pub const BYPASSED: &str = "staff.rule.freeze_bypass";
    pub const FROZEN: &str = "staff.rule.frozen";
    pub const VANISHED: &str = "staff.rule.vanished";
    pub const NOT_FREEZER: &str = "staff.rule.not_freezer";
    pub const UNKNOWN: &str = "staff.event.unknown";
}

/// Runtime rules Java cannot own because they change with the server configuration.
#[derive(Debug, Clone, Default, PartialEq, Eq)]
pub struct StaffConfig {
    /// Mobs ignore vanished players. Defaults to `false`, which is what the previous build did:
    /// it read `vanish-mode.invisible-to-mobs`, a path its own `config.yml` never defined.
    pub invisible_to_mobs: bool,
    /// Run a command from the console when a frozen player disconnects.
    pub ban_on_quit: bool,
    /// The command itself, with `%player%` and `%player_name%` already expanded by the caller.
    pub ban_command: String,
}

/// Everything the four features remember. Cheap to clone: it holds one entry per player that is
/// currently vanished, frozen or in a chat, not one per online player.
#[derive(Debug, Clone, Default)]
pub struct StaffState {
    vanished: HashSet<Subject>,
    /// Frozen player -> the staff member who froze them, if the freeze came from a player.
    frozen: HashMap<Subject, Option<Subject>>,
    staff_chat: HashSet<Subject>,
    /// Staff -> the frozen player they are chatting with.
    chatter: HashMap<Subject, Subject>,
    config: StaffConfig,
    /// Staff mode: sessions, loadout and protections. Lives in its own module but shares this
    /// state so a single pass can publish both bits without a second lock.
    pub(crate) mode: crate::staff_mode::ModeState,
    /// TPS and mining alerts. Same reasoning: one state, one commit.
    pub(crate) alerts: crate::alerts::AlertState,
}

impl StaffState {
    /// True when this subject is invisible to regular players.
    pub fn is_vanished(&self, subject: Subject) -> bool {
        self.vanished.contains(&subject)
    }

    /// True when this subject is frozen.
    pub fn is_frozen(&self, subject: Subject) -> bool {
        self.frozen.contains_key(&subject)
    }

    /// The staff member who froze `subject`, when it was a player.
    pub fn freezer_of(&self, subject: Subject) -> Option<Subject> {
        self.frozen.get(&subject).copied().flatten()
    }

    /// True when this subject has staff chat mode enabled.
    pub fn in_staff_chat(&self, subject: Subject) -> bool {
        self.staff_chat.contains(&subject)
    }

    /// Everyone currently vanished. Used by the join sync effect.
    pub fn vanished(&self) -> impl Iterator<Item = Subject> + '_ {
        self.vanished.iter().copied()
    }

    /// Number of vanished players, for tests and diagnostics.
    pub fn vanished_count(&self) -> usize {
        self.vanished.len()
    }

    pub fn config(&self) -> &StaffConfig {
        &self.config
    }

    /// The staff-mode half of the state.
    pub fn mode(&self) -> &crate::staff_mode::ModeState {
        &self.mode
    }

    /// True when this subject is on duty.
    pub fn is_in_mode(&self, subject: Subject) -> bool {
        self.mode.is_active(subject)
    }

    /// Flips the vanish bit and returns the effects that publish it.
    ///
    /// Both this module and [`crate::staff_mode`] need it: staff mode vanishes on the way in and
    /// restores the previous visibility on the way out, and each caller adds its own feedback.
    pub(crate) fn publish_vanish(&mut self, subject: Subject, enabled: bool) -> Vec<Effect> {
        let mut effects = Vec::with_capacity(2);
        if enabled {
            self.vanished.insert(subject);
            effects.push(state_effect(domain::VANISH, 1, subject, ""));
            effects.push(Effect::new(effect::VANISH_HIDE));
        } else {
            self.vanished.remove(&subject);
            effects.push(state_effect(domain::VANISH, 0, subject, ""));
            effects.push(Effect::new(effect::VANISH_SHOW));
        }
        effects
    }
}

/// True for every kind this module answers. Everything else falls through to the base engine.
pub fn is_staff_kind(kind: u16) -> bool {
    // The records domain (`crate::records`) lives inside the numeric Staff window but keeps its
    // own state and its own pool, so it is excluded here instead of being answered twice.
    (0x0100..=0x01FF).contains(&kind) && !crate::records::is_store_kind(kind)
}

/// Applies one envelope to `state` and returns what the satellite must do.
///
/// Unknown kinds inside the Staff range resolve to [`Decision::allow`] with a diagnostic reason:
/// the core must never suppress an event it does not understand, because the satellite may be
/// newer than the core.
pub fn handle(state: &mut StaffState, envelope: &Envelope) -> Decision {
    // Staff mode owns its own range inside the Staff window and reads the same state.
    if crate::staff_mode::owns(envelope.kind) {
        return crate::staff_mode::handle(state, envelope);
    }
    // Alerts keep their own range too; neither module can see the other's kinds.
    if crate::alerts::owns(envelope.kind) {
        return crate::alerts::handle(state, envelope);
    }

    match envelope.kind {
        event::SET_VANISH => set_vanish(state, envelope, arg_int(envelope, 0) != 0, arg_int(envelope, 1) != 0),
        event::TOGGLE_VANISH => {
            let enabled = !state.is_vanished(envelope.subject);
            set_vanish(state, envelope, enabled, arg_int(envelope, 0) != 0)
        }
        event::SET_FREEZE => set_freeze(state, envelope, arg_int(envelope, 0) != 0),
        event::SET_STAFF_CHAT => {
            set_staff_chat(state, envelope, arg_int(envelope, 0) != 0)
        }
        event::TOGGLE_STAFF_CHAT => {
            let enabled = !state.in_staff_chat(envelope.subject);
            set_staff_chat(state, envelope, enabled)
        }
        event::STAFF_CHAT_MESSAGE => Decision::allow(envelope.seq).with_effect(broadcast_effect(
            arg_text(envelope, 0),
            arg_text(envelope, 1),
        )),
        event::FREEZE_CHAT => freeze_chat_command(state, envelope),
        event::CLEAR_CHAT_TARGET => {
            let removed = state.chatter.remove(&envelope.subject);
            Decision::allow(envelope.seq).with_effect(state_effect(
                domain::CHAT_TARGET,
                0,
                envelope.subject,
                &removed.map(subject_text).unwrap_or_default(),
            ))
        }
        event::PLAYER_JOIN => player_join(state, envelope),
        event::PLAYER_QUIT => player_quit(state, envelope),
        event::MOVE => veto_if_frozen(state, envelope, reason::FROZEN),
        event::INTERACT | event::BLOCK_BREAK | event::BLOCK_PLACE | event::DAMAGE_TAKEN => {
            veto_if_frozen(state, envelope, reason::FROZEN)
        }
        event::DAMAGE_DEALT => {
            if state.is_frozen(envelope.subject) {
                Decision::cancel(envelope.seq, reason::FROZEN)
                    .with_effect(message_effect(key::FREEZE_ATTACK, arg_text(envelope, 0)))
            } else {
                Decision::allow(envelope.seq)
            }
        }
        event::COMMAND => {
            if state.is_frozen(envelope.subject) {
                Decision::cancel(envelope.seq, reason::FROZEN)
                    .with_effect(message_effect(key::FREEZE_COMMAND, arg_text(envelope, 0)))
            } else {
                Decision::allow(envelope.seq)
            }
        }
        event::CHAT => chat(state, envelope),
        event::PICKUP => {
            if state.is_vanished(envelope.subject) {
                Decision::cancel(envelope.seq, reason::VANISHED)
            } else {
                Decision::allow(envelope.seq)
            }
        }
        event::MOB_TARGET => {
            if state.is_vanished(envelope.subject) && state.config.invisible_to_mobs {
                Decision::cancel(envelope.seq, reason::VANISHED)
            } else {
                Decision::allow(envelope.seq)
            }
        }
        event::RESTORE => restore(state, envelope),
        event::CONFIG => {
            state.config.invisible_to_mobs = arg_int(envelope, 0) != 0;
            state.config.ban_on_quit = arg_int(envelope, 1) != 0;
            state.config.ban_command = arg_text(envelope, 2).to_owned();
            Decision::allow(envelope.seq)
        }
        _ => Decision::allow(envelope.seq).with_reason(reason::UNKNOWN),
    }
}

// ---------------------------------------------------------------------------------------------
// Vanish
// ---------------------------------------------------------------------------------------------

fn set_vanish(state: &mut StaffState, envelope: &Envelope, enabled: bool, silent: bool) -> Decision {
    let subject = envelope.subject;
    if state.is_vanished(subject) == enabled {
        // Idempotent: repeating a state change must not replay its feedback.
        return Decision::allow(envelope.seq).with_reason(if enabled {
            reason::ALREADY_TRUE
        } else {
            reason::ALREADY_FALSE
        });
    }

    let name = arg_text(envelope, 2);
    let mut decision = Decision::allow(envelope.seq);

    decision.effects.extend(state.publish_vanish(subject, enabled));
    if !silent {
        let key = if enabled {
            key::VANISH_ENABLED
        } else {
            key::VANISH_DISABLED
        };
        decision.effects.push(message_effect(key, name));
    }

    decision
}

fn restore(state: &mut StaffState, envelope: &Envelope) -> Decision {
    let vanished = arg_int(envelope, 0) != 0;
    let mut decision = Decision::allow(envelope.seq);

    if vanished {
        // The player already saw the feedback when vanish was first enabled, so this path
        // republishes state and visibility only.
        state.vanished.insert(envelope.subject);
        decision
            .effects
            .push(state_effect(domain::VANISH, 1, envelope.subject, ""));
        decision.effects.push(Effect::new(effect::VANISH_HIDE));
    } else {
        state.vanished.remove(&envelope.subject);
        decision
            .effects
            .push(state_effect(domain::VANISH, 0, envelope.subject, ""));
    }

    decision
}

fn player_join(state: &mut StaffState, envelope: &Envelope) -> Decision {
    let mut decision = Decision::allow(envelope.seq);

    if state.vanished_count() > 0 {
        decision
            .effects
            .push(Effect::new(effect::VANISH_SYNC_ON_JOIN));
    }
    if state.is_vanished(envelope.subject) {
        decision.effects.push(Effect::new(effect::VANISH_HIDE));
    }

    decision
}

// ---------------------------------------------------------------------------------------------
// Freeze
// ---------------------------------------------------------------------------------------------

fn set_freeze(state: &mut StaffState, envelope: &Envelope, enabled: bool) -> Decision {
    let subject = envelope.subject;
    let staff = parse_subject(arg_text(envelope, 1));
    // A freeze issued from the console has no staff UUID. The zero subject is the sentinel the
    // satellite maps back to its console sender, so the feedback still has somewhere to go.
    let recipient = Some(staff.unwrap_or(Subject::ZERO));
    let staff_name = arg_text(envelope, 2);
    let target_name = arg_text(envelope, 3);

    if enabled && envelope.flags & perm::FREEZE_BYPASS != 0 {
        return Decision::cancel(envelope.seq, reason::BYPASSED).with_effect(message_to_effect(
            recipient,
            key::FREEZE_BYPASS,
            target_name,
            staff_name,
        ));
    }

    if state.is_frozen(subject) == enabled {
        let key = if enabled {
            key::FREEZE_ALREADY
        } else {
            key::FREEZE_NOT_FROZEN
        };
        return Decision::cancel(envelope.seq, reason::ALREADY_TRUE).with_effect(message_to_effect(
            recipient,
            key,
            target_name,
            staff_name,
        ));
    }

    let mut decision = Decision::allow(envelope.seq);

    if enabled {
        let previous = state.frozen.insert(subject, staff);
        // A re-freeze must not leave the old staff member bound to the chat.
        if let Some(Some(old)) = previous {
            state.chatter.remove(&old);
        }
        if let Some(staff) = staff {
            state.chatter.insert(staff, subject);
            decision.effects.push(state_effect(
                domain::CHAT_TARGET,
                1,
                staff,
                &subject_text(subject),
            ));
        }

        decision
            .effects
            .push(state_effect(
                domain::FROZEN,
                1,
                subject,
                &staff.map(subject_text).unwrap_or_default(),
            ));
        decision
            .effects
            .push(Effect::new(effect::FREEZE_LOCK).with_arg(Arg::Text(staff_name.to_owned())));
        decision.effects.push(message_to_effect(
            recipient,
            key::FREEZE_FROZEN,
            target_name,
            staff_name,
        ));
        if staff.is_some() {
            decision.effects.push(message_to_effect(
                recipient,
                key::FREEZE_CHAT_ENTERED,
                target_name,
                staff_name,
            ));
        }
    } else {
        let previous = state.frozen.remove(&subject);
        if let Some(Some(freezer)) = previous {
            state.chatter.remove(&freezer);
            decision.effects.push(state_effect(
                domain::CHAT_TARGET,
                0,
                freezer,
                "",
            ));
        }

        decision
            .effects
            .push(state_effect(domain::FROZEN, 0, subject, ""));
        decision
            .effects
            .push(Effect::new(effect::FREEZE_UNLOCK).with_arg(Arg::Text(staff_name.to_owned())));
        decision.effects.push(message_to_effect(
            recipient,
            key::FREEZE_UNFROZEN,
            target_name,
            staff_name,
        ));
    }

    decision
}

fn veto_if_frozen(state: &StaffState, envelope: &Envelope, code: &str) -> Decision {
    if state.is_frozen(envelope.subject) {
        Decision::cancel(envelope.seq, code)
    } else {
        Decision::allow(envelope.seq)
    }
}

fn player_quit(state: &mut StaffState, envelope: &Envelope) -> Decision {
    let subject = envelope.subject;
    let name = arg_text(envelope, 0);
    let mut decision = Decision::allow(envelope.seq);

    if let Some(freezer) = state.frozen.remove(&subject) {
        decision
            .effects
            .push(state_effect(domain::FROZEN, 0, subject, ""));
        if let Some(freezer) = freezer {
            decision.effects.push(message_to_effect(
                Some(freezer),
                key::FREEZE_CHAT_LEFT,
                name,
                "",
            ));
        }

        if state.config.ban_on_quit && !state.config.ban_command.trim().is_empty() {
            decision
                .effects
                .push(Effect::new(effect::RUN_CONSOLE_COMMAND).with_arg(Arg::Text(
                    expand(&state.config.ban_command, name),
                )));
        }
    }

    // If the player was the frozen side of a chat, tell the staff member.
    if let Some(staff) = state
        .chatter
        .iter()
        .find(|(_, victim)| **victim == subject)
        .map(|(staff, _)| *staff)
    {
        state.chatter.remove(&staff);
        decision.effects.push(state_effect(
            domain::CHAT_TARGET,
            0,
            staff,
            &subject_text(subject),
        ));
        decision.effects.push(message_to_effect(
            Some(staff),
            key::FREEZE_CHAT_LEFT,
            name,
            "",
        ));
    }

    if state.vanished.remove(&subject) {
        decision
            .effects
            .push(state_effect(domain::VANISH, 0, subject, ""));
    }
    if state.staff_chat.remove(&subject) {
        decision.effects.push(state_effect(
            domain::STAFF_CHAT,
            0,
            subject,
            "",
        ));
    }
    // A staff member leaving must not keep a chat binding either.
    if state.chatter.remove(&subject).is_some() {
        decision.effects.push(state_effect(
            domain::CHAT_TARGET,
            0,
            subject,
            "",
        ));
    }

    decision
}

// ---------------------------------------------------------------------------------------------
// Chat
// ---------------------------------------------------------------------------------------------

fn chat(state: &StaffState, envelope: &Envelope) -> Decision {
    let subject = envelope.subject;
    let message = arg_text(envelope, 0);
    let name = arg_text(envelope, 1);

    if state.is_frozen(subject) {
        let freezer = state.freezer_of(subject);
        return Decision::cancel(envelope.seq, reason::FROZEN).with_effect(
            Effect::new(effect::FREEZE_CHAT_ROUTE)
                .with_arg(Arg::Text(name.to_owned()))
                .with_arg(Arg::Text(message.to_owned()))
                .with_arg(Arg::Text(
                    freezer.map(subject_text).unwrap_or_default(),
                ))
                .with_arg(Arg::Text("to_freezer".to_owned())),
        );
    }

    if let Some(victim) = state.chatter.get(&subject).copied() {
        return Decision::cancel(envelope.seq, reason::FROZEN).with_effect(
            Effect::new(effect::FREEZE_CHAT_ROUTE)
                .with_arg(Arg::Text(name.to_owned()))
                .with_arg(Arg::Text(message.to_owned()))
                .with_arg(Arg::Text(subject_text(victim)))
                .with_arg(Arg::Text("to_both".to_owned())),
        );
    }

    if state.in_staff_chat(subject) {
        return Decision::cancel(envelope.seq, "staff.rule.staff_chat")
            .with_effect(broadcast_effect(message, name));
    }

    Decision::allow(envelope.seq)
}

fn freeze_chat_command(state: &StaffState, envelope: &Envelope) -> Decision {
    let target = parse_subject(arg_text(envelope, 0));
    let target_name = arg_text(envelope, 1);
    let message = arg_text(envelope, 2);
    let name = arg_text(envelope, 3);

    let Some(target) = target else {
        return Decision::cancel(envelope.seq, reason::NOT_FREEZER).with_effect(message_effect(
            key::FREEZE_NOT_FROZEN,
            target_name,
        ));
    };

    if !state.is_frozen(target) {
        return Decision::cancel(envelope.seq, reason::NOT_FREEZER).with_effect(message_effect(
            key::FREEZE_NOT_FROZEN,
            target_name,
        ));
    }

    if state.freezer_of(target) != Some(envelope.subject) {
        return Decision::cancel(envelope.seq, reason::NOT_FREEZER)
            .with_effect(message_effect(key::FREEZE_NOT_FREEZER, target_name));
    }

    Decision::allow(envelope.seq).with_effect(
        Effect::new(effect::FREEZE_CHAT_ROUTE)
            .with_arg(Arg::Text(name.to_owned()))
            .with_arg(Arg::Text(message.to_owned()))
            .with_arg(Arg::Text(subject_text(target)))
            .with_arg(Arg::Text("to_both".to_owned())),
    )
}

fn set_staff_chat(state: &mut StaffState, envelope: &Envelope, enabled: bool) -> Decision {
    let subject = envelope.subject;
    if state.in_staff_chat(subject) == enabled {
        return Decision::allow(envelope.seq);
    }

    let name = arg_text(envelope, 1);
    let mut decision = Decision::allow(envelope.seq);
    if enabled {
        state.staff_chat.insert(subject);
        decision
            .effects
            .push(state_effect(domain::STAFF_CHAT, 1, subject, ""));
        decision
            .effects
            .push(message_effect(key::STAFF_CHAT_ENABLED, name));
    } else {
        state.staff_chat.remove(&subject);
        decision
            .effects
            .push(state_effect(domain::STAFF_CHAT, 0, subject, ""));
        decision
            .effects
            .push(message_effect(key::STAFF_CHAT_DISABLED, name));
    }
    decision
}

// ---------------------------------------------------------------------------------------------
// Effect and argument helpers
// ---------------------------------------------------------------------------------------------

pub(crate) fn message_effect(key: &str, target: &str) -> Effect {
    Effect::new(effect::MESSAGE)
        .with_arg(Arg::Text(String::new()))
        .with_arg(Arg::Text(key.to_owned()))
        .with_arg(Arg::Text(target.to_owned()))
        .with_arg(Arg::Text(String::new()))
        .with_arg(Arg::Text(String::new()))
}

fn message_to_effect(to: Option<Subject>, key: &str, target: &str, staff: &str) -> Effect {
    Effect::new(effect::MESSAGE_TO)
        .with_arg(Arg::Text(to.map(subject_text).unwrap_or_default()))
        .with_arg(Arg::Text(key.to_owned()))
        .with_arg(Arg::Text(target.to_owned()))
        .with_arg(Arg::Text(staff.to_owned()))
        .with_arg(Arg::Text(String::new()))
}

fn broadcast_effect(message: &str, name: &str) -> Effect {
    Effect::new(effect::STAFF_CHAT_BROADCAST)
        .with_arg(Arg::Text(message.to_owned()))
        .with_arg(Arg::Text(name.to_owned()))
}

pub(crate) fn state_effect(domain: i64, value: i64, subject: Subject, detail: &str) -> Effect {
    Effect::new(effect::STATE)
        .with_arg(Arg::Int(domain))
        .with_arg(Arg::Int(value))
        .with_arg(Arg::Text(subject_text(subject)))
        .with_arg(Arg::Text(detail.to_owned()))
}

fn arg_int(envelope: &Envelope, index: usize) -> i64 {
    envelope
        .args
        .get(index)
        .and_then(|arg| arg.as_int())
        .unwrap_or(0)
}

fn arg_text(envelope: &Envelope, index: usize) -> &str {
    envelope
        .args
        .get(index)
        .and_then(|arg| arg.as_text())
        .unwrap_or("")
}

/// Expands the two placeholders the previous build supported in `ban-on-quit.command`.
fn expand(template: &str, name: &str) -> String {
    template
        .replace("%player%", name)
        .replace("%player_name%", name)
}

/// Parses a dashed or undashed UUID into its two 64-bit halves.
///
/// Hand-rolled so the core keeps zero dependencies and the wire format never has to know about
/// Java's `UUID` layout beyond "two longs".
pub fn parse_subject(text: &str) -> Option<Subject> {
    let mut digits = String::with_capacity(32);
    for byte in text.bytes() {
        match byte {
            b'-' => {}
            b'0'..=b'9' | b'a'..=b'f' | b'A'..=b'F' => digits.push(byte as char),
            _ => return None,
        }
    }
    if digits.len() != 32 {
        return None;
    }
    let high = u64::from_str_radix(&digits[..16], 16).ok()?;
    let low = u64::from_str_radix(&digits[16..], 16).ok()?;
    Some(Subject { high, low })
}

/// Renders a subject as a canonical UUID, which is what Java's `UUID.fromString` expects.
pub fn subject_text(subject: Subject) -> String {
    format!(
        "{:08x}-{:04x}-{:04x}-{:04x}-{:012x}",
        subject.high >> 32,
        (subject.high >> 16) & 0xffff,
        subject.high & 0xffff,
        subject.low >> 48,
        subject.low & 0x0000_ffff_ffff_ffff
    )
}

pub(crate) trait WithReason {
    fn with_reason(self, code: &str) -> Self;
}

impl WithReason for Decision {
    fn with_reason(mut self, code: &str) -> Self {
        self.reason = Some(code.to_owned());
        self
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::wire::verdict;

    const PLAYER: Subject = Subject { high: 0x1111, low: 0x2222 };
    const OTHER: Subject = Subject { high: 0x3333, low: 0x4444 };
    const STAFF: Subject = Subject { high: 0x5555, low: 0x6666 };

    fn text(value: &str) -> Arg {
        Arg::Text(value.to_owned())
    }

    fn int(value: i64) -> Arg {
        Arg::Int(value)
    }

    fn event(kind: u16, subject: Subject, args: &[Arg]) -> Envelope {
        let mut envelope = Envelope::new(9, kind, subject);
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

    fn first(decision: &Decision, kind: u16) -> &Effect {
        decision
            .effects
            .iter()
            .find(|effect| effect.kind == kind)
            .unwrap_or_else(|| panic!("missing effect {kind:#06x}"))
    }

    fn args_of(effect: &Effect) -> Vec<String> {
        effect
            .args
            .iter()
            .map(|arg| match arg {
                Arg::Text(value) => value.clone(),
                Arg::Int(value) => value.to_string(),
                other => format!("{other:?}"),
            })
            .collect()
    }

    fn state_value(decision: &Decision, domain_id: i64) -> Option<i64> {
        decision
            .effects
            .iter()
            .filter(|effect| effect.kind == effect::STATE)
            .find(|effect| effect.args[0].as_int() == Some(domain_id))
            .and_then(|effect| effect.args[1].as_int())
    }

    #[test]
    fn vanish_publishes_state_visibility_and_feedback() {
        let mut state = StaffState::default();
        let decision = handle(
            &mut state,
            &event(event::SET_VANISH, PLAYER, &[int(1), int(0), text("Alex")]),
        );

        assert!(decision.is_allowed());
        assert!(state.is_vanished(PLAYER));
        assert_eq!(state_value(&decision, domain::VANISH), Some(1));
        assert!(has(&decision, effect::VANISH_HIDE));
        assert_eq!(
            first(&decision, effect::MESSAGE).args[1].as_text(),
            Some(key::VANISH_ENABLED)
        );
    }

    #[test]
    fn vanish_is_idempotent_and_silent_skips_feedback() {
        let mut state = StaffState::default();
        handle(
            &mut state,
            &event(event::SET_VANISH, PLAYER, &[int(1), int(0), text("Alex")]),
        );

        let repeated = handle(
            &mut state,
            &event(event::SET_VANISH, PLAYER, &[int(1), int(0), text("Alex")]),
        );
        assert!(repeated.is_allowed());
        assert!(repeated.effects.is_empty(), "repeating a state must not replay it");

        handle(
            &mut state,
            &event(event::SET_VANISH, PLAYER, &[int(0), int(1), text("Alex")]),
        );
        assert!(!state.is_vanished(PLAYER));
    }

    #[test]
    fn a_vanished_player_cannot_pick_items_up() {
        let mut state = StaffState::default();
        handle(
            &mut state,
            &event(event::SET_VANISH, PLAYER, &[int(1), int(1), text("Alex")]),
        );

        let pickup = handle(&mut state, &event(event::PICKUP, PLAYER, &[]));
        let visible = handle(&mut state, &event(event::PICKUP, OTHER, &[]));

        assert_eq!(pickup.verdict, verdict::CANCEL);
        assert!(visible.is_allowed());
    }

    #[test]
    fn mobs_only_ignore_vanished_players_when_configured_to() {
        let mut state = StaffState::default();
        handle(
            &mut state,
            &event(event::SET_VANISH, PLAYER, &[int(1), int(1), text("Alex")]),
        );

        assert!(handle(&mut state, &event(event::MOB_TARGET, PLAYER, &[])).is_allowed());

        handle(
            &mut state,
            &event(event::CONFIG, PLAYER, &[int(1), int(0), text("")]),
        );
        assert_eq!(
            handle(&mut state, &event(event::MOB_TARGET, PLAYER, &[])).verdict,
            verdict::CANCEL
        );
    }

    #[test]
    fn a_freezing_staff_member_locks_the_target_and_opens_the_chat() {
        let mut state = StaffState::default();
        let decision = handle(
            &mut state,
            &event(
                event::SET_FREEZE,
                PLAYER,
                &[
                    int(1),
                    text(&subject_text(STAFF)),
                    text("Sam"),
                    text("Alex"),
                ],
            ),
        );

        assert!(decision.is_allowed());
        assert!(state.is_frozen(PLAYER));
        assert_eq!(state.freezer_of(PLAYER), Some(STAFF));
        assert!(has(&decision, effect::FREEZE_LOCK));
        assert_eq!(state_value(&decision, domain::FROZEN), Some(1));
        assert_eq!(state_value(&decision, domain::CHAT_TARGET), Some(1));
    }

    #[test]
    fn a_frozen_player_cannot_move_use_commands_or_attack() {
        let mut state = StaffState::default();
        handle(
            &mut state,
            &event(
                event::SET_FREEZE,
                PLAYER,
                &[int(1), text(&subject_text(STAFF)), text("Sam"), text("Alex")],
            ),
        );

        for (kind, wants_message) in [
            (event::MOVE, false),
            (event::INTERACT, false),
            (event::BLOCK_BREAK, false),
            (event::BLOCK_PLACE, false),
            (event::DAMAGE_TAKEN, false),
            (event::DAMAGE_DEALT, true),
            (event::COMMAND, true),
        ] {
            let decision = handle(&mut state, &event(kind, PLAYER, &[text("Alex")]));
            assert_eq!(decision.verdict, verdict::CANCEL, "kind {kind:#06x}");
            assert_eq!(has(&decision, effect::MESSAGE), wants_message, "kind {kind:#06x}");
        }

        assert!(handle(&mut state, &event(event::MOVE, OTHER, &[])).is_allowed());
    }

    #[test]
    fn a_bypass_holder_cannot_be_frozen() {
        let mut state = StaffState::default();
        let decision = handle(
            &mut state,
            &with_flags(
                event(
                    event::SET_FREEZE,
                    PLAYER,
                    &[int(1), text(&subject_text(STAFF)), text("Sam"), text("Alex")],
                ),
                perm::FREEZE_BYPASS,
            ),
        );

        assert_eq!(decision.verdict, verdict::CANCEL);
        assert!(!state.is_frozen(PLAYER));
        assert_eq!(
            first(&decision, effect::MESSAGE_TO).args[1].as_text(),
            Some(key::FREEZE_BYPASS)
        );
    }

    #[test]
    fn the_frozen_player_speaks_only_to_the_freezer() {
        let mut state = StaffState::default();
        handle(
            &mut state,
            &event(
                event::SET_FREEZE,
                PLAYER,
                &[int(1), text(&subject_text(STAFF)), text("Sam"), text("Alex")],
            ),
        );

        let chat = handle(
            &mut state,
            &event(event::CHAT, PLAYER, &[text("why am i frozen"), text("Alex")]),
        );

        assert_eq!(chat.verdict, verdict::CANCEL);
        let route = args_of(first(&chat, effect::FREEZE_CHAT_ROUTE));
        assert_eq!(route[0], "Alex");
        assert_eq!(route[1], "why am i frozen");
        assert_eq!(route[2], subject_text(STAFF));
        assert_eq!(route[3], "to_freezer");
    }

    #[test]
    fn the_freezer_reaches_the_frozen_player_and_the_new_freeze_closes_the_old_chat() {
        let mut state = StaffState::default();
        handle(
            &mut state,
            &event(
                event::SET_FREEZE,
                PLAYER,
                &[int(1), text(&subject_text(STAFF)), text("Sam"), text("Alex")],
            ),
        );

        let reply = handle(
            &mut state,
            &event(event::CHAT, STAFF, &[text("talking to you"), text("Sam")]),
        );
        assert_eq!(reply.verdict, verdict::CANCEL);
        let route = args_of(first(&reply, effect::FREEZE_CHAT_ROUTE));
        assert_eq!(route[2], subject_text(PLAYER));
        assert_eq!(route[3], "to_both");

        // Freezing someone else with the same staff member must not leave a stale binding.
        handle(
            &mut state,
            &event(
                event::SET_FREEZE,
                OTHER,
                &[int(1), text(&subject_text(STAFF)), text("Sam"), text("Robin")],
            ),
        );
        let stale = handle(&mut state, &event(event::CHAT, STAFF, &[text("hi"), text("Sam")]));
        let route = args_of(first(&stale, effect::FREEZE_CHAT_ROUTE));
        assert_eq!(route[2], subject_text(OTHER));
    }

    #[test]
    fn unfreezing_releases_the_chat_binding() {
        let mut state = StaffState::default();
        handle(
            &mut state,
            &event(
                event::SET_FREEZE,
                PLAYER,
                &[int(1), text(&subject_text(STAFF)), text("Sam"), text("Alex")],
            ),
        );

        let release = handle(
            &mut state,
            &event(
                event::SET_FREEZE,
                PLAYER,
                &[int(0), text(&subject_text(STAFF)), text("Sam"), text("Alex")],
            ),
        );

        assert!(!state.is_frozen(PLAYER));
        assert!(has(&release, effect::FREEZE_UNLOCK));
        assert_eq!(state_value(&release, domain::FROZEN), Some(0));
        assert!(handle(&mut state, &event(event::CHAT, STAFF, &[text("hi"), text("Sam")])).is_allowed());
    }

    #[test]
    fn staff_chat_toggles_and_broadcasts() {
        let mut state = StaffState::default();

        let on = handle(
            &mut state,
            &event(event::TOGGLE_STAFF_CHAT, STAFF, &[text("Sam")]),
        );
        assert!(state.in_staff_chat(STAFF));
        assert_eq!(state_value(&on, domain::STAFF_CHAT), Some(1));

        let chat = handle(
            &mut state,
            &event(event::CHAT, STAFF, &[text("hello team"), text("Sam")]),
        );
        assert_eq!(chat.verdict, verdict::CANCEL);
        assert_eq!(
            args_of(first(&chat, effect::STAFF_CHAT_BROADCAST)),
            vec!["hello team", "Sam"]
        );

        handle(
            &mut state,
            &event(event::TOGGLE_STAFF_CHAT, STAFF, &[text("Sam")]),
        );
        assert!(!state.in_staff_chat(STAFF));
        assert!(handle(&mut state, &event(event::CHAT, STAFF, &[text("hi"), text("Sam")])).is_allowed());
    }

    #[test]
    fn only_the_freezer_can_use_the_freeze_chat_command() {
        let mut state = StaffState::default();
        handle(
            &mut state,
            &event(
                event::SET_FREEZE,
                PLAYER,
                &[int(1), text(&subject_text(STAFF)), text("Sam"), text("Alex")],
            ),
        );

        let intruder = handle(
            &mut state,
            &event(
                event::FREEZE_CHAT,
                OTHER,
                &[text(&subject_text(PLAYER)), text("Alex"), text("hi"), text("Robin")],
            ),
        );
        assert_eq!(intruder.verdict, verdict::CANCEL);
        assert_eq!(
            first(&intruder, effect::MESSAGE).args[1].as_text(),
            Some(key::FREEZE_NOT_FREEZER)
        );

        let owner = handle(
            &mut state,
            &event(
                event::FREEZE_CHAT,
                STAFF,
                &[text(&subject_text(PLAYER)), text("Alex"), text("hi"), text("Sam")],
            ),
        );
        assert!(owner.is_allowed());
        assert!(has(&owner, effect::FREEZE_CHAT_ROUTE));
    }

    #[test]
    fn logging_out_while_frozen_runs_the_ban_command_and_tells_the_staff() {
        let mut state = StaffState::default();
        handle(
            &mut state,
            &event(
                event::CONFIG,
                PLAYER,
                &[int(0), int(1), text("ban %player% 10d Avoiding Sanction")],
            ),
        );
        handle(
            &mut state,
            &event(
                event::SET_FREEZE,
                PLAYER,
                &[int(1), text(&subject_text(STAFF)), text("Sam"), text("Alex")],
            ),
        );

        let quit = handle(&mut state, &event(event::PLAYER_QUIT, PLAYER, &[text("Alex")]));

        assert_eq!(
            args_of(first(&quit, effect::RUN_CONSOLE_COMMAND)),
            vec!["ban Alex 10d Avoiding Sanction"]
        );
        assert_eq!(
            first(&quit, effect::MESSAGE_TO).args[0].as_text(),
            Some(subject_text(STAFF).as_str())
        );
        assert!(!state.is_frozen(PLAYER));
    }

    #[test]
    fn logging_out_clears_every_trace_of_the_player() {
        let mut state = StaffState::default();
        handle(
            &mut state,
            &event(event::SET_VANISH, PLAYER, &[int(1), int(1), text("Alex")]),
        );
        handle(
            &mut state,
            &event(event::TOGGLE_STAFF_CHAT, PLAYER, &[text("Alex")]),
        );

        handle(&mut state, &event(event::PLAYER_QUIT, PLAYER, &[text("Alex")]));

        assert!(!state.is_vanished(PLAYER));
        assert!(!state.in_staff_chat(PLAYER));
    }

    #[test]
    fn joining_resynchronises_visibility() {
        let mut state = StaffState::default();
        handle(
            &mut state,
            &event(event::SET_VANISH, PLAYER, &[int(1), int(1), text("Alex")]),
        );

        let join = handle(&mut state, &event(event::PLAYER_JOIN, OTHER, &[text("Robin")]));
        assert!(has(&join, effect::VANISH_SYNC_ON_JOIN));

        let own = handle(&mut state, &event(event::PLAYER_JOIN, PLAYER, &[text("Alex")]));
        assert!(has(&own, effect::VANISH_HIDE));
    }

    #[test]
    fn persisted_vanish_is_republished_on_login() {
        let mut state = StaffState::default();
        let restored = handle(&mut state, &event(event::RESTORE, PLAYER, &[int(1), text("Alex")]));

        assert!(state.is_vanished(PLAYER));
        assert_eq!(state_value(&restored, domain::VANISH), Some(1));
        assert!(has(&restored, effect::VANISH_HIDE));
    }

    #[test]
    fn staff_kinds_are_routed_and_unknown_ones_pass_through() {
        assert!(is_staff_kind(event::SET_VANISH));
        assert!(is_staff_kind(event::CONFIG));
        assert!(!is_staff_kind(crate::engine::event::PLAYER_MOVE));

        let mut state = StaffState::default();
        let decision = handle(&mut state, &event(0x01fe, PLAYER, &[]));
        assert!(decision.is_allowed());
        assert_eq!(decision.reason.as_deref(), Some(reason::UNKNOWN));
    }

    #[test]
    fn subjects_round_trip_through_the_canonical_uuid_form() {
        let uuid = "123e4567-e89b-12d3-a456-426614174000";
        let parsed = parse_subject(uuid).expect("canonical uuid must parse");

        assert_eq!(subject_text(parsed), uuid);
        assert_eq!(parse_subject("not-a-uuid"), None);
        assert_eq!(parse_subject(""), None);
    }
}
