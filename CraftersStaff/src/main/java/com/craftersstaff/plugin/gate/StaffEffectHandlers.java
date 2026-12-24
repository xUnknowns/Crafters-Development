package com.craftersstaff.plugin.gate;

import com.craftersgate.api.actuator.GateEffectContext;
import com.craftersgate.api.actuator.GateEffectHandler;
import com.craftersgate.api.wire.GateArg;
import com.craftersgate.api.wire.GateEffect;
import com.craftersgate.api.wire.GateWire;
import com.craftersstaff.api.events.PlayerFreezeEvent;
import com.craftersstaff.api.events.PlayerUnfreezeEvent;
import com.craftersstaff.plugin.CraftersStaffPlugin;
import com.craftersstaff.plugin.managers.ConfigManager;
import com.craftersstaff.plugin.managers.StaffInventorySnapshot;
import com.craftersstaff.plugin.utils.ConsoleUtil;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Every effect the Staff domain understands.
 *
 * <p>These handlers are the Java half of the contract: the core says <em>hide this player</em>,
 * <em>lock this one</em> or <em>broadcast this line</em>, and the handlers below turn that into
 * Bukkit calls, using CraftersStaff's own {@code messages.yml} and {@code config.yml}. Neither file
 * changes, and the core never learns that they exist.</p>
 */
public final class StaffEffectHandlers {

    private StaffEffectHandlers() {
        throw new AssertionError("No instances.");
    }

    /** Registers the whole domain. Called once, from {@code onEnable}. */
    public static void registerAll(StaffActuator actuator, CraftersStaffPlugin plugin, ConfigManager config) {
        actuator.register(new Message(plugin, config, GateWire.StaffEffect.MESSAGE));
        actuator.register(new Message(plugin, config, GateWire.StaffEffect.MESSAGE_TO));
        actuator.register(new Vanish(plugin, GateWire.StaffEffect.VANISH_HIDE));
        actuator.register(new Vanish(plugin, GateWire.StaffEffect.VANISH_SHOW));
        actuator.register(new Vanish(plugin, GateWire.StaffEffect.VANISH_SYNC_ON_JOIN));
        actuator.register(new FreezeLock(plugin, config));
        actuator.register(new FreezeUnlock(plugin, config));
        actuator.register(new FreezeChat(config));
        actuator.register(new StaffChatBroadcast(plugin, config));
        actuator.register(new State(plugin));
        actuator.register(new ConsoleCommand(plugin));
        actuator.register(new ModeSnapshot(plugin));
        actuator.register(new ModeRecover(plugin));
        actuator.register(new ModeEnter(plugin));
        actuator.register(new ModeExit(plugin));
        actuator.register(new Alert(plugin));
    }

    // ---------------------------------------------------------------------------------------
    // Messages
    // ---------------------------------------------------------------------------------------

    /**
     * Renders a message key from {@code messages.yml} and sends it.
     *
     * <p>{@code args = [recipient, key, target, staff, body]}. An empty recipient means "the subject
     * of the envelope"; the all-zero UUID means the console, which is how a freeze issued from the
     * console still gets its feedback.</p>
     */
    private static final class Message implements GateEffectHandler {

        private final CraftersStaffPlugin plugin;
        private final ConfigManager config;
        private final int kind;

        private Message(CraftersStaffPlugin plugin, ConfigManager config, int kind) {
            this.plugin = plugin;
            this.config = config;
            this.kind = kind;
        }

        @Override
        public int kind() {
            return kind;
        }

        @Override
        public void apply(GateEffectContext context) {
            GateEffect effect = context.effect();
            CommandSender receiver = recipient(text(effect, 0), context);
            if (receiver == null) {
                return;
            }
            send(config, plugin, receiver, text(effect, 1), text(effect, 2), text(effect, 3), text(effect, 4));
        }
    }

    // ---------------------------------------------------------------------------------------
    // Vanish
    // ---------------------------------------------------------------------------------------

    private static final class Vanish implements GateEffectHandler {

        private final CraftersStaffPlugin plugin;
        private final int kind;

        private Vanish(CraftersStaffPlugin plugin, int kind) {
            this.plugin = plugin;
            this.kind = kind;
        }

        @Override
        public int kind() {
            return kind;
        }

