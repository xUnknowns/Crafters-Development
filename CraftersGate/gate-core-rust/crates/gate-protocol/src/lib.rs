//! Wire contract shared by the Java bridge and the native core.
//!
//! Three layers, in dependency order:
//!
//! * [`wire`] - the binary layout. Pure data, no policy, no I/O.
//! * [`engine`] - the evaluation pass that turns an envelope into a decision plus effects.
//! * [`staff`] - the CraftersStaff domain: vanish, freeze, staff chat and freeze chat.
//! * [`staff_mode`] - the staff-mode domain: sessions, loadout, protections and the inventory
//!   lifecycle. Shares [`staff::StaffState`] so one pass can publish both kinds of state.
//! * [`alerts`] - low TPS and mining alerts: thresholds, repeat rules and audiences. Also
//!   shares [`staff::StaffState`].
//! * [`records`] - reports and notes: validation, ids, status transitions, filters and the
//!   effects a page is rendered from. Persistence lives in the `gate-store` crate.
//! * this module - the handshake values both sides must agree on before any of the above runs.
//!
//! Adding an event or effect kind never bumps [`PROTOCOL_VERSION`]; changing the byte layout
//! does, and requires updating `GateVersions` and `GateWire` in the same commit.

pub mod alerts;
pub mod ban;
pub mod engine;
pub mod login;
pub mod records;
pub mod staff;
pub mod staff_mode;
pub mod wire;

pub use engine::{core_failure, evaluate, malformed, notice_effect};
pub use staff::StaffState;
pub use wire::{Arg, Decision, Effect, Envelope, Subject, WireError, WIRE_VERSION};

/// Human readable core name. Mirrors `GateVersions#CORE_NAME` on the Java side.
pub const CORE_NAME: &str = "CraftersGate";

/// Handshake version. Mirrors `GateVersions#PROTOCOL_VERSION` on the Java side.
pub const PROTOCOL_VERSION: u32 = 1;

/// Builds the greeting returned by the `ping()` JNI entry point.
///
/// Kept ASCII-only on purpose: the Windows console runs on CP1252 and would mangle
/// anything outside the printable ASCII range.
pub fn ping_message() -> String {
    format!(
        "{} native core v{} online | protocol={} | platform={}/{}",
        CORE_NAME,
        env!("CARGO_PKG_VERSION"),
        PROTOCOL_VERSION,
        std::env::consts::OS,
        std::env::consts::ARCH
    )
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn protocol_version_is_frozen() {
        assert_eq!(
            PROTOCOL_VERSION, 1,
            "bumping this requires updating GateVersions.PROTOCOL_VERSION too"
        );
    }

    #[test]
    fn ping_message_reports_name_and_version() {
        let message = ping_message();

        assert!(message.starts_with(CORE_NAME), "{message}");
        assert!(
            message.contains(&format!("protocol={PROTOCOL_VERSION}")),
            "{message}"
        );
        assert!(message.is_ascii(), "greeting must stay ASCII: {message}");
    }

    #[test]
    fn the_wire_layout_is_announced_by_the_handshake() {
        assert_eq!(
            WIRE_VERSION, 1,
            "bumping this requires updating GateWire.VERSION on the Java side"
        );
    }
}
