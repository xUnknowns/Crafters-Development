package com.craftersstaff.plugin.listeners;

import com.craftersstaff.plugin.CraftersStaffPlugin;
import com.craftersstaff.plugin.utils.ColorUtils;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;
@SuppressWarnings("deprecation")

public class ChatListener implements Listener {

    private final CraftersStaffPlugin plugin;

    public ChatListener(CraftersStaffPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onChat(AsyncPlayerChatEvent event) {
        Player player = event.getPlayer();
        
        // Handle Frozen Player Chat (Private channel with Staff)
        if (plugin.getStaffManager().isFrozen(player)) {
            event.setCancelled(true);
            
            java.util.UUID freezerUUID = plugin.getStaffManager().getFreezer(player);
            Player freezer = freezerUUID != null ? Bukkit.getPlayer(freezerUUID) : null;
            
            String format = plugin.getConfigManager().getMessage("freeze.chat-format");
            String msg = format.replace("%craftersstaff_staff%", player.getName()).replace("%craftersstaff_message%", event.getMessage());
            
            // Send ONLY to freezer (staff), not back to the frozen player
            if (freezer != null && freezer.isOnline()) {
                freezer.sendMessage(ColorUtils.translate(msg));
            } else {
                player.sendMessage(plugin.getConfigManager().getMessage("freeze.staff-offline"));
            }
            return;
        }

        // Handle Staff chatting with Frozen Player
        java.util.UUID targetUUID = plugin.getStaffManager().getStaffChatTarget(player);
        if (targetUUID != null) {
            Player target = Bukkit.getPlayer(targetUUID);
            if (target != null && plugin.getStaffManager().isFrozen(target)) {
                 event.setCancelled(true);
                 String format = plugin.getConfigManager().getMessage("freeze.chat-format");
                 String msg = format.replace("%craftersstaff_staff%", player.getName()).replace("%craftersstaff_message%", event.getMessage());
                 
                 player.sendMessage(ColorUtils.translate(msg));
                 target.sendMessage(ColorUtils.translate(msg));
                 return;
            } else {
                // Target no longer valid/frozen? Remove.
                plugin.getStaffManager().removeStaffChatTarget(player);
                player.sendMessage(plugin.getConfigManager().getMessage("freeze-chat.target-left"));
            }
        }

        if (plugin.getStaffManager().isStaffChat(player)) {
            event.setCancelled(true);
            plugin.getStaffManager().sendStaffChatMessage(player, event.getMessage());
        }
    }
}
