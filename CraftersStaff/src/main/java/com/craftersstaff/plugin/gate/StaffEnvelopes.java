package com.craftersstaff.plugin.gate;

import com.craftersgate.api.wire.GateArg;
import com.craftersgate.api.wire.GateEnvelope;
import com.craftersgate.api.wire.GateWire;

import java.util.List;
import java.util.UUID;

/**
 * Builders for every envelope CraftersStaff sends.
 *
 * <p>Keeping them in one place is what makes the wire contract reviewable: the argument order of
 * each kind appears exactly once here and once in {@code staff.rs}, and nowhere else.</p>
 */
public final class StaffEnvelopes {

    private StaffEnvelopes() {
        throw new AssertionError("No instances.");
    }

    public static GateEnvelope setVanish(UUID subject, int flags, boolean enabled, boolean silent, String name) {
        return GateEnvelope.of(GateWire.StaffEvent.SET_VANISH, subject)
                .withFlags(flags)
                .with(GateArg.of(enabled ? 1 : 0))
                .with(GateArg.of(silent ? 1 : 0))
                .with(GateArg.text(name));
    }

    public static GateEnvelope toggleVanish(UUID subject, int flags, boolean silent, String name) {
        return GateEnvelope.of(GateWire.StaffEvent.TOGGLE_VANISH, subject)
                .withFlags(flags)
                .with(GateArg.of(silent ? 1 : 0))
                .with(GateArg.text(name));
    }

    public static GateEnvelope setFreeze(
            UUID victim, int flags, boolean enabled, UUID staff, String staffName, String victimName) {
        return GateEnvelope.of(GateWire.StaffEvent.SET_FREEZE, victim)
                .withFlags(flags)
                .with(GateArg.of(enabled ? 1 : 0))
                .with(GateArg.text(staff == null ? "" : staff.toString()))
                .with(GateArg.text(staffName))
                .with(GateArg.text(victimName));
    }

    public static GateEnvelope toggleStaffChat(UUID subject, int flags, String name) {
        return GateEnvelope.of(GateWire.StaffEvent.TOGGLE_STAFF_CHAT, subject)
                .withFlags(flags)
                .with(GateArg.text(name));
    }

    public static GateEnvelope setStaffChat(UUID subject, int flags, boolean enabled, String name) {
        return GateEnvelope.of(GateWire.StaffEvent.SET_STAFF_CHAT, subject)
                .withFlags(flags)
                .with(GateArg.of(enabled ? 1 : 0))
                .with(GateArg.text(name));
    }

    public static GateEnvelope staffChatMessage(UUID subject, int flags, String message, String name) {
        return GateEnvelope.of(GateWire.StaffEvent.STAFF_CHAT_MESSAGE, subject)
                .withFlags(flags)
                .with(GateArg.text(message))
                .with(GateArg.text(name));
    }

    public static GateEnvelope freezeChat(
            UUID staff, int flags, UUID target, String targetName, String message, String name) {
        return GateEnvelope.of(GateWire.StaffEvent.FREEZE_CHAT, staff)
                .withFlags(flags)
                .with(GateArg.text(target == null ? "" : target.toString()))
                .with(GateArg.text(targetName))
                .with(GateArg.text(message))
                .with(GateArg.text(name));
    }

    public static GateEnvelope clearChatTarget(UUID staff, int flags) {
        return GateEnvelope.of(GateWire.StaffEvent.CLEAR_CHAT_TARGET, staff).withFlags(flags);
    }

    public static GateEnvelope chat(UUID subject, int flags, String message, String name) {
        return GateEnvelope.of(GateWire.StaffEvent.CHAT, subject)
                .withFlags(flags)
                .with(GateArg.text(message))
                .with(GateArg.text(name));
    }

    public static GateEnvelope command(UUID subject, int flags, String command) {
        return GateEnvelope.of(GateWire.StaffEvent.COMMAND, subject)
                .withFlags(flags)
                .with(GateArg.text(command));
    }

    /** Kinds whose payload is just the player name, such as damage or quit. */
    public static GateEnvelope named(int kind, UUID subject, int flags, String name) {
        return GateEnvelope.of(kind, subject).withFlags(flags).with(GateArg.text(name));
    }

    /** Kinds with no payload at all, such as movement or a block break. */
    public static GateEnvelope bare(int kind, UUID subject, int flags) {
        return GateEnvelope.of(kind, subject).withFlags(flags);
    }

    public static GateEnvelope restore(UUID subject, int flags, boolean vanished, String name) {
        return GateEnvelope.of(GateWire.StaffEvent.RESTORE, subject)
                .withFlags(flags)
                .with(GateArg.of(vanished ? 1 : 0))
                .with(GateArg.text(name));
    }

    public static GateEnvelope config(boolean invisibleToMobs, boolean banOnQuit, String banCommand) {
        return config(invisibleToMobs, banOnQuit, banCommand, true, "");
    }

