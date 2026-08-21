package dev.xunknown.crafterslogin.placeholders;

import dev.xunknown.crafterslogin.CraftersLogin;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;
import org.jetbrains.annotations.NotNull;

/**
 * PlaceholderAPI expansion for CraftersLogin.
 *
 * Supported placeholders:
 *   %crafterslogin_accounts_numbers%
 *   %crafterslogin_premium_accounts_register%
 */
public class CraftersLoginPlaceholderExpansion extends PlaceholderExpansion {
    private final CraftersLogin plugin;

    public CraftersLoginPlaceholderExpansion(CraftersLogin plugin) {
        this.plugin = plugin;
    }

    @Override
    public @NotNull String getIdentifier() {
        return "crafterslogin";
    }

    @Override
    public @NotNull String getAuthor() {
        return String.join(", ", plugin.getDescription().getAuthors());
    }

    @Override
    public @NotNull String getVersion() {
        return plugin.getDescription().getVersion();
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public String onRequest(OfflinePlayer player, @NotNull String params) {
        try {
            switch (params.toLowerCase()) {
                case "accounts_numbers":
                    return String.valueOf(plugin.getDatabase().getAccountCount());
                case "premium_accounts_register":
                    return String.valueOf(plugin.getDatabase().getPremiumAccountCount());
                case "is_logged_in":
                    return plugin.getSessionManager().isAuthenticated(player.getUniqueId()) ? "true" : "false";
                case "is_premium":
                    try {
                        java.util.Optional<dev.xunknown.crafterslogin.models.PlayerAccount> acc = plugin.getDatabase().getAccountByUuid(player.getUniqueId());
                        return acc.isPresent() && acc.get().isPremium() ? "true" : "false";
                    } catch (Exception e) {
                        return "false";
                    }
                default:
                    return null;
            }
        } catch (Exception e) {
            return "0";
        }
    }
}
