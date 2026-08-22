package dev.xunknown.craftersban.managers;

import dev.xunknown.craftersban.models.GeoData;
import dev.xunknown.craftersban.CraftersBan;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Map;

public class GeoIpManager {
    private final CraftersBan plugin;
    private final Map<String, GeoData> cache = new ConcurrentHashMap<>();
    private boolean enabled = true;
    
    @com.google.inject.Inject
    public GeoIpManager(CraftersBan plugin) {
        this.plugin = plugin;
        this.enabled = plugin.getConfig().getBoolean("geoip.enabled", true);
    }
    
    public GeoData lookup(String ip) {
        if (!enabled) {
            return null;
        }
        
        // Verificar caché primero
        if (cache.containsKey(ip)) {
            return cache.get(ip);
        }
        
        try {
            // Aquí iría la llamada real a la API de GeoIP
            // Por ahora, devolvemos datos de ejemplo
            GeoData data = new GeoData(
                "United States", 
                "US", 
                "New York", 
                "New York", 
                "Example ISP", 
                "America/New_York", 
                false
            );
            
            // Cachear por 1 hora
            cache.put(ip, data);
            return data;
            
        } catch (Exception e) {
            plugin.getLogger().warning("Error looking up GeoIP for " + ip + ": " + e.getMessage());
            return null;
        }
    }
    
    public boolean isEnabled() {
        return enabled;
    }
    
    public void clearCache() {
        cache.clear();
    }
    
    // Métodos legacy para compatibilidad
    public String getCountry(String ip) {
        GeoData data = lookup(ip);
        return data != null ? data.getCountry() : "Desconocido";
    }
    
    public String getIsp(String ip) {
        GeoData data = lookup(ip);
        return data != null ? data.getIsp() : "Desconocido";
    }
    
    public boolean isProxy(String ip) {
        GeoData data = lookup(ip);
        return data != null ? data.isProxy() : false;
    }
}
