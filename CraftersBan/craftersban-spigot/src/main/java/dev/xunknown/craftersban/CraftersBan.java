package dev.xunknown.craftersban;
import net.kyori.adventure.text.Component;

import dev.xunknown.craftersban.commands.AltsCommand;
import dev.xunknown.craftersban.commands.BanCommand;
import dev.xunknown.craftersban.commands.BanListCommand;
import dev.xunknown.craftersban.commands.CheckBanCommand;
import dev.xunknown.craftersban.commands.CheckMuteCommand;
import dev.xunknown.craftersban.commands.CheckWarnCommand;
import dev.xunknown.craftersban.commands.CraftersBanAdminCommand;
import dev.xunknown.craftersban.commands.CraftersBanTabCompleter;
import dev.xunknown.craftersban.commands.GeoIpCommand;
import dev.xunknown.craftersban.commands.HelpCommand;
import dev.xunknown.craftersban.commands.HistoryCommand;
import dev.xunknown.craftersban.commands.IpBanCommand;
import dev.xunknown.craftersban.commands.IpMuteCommand;
import dev.xunknown.craftersban.commands.KickCommand;
import dev.xunknown.craftersban.commands.LastUuidCommand;
import dev.xunknown.craftersban.commands.LockdownCommand;
import dev.xunknown.craftersban.commands.MuteChatCommand;
import dev.xunknown.craftersban.commands.MuteCommand;
import dev.xunknown.craftersban.commands.MuteListCommand;
import dev.xunknown.craftersban.commands.PunishCommand;
import dev.xunknown.craftersban.commands.UnbanCommand;
import dev.xunknown.craftersban.commands.UnmuteCommand;
import dev.xunknown.craftersban.commands.UnwarnCommand;
import dev.xunknown.craftersban.commands.WarnCommand;
import dev.xunknown.craftersban.commands.WarnListCommand;
import dev.xunknown.craftersban.api.CraftersBanAPI;
import dev.xunknown.craftersban.config.ConfigManager;
import dev.xunknown.craftersban.api.PunishmentRepository;
import dev.xunknown.craftersban.gate.BanGate;
import dev.xunknown.craftersban.gate.RustPunishmentRepository;
import dev.xunknown.craftersban.inject.CraftersBanModule;
import dev.xunknown.craftersban.listeners.AsyncPlayerChatListener;
import dev.xunknown.craftersban.listeners.PlayerCommandListener;
import dev.xunknown.craftersban.listeners.PlayerJoinListener;
import dev.xunknown.craftersban.listeners.PlayerLoginListener;
import dev.xunknown.craftersban.listeners.PlayerQuitListener;
import dev.xunknown.craftersban.managers.DiscordWebhookManager;
import dev.xunknown.craftersban.managers.GeoIpManager;
import dev.xunknown.craftersban.managers.LockdownManager;
import dev.xunknown.craftersban.managers.MessageManager;
import dev.xunknown.craftersban.managers.PunishmentLogger;
import dev.xunknown.craftersban.managers.PunishmentManager;
import dev.xunknown.craftersban.managers.ShadowBanManager;
import dev.xunknown.craftersban.managers.TrackManager;
import dev.xunknown.craftersban.api.models.Punishment;
import dev.xunknown.craftersban.network.BackendNetworkBridge;
import dev.xunknown.craftersban.utils.UUIDFetcher;
import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.UUID;

import com.google.inject.Guice;
import com.google.inject.Injector;

import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

public class CraftersBan extends JavaPlugin {
    private static final UUID ZERO_UUID = UUID.fromString("00000000-0000-0000-0000-000000000000");

    // ── Infra ──────────────────────────────────────────────────────────────
    private ConfigManager configManager;
    private volatile Environment environment;

    // ── Repository & Rust Gate Bridge ─────────────────────────────────────
    private BanGate banGate;
    private PunishmentRepository punishmentRepository;

