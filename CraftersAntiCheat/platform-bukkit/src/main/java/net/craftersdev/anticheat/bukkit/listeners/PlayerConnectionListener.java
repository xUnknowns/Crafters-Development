package net.craftersdev.anticheat.bukkit.listeners;

import net.craftersdev.anticheat.api.check.ICheck;
import net.craftersdev.anticheat.bukkit.alerts.AlertManager;
import net.craftersdev.anticheat.bukkit.config.ConfigManager;
import net.craftersdev.anticheat.core.CraftersAntiCheatCore;
import net.craftersdev.anticheat.core.check.AbstractCheck;
import net.craftersdev.anticheat.core.check.CheckManager;
import net.craftersdev.anticheat.core.data.PlayerDataManager;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.Collection;

public class PlayerConnectionListener implements Listener {

    private final CraftersAntiCheatCore core;
    private final ConfigManager configManager;
    private final AlertManager alertManager;

    public PlayerConnectionListener(CraftersAntiCheatCore core,
                                    ConfigManager configManager,
                                    AlertManager alertManager) {
        this.core = core;
        this.configManager = configManager;
        this.alertManager = alertManager;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        PlayerDataManager pdm = core.getPlayerDataManager();
        pdm.getOrCreate(player.getUniqueId(), player.getName());

        CheckManager checkManager = core.getCheckManager();
        Collection<ICheck> checks = checkManager.getChecks();
        for (ICheck check : checks) {
            if (check instanceof AbstractCheck abstractCheck) {
                configManager.loadCheckSettings(abstractCheck);
            }
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        PlayerDataManager pdm = core.getPlayerDataManager();
        pdm.remove(player.getUniqueId());
        alertManager.clearPlayer(player.getUniqueId());
    }
}
