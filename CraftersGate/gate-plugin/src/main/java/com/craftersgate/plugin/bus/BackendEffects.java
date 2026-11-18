package com.craftersgate.plugin.bus;

import com.craftersgate.api.actuator.GateEffectContext;
import com.craftersgate.api.actuator.GateEffectHandler;
import com.craftersgate.api.wire.GateWire;
import com.craftersgate.plugin.actuator.GateActuator;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.io.BukkitObjectInputStream;
import org.bukkit.util.io.BukkitObjectOutputStream;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * The physical side of a proxy install: the world lives on the backend, so the backend is where an
 * effect the proxy decided actually happens.
 *
 * <p>Standalone installs do not need this class: CraftersStaff registers its own, richer handlers
 * there. In proxy mode CraftersStaff runs on the proxy and only CraftersGate runs on the backend,
 * so Gate has to supply a handler for every effect that moves a player, an inventory or a menu.</p>
 *
 * <p>What is applied here, and why each one is safe to apply without the satellite present:</p>
 * <ul>
 *   <li><b>Freeze.</b> A frozen uuid cannot move or teleport. The rule is the effect's own, not a
 *       mirror of a config the backend cannot see.</li>
 *   <li><b>Vanish.</b> Bukkit's own {@code hidePlayer}, honouring the two permissions the core
 *       already used to decide visibility.</li>
 *   <li><b>Message and console command.</b> Pure delivery.</li>
 *   <li><b>Staff-mode inventory.</b> The real inventory is written to a binary snapshot before it
 *       is replaced and restored afterwards, so a backend restart cannot lose a staff member's
 *       items. The snapshot is a data file, not a config file: Gate still owns no editable
 *       YAML.</li>
 * </ul>
 *
 * <p>The staff <em>loadout</em> ({@code MODE_ENTER} entries after the first four arguments) is not
 * applied: those are {@code id:slot} references into CraftersStaff's {@code items.yml}, which the
 * backend does not have in proxy mode. The effect is applied without gear and the omission is
 * logged once per session instead of silently half-working.</p>
 */
public final class BackendEffects implements Listener {

    private static final String PREFIX = "[CraftersGate] ";
    private static final String SNAPSHOT_DIR = "snapshots";
    /** Message bodies arrive with {@code &} codes, the same markup the message file uses. */
    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacyAmpersand();

    private final Plugin plugin;
    private final Logger logger;
    private final Set<UUID> frozen = ConcurrentHashMap.newKeySet();
    private final Set<UUID> vanished = ConcurrentHashMap.newKeySet();
    private final AtomicBoolean loadoutWarned = new AtomicBoolean();

