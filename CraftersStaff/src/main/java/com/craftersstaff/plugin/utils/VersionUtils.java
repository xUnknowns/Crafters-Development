package com.craftersstaff.plugin.utils;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import net.md_5.bungee.api.ChatMessageType;
import net.md_5.bungee.api.chat.TextComponent;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.UUID;

public class VersionUtils {

    public static final String VERSION;
    public static final int MAJOR_VERSION;

    static {
        String v = "";
        int major = 0;
        try {
            String packageName = Bukkit.getServer().getClass().getPackage().getName();
            String[] parts = packageName.split("\\.");
            if (parts.length >= 4) {
                v = parts[3];
                try {
                    major = Integer.parseInt(v.split("_")[1]);
                } catch (Exception e) {
                    // Fallback if version string format is unexpected
                    String bv = Bukkit.getBukkitVersion();
                    String[] bvParts = bv.split("-")[0].split("\\.");
                    if (bvParts.length >= 2) {
                        major = Integer.parseInt(bvParts[1]);
                    }
                }
            } else {
                // Fallback for newer Paper versions or non-versioned packages
                v = "v1_21_R1"; // Default fallback
                String bv = Bukkit.getBukkitVersion(); // e.g., "1.21.1-R0.1-SNAPSHOT"
                String[] bvParts = bv.split("-")[0].split("\\.");
                if (bvParts.length >= 2) {
                    major = Integer.parseInt(bvParts[1]);
                } else {
                    major = 21; // Assume modern
                }
            }
        } catch (Exception e) {
            v = "v1_21_R1";
            major = 21;
            com.craftersstaff.plugin.utils.ConsoleUtil.warn("Failed to detect server version, assuming 1.21: " + e.getMessage());
        }
        VERSION = v;
        MAJOR_VERSION = major;
    }

    public static boolean isLegacy() {
        return MAJOR_VERSION < 13;
    }

    public static Material getMaterial(String name, String legacyName) {
        try {
            if (isLegacy()) {
                return Material.valueOf(legacyName);
            } else {
                return Material.valueOf(name);
            }
        } catch (IllegalArgumentException e) {
            com.craftersstaff.plugin.utils.ConsoleUtil.warn("Material not found: " + (isLegacy() ? legacyName : name));
            return Material.STONE;
        }
    }

    @SuppressWarnings("deprecation")
    public static void sendActionBar(Player player, String message) {
        if (player == null || message == null) return;
        
        // Try Spigot/Paper API first (1.10+)
        try {
            player.spigot().sendMessage(ChatMessageType.ACTION_BAR, TextComponent.fromLegacyText(message));
            return;
        } catch (Throwable ignored) {
            // Continue to fallback
        }
        
        // Reflection for older versions or if Spigot API fails
        try {
            Class<?> craftPlayerClass = Class.forName("org.bukkit.craftbukkit." + VERSION + ".entity.CraftPlayer");
            Object craftPlayer = craftPlayerClass.cast(player);
            Object handle = craftPlayerClass.getMethod("getHandle").invoke(craftPlayer);
            
            Object ppoc;
            Class<?> packetPlayOutChatClass = Class.forName("net.minecraft.server." + VERSION + ".PacketPlayOutChat");
            Class<?> iChatBaseComponentClass = Class.forName("net.minecraft.server." + VERSION + ".IChatBaseComponent");
            
            Class<?> chatSerializerClass;
            try {
                chatSerializerClass = Class.forName("net.minecraft.server." + VERSION + ".IChatBaseComponent$ChatSerializer");
            } catch (ClassNotFoundException e) {
                chatSerializerClass = iChatBaseComponentClass.getDeclaredClasses()[0];
            }
            Method a = chatSerializerClass.getMethod("a", String.class);
            Object cbc = a.invoke(null, "{\"text\":\"" + message.replace("\"", "\\\"") + "\"}");
            
            if (MAJOR_VERSION >= 12) {
                // PacketPlayOutChat(IChatBaseComponent, ChatMessageType)
                Class<?> chatMessageTypeClass = Class.forName("net.minecraft.server." + VERSION + ".ChatMessageType");
                Object chatMessageType = chatMessageTypeClass.getEnumConstants()[2]; // GAME_INFO is usually index 2
                Constructor<?> constructor = packetPlayOutChatClass.getConstructor(iChatBaseComponentClass, chatMessageTypeClass);
                ppoc = constructor.newInstance(cbc, chatMessageType);
            } else {
                // PacketPlayOutChat(IChatBaseComponent, byte)
                Constructor<?> constructor = packetPlayOutChatClass.getConstructor(iChatBaseComponentClass, byte.class);
                ppoc = constructor.newInstance(cbc, (byte) 2);
            }
            
            Object playerConnection = handle.getClass().getField("playerConnection").get(handle);
            playerConnection.getClass().getMethod("sendPacket", Class.forName("net.minecraft.server." + VERSION + ".Packet")).invoke(playerConnection, ppoc);
            
        } catch (Exception e) {
            // Only log once to avoid spam, or debug log
            // Use debug console if needed
        }
    }
    
