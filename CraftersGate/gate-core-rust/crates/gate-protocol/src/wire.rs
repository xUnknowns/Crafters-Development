//! Binary wire format, layout version 1.
//!
//! Every integer is big-endian so the Java side can use `DataInputStream` and
//! `DataOutputStream` without byte swapping, and every field is either fixed width or
//! length-prefixed so a decoder never has to guess where a body ends.
//!
//! ```text
//! Envelope                            Decision
//! ----------------------------------  ----------------------------------
//! "CGAE"                               "CGAD"
//! u16 version                          u16 version
//! u16 kind                             u8  verdict
//! u64 seq                              u64 seq              (echoed back)
//! u64 subject_hi                       u16 reason_len       (0 = no reason)
//! u64 subject_lo                       [u8; reason_len]     reason, UTF-8
//! u32 flags                            u16 effect_count
//! u16 arg_count                        effect_count x Effect
//! arg_count x Arg
//!
//! Arg                                 Effect
//! ----------------------------------  ----------------------------------
//! u8 tag                               u16 kind
//!   1 = i64                (Int)       u16 arg_count
//!   2 = f64                (Decimal)   arg_count x Arg
//!   3 = i32 x, i32 y, i32 z (Pos)
//!   4 = u16 len + UTF-8    (Text)
//! ```
//!
//! Invariants that keep both sides honest:
//!
//! * `kind` is a caller-owned `u16`, so adding an event or an effect never touches this file.
//! * `version` only moves when the layout itself changes, and both sides ship in the same commit.
//! * A body that does not end exactly where its length says is rejected, never padded.

use std::fmt;

/// Layout version. Mirrors `GateWire.VERSION` on the Java side.
pub const WIRE_VERSION: u16 = 1;

const MAGIC_ENVELOPE: [u8; 4] = *b"CGAE";
const MAGIC_DECISION: [u8; 4] = *b"CGAD";

/// Guard rails so a decoded message can never allocate unbounded memory.
pub const MAX_MESSAGE_BYTES: usize = 64 * 1024;
pub const MAX_ARGS: usize = 64;
pub const MAX_EFFECTS: usize = 64;
pub const MAX_TEXT_BYTES: usize = 4096;

/// Values accepted by [`Decision::verdict`]. Mirrors `GateDecision.Verdict`.
pub mod verdict {
    pub const ALLOW: u8 = 0;
    pub const CANCEL: u8 = 1;
    pub const DENY: u8 = 2;
}

/// Argument tags. Mirrors `GateWire.Tag`.
mod tag {
    pub const INT: u8 = 1;
    pub const DECIMAL: u8 = 2;
    pub const POS: u8 = 3;
    pub const TEXT: u8 = 4;
}

/// Everything that can go wrong while decoding a message written by the other side.
#[derive(Debug, Clone, PartialEq, Eq)]
pub enum WireError {
    /// The message does not start with the magic bytes of the expected type.
    BadMagic,
    /// Layout version this build cannot read.
    UnsupportedVersion(u16),
    /// A field ran past the end of the buffer.
    Truncated,
    /// The payload continues past the last declared field.
    TrailingBytes(usize),
    /// More arguments than [`MAX_ARGS`].
    TooManyArgs(usize),
    /// More effects than [`MAX_EFFECTS`].
    TooManyEffects(usize),
    /// A text argument declares more bytes than [`MAX_TEXT_BYTES`].
    TextTooLong(usize),
    /// A text argument was not valid UTF-8.
    TextNotUtf8,
    /// Unknown argument tag: the writer is newer than this build.
    UnknownArgTag(u8),
    /// Whole message is larger than [`MAX_MESSAGE_BYTES`].
    MessageTooLarge(usize),
}

impl fmt::Display for WireError {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        match self {
            Self::BadMagic => write!(f, "bad magic bytes"),
            Self::UnsupportedVersion(version) => {
                write!(f, "unsupported layout version {version}")
            }
            Self::Truncated => write!(f, "field runs past the end of the buffer"),
            Self::TrailingBytes(count) => write!(f, "{count} trailing bytes after the body"),
            Self::TooManyArgs(count) => write!(f, "{count} arguments (max {MAX_ARGS})"),
            Self::TooManyEffects(count) => {
                write!(f, "{count} effects (max {MAX_EFFECTS})")
            }
            Self::TextTooLong(count) => {
                write!(f, "text argument of {count} bytes (max {MAX_TEXT_BYTES})")
            }
            Self::TextNotUtf8 => write!(f, "text argument is not valid UTF-8"),
            Self::UnknownArgTag(tag) => write!(f, "unknown argument tag {tag}"),
            Self::MessageTooLarge(count) => {
                write!(f, "message of {count} bytes (max {MAX_MESSAGE_BYTES})")
            }
        }
    }
}

