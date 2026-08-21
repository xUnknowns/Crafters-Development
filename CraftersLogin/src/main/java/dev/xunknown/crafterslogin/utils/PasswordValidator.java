package dev.xunknown.crafterslogin.utils;

import dev.xunknown.crafterslogin.CraftersLogin;
import org.bukkit.entity.Player;

import java.util.regex.Pattern;

public class PasswordValidator {

    private final CraftersLogin plugin;

    public PasswordValidator(CraftersLogin plugin) {
        this.plugin = plugin;
    }

    /**
     * Valida si una contraseña cumple con todos los requisitos de complejidad.
     * Retorna el message key del error, o null si la contraseña es válida.
     */
    public String validatePassword(Player player, String password) {
        if (!plugin.getConfig().getBoolean("security.password-complexity.enabled", true)) {
            return null;
        }

        int minLen = plugin.getConfig().getInt("security.password-complexity.min-length", 8);
        if (password.length() < minLen) {
            return "security.password-too-short";
        }

        if (plugin.getConfig().getBoolean("security.password-complexity.require-number", true)) {
            if (!Pattern.compile("[0-9]").matcher(password).find()) {
                return "security.password-needs-number";
            }
        }

        if (plugin.getConfig().getBoolean("security.password-complexity.require-special-char", true)) {
            if (!Pattern.compile("[^a-zA-Z0-9]").matcher(password).find()) {
                return "security.password-needs-special";
            }
        }

        if (plugin.getConfig().getBoolean("security.password-complexity.prevent-username-as-password", true)) {
            if (password.equalsIgnoreCase(player.getName())) {
                return "security.password-matches-username";
            }
        }

        return null;
    }
}
