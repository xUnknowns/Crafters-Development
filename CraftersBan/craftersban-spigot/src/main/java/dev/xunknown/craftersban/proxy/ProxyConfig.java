package dev.xunknown.craftersban.proxy;

public class ProxyConfig {
    private String networkName = "MyNetwork";
    private String databaseType = "h2";
    private String host = "localhost";
    private int port = 3306;
    private String name = "craftersban";
    private String username = "root";
    private String password = "";
    private boolean broadcastNetworkWide = true;
    private boolean kickFromAllServers = true;
    private boolean networkLockdown = true;

    public String getNetworkName() {
        return networkName;
    }

    public void setNetworkName(String networkName) {
        this.networkName = networkName;
    }

    public String getDatabaseType() {
        return databaseType;
    }

    public void setDatabaseType(String databaseType) {
        this.databaseType = databaseType;
    }

    public String getHost() {
        return host;
    }

    public void setHost(String host) {
        this.host = host;
    }

    public int getPort() {
        return port;
    }

    public void setPort(int port) {
        this.port = port;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public String getPassword() {
        return password;
    }

    public void setPassword(String password) {
        this.password = password;
    }

    public boolean isBroadcastNetworkWide() {
        return broadcastNetworkWide;
    }

    public void setBroadcastNetworkWide(boolean broadcastNetworkWide) {
        this.broadcastNetworkWide = broadcastNetworkWide;
    }

    public boolean isKickFromAllServers() {
        return kickFromAllServers;
    }

    public void setKickFromAllServers(boolean kickFromAllServers) {
        this.kickFromAllServers = kickFromAllServers;
    }

    public boolean isNetworkLockdown() {
        return networkLockdown;
    }

    public void setNetworkLockdown(boolean networkLockdown) {
        this.networkLockdown = networkLockdown;
    }
}
