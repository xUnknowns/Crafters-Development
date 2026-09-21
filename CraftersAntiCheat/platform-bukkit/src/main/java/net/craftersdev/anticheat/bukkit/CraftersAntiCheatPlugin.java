package net.craftersdev.anticheat.bukkit;

import net.craftersdev.anticheat.api.check.CheckCategory;
import net.craftersdev.anticheat.api.check.ICheck;
import net.craftersdev.anticheat.api.data.IPlayerData;
import net.craftersdev.anticheat.api.event.PlayerFlagEvent;
import net.craftersdev.anticheat.api.provider.CraftersAntiCheat;
import net.craftersdev.anticheat.api.provider.CraftersAntiCheatProvider;
import net.craftersdev.anticheat.bukkit.alerts.AlertManager;
import net.craftersdev.anticheat.bukkit.command.CommandManager;
import net.craftersdev.anticheat.bukkit.config.ConfigManager;
import net.craftersdev.anticheat.bukkit.config.Messages;
import net.craftersdev.anticheat.bukkit.event.EventBus;
import net.craftersdev.anticheat.bukkit.event.FlagContext;
import net.craftersdev.anticheat.bukkit.listeners.CombatListener;
import net.craftersdev.anticheat.bukkit.listeners.MovementListener;
import net.craftersdev.anticheat.bukkit.listeners.PlayerConnectionListener;
import net.craftersdev.anticheat.bukkit.listeners.TickListener;
import net.craftersdev.anticheat.core.CraftersAntiCheatCore;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

import net.craftersdev.anticheat.bukkit.protocol.PacketHandler;
import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

public class CraftersAntiCheatPlugin extends JavaPlugin implements CraftersAntiCheat {

    private CraftersAntiCheatCore core;
    private ConfigManager configManager;
    private AlertManager alertManager;
    private EventBus eventBus;
    private MovementListener movementListener;
    private int recoveryTaskId;

    @Override
    public void onLoad() {
        getLogger().info("CraftersAntiCheat is loading...");
    }

    @Override
    public void onEnable() {
        try {
            getLogger().info("CraftersAntiCheat enabling...");

            this.core = CraftersAntiCheatCore.getInstance();
            this.core.init();

            this.configManager = new ConfigManager(this);
            this.configManager.loadConfig();

            Messages.init(this);

            this.alertManager = new AlertManager(this, configManager);

            this.eventBus = new EventBus(this, this::onFlagForwarded);

            registerListeners();

            registerProtocolLibSafe();

            registerCommands();

            CraftersAntiCheatProvider.setInstance(this);

            registerPlaceholderAPISafe();

            schedulePeriodicTasks();

            Bukkit.getOnlinePlayers().forEach(player -> {
                core.getPlayerDataManager().getOrCreate(player.getUniqueId(), player.getName());
                core.getCheckManager().getChecks().forEach(check -> {
                    if (check instanceof net.craftersdev.anticheat.core.check.AbstractCheck abs) {
                        configManager.loadCheckSettings(abs);
                    }
                });
            });

            getLogger().info("CraftersAntiCheat enabled successfully.");
            getLogger().info("Loaded checks: " + core.getCheckManager().size());
        } catch (Exception e) {
            getLogger().severe("Failed to enable CraftersAntiCheat: " + e.getMessage());
            e.printStackTrace();
            Bukkit.getPluginManager().disablePlugin(this);
        }
    }

    @Override
    public void onDisable() {
        getLogger().info("CraftersAntiCheat disabling...");

        try {
            if (recoveryTaskId != 0) {
                Bukkit.getScheduler().cancelTask(recoveryTaskId);
            }
        } catch (Exception ignored) {
        }

        if (movementListener != null) {
            try {
                movementListener.shutdown();
            } catch (Exception ignored) {
            }
        }

        if (alertManager != null) {
            try {
                alertManager.clearAll();
            } catch (Exception ignored) {
            }
        }

        try {
            CraftersAntiCheatProvider.setInstance(null);
        } catch (Exception ignored) {
        }

        if (core != null) {
            try {
                core.shutdown();
            } catch (Exception ignored) {
            }
        }

        getLogger().info("CraftersAntiCheat disabled.");
    }

    private void registerListeners() {
        PluginManager pm = Bukkit.getPluginManager();

        PlayerConnectionListener connectionListener = new PlayerConnectionListener(
                core, configManager, alertManager
        );
        pm.registerEvents(connectionListener, this);

        this.movementListener = new MovementListener(core);
        pm.registerEvents(movementListener, this);

        CombatListener combatListener = new CombatListener(core);
        pm.registerEvents(combatListener, this);

        TickListener.registerSafe(this, core);

        pm.registerEvents(new Listener() {
            @EventHandler
            public void onFlag(PlayerFlagEvent event) {
                alertManager.broadcastFlag(event);
            }
        }, this);
    }

