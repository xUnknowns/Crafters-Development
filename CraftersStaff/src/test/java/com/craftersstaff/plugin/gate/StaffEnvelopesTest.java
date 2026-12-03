package com.craftersstaff.plugin.gate;

import com.craftersgate.api.wire.GateArg;
import com.craftersgate.api.wire.GateEnvelope;
import com.craftersgate.api.wire.GateWire;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Locks the argument order of the staff-mode envelopes.
 *
 * <p>Each kind appears exactly twice in the whole project - once in {@code StaffEnvelopes} and once
 * in {@code staff_mode.rs} - so a swapped switch is invisible at compile time and only shows up as a
 * wrong game mode in production. These tests are the only thing standing between the two halves.</p>
 */
class StaffEnvelopesTest {

    private static final UUID PLAYER = UUID.fromString("11111111-2222-3333-4444-555555555555");
    private static final UUID ZERO = new UUID(0L, 0L);

    private static long longAt(GateEnvelope envelope, int index) {
        return ((GateArg.LongValue) envelope.args().get(index)).value();
    }

    private static String textAt(GateEnvelope envelope, int index) {
        return ((GateArg.Text) envelope.args().get(index)).value();
    }

    @Test
    @DisplayName("MODE_CONFIG sends the eleven switches, then the whitelist, then the loadout")
    void modeConfigKeepsTheWireOrder() {
        StaffEnvelopes.ModeSettings settings = new StaffEnvelopes.ModeSettings(
                true, false, true, false, false, true, true, true, false, true, false,
                "/staff,/login",
                List.of("freeze:1", "vanish:4"));

        GateEnvelope envelope = StaffEnvelopes.modeConfig(settings);

        assertEquals(GateWire.StaffEvent.MODE_CONFIG, envelope.kind());
        assertEquals(ZERO, envelope.subject(), "configuration is not about one player");
        assertEquals(14, envelope.args().size(), "11 switches + whitelist + 2 loadout entries");

        long[] switches = {1, 0, 1, 0, 0, 1, 1, 1, 0, 1, 0};
        for (int index = 0; index < switches.length; index++) {
            assertEquals(switches[index], longAt(envelope, index), "switch at index " + index);
        }

        assertEquals("/staff,/login", textAt(envelope, 11));
        assertEquals("freeze:1", textAt(envelope, 12));
        assertEquals("vanish:4", textAt(envelope, 13));
    }

    @Test
    @DisplayName("MODE_SET carries enabled, silent, the timestamp and the name, in that order")
    void modeSetCarriesTheTimestamp() {
        GateEnvelope envelope = StaffEnvelopes.modeSet(PLAYER, GateWire.StaffFlags.MODE_WHITELIST_BYPASS,
                true, false, 1_700_000_000_123L, "Alex");

        assertEquals(GateWire.StaffEvent.MODE_SET, envelope.kind());
        assertEquals(PLAYER, envelope.subject());
        assertEquals(GateWire.StaffFlags.MODE_WHITELIST_BYPASS, envelope.flags());
        assertEquals(1L, longAt(envelope, 0));
        assertEquals(0L, longAt(envelope, 1));
        assertEquals(1_700_000_000_123L, longAt(envelope, 2), "epoch millis drive the duration display");
        assertEquals("Alex", textAt(envelope, 3));
    }

    @Test
    @DisplayName("MODE_ADOPT records the state without a silent switch")
    void modeAdoptSkipsTheInventory() {
        GateEnvelope envelope = StaffEnvelopes.modeAdopt(PLAYER, true, 42L, "Alex");

        assertEquals(GateWire.StaffEvent.MODE_ADOPT, envelope.kind());
        assertEquals(3, envelope.args().size());
        assertEquals(1L, longAt(envelope, 0));
        assertEquals(42L, longAt(envelope, 1));
        assertEquals("Alex", textAt(envelope, 2));
    }

    @Test
    @DisplayName("MODE_INVENTORY encodes the four booleans the rules read")
    void modeInventoryEncodesFourBooleans() {
        GateEnvelope envelope = StaffEnvelopes.modeInventory(PLAYER, 0, true, false, true, true);

        assertEquals(GateWire.StaffEvent.MODE_INVENTORY, envelope.kind());
        assertEquals(1L, longAt(envelope, 0));
        assertEquals(0L, longAt(envelope, 1));
        assertEquals(1L, longAt(envelope, 2));
        assertEquals(1L, longAt(envelope, 3));
    }

    @Test
    @DisplayName("MODE_DROP uses an empty id for anything that is not staff gear")
    void modeDropUsesAnEmptyId() {
        assertEquals("", textAt(StaffEnvelopes.modeDrop(PLAYER, 0, null), 0));
        assertEquals("compass", textAt(StaffEnvelopes.modeDrop(PLAYER, 0, "compass"), 0));
    }

    @Test
    @DisplayName("MODE_BUILD, MODE_PHYSICAL, MODE_PICKUP and MODE_QUIT have no arguments")
    void bareKindsHaveNoPayload() {
        assertTrue(StaffEnvelopes.modeBuild(PLAYER, 0).args().isEmpty());
        assertTrue(StaffEnvelopes.modePhysical(PLAYER, 0).args().isEmpty());
        assertTrue(StaffEnvelopes.modePickup(PLAYER, 0).args().isEmpty());
        assertEquals(GateWire.StaffEvent.MODE_PICKUP, StaffEnvelopes.modePickup(PLAYER, 0).kind());
        assertEquals("Alex", textAt(StaffEnvelopes.modeQuit(PLAYER, "Alex"), 0));
    }

