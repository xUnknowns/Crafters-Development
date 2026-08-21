package dev.xunknown.crafterslogin.proxy;

/**
 * Proxy mode configuration options for CraftersLogin
 * Determines how proxy detection and validation should work
 */
public enum ProxyMode {
    /**
     * No proxy required. Direct connections are allowed.
     * Plugin operates in standalone mode without proxy validation.
     */
    NONE("NONE"),
    
    /**
     * BungeeCord proxy mode.
     * Validates BungeeCord handshake data and optional BungeeGuard tokens.
     */
    BUNGEE("BUNGEE"),
    
    /**
     * Velocity proxy mode.
     * Validates Velocity modern forwarding data.
     */
    VELOCITY("VELOCITY"),
    
    /**
     * Auto-detect mode.
     * Accepts both BungeeCord and Velocity proxy data.
     * Validates based on the detected proxy type.
     */
    AUTO("AUTO");
    
    private final String configValue;
    
    ProxyMode(String configValue) {
        this.configValue = configValue;
    }
    
    public String getConfigValue() {
        return configValue;
    }
    
    /**
     * Parse proxy mode from configuration string
     * @param value The string value from config
     * @return The corresponding ProxyMode, defaults to NONE if invalid
     */
    public static ProxyMode fromString(String value) {
        if (value == null) {
            return NONE;
        }
        
        for (ProxyMode mode : values()) {
            if (mode.configValue.equalsIgnoreCase(value)) {
                return mode;
            }
        }
        
        return NONE;
    }
    
    /**
     * Check if this mode requires proxy validation
     * @return true if proxy is required (BUNGEE, VELOCITY, or AUTO)
     */
    public boolean requiresProxy() {
        return this != NONE;
    }
    
    /**
     * Check if this mode accepts BungeeCord-style data
     * @return true if BungeeCord format is accepted
     */
    public boolean acceptsBungee() {
        return this == BUNGEE || this == AUTO;
    }
    
    /**
     * Check if this mode accepts Velocity-style data
     * @return true if Velocity format is accepted
     */
    public boolean acceptsVelocity() {
        return this == VELOCITY || this == AUTO;
    }
}