    // ── Guice-managed singletons ───────────────────────────────────────────
    private Injector injector;
    private MessageManager messageManager;
    @SuppressWarnings("deprecation")
    private PunishmentManager punishmentManager;
    private ShadowBanManager shadowBanManager;
    private TrackManager trackManager;
    private UUIDFetcher uuidFetcher;
    private DiscordWebhookManager discordWebhookManager;
    private LockdownManager lockdownManager;
    private GeoIpManager geoIpManager;
    private BackendNetworkBridge backendNetworkBridge;
    private dev.xunknown.craftersban.utils.UpdateChecker updateChecker;

    private org.bukkit.scheduler.BukkitTask telemetryTask;
    private org.bukkit.scheduler.BukkitTask discordBotTask;
    private volatile long discordLaunchStartedAtMs;
    private volatile boolean discordAwaitingOnline;

    private dev.xunknown.craftersban.utils.BackendPlatform backendPlatform;

    @Override
    public void onEnable() {
        long startedAt = System.nanoTime();

        backendPlatform = dev.xunknown.craftersban.utils.BackendPlatform.detect();
        if (!backendPlatform.isSupported()) {
            String rule = "+" + "-".repeat(68) + "+";
            getLogger().severe(rule);
            getLogger().severe("| CraftersBan v" + getPluginVersion() + " - UNSUPPORTED PLATFORM");
            getLogger().severe("| Detected : " + backendPlatform.summary());
            getLogger().severe("| Reason   : " + backendPlatform.rejectionReason());
            getLogger().severe(rule);
            Bukkit.getPluginManager().disablePlugin(this);
            return;
        }

        // ── 1. Ensure data folder exists ───────────────────────────────────
        if (!getDataFolder().exists()) {
            getDataFolder().mkdirs();
        }

        // ── 2. ConfigManager — MUST be first (everything reads from it) ────
        configManager = new ConfigManager(this);
        configManager.loadAll();

        // ── 3. Environment detection ───────────────────────────────────────
        environment = detectEnvironment();

        // ── 4. Connect CraftersGate Rust Core & Native Repository ──────────
        banGate = BanGate.connect(this);
        if (banGate == null) {
            Bukkit.getPluginManager().disablePlugin(this);
            return;
        }
        BanGate.setActive(banGate);
        String version = getPluginVersion();
        banGate.reportTelemetryConfig(version, configManager.isTelemetryEnabled());

        try {
            this.punishmentRepository = new RustPunishmentRepository(
                    banGate, configManager, getDataFolder().toPath());
            this.punishmentRepository.init();
        } catch (Exception exception) {
            getLogger().severe("Failed to initialize Rust database: " + exception.getMessage());
            BanGate.clearActive();
            Bukkit.getPluginManager().disablePlugin(this);
            return;
        }

        // ── 5. Guice — inject all managers/utilities ───────────────────────
        injector = Guice.createInjector(new CraftersBanModule(this));

        messageManager        = injector.getInstance(MessageManager.class);
        @SuppressWarnings("deprecation")
        PunishmentManager pm  = injector.getInstance(PunishmentManager.class);
        punishmentManager     = pm;
        shadowBanManager      = injector.getInstance(ShadowBanManager.class);
        trackManager          = injector.getInstance(TrackManager.class);
        uuidFetcher           = injector.getInstance(UUIDFetcher.class);
        discordWebhookManager = injector.getInstance(DiscordWebhookManager.class);
        lockdownManager       = injector.getInstance(LockdownManager.class);
        geoIpManager          = injector.getInstance(GeoIpManager.class);

        // ── 6. Network bridge (proxy environments only) ────────────────────
        boolean bridgeEnabled = (environment == Environment.VELOCITY || environment == Environment.BUNGEECORD);
        if (bridgeEnabled) {
            backendNetworkBridge = injector.getInstance(BackendNetworkBridge.class);
            backendNetworkBridge.register();
            scheduleProxyFallbackCheck();
        }

        // ── 7. API, listeners, commands & periodic tasks ───────────────────
        CraftersBanAPI api = injector.getInstance(CraftersBanAPI.class);
        Bukkit.getServicesManager().register(CraftersBanAPI.class, api, this,
                org.bukkit.plugin.ServicePriority.Normal);

        registerListeners(injector);
        registerCommands(injector);
        registerTabCompleters(injector);
        startExpiryTask();
        startTelemetryTask();
        launchDiscordBot(true);
        startDiscordBotTask();

        updateChecker = new dev.xunknown.craftersban.utils.UpdateChecker(this);
        updateChecker.checkForUpdates();

        // ── 8. PlaceholderAPI & Startup Summary ────────────────────────────
        boolean hasPapi = Bukkit.getPluginManager().getPlugin("PlaceholderAPI") != null;
        if (hasPapi) {
            new dev.xunknown.craftersban.api.CraftersBanPlaceholderExpansion(this, punishmentRepository).register();
        }

        long elapsedMs = Math.max(1L, (System.nanoTime() - startedAt) / 1_000_000L);
        printStartupBanner(version, bridgeEnabled, hasPapi, elapsedMs);
    }