        @Override
        public void apply(GateEffectContext context) {
            Player subject = context.player();
            if (subject == null) {
                return;
            }

            if (kind == GateWire.StaffEffect.VANISH_HIDE) {
                hideFromEveryone(plugin, subject);
            } else if (kind == GateWire.StaffEffect.VANISH_SHOW) {
                for (Player online : Bukkit.getOnlinePlayers()) {
                    online.showPlayer(plugin, subject);
                }
            } else {
                hideVanishedFrom(plugin, subject);
            }
        }
    }

    /**
     * Same rule the previous build applied: a player with {@code vanish.total} hides from everyone,
     * and a regular player hides only from observers without {@code vanish.view}.
     */
    private static void hideFromEveryone(CraftersStaffPlugin plugin, Player vanished) {
        boolean total = vanished.hasPermission("craftersstaff.vanish.total");
        for (Player observer : Bukkit.getOnlinePlayers()) {
            if (observer.equals(vanished)) {
                continue;
            }
            if (total || !observer.hasPermission("craftersstaff.vanish.view")) {
                observer.hidePlayer(plugin, vanished);
            }
        }
    }

    /** A player just joined: hide every already vanished player from them. */
    private static void hideVanishedFrom(CraftersStaffPlugin plugin, Player joiner) {
        boolean canSee = joiner.hasPermission("craftersstaff.vanish.view");
        for (UUID id : plugin.getLocalState().vanished()) {
            Player vanished = Bukkit.getPlayer(id);
            if (vanished == null || vanished.equals(joiner)) {
                continue;
            }
            boolean total = vanished.hasPermission("craftersstaff.vanish.total");
            if (total || !canSee) {
                joiner.hidePlayer(plugin, vanished);
            }
        }
    }

    // ---------------------------------------------------------------------------------------
    // Freeze
    // ---------------------------------------------------------------------------------------

    private static final class FreezeLock implements GateEffectHandler {

        private final CraftersStaffPlugin plugin;
        private final ConfigManager config;

        private FreezeLock(CraftersStaffPlugin plugin, ConfigManager config) {
            this.plugin = plugin;
            this.config = config;
        }

        @Override
        public int kind() {
            return GateWire.StaffEffect.FREEZE_LOCK;
        }

        @Override
        public void apply(GateEffectContext context) {
            Player target = context.player();
            if (target == null) {
                return;
            }

            GameMode mode = target.getGameMode();
            if (mode != GameMode.CREATIVE && mode != GameMode.SPECTATOR) {
                target.setFlying(false);
                target.setAllowFlight(false);
            }

            for (String line : config.getMessageList("freeze.target-frozen")) {
                target.sendMessage(line);
            }

            String staffName = text(context.effect(), 0);
            Player staff = staffName.isBlank() ? null : Bukkit.getPlayerExact(staffName);
            Bukkit.getPluginManager().callEvent(new PlayerFreezeEvent(target, staff));

            plugin.getStaffManager().startFreezeTask(target);
        }
    }

    private static final class FreezeUnlock implements GateEffectHandler {

        private final CraftersStaffPlugin plugin;
        private final ConfigManager config;

        private FreezeUnlock(CraftersStaffPlugin plugin, ConfigManager config) {
            this.plugin = plugin;
            this.config = config;
        }

        @Override
        public int kind() {
            return GateWire.StaffEffect.FREEZE_UNLOCK;
        }

        @Override
        public void apply(GateEffectContext context) {
            Player target = context.player();
            if (target == null) {
                return;
            }

            plugin.getStaffManager().stopFreezeTask(target);

            String staffName = text(context.effect(), 0);
            Player staff = staffName.isBlank() ? null : Bukkit.getPlayerExact(staffName);
            Bukkit.getPluginManager().callEvent(new PlayerUnfreezeEvent(target, staff));

            target.sendMessage(config.getMessage("freeze.target-unfrozen")
                    .replace("%craftersstaff_staff%", staffName.isBlank() ? "Staff" : staffName));
        }
    }

    // ---------------------------------------------------------------------------------------
    // Chats
    // ---------------------------------------------------------------------------------------

    /**
     * {@code args = [speaker, message, other, mode]}.
     *
     * <p>{@code to_freezer} is the frozen player writing: only the staff member reads it, and an
     * unreachable staff member means the frozen player gets {@code freeze.staff-offline}.
     * {@code to_both} is the staff member writing: both sides read the same line.</p>
     */
    private static final class FreezeChat implements GateEffectHandler {

