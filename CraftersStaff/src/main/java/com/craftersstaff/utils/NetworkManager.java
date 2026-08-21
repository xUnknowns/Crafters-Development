package com.craftersstaff.utils;

public class NetworkManager {
    
    private final boolean isNetworkServer;
    private final String serverName;
    
    public NetworkManager(boolean isNetworkServer, String serverName) {
        this.isNetworkServer = isNetworkServer;
        this.serverName = serverName;
    }
    
    public boolean isNetworkServer() {
        return isNetworkServer;
    }
    
    public String getServerName() {
        return serverName;
    }
    
    public static NetworkManager detectEnvironment() {
        try {
            Class.forName("com.velocitypowered.proxy.VelocityServer");
            return new NetworkManager(true, "Velocity");
        } catch (ClassNotFoundException e) {
            try {
                Class.forName("net.md_5.bungee.BungeeCord");
                return new NetworkManager(true, "Bungee");
            } catch (ClassNotFoundException ex) {
                return new NetworkManager(false, "Spigot");
            }
        }
    }
}