    @Test
    @DisplayName("A mode envelope survives the wire codec")
    void modeEnvelopesRoundTrip() {
        GateEnvelope original = StaffEnvelopes.modeInventory(PLAYER, 0, true, false, true, true);

        GateEnvelope decoded = GateEnvelope.decode(original.at(7L).encode());

        assertEquals(original.kind(), decoded.kind());
        assertEquals(original.subject(), decoded.subject());
        assertEquals(original.args(), decoded.args());
        assertEquals(7L, decoded.seq());
    }

    @Test
    @DisplayName("The configuration survives the wire codec with every loadout entry intact")
    void configurationRoundTrips() {
        StaffEnvelopes.ModeSettings settings = new StaffEnvelopes.ModeSettings(
                false, false, false, false, false, true, true, true, true, true, false,
                "staff,craftersstaff,mod", List.of("compass:8", "freeze:1", "enderchest:3"));

        GateEnvelope decoded = GateEnvelope.decode(
                StaffEnvelopes.modeConfig(settings).encode());

        assertEquals(15, decoded.args().size(), "11 switches + whitelist + 3 loadout entries");
        assertEquals("enderchest:3", textAt(decoded, 14));
        assertEquals(1L, longAt(decoded, 5), "auto-nightvision stays the sixth switch");
    }

    // ---------------------------------------------------------------------------------------
    // Alerts
    // ---------------------------------------------------------------------------------------

    @Test
    @DisplayName("ALERT_CONFIG sends nine switches, then both permissions, then the watched list")
    void alertConfigKeepsTheWireOrder() {
        StaffEnvelopes.AlertSettings settings = new StaffEnvelopes.AlertSettings(
                true, 15, 60_000, true, false, true, 1_800, 60_000, true,
                "craftersstaff.alerts.view", "craftersstaff.use",
                List.of("DIAMOND_ORE", "ANCIENT_DEBRIS"));

        GateEnvelope envelope = StaffEnvelopes.alertConfig(settings);

        assertEquals(GateWire.StaffEvent.ALERT_CONFIG, envelope.kind());
        assertEquals(ZERO, envelope.subject(), "configuration is not about one player");
        assertEquals(13, envelope.args().size(), "9 switches + 2 permissions + 2 watched blocks");

        long[] switches = {1, 15, 60_000, 1, 0, 1, 1_800, 60_000, 1};
        for (int index = 0; index < switches.length; index++) {
            assertEquals(switches[index], longAt(envelope, index), "switch at index " + index);
        }

        assertEquals("craftersstaff.alerts.view", textAt(envelope, 9));
        assertEquals("craftersstaff.use", textAt(envelope, 10));
        assertEquals("DIAMOND_ORE", textAt(envelope, 11));
        assertEquals("ANCIENT_DEBRIS", textAt(envelope, 12));
    }

    @Test
    @DisplayName("ALERT_CONFIG survives the wire codec with the watched list intact")
    void alertConfigRoundTrips() {
        StaffEnvelopes.AlertSettings settings = new StaffEnvelopes.AlertSettings(
                true, 15, 60_000, true, true, false, 1_900, 300_000, false,
                "craftersstaff.alerts.view", "craftersstaff.use",
                List.of("DIAMOND_ORE", "DEEPSLATE_DIAMOND_ORE", "ANCIENT_DEBRIS"));

        GateEnvelope decoded = GateEnvelope.decode(StaffEnvelopes.alertConfig(settings).encode());

        assertEquals(14, decoded.args().size(), "9 switches + 2 permissions + 3 watched blocks");
        assertEquals("ANCIENT_DEBRIS", textAt(decoded, 13));
        assertEquals(1L, longAt(decoded, 4), "miningProxy stays the fifth switch");
        assertEquals(0L, longAt(decoded, 5), "tpsEnabled stays the sixth switch");
    }

    @Test
    @DisplayName("ALERT_MINING carries the clock, the material and the name, in that order")
    void alertMiningCarriesTheMaterial() {
        GateEnvelope envelope = StaffEnvelopes.alertMining(
                PLAYER, GateWire.StaffFlags.ALERT_BYPASS, 1_700_000_000_123L, "DIAMOND_ORE", "Alex");

        assertEquals(GateWire.StaffEvent.ALERT_MINING, envelope.kind());
        assertEquals(PLAYER, envelope.subject());
        assertEquals(GateWire.StaffFlags.ALERT_BYPASS, envelope.flags());
        assertEquals(1_700_000_000_123L, longAt(envelope, 0), "the core has no clock of its own");
        assertEquals("DIAMOND_ORE", textAt(envelope, 1));
        assertEquals("Alex", textAt(envelope, 2));
    }

    @Test
    @DisplayName("ALERT_TPS sends the sample in hundredths so the wire stays integral")
    void alertTpsSendsHundredths() {
        GateEnvelope envelope = StaffEnvelopes.alertTps(1_700_000_000_123L, 17.45D);

        assertEquals(GateWire.StaffEvent.ALERT_TPS, envelope.kind());
        assertEquals(ZERO, envelope.subject(), "the whole server is the subject");
        assertEquals(1_700_000_000_123L, longAt(envelope, 0));
        assertEquals(1_745L, longAt(envelope, 1));
    }

    @Test
    @DisplayName("TELEMETRY_STATUS encodes plugin, version, installed and enabled")
    void telemetryStatusKeepsTheWireOrder() {
        GateEnvelope envelope = StaffEnvelopes.telemetryStatus("CraftersStaff", "3.0", true, false);

        assertEquals(GateWire.EventKind.TELEMETRY_STATUS, envelope.kind());
        assertEquals(ZERO, envelope.subject());
        assertEquals("CraftersStaff", textAt(envelope, 0));
        assertEquals("3.0", textAt(envelope, 1));
        assertEquals(1L, longAt(envelope, 2));
        assertEquals(0L, longAt(envelope, 3));
    }
}