        private final ConfigManager config;

        private FreezeChat(ConfigManager config) {
            this.config = config;
        }

        @Override
        public int kind() {
            return GateWire.StaffEffect.FREEZE_CHAT_ROUTE;
        }

        @Override
        public void apply(GateEffectContext context) {
            GateEffect effect = context.effect();
            String speakerName = text(effect, 0);
            String message = text(effect, 1);
            String mode = text(effect, 3);

            Player speaker = context.player();
            Player other = playerOf(text(effect, 2));

            String line = config.getMessage("freeze.chat-format")
                    .replace("%player_name%", speakerName)
                    .replace("%craftersstaff_staff%", speakerName)
                    .replace("%craftersstaff_message%", message);

            if ("to_freezer".equals(mode)) {
                if (other == null) {
                    if (speaker != null) {
                        speaker.sendMessage(config.getMessage("freeze.staff-offline"));
                    }
                    return;
                }
                other.sendMessage(line);
                return;
            }

            if (speaker != null) {
                speaker.sendMessage(line);
            }
            if (other != null) {
                other.sendMessage(line);
            }
        }
    }

    private static final class StaffChatBroadcast implements GateEffectHandler {

        private final CraftersStaffPlugin plugin;
        private final ConfigManager config;

        private StaffChatBroadcast(CraftersStaffPlugin plugin, ConfigManager config) {
            this.plugin = plugin;
            this.config = config;
        }

        @Override
        public int kind() {
            return GateWire.StaffEffect.STAFF_CHAT_BROADCAST;
        }

        @Override
        public void apply(GateEffectContext context) {
            String message = text(context.effect(), 0);
            String name = text(context.effect(), 1);
            Player speaker = context.player();

            String rank = speaker == null ? "" : plugin.getDependencyManager().getPrefix(speaker);
            String line = config.getMessage("staff-chat.format")
                    .replace("%player_name%", name)
                    .replace("%craftersstaff_rank_prefix%", rank)
                    .replace("%craftersstaff_prefix%",
                            config.getConfig("config").getString("settings.prefix", ""))
                    .replace("%craftersstaff_message%", message)
                    .replace("&", "\u00a7");

            plugin.broadcastStaffMessage("craftersstaff.chat", line, true);

            // The proxy relay is transport, not policy: it belongs here so that a line typed with
            // /staffchat and one typed while staff-chat mode is on take the exact same path.
            if (speaker != null && plugin.getStaffNetworkMessageListener() != null) {
                plugin.getStaffNetworkMessageListener().sendStaffChat(speaker, message);
            }

            if (config.getConfig("config").getBoolean("features.staff-chat.log-to-console", true)) {
                ConsoleUtil.info(plugin, "Staff chat | " + name + ": " + message);
            }
        }
    }

    // ---------------------------------------------------------------------------------------
    // Staff mode lifecycle
    // ---------------------------------------------------------------------------------------

    /**
     * Writes the real inventory, the armour and the experience to the snapshot file.
     *
     * <p>The core sends this <em>before</em> {@code MODE_ENTER} clears anything, so the stacks are
     * still the player's own when this runs.</p>
     */
    private static final class ModeSnapshot implements GateEffectHandler {

        private final CraftersStaffPlugin plugin;

        private ModeSnapshot(CraftersStaffPlugin plugin) {
            this.plugin = plugin;
        }

        @Override
        public int kind() {
            return GateWire.StaffEffect.MODE_SNAPSHOT;
        }

        @Override
        public void apply(GateEffectContext context) {
            Player player = context.player();
            if (player == null) {
                return;
            }
            try {
                StaffInventorySnapshot.save(plugin.getDataFolder(), player.getUniqueId(),
                        StaffInventorySnapshot.Payload.of(player));
            } catch (IOException failure) {
                ConsoleUtil.error(plugin, "Could not save the inventory of " + player.getName()
                        + ", so leaving staff mode will keep whatever the player holds: " + failure.getMessage());
            }
        }
    }

    /**
     * Restores and discards a snapshot left behind by a session that never exited.
     *
     * <p>The core sends this first, before saving a new one: a crash holds the <em>real</em>
     * inventory, and saving on top of it would lose the player's items for good.</p>
     */
    private static final class ModeRecover implements GateEffectHandler {

        private final CraftersStaffPlugin plugin;

