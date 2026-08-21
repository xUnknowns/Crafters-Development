package dev.xunknown.craftersban.core.redis;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import dev.xunknown.craftersban.api.models.PunishmentType;
import dev.xunknown.craftersban.core.repository.CachedPunishmentRepository;
import redis.clients.jedis.Jedis;
import redis.clients.jedis.JedisPool;
import redis.clients.jedis.JedisPoolConfig;
import redis.clients.jedis.JedisPubSub;

public class RedisManager {

    private JedisPool pool;
    private final String host;
    private final int port;
    private final String password;
    private final String channel;
    private final CachedPunishmentRepository cacheLayer;
    private final Gson gson;
    
    private Thread pubSubThread;
    private JedisPubSub pubSubListener;

    public RedisManager(String host, int port, String password, String channel, CachedPunishmentRepository cacheLayer) {
        this.host = host;
        this.port = port;
        this.password = password;
        this.channel = channel;
        this.cacheLayer = cacheLayer;
        this.gson = new Gson();
    }

    public void connect() {
        JedisPoolConfig config = new JedisPoolConfig();
        config.setMaxTotal(8);
        
        if (password != null && !password.isEmpty()) {
            this.pool = new JedisPool(config, host, port, 2000, password);
        } else {
            this.pool = new JedisPool(config, host, port, 2000);
        }
        
        startListener();
    }

    public void disconnect() {
        if (pubSubListener != null) {
            pubSubListener.unsubscribe();
        }
        if (pool != null && !pool.isClosed()) {
            pool.close();
        }
    }

    private void startListener() {
        pubSubListener = new JedisPubSub() {
            @Override
            public void onMessage(String channel, String message) {
                if (!channel.equals(RedisManager.this.channel)) return;
                
                try {
                    JsonObject json = gson.fromJson(message, JsonObject.class);
                    String action = json.get("action").getAsString();
                    
                    if (action.equals("INVALIDATE")) {
                        String target = json.get("target").getAsString(); // UUID or IP
                        PunishmentType type = PunishmentType.valueOf(json.get("type").getAsString());
                        
                        // Clear the local RAM cache so the next login hits SQL
                        cacheLayer.invalidateLocalCache(target, type);
                    }
                } catch (Exception e) {
                    System.err.println("[CraftersBan] Failed to parse Redis message: " + message);
                }
            }
        };

        pubSubThread = new Thread(() -> {
            try (Jedis jedis = pool.getResource()) {
                jedis.subscribe(pubSubListener, channel);
            } catch (Exception e) {
                e.printStackTrace();
                // In a production environment, you would want auto-reconnect logic here.
            }
        }, "CraftersBan-Redis-PubSub");
        pubSubThread.setDaemon(true);
        pubSubThread.start();
    }

    /**
     * Broadcasts an invalidation message to all servers on the network.
     */
    public void publishInvalidation(String target, PunishmentType type) {
        if (pool == null || pool.isClosed()) return;
        
        try (Jedis jedis = pool.getResource()) {
            JsonObject json = new JsonObject();
            json.addProperty("action", "INVALIDATE");
            json.addProperty("target", target);
            json.addProperty("type", type.name());
            
            jedis.publish(channel, gson.toJson(json));
        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}
