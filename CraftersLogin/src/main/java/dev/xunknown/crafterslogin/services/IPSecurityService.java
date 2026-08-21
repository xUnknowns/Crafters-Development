package dev.xunknown.crafterslogin.services;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.xunknown.crafterslogin.CraftersLogin;

import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

public class IPSecurityService {

    private final CraftersLogin plugin;
    private final ConcurrentHashMap<String, IPData> ipCache = new ConcurrentHashMap<>();

    // Config options
    private final boolean vpnEnabled;
    private final boolean geoEnabled;
    private final List<String> blockedCountries;
    private final String vpnApiKey;

    public IPSecurityService(CraftersLogin plugin) {
        this.plugin = plugin;
        this.vpnEnabled = plugin.getConfig().getBoolean("security.anti-vpn.enabled", false);
        this.vpnApiKey = plugin.getConfig().getString("security.anti-vpn.api-key", "");
        this.geoEnabled = plugin.getConfig().getBoolean("security.geo-ip.enabled", false);
        this.blockedCountries = plugin.getConfig().getStringList("security.geo-ip.blocked-countries");
    }

    /**
     * Gets the country code for an IP using the configured API URL.
     * Returns null if API fails or cannot determine country.
     */
    public String getCountryCode(String ip) {
        String apiUrl = plugin.getConfig().getString("staff-security.geoip.api-url", "http://ip-api.com/json/%ip%");
        apiUrl = apiUrl.replace("%ip%", ip);

        try {
            URL url = new URL(apiUrl);
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(1500);
            conn.setReadTimeout(1500);

            if (conn.getResponseCode() == 200) {
                try (InputStreamReader reader = new InputStreamReader(conn.getInputStream())) {
                    JsonObject json = JsonParser.parseReader(reader).getAsJsonObject();
                    // Supports both ip-api.com (countryCode) and ipdata.co (country_code) formats
                    if (json.has("countryCode")) {
                        return json.get("countryCode").getAsString();
                    } else if (json.has("country_code")) {
                        return json.get("country_code").getAsString();
                    }
                }
            }
        } catch (Exception e) {
            // API down, default to null
        }
        return null;
    }

    public boolean isVpnEnabled() {
        return vpnEnabled;
    }

    public boolean isGeoEnabled() {
        return geoEnabled;
    }

    /**
     * Synchronously checks an IP address against the enabled APIs.
     * MUST be called from an async thread (e.g. AsyncPlayerPreLoginEvent).
     * Has built-in timeouts and caching to prevent delays and false kicks.
     */
    public IPCheckResult checkIP(String ip) {
        // Return cached result if we checked this IP recently
        if (ipCache.containsKey(ip)) {
            IPData data = ipCache.get(ip);
            // Cache valid for 6 hours
            if (System.currentTimeMillis() - data.timestamp < 1000 * 60 * 60 * 6) {
                return evaluateData(data);
            } else {
                ipCache.remove(ip);
            }
        }

        IPData data = new IPData();
        data.ip = ip;
        data.timestamp = System.currentTimeMillis();

        if (vpnEnabled) {
            checkProxyCheck(data);
        }

        if (geoEnabled) {
            checkIpApi(data);
        }

        // Cache the result to save API requests
        ipCache.put(ip, data);

        return evaluateData(data);
    }

    private IPCheckResult evaluateData(IPData data) {
        if (vpnEnabled && data.isVpn) {
            return new IPCheckResult(false, "VPN_BLOCKED", plugin.getConfig().getString("security.anti-vpn.kick-message", "&cVPNs and Proxies are not allowed on this server."));
        }

        if (geoEnabled && data.countryCode != null) {
            for (String blocked : blockedCountries) {
                if (blocked.equalsIgnoreCase(data.countryCode)) {
                    return new IPCheckResult(false, "GEO_BLOCKED", plugin.getConfig().getString("security.geo-ip.kick-message", "&cConnections from your country are currently restricted."));
                }
            }
        }

        return new IPCheckResult(true, "ALLOWED", "");
    }

    private void checkProxyCheck(IPData data) {
        // We use a very strict 1500ms timeout. If it fails, we default to ALLOW to prevent false kicks.
        try {
            String apiUrl = "http://proxycheck.io/v2/" + data.ip + "?vpn=1&asn=1";
            if (!vpnApiKey.isEmpty()) {
                apiUrl += "&key=" + vpnApiKey;
            }

            URL url = new URL(apiUrl);
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(1500);
            conn.setReadTimeout(1500);

            if (conn.getResponseCode() == 200) {
                try (InputStreamReader reader = new InputStreamReader(conn.getInputStream())) {
                    JsonObject json = JsonParser.parseReader(reader).getAsJsonObject();
                    if (json.has(data.ip)) {
                        JsonObject ipObj = json.getAsJsonObject(data.ip);
                        if (ipObj.has("proxy") && ipObj.get("proxy").getAsString().equalsIgnoreCase("yes")) {
                            data.isVpn = true;
                        }
                    }
                }
            }
        } catch (Exception e) {
            // API is down or timed out. DO NOT block the player.
            // plugin.getLogger().warning("ProxyCheck API timeout for " + data.ip + " - Allowing connection.");
        }
    }

    private void checkIpApi(IPData data) {
        data.countryCode = getCountryCode(data.ip);
    }

    public static class IPCheckResult {
        public final boolean allowed;
        public final String reason;
        public final String kickMessage;

        public IPCheckResult(boolean allowed, String reason, String kickMessage) {
            this.allowed = allowed;
            this.reason = reason;
            this.kickMessage = kickMessage;
        }
    }

    private static class IPData {
        String ip;
        boolean isVpn = false;
        String countryCode = null;
        long timestamp;
    }
}