impl std::error::Error for WireError {}

/// One typed value carried by an envelope or an effect.
#[derive(Debug, Clone, PartialEq)]
pub enum Arg {
    Int(i64),
    Decimal(f64),
    Pos(i32, i32, i32),
    Text(String),
}

impl Arg {
    pub fn as_int(&self) -> Option<i64> {
        match self {
            Self::Int(value) => Some(*value),
            _ => None,
        }
    }

    pub fn as_decimal(&self) -> Option<f64> {
        match self {
            Self::Decimal(value) => Some(*value),
            _ => None,
        }
    }

    pub fn as_pos(&self) -> Option<(i32, i32, i32)> {
        match self {
            Self::Pos(x, y, z) => Some((*x, *y, *z)),
            _ => None,
        }
    }

    pub fn as_text(&self) -> Option<&str> {
        match self {
            Self::Text(value) => Some(value),
            _ => None,
        }
    }
}

/// Identity of the player an envelope is about.
///
/// Stays a pair of integers rather than a Rust `Uuid` so that decoding never fails on a value
/// the core does not need to interpret.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, Default)]
pub struct Subject {
    pub high: u64,
    pub low: u64,
}

impl Subject {
    pub const ZERO: Self = Self { high: 0, low: 0 };

    pub fn is_zero(self) -> bool {
        self.high == 0 && self.low == 0
    }

    pub fn from_bytes(bytes: [u8; 16]) -> Self {
        let high = u64::from_be_bytes([
            bytes[0], bytes[1], bytes[2], bytes[3], bytes[4], bytes[5], bytes[6], bytes[7],
        ]);
        let low = u64::from_be_bytes([
            bytes[8], bytes[9], bytes[10], bytes[11], bytes[12], bytes[13], bytes[14], bytes[15],
        ]);
        Self { high, low }
    }
}

impl fmt::Display for Subject {
    fn fmt(&self, formatter: &mut fmt::Formatter<'_>) -> fmt::Result {
        write!(
            formatter,
            "{:08x}-{:04x}-{:04x}-{:04x}-{:012x}",
            self.high >> 32,
            (self.high >> 16) & 0xffff,
            self.high & 0xffff,
            self.low >> 48,
            self.low & 0x0000_ffff_ffff_ffff
        )
    }
}

/// Neutral description of something that happened on the server.
#[derive(Debug, Clone, PartialEq)]
pub struct Envelope {
    pub seq: u64,
    pub subject: Subject,
    pub kind: u16,
    pub flags: u32,
    pub args: Vec<Arg>,
}

impl Envelope {
    pub fn new(seq: u64, kind: u16, subject: Subject) -> Self {
        Self {
            seq,
            subject,
            kind,
            flags: 0,
            args: Vec::new(),
        }
    }

    pub fn with_flags(mut self, flags: u32) -> Self {
        self.flags = flags;
        self
    }

    pub fn with_arg(mut self, arg: Arg) -> Self {
        self.args.push(arg);
        self
    }

    pub fn encode(&self) -> Result<Vec<u8>, WireError> {
        if self.args.len() > MAX_ARGS {
            return Err(WireError::TooManyArgs(self.args.len()));
        }

        let mut out = Vec::with_capacity(34 + self.args.len() * 9);
        out.extend_from_slice(&MAGIC_ENVELOPE);
        put_u16(&mut out, WIRE_VERSION);
        put_u16(&mut out, self.kind);
        put_u64(&mut out, self.seq);
        put_u64(&mut out, self.subject.high);
        put_u64(&mut out, self.subject.low);
        put_u32(&mut out, self.flags);
        put_u16(&mut out, self.args.len() as u16);
        for arg in &self.args {
            encode_arg(&mut out, arg)?;
        }
        Ok(out)
    }