    @Override
    public void onDisable() {
        if (discordBotTask != null) {
            discordBotTask.cancel();
            discordBotTask = null;
        }
        if (telemetryTask != null) {
            telemetryTask.cancel();
            telemetryTask = null;
        }
        if (banGate != null) {
            banGate.shutdownDiscordBot();
            banGate.reportTelemetryStatus(getPluginVersion(), false, false);
        }
        if (geoIpManager != null) {
            geoIpManager.close();
        }
        if (backendNetworkBridge != null) {
            backendNetworkBridge.unregister();
        }
        getServer().getServicesManager().unregisterAll(this);
        if (punishmentRepository != null) {
            try {
                punishmentRepository.close();
            } catch (IOException e) {
                getLogger().warning("Error closing repository: " + e.getMessage());
            }
        }
        BanGate.clearActive();
        getLogger().info("CraftersBan v" + getPluginVersion() + " disabled.");
    }

    private void printStartupBanner(String version, boolean bridgeEnabled, boolean hasPapi, long elapsedMs) {
        String storageEngine = configManager.isLocalDatabase() ? "SQLITE (Rust)" : "MYSQL (Rust)";
        String telemetryState = configManager.isTelemetryEnabled()
                ? "&aActive -> CraftersGate consolidated pulse"
                : "&eDisabled in config.yml";
        String bridgeState = bridgeEnabled
                ? "&aEnabled (" + environment.name() + ")"
                : "&7Standalone mode (Backend)";
        String papiState = hasPapi
                ? "&aHooked (%craftersban_...% active)"
                : "&eNot installed &7(optional — install PlaceholderAPI for placeholders)";

        String rule = "&8+" + "-".repeat(68) + "+";
        sendConsoleLine(rule);
        sendConsoleLine("&8| &c&lCraftersBan &6&lv" + version + " &8· &fRECODING");
        sendConsoleLine("&8| &7Punishment & Network Moderation Suite");
        sendConsoleLine(rule);
        sendConsoleLine("&8| &7Backend     &8> &b" + (backendPlatform != null ? backendPlatform.summary() : "Paper/Purpur"));
        sendConsoleLine("&8| &7Core        &8> &b" + banGate.coreGreeting() + " &8(protocol v" + com.craftersgate.api.GateVersions.PROTOCOL_VERSION + ")");
        sendConsoleLine("&8| &7Storage     &8> &f" + storageEngine);
        sendConsoleLine("&8| &7Environment &8> " + bridgeState);
        sendConsoleLine("&8| &7Telemetry   &8> " + telemetryState);
        sendConsoleLine("&8| &7Hooks       &8> " + papiState);
        sendConsoleLine("&8| &7Ready       &8> &aEnabled in " + elapsedMs + "ms");
        sendConsoleLine(rule);
    }

    private void sendConsoleLine(String miniOrLegacy) {
        Component rendered = messageManager.parseComponent(miniOrLegacy);
        Bukkit.getConsoleSender().sendMessage(rendered);
    }

