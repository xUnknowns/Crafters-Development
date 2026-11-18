package com.craftersgate.plugin.menu;

import com.craftersgate.plugin.GateConsole;
import com.craftersgate.plugin.bus.GateBusFrame;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.logging.Logger;

/**
 * Renders menus that were built somewhere else, and reports the clicks back.
 *
 * <p>This is the backend half of the proxy menu protocol. The satellite lives on the proxy, where
 * there is no inventory to open, so it ships a {@link GateMenu} down the bus; this class turns it
 * into a real chest inventory, owns it while it is open, and sends every click back up as a
 * {@link GateBusFrame} frame. The proxy decides what the click means and, if the menu should
 * change, sends the next {@link GateMenu}.</p>
 *
 * <p>No state is kept on the backend beyond "who has which menu open", which is what the click
 * needs to carry its id. Nothing is cached, so a proxy restart cannot leave a menu claiming stale
 * data.</p>
 */
public final class MenuService implements Listener {

    /** Menus arrive from the proxy with {@code &} codes, which is the only markup they carry. */
    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacyAmpersand();

    /** Marks an inventory as ours, so a click in a chest the player owns is ignored. */
    private static final class Holder implements InventoryHolder {
        private final String menuId;

        private Holder(String menuId) {
            this.menuId = menuId;
        }

        @Override
        public Inventory getInventory() {
            throw new UnsupportedOperationException("owned by the server, not by this holder");
        }
    }

    private final Logger logger;
    private final BiConsumer<Player, byte[]> outbound;
    private final Map<UUID, String> open = new ConcurrentHashMap<>();

    public MenuService(Logger logger, BiConsumer<Player, byte[]> outbound) {
        this.logger = Objects.requireNonNull(logger, "logger");
        this.outbound = Objects.requireNonNull(outbound, "outbound");
    }

    /** Builds and opens {@code menu} for {@code player}, replacing whatever was open. */
    public void open(Player player, GateMenu menu) {
        if (player == null || !player.isOnline()) {
            return;
        }

        int size = menu.safeSize();
        Inventory inventory = Bukkit.createInventory(
                new Holder(menu.id()),
                size,
                LEGACY.deserialize(menu.title()));

        for (GateMenu.Slot slot : menu.slots()) {
            if (slot.index() < 0 || slot.index() >= size) {
                continue;
            }
            inventory.setItem(slot.index(), item(slot));
        }

        open.put(player.getUniqueId(), menu.id());
        player.openInventory(inventory);
    }

    /** Forgets the menu of a player, so a stale click after a quit is not reported. */
    public void forget(UUID player) {
        open.remove(player);
    }

    private ItemStack item(GateMenu.Slot slot) {
        Material material = Material.matchMaterial(slot.material());
        if (material == null || !material.isItem()) {
            // A menu that names a removed material must still render: the slot keeps its place and
            // the operator sees a barrier instead of an empty hole.
            material = Material.BARRIER;
        }

        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(LEGACY.deserialize(slot.name()));
            if (!slot.lore().isEmpty()) {
                List<Component> lore = new ArrayList<>(slot.lore().size());
                for (String line : slot.lore()) {
                    lore.add(LEGACY.deserialize(line));
                }
                meta.lore(lore);
            }
            stack.setItemMeta(meta);
        }
        return stack;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof Holder holder)) {
            return;
        }
        // Menus are read-only views of a decision the proxy already made.
        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        if (event.getClickedInventory() == null
                || !(event.getClickedInventory().getHolder() instanceof Holder)) {
            return;
        }

        String click = event.isShiftClick() ? "SHIFT_" + event.getClick() : String.valueOf(event.getClick());
        report(player, holder.menuId, event.getRawSlot(), click);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof Holder) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getInventory().getHolder() instanceof Holder)) {
            return;
        }
        if (event.getPlayer() instanceof Player player) {
            open.remove(player.getUniqueId());
            report(player, ((Holder) event.getInventory().getHolder()).menuId, -1, "CLOSE");
        }
    }

    private void report(Player player, String menuId, int slot, String click) {
        try {
            outbound.accept(player, GateBusFrame.menuClick(menuId, slot, click));
        } catch (RuntimeException failure) {
            GateConsole.warn(logger, "Could not report a menu click on '" + menuId
                    + "': " + failure.getMessage());
        }
    }
}
