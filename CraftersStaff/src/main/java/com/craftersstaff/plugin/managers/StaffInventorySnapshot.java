package com.craftersstaff.plugin.managers;

import org.bukkit.GameMode;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.UUID;

/**
 * The player's real inventory, parked on disk while they are on duty.
 *
 * <p>The core decides <em>when</em> to save and restore; this class is the file itself. One file
 * per player under {@code userdata/}, exactly where the previous build kept it, so an upgrade does
 * not orphan inventories that are already saved.</p>
 *
 * <p>Compared with the previous build it also stores the experience level, the progress towards the
 * next level and the total experience. Without them a staff member returned from duty with a
 * cleared bar, which was the quiet half of the inventory bug.</p>
 */
public final class StaffInventorySnapshot {

    /** Folder under the plugin data folder, kept for compatibility with saved files. */
    public static final String DIRECTORY = "userdata";

    private static final String VERSION_KEY = "version";
    private static final int VERSION = 3;

    private StaffInventorySnapshot() {
        throw new AssertionError("No instances.");
    }

    /**
     * Everything one snapshot holds. Arrays never contain {@code null} as a value, but an entry
     * inside them can be {@code null}, because that is how Bukkit models an empty slot.
     */
    public record Payload(
            ItemStack[] contents,
            ItemStack[] armor,
            String gamemode,
            int level,
            float exp,
            int totalExperience,
            boolean allowFlight,
            boolean flying) {

        public Payload {
            contents = contents == null ? new ItemStack[0] : contents;
            armor = armor == null ? new ItemStack[0] : armor;
        }

        public Payload(
                ItemStack[] contents,
                ItemStack[] armor,
                String gamemode,
                int level,
                float exp,
                int totalExperience) {
            this(contents, armor, gamemode, level, exp, totalExperience, false, false);
        }

        /** Reads the live player. Call on the main thread, before the inventory is cleared. */
        public static Payload of(Player player) {
            PlayerInventory inventory = player.getInventory();
            return new Payload(
                    inventory.getContents(),
                    inventory.getArmorContents(),
                    player.getGameMode().name(),
                    player.getLevel(),
                    player.getExp(),
                    player.getTotalExperience(),
                    player.getAllowFlight(),
                    player.isFlying());
        }
    }

    public static File file(File dataFolder, UUID uuid) {
        return new File(new File(dataFolder, DIRECTORY), uuid + ".yml");
    }

    public static boolean exists(File dataFolder, UUID uuid) {
        return file(dataFolder, uuid).isFile();
    }

    /** Writes the payload, creating {@code userdata/} on first use. */
    public static void save(File dataFolder, UUID uuid, Payload payload) throws IOException {
        File file = file(dataFolder, uuid);
        File parent = file.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
            throw new IOException("could not create " + parent);
        }

        FileConfiguration yaml = new YamlConfiguration();
        yaml.set(VERSION_KEY, VERSION);
        yaml.set("inventory", payload.contents());
        yaml.set("armor", payload.armor());
        yaml.set("gamemode", payload.gamemode());
        yaml.set("level", payload.level());
        yaml.set("exp", (double) payload.exp());
        yaml.set("total-experience", payload.totalExperience());
        yaml.set("allow-flight", payload.allowFlight());
        yaml.set("flying", payload.flying());
        yaml.save(file);
    }

    /**
     * Reads a snapshot.
     *
     * @return {@code null} when no file exists, which is the caller's cue to leave the inventory
     *         alone instead of clearing it
     */
    public static Payload load(File dataFolder, UUID uuid) {
        File file = file(dataFolder, uuid);
        if (!file.isFile()) {
            return null;
        }
        FileConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        String gamemode = yaml.getString("gamemode");
        GameMode parsed = gamemodeOf(gamemode);
        boolean creativeLike = parsed == GameMode.CREATIVE || parsed == GameMode.SPECTATOR;
        return new Payload(
                items(yaml.getList("inventory")),
                items(yaml.getList("armor")),
                gamemode,
                yaml.getInt("level", 0),
                (float) yaml.getDouble("exp", 0.0D),
                yaml.getInt("total-experience", 0),
                yaml.getBoolean("allow-flight", creativeLike),
                yaml.getBoolean("flying", false));
    }

    /** Writes the payload onto the player, experience and previous game mode included. */
    public static void restore(Player player, Payload payload) {
        restore(player, payload, true);
    }

    /** Writes the payload onto the player, optionally restoring the saved game mode. */
    public static void restore(Player player, Payload payload, boolean restoreGameMode) {
        PlayerInventory inventory = player.getInventory();
        inventory.setContents(payload.contents());
        inventory.setArmorContents(payload.armor());

        player.setLevel(payload.level());
        player.setExp(payload.exp());
        player.setTotalExperience(payload.totalExperience());

        // An unreadable game mode keeps the current one: forcing SURVIVAL would drop a creative
        // builder into survival for a typo in a file nobody reads by hand.
        if (restoreGameMode) {
            GameMode mode = gamemodeOf(payload.gamemode());
            if (mode != null && player.getGameMode() != mode) {
                player.setGameMode(mode);
            }
        }

        GameMode current = player.getGameMode();
        if (current == GameMode.CREATIVE || current == GameMode.SPECTATOR) {
            player.setAllowFlight(true);
            if (payload.flying()) {
                player.setFlying(true);
            }
        } else {
            player.setAllowFlight(payload.allowFlight());
            player.setFlying(payload.allowFlight() && payload.flying());
        }
    }

    /** Removes the file once it has been applied. Safe when it is already gone. */
    public static boolean delete(File dataFolder, UUID uuid) {
        File file = file(dataFolder, uuid);
        return file.isFile() && file.delete();
    }

    /**
     * Turns the raw YAML list back into slots.
     *
     * <p>Bukkit deserialises the entries itself; anything that is not a stack is treated as an
     * empty slot rather than aborting the whole restore.</p>
     */
    private static ItemStack[] items(List<?> raw) {
        if (raw == null || raw.isEmpty()) {
            return new ItemStack[0];
        }
        ItemStack[] items = new ItemStack[raw.size()];
        for (int index = 0; index < raw.size(); index++) {
            Object entry = raw.get(index);
            items[index] = entry instanceof ItemStack stack ? stack : null;
        }
        return items;
    }

    private static GameMode gamemodeOf(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        try {
            return GameMode.valueOf(name.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException unknown) {
            return null;
        }
    }
}
