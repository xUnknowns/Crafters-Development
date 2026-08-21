package dev.xunknown.crafterslogin.services;

import com.warrenstrange.googleauth.GoogleAuthenticator;
import com.warrenstrange.googleauth.GoogleAuthenticatorKey;
import dev.xunknown.crafterslogin.CraftersLogin;
import org.bukkit.entity.Player;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class TwoFactorService {

    private final GoogleAuthenticator gAuth;
    private final String issuer;
    
    // Temporarily store secrets during setup until confirmed
    private final Map<UUID, String> pendingSetup = new HashMap<>();
    
    // Store pending 2FA removal requests (username -> requester)
    private final java.util.Set<String> pendingRemovals = ConcurrentHashMap.newKeySet();

    public TwoFactorService(CraftersLogin plugin) {
        this.gAuth = new GoogleAuthenticator();
        this.issuer = plugin.getConfig().getString("security.2fa.issuer", "CraftersLoginServer");
    }

    /**
     * Starts the 2FA setup process for a player.
     * Generates a secret and returns a URL to the QR code.
     */
    public String generateSetupUrl(Player player) {
        GoogleAuthenticatorKey key = gAuth.createCredentials();
        String secret = key.getKey();
        pendingSetup.put(player.getUniqueId(), secret);
        
        // Use Google's Chart API to generate a QR code image
        String url = String.format("https://quickchart.io/qr?text=otpauth://totp/%s:%s?secret=%s&issuer=%s",
                issuer, player.getName(), secret, issuer);
        
        return url;
    }

    /**
     * Confirms the setup process if the code is correct.
     */
    public String confirmSetup(Player player, int code) {
        UUID uuid = player.getUniqueId();
        if (!pendingSetup.containsKey(uuid)) {
            return null; // Not setting up
        }
        
        String secret = pendingSetup.get(uuid);
        if (gAuth.authorize(secret, code)) {
            pendingSetup.remove(uuid);
            return secret;
        }
        
        return null;
    }

    public boolean isSettingUp(Player player) {
        return pendingSetup.containsKey(player.getUniqueId());
    }

    public void cancelSetup(Player player) {
        pendingSetup.remove(player.getUniqueId());
    }

    /**
     * Verifies a 2FA code against a known secret.
     */
    public boolean verifyCode(String secret, int code) {
        if (secret == null || secret.isEmpty()) return false;
        return gAuth.authorize(secret, code);
    }
    
    public void addRemovalRequest(String username) {
        pendingRemovals.add(username.toLowerCase());
    }
    
    public void removeRemovalRequest(String username) {
        pendingRemovals.remove(username.toLowerCase());
    }
    
    public boolean hasRemovalRequest(String username) {
        return pendingRemovals.contains(username.toLowerCase());
    }
    
    public java.util.Set<String> getPendingRemovals() {
        return pendingRemovals;
    }
}
