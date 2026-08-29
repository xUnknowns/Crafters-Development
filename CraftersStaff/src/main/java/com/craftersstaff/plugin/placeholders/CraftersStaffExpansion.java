package com.craftersstaff.plugin.placeholders;

import com.craftersstaff.plugin.CraftersStaffPlugin;
import com.craftersstaff.plugin.managers.StaffManager;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
@SuppressWarnings("deprecation")

public class CraftersStaffExpansion extends PlaceholderExpansion {

    private final CraftersStaffPlugin plugin;
    private final StaffManager staffManager;

    public CraftersStaffExpansion(CraftersStaffPlugin plugin) {
        this.plugin = plugin;
        this.staffManager = plugin.getStaffManager();
    }

    @Override
    public @NotNull String getIdentifier() {
        return "cstaff";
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
    public boolean canRegister() {
        return true;
    }

    @Override
    public @Nullable String onPlaceholderRequest(Player player, @NotNull String params) {
        if (staffManager == null) {
            return "0";
        }

        String key = params.toLowerCase(Locale.ROOT);

        switch (key) {
            case "count":
            case "server_count":
                // NÃºmero de staff conectados en este servidor (modo staff activo)
                return String.valueOf(getLocalStaffCount());

            case "mode":
                // Estado del Staff Mode del jugador
                if (player == null) {
                    return "&câœ˜";
                }
                return staffManager.isInStaffMode(player) ? "&aâœ”" : "&câœ˜";

            case "vanish_status":
                // Estado de vanish del jugador
                if (player == null) {
                    return "&câœ˜";
                }
                return staffManager.isVanished(player) ? "&aâœ”" : "&câœ˜";

            case "proxy_count":
                // Total de staff conectados en toda la red
                plugin.requestStaffCount(null);
                return String.valueOf(plugin.getProxyStaffCount());

            default:
                // cstaff_server_(nombre)_count
                if (key.startsWith("server_") && key.endsWith("_count")) {
                    String inner = key.substring("server_".length(), key.length() - "_count".length());
                    if (inner.isEmpty()) {
                        return "0";
                    }

                    // Usamos el nombre tal cual (permitiendo guiones/bajos) y lo normalizamos en minÃºsculas en el plugin
                    String serverName = inner;

                    plugin.requestStaffCount(serverName);
                    return String.valueOf(plugin.getServerStaffCount(serverName));
                }

                return null;
        }
    }

    private int getLocalStaffCount() {
        int count = 0;
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (staffManager.isInStaffMode(online)) {
                count++;
            }
        }
        return count;
    }
}

