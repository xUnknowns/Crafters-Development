package dev.xunknown.crafterslogin.proxy;

import dev.xunknown.crafterslogin.CraftersLogin;
import dev.xunknown.crafterslogin.managers.MessageManager;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.util.UUID;
import java.util.logging.Level;

/**
 * ProxyValidator - Auto-detects and validates proxy forwarding data
 * 
 * AUTO-DETECTION: This class automatically detects proxy configuration from:
 * - paper-global.yml: proxies.velocity.enabled (Velocity modern forwarding)
 * - spigot.yml: settings.bungeecord (BungeeCord forwarding)
 * 
 * NO MANUAL CONFIGURATION REQUIRED - Like nLogin and other professional plugins
 */
public class ProxyValidator {
    private final CraftersLogin plugin;
    private final MessageManager messages;
    private ProxyMode proxyMode;
    private String bungeeGuardToken;
    private boolean initialized = false;
    private String velocitySecret;
    private String detectedSource = "unknown";
    
    public ProxyValidator(CraftersLogin plugin) {
        this.plugin = plugin;
        this.messages = plugin.getMessageManager();
    }
    
    /**
     * Initialize the validator by auto-detecting proxy from server configuration files
     */
    public void initialize() {
        // Auto-detect proxy configuration from server files
        this.proxyMode = autoDetectProxyMode();
        this.bungeeGuardToken = ""; // Not auto-detected, can be added later if needed
        this.initialized = true;
        
        if (proxyMode.requiresProxy()) {
            plugin.getLogger().info("[Proxy Detection] Enabled: " + proxyMode.getConfigValue() + " (detected via " + detectedSource + ")");
        } else {
            plugin.getLogger().info("[Proxy Detection] Running in STANDALONE mode (No proxy detected)");
        }
    }
    
    /**
     * Auto-detect proxy mode by checking server configuration files
     * Checks in order: Velocity (paper-global.yml) -> BungeeCord (spigot.yml)
     */
    private ProxyMode autoDetectProxyMode() {
        // Check 1: Velocity modern forwarding in paper-global.yml
        if (checkVelocityInPaperGlobal()) {
            detectedSource = "paper-global.yml";
            return ProxyMode.VELOCITY;
        }
        
        // Check 2: BungeeCord in spigot.yml
        if (checkBungeeInSpigot()) {
            detectedSource = "spigot.yml";
            return ProxyMode.BUNGEE;
        }
        
        // No proxy detected
        detectedSource = "none";
        return ProxyMode.NONE;
    }
    
    /**
     * Check if Velocity is enabled in paper-global.yml
     * Looks for: proxies.velocity.enabled: true
     */
    private boolean checkVelocityInPaperGlobal() {
        try {
            // Strategy 1: Check GlobalConfiguration reflection (Paper 1.19+)
            try {
                Class<?> globalConfigClass = Class.forName("io.papermc.paper.configuration.GlobalConfiguration");
                Object configInstance = globalConfigClass.getMethod("get").invoke(null);
                Object proxiesConfig = configInstance.getClass().getField("proxies").get(configInstance);
                Object velocityConfig = proxiesConfig.getClass().getField("velocity").get(proxiesConfig);
                boolean enabled = (boolean) velocityConfig.getClass().getField("enabled").get(velocityConfig);
                if (enabled) {
                    this.velocitySecret = (String) velocityConfig.getClass().getField("secret").get(velocityConfig);
                    return true;
                }
            } catch (Exception ignored) {}

            // Strategy 2: Check PaperConfig reflection (pre-1.19)
            try {
                Class<?> paperConfigClass = Class.forName("com.destroystokyo.paper.PaperConfig");
                boolean enabled = (boolean) paperConfigClass.getField("velocitySupport").get(null);
                if (enabled) {
                    this.velocitySecret = (String) paperConfigClass.getField("velocitySecret").get(null);
                    return true;
                }
            } catch (Exception ignored) {}

            // Strategy 3: YAML Parsing fallback
            File paperGlobal = new File("config/paper-global.yml");
            if (!paperGlobal.exists()) paperGlobal = new File("paper-global.yml");
            if (!paperGlobal.exists()) return false;
            
            YamlConfiguration config = YamlConfiguration.loadConfiguration(paperGlobal);
            boolean velocityEnabled = config.getBoolean("proxies.velocity.enabled", false);
            if (!velocityEnabled) velocityEnabled = config.getBoolean("velocity.enabled", false);
            
            if (velocityEnabled) {
                this.velocitySecret = config.getString("proxies.velocity.secret", "");
                if (this.velocitySecret.isEmpty()) {
                    this.velocitySecret = config.getString("velocity.secret", "");
                }
            }
            return velocityEnabled;
        } catch (Exception e) {
            return false;
        }
    }
    
