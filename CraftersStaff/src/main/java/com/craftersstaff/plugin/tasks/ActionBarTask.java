package com.craftersstaff.plugin.tasks;

import com.craftersstaff.plugin.CraftersStaffPlugin;
import com.craftersstaff.plugin.managers.ConfigManager;
import com.craftersstaff.plugin.utils.VersionUtils;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

public class ActionBarTask extends BukkitRunnable {

    private final CraftersStaffPlugin plugin;

    public ActionBarTask(CraftersStaffPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public void run() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (plugin.getStaffManager().isInStaffMode(player) || plugin.getStaffManager().isVanished(player)) {
                sendActionBar(player);
            }
        }
    }

    private void sendActionBar(Player player) {
        boolean vanished = plugin.getStaffManager().isVanished(player);
        boolean staffChat = plugin.getStaffManager().isStaffChat(player);
        double tps = plugin.getTPSManager().getCurrentTPS()[0];

        String vanishStatus = vanished ? "&a✔" : "&4✘";
        String staffChatStatus = staffChat ? "&a✔" : "&4✘";
        
        String tpsString = String.format("%.2f", tps);
        String tpsColor = tps > 18.0 ? "&a" : (tps > 15.0 ? "&e" : "&c");

        String format = plugin.getConfigManager().getMessage("action-bar.format");
        if (ConfigManager.isMissing(format)) {
            format = "&fInvisibility: &7(%craftersstaff_vanish%&7) &fStaff Chat: &7(%craftersstaff_chat%&7) TPS: %craftersstaff_tps_color%%craftersstaff_tps%";
        }
        String message = format
            .replace("%craftersstaff_vanish%", vanishStatus)
            .replace("%craftersstaff_chat%", staffChatStatus)
            .replace("%craftersstaff_tps_color%", tpsColor)
            .replace("%craftersstaff_tps%", tpsString);
        
        VersionUtils.sendActionBar(player, message.replace("&", "§"));
    }
}
