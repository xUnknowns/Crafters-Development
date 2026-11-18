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
import dev.xunknown.craftersban.core.repository.CachedPunishmentRepository;
import dev.xunknown.craftersban.core.repository.SqlPunishmentRepository;
import dev.xunknown.craftersban.core.redis.RedisManager;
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
    private Environment environment;

    // ── Repository (JDBC + Caffeine cache) ────────────────────────────────
    private PunishmentRepository punishmentRepository;
    private RedisManager redisManager;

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

    @Override
    public void onEnable() {
        // ── 1. Ensure data folder exists ───────────────────────────────────
        if (!getDataFolder().exists()) {
            getDataFolder().mkdirs();
        }

        // ── 2. ConfigManager — MUST be first (everything reads from it) ────
        configManager = new ConfigManager(this);
        configManager.loadAll();

        // ── 3. Environment detection ───────────────────────────────────────
        environment = detectEnvironment();

        // ── 4. Database & Repository (Core) ───────────────────────────────
        try {
            String dbType = configManager.getDatabaseType();
            String host = configManager.getMainConfig().getString("host", "localhost");
            int port = configManager.getMainConfig().getInt("port", 3306);
            String dbName = configManager.getMainConfig().getString("name", "craftersban");
            String user = configManager.getMainConfig().getString("username", "root");
            String pass = configManager.getMainConfig().getString("password", "");

            SqlPunishmentRepository sqlRepo = new SqlPunishmentRepository(dbType, host, port, dbName, user, pass);
            this.punishmentRepository = new CachedPunishmentRepository(sqlRepo);
            this.punishmentRepository.init();

            // Redis (optional, future config flag)
            boolean redisEnabled = false;
            if (redisEnabled) {
                redisManager = new RedisManager("localhost", 6379, "", "craftersban-sync",
                        (CachedPunishmentRepository) this.punishmentRepository);
                redisManager.connect();
            }
        } catch (Exception exception) {
            getLogger().severe("Failed to initialize database: " + exception.getMessage());
            Bukkit.getPluginManager().disablePlugin(this);
            return;
        }

        // ── 5. Guice — inject all managers/utilities ───────────────────────
        injector = Guice.createInjector(new CraftersBanModule(this));

        messageManager      = injector.getInstance(MessageManager.class);
        @SuppressWarnings("deprecation")
        PunishmentManager pm = injector.getInstance(PunishmentManager.class);
        punishmentManager   = pm;
        shadowBanManager    = injector.getInstance(ShadowBanManager.class);
        trackManager        = injector.getInstance(TrackManager.class);
        uuidFetcher         = injector.getInstance(UUIDFetcher.class);
        discordWebhookManager = injector.getInstance(DiscordWebhookManager.class);
        lockdownManager     = injector.getInstance(LockdownManager.class);
        geoIpManager        = injector.getInstance(GeoIpManager.class);

        // ── 6. Network bridge (proxy environments only) ────────────────────
        if (environment == Environment.VELOCITY || environment == Environment.BUNGEECORD) {
            backendNetworkBridge = injector.getInstance(BackendNetworkBridge.class);
            backendNetworkBridge.register();
            getLogger().info("[Network] Proxy environment detected: " + environment.name() + ". Bridge enabled.");
        } else {
            getLogger().info("[Network] Standalone environment. Bridge disabled.");
        }

        // ── 7. API, listeners, commands ────────────────────────────────────
        CraftersBanAPI api = injector.getInstance(CraftersBanAPI.class);
        Bukkit.getServicesManager().register(CraftersBanAPI.class, api, this,
                org.bukkit.plugin.ServicePriority.Normal);
        getLogger().info("[API] CraftersBanAPI registered in ServicesManager.");

        registerListeners(injector);
        registerCommands(injector);
        registerTabCompleters(injector);
        startExpiryTask();

        updateChecker = new dev.xunknown.craftersban.utils.UpdateChecker(this);
        updateChecker.checkForUpdates();

        // ── 8. PlaceholderAPI ─────────────────────────────────────────────
        if (Bukkit.getPluginManager().getPlugin("PlaceholderAPI") != null) {
            new dev.xunknown.craftersban.api.CraftersBanPlaceholderExpansion(this, punishmentRepository).register();
            getLogger().info("[PAPI] PlaceholderAPI expansion registered.");
        } else {
            getLogger().warning("╔════════════════════════════════════════════════════════════════╗");
            getLogger().warning("║ [CraftersBan] ¡PlaceholderAPI no está instalado!               ║");
            getLogger().warning("║ Los placeholders (%craftersban_...%) NO funcionarán.          ║");
            getLogger().warning("║ Para habilitarlos, instala PlaceholderAPI en tu servidor:      ║");
            getLogger().warning("║ https://www.spigotmc.org/resources/placeholderapi.6245/        ║");
            getLogger().warning("╚════════════════════════════════════════════════════════════════╝");
        }

        getLogger().info("--------------------------------------------------");
        getLogger().info("CraftersBan v2.9 enabled. DB: "
                + configManager.getDatabaseType().toUpperCase()
                + " | Env: " + environment.name());
    }

    @Override
    public void onDisable() {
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
        if (redisManager != null) {
            redisManager.disconnect();
        }
        getLogger().info("CraftersBan v2.9 disabled.");
    }

    private void registerCommands(Injector injector) {
        getCommand("ban").setExecutor(injector.getInstance(BanCommand.class));
        getCommand("ipban").setExecutor(injector.getInstance(IpBanCommand.class));
        getCommand("mute").setExecutor(injector.getInstance(MuteCommand.class));
        getCommand("ipmute").setExecutor(injector.getInstance(IpMuteCommand.class));
        getCommand("kick").setExecutor(injector.getInstance(KickCommand.class));
        getCommand("warn").setExecutor(injector.getInstance(WarnCommand.class));
        getCommand("unban").setExecutor(injector.getInstance(UnbanCommand.class));
        getCommand("unmute").setExecutor(injector.getInstance(UnmuteCommand.class));
        getCommand("unwarn").setExecutor(injector.getInstance(UnwarnCommand.class));
        getCommand("history").setExecutor(injector.getInstance(HistoryCommand.class));
        getCommand("banlist").setExecutor(injector.getInstance(BanListCommand.class));
        getCommand("mutelist").setExecutor(injector.getInstance(MuteListCommand.class));
        getCommand("warnlist").setExecutor(injector.getInstance(WarnListCommand.class));
        getCommand("checkban").setExecutor(injector.getInstance(CheckBanCommand.class));
        getCommand("checkmute").setExecutor(injector.getInstance(CheckMuteCommand.class));
        getCommand("checkwarn").setExecutor(injector.getInstance(CheckWarnCommand.class));
        getCommand("alts").setExecutor(injector.getInstance(AltsCommand.class));
        getCommand("geoip").setExecutor(injector.getInstance(GeoIpCommand.class));
        getCommand("lastuuid").setExecutor(injector.getInstance(LastUuidCommand.class));
        getCommand("craftersban").setExecutor(injector.getInstance(CraftersBanAdminCommand.class));
        getCommand("punish").setExecutor(injector.getInstance(PunishCommand.class));
        getCommand("lockdown").setExecutor(injector.getInstance(LockdownCommand.class));
        getCommand("mutechat").setExecutor(injector.getInstance(MuteChatCommand.class));
        getCommand("craftersbanadmin").setExecutor(injector.getInstance(CraftersBanAdminCommand.class));
        getCommand("help").setExecutor(injector.getInstance(HelpCommand.class));

        getCommand("shadowban").setExecutor(injector.getInstance(dev.xunknown.craftersban.commands.ShadowBanCommand.class));
        getCommand("rollback").setExecutor(injector.getInstance(dev.xunknown.craftersban.commands.RollbackCommand.class));
        getCommand("sanctionlogs").setExecutor(injector.getInstance(dev.xunknown.craftersban.commands.SanctionLogsCommand.class));
        getCommand("log").setExecutor(injector.getInstance(dev.xunknown.craftersban.commands.LogCommand.class));
    }

    private void registerTabCompleters(Injector injector) {
        CraftersBanTabCompleter tabCompleter = injector.getInstance(CraftersBanTabCompleter.class);
        getCommand("ban").setTabCompleter(tabCompleter);
        getCommand("ipban").setTabCompleter(tabCompleter);
        getCommand("mute").setTabCompleter(tabCompleter);
        getCommand("ipmute").setTabCompleter(tabCompleter);
        getCommand("kick").setTabCompleter(tabCompleter);
        getCommand("warn").setTabCompleter(tabCompleter);
        getCommand("unban").setTabCompleter(tabCompleter);
        getCommand("unmute").setTabCompleter(tabCompleter);
        getCommand("unwarn").setTabCompleter(tabCompleter);
        getCommand("history").setTabCompleter(tabCompleter);
        getCommand("checkban").setTabCompleter(tabCompleter);
        getCommand("checkmute").setTabCompleter(tabCompleter);
        getCommand("checkwarn").setTabCompleter(tabCompleter);
        getCommand("alts").setTabCompleter(tabCompleter);
        getCommand("geoip").setTabCompleter(tabCompleter);
        getCommand("lastuuid").setTabCompleter(tabCompleter);
        getCommand("craftersban").setTabCompleter(tabCompleter);
        getCommand("craftersbanadmin").setTabCompleter(tabCompleter);
        getCommand("punish").setTabCompleter(tabCompleter);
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
            isBungee = Bukkit.getServer().spigot().getConfig().getBoolean("settings.bungeecord");
        } catch (Error | Exception ignored) {}

        try {
            Class<?> globalConfigClass = Class.forName("io.papermc.paper.configuration.GlobalConfiguration");
            Object globalConfig = globalConfigClass.getMethod("get").invoke(null);
            Object proxies = globalConfig.getClass().getField("proxies").get(globalConfig);
            Object velocity = proxies.getClass().getField("velocity").get(proxies);
            isVelocity = velocity.getClass().getField("enabled").getBoolean(velocity);
        } catch (Error | Exception ignored) {
            try {
                isVelocity = Bukkit.getServer().spigot().getConfig()
                        .getBoolean("settings.velocity-support.enabled", false);
            } catch (Error | Exception ignored2) {}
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

    public boolean isProtected(String playerName, CommandSender sender) {
        if (!configManager.isProtectedPlayersEnabled()) return false;
        if (!(sender instanceof Player)) return false;

        if (sender.hasPermission("craftersban.bypass")
                || sender.hasPermission(configManager.getProtectedPlayersBypassPermission())) {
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
            messageManager.sendComponent(sender, "errors.protected-player");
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

    public CraftersBanAPI getAPI() {
        var reg = getServer().getServicesManager().getRegistration(CraftersBanAPI.class);
        return reg != null ? reg.getProvider() : null;
    }
}

