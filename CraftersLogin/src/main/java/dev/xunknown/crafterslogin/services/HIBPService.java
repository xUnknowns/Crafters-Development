package dev.xunknown.crafterslogin.services;

import dev.xunknown.crafterslogin.CraftersLogin;
import dev.xunknown.crafterslogin.utils.PasswordUtils;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.CompletableFuture;

public class HIBPService {

    private final CraftersLogin plugin;
    private final boolean enabled;

    public HIBPService(CraftersLogin plugin) {
        this.plugin = plugin;
        this.enabled = plugin.getConfig().getBoolean("security.hibp.enabled", true) && 
                       plugin.getConfig().getBoolean("security.hibp.prevent-pwned-passwords", true);
    }

    public boolean isEnabled() {
        return enabled;
    }

    /**
     * Checks if a password has been leaked in a known data breach using the HaveIBeenPwned API (k-Anonymity model).
     * This is completely safe as we only send the first 5 characters of the SHA-1 hash to the API.
     *
     * @param plainPassword The plain text password to check.
     * @return CompletableFuture completing with true if the password is compromised (pwned), false otherwise.
     */
    public CompletableFuture<Boolean> isPasswordCompromised(String plainPassword) {
        if (!isEnabled()) {
            return CompletableFuture.completedFuture(false);
        }

        return CompletableFuture.supplyAsync(() -> {
            try {
                // HIBP requires SHA-1
                String sha1Hash = PasswordUtils.hashSHA1(plainPassword);
                if (sha1Hash == null) return false;

                String prefix = sha1Hash.substring(0, 5);
                String suffix = sha1Hash.substring(5);

                URL url = new URL("https://api.pwnedpasswords.com/range/" + prefix);
                HttpURLConnection connection = (HttpURLConnection) url.openConnection();
                connection.setRequestMethod("GET");
                connection.setRequestProperty("User-Agent", "CraftersLogin-Minecraft-Plugin");
                connection.setConnectTimeout(5000);
                connection.setReadTimeout(5000);

                int responseCode = connection.getResponseCode();
                if (responseCode == 200) {
                    try (BufferedReader in = new BufferedReader(new InputStreamReader(connection.getInputStream()))) {
                        String inputLine;
                        while ((inputLine = in.readLine()) != null) {
                            // The API returns lines like: SUFFIX:COUNT
                            if (inputLine.startsWith(suffix)) {
                                return true; // Found a match, password is pwned!
                            }
                        }
                    }
                } else {
                    plugin.getLogger().warning("HaveIBeenPwned API returned response code: " + responseCode);
                }

            } catch (Exception e) {
                plugin.getLogger().warning("Error checking HaveIBeenPwned API: " + e.getMessage());
            }
            return false;
        });
    }
}