    private void registerCommands(Injector injector) {
        bindCommand("ban", injector.getInstance(BanCommand.class));
        bindCommand("ipban", injector.getInstance(IpBanCommand.class));
        bindCommand("mute", injector.getInstance(MuteCommand.class));
        bindCommand("ipmute", injector.getInstance(IpMuteCommand.class));
        bindCommand("kick", injector.getInstance(KickCommand.class));
        bindCommand("warn", injector.getInstance(WarnCommand.class));
        bindCommand("unban", injector.getInstance(UnbanCommand.class));
        bindCommand("unmute", injector.getInstance(UnmuteCommand.class));
        UnwarnCommand unwarnCmd = injector.getInstance(UnwarnCommand.class);
        bindCommand("unwarn", unwarnCmd);
        bindCommand("removewarn", unwarnCmd);
        bindCommand("history", injector.getInstance(HistoryCommand.class));
        bindCommand("banlist", injector.getInstance(BanListCommand.class));
        bindCommand("mutelist", injector.getInstance(MuteListCommand.class));
        bindCommand("warnlist", injector.getInstance(WarnListCommand.class));
        bindCommand("checkban", injector.getInstance(CheckBanCommand.class));
        bindCommand("checkmute", injector.getInstance(CheckMuteCommand.class));
        bindCommand("checkwarn", injector.getInstance(CheckWarnCommand.class));
        bindCommand("alts", injector.getInstance(AltsCommand.class));
        bindCommand("geoip", injector.getInstance(GeoIpCommand.class));
        bindCommand("lastuuid", injector.getInstance(LastUuidCommand.class));
        bindCommand("craftersban", injector.getInstance(CraftersBanAdminCommand.class));
        bindCommand("punish", injector.getInstance(PunishCommand.class));
        bindCommand("lockdown", injector.getInstance(LockdownCommand.class));
        bindCommand("mutechat", injector.getInstance(MuteChatCommand.class));
        bindCommand("craftersbanadmin", injector.getInstance(CraftersBanAdminCommand.class));
        bindCommand("help", injector.getInstance(HelpCommand.class));

        bindCommand("shadowban", injector.getInstance(dev.xunknown.craftersban.commands.ShadowBanCommand.class));
        bindCommand("rollback", injector.getInstance(dev.xunknown.craftersban.commands.RollbackCommand.class));
        bindCommand("sanctionlogs", injector.getInstance(dev.xunknown.craftersban.commands.SanctionLogsCommand.class));
        bindCommand("log", injector.getInstance(dev.xunknown.craftersban.commands.LogCommand.class));
        bindCommand("clearhistory", injector.getInstance(dev.xunknown.craftersban.commands.ClearHistoryCommand.class));
    }

    @SuppressWarnings("deprecation")
    private void bindCommand(String name, org.bukkit.command.CommandExecutor executor) {
        org.bukkit.command.PluginCommand cmd = getCommand(name);
        if (cmd == null) {
            return;
        }
        cmd.setExecutor(executor);
        cmd.setPermissionMessage(messageManager.get("errors.no-permission"));
    }

    private void startTelemetryTask() {
        String version = getPluginVersion();
        telemetryTask = Bukkit.getScheduler().runTaskTimerAsynchronously(this, () -> {
            if (banGate != null && configManager != null) {
                banGate.reportTelemetryStatus(version, true, configManager.isTelemetryEnabled());
            }
        }, 6000L, 6000L);
    }

    public void launchDiscordBot(boolean initialStartup) {
        if (banGate == null || configManager == null) {
            return;
        }
        dev.xunknown.craftersban.discord.DiscordBotConfigData botCfg = configManager.buildDiscordBotConfigData();
        discordAwaitingOnline = false;
        boolean launched = dev.xunknown.craftersban.discord.DiscordBotConfigData.launchWithStartupChecks(
                botCfg,
                msg -> getLogger().info(msg),
                msg -> getLogger().warning(msg),
                () -> banGate.configureDiscordBot(botCfg.toJson(), configManager.getServerName())
        );
        if (launched) {
            discordLaunchStartedAtMs = System.currentTimeMillis();
            discordAwaitingOnline = true;
        } else if (!initialStartup) {
            banGate.configureDiscordBot(botCfg.toJson(), configManager.getServerName());
        }
    }

