package dev.xunknown.crafterslogin.proxy;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.UUID;

/**
 * Data class representing parsed proxy connection information
 * Contains real IP, UUID, skin blob, and BungeeGuard token (if present)
 */
public class ProxyData {
    private final String hostname;
    private final String realIp;
    private final UUID uuid;
    private final String skinBlob;
    private final String bungeeGuardToken;
    private final ProxyType proxyType;
    private final boolean valid;
    private final String errorMessage;
    
    /**
     * Types of proxy that can provide forwarding data
     */
    public enum ProxyType {
        BUNGEE_CORD,
        VELOCITY,
        NONE,
        INVALID
    }
    
    /**
     * Constructor for valid proxy data
     */
    public ProxyData(String hostname, String realIp, UUID uuid, String skinBlob, 
                     String bungeeGuardToken, ProxyType proxyType) {
        this.hostname = hostname;
        this.realIp = realIp;
        this.uuid = uuid;
        this.skinBlob = skinBlob;
        this.bungeeGuardToken = bungeeGuardToken;
        this.proxyType = proxyType;
        this.valid = true;
        this.errorMessage = null;
    }
    
    /**
     * Constructor for invalid proxy data
     */
    public ProxyData(String hostname, String errorMessage) {
        this.hostname = hostname;
        this.realIp = null;
        this.uuid = null;
        this.skinBlob = null;
        this.bungeeGuardToken = null;
        this.proxyType = ProxyType.INVALID;
        this.valid = false;
        this.errorMessage = errorMessage;
    }
    
    /**
     * Constructor for direct connection (no proxy)
     */
    public ProxyData(String hostname) {
        this.hostname = hostname;
        this.realIp = null;
        this.uuid = null;
        this.skinBlob = null;
        this.bungeeGuardToken = null;
        this.proxyType = ProxyType.NONE;
        this.valid = true;
        this.errorMessage = null;
    }
    
    public String getHostname() {
        return hostname;
    }
    
    public String getRealIp() {
        return realIp;
    }
    
    public InetAddress getRealAddress() {
        if (realIp == null) {
            return null;
        }
        try {
            return InetAddress.getByName(realIp);
        } catch (UnknownHostException e) {
            return null;
        }
    }
    
    public UUID getUuid() {
        return uuid;
    }
    
    public String getSkinBlob() {
        return skinBlob;
    }
    
    public String getBungeeGuardToken() {
        return bungeeGuardToken;
    }
    
    public ProxyType getProxyType() {
        return proxyType;
    }
    
    public boolean isValid() {
        return valid;
    }
    
    public boolean isProxied() {
        return proxyType != ProxyType.NONE && proxyType != ProxyType.INVALID;
    }
    
    public String getErrorMessage() {
        return errorMessage;
    }
    
    public boolean hasBungeeGuardToken() {
        return bungeeGuardToken != null && !bungeeGuardToken.isEmpty();
    }
    
    @Override
    public String toString() {
        if (!valid) {
            return "ProxyData{INVALID: " + errorMessage + "}";
        }
        if (proxyType == ProxyType.NONE) {
            return "ProxyData{DIRECT: hostname=" + hostname + "}";
        }
        return "ProxyData{" + proxyType + ": realIp=" + realIp + 
               ", uuid=" + uuid + 
               (hasBungeeGuardToken() ? ", token=***" : "") + "}";
    }
}
