package com.craftersstaff.plugin.utils;

import com.craftersstaff.plugin.CraftersStaffPlugin;
import com.craftersstaff.plugin.gate.StaffGate;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.permissions.Permission;

import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;
import java.util.logging.Level;

/**
 * Checks Modrinth for a newer build and tells the people who can act on it.
 *
 * <p>Three decisions shape this class:</p>
 *
 * <ol>
 *   <li><b>The local side of the comparison is {@code version.txt}.</b> That file is what the
 *       operator has on disk, so the check answers the question an admin actually asks ("is the
 *       build in front of me current?"), not "what did the JAR claim when it was compiled".</li>
 *   <li><b>The remote side is the highest version Modrinth publishes</b>, not the first row:
 *       the project mixes loaders and channels, and the array is ordered by publication date.</li>
 *   <li><b>The notice goes to operators and to a declared permission.</b> A chat line nobody with
 *       access to the plugins folder can see is a line nobody reads.</li>
 * </ol>
 *
 * <p>CraftersGate carries the same notice to the rest of the network through
 * {@link StaffGate#relayUpdateNotice}, so one backend finding the release warns the others.</p>
 */
public final class UpdateChecker {

    /** Modrinth project the CraftersStaff builds are published under. */
    public static final String MODRINTH_PROJECT = "UAUjFHnX";

    /** Page the notice points at. The API answers JSON; this is the page a human downloads from. */
    public static final String DOWNLOAD_URL = "https://modrinth.com/project/" + MODRINTH_PROJECT;

    /** Permission declared in {@code plugin.yml}; holders are notified alongside operators. */
    public static final String NOTIFY_PERMISSION = "craftersstaff.update.notify";

    private static final String VERSIONS_ENDPOINT =
            "https://api.modrinth.com/v2/project/" + MODRINTH_PROJECT + "/version";

    /** Modrinth asks every client to identify itself; a bare Java agent is rate limited. */
    private static final String USER_AGENT =
            "CraftersDevelopment/CraftersStaff (https://craftersdevelopment.pages.dev/)";

    /** Kept short on purpose: a slow DNS must never hold a scheduler thread for long. */
    private static final int TIMEOUT_MS = 8_000;

    private static final String DEFAULT_MESSAGE = "&8[&6CraftersStaff&8] &eA newer build is out: "
            + "&a%craftersstaff_new% &7(you run &f%craftersstaff_current%&7).";

    private static final String DEFAULT_BUTTON = "&8[&b&lDownload CraftersStaff&8] &7click to open "
            + "&f%craftersstaff_url%";

    private static final String DEFAULT_HOVER = "&7Open the Modrinth page for CraftersStaff.";

    private final CraftersStaffPlugin plugin;

    public UpdateChecker(CraftersStaffPlugin plugin) {
        this.plugin = plugin;
    }

    /**
     * Runs the whole check: read the local version, ask Modrinth, and announce a newer build.
     *
     * <p>Safe to call from {@code onEnable}: every step that touches Bukkit hops back onto the main
     * thread, and any failure is a debug line rather than a startup error.</p>
     */
    public void checkForUpdates() {
        if (!enabled()) {
            return;
        }

        verifyNotifyPermission();

        getVersion(latest -> {
            String current = localVersion();
            if (!isNewerVersion(latest, current)) {
                ConsoleUtil.debug(plugin, "Update check: " + current + " is the current build.");
                return;
            }
            announceUpdate(current, latest);
        });
    }

    /** {@code true} when {@code features.update-checker.enabled} is on. */
    private boolean enabled() {
        return plugin.getConfigManager().getConfig("config")
                .getBoolean("features.update-checker.enabled", true);
    }

    private String localVersion() {
        return plugin.getLocalVersion();
    }

    /** The node the notice is addressed to; configurable so a network can pick its own. */
    private String notifyPermission() {
        return plugin.getConfigManager().getConfig("config")
                .getString("features.update-checker.permission", NOTIFY_PERMISSION);
    }

    /**
     * Warns once when the node is not declared in {@code plugin.yml}.
     *
     * <p>An undeclared node still works through {@code hasPermission}, but permission editors
     * only list what the plugin declares, so an admin would have no way to find it.</p>
     */
    private void verifyNotifyPermission() {
        String node = notifyPermission();
        for (Permission declared : PluginInfo.permissions(plugin)) {
            if (node.equalsIgnoreCase(declared.getName())) {
                ConsoleUtil.debug(plugin, "Update notices reach operators and holders of '" + node + "'.");
                return;
            }
        }
        ConsoleUtil.warn(plugin, "The update permission '" + node + "' is not declared in plugin.yml, "
                + "so permission plugins cannot list it. Only operators will be notified.");
    }