    private void startDiscordBotTask() {
        final java.util.concurrent.atomic.AtomicInteger ticks = new java.util.concurrent.atomic.AtomicInteger();
        discordBotTask = Bukkit.getScheduler().runTaskTimerAsynchronously(this, () -> {
            if (banGate == null) {
                return;
            }
            if (ticks.getAndIncrement() % 15 == 0 && punishmentRepository != null) {
                banGate.updateDiscordBotStats(
                    Bukkit.getOnlinePlayers().size(),
                    Bukkit.getMaxPlayers(),
                    punishmentRepository.countTotalBans(),
                    punishmentRepository.countTotalActiveBans(),
                    punishmentRepository.countTotalPunishments()
                );
                Bukkit.getScheduler().runTask(this, () -> {
                    for (Player online : Bukkit.getOnlinePlayers()) {
                        syncDiscordPlayerState(online, true);
                    }
                });
            }
            List<String> actions = banGate.pollDiscordActions();
            if (!actions.isEmpty()) {
                Bukkit.getScheduler().runTask(this, () -> {
                    for (String raw : actions) {
                        handleDiscordAction(dev.xunknown.craftersban.discord.DiscordBotAction.fromJson(raw));
                    }
                });
            }
            if (discordAwaitingOnline && (System.currentTimeMillis() - discordLaunchStartedAtMs) >= 16_000L) {
                discordAwaitingOnline = false;
                getLogger().warning("[DiscordBot] Still waiting for Discord Gateway confirmation (check bot token, internet access, or firewall).");
            }
        }, 20L, 40L);
    }

    private void handleDiscordAction(dev.xunknown.craftersban.discord.DiscordBotAction action) {
        if (action == null) {
            return;
        }
        if (dev.xunknown.craftersban.discord.DiscordBotConfigData.handleStatusAction(
                action,
                msg -> getLogger().info(msg),
                msg -> getLogger().warning(msg),
                state -> {
                    if ("ONLINE".equals(state) || "ERROR".equals(state)) {
                        discordAwaitingOnline = false;
                    }
                })) {
            return;
        }
        Punishment p = action.toPunishment();
        String idStr = String.valueOf(p.getTypeId());
        if ("ban".equalsIgnoreCase(action.action)) {
            String durationText = p.isPermanent()
                ? dev.xunknown.craftersban.utils.TimeFormatter.getPermanentLabel()
                : dev.xunknown.craftersban.utils.TimeFormatter.formatDuration(p.getDuration());

            Player target = p.getUuid() != null ? Bukkit.getPlayer(p.getUuid()) : null;
            if (target == null && p.getName() != null) {
                target = Bukkit.getPlayerExact(p.getName());
            }
            if (target != null && target.isOnline()) {
                Component kickScreen = messageManager.getKickScreenComponent(
                    p.isPermanent() ? "ban" : "ban.temp", p);
                target.kick(kickScreen);
            }

            Component staffMsg = messageManager.getComponent(
                "ban.staff-notify",
                "%craftersban_player%", p.getName(),
                "%craftersban_staff%", p.getStaffName(),
                "%craftersban_reason%", p.getReason(),
                "%craftersban_id%", idStr,
                "%craftersban_server%", p.getServer(),
                "%craftersban_duration%", durationText,
                "%craftersban_server_online%", String.valueOf(Bukkit.getOnlinePlayers().size())
            );
            for (Player online : Bukkit.getOnlinePlayers()) {
                if (dev.xunknown.craftersban.utils.CommandPermissions.has(online, "craftersban.notify")) {
                    online.sendMessage(staffMsg);
                }
            }
            messageManager.broadcastLocal(
                "ban.broadcast",
                false,
                "%craftersban_player%", p.getName(),
                "%craftersban_staff%", p.getStaffName(),
                "%craftersban_reason%", p.getReason(),
                "%craftersban_duration%", durationText,
                "%craftersban_id%", idStr,
                "%craftersban_server%", p.getServer()
            );
            String proxyBroadcast = messageManager.buildProxyBroadcast(
                "ban.proxy-broadcast",
                false,
                "%craftersban_player%", p.getName(),
                "%craftersban_staff%", p.getStaffName(),
                "%craftersban_reason%", p.getReason(),
                "%craftersban_duration%", durationText,
                "%craftersban_id%", idStr,
                "%craftersban_server%", p.getServer()
            );
            syncPunishmentApplied(p, proxyBroadcast, staffMsg, "craftersban.notify");
            Bukkit.getScheduler().runTaskAsynchronously(this, () -> getPunishmentLogger().log(p));
        } else if ("unban".equalsIgnoreCase(action.action)) {
            Component staffMsg = messageManager.getComponent(
                "unban.staff-notify",
                "%craftersban_player%", p.getName(),
                "%craftersban_staff%", p.getStaffName(),
                "%craftersban_server%", p.getServer(),
                "%craftersban_id%", idStr,
                "%craftersban_server_online%", String.valueOf(Bukkit.getOnlinePlayers().size())
            );
            for (Player online : Bukkit.getOnlinePlayers()) {
                if (dev.xunknown.craftersban.utils.CommandPermissions.has(online, "craftersban.notify")) {
                    online.sendMessage(staffMsg);
                }
            }
            messageManager.broadcastLocal(
                "unban.broadcast",
                false,
                "%craftersban_player%", p.getName(),
                "%craftersban_staff%", p.getStaffName(),
                "%craftersban_id%", idStr,
                "%craftersban_server%", p.getServer()
            );
            String proxyBroadcast = messageManager.buildProxyBroadcast(
                "unban.proxy-broadcast",
                false,
                "%craftersban_player%", p.getName(),
                "%craftersban_staff%", p.getStaffName(),
                "%craftersban_id%", idStr,
                "%craftersban_server%", p.getServer()
            );
            syncPunishmentRemoved(p, proxyBroadcast, staffMsg, "craftersban.notify", Bukkit.getConsoleSender());
        }
    }

