package dev.xunknown.craftersban.utils;

import dev.xunknown.craftersban.api.models.PlayerData;
import java.util.UUID;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import com.google.gson.Gson;
import com.google.gson.JsonObject;

public class UUIDFetcher {
    
    private final Gson gson = new Gson();
    
    public static UUID getUUID(String name) {
        try {
            URL url = new URL("https://api.mojang.com/users/profiles/minecraft/" + name);
            HttpURLConnection connection = (HttpURLConnection) url.openConnection();
            connection.setRequestMethod("GET");
            connection.setRequestProperty("User-Agent", "CraftersBan-UUIDFetcher");
            connection.setConnectTimeout(5000);
            connection.setReadTimeout(5000);
            
            BufferedReader reader = new BufferedReader(new InputStreamReader(connection.getInputStream()));
            StringBuilder response = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                response.append(line);
            }
            reader.close();
            
            // Simple UUID extraction - in real implementation, parse JSON response
            String uuidString = response.toString().replaceAll("[^\"]", "").split("\"")[3];
            return UUID.fromString(uuidString.replaceFirst("([0-9a-fA-F]{8})([0-9a-fA-F]{4})([0-9a-fA-F]{4})([0-9a-fA-F]{4})([0-9a-fA-F]{12})", "$1-$2-$3-$4-$5"));
            
        } catch (Exception e) {
            return null;
        }
    }
    
    public static String getName(UUID uuid) {
        try {
            URL url = new URL("https://sessionserver.mojang.com/session/minecraft/profile/" + uuid.toString().replace("-", ""));
            HttpURLConnection connection = (HttpURLConnection) url.openConnection();
            connection.setRequestMethod("GET");
            connection.setRequestProperty("User-Agent", "CraftersBan-UUIDFetcher");
            connection.setConnectTimeout(5000);
            connection.setReadTimeout(5000);
            
            BufferedReader reader = new BufferedReader(new InputStreamReader(connection.getInputStream()));
            StringBuilder response = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                response.append(line);
            }
            reader.close();
            
            // Simple name extraction - in real implementation, parse JSON response
            return response.toString().split("\"name\":\"")[1].split("\"")[0];
            
        } catch (Exception e) {
            return null;
        }
    }
    
    /**
     * Obtiene los datos de un jugador desde la API de Mojang
     * @param playerName Nombre del jugador
     * @return PlayerData con UUID y nombre, o null si no se encuentra
     */
    public PlayerData fetch(String playerName) {
        try {
            // Limpiar el nombre del jugador
            String cleanName = playerName.trim();
            
            // Hacer request a la API de Mojang
            URL url = new URL("https://api.mojang.com/users/profiles/minecraft/" + cleanName);
            HttpURLConnection connection = (HttpURLConnection) url.openConnection();
            connection.setRequestMethod("GET");
            connection.setRequestProperty("Content-Type", "application/json");
            connection.setRequestProperty("User-Agent", "CraftersBan-UUIDFetcher");
            connection.setConnectTimeout(5000);
            connection.setReadTimeout(5000);
            
            int responseCode = connection.getResponseCode();
            if (responseCode == 200) {
                // Leer respuesta
                BufferedReader reader = new BufferedReader(new InputStreamReader(connection.getInputStream()));
                StringBuilder response = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) {
                    response.append(line);
                }
                reader.close();
                
                // Parsear JSON
                JsonObject json = gson.fromJson(response.toString(), JsonObject.class);
                String uuidString = json.get("id").getAsString();
                String returnedName = json.get("name").getAsString();
                
                // Convertir UUID de formato sin guiones a con guiones
                UUID uuid = UUID.fromString(
                    uuidString.substring(0, 8) + "-" +
                    uuidString.substring(8, 12) + "-" +
                    uuidString.substring(12, 16) + "-" +
                    uuidString.substring(16, 20) + "-" +
                    uuidString.substring(20, 32)
                );
                
                return new PlayerData(uuid, returnedName, null, System.currentTimeMillis());
                
            } else if (responseCode == 204) {
                // No encontrado
                return null;
            } else {
                // Error
                java.util.logging.Logger.getLogger("CraftersBan").warning("Error fetching UUID for " + playerName + ": HTTP " + responseCode);
                return null;
            }

            
        } catch (Exception e) {
            java.util.logging.Logger.getLogger("CraftersBan").warning("Exception fetching UUID for " + playerName + ": " + e.getMessage());
            return null;
        }
    }
}
