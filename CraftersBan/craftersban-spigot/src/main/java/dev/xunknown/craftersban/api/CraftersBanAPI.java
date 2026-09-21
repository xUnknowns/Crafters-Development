package dev.xunknown.craftersban.api;

import dev.xunknown.craftersban.api.models.PunishmentType;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * CraftersBan Public API — v2.0
 *
 * <p>Provides a clean, asynchronous interface for third-party plugins to
 * interact with CraftersBan's punishment system. All database operations
 * return {@link CompletableFuture} and are executed off the main thread.
 *
 * <h3>Quick Start</h3>
 * <pre>{@code
 * // Access the API via Bukkit's ServicesManager
 * RegisteredServiceProvider<CraftersBanAPI> provider =
 *     Bukkit.getServicesManager().getRegistration(CraftersBanAPI.class);
 *
 * if (provider != null) {
 *     CraftersBanAPI api = provider.getProvider();
 *
 *     // Ban a player asynchronously
 *     PunishmentRequest request = PunishmentRequest.builder()
 *         .target(playerUuid)
 *         .executor(staffUuid)   // null = CONSOLE
 *         .type(PunishmentType.BAN)
 *         .duration(7 * 24 * 60 * 60 * 1000L) // 7 days in ms
 *         .reason("Hacking")
 *         .build();
 *
 *     api.dispatchPunishment(request).thenAccept(result -> {
 *         if (result.isSuccessful()) {
 *             Bukkit.getLogger().info("Banned! ID: " + result.getPunishment()
 *                 .map(p -> "#" + p.getId()).orElse("?"));
 *         } else {
 *             Bukkit.getLogger().warning("Failed: " + result.getFailureReason().orElse("Unknown"));
 *         }
 *     });
 * }
 * }</pre>
 *
 * <h3>Custom Events</h3>
 * <p>CraftersBan fires these Bukkit events you can listen to:
 * <ul>
 *   <li>{@code PlayerPrePunishEvent} — Fired before punishment is applied, <strong>cancelable</strong>.</li>
 *   <li>{@code PlayerPunishEvent}    — Fired after punishment is persisted to DB.</li>
 *   <li>{@code PunishmentExpireEvent} — Fired when a timed punishment expires.</li>
 *   <li>{@code AltDetectEvent}       — Fired when a potential alt of a banned player connects, <strong>cancelable</strong>.</li>
 * </ul>
 */
public interface CraftersBanAPI {

    // =========================================================================
    //  Profile & Query
    // =========================================================================

    /**
     * Fetches a player's complete punishment profile asynchronously.
     *
     * <p>The profile is built from a combination of in-memory cache and DB.
     * It is an <em>immutable snapshot</em> — changes applied after the call
     * will not be reflected in the returned object.
     *
     * @param uuid the target player's UUID
     * @return a {@link CompletableFuture} that completes with the player's profile
     */
    CompletableFuture<PunishmentProfile> getProfile(UUID uuid);

    /**
     * Checks asynchronously whether a player currently has an active punishment
     * of the specified type.
     *
     * @param uuid the target player's UUID
     * @param type the punishment type to check
     * @return {@code true} if an active punishment of that type exists
     */
    CompletableFuture<Boolean> isActivePunishment(UUID uuid, PunishmentType type);

    // =========================================================================
    //  Dispatch & Revoke
    // =========================================================================

    /**
     * Dispatches a punishment request through the full CraftersBan pipeline:
     * <ol>
     *   <li>Fires {@code PlayerPrePunishEvent} (synchronously on main thread — cancelable).</li>
     *   <li>Validates the request (duplicate check, permission check, etc.).</li>
     *   <li>Inserts the punishment into the database asynchronously.</li>
     *   <li>Updates the in-memory cache.</li>
     *   <li>Kicks the player if applicable (scheduled on main thread).</li>
     *   <li>Fires {@code PlayerPunishEvent} (asynchronously).</li>
     *   <li>Sends staff/broadcast notifications.</li>
     *   <li>Triggers the Discord webhook (if configured).</li>
     * </ol>
     *
     * <p><strong>Thread safety:</strong> safe to call from any thread. The future
     * completes on the async pool once the DB write has finished.
     *
     * @param request the punishment request built via {@link PunishmentRequest#builder()}
     * @return a {@link CompletableFuture} containing the result of the operation
     */
    CompletableFuture<PunishmentResult> dispatchPunishment(PunishmentRequest request);

    /**
     * Revokes the active punishment of a given type for a player.
     *
     * <p>Equivalent to the staff running {@code /unban}, {@code /unmute}, or
     * {@code /unwarn}. Fires no pre-event but fires {@code PlayerPunishEvent}
     * with the revoke action.
     *
     * @param targetUuid   UUID of the player whose punishment to revoke
     * @param type         the punishment type to revoke
     * @param revokerUuid  UUID of the staff member revoking (null = CONSOLE)
     * @param revokerName  display name of the revoker
     * @return a {@link CompletableFuture} that completes with the result
     */
    CompletableFuture<PunishmentResult> revokeActivePunishment(
        UUID targetUuid,
        PunishmentType type,
        UUID revokerUuid,
        String revokerName
    );

    // =========================================================================
    //  Meta / Diagnostics
    // =========================================================================

    /**
     * Returns the CraftersBan plugin version string (e.g. {@code "2.0"}).
     *
     * @return plugin version
     */
    String getPluginVersion();

    /**
     * Returns {@code true} if the plugin is using a local H2 database.
     * When {@code true} the Plugin Messaging Channel bridge is active and
     * bans are synchronized to the proxy in real-time.
     *
     * @return {@code true} for H2 (local), {@code false} for MySQL/shared
     */
    boolean isLocalDatabase();

    // =========================================================================
    //  External Integrations
    // =========================================================================

    /**
     * Parses and processes a plain-text punishment form generated by an external plugin.
     *
     * <p>The text payload must contain key-value pairs (e.g. Username: Player).
     * If parsing succeeds, this method constructs a {@link PunishmentRequest}
     * and delegates to {@link #dispatchPunishment(PunishmentRequest)}.
     *
     * @param formPayload the raw string containing the form data
     * @return a {@link CompletableFuture} with the result (failure if parsing fails)
     */
    CompletableFuture<PunishmentResult> processExternalForm(String formPayload);
}
