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

    // ── TCP internal server (proxy side) ──────────────────────────────────
    /** Whether the internal TCP server is active on the proxy. */
    private boolean tcpEnabled = true;
    /** Port the proxy listens on for backend connections (default 25590). */
    private int tcpPort = 25590;
    /**
     * Address to bind the TCP server on.
     * Use {@code localhost} (default) when all backends are on the same machine.
     * Use {@code 0.0.0.0} for multi-machine setups.
     */
    private String tcpBindHost = "localhost";
    /**
     * Shared secret that every backend must send as the first frame.
     * Leave blank to disable authentication (not recommended in production).
     */
    private String tcpSecret = "";
    private boolean telemetryEnabled = true;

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

    // ── TCP server getters / setters ───────────────────────────────────────

    public boolean isTcpEnabled() {
        return tcpEnabled;
    }

    public void setTcpEnabled(boolean tcpEnabled) {
        this.tcpEnabled = tcpEnabled;
    }

    public int getTcpPort() {
        return tcpPort;
    }

    public void setTcpPort(int tcpPort) {
        this.tcpPort = tcpPort;
    }

    public String getTcpBindHost() {
        return tcpBindHost;
    }

    public void setTcpBindHost(String tcpBindHost) {
        this.tcpBindHost = tcpBindHost;
    }

    public String getTcpSecret() {
        return tcpSecret;
    }

    public void setTcpSecret(String tcpSecret) {
        this.tcpSecret = tcpSecret;
    }

    public boolean isTelemetryEnabled() {
        return telemetryEnabled;
    }

    public void setTelemetryEnabled(boolean telemetryEnabled) {
        this.telemetryEnabled = telemetryEnabled;
    }
}