    /**
     * Reads the highest version Modrinth publishes and hands it to {@code consumer}.
     *
     * <p>The call is asynchronous; the consumer runs off the main thread, so it must hop back
     * before it touches a player.</p>
     */
    public void getVersion(final Consumer<String> consumer) {
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            HttpURLConnection connection = null;
            try {
                connection = (HttpURLConnection) URI.create(VERSIONS_ENDPOINT).toURL().openConnection();
                connection.setRequestMethod("GET");
                connection.setRequestProperty("User-Agent", USER_AGENT);
                connection.setRequestProperty("Accept", "application/json");
                connection.setConnectTimeout(TIMEOUT_MS);
                connection.setReadTimeout(TIMEOUT_MS);

                int status = connection.getResponseCode();
                if (status != HttpURLConnection.HTTP_OK) {
                    ConsoleUtil.debug(plugin, "Update check skipped: Modrinth answered " + status + ".");
                    return;
                }

                String latest = null;
                try (InputStreamReader reader = new InputStreamReader(
                        connection.getInputStream(), StandardCharsets.UTF_8)) {
                    // Gson#fromJson(Reader, Class) is the one entry point every bundled Gson has;
                    // JsonParser#parseReader only exists from 2.8.6 and the 1.16 servers ship older.
                    JsonArray versions = new Gson().fromJson(reader, JsonArray.class);
                    if (versions == null) {
                        ConsoleUtil.debug(plugin, "Update check skipped: Modrinth returned no versions.");
                        return;
                    }
                    for (JsonElement element : versions) {
                        if (!element.isJsonObject()) {
                            continue;
                        }
                        JsonObject version = element.getAsJsonObject();
                        JsonElement number = version.get("version_number");
                        if (number == null || number.isJsonNull()) {
                            continue;
                        }
                        String candidate = number.getAsString();
                        if (latest == null || isNewerVersion(candidate, latest)) {
                            latest = candidate;
                        }
                    }
                }

                if (latest == null) {
                    ConsoleUtil.debug(plugin, "Update check skipped: Modrinth returned no versions.");
                    return;
                }
                consumer.accept(latest);
            } catch (Exception failure) {
                // Offline servers are normal; this must never look like a plugin error.
                ConsoleUtil.debug(plugin, "Update check failed: " + failure.getMessage());
                plugin.getLogger().log(Level.FINEST, "Modrinth lookup failed", failure);
            } finally {
                if (connection != null) {
                    connection.disconnect();
                }
            }
        });
    }

    /** {@code true} when {@code remote} is a later release than {@code current}. */
    public static boolean isNewerVersion(String remote, String current) {
        if (remote == null || remote.isBlank()) {
            return false;
        }
        if (current == null || current.isBlank()) {
            return true;
        }
        String[] remoteParts = remote.split("\\.");
        String[] currentParts = current.split("\\.");
        int length = Math.max(remoteParts.length, currentParts.length);
        for (int index = 0; index < length; index++) {
            int compared = Integer.compare(
                    index < remoteParts.length ? parseVersionPart(remoteParts[index]) : 0,
                    index < currentParts.length ? parseVersionPart(currentParts[index]) : 0);
            if (compared != 0) {
                return compared > 0;
            }
        }
        return false;
    }

    private static int parseVersionPart(String part) {
        String numeric = part.replaceAll("\\D", "");
        if (numeric.isEmpty()) {
            return 0;
        }
        try {
            return Integer.parseInt(numeric);
        } catch (NumberFormatException notANumber) {
            return 0;
        }
    }

    /** Tells the console, the local operators and - through Gate - the rest of the network. */
    private void announceUpdate(String current, String latest) {
        Bukkit.getScheduler().runTask(plugin, () -> {
            ConsoleUtil.info(plugin, "A newer build is available: &e" + latest
                    + " &7- this server runs &f" + current + "&7.");
            ConsoleUtil.info(plugin, "Download: &b" + DOWNLOAD_URL);

            if (plugin.getConfigManager().getConfig("config")
                    .getBoolean("features.update-checker.notify-admins", true)) {
                int told = 0;
                for (Player online : Bukkit.getOnlinePlayers()) {
                    if (!canSeeNotice(online)) {
                        continue;
                    }
                    notify(online, current, latest);
                    told++;
                }
                ConsoleUtil.debug(plugin, "Update notice delivered to " + told + " player(s) here.");
            }

            relayThroughGate(current, latest);
        });
    }

    private boolean canSeeNotice(Player player) {
        return player.isOp() || player.hasPermission(notifyPermission());
    }

    private void notify(Player player, String current, String latest) {
        String message = plugin.getConfigManager().getMessage("general.update-available", DEFAULT_MESSAGE)
                .replace("%craftersstaff_current%", current)
                .replace("%craftersstaff_new%", latest)
                .replace("%craftersstaff_url%", DOWNLOAD_URL);
        player.sendMessage(message);

        // The button is the point of the feature: it hands the operator the exact page to download
        // from instead of a URL they would have to retype out of chat.
        String label = plugin.getConfigManager().getMessage("general.update-available-button", DEFAULT_BUTTON)
                .replace("%craftersstaff_url%", DOWNLOAD_URL);

        // The button is the point of the feature: it hands the operator the exact page to download
        // from instead of a URL they would have to retype out of chat. ChatNotice owns the chat
        // component call and degrades to plain text on a server without the chat module.
        ChatNotice.sendOpenUrl(player, label, ColorUtils.translate(DEFAULT_HOVER), DOWNLOAD_URL);
    }

    /** Asks CraftersGate to carry the notice to the other servers of the network. */
    private void relayThroughGate(String current, String latest) {
        if (!plugin.getConfigManager().getConfig("config")
                .getBoolean("features.update-checker.relay-through-gate", true)) {
            return;
        }
        StaffGate gate = plugin.getStaffGate();
        if (gate == null) {
            return;
        }
        gate.relayUpdateNotice(notifyPermission(), current, latest, DOWNLOAD_URL);
    }
}