    pub fn decode(bytes: &[u8]) -> Result<Self, WireError> {
        let mut reader = Reader::new(bytes)?;
        reader.expect_magic(&MAGIC_ENVELOPE)?;
        reader.expect_version()?;

        let kind = reader.u16()?;
        let seq = reader.u64()?;
        let high = reader.u64()?;
        let low = reader.u64()?;
        let flags = reader.u32()?;

        let arg_count = reader.u16()? as usize;
        if arg_count > MAX_ARGS {
            return Err(WireError::TooManyArgs(arg_count));
        }
        let mut args = Vec::with_capacity(arg_count);
        for _ in 0..arg_count {
            args.push(decode_arg(&mut reader)?);
        }

        reader.expect_end()?;
        Ok(Self {
            seq,
            subject: Subject { high, low },
            kind,
            flags,
            args,
        })
    }
}

/// What the core wants the Java side to do with the event that produced it.
#[derive(Debug, Clone, PartialEq)]
pub struct Decision {
    pub seq: u64,
    pub verdict: u8,
    pub reason: Option<String>,
    pub effects: Vec<Effect>,
}

impl Decision {
    pub fn allow(seq: u64) -> Self {
        Self {
            seq,
            verdict: verdict::ALLOW,
            reason: None,
            effects: Vec::new(),
        }
    }

    pub fn cancel(seq: u64, reason: impl Into<String>) -> Self {
        Self {
            seq,
            verdict: verdict::CANCEL,
            reason: Some(reason.into()),
            effects: Vec::new(),
        }
    }

    pub fn deny(seq: u64, reason: impl Into<String>) -> Self {
        Self {
            seq,
            verdict: verdict::DENY,
            reason: Some(reason.into()),
            effects: Vec::new(),
        }
    }

    pub fn with_effect(mut self, effect: Effect) -> Self {
        self.effects.push(effect);
        self
    }

    pub fn is_allowed(&self) -> bool {
        self.verdict == verdict::ALLOW
    }

    pub fn encode(&self) -> Result<Vec<u8>, WireError> {
        if self.effects.len() > MAX_EFFECTS {
            return Err(WireError::TooManyEffects(self.effects.len()));
        }

        let reason = self.reason.as_deref().unwrap_or("");
        if reason.len() > MAX_TEXT_BYTES {
            return Err(WireError::TextTooLong(reason.len()));
        }

        let mut out = Vec::with_capacity(28 + reason.len());
        out.extend_from_slice(&MAGIC_DECISION);
        put_u16(&mut out, WIRE_VERSION);
        out.push(self.verdict);
        put_u64(&mut out, self.seq);
        put_u16(&mut out, reason.len() as u16);
        out.extend_from_slice(reason.as_bytes());
        put_u16(&mut out, self.effects.len() as u16);
        for effect in &self.effects {
            if effect.args.len() > MAX_ARGS {
                return Err(WireError::TooManyArgs(effect.args.len()));
            }
            put_u16(&mut out, effect.kind);
            put_u16(&mut out, effect.args.len() as u16);
            for arg in &effect.args {
                encode_arg(&mut out, arg)?;
            }
        }
        Ok(out)
    }

    pub fn decode(bytes: &[u8]) -> Result<Self, WireError> {
        let mut reader = Reader::new(bytes)?;
        reader.expect_magic(&MAGIC_DECISION)?;
        reader.expect_version()?;

        let verdict = reader.u8()?;
        let seq = reader.u64()?;

        let reason_len = reader.u16()? as usize;
        if reason_len > MAX_TEXT_BYTES {
            return Err(WireError::TextTooLong(reason_len));
        }
        let reason = if reason_len == 0 {
            None
        } else {
            Some(reader.utf8(reason_len)?)
        };

        let effect_count = reader.u16()? as usize;
        if effect_count > MAX_EFFECTS {
            return Err(WireError::TooManyEffects(effect_count));
        }
        let mut effects = Vec::with_capacity(effect_count);
        for _ in 0..effect_count {
            let kind = reader.u16()?;
            let arg_count = reader.u16()? as usize;
            if arg_count > MAX_ARGS {
                return Err(WireError::TooManyArgs(arg_count));
            }
            let mut args = Vec::with_capacity(arg_count);
            for _ in 0..arg_count {
                args.push(decode_arg(&mut reader)?);
            }
            effects.push(Effect { kind, args });
        }

        reader.expect_end()?;
        Ok(Self {
            seq,
            verdict,
            reason,
            effects,
        })
    }
}