    /**
     * Check if BungeeCord is enabled in spigot.yml
     * Looks for: settings.bungeecord: true
     */
    private boolean checkBungeeInSpigot() {
        try {
            // Strategy 1: Check SpigotConfig reflection
            try {
                Class<?> spigotConfigClass = Class.forName("org.spigotmc.SpigotConfig");
                boolean enabled = (boolean) spigotConfigClass.getField("bungee").get(null);
                if (enabled) return true;
            } catch (Exception ignored) {}

            // Strategy 2: YAML Parsing fallback
            File spigotYml = new File("spigot.yml");
            if (!spigotYml.exists()) return false;
            
            YamlConfiguration config = YamlConfiguration.loadConfiguration(spigotYml);
            return config.getBoolean("settings.bungeecord", false);
        } catch (Exception e) {
            return false;
        }
    }
    
    /**
     * Get the detected Velocity secret from paper-global.yml
     * @return The secret string, or empty string if not available
     */
    public String getVelocitySecret() {
        return velocitySecret != null ? velocitySecret : "";
    }
    
    /**
     * Parse proxy data from the raw hostname string
     * 
     * Format for BungeeCord/Velocity:
     * hostname\0realIP\0UUID\0skin_blob[\0token]
     * 
     * @param rawHostname The raw hostname from handshake packet
     * @return ProxyData containing parsed information
     */
    public ProxyData parseProxyData(String rawHostname) {
        if (rawHostname == null || rawHostname.isEmpty()) {
            return new ProxyData("", "Empty hostname");
        }
        
        // Check for null byte separator (indicates proxy forwarding)
        // BungeeCord and Velocity use null byte (\0) to separate fields
        if (!rawHostname.contains("\u0000")) {
            // No null bytes = direct connection
            return new ProxyData(rawHostname);
        }
        
        // Split by null byte
        String[] parts = rawHostname.split("\u0000", -1);
        
        if (parts.length < 2) {
            return new ProxyData(rawHostname, "Invalid proxy data format");
        }
        
        // Parse based on proxy type and format
        try {
            return parseBungeeCordFormat(parts, rawHostname);
        } catch (Exception e) {
            plugin.getLogger().log(Level.WARNING, "[Proxy] Failed to parse proxy data: " + rawHostname, e);
            return new ProxyData(rawHostname, "Parse error: " + e.getMessage());
        }
    }
    
    /**
     * Parse BungeeCord/Velocity format with original raw string for error reporting
     */
    private ProxyData parseBungeeCordFormat(String[] parts, String rawHostname) {
        String hostname = parts[0];
        String realIp = parts[1];
        
        // Validate IP format
        if (!isValidIpAddress(realIp)) {
            return new ProxyData(rawHostname, "Invalid IP address in proxy data: " + realIp);
        }
        
        UUID uuid = null;
        String skinBlob = null;
        String token = null;
        ProxyData.ProxyType type = ProxyData.ProxyType.BUNGEE_CORD;
        
        // Parse UUID if present
        if (parts.length >= 3 && !parts[2].isEmpty()) {
            try {
                // Handle both standard UUID format and BungeeCord's dashed format
                String uuidStr = parts[2];
                if (uuidStr.contains("-")) {
                    uuid = UUID.fromString(uuidStr);
                } else {
                    // Handle UUID without dashes (common in some proxy configurations)
                    uuid = parseUUIDWithoutDashes(uuidStr);
                }
            } catch (IllegalArgumentException e) {
                plugin.getLogger().warning("[Proxy] Invalid UUID in proxy data: " + parts[2]);
            }
        }
        
        // Parse skin blob if present
        if (parts.length >= 4) {
            skinBlob = parts[3];
        }
        
        // Parse BungeeGuard token if present
        if (parts.length >= 5) {
            token = parts[4];
        }
        
        return new ProxyData(hostname, realIp, uuid, skinBlob, token, type);
    }
    
