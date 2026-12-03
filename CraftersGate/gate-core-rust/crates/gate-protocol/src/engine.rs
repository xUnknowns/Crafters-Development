//! Reference evaluation pass.
//!
//! This is the shape every future policy follows, not the policies themselves: read a neutral
//! envelope, produce a verdict, describe the effects the Java side must apply. The satellite
//! plugins decide *what* to send; the core decides *what happens*.
//!
//! Two rules keep this honest and cheap:
//!
//! * Permissions and preconditions are pre-resolved by Java into [`flags::*`] bits, so the core
//!   never calls back into the server. A round trip from Rust into Bukkit would cost more than
//!   the whole evaluation and would force the core to know about server types.
//! * The core never performs an action. It returns [`Effect`] values and the Java side applies
//!   them on the main thread. That keeps every server mutation single-threaded by construction.

use crate::wire::{Arg, Decision, Effect, Envelope};

/// Pre-resolved conditions packed into [`Envelope::flags`].
///
/// The satellite computes these once per event; the core only tests bits.
pub mod flags {
    /// The subject must not move.
    pub const MOVEMENT_LOCKED: u32 = 1 << 0;
    /// The subject must not modify the world.
    pub const INTERACTION_LOCKED: u32 = 1 << 1;
    /// The subject must not speak in public channels.
    pub const CHAT_LOCKED: u32 = 1 << 2;
}

/// Event kinds this core understands. Callers may send anything else; unknown kinds pass
/// through untouched so a satellite can adopt a new event without a core release.
pub mod event {
    pub const HEARTBEAT: u16 = 0;
    pub const PLAYER_MOVE: u16 = 1;
    pub const BLOCK_BREAK: u16 = 2;
    pub const CHAT: u16 = 3;
    /// Consolidated telemetry status registration from satellite plugins.
    pub const TELEMETRY_STATUS: u16 = 4;
}

/// Effect kinds the Java side knows how to apply.
pub mod effect {
    /// `args: Text(key)` - message key the satellite resolves against its own locale files.
    pub const NOTICE: u16 = 1;
}

/// Reference rules: the flag that vetoes the event, the diagnostic code, and the notice key.
struct Rule {
    flag: u32,
    reason: &'static str,
    notice: &'static str,
}

const RULES: &[(u16, Rule)] = &[
    (
        event::PLAYER_MOVE,
        Rule {
            flag: flags::MOVEMENT_LOCKED,
            reason: "gate.rule.movement_locked",
            notice: "gate.notice.movement_locked",
        },
    ),
    (
        event::BLOCK_BREAK,
        Rule {
            flag: flags::INTERACTION_LOCKED,
            reason: "gate.rule.interaction_locked",
            notice: "gate.notice.interaction_locked",
        },
    ),
    (
        event::CHAT,
        Rule {
            flag: flags::CHAT_LOCKED,
            reason: "gate.rule.chat_locked",
            notice: "gate.notice.chat_locked",
        },
    ),
];

fn rule_for(kind: u16) -> Option<&'static Rule> {
    RULES
        .iter()
        .find(|(candidate, _)| *candidate == kind)
        .map(|(_, rule)| rule)
}

/// Builds a notice effect carrying a message key. The text itself is resolved by the satellite,
/// so the core never owns user-facing strings or translations.
pub fn notice_effect(key: &str) -> Effect {
    Effect::new(effect::NOTICE).with_arg(Arg::Text(key.to_owned()))
}

/// Evaluates one envelope.
///
/// Unknown kinds and unmet flags both resolve to [`Decision::allow`], which is the safe default:
/// an event the core does not understand is an event it must not suppress.
pub fn evaluate(envelope: &Envelope) -> Decision {
    let Some(rule) = rule_for(envelope.kind) else {
        return Decision::allow(envelope.seq);
    };
    if envelope.flags & rule.flag == 0 {
        return Decision::allow(envelope.seq);
    }

    Decision::cancel(envelope.seq, rule.reason).with_effect(notice_effect(rule.notice))
}

/// Decision for an envelope the core could not parse.
///
/// Fails closed on purpose: a bridge that cannot be understood must never let an action through,
/// and the sequence number is unknown, so zero is used and the caller matches on the reason.
pub fn malformed(detail: &str) -> Decision {
    Decision::cancel(0, format!("gate.error.malformed_envelope: {detail}"))
}

/// Decision returned when the core recovered from a panic. Also fails closed.
pub fn core_failure(detail: &str) -> Decision {
    Decision::cancel(0, format!("gate.error.core_failure: {detail}"))
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::wire::{verdict, Subject};

    fn envelope(kind: u16, flags: u32) -> Envelope {
        Envelope::new(11, kind, Subject::ZERO).with_flags(flags)
    }

    #[test]
    fn a_locked_movement_is_cancelled_with_a_notice() {
        let decision = evaluate(&envelope(event::PLAYER_MOVE, flags::MOVEMENT_LOCKED));

        assert_eq!(decision.verdict, verdict::CANCEL);
        assert_eq!(decision.seq, 11);
        assert_eq!(
            decision.reason.as_deref(),
            Some("gate.rule.movement_locked")
        );
        assert_eq!(decision.effects.len(), 1);
        assert_eq!(decision.effects[0].kind, effect::NOTICE);
        assert_eq!(
            decision.effects[0].args[0].as_text(),
            Some("gate.notice.movement_locked")
        );
    }

    #[test]
    fn an_unlocked_movement_passes_through() {
        let decision = evaluate(&envelope(event::PLAYER_MOVE, 0));

        assert!(decision.is_allowed());
        assert!(decision.effects.is_empty());
    }

    #[test]
    fn a_flag_only_vetoes_the_event_it_belongs_to() {
        let decision = evaluate(&envelope(event::CHAT, flags::MOVEMENT_LOCKED));

        assert!(
            decision.is_allowed(),
            "a movement lock must not silence chat"
        );
    }

    #[test]
    fn unknown_kinds_pass_through() {
        let decision = evaluate(&envelope(9_999, flags::MOVEMENT_LOCKED));

        assert!(
            decision.is_allowed(),
            "an event the core does not own must never be suppressed"
        );
    }

    #[test]
    fn failure_decisions_are_always_cancels() {
        for decision in [malformed("bad magic"), core_failure("panic")] {
            assert_eq!(decision.verdict, verdict::CANCEL);
            assert!(decision
                .reason
                .as_deref()
                .is_some_and(|reason| reason.starts_with("gate.error.")));
        }
    }
}