    public static GateEnvelope config(
            boolean invisibleToMobs, boolean banOnQuit, String banCommand, boolean telemetryEnabled) {
        return config(invisibleToMobs, banOnQuit, banCommand, telemetryEnabled, "");
    }

    public static GateEnvelope config(
            boolean invisibleToMobs,
            boolean banOnQuit,
            String banCommand,
            boolean telemetryEnabled,
            String version) {
        return GateEnvelope.of(GateWire.StaffEvent.CONFIG, new UUID(0L, 0L))
                .with(GateArg.of(invisibleToMobs ? 1 : 0))
                .with(GateArg.of(banOnQuit ? 1 : 0))
                .with(GateArg.text(banCommand == null ? "" : banCommand))
                .with(GateArg.of(telemetryEnabled ? 1 : 0))
                .with(GateArg.text(version == null ? "" : version));
    }

    /** Internal status heartbeat reported to CraftersGate (never triggers direct HTTP calls). */
    public static GateEnvelope telemetryStatus(
            String plugin, String version, boolean installed, boolean enabled) {
        return GateEnvelope.of(GateWire.EventKind.TELEMETRY_STATUS, new UUID(0L, 0L))
                .with(GateArg.text(plugin == null ? "" : plugin))
                .with(GateArg.text(version == null ? "" : version))
                .with(GateArg.of(installed ? 1 : 0))
                .with(GateArg.of(enabled ? 1 : 0));
    }

    // -------------------------------------------------------------------------------------------
    // Staff mode
    // -------------------------------------------------------------------------------------------

    /**
     * The staff-mode configuration, in the order {@code staff_mode.rs} reads it.
     *
     * <p>The eleven switches occupy {@code args[0..10]}, the whitelist is a comma separated
     * {@code args[11]}, and the loadout fills the rest as {@code id:slot}. Keeping both sides in
     * lockstep is the whole contract, so a test asserts the exact argument order.</p>
     */
    public record ModeSettings(
            boolean canBuild,
            boolean canDamageEntities,
            boolean canOpenChests,
            boolean silentChestOpening,
            boolean autoSpectator,
            boolean autoNightVision,
            boolean restoreOnRejoin,
            boolean whitelistEnabled,
            boolean changeToCreative,
            boolean persistVanish,
            boolean autoVanish,
            String whitelist,
            List<String> loadout) {
    }

    public static GateEnvelope modeConfig(ModeSettings settings) {
        GateEnvelope envelope = GateEnvelope.of(GateWire.StaffEvent.MODE_CONFIG, new UUID(0L, 0L))
                .with(GateArg.of(settings.canBuild() ? 1 : 0))
                .with(GateArg.of(settings.canDamageEntities() ? 1 : 0))
                .with(GateArg.of(settings.canOpenChests() ? 1 : 0))
                .with(GateArg.of(settings.silentChestOpening() ? 1 : 0))
                .with(GateArg.of(settings.autoSpectator() ? 1 : 0))
                .with(GateArg.of(settings.autoNightVision() ? 1 : 0))
                .with(GateArg.of(settings.restoreOnRejoin() ? 1 : 0))
                .with(GateArg.of(settings.whitelistEnabled() ? 1 : 0))
                .with(GateArg.of(settings.changeToCreative() ? 1 : 0))
                .with(GateArg.of(settings.persistVanish() ? 1 : 0))
                .with(GateArg.of(settings.autoVanish() ? 1 : 0))
                .with(GateArg.text(settings.whitelist() == null ? "" : settings.whitelist()));

        for (String entry : settings.loadout()) {
            envelope = envelope.with(GateArg.text(entry));
        }
        return envelope;
    }

    public static GateEnvelope modeSet(UUID subject, int flags, boolean enabled, boolean silent, long now, String name) {
        return GateEnvelope.of(GateWire.StaffEvent.MODE_SET, subject)
                .withFlags(flags)
                .with(GateArg.of(enabled ? 1 : 0))
                .with(GateArg.of(silent ? 1 : 0))
                .with(GateArg.of(now))
                .with(GateArg.text(name));
    }

    /** Records persisted state without touching the inventory. */
    public static GateEnvelope modeAdopt(UUID subject, boolean enabled, long now, String name) {
        return GateEnvelope.of(GateWire.StaffEvent.MODE_ADOPT, subject)
                .with(GateArg.of(enabled ? 1 : 0))
                .with(GateArg.of(now))
                .with(GateArg.text(name));
    }

    public static GateEnvelope modeRestore(UUID subject, int flags, boolean silent, String name) {
        return GateEnvelope.of(GateWire.StaffEvent.MODE_RESTORE, subject)
                .withFlags(flags)
                .with(GateArg.of(silent ? 1 : 0))
                .with(GateArg.text(name));
    }

    public static GateEnvelope modeCommand(UUID subject, int flags, String command) {
        return GateEnvelope.of(GateWire.StaffEvent.MODE_COMMAND, subject)
                .withFlags(flags)
                .with(GateArg.text(command));
    }

    public static GateEnvelope modeBuild(UUID subject, int flags) {
        return GateEnvelope.of(GateWire.StaffEvent.MODE_BUILD, subject).withFlags(flags);
    }

