package dev.xunknown.crafterslogin.network;

import dev.xunknown.crafterslogin.CraftersLogin;
import redis.clients.jedis.Jedis;
import redis.clients.jedis.JedisPool;
import redis.clients.jedis.JedisPoolConfig;

import java.util.UUID;
import java.util.logging.Level;

/**
 * Redis-backed session store for multi-proxy / high-availability setups.
 *
 * <p>Uses a JedisPool for connection reuse and thread safety.
 * Each session is stored as a Redis STRING key:
 * <pre>  crafterslogin:session:{UUID}  →  {IP}</pre>
 * with an optional TTL set via EXPIRE.
 */
public class RedisSessionStore implements SessionStore {

    private static final String KEY_PREFIX = "crafterslogin:session:";

    private final CraftersLogin plugin;
    private final JedisPool pool;
    private final int database;

    public RedisSessionStore(CraftersLogin plugin) {
        this.plugin = plugin;

        String host = plugin.getConfig().getString("network-sessions.redis.host", "127.0.0.1");
        int port    = plugin.getConfig().getInt("network-sessions.redis.port", 6379);
        String pass = plugin.getConfig().getString("network-sessions.redis.password", "");
        this.database = plugin.getConfig().getInt("network-sessions.redis.database", 0);

        JedisPoolConfig poolConfig = new JedisPoolConfig();
        poolConfig.setMaxTotal(8);
        poolConfig.setMaxIdle(4);
        poolConfig.setMinIdle(1);
        poolConfig.setTestOnBorrow(true);
        poolConfig.setTestWhileIdle(true);

        if (pass == null || pass.isEmpty()) {
            this.pool = new JedisPool(poolConfig, host, port, 3000);
        } else {
            this.pool = new JedisPool(poolConfig, host, port, 3000, pass, database);
        }

        plugin.getLogger().info("[Redis] Connected to " + host + ":" + port + " (db " + database + ")");
    }

    @Override
    public void put(UUID uuid, String ip, long ttlSeconds) {
        String key = KEY_PREFIX + uuid;
        try (Jedis jedis = pool.getResource()) {
            jedis.select(database);
            if (ttlSeconds > 0) {
                jedis.setex(key, ttlSeconds, ip);
            } else {
                jedis.set(key, ip);
            }
        } catch (Exception e) {
            plugin.getLogger().log(Level.SEVERE, "[Redis] Failed to PUT session for " + uuid, e);
        }
    }

    @Override
    public String get(UUID uuid) {
        try (Jedis jedis = pool.getResource()) {
            jedis.select(database);
            return jedis.get(KEY_PREFIX + uuid);
        } catch (Exception e) {
            plugin.getLogger().log(Level.WARNING, "[Redis] Failed to GET session for " + uuid, e);
            return null;
        }
    }

    @Override
    public void remove(UUID uuid) {
        try (Jedis jedis = pool.getResource()) {
            jedis.select(database);
            jedis.del(KEY_PREFIX + uuid);
        } catch (Exception e) {
            plugin.getLogger().log(Level.WARNING, "[Redis] Failed to DEL session for " + uuid, e);
        }
    }

    @Override
    public boolean contains(UUID uuid) {
        try (Jedis jedis = pool.getResource()) {
            jedis.select(database);
            return jedis.exists(KEY_PREFIX + uuid);
        } catch (Exception e) {
            plugin.getLogger().log(Level.WARNING, "[Redis] Failed to EXISTS check for " + uuid, e);
            return false;
        }
    }

    @Override
    public int size() {
        try (Jedis jedis = pool.getResource()) {
            jedis.select(database);
            // Count only our keys (approx, uses SCAN for safety)
            int count = 0;
            String cursor = "0";
            do {
                redis.clients.jedis.params.ScanParams scanParams = new redis.clients.jedis.params.ScanParams()
                        .match(KEY_PREFIX + "*").count(100);
                redis.clients.jedis.resps.ScanResult<String> result = jedis.scan(cursor, scanParams);
                count += result.getResult().size();
                cursor = result.getCursor();
            } while (!cursor.equals("0"));
            return count;
        } catch (Exception e) {
            plugin.getLogger().log(Level.WARNING, "[Redis] Failed to count sessions", e);
            return 0;
        }
    }

    @Override
    public void shutdown() {
        try {
            pool.close();
            plugin.getLogger().info("[Redis] Connection pool closed.");
        } catch (Exception e) {
            plugin.getLogger().log(Level.WARNING, "[Redis] Error closing pool", e);
        }
    }
}
