package dev.xunknown.crafterslogin.managers;

import dev.xunknown.crafterslogin.CraftersLogin;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * CaptchaManager — Handles GUI-based anti-bot verification.
 */
public class CaptchaManager implements Listener {

    private final CraftersLogin plugin;
    
    // Players who have passed the captcha and are allowed to login/register this session
    private final Map<UUID, Boolean> captchaPassed = new ConcurrentHashMap<>();
    
    // Players currently viewing the captcha GUI (to prevent closing it if not passed)
    private final Map<UUID, Boolean> inCaptcha = new ConcurrentHashMap<>();

    private final Random random = new Random();

    public CaptchaManager(CraftersLogin plugin) {
        this.plugin = plugin;
    }

    public boolean requiresCaptcha(Player player, String ip, BruteForceManager bruteForceManager) {
        if (!plugin.getConfig().getBoolean("security.captcha.enabled", false)) {
            return false;
        }

        if (captchaPassed.getOrDefault(player.getUniqueId(), false)) {
            return false;
        }

        if (plugin.getConfig().getBoolean("security.captcha.require-for-all-unauthenticated", false)) {
            return true;
        }

        // Only require if suspicious (has failed attempts recently)
        return bruteForceManager.getRemainingMinutes(ip) > 0 || bruteForceManager.hasFailedAttempts(ip);
    }

    public void openCaptcha(Player player) {
        String title = plugin.getMessageManager().getMessageNoPrefix("security.captcha-title");
        Inventory inv = Bukkit.createInventory(null, 27, title);

        // Fill with red glass (wrong)
        ItemStack wrongItem = new ItemStack(Material.RED_STAINED_GLASS_PANE);
        ItemMeta wrongMeta = wrongItem.getItemMeta();
        wrongMeta.setDisplayName(ChatColor.RED + "X");
        wrongItem.setItemMeta(wrongMeta);
        
        for (int i = 0; i < inv.getSize(); i++) {
            inv.setItem(i, wrongItem);
        }

        // Set one green block (correct)
        int correctSlot = random.nextInt(27);
        ItemStack correctItem = new ItemStack(Material.EMERALD_BLOCK);
        ItemMeta correctMeta = correctItem.getItemMeta();
        correctMeta.setDisplayName(plugin.getMessageManager().getMessageNoPrefix("security.captcha-item-name"));
        correctItem.setItemMeta(correctMeta);
        
        inv.setItem(correctSlot, correctItem);

        inCaptcha.put(player.getUniqueId(), true);
        player.openInventory(inv);
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;

        if (inCaptcha.containsKey(player.getUniqueId())) {
            event.setCancelled(true);
            
            ItemStack clicked = event.getCurrentItem();
            if (clicked == null || clicked.getType() == Material.AIR) return;

            if (clicked.getType() == Material.EMERALD_BLOCK) {
                // Passed
                inCaptcha.remove(player.getUniqueId());
                captchaPassed.put(player.getUniqueId(), true);
                player.closeInventory();
                player.sendMessage(plugin.getMessageManager().getMessageNoPrefix("security.captcha-passed"));
            } else if (clicked.getType() == Material.RED_STAINED_GLASS_PANE) {
                // Failed, scramble it again
                player.sendMessage(plugin.getMessageManager().getMessageNoPrefix("security.captcha-failed"));
                openCaptcha(player);
            }
        }
    }

    @EventHandler
    public void onInventoryClose(InventoryCloseEvent event) {
        Player player = (Player) event.getPlayer();
        if (inCaptcha.containsKey(player.getUniqueId())) {
            // Re-open if they try to close it without passing
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (player.isOnline() && inCaptcha.containsKey(player.getUniqueId())) {
                    openCaptcha(player);
                }
            });
        }
    }
    
    public void clear(UUID uuid) {
        captchaPassed.remove(uuid);
        inCaptcha.remove(uuid);
    }
}