    public static GateEnvelope modeInteract(UUID subject, int flags, boolean container) {
        return GateEnvelope.of(GateWire.StaffEvent.MODE_INTERACT, subject)
                .withFlags(flags)
                .with(GateArg.of(container ? 1 : 0));
    }

    public static GateEnvelope modeDamage(UUID subject, int flags, boolean dealt) {
        return GateEnvelope.of(GateWire.StaffEvent.MODE_DAMAGE, subject)
                .withFlags(flags)
                .with(GateArg.of(dealt ? 1 : 0));
    }

    public static GateEnvelope modeDrop(UUID subject, int flags, String itemId) {
        return GateEnvelope.of(GateWire.StaffEvent.MODE_DROP, subject)
                .withFlags(flags)
                .with(GateArg.text(itemId == null ? "" : itemId));
    }

    public static GateEnvelope modeInventory(UUID subject, int flags, boolean currentIsStaff,
                                             boolean cursorIsStaff, boolean holderIsSelf,
                                             boolean holderInStaffMode) {
        return GateEnvelope.of(GateWire.StaffEvent.MODE_INVENTORY, subject)
                .withFlags(flags)
                .with(GateArg.of(currentIsStaff ? 1 : 0))
                .with(GateArg.of(cursorIsStaff ? 1 : 0))
                .with(GateArg.of(holderIsSelf ? 1 : 0))
                .with(GateArg.of(holderInStaffMode ? 1 : 0));
    }

    public static GateEnvelope modePhysical(UUID subject, int flags) {
        return GateEnvelope.of(GateWire.StaffEvent.MODE_PHYSICAL, subject).withFlags(flags);
    }

    public static GateEnvelope modeQuit(UUID subject, String name) {
        return GateEnvelope.of(GateWire.StaffEvent.MODE_QUIT, subject)
                .with(GateArg.text(name));
    }

    /** No payload: an item is about to be picked up by the subject. */
    public static GateEnvelope modePickup(UUID subject, int flags) {
        return GateEnvelope.of(GateWire.StaffEvent.MODE_PICKUP, subject).withFlags(flags);
    }

    // -------------------------------------------------------------------------------------------
    // Alerts
    // -------------------------------------------------------------------------------------------

    /**
     * The alert configuration, in the order {@code alerts.rs} reads it.
     *
     * <p>Nine switches occupy {@code args[0..8]}, the two permissions are {@code args[9]} and
     * {@code args[10]}, and the watched materials fill the rest. The TPS threshold travels in
     * hundredths because the wire has no floats.</p>
     */
    public record AlertSettings(
            boolean miningEnabled,
            int miningThreshold,
            int miningIntervalMs,
            boolean miningAlertStaff,
            boolean miningProxy,
            boolean tpsEnabled,
            int tpsThresholdHundredths,
            int tpsIntervalMs,
            boolean tpsAlertStaff,
            String miningPermission,
            String tpsPermission,
            List<String> watched) {
    }

    public static GateEnvelope alertConfig(AlertSettings settings) {
        GateEnvelope envelope = GateEnvelope.of(GateWire.StaffEvent.ALERT_CONFIG, new UUID(0L, 0L))
                .with(GateArg.of(settings.miningEnabled() ? 1 : 0))
                .with(GateArg.of(settings.miningThreshold()))
                .with(GateArg.of(settings.miningIntervalMs()))
                .with(GateArg.of(settings.miningAlertStaff() ? 1 : 0))
                .with(GateArg.of(settings.miningProxy() ? 1 : 0))
                .with(GateArg.of(settings.tpsEnabled() ? 1 : 0))
                .with(GateArg.of(settings.tpsThresholdHundredths()))
                .with(GateArg.of(settings.tpsIntervalMs()))
                .with(GateArg.of(settings.tpsAlertStaff() ? 1 : 0))
                .with(GateArg.text(settings.miningPermission() == null ? "" : settings.miningPermission()))
                .with(GateArg.text(settings.tpsPermission() == null ? "" : settings.tpsPermission()));

        for (String entry : settings.watched()) {
            envelope = envelope.with(GateArg.text(entry));
        }
        return envelope;
    }

    /** One watched block was broken: the core decides whether it is worth an alert. */
    public static GateEnvelope alertMining(UUID subject, int flags, long now, String material, String name) {
        return GateEnvelope.of(GateWire.StaffEvent.ALERT_MINING, subject)
                .withFlags(flags)
                .with(GateArg.of(now))
                .with(GateArg.text(material == null ? "" : material))
                .with(GateArg.text(name == null ? "" : name));
    }

    /** One TPS sample. Hundredths keep the wire integral; the core renders the two decimals. */
    public static GateEnvelope alertTps(long now, double tps) {
        return GateEnvelope.of(GateWire.StaffEvent.ALERT_TPS, new UUID(0L, 0L))
                .with(GateArg.of(now))
                .with(GateArg.of(Math.round(tps * 100.0D)));
    }
}
