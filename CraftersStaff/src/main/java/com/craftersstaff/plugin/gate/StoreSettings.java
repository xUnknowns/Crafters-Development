package com.craftersstaff.plugin.gate;

import com.craftersgate.api.wire.GateWire;
import org.bukkit.configuration.file.FileConfiguration;

import java.io.File;
import java.nio.file.Path;

/**
 * The {@code database} block of {@code config.yml}, resolved into what the core needs.
 *
 * <p>{@code config.yml} does not change: the same {@code database} keys the old JDBC pool read
 * are read here and forwarded through {@link GateWire.RecordsEvent#STORE_CONFIG}. The core parses
 * no YAML, so the file keeps a single owner, and a reload re-sends the payload instead of
 * rebuilding a pool.</p>
 *
 * <p>Only MySQL and MariaDB have a network form. Any other value, including the shipped
 * {@code SQLITE}, opens the local file, which is why a server with no database configured keeps
 * working exactly as before.</p>
 */
public record StoreSettings(int backend, String host, int port, String database, String user,
                            String password, boolean useSsl, Path sqlitePath) {

    /** File the local backend opens, under the plugin data folder. */
    public static final String SQLITE_FILE = "database.db";

    public StoreSettings {
        host = host == null ? "" : host.trim();
        database = database == null ? "" : database.trim();
        user = user == null ? "" : user;
        password = password == null ? "" : password;
    }

    public static StoreSettings from(FileConfiguration configuration, File dataFolder) {
        String type = configuration.getString("database.type", "SQLITE");
        boolean mysql = isNetworkBackend(type);
        Path file = new File(dataFolder, SQLITE_FILE).toPath().toAbsolutePath();
        return new StoreSettings(
                mysql ? GateWire.RecordsBackend.MYSQL : GateWire.RecordsBackend.SQLITE,
                configuration.getString("database.mysql.host", "localhost"),
                configuration.getInt("database.mysql.port", 3306),
                configuration.getString("database.mysql.database", "craftersstaff"),
                configuration.getString("database.mysql.username", "root"),
                configuration.getString("database.mysql.password", ""),
                configuration.getBoolean("database.mysql.use-ssl", false),
                file);
    }

    /**
     * True for the two engines that speak the MySQL protocol.
     *
     * <p>The previous build switched on {@code database.type} too; keeping the same equivalence
     * means an existing {@code config.yml} needs no edit.</p>
     */
    public static boolean isNetworkBackend(String type) {
        if (type == null) {
            return false;
        }
        String normalized = type.trim().toLowerCase(java.util.Locale.ROOT);
        return normalized.contains("mysql") || normalized.contains("mariadb");
    }

    public boolean isMySql() {
        return backend == GateWire.RecordsBackend.MYSQL;
    }

    /** Log-safe description. The password is never part of it. */
    public String describe() {
        if (isMySql()) {
            return "mysql://" + user + "@" + host + ":" + port + "/" + database
                    + " (ssl=" + useSsl + ")";
        }
        return "sqlite:" + sqlitePath;
    }
}
