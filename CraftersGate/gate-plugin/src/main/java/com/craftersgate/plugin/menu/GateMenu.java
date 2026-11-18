package com.craftersgate.plugin.menu;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * A menu the core or a satellite wants rendered on a backend server.
 *
 * <p>In proxy mode the satellite lives on the proxy, where no inventory exists, so a GUI can only
 * be opened by a backend. This record is the payload that travels: plain strings and slot numbers,
 * no Bukkit type, so it can be built anywhere and decoded on the server that owns the player.</p>
 *
 * <p>The id is chosen by the caller and echoed back with every click. It is how a click is matched
 * to the menu that produced it without keeping server state: the proxy re-derives everything from
 * the id.</p>
 *
 * @param id    opaque menu identifier, echoed on click
 * @param title legacy text with {@code &} colour codes
 * @param size  inventory size, a multiple of nine between 9 and 54
 * @param slots the items to place, at most {@code size}
 */
public record GateMenu(String id, String title, int size, List<Slot> slots) {

    /** Smallest inventory a menu may ask for. */
    public static final int MIN_SIZE = 9;
    /** Largest inventory Bukkit will open. */
    public static final int MAX_SIZE = 54;

    public GateMenu {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(title, "title");
        slots = List.copyOf(slots == null ? List.of() : slots);
    }

    /** One item of the menu. */
    public record Slot(int index, String material, String name, List<String> lore) {

        public Slot {
            material = material == null || material.isBlank() ? "STONE" : material;
            name = name == null ? "" : name;
            lore = List.copyOf(lore == null ? new ArrayList<>() : lore);
        }
    }

    /** Clamps {@link #size()} to what a Bukkit inventory accepts. */
    public int safeSize() {
        int rounded = Math.max(MIN_SIZE, Math.min(MAX_SIZE, size));
        return rounded - (rounded % 9);
    }
}
