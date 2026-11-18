package com.craftersgate.plugin.bus;

import com.craftersgate.api.wire.GateArg;
import com.craftersgate.api.wire.GateEnvelope;
import com.craftersgate.api.wire.GateWire;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.plugin.Plugin;

import java.util.List;
import java.util.UUID;

/**
 * The two things the proxy genuinely cannot see: what a player broke, and how fast this server is
 * ticking.
 *
 * <p>Both are observations, not decisions. This class builds the envelope, stamps the flags the
 * core would otherwise have to ask for, and ships it up the bus. Whether an alert is raised, how
 * often it is throttled and who receives it is decided in Rust.</p>
 *
 * <p>Only watched-material filtering happens on the core: sending every broken block would put one
 * plugin message per block on the bus. The material name is the only payload the rule needs, so
 * that is all that is sent.</p>
 */
public final class BackendObservers implements Listener {

    /** Same permission the standalone listener used to skip a miner entirely. */
    private static final String ALERT_BYPASS = "craftersstaff.alerts.bypass";

    /** A player with no connection to carry the frame: TPS is sent when someone is online. */
    private static final UUID SERVER_SUBJECT = new UUID(0L, 0L);

    /** Ticks between TPS reports. Five seconds at 20 tps: enough to be stable, rare enough to be free. */
    private static final int REPORT_EVERY_TICKS = 100;

    /** One second of tick lengths, so a single stutter does not raise an alert on its own. */
    private static final int SAMPLE_COUNT = 100;

    private final BackendBus bus;
    private final long[] samples = new long[SAMPLE_COUNT];

    private int cursor;
    private int filled;
    private int ticks;
    private long lastTick = System.nanoTime();

    private BackendObservers(BackendBus bus) {
        this.bus = bus;
    }

    /** Starts the mining listener and the one-second TPS sampler. */
    public static BackendObservers install(Plugin plugin, BackendBus bus) {
        BackendObservers observers = new BackendObservers(bus);
        Bukkit.getPluginManager().registerEvents(observers, plugin);
        Bukkit.getScheduler().runTaskTimer(plugin, observers::sample, 1L, 1L);
        return observers;
    }

    // -----------------------------------------------------------------------------------------
    // Mining
    // -----------------------------------------------------------------------------------------

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        Player miner = event.getPlayer();
        int flags = 0;
        if (miner.hasPermission(ALERT_BYPASS) || miner.getGameMode() == GameMode.CREATIVE) {
            flags = GateWire.StaffFlags.ALERT_BYPASS;
        }

        GateEnvelope envelope = GateEnvelope
                .of(GateWire.StaffEvent.ALERT_MINING, miner.getUniqueId())
                .withFlags(flags)
                .with(GateArg.of(System.currentTimeMillis()))
                .with(GateArg.text(event.getBlock().getType().name()))
                .with(GateArg.text(miner.getName()));

        bus.relay(miner, envelope);
    }

    // -----------------------------------------------------------------------------------------
    // TPS
    // -----------------------------------------------------------------------------------------

    /**
     * Runs once per tick and keeps a one-second window of real tick lengths.
     *
     * <p>A tick task that arrives late measures the delay, so the average over the window is the
     * server's actual rate rather than the rate it was asked for. That is the number a lag alert
     * should use; {@code Bukkit.getTPS()} does not exist on every supported version.</p>
     */
    private void sample() {
        long now = System.nanoTime();
        samples[cursor] = now - lastTick;
        lastTick = now;
        cursor = (cursor + 1) % SAMPLE_COUNT;
        if (filled < SAMPLE_COUNT) {
            filled++;
        }

        if (++ticks < REPORT_EVERY_TICKS) {
            return;
        }
        ticks = 0;

        Player carrier = Bukkit.getOnlinePlayers().stream().findFirst().orElse(null);
        if (carrier == null || filled == 0) {
            return;
        }

        long total = 0L;
        for (int index = 0; index < filled; index++) {
            total += samples[index];
        }
        double averageMillis = total / 1_000_000.0 / filled;
        double tps = averageMillis <= 0.0 ? 20.0 : Math.min(20.0, 1_000.0 / averageMillis);

        GateEnvelope envelope = GateEnvelope
                .of(GateWire.StaffEvent.ALERT_TPS, SERVER_SUBJECT)
                .with(GateArg.of(System.currentTimeMillis()))
                .with(GateArg.of(Math.round(tps * 100.0)));

        bus.relay(carrier, envelope);
    }

    /** The most recent reported rate, in hundredths, for diagnostics. Never negative. */
    public int lastTpsHundredths() {
        if (filled == 0) {
            return 2000;
        }
        long total = 0L;
        for (int index = 0; index < filled; index++) {
            total += samples[index];
        }
        double averageMillis = total / 1_000_000.0 / filled;
        double tps = averageMillis <= 0.0 ? 20.0 : Math.min(20.0, 1_000.0 / averageMillis);
        return (int) Math.round(tps * 100.0);
    }

    /** Effect kinds this class reports, useful for a satellite that wants to pre-filter. */
    public static List<Integer> reportedKinds() {
        return List.of(GateWire.StaffEvent.ALERT_MINING, GateWire.StaffEvent.ALERT_TPS);
    }
}
