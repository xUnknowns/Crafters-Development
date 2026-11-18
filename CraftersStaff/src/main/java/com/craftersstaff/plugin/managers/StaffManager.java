package com.craftersstaff.plugin.managers;

import com.craftersstaff.api.events.StaffModeChangeEvent;
import com.craftersstaff.plugin.CraftersStaffPlugin;
import com.craftersstaff.plugin.gate.RecordsClient;
import com.craftersstaff.plugin.gate.StaffEnvelopes;
import com.craftersstaff.plugin.gate.StaffGate;
import com.craftersstaff.plugin.gate.StaffLocalState;
import com.craftersstaff.plugin.utils.ColorUtils;
import com.craftersstaff.plugin.utils.ConsoleUtil;
import com.craftersstaff.plugin.utils.VersionUtils;
import com.craftersgate.api.wire.GateEnvelope;
import com.google.inject.Inject;
import com.google.inject.Singleton;

import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;


import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

@Singleton
@SuppressWarnings("deprecation")
public class StaffManager {

    private final CraftersStaffPlugin plugin;
    // Vanish, freeze, staff chat and staff mode all live in gate-core-rust. What stays here is
    // presentation (the staff items, the recurring freeze notice) and the persistence calls.
    private final Map<UUID, Integer> freezeTasks = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> freezeAlertCounts = new ConcurrentHashMap<>();
    private final Map<UUID, UUID> watching;

    // Items definition - keyed by item id (compass, freeze, vanish, etc.)
    private final java.util.Map<String, ItemStack> staffItems = new java.util.LinkedHashMap<>();
    private final java.util.Map<String, Integer> itemSlots = new java.util.LinkedHashMap<>();

    @Inject
    public StaffManager(CraftersStaffPlugin plugin, ConfigManager configManager) {
        this.plugin = plugin;
        this.watching = new ConcurrentHashMap<>();
        initItems(configManager);
    }

    private StaffGate gate() {
        return plugin.getStaffGate();
    }

    private StaffLocalState local() {
        return plugin.getLocalState();
    }

    /** Sends an envelope and lets the core decide. Silent when the bridge is already gone. */
    private void dispatch(GateEnvelope envelope) {
        StaffGate bridge = gate();
        if (bridge != null) {
            bridge.dispatch(envelope);
        }
    }

    private int flags(Player player) {
        StaffGate bridge = gate();
        return bridge == null ? 0 : bridge.flags(player);
    }

    private void initItems(ConfigManager configManager) {
        staffItems.clear();
        itemSlots.clear();

        org.bukkit.configuration.file.FileConfiguration itemsCfg = configManager.getConfig("items");

        // Default slots as fallback if items.yml not present
        java.util.Map<String, Integer> defaultSlots = new java.util.LinkedHashMap<>();
        defaultSlots.put("compass",      8);
        defaultSlots.put("freeze",       1);
        defaultSlots.put("vanish",       4);
        defaultSlots.put("inspector",    5);
        defaultSlots.put("random-tp",    0);
        defaultSlots.put("enderchest",   3);
        defaultSlots.put("nightvision",  7);

        java.util.Map<String, String> defaultMaterials = new java.util.LinkedHashMap<>();
        defaultMaterials.put("compass",     "COMPASS");
        defaultMaterials.put("freeze",      "BLAZE_ROD");
        defaultMaterials.put("vanish",      "ENDER_EYE");
        defaultMaterials.put("inspector",   "CHEST");
        defaultMaterials.put("random-tp",   "ENDER_PEARL");
        defaultMaterials.put("enderchest",  "ENDER_CHEST");
        defaultMaterials.put("nightvision", "POTION");

        for (String id : defaultSlots.keySet()) {
            String cfgPath = "items." + id;
            boolean enabled = itemsCfg.getBoolean(cfgPath + ".enabled", true);
            if (!enabled) continue;

            int slot = itemsCfg.getInt(cfgPath + ".slot", defaultSlots.get(id));
            String matName = itemsCfg.getString(cfgPath + ".material", defaultMaterials.get(id));
            String name = itemsCfg.getString(cfgPath + ".name", "<white>" + id);
            java.util.List<String> lore = itemsCfg.getStringList(cfgPath + ".lore");

            Material mat = VersionUtils.getMaterial(matName, matName);
            ItemStack item = createItem(mat, name, lore, id);
            staffItems.put(id, item);
            itemSlots.put(id, slot);
        }
    }

