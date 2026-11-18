package com.craftersgate.plugin.actuator;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

/**
 * The only two threading questions the actuator ever asks.
 *
 * <p>Every server mutation must happen on the main thread. Rather than sprinkle
 * {@code Bukkit.getScheduler()} calls through handlers, the actuator isolates the scheduler behind
 * this seam: production gets the real one, tests get {@link #inline()}.</p>
 */
public interface GateThreads {

    boolean isMain();

    void runOnMain(Runnable task);

    /** Real server scheduling, bound to the owning plugin so the task dies with it. */
    static GateThreads bukkit(Plugin plugin) {
        return new GateThreads() {
            @Override
            public boolean isMain() {
                return Bukkit.isPrimaryThread();
            }

            @Override
            public void runOnMain(Runnable task) {
                Bukkit.getScheduler().runTask(plugin, task);
            }
        };
    }

    /**
     * Runs everything on the calling thread.
     *
     * <p>For tests, and for the degenerate case where the caller already knows it is on the main
     * thread - it never lies about being on it, so effect application stays synchronous.</p>
     */
    static GateThreads inline() {
        return new GateThreads() {
            @Override
            public boolean isMain() {
                return true;
            }

            @Override
            public void runOnMain(Runnable task) {
                task.run();
            }
        };
    }
}