    private void registerProtocolLibSafe() {
        PacketHandler.registerSafe(this, core, eventBus);
    }

    private void registerCommands() {
        CommandManager commandManager = new CommandManager(
                this, core, configManager, alertManager
        );
        try {
            var cac = getCommand("craftersanticheat");
            var alias = getCommand("cac");
            if (cac != null) {
                cac.setExecutor(commandManager);
                cac.setTabCompleter(commandManager);
            }
            if (alias != null) {
                alias.setExecutor(commandManager);
                alias.setTabCompleter(commandManager);
            }
        } catch (Exception e) {
            getLogger().warning("Failed to register commands (may not be in plugin.yml): " + e.getMessage());
        }
    }

    private void registerPlaceholderAPISafe() {
        PluginManager pm = Bukkit.getPluginManager();
        if (pm.getPlugin("PlaceholderAPI") == null) {
            getLogger().info("PlaceholderAPI not found - placeholders disabled.");
            return;
        }
        try {
            Class<?> expansionClass = Class.forName(
                    "net.craftersdev.anticheat.bukkit.papi.AnticheatExpansion"
            );
            Object expansion = expansionClass
                    .getConstructor(CraftersAntiCheatCore.class, String.class)
                    .newInstance(core, getDescription().getVersion());
            Method registerMethod = expansionClass.getMethod("register");
            Object result = registerMethod.invoke(expansion);
            boolean ok = result instanceof Boolean b && b;
            if (ok) {
                getLogger().info("PlaceholderAPI expansion registered.");
            } else {
                getLogger().warning("PlaceholderAPI expansion failed to register.");
            }
        } catch (Throwable t) {
            getLogger().warning("Failed to register PlaceholderAPI expansion: " + t.getMessage());
        }
    }

    private void schedulePeriodicTasks() {
        recoveryTaskId = Bukkit.getScheduler().scheduleSyncRepeatingTask(
                this,
                () -> {
                    long now = System.currentTimeMillis();
                    core.getTrustScoreManager().tickRecoveryForAll(
                            core.getPlayerDataManager().all(), now
                    );
                },
                20L,
                20L
        );
    }

    private void onFlagForwarded(FlagContext ctx) {
    }

    @Override
    public @Nullable IPlayerData getPlayerData(@NotNull UUID uuid) {
        return core.getPlayerData(uuid);
    }

    @Override
    public @NotNull IPlayerData getPlayerData(@NotNull Player player) {
        IPlayerData data = core.getPlayerData(player.getUniqueId());
        if (data == null) {
            data = core.getPlayerDataManager().getOrCreate(player.getUniqueId(), player.getName());
        }
        return data;
    }

    @Override
    public double getTrustScore(@NotNull UUID uuid) {
        IPlayerData data = core.getPlayerData(uuid);
        if (data == null) {
            return 100.0;
        }
        return data.getTrustScore();
    }

    @Override
    public int getViolations(@NotNull UUID uuid, @NotNull CheckCategory category) {
        IPlayerData data = core.getPlayerData(uuid);
        if (data == null) {
            return 0;
        }
        return data.getViolationsByCategory().getOrDefault(category, 0);
    }

    @Override
    public int getTotalViolations(@NotNull UUID uuid) {
        IPlayerData data = core.getPlayerData(uuid);
        if (data == null) {
            return 0;
        }
        return data.getTotalViolations();
    }

    @Override
    public @NotNull String getStatus(@NotNull UUID uuid) {
        double trust = getTrustScore(uuid);
        if (trust >= 90.0) return "CLEAN";
        if (trust >= 70.0) return "WATCHING";
        if (trust >= 40.0) return "FLAGGED";
        return "PUNISHED";
    }

    @Override
    public boolean isFlagged(@NotNull UUID uuid) {
        IPlayerData data = core.getPlayerData(uuid);
        if (data == null) {
            return false;
        }
        return data.getTotalViolations() > 0;
    }

    @Override
    public @NotNull @Unmodifiable Collection<ICheck> getChecks() {
        return core.getChecks();
    }

    @Override
    public @NotNull Optional<ICheck> getCheck(@NotNull String name) {
        return core.getCheck(name);
    }

    @Override
    public void reload() {
        configManager.reload();
        core.getCheckManager().getChecks().forEach(check -> {
            if (check instanceof net.craftersdev.anticheat.core.check.AbstractCheck abs) {
                configManager.loadCheckSettings(abs);
            }
        });
    }
}