        private ModeRecover(CraftersStaffPlugin plugin) {
            this.plugin = plugin;
        }

        @Override
        public int kind() {
            return GateWire.StaffEffect.MODE_RECOVER;
        }

        @Override
        public void apply(GateEffectContext context) {
            Player player = context.player();
            if (player == null) {
                return;
            }
            StaffInventorySnapshot.Payload leftover =
                    StaffInventorySnapshot.load(plugin.getDataFolder(), player.getUniqueId());
            if (leftover == null) {
                return;
            }
            StaffInventorySnapshot.restore(player, leftover);
            StaffInventorySnapshot.delete(plugin.getDataFolder(), player.getUniqueId());
            ConsoleUtil.info(plugin, "Recovered a staff-mode snapshot left behind by " + player.getName() + ".");
        }
    }

    /**
     * Applies the loadout the core assigned.
     *
     * <p>{@code args = [gamemode, flight, nightVision, name, id:slot, ...]}. The stacks themselves
     * never cross the bridge: {@code items.yml} is a Java resource and the core only speaks
     * {@code id:slot}, so the templates come from {@code StaffManager}.</p>
     */
    private static final class ModeEnter implements GateEffectHandler {

        private final CraftersStaffPlugin plugin;

        private ModeEnter(CraftersStaffPlugin plugin) {
            this.plugin = plugin;
        }

        @Override
        public int kind() {
            return GateWire.StaffEffect.MODE_ENTER;
        }

        @Override
        public void apply(GateEffectContext context) {
            Player player = context.player();
            if (player == null) {
                return;
            }
            GateEffect effect = context.effect();

            // Verify the player's current game mode first so players already in the target mode
            // (e.g. CREATIVE) only receive the staff loadout without a double game mode change.
            GameMode mode = gamemode(number(effect, 0));
            boolean switchedMode = mode != null && player.getGameMode() != mode;
            if (switchedMode) {
                applyGameMode(player, mode);
            }

            player.getInventory().clear();
            player.getInventory().setArmorContents(null);

            boolean flight = number(effect, 1) != 0;
            if (flight || player.getGameMode() == GameMode.CREATIVE || player.getGameMode() == GameMode.SPECTATOR) {
                if (!player.getAllowFlight()) {
                    player.setAllowFlight(true);
                }
            }
            if (number(effect, 2) != 0) {
                if (!player.hasPotionEffect(PotionEffectType.NIGHT_VISION)) {
                    player.addPotionEffect(new PotionEffect(
                            PotionEffectType.NIGHT_VISION, Integer.MAX_VALUE, 0, false, false));
                }
            } else {
                player.removePotionEffect(PotionEffectType.NIGHT_VISION);
            }

            var manager = plugin.getStaffManager();
            for (int index = 4; index < effect.args().size(); index++) {
                applyLoadoutEntry(player, manager, text(effect, index));
            }
            player.updateInventory();

            // A protection plugin may veto PlayerGameModeChangeEvent on this same tick, which leaves
            // the player on their previous mode. One retry on the next tick settles it.
            if (switchedMode) {
                Bukkit.getScheduler().runTask(plugin, () -> verifyGameMode(player, mode, flight));
            }
        }
    }

    /**
     * Puts the player's real inventory back and deletes the snapshot.
     *
     * <p>When the file is missing the inventory is <em>not</em> cleared: only the staff gear is
     * removed. The previous build cleared first and then found nothing to restore, which is how a
     * player could lose everything by leaving duty on a server that had no snapshot.</p>
     */
    private static final class ModeExit implements GateEffectHandler {

        private final CraftersStaffPlugin plugin;

        private ModeExit(CraftersStaffPlugin plugin) {
            this.plugin = plugin;
        }

        @Override
        public int kind() {
            return GateWire.StaffEffect.MODE_EXIT;
        }