    private void registerTabCompleters(Injector injector) {
        CraftersBanTabCompleter tabCompleter = injector.getInstance(CraftersBanTabCompleter.class);
        String[] commands = {
            "ban", "ipban", "mute", "ipmute", "kick", "warn",
            "unban", "unmute", "unwarn", "removewarn",
            "history", "clearhistory", "checkban", "checkmute", "checkwarn",
            "alts", "geoip", "lastuuid",
            "craftersban", "craftersbanadmin", "punish",
            "shadowban", "rollback", "sanctionlogs", "log"
        };
        for (String name : commands) {
            org.bukkit.command.PluginCommand cmd = getCommand(name);
            if (cmd != null) {
                cmd.setTabCompleter(tabCompleter);
            }
        }
    }

    private void registerListeners(Injector injector) {
        getServer().getPluginManager().registerEvents(injector.getInstance(PlayerLoginListener.class), this);
        getServer().getPluginManager().registerEvents(injector.getInstance(PlayerJoinListener.class), this);
        getServer().getPluginManager().registerEvents(injector.getInstance(PlayerQuitListener.class), this);
        getServer().getPluginManager().registerEvents(injector.getInstance(dev.xunknown.craftersban.listeners.PlayerChatListener.class), this);
        getServer().getPluginManager().registerEvents(injector.getInstance(AsyncPlayerChatListener.class), this);
        getServer().getPluginManager().registerEvents(injector.getInstance(PlayerCommandListener.class), this);
        getServer().getPluginManager().registerEvents(injector.getInstance(dev.xunknown.craftersban.listeners.ShadowBanListener.class), this);
        getServer().getPluginManager().registerEvents(injector.getInstance(dev.xunknown.craftersban.listeners.MenuListener.class), this);
    }

