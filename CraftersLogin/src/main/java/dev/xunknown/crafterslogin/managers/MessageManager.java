package dev.xunknown.crafterslogin.managers;

import dev.xunknown.crafterslogin.CraftersLogin;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

public class MessageManager {
    private final CraftersLogin plugin;
    private YamlConfiguration messages;
    private String prefix;
    private final Map<String, String> cache = new HashMap<>();

    public MessageManager(CraftersLogin plugin) {
        this.plugin = plugin;
        loadMessages();
    }

    public void loadMessages() {
        File messagesFile = new File(plugin.getDataFolder(), "messages.yml");
        if (!messagesFile.exists()) {
            plugin.saveResource("messages.yml", false);
        }
        messages = YamlConfiguration.loadConfiguration(messagesFile);
        addMissingKeys();

        prefix = messages.getString("prefix", "&8[&bCraftersLogin&8] &r");
        cache.clear();
    }

    private void addMissingKeys() {
        boolean modified = false;

        Map<String, Object> defaults = new HashMap<>();
        defaults.put("messages-version", 5);
        defaults.put("prefix", "&8[&bCraftersLogin&8] &r");
        defaults.put("register.prompt", "&eYou are not registered. Use &a/register <password> <confirmPassword> &eto create your account.");
        defaults.put("register.success", "&aYou have successfully registered! Welcome, &f{player}&a!");
        defaults.put("login.prompt", "&eWelcome back, &f{player}&e! Use &a/login <password> &eto authenticate.");
        defaults.put("login.success", "&aSuccessfully logged in. Welcome back, &f{player}&a!");
        defaults.put("login.wrong-password", "&cIncorrect password. &f{attempts}&c attempts remaining.");

        // Premium messages
        defaults.put("premium.database-error", "&cDatabase error. Please try again later.");
        defaults.put("premium.premium-disabled", "&a[\u2713] Premium mode disabled for {player}.");
        defaults.put("premium.premium-disable-fail", "&c[\u2717] {player} does not have premium mode enabled.");

        // Offline messages
        defaults.put("offline.not-premium", "&cYour account is not in premium mode.");

        // Migration messages
        defaults.put("admin.help.migratedb", "&7/cl migratedb &f- Migrate all data to the configured target database");
        defaults.put("admin.usage.migratedb", "&cUsage: /cl migratedb [status]");
        defaults.put("admin.migratedb.op-only", "&cOnly server operators can use this command.");
        defaults.put("admin.migratedb.started", "&eStarting database migration... Do not stop the server until it finishes.");
        defaults.put("admin.migratedb.success", "&aDatabase migration completed successfully. &7{source} -> {target} &8| &fAccounts: {accounts} &8| &fSessions: {sessions}");
        defaults.put("admin.migratedb.failed", "&cDatabase migration failed: &f{error}");
        defaults.put("admin.migratedb.status.header", "&eMigration target status: &7{source} -> {target}");
        defaults.put("admin.migratedb.status.accounts", "&eTarget accounts: &f{count}");
        defaults.put("admin.migratedb.status.sessions", "&eTarget sessions: &f{count}");
        defaults.put("admin.migratedb.status.empty", "&aTarget database is empty and ready for migration.");
        defaults.put("admin.migratedb.status.not-empty", "&cTarget database already contains data. Migration will be blocked for safety.");
        defaults.put("admin.accounts-premium-count", "&aTotal premium registered accounts: &f{count}&a.");

        // Generic errors
        defaults.put("errors.generic", "&cAn error occurred. Please try again later.");
        defaults.put("errors.database-kick", "&cDatabase error. Please try again later.");
        defaults.put("errors.invalid-number", "&cInvalid number.");
        defaults.put("errors.unknown-subcommand", "&cUnknown subcommand. Use /cl for help.");

        // Standalone premium messages
        defaults.put("premium.standalone.auth-error", "&cAuthentication error. Please reconnect.");
        defaults.put("premium.standalone.auth-failed", "&cAuthentication failed. Please reconnect.");
        defaults.put("premium.standalone.verification-error", "&cVerification error. Please try again.");
        defaults.put("premium.standalone.not-verified", "&c[Premium] Authentication failed.\n&7Please use your official Minecraft client.");
        defaults.put("premium.standalone.reconnect-required", "&a[Premium] ✓ Verified!\n&ePlease reconnect to enter automatically.");

        // Proxy messages
        defaults.put("proxy.proxy-required", "&cThis server requires you to connect through a proxy.\n&ePlease connect via the proxy address.\n&7Direct connections are not permitted.");
        defaults.put("proxy.plugin-missing", "&cCraftersLogin is not installed on the proxy.\n\n&7Steps to fix:\n&71. Install CraftersLogin.jar on your &fVelocity Proxy&7 (plugins folder)\n&72. Restart the &fproxy&7 server\n&73. Do NOT install it only on backend\n\n&cConnection refused.");
        defaults.put("proxy.invalid-token", "&cInvalid proxy authentication token.\n&ePlease reconnect through the official proxy.\n&7If this persists, contact server staff.");
        defaults.put("proxy.validation-failed", "&cProxy validation failed.\n&eYour connection could not be verified.\n&7Please reconnect through the proxy.");
        defaults.put("proxy.ip-spoof-detected", "&cSuspicious connection detected.\n&eIP forwarding validation failed.\n&7Please reconnect through the proxy.");

        for (Map.Entry<String, Object> entry : defaults.entrySet()) {
            if (!messages.contains(entry.getKey())) {
                messages.set(entry.getKey(), entry.getValue());
                modified = true;
            }
        }

        if (modified) {
            try {
                messages.save(new File(plugin.getDataFolder(), "messages.yml"));
            } catch (IOException e) {
                plugin.getLogger().warning("Could not save messages.yml: " + e.getMessage());
            }
        }
    }

    public String get(String key) {
        if (cache.containsKey(key)) {
            return cache.get(key);
        }
        String message = messages.getString(key, "Missing message: " + key);
        cache.put(key, message);
        return message;
    }

    public String getPrefix() {
        return prefix;
    }

    public String getMessage(String key) {
        return colorize(getPrefix() + get(key));
    }

    public String getMessage(String key, String... placeholders) {
        String message = getPrefix() + get(key);
        for (int i = 0; i < placeholders.length; i += 2) {
            if (i + 1 < placeholders.length) {
                String p = placeholders[i];
                String target = p.equals("player") ? "%player_name%" : "%crafterslogin_" + p + "%";
                message = message.replace(target, placeholders[i + 1]);
            }
        }
        return colorize(message);
    }

    // Messages without prefix for clean user experience
    public String getMessageNoPrefix(String key) {
        return colorize(get(key));
    }

    public String getMessageNoPrefix(String key, String... placeholders) {
        String message = get(key);
        for (int i = 0; i < placeholders.length; i += 2) {
            if (i + 1 < placeholders.length) {
                String p = placeholders[i];
                String target = p.equals("player") ? "%player_name%" : "%crafterslogin_" + p + "%";
                message = message.replace(target, placeholders[i + 1]);
            }
        }
        return colorize(message);
    }

    public String colorize(String message) {
        return message.replace('&', '§');
    }

    public void clearCache() {
        cache.clear();
        prefix = messages.getString("prefix", "&8[&bCraftersLogin&8] &r");
    }
}