/// A side action the Java side must perform after the verdict has been applied.
///
/// Effects are returned, never executed by the core: the core does not touch the server.
#[derive(Debug, Clone, PartialEq)]
pub struct Effect {
    pub kind: u16,
    pub args: Vec<Arg>,
}

impl Effect {
    pub fn new(kind: u16) -> Self {
        Self {
            kind,
            args: Vec::new(),
        }
    }

    pub fn with_arg(mut self, arg: Arg) -> Self {
        self.args.push(arg);
        self
    }
}

fn encode_arg(out: &mut Vec<u8>, arg: &Arg) -> Result<(), WireError> {
    match arg {
        Arg::Int(value) => {
            out.push(tag::INT);
            out.extend_from_slice(&value.to_be_bytes());
        }
        Arg::Decimal(value) => {
            out.push(tag::DECIMAL);
            out.extend_from_slice(&value.to_bits().to_be_bytes());
        }
        Arg::Pos(x, y, z) => {
            out.push(tag::POS);
            out.extend_from_slice(&x.to_be_bytes());
            out.extend_from_slice(&y.to_be_bytes());
            out.extend_from_slice(&z.to_be_bytes());
        }
        Arg::Text(value) => {
            if value.len() > MAX_TEXT_BYTES {
                return Err(WireError::TextTooLong(value.len()));
            }
            out.push(tag::TEXT);
            put_u16(out, value.len() as u16);
            out.extend_from_slice(value.as_bytes());
        }
    }
    Ok(())
}

fn decode_arg(reader: &mut Reader<'_>) -> Result<Arg, WireError> {
    match reader.u8()? {
        tag::INT => Ok(Arg::Int(reader.i64()?)),
        tag::DECIMAL => Ok(Arg::Decimal(reader.f64()?)),
        tag::POS => Ok(Arg::Pos(reader.i32()?, reader.i32()?, reader.i32()?)),
        tag::TEXT => {
            let len = reader.u16()? as usize;
            if len > MAX_TEXT_BYTES {
                return Err(WireError::TextTooLong(len));
            }
            Ok(Arg::Text(reader.utf8(len)?))
        }
        other => Err(WireError::UnknownArgTag(other)),
    }
}

fn put_u16(out: &mut Vec<u8>, value: u16) {
    out.extend_from_slice(&value.to_be_bytes());
}

fn put_u32(out: &mut Vec<u8>, value: u32) {
    out.extend_from_slice(&value.to_be_bytes());
}

fn put_u64(out: &mut Vec<u8>, value: u64) {
    out.extend_from_slice(&value.to_be_bytes());
}

/// Bounds-checked cursor over a message written by the Java side.
struct Reader<'a> {
    data: &'a [u8],
    pos: usize,
}

impl<'a> Reader<'a> {
    fn new(data: &'a [u8]) -> Result<Self, WireError> {
        if data.len() > MAX_MESSAGE_BYTES {
            return Err(WireError::MessageTooLarge(data.len()));
        }
        Ok(Self { data, pos: 0 })
    }