        @Override
        public void apply(GateEffectContext context) {
            Player player = context.player();
            if (player == null) {
                return;
            }

            UUID subject = player.getUniqueId();
            boolean pinCreative = staysInCreative();
            plugin.getLocalState().markExitingStaffMode(subject);
            try {
                StaffInventorySnapshot.Payload payload = StaffInventorySnapshot.load(plugin.getDataFolder(), subject);
                if (payload == null) {
                    stripStaffItems(plugin, player);
                    ConsoleUtil.warn(plugin, "No inventory snapshot for " + player.getName()
                            + ", so only the staff loadout was removed.");
                } else {
                    StaffInventorySnapshot.restore(player, payload, !pinCreative);
                    StaffInventorySnapshot.delete(plugin.getDataFolder(), subject);
                }

                player.removePotionEffect(PotionEffectType.NIGHT_VISION);

                // Restoring the snapshot hands back the mode the member had before duty. Some teams
                // keep building after a session, so the exit mode can be pinned to creative instead.
                if (pinCreative) {
                    if (player.getGameMode() != GameMode.CREATIVE) {
                        applyGameMode(player, GameMode.CREATIVE);
                        // A protection plugin may veto the switch on this same tick, exactly as on entry.
                        Bukkit.getScheduler().runTask(plugin, () -> verifyGameMode(player, GameMode.CREATIVE, true));
                    } else if (!player.getAllowFlight()) {
                        player.setAllowFlight(true);
                    }
                }

                GameMode mode = player.getGameMode();
                if (mode != GameMode.CREATIVE && mode != GameMode.SPECTATOR && payload == null) {
                    player.setAllowFlight(false);
                    player.setFlying(false);
                }
                player.updateInventory();
            } finally {
                plugin.getLocalState().clearExitingStaffMode(subject);
            }
        }

        /** {@code features.staff-mode.stay-in-creative-on-exit}: pin creative after duty. */
        private boolean staysInCreative() {
            return plugin.getConfigManager().getConfig("config")
                    .getBoolean("features.staff-mode.stay-in-creative-on-exit", false);
        }
    }

    /** Puts one {@code id:slot} entry in place, ignoring anything malformed or disabled. */
    private static void applyLoadoutEntry(Player player, com.craftersstaff.plugin.managers.StaffManager manager,
                                          String entry) {
        int separator = entry.lastIndexOf(':');
        if (separator <= 0) {
            return;
        }
        int slot;
        try {
            slot = Integer.parseInt(entry.substring(separator + 1).trim());
        } catch (NumberFormatException malformed) {
            return;
        }
        ItemStack template = manager.staffItem(entry.substring(0, separator).trim());
        if (template == null || slot < 0 || slot >= player.getInventory().getSize()) {
            return;
        }
        player.getInventory().setItem(slot, template);
    }

    /**
     * Switches the game mode, keeping flight in sync.
     *
     * <p>Survival and adventure drop flight; creative and spectator keep it. Setting it here means
     * the mode and the flight flag never disagree, whatever the order of the effects.</p>
     */
    private static void applyGameMode(Player player, GameMode mode) {
        if (player.getGameMode() == mode) {
            return;
        }
        player.setGameMode(mode);
        if (mode == GameMode.CREATIVE || mode == GameMode.SPECTATOR) {
            player.setAllowFlight(true);
        }
    }

    /** Re-applies the mode once, when another plugin reverted the switch during the same tick. */
    private static void verifyGameMode(Player player, GameMode mode, boolean flight) {
        if (!player.isOnline() || player.getGameMode() == mode) {
            return;
        }
        player.setGameMode(mode);
        if (flight || mode == GameMode.CREATIVE || mode == GameMode.SPECTATOR) {
            player.setAllowFlight(true);
        }
    }

    /** Removes only what this plugin tagged as staff gear, leaving everything else untouched. */
    private static void stripStaffItems(CraftersStaffPlugin plugin, Player player) {
        ItemStack[] contents = player.getInventory().getContents();
        for (int slot = 0; slot < contents.length; slot++) {
            if (plugin.getStaffManager().isStaffItem(contents[slot])) {
                player.getInventory().setItem(slot, null);
            }
        }
    }

    /** Maps an ordinal sent by the core; {@code -1} means "leave the game mode alone". */
    private static GameMode gamemode(long ordinal) {
        GameMode[] values = GameMode.values();
        if (ordinal < 0 || ordinal >= values.length) {
            return null;
        }
        return values[(int) ordinal];
    }

    // ---------------------------------------------------------------------------------------
    // State and raw commands
    // ---------------------------------------------------------------------------------------

    /** Mirrors one state bit into {@link StaffLocalState} and persists it. */
    private static final class State implements GateEffectHandler {

        private final CraftersStaffPlugin plugin;

        private State(CraftersStaffPlugin plugin) {
            this.plugin = plugin;
        }

