package dev.xunknown.crafterslogin.encryption;

import com.comphenix.protocol.PacketType;
import com.comphenix.protocol.ProtocolLibrary;
import com.comphenix.protocol.events.ListenerPriority;
import com.comphenix.protocol.events.PacketAdapter;
import com.comphenix.protocol.events.PacketContainer;
import com.comphenix.protocol.events.PacketEvent;
import com.comphenix.protocol.wrappers.WrappedChatComponent;
import com.comphenix.protocol.wrappers.WrappedGameProfile;
import com.comphenix.protocol.wrappers.WrappedSignedProperty;
import dev.xunknown.crafterslogin.CraftersLogin;
import dev.xunknown.crafterslogin.database.DatabaseManager;
import dev.xunknown.crafterslogin.models.PlayerAccount;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import javax.crypto.Cipher;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.math.BigInteger;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/**
 * LoginPacketListener – Performs a real Mojang session handshake for premium
 * players connecting to a standalone (offline-mode) server with ProtocolLib.
 *
 * ┌─────────────────────────────────────────────────────────────────────────┐
 * │ PREMIUM player flow                                                     │
 * │  1. LOGIN_START  → cancelled (channel suspended via optionAsync),       │
 * │                    RSA key-pair generated, ENCRYPTION_BEGIN sent.       │
 * │  2. ENCRYPTION_RESPONSE → cancelled, sharedSecret decrypted, Mojang    │
 * │                    sessionserver.mojang.com/hasJoined called inline.    │
 * │  2a. Verified   → real MojangProfile cached, LOGIN_START re-injected.  │
 * │  2b. NOT verified → LOGIN_DISCONNECT sent ("use premium client").       │
 * │  3. LOGIN_SUCCESS (outgoing) → GameProfile rewritten with real UUID    │
 * │                    and skin from Mojang. Player auto-logged in.         │
 * ├─────────────────────────────────────────────────────────────────────────┤
 * │ NON-PREMIUM player flow                                                 │
 * │  1. LOGIN_START  → event NOT cancelled; server handles normally.        │
 * └─────────────────────────────────────────────────────────────────────────┘
 *
 * KEY DESIGN NOTE:
 *   optionAsync() is CRITICAL. Without it, ProtocolLib calls our listener on
 *   the Bukkit main thread AFTER Netty already forwarded the packet to the
 *   server's own LoginListener on its Netty thread. This means
 *   event.setCancelled(true) has no effect – the server already processed the
 *   LOGIN_START in offline mode. With optionAsync(), ProtocolLib suspends the
 *   Netty channel while our handler runs, making cancellation actually work.
 *
 * Compatible with Minecraft 1.13 – 1.21.5 via ProtocolLib 5.x.
 */
public class LoginPacketListener extends PacketAdapter {

    private final CraftersLogin plugin;
    private final DatabaseManager database;

    // ── State maps ──────────────────────────────────────────────────────────

    /**
     * Primary key: "ip:port" address string → handshake state.
     * Populated by handleLoginStart, consumed by handleEncryptionResponse.
     */
    private final ConcurrentHashMap<String, PendingVerification> pendingByAddress =
            new ConcurrentHashMap<>();

    /**
     * Fallback key: lowercase username → handshake state.
     * Used when address string is unavailable (rare ProtocolLib edge cases).
     */
    private final ConcurrentHashMap<String, PendingVerification> pendingByName =
            new ConcurrentHashMap<>();

    /**
     * After Mojang verification, the real profile is cached here (keyed by
     * lowercase username) until handleLoginSuccess rewrites LOGIN_SUCCESS.
     */
    private final ConcurrentHashMap<String, MojangProfile> verifiedProfiles =
            new ConcurrentHashMap<>();

    /**
     * Usernames whose LOGIN_START packet we are re-injecting right now.
     * Guards against our listener firing again on the injected packet.
     */
    private final Set<String> reinjecting = ConcurrentHashMap.newKeySet();

    // ─────────────────────────────────────────────────────────────────────────