    fn take(&mut self, count: usize) -> Result<&'a [u8], WireError> {
        let end = self.pos.checked_add(count).ok_or(WireError::Truncated)?;
        if end > self.data.len() {
            return Err(WireError::Truncated);
        }
        let slice = &self.data[self.pos..end];
        self.pos = end;
        Ok(slice)
    }

    fn expect_magic(&mut self, expected: &[u8]) -> Result<(), WireError> {
        if self.take(expected.len())? != expected {
            return Err(WireError::BadMagic);
        }
        Ok(())
    }

    fn expect_version(&mut self) -> Result<(), WireError> {
        let version = self.u16()?;
        if version != WIRE_VERSION {
            return Err(WireError::UnsupportedVersion(version));
        }
        Ok(())
    }

    fn expect_end(&self) -> Result<(), WireError> {
        if self.pos == self.data.len() {
            Ok(())
        } else {
            Err(WireError::TrailingBytes(self.data.len() - self.pos))
        }
    }

    fn u8(&mut self) -> Result<u8, WireError> {
        Ok(self.take(1)?[0])
    }

    fn u16(&mut self) -> Result<u16, WireError> {
        let bytes = self.take(2)?;
        Ok(u16::from_be_bytes([bytes[0], bytes[1]]))
    }

    fn u32(&mut self) -> Result<u32, WireError> {
        let bytes = self.take(4)?;
        Ok(u32::from_be_bytes([bytes[0], bytes[1], bytes[2], bytes[3]]))
    }

    fn u64(&mut self) -> Result<u64, WireError> {
        let bytes = self.take(8)?;
        let mut buffer = [0u8; 8];
        buffer.copy_from_slice(bytes);
        Ok(u64::from_be_bytes(buffer))
    }

    fn i32(&mut self) -> Result<i32, WireError> {
        Ok(self.u32()? as i32)
    }

    fn i64(&mut self) -> Result<i64, WireError> {
        Ok(self.u64()? as i64)
    }

    fn f64(&mut self) -> Result<f64, WireError> {
        Ok(f64::from_bits(self.u64()?))
    }

    fn utf8(&mut self, len: usize) -> Result<String, WireError> {
        let bytes = self.take(len)?;
        String::from_utf8(bytes.to_vec()).map_err(|_| WireError::TextNotUtf8)
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn subject() -> Subject {
        Subject {
            high: 0x0123_4567_89ab_cdef,
            low: 0xfedc_ba98_7654_3210,
        }
    }

    #[test]
    fn envelope_round_trips_every_argument_kind() {
        let envelope = Envelope::new(42, 7, subject())
            .with_flags(0b1011)
            .with_arg(Arg::Int(-9_000_000_000))
            .with_arg(Arg::Decimal(0.125))
            .with_arg(Arg::Pos(-1, 64, 2_000))
            .with_arg(Arg::Text("hello".to_owned()));

        let bytes = envelope.encode().expect("encode");
        let decoded = Envelope::decode(&bytes).expect("decode");

        assert_eq!(decoded, envelope);
    }

    #[test]
    fn decision_round_trips_with_effects() {
        let decision = Decision::cancel(42, "gate.rule.test").with_effect(
            Effect::new(1)
                .with_arg(Arg::Text("gate.notice.test".to_owned()))
                .with_arg(Arg::Pos(1, 2, 3)),
        );

        let bytes = decision.encode().expect("encode");
        let decoded = Decision::decode(&bytes).expect("decode");

        assert_eq!(decoded, decision);
        assert!(!decoded.is_allowed());
    }

    #[test]
    fn allow_decision_has_no_reason_and_no_effects() {
        let bytes = Decision::allow(1).encode().expect("encode");
        let decoded = Decision::decode(&bytes).expect("decode");

        assert!(decoded.is_allowed());
        assert_eq!(decoded.reason, None);
        assert!(decoded.effects.is_empty());
    }

    #[test]
    fn a_decision_is_not_accepted_as_an_envelope() {
        let bytes = Decision::allow(1).encode().expect("encode");

        assert_eq!(Envelope::decode(&bytes), Err(WireError::BadMagic));
    }

    #[test]
    fn trailing_bytes_are_rejected() {
        let mut bytes = Envelope::new(1, 1, subject()).encode().expect("encode");
        bytes.push(0);

        assert_eq!(Envelope::decode(&bytes), Err(WireError::TrailingBytes(1)));
    }

    #[test]
    fn truncated_messages_are_rejected() {
        let bytes = Envelope::new(1, 1, subject()).encode().expect("encode");

        assert_eq!(
            Envelope::decode(&bytes[..bytes.len() - 1]),
            Err(WireError::Truncated)
        );
    }

    #[test]
    fn a_different_layout_version_is_rejected_instead_of_guessed() {
        let mut bytes = Envelope::new(1, 1, subject()).encode().expect("encode");
        bytes[4] = 0;
        bytes[5] = 2;

        assert_eq!(
            Envelope::decode(&bytes),
            Err(WireError::UnsupportedVersion(2))
        );
    }

    #[test]
    fn oversized_text_is_rejected_before_it_is_written() {
        let envelope =
            Envelope::new(1, 1, subject()).with_arg(Arg::Text("x".repeat(MAX_TEXT_BYTES + 1)));

        assert_eq!(
            envelope.encode(),
            Err(WireError::TextTooLong(MAX_TEXT_BYTES + 1))
        );
    }
}