        @Override
        public int kind() {
            return GateWire.StaffEffect.STATE;
        }

        @Override
        public void apply(GateEffectContext context) {
            GateEffect effect = context.effect();
            int domain = (int) number(effect, 0);
            int value = (int) number(effect, 1);
            UUID subject = uuid(text(effect, 2));
            if (subject == null) {
                return;
            }

            plugin.getLocalState().apply(domain, value, subject, text(effect, 3));

            Player player = Bukkit.getPlayer(subject);
            if (player != null) {
                plugin.syncStaffState(player);
            }
        }
    }

    // ---------------------------------------------------------------------------------------
    // Alerts
    // ---------------------------------------------------------------------------------------

    /**
     * Renders one alert the core decided to raise.
     *
     * <p>{@code args = [kind, audience, permission, key, name, slot, value, ...]}. Nothing here
     * decides whether an alert was deserved: the core already weighed the threshold, the bypass
     * flag and the cooldown. This handler only unpacks the values and hands them over.</p>
     */
    private static final class Alert implements GateEffectHandler {

        private final CraftersStaffPlugin plugin;

        private Alert(CraftersStaffPlugin plugin) {
            this.plugin = plugin;
        }

        @Override
        public int kind() {
            return GateWire.StaffEffect.ALERT;
        }

        @Override
        public void apply(GateEffectContext context) {
            GateEffect effect = context.effect();

            Map<String, String> values = new LinkedHashMap<>();
            for (int index = 5; index + 1 < effect.args().size(); index += 2) {
                values.put(text(effect, index), text(effect, index + 1));
            }

            plugin.getAlertManager().deliver(
                    text(effect, 0), text(effect, 1), text(effect, 2), text(effect, 3), text(effect, 4),
                    context.player(), values);
        }
    }

    private static final class ConsoleCommand implements GateEffectHandler {

        private final CraftersStaffPlugin plugin;

        private ConsoleCommand(CraftersStaffPlugin plugin) {
            this.plugin = plugin;
        }

        @Override
        public int kind() {
            return GateWire.StaffEffect.RUN_CONSOLE_COMMAND;
        }

        @Override
        public void apply(GateEffectContext context) {
            String command = text(context.effect(), 0).trim();
            if (command.isEmpty()) {
                return;
            }
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command);
            ConsoleUtil.info(plugin, "Console command run for a frozen player: " + command);
        }
    }

    // ---------------------------------------------------------------------------------------
    // Helpers
    // ---------------------------------------------------------------------------------------

    private static void send(ConfigManager config, CraftersStaffPlugin plugin, CommandSender receiver,
                             String key, String target, String staff, String body) {
        List<String> lines = config.getMessageList(key);
        if (lines.isEmpty()) {
            String single = config.getMessage(key);
            if (ConfigManager.isMissing(single)) {
                ConsoleUtil.warn(plugin, "Missing message key: " + key);
                return;
            }
            lines = List.of(single);
        }
        for (String line : lines) {
            receiver.sendMessage(fill(line, target, staff, body));
        }
    }

    private static String fill(String line, String target, String staff, String body) {
        return line
                .replace("%craftersstaff_target%", target)
                .replace("%craftersstaff_staff%", staff)
                .replace("%craftersstaff_message%", body)
                .replace("%player_name%", target);
    }

    private static CommandSender recipient(String raw, GateEffectContext context) {
        if (raw == null || raw.isBlank()) {
            return context.player();
        }
        UUID id = uuid(raw);
        if (id == null) {
            return context.player();
        }
        if (id.getMostSignificantBits() == 0L && id.getLeastSignificantBits() == 0L) {
            return Bukkit.getConsoleSender();
        }
        return Bukkit.getPlayer(id);
    }

    private static Player playerOf(String raw) {
        UUID id = uuid(raw);
        return id == null ? null : Bukkit.getPlayer(id);
    }

    private static UUID uuid(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException malformed) {
            return null;
        }
    }

    private static String text(GateEffect effect, int index) {
        if (index < 0 || index >= effect.args().size()) {
            return "";
        }
        return effect.args().get(index) instanceof GateArg.Text value ? value.value() : "";
    }

    private static long number(GateEffect effect, int index) {
        if (index < 0 || index >= effect.args().size()) {
            return 0L;
        }
        return effect.args().get(index) instanceof GateArg.LongValue value ? value.value() : 0L;
    }
}