    private void scheduleProxyFallbackCheck() {
        String host = configManager.getProxyTcpHost();
        if (host != null && !host.isBlank() && configManager.isLocalDatabase()) {
            // TcpProxyClient handles its own 2-attempt check (1s + 1s).
            return;
        }
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (environment == Environment.BACKEND) return;
            if (backendNetworkBridge != null && backendNetworkBridge.isTcpConnected()) return;
            if (Bukkit.getOnlinePlayers().isEmpty()) {
                Bukkit.getScheduler().runTaskLater(this, () -> {
                    if (environment != Environment.BACKEND
                            && (backendNetworkBridge == null || !backendNetworkBridge.isTcpConnected())
                            && Bukkit.getOnlinePlayers().isEmpty()) {
                        activateStandaloneMode();
                    }
                }, 20L);
            }
        }, 20L);
    }

    private void startExpiryTask() {
        long intervalTicks = configManager.getExpiryCheckInterval() * 20L;
        Bukkit.getScheduler().runTaskTimerAsynchronously(this, () ->
            punishmentRepository.expireActivePunishments()
        , intervalTicks, intervalTicks);
    }

    private Environment detectEnvironment() {
        boolean isBungee = false;
        boolean isVelocity = false;

        try {
            Class<?> globalConfigClass = Class.forName("io.papermc.paper.configuration.GlobalConfiguration");
            Object globalConfig = globalConfigClass.getMethod("get").invoke(null);
            Object proxies = globalConfig.getClass().getField("proxies").get(globalConfig);
            Object velocity = proxies.getClass().getField("velocity").get(proxies);
            isVelocity = velocity.getClass().getField("enabled").getBoolean(velocity);
        } catch (Error | Exception ignored) {
            try {
                File serverRoot = Bukkit.getWorldContainer().getAbsoluteFile().getParentFile();
                if (serverRoot == null) {
                    serverRoot = new File(".");
                }
                File paperYml = new File(serverRoot, "paper.yml");
                if (paperYml.isFile()) {
                    var yml = org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(paperYml);
                    isVelocity = yml.getBoolean("settings.velocity-support.enabled", false);
                }
            } catch (Error | Exception ignored2) {}
        }

        if (!isVelocity) {
            try {
                File serverRoot = Bukkit.getWorldContainer().getAbsoluteFile().getParentFile();
                if (serverRoot == null) {
                    serverRoot = new File(".");
                }
                File spigotYml = new File(serverRoot, "spigot.yml");
                if (spigotYml.isFile()) {
                    var yml = org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(spigotYml);
                    isBungee = yml.getBoolean("settings.bungeecord", false);
                }
            } catch (Error | Exception ignored) {}
        }

        if (isVelocity) return Environment.VELOCITY;
        if (isBungee)   return Environment.BUNGEECORD;
        return Environment.BACKEND;
    }

    // ── Public API helpers ─────────────────────────────────────────────────

    /**
     * @deprecated Use {@link #getConfigManager()} typed accessors instead.
     */
    @Deprecated
    public void addMissingKeys(File configFile) {
        getLogger().fine("[CraftersBan] addMissingKeys() delegated to ConfigManager.");
    }

    public void activateStandaloneMode() {
        if (environment == Environment.BACKEND) {
            return;
        }
        environment = Environment.BACKEND;
        if (backendNetworkBridge != null) {
            backendNetworkBridge.unregister();
            backendNetworkBridge = null;
        }
        getLogger().info("[Network] Standalone mode activated (no proxy heard after 2 attempts).");
    }

    public void syncDiscordPlayerState(Player player, boolean online) {
        if (banGate == null || player == null) {
            return;
        }
        boolean isProtected = player.isOp()
                || player.hasPermission("craftersban.player.protect")
                || (configManager != null && configManager.getProtectedPlayersList().stream()
                        .anyMatch(n -> n.equalsIgnoreCase(player.getName())));
        banGate.recordPlayerSeen(player.getUniqueId(), player.getName(), online, isProtected);
    }

    public boolean isProtected(String playerName, CommandSender sender) {
        if (!configManager.isProtectedPlayersEnabled()) return false;
        if (!(sender instanceof Player)) return false;

        boolean canBypass = false;
        if (!configManager.isProtectedConsoleOnlyBypass()) {
            if (sender.isOp()) {
                canBypass = configManager.isAllowOpPunishProtected();
            } else {
                canBypass = sender.hasPermission("craftersban.bypass")
                        || sender.hasPermission(configManager.getProtectedPlayersBypassPermission());
            }
        }
        if (canBypass) {
            return false;
        }

        List<String> protectedList = configManager.getProtectedPlayersList();
        boolean protectedStatus = protectedList.stream().anyMatch(n -> n.equalsIgnoreCase(playerName));

        Player targetOnline = Bukkit.getPlayerExact(playerName);
        if (targetOnline != null
                && (targetOnline.hasPermission("craftersban.player.protect") || targetOnline.isOp())) {
            protectedStatus = true;
        }

        if (protectedStatus) {
            Runnable notify = () -> messageManager.sendComponent(
                    sender, "errors.protected-player", "%craftersban_player%", playerName);
            if (Bukkit.isPrimaryThread()) {
                notify.run();
            } else {
                Bukkit.getScheduler().runTask(this, notify);
            }
            return true;
        }
        return false;
    }

    /**
     * @deprecated Bypasses modular config files — use {@link #getConfigManager()} instead.
     */
    @Deprecated
    public String getConfigString(String path) {
        return configManager.getMainConfig().getString(path);
    }

    public void syncPunishmentApplied(Punishment punishment, String broadcastMessage,
            Component staffMessage, String notifyPermission) {
        if (backendNetworkBridge != null) {
            backendNetworkBridge.sendPunishmentApplied(punishment, broadcastMessage);
        }
    }

    public void syncPunishmentRemoved(Punishment punishment, String broadcastMessage,
            Component staffMessage, String notifyPermission, CommandSender sender) {
        if (backendNetworkBridge != null) {
            backendNetworkBridge.sendPunishmentRemoved(
                punishment, broadcastMessage,
                sender.getName(),
                sender instanceof Player ? ((Player) sender).getUniqueId() : ZERO_UUID
            );
        }
    }

    public void syncLockdownToggle(boolean enabled, String reason, CommandSender sender,
            String broadcastMessage, Component staffMessage, String notifyPermission) {
        if (backendNetworkBridge != null) {
            backendNetworkBridge.sendLockdownToggle(
                enabled, reason,
                sender.getName(),
                sender instanceof Player ? ((Player) sender).getUniqueId() : ZERO_UUID,
                broadcastMessage
            );
        }
    }

    public PunishmentLogger getPunishmentLogger()      { return new PunishmentLogger(); }
    public ConfigManager getConfigManager()             { return configManager; }
    public BanGate getBanGate()                       { return banGate; }
    public PunishmentRepository getPunishmentRepository() { return punishmentRepository; }
    public MessageManager getMessageManager()           { return messageManager; }
    @SuppressWarnings("deprecation")
    public PunishmentManager getPunishmentManager()     { return punishmentManager; }
    public ShadowBanManager getShadowBanManager()       { return shadowBanManager; }
    public TrackManager getTrackManager()               { return trackManager; }
    public UUIDFetcher getUuidFetcher()                 { return uuidFetcher; }
    public UUIDFetcher getUUIDFetcher()                 { return uuidFetcher; }
    public DiscordWebhookManager getDiscordWebhookManager() { return discordWebhookManager; }
    public DiscordWebhookManager getDiscordManager()    { return discordWebhookManager; }
    public LockdownManager getLockdownManager()         { return lockdownManager; }
    public GeoIpManager getGeoIpManager()               { return geoIpManager; }
    public Environment getEnvironment()                 { return environment; }
    public BackendNetworkBridge getBackendNetworkBridge() { return backendNetworkBridge; }
    public dev.xunknown.craftersban.utils.UpdateChecker getUpdateChecker() { return updateChecker; }

    @SuppressWarnings("deprecation")
    public String getPluginVersion() {
        return getDescription().getVersion();
    }

    public CraftersBanAPI getAPI() {
        var reg = getServer().getServicesManager().getRegistration(CraftersBanAPI.class);
        return reg != null ? reg.getProvider() : null;
    }
}

