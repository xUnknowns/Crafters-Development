package dev.xunknown.craftersban.menus;

import dev.xunknown.craftersban.CraftersBan;
import dev.xunknown.craftersban.api.models.Punishment;
import dev.xunknown.craftersban.utils.TimeFormatter;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class SanctionLogsMenu implements InventoryHolder {

    private final CraftersBan plugin;
    private final UUID targetUuid;
    private final String targetName;
    private final int page;
    private final List<Punishment> history;
    private final int totalPunishments;
    
    private Inventory inventory;
    private FileConfiguration config;

    public SanctionLogsMenu(CraftersBan plugin, UUID targetUuid, String targetName, int page, List<Punishment> history, int totalPunishments) {
        this.plugin = plugin;
        this.targetUuid = targetUuid;
        this.targetName = targetName;
        this.page = page;
        this.history = history;
        this.totalPunishments = totalPunishments;
        // Use the centrally-managed config so the file is always extracted and up-to-date
        this.config = plugin.getConfigManager().getLogsMenuConfig();
        createInventory();
    }

    @SuppressWarnings("deprecation")
    private void createInventory() {
        if (config == null) {
            inventory = Bukkit.createInventory(this, 54, "Error loading config");
            return;
        }

        String titleRaw = config.getString("title", "&8History of &c%craftersban_player%")
                .replace("%craftersban_player%", targetName)
                .replace("%craftersban_page%", String.valueOf(page));
        Component title = plugin.getMessageManager().parseComponent(titleRaw);
        
        // Bukkit pre-1.20 doesn't support Component titles directly in createInventory in Paper without an overload, but let's assume legacy fallback if needed.
        // For Adventure + Paper 1.20+, Bukkit.createInventory(InventoryHolder, int, Component) is supported!
        try {
            inventory = Bukkit.createInventory(this, config.getInt("size", 54), title);
        } catch (NoSuchMethodError e) {
            inventory = Bukkit.createInventory(this, config.getInt("size", 54), LegacyComponentSerializer.legacySection().serialize(title));
        }

        // Fill glass
        if (config.contains("items.glass")) {
            Material mat = Material.matchMaterial(config.getString("items.glass.material", "BLACK_STAINED_GLASS_PANE"));
            if (mat != null) {
                ItemStack glass = new ItemStack(mat);
                ItemMeta meta = glass.getItemMeta();
                if (meta != null) {
                    meta.displayName(plugin.getMessageManager().parseComponent(config.getString("items.glass.name", " ")));
                    glass.setItemMeta(meta);
                }
                List<Integer> slots = config.getIntegerList("items.glass.slots");
                for (int slot : slots) {
                    if (slot >= 0 && slot < inventory.getSize()) {
                        inventory.setItem(slot, glass);
                    }
                }
            }
        }

        // Add info item
        if (config.contains("items.info")) {
            Material mat = Material.matchMaterial(config.getString("items.info.material", "BOOK"));
            if (mat != null) {
                ItemStack info = new ItemStack(mat);
                ItemMeta meta = info.getItemMeta();
                if (meta != null) {
                    String name = config.getString("items.info.name", "&eStatistics of &b%craftersban_player%").replace("%craftersban_player%", targetName);
                    meta.displayName(plugin.getMessageManager().parseComponent(name));
                    
                    int warns    = plugin.getPunishmentRepository().countPlayerPunishments(targetUuid, dev.xunknown.craftersban.api.models.PunishmentType.WARN);
                    int mutes    = plugin.getPunishmentRepository().countPlayerPunishments(targetUuid, dev.xunknown.craftersban.api.models.PunishmentType.MUTE);
                    int kicks    = plugin.getPunishmentRepository().countPlayerPunishments(targetUuid, dev.xunknown.craftersban.api.models.PunishmentType.KICK);
                    List<Punishment> banHistory = plugin.getPunishmentRepository().getPlayerPunishments(targetUuid, dev.xunknown.craftersban.api.models.PunishmentType.BAN, 1, Integer.MAX_VALUE);
                    int tempBans = (int) banHistory.stream().filter(p -> !p.isPermanent()).count();
                    int permBans = (int) banHistory.stream().filter(Punishment::isPermanent).count();

                    String lastIp = plugin.getPunishmentRepository().getLastKnownIp(targetUuid);
                    if (lastIp == null || lastIp.isEmpty()) lastIp = "Unknown";
                    int knownIpsCount = plugin.getPunishmentRepository().getKnownIps(targetUuid).size();

                    List<String> loreRaw = config.getStringList("items.info.lore");
                    List<Component> lore = new ArrayList<>();
                    for (String l : loreRaw) {
                        l = l.replace("%craftersban_player%", targetName)
                             .replace("%craftersban_warns%", String.valueOf(warns))
                             .replace("%craftersban_mutes%", String.valueOf(mutes))
                             .replace("%craftersban_kicks%", String.valueOf(kicks))
                             .replace("%craftersban_temp_bans%", String.valueOf(tempBans))
                             .replace("%craftersban_perm_bans%", String.valueOf(permBans))
                             .replace("%craftersban_last_ip%", lastIp)
                             .replace("%craftersban_known_ips%", String.valueOf(knownIpsCount));
                        lore.add(plugin.getMessageManager().parseComponent(l));
                    }
                    meta.lore(lore);
                    info.setItemMeta(meta);
                }
                inventory.setItem(config.getInt("items.info.slot", 49), info);
            }
        }

        // Previous page
        if (page > 1 && config.contains("items.previous")) {
            Material mat = Material.matchMaterial(config.getString("items.previous.material", "ARROW"));
            if (mat != null) {
                ItemStack prev = new ItemStack(mat);
                ItemMeta meta = prev.getItemMeta();
                if (meta != null) {
                    meta.displayName(plugin.getMessageManager().parseComponent(config.getString("items.previous.name", "<green>Previous Page")));
                    prev.setItemMeta(meta);
                }
                inventory.setItem(config.getInt("items.previous.slot", 45), prev);
            }
        }

        // Next page
        // Assuming 28 items per page (slots 10-16, 19-25, 28-34, 37-43) - wait, let's just place them sequentially in empty slots
        boolean hasNext = (page * 28) < totalPunishments; // Simplified assumption for slots
        if (hasNext && config.contains("items.next")) {
            Material mat = Material.matchMaterial(config.getString("items.next.material", "ARROW"));
            if (mat != null) {
                ItemStack next = new ItemStack(mat);
                ItemMeta meta = next.getItemMeta();
                if (meta != null) {
                    meta.displayName(plugin.getMessageManager().parseComponent(config.getString("items.next.name", "<green>Next Page")));
                    next.setItemMeta(meta);
                }
                inventory.setItem(config.getInt("items.next.slot", 53), next);
            }
        }

        // Fill punishments
        int histIndex = 0;
        for (int i = 0; i < inventory.getSize(); i++) {
            if (inventory.getItem(i) != null && inventory.getItem(i).getType() != Material.AIR) continue;
            if (histIndex >= history.size()) break;

            Punishment p = history.get(histIndex++);
            String typeStr = p.getType().name();
            if (p.getType().name().startsWith("IP")) {
                typeStr = p.getType().name().substring(2); // IPBAN -> BAN
            }
            
            String path = "punishment_format." + typeStr;
            if (!config.contains(path)) path = "punishment_format.BAN"; // fallback

            Material mat = Material.matchMaterial(config.getString(path + ".material", "PAPER"));
            if (mat == null) mat = Material.PAPER;

            ItemStack pItem = new ItemStack(mat);
            ItemMeta pMeta = pItem.getItemMeta();
            if (pMeta != null) {
                String nameRaw = config.getString(path + ".name", "<red>" + typeStr + " #%craftersban_id%")
                        .replace("%craftersban_id%", String.valueOf(p.getTypeId() > 0 ? p.getTypeId() : p.getId()));
                pMeta.displayName(plugin.getMessageManager().parseComponent(nameRaw));
                
                String expires = p.isPermanent() ? "Permanent" : TimeFormatter.formatDate(p.getEnd());
                String duration = p.isPermanent() ? "Permanent" : TimeFormatter.formatDuration(p.getDuration());
                if (p.getType().name().contains("KICK") || p.getType().name().contains("WARN")) {
                    expires = "N/A";
                    duration = "N/A";
                }

                List<String> loreRaw = config.getStringList(path + ".lore");
                List<Component> lore = new ArrayList<>();
                for (String l : loreRaw) {
                    l = l.replace("%craftersban_reason%", p.getReason() != null ? p.getReason() : "N/A")
                         .replace("%craftersban_staff%", p.getStaffName() != null ? p.getStaffName() : "CONSOLE")
                         .replace("%craftersban_date%", TimeFormatter.formatDate(p.getStart()))
                         .replace("%craftersban_time%", TimeFormatter.formatTime(p.getStart()))
                         .replace("%craftersban_duration%", duration)
                         .replace("%craftersban_expires%", expires);
                    lore.add(plugin.getMessageManager().parseComponent(l));
                }
                pMeta.lore(lore);
                pItem.setItemMeta(pMeta);
            }
            inventory.setItem(i, pItem);
        }
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }

    public UUID getTargetUuid() { return targetUuid; }
    public String getTargetName() { return targetName; }
    public int getPage() { return page; }
}