    /**
     * Parse UUID without dashes (e.g., 550e8400e29b41d4a716446655440000)
     */
    private UUID parseUUIDWithoutDashes(String uuidStr) {
        if (uuidStr.length() != 32) {
            throw new IllegalArgumentException("UUID must be 32 characters without dashes");
        }
        
        String formatted = uuidStr.substring(0, 8) + "-" +
                          uuidStr.substring(8, 12) + "-" +
                          uuidStr.substring(12, 16) + "-" +
                          uuidStr.substring(16, 20) + "-" +
                          uuidStr.substring(20);
        
        return UUID.fromString(formatted);
    }
    
    /**
     * Validate if the proxy data passes all security checks
     * @param data The proxy data to validate
     * @return true if valid, false otherwise
     */
    public boolean isValidProxyData(ProxyData data) {
        if (data == null || !data.isValid()) {
            return false;
        }
        
        // If proxy is required but data shows direct connection
        if (proxyMode.requiresProxy() && !data.isProxied()) {
            return false;
        }
        
        // Validate BungeeGuard token if configured
        if (hasBungeeGuardToken() && data.hasBungeeGuardToken()) {
            if (!validateBungeeGuardToken(data.getBungeeGuardToken())) {
                plugin.getLogger().warning("[Proxy] Invalid BungeeGuard token from " + data.getRealIp());
                return false;
            }
        }
        
        return true;
    }
    
    /**
     * Validate BungeeGuard token
     */
    public boolean validateBungeeGuardToken(String token) {
        if (!hasBungeeGuardToken()) {
            return true; // No token configured, accept all
        }
        
        if (token == null || token.isEmpty()) {
            return false;
        }
        
        return bungeeGuardToken.equals(token);
    }
    
    /**
     * Check if direct connections should be blocked
     * Now only blocks when in STANDALONE mode (no proxy configured)
     */
    public boolean shouldBlockDirectConnections() {
        // Block when NO proxy is configured - forces admin to setup proxy
        return proxyMode == ProxyMode.NONE;
    }
    
    /**
     * Get the detected proxy source for diagnostic purposes
     */
    public String getDetectedSource() {
        return detectedSource;
    }
    
    /**
     * Get the kick message for blocked direct connections (no proxy configured)
     */
    public String getDirectConnectionKickMessage() {
        return messages.getMessageNoPrefix("proxy.proxy-required");
    }
    
    /**
     * Get the kick message when proxy is configured but CraftersLogin plugin is missing on proxy
     */
    public String getPluginMissingKickMessage() {
        return messages.getMessageNoPrefix("proxy.plugin-missing");
    }
    
    /**
     * Get the kick message for invalid token
     */
    public String getInvalidTokenKickMessage() {
        return messages.getMessageNoPrefix("proxy.invalid-token");
    }
    
    /**
     * Get the current proxy mode
     */
    public ProxyMode getProxyMode() {
        return proxyMode;
    }

    /**
     * Switches runtime detection to standalone mode when no proxy responds during startup.
     */
    public void switchToStandalone() {
        this.proxyMode = ProxyMode.NONE;
        this.detectedSource = "standalone-fallback";
    }
    
    /**
     * Check if BungeeGuard token is configured
     */
    public boolean hasBungeeGuardToken() {
        return bungeeGuardToken != null && !bungeeGuardToken.isEmpty();
    }
    
    /**
     * Get the configured BungeeGuard token
     */
    public String getBungeeGuardToken() {
        return bungeeGuardToken;
    }
    
    /**
     * Check if validator is initialized
     */
    public boolean isInitialized() {
        return initialized;
    }
    
    /**
     * Check if an IP address string is valid
     */
    private boolean isValidIpAddress(String ip) {
        if (ip == null || ip.isEmpty()) {
            return false;
        }
        
        // IPv4 check
        String ipv4Pattern = "^((25[0-5]|2[0-4][0-9]|[01]?[0-9][0-9]?)\\.){3}(25[0-5]|2[0-4][0-9]|[01]?[0-9][0-9]?)$";
        
        // IPv6 check (simplified)
        String ipv6Pattern = "^([0-9a-fA-F]{1,4}:){7}[0-9a-fA-F]{1,4}$|" +
                           "^([0-9a-fA-F]{1,4}:){1,7}:$|" +
                           "^([0-9a-fA-F]{1,4}:){1,6}:[0-9a-fA-F]{1,4}$|" +
                           "^::([0-9a-fA-F]{1,4}:){0,5}[0-9a-fA-F]{1,4}$";
        
        return ip.matches(ipv4Pattern) || ip.matches(ipv6Pattern);
    }
}