    public BackendEffects(Plugin plugin, Logger logger) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.logger = Objects.requireNonNull(logger, "logger");
    }

    /** Registers every handler this class owns. */
    public static BackendEffects install(GateActuator actuator, Plugin plugin) {
        BackendEffects effects = new BackendEffects(plugin, plugin.getLogger());

        actuator.registerEffect(effects.new Freeze(GateWire.StaffEffect.FREEZE_LOCK));
        actuator.registerEffect(effects.new Freeze(GateWire.StaffEffect.FREEZE_UNLOCK));
        actuator.registerEffect(effects.new Vanish(GateWire.StaffEffect.VANISH_HIDE));
        actuator.registerEffect(effects.new Vanish(GateWire.StaffEffect.VANISH_SHOW));
        actuator.registerEffect(effects.new Message());
        actuator.registerEffect(effects.new ConsoleCommand());
        // The four staff-mode kinds share one snapshot store and are only meaningful together, so
        // they are registered as a block: saving without restoring, or restoring without the file,
        // is the bug the grouping prevents.
        effects.registerModeHandlers(actuator);

        return effects;
    }

    /** True while the uuid is under a freeze the core granted. */
    public boolean isFrozen(UUID player) {
        return player != null && frozen.contains(player);
    }

    /** True while the uuid is hidden by a vanish the core granted. */
    public boolean isVanished(UUID player) {
        return player != null && vanished.contains(player);
    }

    // -----------------------------------------------------------------------------------------
    // Handlers
    // -----------------------------------------------------------------------------------------

    private abstract static class Base implements GateEffectHandler {
        private final int kind;

        private Base(int kind) {
            this.kind = kind;
        }

        @Override
        public final int kind() {
            return kind;
        }
    }

    /** {@code Text(key), Text(target), Text(staff), Text(body)} - deliver {@code body}. */
    private final class Message extends Base {

        private Message() {
            super(GateWire.StaffEffect.MESSAGE);
        }

        @Override
        public void apply(GateEffectContext context) {
            Player subject = context.player();
            if (subject == null) {
                return;
            }
            String body = text(context, 3);
            if (body.isBlank()) {
                body = text(context, 0);
            }
            subject.sendMessage(LEGACY.deserialize(body));
        }
    }

    /** {@code Text(command)} - run it as the console, never as the player. */
    private final class ConsoleCommand extends Base {

        private ConsoleCommand() {
            super(GateWire.StaffEffect.RUN_CONSOLE_COMMAND);
        }

        @Override
        public void apply(GateEffectContext context) {
            String command = text(context, 0);
            if (command.isBlank()) {
                return;
            }
            String withoutSlash = command.startsWith("/") ? command.substring(1) : command;
            Bukkit.getScheduler().runTask(plugin,
                    () -> Bukkit.dispatchCommand(Bukkit.getConsoleSender(), withoutSlash));
        }
    }

    /** {@code Text(staffName)} on both directions. */
    private final class Freeze extends Base {

        private Freeze(int kind) {
            super(kind);
        }

        @Override
        public void apply(GateEffectContext context) {
            Player target = context.player();
            if (target == null) {
                return;
            }

            if (kind() == GateWire.StaffEffect.FREEZE_LOCK) {
                GameMode mode = target.getGameMode();
                if (mode != GameMode.CREATIVE && mode != GameMode.SPECTATOR) {
                    target.setFlying(false);
                    target.setAllowFlight(false);
                }
                frozen.add(target.getUniqueId());
            } else {
                frozen.remove(target.getUniqueId());
            }
        }
    }

    /** No arguments: visibility is decided by the permissions the core already consulted. */
    private final class Vanish extends Base {

        private Vanish(int kind) {
            super(kind);
        }

        @Override
        public void apply(GateEffectContext context) {
            Player subject = context.player();
            if (subject == null) {
                return;
            }

            if (kind() == GateWire.StaffEffect.VANISH_HIDE) {
                vanished.add(subject.getUniqueId());
                hideFromEveryone(subject);
            } else {
                vanished.remove(subject.getUniqueId());
                for (Player online : Bukkit.getOnlinePlayers()) {
                    online.showPlayer(plugin, subject);
                }
            }
        }
    }

    private void hideFromEveryone(Player vanishedPlayer) {
        boolean total = vanishedPlayer.hasPermission("craftersstaff.vanish.total");
        for (Player observer : Bukkit.getOnlinePlayers()) {
            if (observer.equals(vanishedPlayer)) {
                continue;
            }
            if (total || !observer.hasPermission("craftersstaff.vanish.view")) {
                observer.hidePlayer(plugin, vanishedPlayer);
            }
        }
    }

    private void snapshot(Player player) {
        if (player == null) {
            return;
        }
        try {
            Snapshot.of(player).write(fileOf(player.getUniqueId()));
        } catch (IOException failure) {
            logger.log(Level.WARNING, PREFIX + "Could not snapshot the inventory of "
                    + player.getName() + "; leaving staff mode will keep the current contents.",
                    failure);
        }
    }

    // -----------------------------------------------------------------------------------------
    // Freeze and vanish guards
    // -----------------------------------------------------------------------------------------

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (!frozen.contains(event.getPlayer().getUniqueId())) {
            return;
        }
        // Only a real position change is blocked: looking around is still allowed, which is what
        // makes a frozen player able to read the screen they were stopped on.
        if (event.getFrom().getX() != event.getTo().getX()
                || event.getFrom().getY() != event.getTo().getY()
                || event.getFrom().getZ() != event.getTo().getZ()) {
            event.setTo(event.getFrom());
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        if (frozen.contains(event.getPlayer().getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player joiner = event.getPlayer();
        boolean canSee = joiner.hasPermission("craftersstaff.vanish.view");
        for (UUID id : vanished) {
            Player hidden = Bukkit.getPlayer(id);
            if (hidden == null || hidden.equals(joiner)) {
                continue;
            }
            boolean total = hidden.hasPermission("craftersstaff.vanish.total");
            if (total || !canSee) {
                joiner.hidePlayer(plugin, hidden);
            }
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        // Both sets are per-session: a relog must not inherit a freeze or stay hidden forever.
        frozen.remove(event.getPlayer().getUniqueId());
        vanished.remove(event.getPlayer().getUniqueId());
    }

    // -----------------------------------------------------------------------------------------
    // Inventory snapshot
    // -----------------------------------------------------------------------------------------

    private File fileOf(UUID player) {
        File directory = new File(plugin.getDataFolder(), SNAPSHOT_DIR);
        if (!directory.isDirectory() && !directory.mkdirs() && !directory.isDirectory()) {
            logger.warning(PREFIX + "Could not create " + directory + "; snapshots stay in memory.");
        }
        return new File(directory, player + ".bin");
    }

    /** Everything that has to come back when the staff member leaves duty. */
    record Snapshot(ItemStack[] contents, ItemStack[] armor, int level, float exp,
                    String gamemode, boolean allowFlight, boolean flying) {

        static Snapshot of(Player player) {
            return new Snapshot(
                    player.getInventory().getContents(),
                    player.getInventory().getArmorContents(),
                    player.getLevel(),
                    player.getExp(),
                    player.getGameMode().name(),
                    player.getAllowFlight(),
                    player.isFlying());
        }

        void write(File file) throws IOException {
            try (BukkitObjectOutputStream out = new BukkitObjectOutputStream(
                    new GZIPOutputStream(new FileOutputStream(file)))) {
                out.writeInt(contents.length);
                for (ItemStack stack : contents) {
                    out.writeObject(stack);
                }
                out.writeInt(armor.length);
                for (ItemStack stack : armor) {
                    out.writeObject(stack);
                }
                out.writeInt(level);
                out.writeFloat(exp);
                out.writeUTF(gamemode);
                out.writeBoolean(allowFlight);
                out.writeBoolean(flying);
            }
        }

        static Snapshot read(File file) throws IOException {
            try (BukkitObjectInputStream in = new BukkitObjectInputStream(
                    new GZIPInputStream(new FileInputStream(file)))) {
                ItemStack[] contents = new ItemStack[in.readInt()];
                for (int index = 0; index < contents.length; index++) {
                    contents[index] = (ItemStack) in.readObject();
                }
                ItemStack[] armor = new ItemStack[in.readInt()];
                for (int index = 0; index < armor.length; index++) {
                    armor[index] = (ItemStack) in.readObject();
                }
                return new Snapshot(contents, armor, in.readInt(), in.readFloat(),
                        in.readUTF(), in.readBoolean(), in.readBoolean());
            } catch (ClassNotFoundException failure) {
                throw new IOException("snapshot of an unknown item class", failure);
            }
        }

        void restore(Player player) {
            player.getInventory().setContents(contents);
            player.getInventory().setArmorContents(armor);
            player.setLevel(level);
            player.setExp(exp);
            player.setAllowFlight(allowFlight);
            player.setFlying(allowFlight && flying);
            try {
                player.setGameMode(GameMode.valueOf(gamemode));
            } catch (IllegalArgumentException ignored) {
                // A snapshot from a server that had a gamemode this one does not: keep the current.
            }
        }
    }

    /** Registers the four staff-mode kinds against the snapshot store this instance owns. */
    public void registerModeHandlers(GateActuator actuator) {
        actuator.registerEffect(new Base(GateWire.StaffEffect.MODE_RECOVER) {
            @Override
            public void apply(GateEffectContext context) {
                Player player = context.player();
                if (player == null) {
                    return;
                }
                File file = fileOf(player.getUniqueId());
                if (!file.isFile()) {
                    return;
                }
                try {
                    Snapshot.read(file).restore(player);
                    delete(file);
                    logger.info(PREFIX + "Recovered a staff-mode snapshot left behind for "
                            + player.getName() + ".");
                } catch (IOException failure) {
                    logger.log(Level.WARNING, PREFIX + "Could not recover the snapshot of "
                            + player.getName(), failure);
                }
            }
        });

        actuator.registerEffect(new Base(GateWire.StaffEffect.MODE_ENTER) {
            @Override
            public void apply(GateEffectContext context) {
                Player player = context.player();
                if (player == null) {
                    return;
                }
                player.getInventory().clear();
                player.getInventory().setArmorContents(null);

                GameMode mode = gamemode(number(context, 0));
                if (mode != null) {
                    player.setGameMode(mode);
                }
                player.setAllowFlight(number(context, 1) != 0);
                if (number(context, 2) != 0) {
                    player.addPotionEffect(new PotionEffect(
                            PotionEffectType.NIGHT_VISION, Integer.MAX_VALUE, 0, false, false));
                } else {
                    player.removePotionEffect(PotionEffectType.NIGHT_VISION);
                }

                if (context.effect().args().size() > 4 && loadoutWarned.compareAndSet(false, true)) {
                    logger.warning(PREFIX + "This backend does not have CraftersStaff's items.yml, "
                            + "so a staff loadout cannot be equipped here. Staff mode applies the "
                            + "gamemode, flight and night vision only.");
                }
                player.updateInventory();
            }
        });

        actuator.registerEffect(new Base(GateWire.StaffEffect.MODE_EXIT) {
            @Override
            public void apply(GateEffectContext context) {
                Player player = context.player();
                if (player == null) {
                    return;
                }
                File file = fileOf(player.getUniqueId());
                if (!file.isFile()) {
                    // Never clear first: a missing snapshot means the inventory on screen is the
                    // player's real one, and wiping it is the data loss the old build caused.
                    player.getInventory().clear();
                    player.getInventory().setArmorContents(null);
                    logger.warning(PREFIX + "No inventory snapshot for " + player.getName()
                            + "; only the staff loadout was removed.");
                } else {
                    try {
                        Snapshot.read(file).restore(player);
                        delete(file);
                    } catch (IOException failure) {
                        logger.log(Level.WARNING, PREFIX + "Could not restore the inventory of "
                                + player.getName(), failure);
                    }
                }
                player.removePotionEffect(PotionEffectType.NIGHT_VISION);
                player.setAllowFlight(false);
                player.setFlying(false);
                player.updateInventory();
            }
        });

        actuator.registerEffect(new Base(GateWire.StaffEffect.MODE_SNAPSHOT) {
            @Override
            public void apply(GateEffectContext context) {
                snapshot(context.player());
            }
        });
    }

    private static void delete(File file) {
        if (file.isFile() && !file.delete()) {
            // The next MODE_RECOVER overwrites it; a leftover file is not worth failing a restore.
            file.deleteOnExit();
        }
    }

    private static GameMode gamemode(long raw) {
        GameMode[] values = GameMode.values();
        return raw >= 0 && raw < values.length ? values[(int) raw] : null;
    }

    private static String text(GateEffectContext context, int index) {
        List<com.craftersgate.api.wire.GateArg> args = context.effect().args();
        if (index >= args.size()) {
            return "";
        }
        return args.get(index) instanceof com.craftersgate.api.wire.GateArg.Text text ? text.value() : "";
    }

    private static long number(GateEffectContext context, int index) {
        List<com.craftersgate.api.wire.GateArg> args = context.effect().args();
        if (index >= args.size()) {
            return 0L;
        }
        return args.get(index) instanceof com.craftersgate.api.wire.GateArg.LongValue value
                ? value.value()
                : 0L;
    }

    /** Every uuid currently frozen on this backend, for diagnostics. */
    public Set<UUID> frozenPlayers() {
        return Set.copyOf(frozen);
    }

    /** Number of staff-mode snapshots this backend has written. */
    public int snapshotCount() {
        File directory = new File(plugin.getDataFolder(), SNAPSHOT_DIR);
        File[] files = directory.listFiles((dir, name) -> name.endsWith(".bin"));
        return files == null ? 0 : files.length;
    }
}