    private ItemStack createItem(Material material, String name, java.util.List<String> lore, String itemId) {
        ItemStack item = new ItemStack(material);
        org.bukkit.inventory.meta.ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(ColorUtils.translate(name));
            java.util.List<String> coloredLore = new ArrayList<>();
            if (lore != null) {
                for (String line : lore) {
                    coloredLore.add(ColorUtils.translate(line));
                }
            }
            meta.setLore(coloredLore);

            // NBT tag: mark as staff item
            org.bukkit.NamespacedKey key = new org.bukkit.NamespacedKey(plugin, "staff_item");
            meta.getPersistentDataContainer().set(key, org.bukkit.persistence.PersistentDataType.BYTE, (byte) 1);

            // NBT tag: store item id for identification
            if (itemId != null) {
                org.bukkit.NamespacedKey idKey = new org.bukkit.NamespacedKey(plugin, "staff_item_id");
                meta.getPersistentDataContainer().set(idKey, org.bukkit.persistence.PersistentDataType.STRING, itemId);
            }

            item.setItemMeta(meta);
        }
        return item;
    }
    
    public void reload() {
        initItems(plugin.getConfigManager());
        StaffGate bridge = gate();
        if (bridge != null) {
            // The core reads its rules from config.yml, so a reload has to reach it too.
            bridge.configure();
            pushModeConfig();
            pushAlertConfig();
        }
    }

    /**
     * Pushes the staff-mode rules the core cannot read by itself.
     *
     * <p>{@code config.yml} and {@code items.yml} keep their current shape: this is the only place
     * that turns them into the wire form, and the core keeps its conservative defaults until it
     * arrives.</p>
     *
     * <p>The build, damage and chest switches default to {@code false} on purpose. A stock
     * {@code config.yml} never defined those keys, so the previous build read {@code false} for all
     * of them and blocked the actions; defaulting to {@code true} here would silently unlock every
     * server on upgrade.</p>
     */
    public void pushModeConfig() {
        StaffGate bridge = gate();
        if (bridge == null) {
            return;
        }

        FileConfiguration config = plugin.getConfigManager().getConfig("config");
        List<String> allowed = config.getStringList("features.command-whitelist.allowed-commands");

        bridge.dispatch(StaffEnvelopes.modeConfig(new StaffEnvelopes.ModeSettings(
                config.getBoolean("features.staff-mode.can-break-blocks", false),
                config.getBoolean("features.staff-mode.can-damage-entities", false),
                config.getBoolean("features.staff-mode.can-open-chests", false),
                config.getBoolean("features.staff-mode.silent-chest-opening", false),
                config.getBoolean("features.staff-mode.auto-spectator", false),
                config.getBoolean("features.staff-mode.auto-nightvision", true),
                config.getBoolean("features.staff-mode.restore-on-rejoin", true),
                config.getBoolean("features.command-whitelist.enabled", true),
                config.getBoolean("features.staff-mode.change-to-creative", true),
                config.getBoolean("features.vanish.persist-on-staff-disable", true),
                config.getBoolean("features.vanish.auto-enable-on-staff-disable", false),
                String.join(",", allowed),
                loadout())));
    }

    /**
     * The game mode staff mode should apply, or {@code null} when the server asked for none.
     *
     * <p>{@code auto-spectator} wins over {@code change-to-creative}, which is the same precedence
     * the core uses. Reading it here as well keeps the Java guard and the core from disagreeing
     * after a reload.</p>
     */
    public GameMode staffGameMode() {
        FileConfiguration config = plugin.getConfigManager().getConfig("config");
        if (config.getBoolean("features.staff-mode.auto-spectator", false)) {
            return GameMode.SPECTATOR;
        }
        if (config.getBoolean("features.staff-mode.change-to-creative", true)) {
            return GameMode.CREATIVE;
        }
        return null;
    }

    /**
     * Re-asserts the configured staff state outside a mode change.
     *
     * <p>Several things can undo what the core applied: a respawn, a world switch handled by an
     * inventory plugin, a protection plugin that reverts a game mode it did not expect, or another
     * staff plugin forcing survival. This method is the single place that puts the configured state
     * back, and it only acts while the player is actually on duty.</p>
     */
    public void enforceStaffState(Player player) {
        if (player == null || !player.isOnline() || !isInStaffMode(player)) {
            return;
        }
        FileConfiguration config = plugin.getConfigManager().getConfig("config");
        if (!config.getBoolean("features.staff-mode.enforce-state", true)) {
            return;
        }

        GameMode expected = staffGameMode();
        if (expected != null && player.getGameMode() != expected) {
            player.setGameMode(expected);
        }
        if (player.getGameMode() == GameMode.CREATIVE || player.getGameMode() == GameMode.SPECTATOR) {
            player.setAllowFlight(true);
        }
        if (config.getBoolean("features.staff-mode.auto-nightvision", true)
                && !player.hasPotionEffect(PotionEffectType.NIGHT_VISION)) {
            player.addPotionEffect(new PotionEffect(
                    PotionEffectType.NIGHT_VISION, Integer.MAX_VALUE, 0, false, false));
        }
    }

    /** The loadout in {@code id:slot} form, in {@code items.yml} order. */
    public List<String> loadout() {
        List<String> entries = new ArrayList<>(staffItems.size());
        for (String id : staffItems.keySet()) {
            entries.add(id + ":" + itemSlots.getOrDefault(id, 0));
        }
        return entries;
    }

    /** The template for one staff item, or {@code null} when {@code items.yml} disabled it. */
    public ItemStack staffItem(String id) {
        return id == null ? null : staffItems.get(id);
    }

    // -------------------------------------------------------------------------------------------
    // Alerts
    // -------------------------------------------------------------------------------------------

    /**
     * One watched block, forwarded to the core.
     *
     * <p>This method counts nothing: the window, the threshold and the anti-spam rule all live in
     * {@code alerts.rs}. Java ships the sample and applies whatever comes back.</p>
     */
    public void sampleMining(Player player, String material) {
        if (player == null || material == null || material.isEmpty()) {
            return;
        }
        dispatch(StaffEnvelopes.alertMining(player.getUniqueId(), flags(player),
                System.currentTimeMillis(), material, player.getName()));
    }

    /** One TPS sample. The core decides whether it is low enough to mention. */
    public void sampleTps(double tps) {
        dispatch(StaffEnvelopes.alertTps(System.currentTimeMillis(), tps));
    }

    /**
     * Pushes the alert rules, which only the satellite can read out of {@code config.yml}.
     *
     * <p>{@code features.tps-alerts} and {@code features.alerts.lag} both existed and the previous
     * build alerted from each one, so a server with both enabled received two alerts per interval.
     * They are merged here: the stricter threshold wins and one interval drives the dedupe. The
     * configuration keys themselves are untouched.</p>
     */
    public void pushAlertConfig() {
        StaffGate bridge = gate();
        if (bridge == null) {
            return;
        }

        FileConfiguration config = plugin.getConfigManager().getConfig("config");
        boolean primary = config.getBoolean("features.tps-alerts.enabled", false);
        boolean secondary = config.getBoolean("features.alerts.lag.enabled", false);

        // Each block keeps its own threshold; when both are on the stricter one wins, which is
        // what the two old code paths effectively did.
        double threshold = primary
                ? config.getDouble("features.tps-alerts.threshold", 18.0D)
                : config.getDouble("features.alerts.lag.min-tps", 18.0D);
        if (primary && secondary) {
            threshold = Math.min(threshold, config.getDouble("features.alerts.lag.min-tps", 18.0D));
        }
        int intervalSeconds = primary
                ? config.getInt("features.tps-alerts.check-interval", 60)
                : config.getInt("features.alerts.lag.check-interval", 300);
        // The lag block only ever spoke to staff, so that is its audience by default.
        boolean alertStaff = !primary || config.getBoolean("features.tps-alerts.alert-staff", true);

        bridge.dispatch(StaffEnvelopes.alertConfig(new StaffEnvelopes.AlertSettings(
                config.getBoolean("features.mining-alerts.enabled", true),
                config.getInt("features.mining-alerts.threshold", 15),
                config.getInt("features.mining-alerts.check-interval", 60) * 1000,
                config.getBoolean("features.mining-alerts.alert-staff", true),
                config.getBoolean("network.proxy-mode", false),
                primary || secondary,
                (int) Math.round(threshold * 100.0D),
                intervalSeconds * 1000,
                alertStaff,
                "craftersstaff.alerts.view",
                "craftersstaff.use",
                config.getStringList("features.mining-alerts.watched-blocks"))));
    }

    public boolean isInStaffMode(Player player) {
        return local().isInStaffMode(player.getUniqueId());
    }

    public boolean isStaffItem(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return false;
        org.bukkit.NamespacedKey key = new org.bukkit.NamespacedKey(plugin, "staff_item");
        return item.getItemMeta().getPersistentDataContainer().has(key, org.bukkit.persistence.PersistentDataType.BYTE);
    }

    public String getStaffItemId(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return null;
        org.bukkit.NamespacedKey idKey = new org.bukkit.NamespacedKey(plugin, "staff_item_id");
        return item.getItemMeta().getPersistentDataContainer().getOrDefault(idKey, org.bukkit.persistence.PersistentDataType.STRING, null);
    }

    /**
     * Puts the player on duty.
     *
     * <p>The event stays here because another plugin may veto it, and a veto has to happen before
     * the core is told anything. Everything else - the snapshot of the real inventory, the loadout,
     * the game mode, flight, night vision, vanish, the message and the state bit - comes back as
     * effects the actuator applies in order.</p>
     */
    public void enableStaffMode(Player player) {
        if (isInStaffMode(player)) {
            return;
        }

        StaffModeChangeEvent event = new StaffModeChangeEvent(player, true);
        org.bukkit.Bukkit.getPluginManager().callEvent(event);
        if (event.isCancelled()) {
            return;
        }

        dispatch(StaffEnvelopes.modeSet(player.getUniqueId(), flags(player), true, false,
                System.currentTimeMillis(), player.getName()));
        VersionUtils.sendActionBar(player, "§aStaff Mode: ON");

        // The effects are applied synchronously, but another plugin listening on MONITOR can still
        // cancel or revert the game mode switch during this same tick. One check on the next tick
        // catches that case without polling for the rest of the session.
        org.bukkit.Bukkit.getScheduler().runTask(plugin, () -> enforceStaffState(player));
    }

    /** Takes the player off duty. The core restores the snapshot and decides about vanish. */
    public void disableStaffMode(Player player) {
        if (!isInStaffMode(player)) {
            return;
        }

        StaffModeChangeEvent event = new StaffModeChangeEvent(player, false);
        org.bukkit.Bukkit.getPluginManager().callEvent(event);
        if (event.isCancelled()) {
            return;
        }

        dispatch(StaffEnvelopes.modeSet(player.getUniqueId(), flags(player), false, false,
                System.currentTimeMillis(), player.getName()));
    }

    /**
     * Re-applies the loadout the core assigned, for the paths that rebuild an inventory outside a
     * mode change (a Multiverse world switch, for instance).
     *
     * <p>It asks for {@code MODE_RESTORE} instead of iterating a local map: which items a member
     * carries is the core's record, and a reload may have changed {@code items.yml} since.</p>
     */
    public void giveStaffItems(Player player) {
        if (!isInStaffMode(player)) {
            return;
        }
        dispatch(StaffEnvelopes.modeRestore(
                player.getUniqueId(), flags(player), true, player.getName()));
    }

    /**
     * Records the state the database remembered, without touching the inventory.
     *
     * <p>Used by the hydration path: the player joins with their real inventory, so snapshotting
     * here would overwrite a perfectly good snapshot with the one about to be replaced.</p>
     */
    public void setStaffMode(Player player, boolean enabled) {
        dispatch(StaffEnvelopes.modeAdopt(
                player.getUniqueId(), enabled, System.currentTimeMillis(), player.getName()));
    }

    public boolean isStaffChat(Player player) {
        return local().inStaffChat(player.getUniqueId());
    }

    public void setStaffChat(Player player, boolean enabled) {
        dispatch(StaffEnvelopes.setStaffChat(
                player.getUniqueId(), flags(player), enabled, player.getName()));
    }

    public void toggleStaffChat(Player player) {
        dispatch(StaffEnvelopes.toggleStaffChat(
                player.getUniqueId(), flags(player), player.getName()));
    }

    /**
     * Sends a staff-chat line straight away, without requiring staff-chat mode to be on.
     *
     * <p>The core renders and broadcasts it; the proxy relay happens in the broadcast handler,
     * which is also where a message typed while in staff-chat mode ends up.</p>
     */
    public void sendStaffChatMessage(Player player, String message) {
        dispatch(StaffEnvelopes.staffChatMessage(
                player.getUniqueId(), flags(player), message, player.getName()));
    }

    public void relayStaffChat(String playerName, String message, String originServer) {
        String format = plugin.getConfigManager().getMessage("staff-chat.format");
        String finalMessage = format
                .replace("%player_name%", playerName)
                .replace("%craftersstaff_rank_prefix%", "")
                .replace("%craftersstaff_prefix%", plugin.getConfigManager().getConfig("config").getString("settings.prefix", ""))
                .replace("%craftersstaff_message%", message)
                .replace("&", "\u00a7");

        if (originServer != null && !originServer.isEmpty()) {
            finalMessage = "[" + originServer + "] " + finalMessage;
        }

        plugin.broadcastStaffMessage("craftersstaff.chat", finalMessage, true);
    }

    public boolean isVanished(Player player) {
        return local().isVanished(player.getUniqueId());
    }

    public void setVanished(Player player, boolean enabled) {
        setVanished(player, enabled, false);
    }

    public void setVanished(Player player, boolean enabled, boolean silent) {
        com.craftersstaff.api.events.StaffVanishEvent event =
                new com.craftersstaff.api.events.StaffVanishEvent(player, enabled);
        org.bukkit.Bukkit.getPluginManager().callEvent(event);

        dispatch(StaffEnvelopes.setVanish(
                player.getUniqueId(), flags(player), enabled, silent, player.getName()));
    }

    public boolean isFrozen(Player player) {
        return local().isFrozen(player.getUniqueId());
    }

    public UUID getFreezer(Player player) {
        return local().freezerOf(player.getUniqueId());
    }

    public void setFrozen(Player player, boolean enabled) {
        setFrozen(player, enabled, null);
    }

    public void setFrozen(Player player, boolean enabled, String staffName) {
        Player staff = staffName != null ? org.bukkit.Bukkit.getPlayer(staffName) : null;
        // The subject of the envelope is the victim, so the bypass bit has to be theirs.
        dispatch(StaffEnvelopes.setFreeze(
                player.getUniqueId(),
                flags(player),
                enabled,
                staff == null ? null : staff.getUniqueId(),
                staffName == null ? "" : staffName,
                player.getName()));
    }

    public void startFreezeTask(Player player) {
        startFreezeTask(player, "");
    }

    public void startFreezeTask(Player player, String staffName) {
        stopFreezeTask(player); // Cancel existing if any
        
        FileConfiguration config = plugin.getConfigManager().getConfig("config");
        boolean alertsEnabled = config.getBoolean("features.freeze.repetitive-alerts.enabled", true);
        if (!alertsEnabled) return;
        
        int intervalSeconds = config.getInt("features.freeze.repetitive-alerts.interval", 10);
        int maxCount = config.getInt("features.freeze.repetitive-alerts.max-count", 0);
        long ticks = intervalSeconds * 20L;
        
        freezeAlertCounts.put(player.getUniqueId(), 0);
        
        int taskId = org.bukkit.Bukkit.getScheduler().scheduleSyncRepeatingTask(plugin, () -> {
            if (!player.isOnline() || !isFrozen(player)) {
                stopFreezeTask(player);
                return;
            }
            
            int count = freezeAlertCounts.getOrDefault(player.getUniqueId(), 0);
            if (maxCount > 0 && count >= maxCount) {
                stopFreezeTask(player);
                return;
            }
            
            // Send periodic alert
            java.util.List<String> periodicMsg = plugin.getConfigManager().getMessageList("freeze.periodic-alert");
            if (periodicMsg != null && !periodicMsg.isEmpty()) {
                for (String line : periodicMsg) {
                    player.sendMessage(ColorUtils.translate(line));
                }
            } else {
                // Fallback to original
                java.util.List<String> frozenMsg = plugin.getConfigManager().getMessageList("freeze.target-frozen");
                for (String line : frozenMsg) {
                    player.sendMessage(ColorUtils.translate(line));
                }
            }
            
            freezeAlertCounts.put(player.getUniqueId(), count + 1);
            
        }, ticks, ticks);
        
        freezeTasks.put(player.getUniqueId(), taskId);
    }

    public void stopFreezeTask(Player player) {
        if (freezeTasks.containsKey(player.getUniqueId())) {
            org.bukkit.Bukkit.getScheduler().cancelTask(freezeTasks.get(player.getUniqueId()));
            freezeTasks.remove(player.getUniqueId());
        }
        freezeAlertCounts.remove(player.getUniqueId());
    }

    /** Snapshot of the members on duty, as published by the core. */
    public Set<UUID> getStaffMode() {
        return local().inStaffMode();
    }
    
    public UUID getStaffChatTarget(Player staff) {
        return local().chatTargetOf(staff.getUniqueId());
    }

    /** Drops the staff member's binding to a frozen player. The core keeps the books. */
    public void removeStaffChatTarget(Player staff) {
        dispatch(StaffEnvelopes.clearChatTarget(staff.getUniqueId(), flags(staff)));
    }

    public Set<UUID> getVanished() {
        return local().vanished();
    }

    public Set<UUID> getFrozen() {
        return local().frozen();
    }

    /** Stops the local notice; the core releases the freeze itself when the player quits. */
    public void removeFrozenPlayer(Player player) {
        stopFreezeTask(player);
    }

    public void loadPlayer(UUID uuid) {
        RecordsClient client = plugin.getRecords();
        if (client == null) {
            return;
        }
        // Same three flags the JDBC path applied, read back from the store the core owns.
        client.loadState(uuid).thenAccept(state -> {
            if (!state.found()) {
                return;
            }
            org.bukkit.Bukkit.getScheduler().runTask(plugin, () -> {
                Player player = org.bukkit.Bukkit.getPlayer(uuid);
                if (player == null || !player.isOnline()) {
                    return;
                }
                if (state.staff()) setStaffMode(player, true);
                if (state.vanish()) setVanished(player, true, true);
                if (state.freeze()) setFrozen(player, true);
            });
        }).exceptionally(failure -> {
            ConsoleUtil.warn(plugin, "Could not read the saved state of " + uuid
                    + ", the player starts clean: " + failure.getMessage());
            return null;
        });
    }

    /** The server name stored alongside the state, resolved the way the JDBC path did. */
    private String serverName() {
        return plugin.getConfigManager().getConfig("config")
                .getString("settings.server-name", org.bukkit.Bukkit.getServer().getName());
    }

    private void persist(UUID uuid, boolean staff, boolean vanish, boolean freeze, String server) {
        RecordsClient client = plugin.getRecords();
        if (client == null) {
            return;
        }
        client.saveState(uuid, staff, vanish, freeze, server == null ? "" : server)
                .exceptionally(failure -> {
                    ConsoleUtil.warn(plugin, "Could not save the state of " + uuid
                            + ", it will be rebuilt from the next session: " + failure.getMessage());
                    return null;
                });
    }

    /**
     * Releases everything this plugin still keeps in memory for a player who disconnected.
     *
     * <p>Vanish, freeze, staff chat and staff mode are not decisions taken here: the core dropped
     * them when the quit path sent its envelopes. What is left is the recurring freeze notice and
     * the read cache.</p>
     */
    public void cleanup(UUID uuid) {
        Integer freezeTask = freezeTasks.remove(uuid);
        if (freezeTask != null) {
            org.bukkit.Bukkit.getScheduler().cancelTask(freezeTask);
        }
        freezeAlertCounts.remove(uuid);

        watching.remove(uuid);
        watching.values().removeIf(target -> target.equals(uuid));

        // Never keep a stale entry in the read cache for a player who is gone.
        plugin.getLocalState().forget(uuid);
    }

    public void restoreStaffMode(Player player) {
        restoreStaffMode(player, true);
    }

    /**
     * Re-applies the loadout to a session that already exists, without snapshotting or messaging.
     *
     * <p>This is the rejoin path: the real inventory is already parked in its file, so saving again
     * would replace it with the staff gear the player logged out in.</p>
     */
    public void restoreStaffMode(Player player, boolean silent) {
        if (!isInStaffMode(player)) {
            return;
        }
        dispatch(StaffEnvelopes.modeRestore(
                player.getUniqueId(), flags(player), silent, player.getName()));
    }

    public void applyRemoteStaffState(Player player, boolean remoteStaffMode, boolean remoteVanish, boolean remoteFreeze, String sourceServer) {
        UUID uuid = player.getUniqueId();

        if (remoteStaffMode) {
            if (isInStaffMode(player)) {
                giveStaffItems(player);
            } else {
                // The inventory this server sees is the real one, so it has to be parked before the
                // loadout replaces it: entering is what lets the exit restore it.
                enableStaffMode(player);
            }
        } else if (isInStaffMode(player)) {
            disableStaffMode(player);
        } else {
            setStaffMode(player, false);
        }

        if (remoteVanish) {
            if (isVanished(player)) {
                refreshVanish(player, true);
            } else {
                setVanished(player, true, true);
            }
        } else if (isVanished(player)) {
            setVanished(player, false, true);
        }

        if (remoteFreeze) {
            if (!isFrozen(player)) {
                setFrozen(player, true);
            }
        } else if (isFrozen(player)) {
            setFrozen(player, false);
        }

        persist(uuid, remoteStaffMode, remoteVanish, remoteFreeze, sourceServer);
    }
    
    public void refreshVanish(Player player) {
        refreshVanish(player, true);
    }

    public void refreshVanish(Player player, boolean silent) {
        if (!isVanished(player)) return;

        // RESTORE re-publishes state and visibility without replaying the "you are vanished"
        // feedback, which is exactly what a re-sync after a rejoin needs.
        dispatch(StaffEnvelopes.restore(
                player.getUniqueId(), flags(player), true, player.getName()));
        if (!silent) {
            player.sendMessage(plugin.getConfigManager().getMessage("vanish.enabled"));
        }
    }

    public String getStaffModeDuration(Player player) {
        long startTime = local().staffModeSince(player.getUniqueId());
        if (startTime <= 0L) return "0s";
        long durationMillis = System.currentTimeMillis() - startTime;
        long seconds = durationMillis / 1000;
        long minutes = seconds / 60;
        long hours = minutes / 60;
        
        if (hours > 0) return String.format("%dh %dm %ds", hours, minutes % 60, seconds % 60);
        if (minutes > 0) return String.format("%dm %ds", minutes, seconds % 60);
        return seconds + "s";
    }

    public void savePlayer(UUID uuid) {
        persist(uuid, local().isInStaffMode(uuid), local().isVanished(uuid), local().isFrozen(uuid),
                serverName());
    }

    public void savePlayerAsync(UUID uuid) {
        // The client is asynchronous already, so both entry points share one implementation.
        persist(uuid, local().isInStaffMode(uuid), local().isVanished(uuid), local().isFrozen(uuid),
                serverName());
    }

    public void saveAll() {
        // Save all online players data
        for (Player player : plugin.getServer().getOnlinePlayers()) {
            savePlayer(player.getUniqueId());
        }
    }
}