    public static ItemStack getPlayerHead(Player player) {
        Material type = getMaterial("PLAYER_HEAD", "SKULL_ITEM");
        ItemStack item = new ItemStack(type);
        if (isLegacy()) {
            setDurability(item, (short) 3);
        }
        return item;
    }

    public static void setSkullSkin(ItemMeta meta, Player player) {
        if (!(meta instanceof SkullMeta)) return;
        SkullMeta skullMeta = (SkullMeta) meta;

        // First try standard API
        if (!isLegacy()) {
            skullMeta.setOwningPlayer(player);
        } else {
            setLegacyOwner(skullMeta, player.getName());
        }

        // Try reflection to force GameProfile if standard API fails (offline mode fix)
        try {
            Class<?> craftPlayerClass = Class.forName("org.bukkit.craftbukkit." + VERSION + ".entity.CraftPlayer");
            Object craftPlayer = craftPlayerClass.cast(player);
            Method getProfileMethod = craftPlayerClass.getMethod("getProfile");
            Object profile = getProfileMethod.invoke(craftPlayer);
            
            Field profileField = meta.getClass().getDeclaredField("profile");
            profileField.setAccessible(true);
            profileField.set(meta, profile);
        } catch (Exception e) {
            // Ignore reflection errors if standard API worked or if version differs
        }
    }
    
    @SuppressWarnings("deprecation")
    private static void setLegacyOwner(SkullMeta meta, String name) {
        meta.setOwner(name);
    }

    public static ItemStack createHead(String texture) {
        Material type = getMaterial("PLAYER_HEAD", "SKULL_ITEM");
        ItemStack item = new ItemStack(type);
        if (isLegacy()) {
            setDurability(item, (short) 3);
        }
        if (texture == null || texture.isEmpty()) return item;
        
        SkullMeta meta = (SkullMeta) item.getItemMeta();

        try {
            Class<?> gameProfileClass = Class.forName("com.mojang.authlib.GameProfile");
            Constructor<?> gameProfileConstructor = gameProfileClass.getConstructor(UUID.class, String.class);
            Object profile = gameProfileConstructor.newInstance(UUID.randomUUID(), null);
            
            Method getPropertiesMethod = gameProfileClass.getMethod("getProperties");
            Object properties = getPropertiesMethod.invoke(profile); 
            
            Class<?> propertyClass = Class.forName("com.mojang.authlib.properties.Property");
            Constructor<?> propertyConstructor = propertyClass.getConstructor(String.class, String.class);
            Object textureProperty = propertyConstructor.newInstance("textures", texture);
            
            Method putMethod = properties.getClass().getMethod("put", Object.class, Object.class);
            putMethod.invoke(properties, "textures", textureProperty);
            
            Field profileField = meta.getClass().getDeclaredField("profile");
            profileField.setAccessible(true);
            profileField.set(meta, profile);
        } catch (Exception e) {
            com.craftersstaff.plugin.utils.ConsoleUtil.warn("Failed to create custom head: " + e.getMessage());
        }
        
        item.setItemMeta(meta);
        return item;
    }

    @SuppressWarnings("deprecation")
    public static void setDurability(ItemStack item, short durability) {
        item.setDurability(durability);
    }

    public static ItemStack createItem(Material material, String name, java.util.List<String> lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(com.craftersstaff.plugin.utils.ColorUtils.translate(name));
            if (lore != null && !lore.isEmpty()) {
                java.util.List<String> coloredLore = new java.util.ArrayList<>();
                for (String line : lore) {
                    coloredLore.add(com.craftersstaff.plugin.utils.ColorUtils.translate(line));
                }
                meta.setLore(coloredLore);
            }
            item.setItemMeta(meta);
        }
        return item;
    }
}
