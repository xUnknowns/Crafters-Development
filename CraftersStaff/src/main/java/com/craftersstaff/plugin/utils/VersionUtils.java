package com.craftersstaff.plugin.utils;

import com.craftersstaff.utils.MessageUtils;
import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.List;
import java.util.UUID;

/**
 * Paper 1.16+ runtime utilities for CraftersStaff.
 * Legacy pre-1.16 and Spigot/NMS packet fallbacks have been removed.
 */
public final class VersionUtils {

    public static final String VERSION;
    public static final int MAJOR_VERSION;

    static {
        String bv = Bukkit.getBukkitVersion();
        int dash = bv.indexOf('-');
        String clean = (dash > 0 ? bv.substring(0, dash) : bv).trim();
        VERSION = clean.isEmpty() ? "1.16.5" : clean;
        int major = 16;
        try {
            String[] parts = VERSION.split("\\.");
            if (parts.length >= 2) {
                major = Integer.parseInt(parts[1].replaceAll("[^0-9]", ""));
            }
        } catch (Exception ignored) {
            major = 21;
        }
        MAJOR_VERSION = major;
    }

    private VersionUtils() {
    }

    public static boolean isLegacy() {
        return false;
    }

    public static Material getMaterial(String name, String legacyName) {
        if (name != null && !name.isEmpty()) {
            Material matched = Material.matchMaterial(name.trim());
            if (matched != null) {
                return matched;
            }
        }
        if (legacyName != null && !legacyName.isEmpty()) {
            Material fallback = Material.matchMaterial(legacyName.trim());
            if (fallback != null) {
                return fallback;
            }
        }
        ConsoleUtil.warn("Material not found: " + name);
        return Material.STONE;
    }

    public static void sendActionBar(Player player, String message) {
        MessageUtils.sendActionBar(player, message);
    }

    public static ItemStack getPlayerHead(Player player) {
        return new ItemStack(Material.PLAYER_HEAD);
    }

    public static void setSkullSkin(ItemMeta meta, Player player) {
        if (!(meta instanceof SkullMeta skullMeta) || player == null) {
            return;
        }
        skullMeta.setOwningPlayer(player);
    }

    public static ItemStack createHead(String texture) {
        ItemStack item = new ItemStack(Material.PLAYER_HEAD);
        if (texture == null || texture.isEmpty()) {
            return item;
        }
        if (item.getItemMeta() instanceof SkullMeta skullMeta) {
            try {
                PlayerProfile profile = Bukkit.createProfile(UUID.randomUUID(), null);
                profile.setProperty(new ProfileProperty("textures", texture));
                skullMeta.setPlayerProfile(profile);
                item.setItemMeta(skullMeta);
            } catch (Throwable e) {
                ConsoleUtil.warn("Failed to create custom head via Paper Profile API: " + e.getMessage());
            }
        }
        return item;
    }

    @SuppressWarnings("deprecation")
    public static ItemStack createItem(Material material, String name, List<String> lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(ColorUtils.translate(name));
            if (lore != null && !lore.isEmpty()) {
                java.util.List<String> coloredLore = new java.util.ArrayList<>();
                for (String line : lore) {
                    coloredLore.add(ColorUtils.translate(line));
                }
                meta.setLore(coloredLore);
            }
            item.setItemMeta(meta);
        }
        return item;
    }
}
