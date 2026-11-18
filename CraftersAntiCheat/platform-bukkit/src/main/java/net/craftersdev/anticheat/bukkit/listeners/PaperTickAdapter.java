package net.craftersdev.anticheat.bukkit.listeners;

// Paper declares the tick events in the destroystokyo package; io.papermc.paper.event.server
// has no ServerTickEndEvent, which is why platform-bukkit failed to compile.
import com.destroystokyo.paper.event.server.ServerTickEndEvent;
import org.bukkit.Bukkit;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;

/**
 * Paper-only adapter that listens to {@link ServerTickEndEvent} for precise TPS/MSPT sampling.
 * This class is only class-loaded when Paper is detected, so Spigot servers will never link it.
 */
final class PaperTickAdapter implements Listener {

    private final TickListener parent;

    private PaperTickAdapter(TickListener parent) {
        this.parent = parent;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onTickEnd(ServerTickEndEvent event) {
        double tps;
        double mspt;
        try {
            tps = Bukkit.getServer().getTPS()[0];
        } catch (Throwable t) {
            tps = 20.0;
        }
        try {
            mspt = Bukkit.getServer().getAverageTickTime();
        } catch (Throwable t) {
            mspt = 50.0;
        }
        parent.updateMetrics(tps, mspt);
    }

    static void register(Plugin plugin, TickListener parent) {
        Bukkit.getPluginManager().registerEvents(new PaperTickAdapter(parent), plugin);
    }
}