    @SuppressWarnings("null")
    public LoginPacketListener(CraftersLogin plugin) {
        // optionAsync() is the critical flag: it suspends the Netty channel
        // while our handler runs, so event.setCancelled(true) actually works
        // for Login-phase packets.
        super(params()
                .plugin(plugin)
                .listenerPriority(ListenerPriority.HIGH)
                .types(PacketType.Login.Client.START,
                       PacketType.Login.Client.ENCRYPTION_BEGIN,
                       PacketType.Login.Server.SUCCESS)
                .optionAsync());

        this.plugin   = plugin;
        this.database = plugin.getDatabase();

        // Purge stale pending entries every 30 s (handles dropped connections).
        Bukkit.getScheduler().runTaskTimerAsynchronously(plugin,
                () -> {
                    pendingByAddress.entrySet().removeIf(e -> e.getValue().isExpired());
                    pendingByName   .entrySet().removeIf(e -> e.getValue().isExpired());
                },
                600L, 600L);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Packet routing
    // ─────────────────────────────────────────────────────────────────────────

    @Override
    public void onPacketReceiving(PacketEvent event) {
        // With optionAsync() this already runs on an async thread.
        // The Netty channel is suspended until this method returns.
        try {
            if (event.getPacketType() == PacketType.Login.Client.START) {
                handleLoginStart(event);
            } else if (event.getPacketType() == PacketType.Login.Client.ENCRYPTION_BEGIN) {
                handleEncryptionResponse(event);
            }
        } catch (Exception e) {
            plugin.getLogger().log(Level.WARNING,
                    "[Premium] Unhandled error in LoginPacketListener (receiving)", e);
        }
    }

    @Override
    public void onPacketSending(PacketEvent event) {
        // With optionAsync() this runs async for outgoing packets as well.
        try {
            if (event.getPacketType() == PacketType.Login.Server.SUCCESS) {
                handleLoginSuccess(event);
            }
        } catch (Exception e) {
            plugin.getLogger().log(Level.WARNING,
                    "[Premium] Unhandled error in LoginPacketListener (sending)", e);
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Phase 1 – LOGIN_START (client → server)
    // ─────────────────────────────────────────────────────────────────────────

    private void handleLoginStart(PacketEvent event) {
        // Read the username the client declares from the packet
        String username;
        try {
            username = event.getPacket().getStrings().read(0);
        } catch (Exception e) {
            plugin.getLogger().warning("[Premium] Could not read username from LOGIN_START: "
                    + e.getMessage());
            return; // Don't cancel; let server handle it
        }

        final String usernameLower = username.toLowerCase(Locale.ROOT);

        // Skip if we ourselves re-injected this packet after verification
        if (reinjecting.remove(usernameLower)) {
            return; // Let the server process it normally
        }

        final Player         player         = event.getPlayer();
        final String         addressKey     = safeAddressKey(player);

        plugin.getLogger().info("[Premium] LOGIN_START: " + username + " (addr=" + addressKey + ")");

        // DB check is done INLINE here because we are already on an async
        // thread (optionAsync). No need for runTaskAsynchronously.
        try {
            Optional<PlayerAccount> accountOpt = database.getAccountByUsername(username);

            boolean isPremium = accountOpt.isPresent()
                    && accountOpt.get().isPremium()
                    && accountOpt.get().getMojangUuid() != null;

            plugin.getLogger().info("[Premium] DB check for " + username
                    + " → isPremium=" + isPremium
                    + (accountOpt.isPresent() ? " (account found)" : " (account NOT found)"));

            if (!isPremium) {
                // Not premium: do NOT cancel the event.
                // The server will handle it normally (offline mode: register/login).
                return;
            }

            // ── Premium account detected: start handshake ─────────────────
            plugin.getLogger().info("[Premium] Initiating session verification for "
                    + username + " (IP: " + addressKey + ")");

            KeyPair keyPair   = generateKeyPair();
            byte[]  verifyTok = generateVerifyToken();

            PacketContainer originalPacket = event.getPacket().deepClone();
            PendingVerification state = new PendingVerification(
                    keyPair, verifyTok, addressKey, originalPacket, usernameLower);

            // Store by address (primary) and by name (fallback)
            if (!addressKey.equals("UNKNOWN")) {
                pendingByAddress.put(addressKey, state);
            }
            pendingByName.put(usernameLower, state);

            // Cancel the original LOGIN_START.
            // With optionAsync, the channel is suspended, so this ACTUALLY works.
            event.setCancelled(true);

            // Send the RSA challenge. The channel is suspended here so the client
            // will buffer this and process it once the channel resumes.
            sendEncryptionRequest(player, keyPair.getPublic().getEncoded(), verifyTok);

        } catch (Exception e) {
            plugin.getLogger().log(Level.WARNING,
                    "[Premium] Error during LOGIN_START for " + username
                            + " – letting player through without handshake", e);
            // On error: do NOT cancel; let server handle normally
            pendingByAddress.remove(addressKey);
            pendingByName   .remove(usernameLower);
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Phase 2 – ENCRYPTION_RESPONSE (client → server)
    // ─────────────────────────────────────────────────────────────────────────

    private void handleEncryptionResponse(PacketEvent event) {
        final Player player     = event.getPlayer();
        final String addressKey = safeAddressKey(player);

        // Always cancel: we handle encryption ourselves and never enable
        // server-side AES (the server stays in offline-mode throughout).
        event.setCancelled(true);

        // Look up pending state by address, then by name, then by IP prefix
        PendingVerification state = pendingByAddress.remove(addressKey);
        if (state != null) {
            pendingByName.remove(state.username);
        } else {
            // Fallback: scan by IP prefix (port may differ in rare reconnects)
            String ipOnly = addressKey.contains(":")
                    ? addressKey.substring(0, addressKey.lastIndexOf(':'))
                    : addressKey;
            for (java.util.Map.Entry<String, PendingVerification> entry : pendingByName.entrySet()) {
                if (!entry.getValue().isExpired()
                        && entry.getValue().ip.startsWith(ipOnly)) {
                    state = pendingByName.remove(entry.getKey());
                    plugin.getLogger().info("[Premium] Recovered state via IP prefix for "
                            + entry.getKey());
                    break;
                }
            }
        }

        if (state == null || state.isExpired()) {
            plugin.getLogger().warning(
                    "[Premium] ENCRYPTION_RESPONSE with no pending state for " + addressKey
                            + " – disconnecting.");
            sendDisconnect(player, getMsg("premium.standalone.auth-error"));
            return;
        }

        final String username      = state.username;
        final String usernameLower = username.toLowerCase(Locale.ROOT);

        // ── Read encrypted byte arrays from the response packet ───────────
        final byte[] encryptedSecret;
        final byte[] encryptedToken;

        try {
            encryptedSecret = event.getPacket().getByteArrays().read(0);
            byte[] tokenTmp = null;
            try {
                tokenTmp = event.getPacket().getByteArrays().read(1);
            } catch (Exception ignored) {
                // 1.19+ salt-sig mode: no encrypted token field
            }
            encryptedToken = tokenTmp;
        } catch (Exception e) {
            plugin.getLogger().warning(
                    "[Premium] Cannot read ENCRYPTION_RESPONSE for " + username
                            + ": " + e.getMessage());
            sendDisconnect(player, getMsg("premium.standalone.auth-error"));
            return;
        }

        // All crypto + network I/O runs inline here (we are already async via optionAsync).
        try {
            // ── 1. Decrypt the shared secret with our RSA private key ────
            Cipher rsa = Cipher.getInstance("RSA");
            rsa.init(Cipher.DECRYPT_MODE, state.keyPair.getPrivate());
            byte[] sharedSecret = rsa.doFinal(encryptedSecret);

            // ── 2. Verify the challenge token (skip in 1.19+ salt-sig mode) ──
            if (encryptedToken != null) {
                rsa.init(Cipher.DECRYPT_MODE, state.keyPair.getPrivate());
                byte[] decryptedToken = rsa.doFinal(encryptedToken);
                if (!Arrays.equals(decryptedToken, state.verifyToken)) {
                    plugin.getLogger().warning(
                            "[Premium] Verify-token mismatch for " + username
                                    + " – likely a cracked/modified client.");
                    sendDisconnect(player, getMsg("premium.standalone.not-verified"));
                    return;
                }
            }

            // ── 3. Compute the Minecraft server-id hash ─────────────────
            String serverIdHash = computeServerIdHash(
                    "", sharedSecret, state.keyPair.getPublic().getEncoded());

            // ── 4. Call Mojang session server (blocking HTTP, we are async) ──
            MojangProfile mojangProfile = callHasJoined(username, serverIdHash);

            if (mojangProfile == null) {
                plugin.getLogger().info(
                        "[Premium] Mojang rejected session for " + username
                                + " – treating as cracked client.");
                sendDisconnect(player, getMsg("premium.standalone.not-verified"));
                return;
            }

            // ── 5. Session verified ✓ ────────────────────────────────────
            plugin.getLogger().info(
                    "[Premium] ✓ Session verified for " + username
                            + "  Mojang UUID: " + mojangProfile.uuid);

            // Cache the real profile so handleLoginSuccess can rewrite it
            verifiedProfiles.put(usernameLower, mojangProfile);

            // Mark so PlayerJoinListener grants auto-login
            plugin.markPremiumAuthenticatedByName(username);

            // Re-inject the original LOGIN_START so the server sends LOGIN_SUCCESS,
            // which we intercept in handleLoginSuccess to swap in the real profile.
            reinjectLoginStart(player, state.originalLoginStart, usernameLower);

        } catch (Exception e) {
            plugin.getLogger().log(Level.WARNING,
                    "[Premium] Error during session verification for " + username, e);
            sendDisconnect(player, getMsg("premium.standalone.auth-error"));
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Phase 3 – LOGIN_SUCCESS (server → client)
    // Rewrite the offline GameProfile with the real Mojang UUID + skin.
    // ─────────────────────────────────────────────────────────────────────────

    private void handleLoginSuccess(PacketEvent event) {
        WrappedGameProfile offlineProfile;
        try {
            offlineProfile = event.getPacket().getGameProfiles().read(0);
        } catch (Exception e) {
            return; // Field not present on this MC version
        }

        if (offlineProfile == null) return;

        String name = offlineProfile.getName();
        if (name == null || name.isEmpty()) return;

        MojangProfile mojangProfile = verifiedProfiles.remove(name.toLowerCase(Locale.ROOT));
        if (mojangProfile == null) return; // Not a verified premium player

        plugin.getLogger().info("[Premium] Rewriting LOGIN_SUCCESS profile for "
                + name + " → UUID " + mojangProfile.uuid);

        // Build a new WrappedGameProfile with the real UUID and name
        WrappedGameProfile realProfile = new WrappedGameProfile(mojangProfile.uuid, mojangProfile.name);

        // Inject skin / cape properties
        for (String[] prop : mojangProfile.properties) {
            String propName  = prop[0];
            String propValue = prop[1];
            String propSig   = (prop.length > 2 && prop[2] != null) ? prop[2] : "";
            try {
                realProfile.getProperties().put(propName,
                        WrappedSignedProperty.fromValues(propName, propValue, propSig));
            } catch (Exception e) {
                plugin.getLogger().warning("[Premium] Could not inject property '"
                        + propName + "' for " + name + ": " + e.getMessage());
            }
        }

        try {
            event.getPacket().getGameProfiles().write(0, realProfile);
        } catch (Exception e) {
            plugin.getLogger().warning("[Premium] Could not rewrite GameProfile in LOGIN_SUCCESS for "
                    + name + ": " + e.getMessage());
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Helpers – network / packet
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Re-inject the original LOGIN_START packet into the server pipeline.
     * filters=false → ProtocolLib skips all listeners, preventing recursion.
     */
    private void reinjectLoginStart(Player player, PacketContainer original,
                                    String usernameLower) {
        reinjecting.add(usernameLower);
        try {
            ProtocolLibrary.getProtocolManager()
                    .receiveClientPacket(player, original, false);
        } catch (Exception e) {
            reinjecting.remove(usernameLower);
            plugin.getLogger().warning("[Premium] Failed to re-inject LOGIN_START for "
                    + usernameLower + ": " + e.getMessage());
        }
    }

    /**
     * Send a Login Encryption Request (SERVER → CLIENT) to the connecting player.
     * Server ID is always empty string in modern Minecraft.
     */
    private void sendEncryptionRequest(Player player, byte[] publicKey, byte[] verifyToken) {
        try {
            PacketContainer pkt =
                    new PacketContainer(PacketType.Login.Server.ENCRYPTION_BEGIN);

            pkt.getStrings().write(0, "");
            pkt.getByteArrays().write(0, publicKey);
            pkt.getByteArrays().write(1, verifyToken);

            // Minecraft 1.20.5+ added a "shouldAuthenticate" boolean.
            // Safely ignored on earlier versions.
            try { pkt.getBooleans().write(0, true); } catch (Exception ignored) {}

            ProtocolLibrary.getProtocolManager().sendServerPacket(player, pkt);
            plugin.getLogger().info("[Premium] ENCRYPTION_BEGIN sent to " + player.getName());

        } catch (Exception e) {
            plugin.getLogger().log(Level.WARNING,
                    "[Premium] Failed to send ENCRYPTION_BEGIN to " + player.getName(), e);
            throw new RuntimeException("Could not send encryption request", e);
        }
    }

    /**
     * Send a Login Disconnect packet with a plain-text message.
     * Falls back to Player#kickPlayer if the packet send fails.
     */
    private void sendDisconnect(Player player, String message) {
        try {
            PacketContainer pkt =
                    new PacketContainer(PacketType.Login.Server.DISCONNECT);
            pkt.getChatComponents().write(0, WrappedChatComponent.fromText(message));
            ProtocolLibrary.getProtocolManager().sendServerPacket(player, pkt);
        } catch (Exception e) {
            try { player.kickPlayer(message); } catch (Exception ignored) {}
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Helpers – cryptography / Mojang API
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Minecraft server-id hash (wiki.vg):
     *   SHA-1( serverId-bytes + sharedSecret + publicKey-DER )
     * Result is BigInteger#toString(16), may start with "-" for negative values.
     */
    private static String computeServerIdHash(String serverId,
                                              byte[] sharedSecret,
                                              byte[] publicKey)
            throws NoSuchAlgorithmException {
        MessageDigest sha1 = MessageDigest.getInstance("SHA-1");
        sha1.update(serverId.getBytes(StandardCharsets.ISO_8859_1));
        sha1.update(sharedSecret);
        sha1.update(publicKey);
        return new BigInteger(sha1.digest()).toString(16);
    }

    /**
     * Calls Mojang's hasJoined endpoint and returns a parsed {@link MojangProfile}
     * on success, or {@code null} on failure / rejection.
     *
     * This method is BLOCKING. It is called inline from the optionAsync handler,
     * so blocking here is intentional and correct – we are already off the main thread.
     */
    private MojangProfile callHasJoined(String username, String serverIdHash) {
        try {
            String urlStr = "https://sessionserver.mojang.com/session/minecraft/hasJoined"
                    + "?username=" + URLEncoder.encode(username, StandardCharsets.UTF_8)
                    + "&serverId=" + URLEncoder.encode(serverIdHash, StandardCharsets.UTF_8);

            HttpURLConnection conn =
                    (HttpURLConnection) new URL(urlStr).openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(5_000);
            conn.setReadTimeout(5_000);
            conn.setRequestProperty("User-Agent", "CraftersLogin/2.1");

            int code = conn.getResponseCode();
            if (code == 204 || code == 401) return null;
            if (code != 200) {
                plugin.getLogger().warning("[Premium] Mojang hasJoined returned HTTP "
                        + code + " for " + username);
                return null;
            }

            StringBuilder sb = new StringBuilder();
            try (BufferedReader br =
                         new BufferedReader(new InputStreamReader(conn.getInputStream()))) {
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
            }

            MojangProfile profile = MojangProfile.parseFromJson(sb.toString());
            if (profile == null) {
                plugin.getLogger().warning("[Premium] Failed to parse hasJoined JSON for "
                        + username + ": " + sb);
            }
            return profile;

        } catch (Exception e) {
            plugin.getLogger().warning("[Premium] Error calling Mojang hasJoined for "
                    + username + ": " + e.getMessage());
            return null;
        }
    }

    /** Generate a fresh 1024-bit RSA key pair (same size Minecraft uses). */
    private static KeyPair generateKeyPair() throws NoSuchAlgorithmException {
        KeyPairGenerator gen = KeyPairGenerator.getInstance("RSA");
        gen.initialize(1024);
        return gen.generateKeyPair();
    }

    /** Generate a cryptographically random 4-byte verify token. */
    private static byte[] generateVerifyToken() {
        byte[] token = new byte[4];
        new SecureRandom().nextBytes(token);
        return token;
    }

    /**
     * Returns a stable string key for the player's TCP connection.
     * Format: "/ip:port" (e.g. "/45.232.32.56:49078").
     * Returns "UNKNOWN" if the address is unavailable.
     */
    private static String safeAddressKey(Player player) {
        try {
            InetSocketAddress addr = player.getAddress();
            if (addr != null) return addr.toString();
        } catch (Exception ignored) {}
        return "UNKNOWN";
    }

    /** Retrieve a message from the main plugin's MessageManager safely. */
    private String getMsg(String key) {
        try {
            return plugin.getMessageManager().getMessageNoPrefix(key);
        } catch (Exception e) {
            return "§cPremium authentication error. Please reconnect.";
        }
    }
}