package dev.xunknown.craftersban.managers;

import com.google.inject.Inject;
import com.maxmind.geoip2.DatabaseReader;
import com.maxmind.geoip2.model.CityResponse;
import com.maxmind.geoip2.record.City;
import com.maxmind.geoip2.record.Country;
import com.maxmind.geoip2.record.Location;

import dev.xunknown.craftersban.models.GeoData;
import dev.xunknown.craftersban.CraftersBan;

import java.io.File;
import java.io.IOException;
import java.net.InetAddress;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Map;

/**
 * GeoIpManager — integrates MaxMind GeoLite2-City.mmdb for IP geolocation.
 *
 * <p>Requires the user to download the free GeoLite2-City.mmdb database from
 * MaxMind and place it at the path configured in settings/modules.yml
 * (geoip.database-path). The database reader is opened once on startup and
 * results are cached in-memory per IP address.
 *
 * <p>The free GeoLite2-City database does NOT include ISP or proxy detection.
 * Those fields will return "N/A" and {@code false} respectively unless the
 * operator provides a compatible premium database.
 */
public class GeoIpManager {

    private final CraftersBan plugin;
    private final Map<String, GeoData> cache = new ConcurrentHashMap<>();
    private boolean enabled;
    private DatabaseReader reader;

    @Inject
    public GeoIpManager(CraftersBan plugin) {
        this.plugin = plugin;
        this.enabled = plugin.getConfigManager().isGeoIpEnabled();

        if (enabled) {
            initReader();
        }
    }

    // ── Initialization ────────────────────────────────────────────────────────

    private void initReader() {
        String dbPath = plugin.getConfigManager().getGeoIpDatabasePath();
        File dbFile = new File(dbPath);

        if (!dbFile.exists()) {
            plugin.getLogger().warning(
                "[GeoIP] Database not found at: " + dbPath
                + " — Download GeoLite2-City.mmdb from https://dev.maxmind.com/geoip/geolite2-free-geolocation-data"
                + " and place it at the configured path. GeoIP will be disabled until then."
            );
            this.enabled = false;
            return;
        }

        try {
            this.reader = new DatabaseReader.Builder(dbFile).build();
            plugin.getLogger().info("[GeoIP] Database loaded successfully from: " + dbPath);
        } catch (IOException e) {
            plugin.getLogger().warning("[GeoIP] Failed to load database: " + e.getMessage());
            this.enabled = false;
        }
    }

    // ── Public API ────────────────────────────────────────────────────────────

    /**
     * Looks up geolocation data for the given IP string.
     *
     * @param ip the raw IP address string (e.g. "1.2.3.4")
     * @return a {@link GeoData} object, or {@code null} if disabled / lookup failed
     */
    public GeoData lookup(String ip) {
        if (!enabled || reader == null) {
            return null;
        }

        if (cache.containsKey(ip)) {
            return cache.get(ip);
        }

        try {
            InetAddress address = InetAddress.getByName(ip);
            CityResponse response = reader.city(address);

            Country country  = response.getCountry();
            City city        = response.getCity();
            Location loc     = response.getLocation();

            String countryName = country.getName() != null ? country.getName() : "Unknown";
            String countryCode = country.getIsoCode() != null ? country.getIsoCode() : "N/A";
            String cityName    = city.getName() != null ? city.getName() : "Unknown";
            String timezone    = loc.getTimeZone() != null ? loc.getTimeZone() : "N/A";
            // GeoLite2-City does not provide ISP or proxy data
            String isp         = "N/A";
            boolean proxy      = false;

            GeoData data = new GeoData(countryName, countryCode, cityName, cityName, isp, timezone, proxy);
            cache.put(ip, data);
            return data;

        } catch (com.maxmind.geoip2.exception.AddressNotFoundException e) {
            // IP not found in DB (e.g. private/reserved ranges) — cache a null-equivalent
            GeoData unknown = new GeoData("Unknown", "N/A", "Unknown", "Unknown", "N/A", "N/A", false);
            cache.put(ip, unknown);
            return unknown;
        } catch (Exception e) {
            plugin.getLogger().warning("[GeoIP] Lookup failed for " + ip + ": " + e.getMessage());
            return null;
        }
    }

    // ── Lifecycle ─────────────────────────────────────────────────────────────

    /**
     * Closes the database reader. Call from {@code onDisable}.
     */
    public void close() {
        if (reader != null) {
            try {
                reader.close();
            } catch (IOException e) {
                plugin.getLogger().warning("[GeoIP] Error closing database reader: " + e.getMessage());
            }
        }
    }

    /** Clears the in-memory IP cache (e.g. on plugin reload). */
    public void clearCache() {
        cache.clear();
    }

    public boolean isEnabled() {
        return enabled;
    }

    // ── Legacy compatibility methods ──────────────────────────────────────────

    public String getCountry(String ip) {
        GeoData data = lookup(ip);
        return data != null ? data.getCountry() : "Unknown";
    }

    public String getIsp(String ip) {
        GeoData data = lookup(ip);
        return data != null ? data.getIsp() : "Unknown";
    }

    public boolean isProxy(String ip) {
        GeoData data = lookup(ip);
        return data != null && data.isProxy();
    }
}
