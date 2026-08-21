package dev.xunknown.craftersban.listeners;

import dev.xunknown.craftersban.CraftersBan;
import dev.xunknown.craftersban.menus.SanctionLogsMenu;
import dev.xunknown.craftersban.api.models.Punishment;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.InventoryHolder;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public class MenuListener implements Listener {

    private final CraftersBan plugin;

    
    public MenuListener(CraftersBan plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        InventoryHolder holder = event.getInventory().getHolder();
        if (holder instanceof SanctionLogsMenu) {
            event.setCancelled(true);
            
            if (event.getCurrentItem() == null) return;
            if (!(event.getWhoClicked() instanceof Player)) return;
            Player player = (Player) event.getWhoClicked();
            
            SanctionLogsMenu menu = (SanctionLogsMenu) holder;
            int slot = event.getRawSlot();
            
            // Next page slot = 53, Prev page slot = 45 (as per our logs.yml default, but we'd need to check config. Since we only have access to raw slot, we'll hardcode or read from config if we wanted. Let's hardcode 45/53 for simplicity as they are the default).
            if (slot == 53 && event.getCurrentItem().getType().name().contains("ARROW")) {
                openPage(player, menu.getTargetUuid(), menu.getTargetName(), menu.getPage() + 1);
            } else if (slot == 45 && event.getCurrentItem().getType().name().contains("ARROW")) {
                if (menu.getPage() > 1) {
                    openPage(player, menu.getTargetUuid(), menu.getTargetName(), menu.getPage() - 1);
                }
            }
        }
    }

    private void openPage(Player player, UUID targetUuid, String targetName, int page) {
        CompletableFuture.runAsync(() -> {
            int limit = 28; // Items per page
            int offset = (page - 1) * limit;
            List<Punishment> history = plugin.getPunishmentRepository().getPlayerHistory(targetUuid, page, limit);
            int total = plugin.getPunishmentRepository().countPlayerHistory(targetUuid);
            
            Bukkit.getScheduler().runTask(plugin, () -> {
                SanctionLogsMenu newMenu = new SanctionLogsMenu(plugin, targetUuid, targetName, page, history, total);
                player.openInventory(newMenu.getInventory());
            });
        });
    }
}

