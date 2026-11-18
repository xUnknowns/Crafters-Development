package com.craftersstaff.plugin.managers;

import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The snapshot file: where it lives, what it keeps and what happens when it is gone.
 *
 * <p>These tests run without a server on purpose. Everything that needs Bukkit - the item stacks
 * themselves - is left to the integration path, and what is asserted here is the part that made
 * players lose their inventory: the path, the experience, and the difference between "no file" and
 * "an empty file".</p>
 */
class StaffInventorySnapshotTest {

    private static final UUID PLAYER = UUID.fromString("11111111-2222-3333-4444-555555555555");

    @TempDir
    Path folder;

    private File dataFolder() {
        return folder.toFile();
    }

    @Test
    @DisplayName("Without a file there is nothing to restore, and that is not an error")
    void aMissingFileMeansThereIsNothingToRestore() {
        assertFalse(StaffInventorySnapshot.exists(dataFolder(), PLAYER));
        assertNull(StaffInventorySnapshot.load(dataFolder(), PLAYER));
    }

    @Test
    @DisplayName("The file lives under userdata/ with the player id, as the previous build left it")
    void theFileLivesUnderUserdata() {
        File file = StaffInventorySnapshot.file(dataFolder(), PLAYER);

        assertEquals("userdata", file.getParentFile().getName());
        assertEquals(PLAYER + ".yml", file.getName());
        assertFalse(file.exists());
    }

    @Test
    @DisplayName("The round trip keeps the game mode and the whole experience bar")
    void roundTripKeepsGamemodeAndExperience() throws Exception {
        StaffInventorySnapshot.Payload payload = new StaffInventorySnapshot.Payload(
                new ItemStack[0], new ItemStack[0], "CREATIVE", 7, 0.25F, 130);

        StaffInventorySnapshot.save(dataFolder(), PLAYER, payload);
        StaffInventorySnapshot.Payload loaded = StaffInventorySnapshot.load(dataFolder(), PLAYER);

        assertNotNull(loaded);
        assertEquals("CREATIVE", loaded.gamemode());
        assertEquals(7, loaded.level());
        assertEquals(0.25F, loaded.exp(), 1.0E-6F);
        assertEquals(130, loaded.totalExperience(), "the previous build dropped this entirely");
        assertEquals(0, loaded.contents().length);
        assertEquals(0, loaded.armor().length);
    }

    @Test
    @DisplayName("Empty slots keep their position instead of collapsing the inventory")
    void emptySlotsKeepTheirPosition() throws Exception {
        StaffInventorySnapshot.Payload payload = new StaffInventorySnapshot.Payload(
                new ItemStack[]{null, null, null}, new ItemStack[]{null, null}, "SURVIVAL", 0, 0.0F, 0);

        StaffInventorySnapshot.save(dataFolder(), PLAYER, payload);
        StaffInventorySnapshot.Payload loaded = StaffInventorySnapshot.load(dataFolder(), PLAYER);

        assertNotNull(loaded);
        assertEquals(3, loaded.contents().length);
        assertEquals(2, loaded.armor().length);
        assertNull(loaded.contents()[0]);
    }

    @Test
    @DisplayName("Deleting removes the file and tolerates being run twice")
    void deleteIsIdempotent() throws Exception {
        StaffInventorySnapshot.save(dataFolder(), PLAYER, new StaffInventorySnapshot.Payload(
                new ItemStack[0], new ItemStack[0], "SURVIVAL", 0, 0.0F, 0));

        assertTrue(StaffInventorySnapshot.delete(dataFolder(), PLAYER));
        assertFalse(StaffInventorySnapshot.exists(dataFolder(), PLAYER));
        assertFalse(StaffInventorySnapshot.delete(dataFolder(), PLAYER));
    }

    @Test
    @DisplayName("Two players never share a file")
    void snapshotsArePerPlayer() throws Exception {
        UUID other = UUID.fromString("99999999-8888-7777-6666-555555555555");

        StaffInventorySnapshot.save(dataFolder(), PLAYER, new StaffInventorySnapshot.Payload(
                new ItemStack[0], new ItemStack[0], "CREATIVE", 3, 0.0F, 30));

        assertTrue(StaffInventorySnapshot.exists(dataFolder(), PLAYER));
        assertFalse(StaffInventorySnapshot.exists(dataFolder(), other));
    }
}
