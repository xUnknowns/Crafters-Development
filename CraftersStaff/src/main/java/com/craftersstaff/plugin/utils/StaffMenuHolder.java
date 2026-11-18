package com.craftersstaff.plugin.utils;

import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

/**
 * Marks every inventory this plugin opens.
 *
 * <p>A menu is recognised by the holder it carries, never by its title. The title is a
 * configurable string an admin edits at will, so matching on it made every click depend on the
 * translated text and blew up when the format was only the placeholder.</p>
 *
 * <p>The holder also keeps the data the click needs (the player a detail menu acts on and the page
 * a paginated menu is showing), so no listener has to read it back from the title either.</p>
 */
public final class StaffMenuHolder implements InventoryHolder {

    public enum Kind {
        PLAYER_LIST,
        STAFF_LIST,
        STAFF_DETAIL,
        PLAYER_ACTIONS,
        REPORTS,
        NOTES
    }

    private final Kind kind;
    private Player target;
    private int page = -1;
    private Inventory inventory;

    private StaffMenuHolder(Kind kind) {
        this.kind = kind;
    }

    public static StaffMenuHolder menu(Kind kind) {
        return new StaffMenuHolder(kind);
    }

    /** Keeps the player the menu acts on. */
    public StaffMenuHolder target(Player target) {
        this.target = target;
        return this;
    }

    /** Zero-based page the menu is showing, or {@code -1} when the menu is not paginated. */
    public StaffMenuHolder page(int page) {
        this.page = page;
        return this;
    }

    public Kind kind() {
        return kind;
    }

    public Player target() {
        return target;
    }

    public int page() {
        return page;
    }

    /** Binds the inventory Bukkit built with this holder. */
    public void attach(Inventory inventory) {
        this.inventory = inventory;
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }

    /** Returns the holder when this plugin opened {@code inventory}, otherwise {@code null}. */
    public static StaffMenuHolder of(Inventory inventory) {
        if (inventory == null) {
            return null;
        }
        InventoryHolder holder = inventory.getHolder();
        return holder instanceof StaffMenuHolder staffMenu ? staffMenu : null;
    }
}
