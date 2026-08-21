package dev.xunknown.craftersfastauth.task;

/*
 * Adapted from FastLogin VerifyResponseTask (MIT License)
 * Copyright (c) 2015-2024 games647 and contributors
 *
 * Runs asynchronously when the client responds to the Encryption Request.
 * Verifies the session with Mojang and, if valid, triggers auto-login.
 */

import com.comphenix.protocol.ProtocolLibrary;
import com.comphenix.protocol.events.PacketContainer;
import com.comphenix.protocol.events.PacketEvent;
import com.comphenix.protocol.injector.netty.channel.NettyChannelInjector;
import com.comphenix.protocol.injector.packet.PacketRegistry;
import com.comphenix.protocol.injector.temporary.TemporaryPlayerFactory;
import com.comphenix.protocol.reflect.FuzzyReflection;
import com.comphenix.protocol.reflect.accessors.Accessors;
import com.comphenix.protocol.reflect.accessors.ConstructorAccessor;
import com.comphenix.protocol.reflect.accessors.FieldAccessor;
import com.comphenix.protocol.utility.MinecraftReflection;
import com.comphenix.protocol.utility.MinecraftVersion;
import com.comphenix.protocol.wrappers.BukkitConverters;
import com.comphenix.protocol.wrappers.Converters;
import com.comphenix.protocol.wrappers.WrappedChatComponent;
import com.comphenix.protocol.wrappers.WrappedGameProfile;
import com.comphenix.protocol.wrappers.WrappedProfilePublicKey.WrappedProfileKeyData;
import dev.xunknown.craftersfastauth.CraftersFastAuth;
import dev.xunknown.craftersfastauth.crypto.ClientPublicKey;
import dev.xunknown.craftersfastauth.crypto.EncryptionUtil;
import dev.xunknown.craftersfastauth.session.PremiumSession;
import dev.xunknown.craftersfastauth.mojang.Verification;
import dev.xunknown.craftersfastauth.mojang.MojangResolver;
import org.bukkit.entity.Player;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import java.lang.reflect.Method;
import java.net.InetSocketAddress;
import java.security.GeneralSecurityException;
import java.security.Key;
import java.security.KeyPair;
import java.security.PrivateKey;
import java.util.Arrays;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Logger;

import static com.comphenix.protocol.PacketType.Login.Client.START;
import static com.comphenix.protocol.PacketType.Login.Server.DISCONNECT;

public class VerifyEncryptionTask implements Runnable {

    private static final String ENCRYPTION_CLASS_NAME = "MinecraftEncryption";

    private static Method encryptMethod;
    private static Method encryptKeyMethod;
    private static Method cipherMethod;

    private final CraftersFastAuth plugin;
    private final PacketEvent packetEvent;
    private final Player player;
    private final PremiumSession session;
    private final byte[] sharedSecret;
    private final KeyPair serverKey;

    public VerifyEncryptionTask(CraftersFastAuth plugin, PacketEvent packetEvent,
                                Player player, PremiumSession session,
                                byte[] sharedSecret, KeyPair serverKey) {
        this.plugin = plugin;
        this.packetEvent = packetEvent;
        this.player = player;
        this.session = session;
        this.sharedSecret = Arrays.copyOf(sharedSecret, sharedSecret.length);
        this.serverKey = serverKey;
    }

    @Override
    public void run() {
        try {
            verify();
        } finally {
            // This was a fake encryption packet; cancel it so the server never sees it
            synchronized (packetEvent.getAsyncMarker().getProcessingLock()) {
                packetEvent.setCancelled(true);
            }
            ProtocolLibrary.getProtocolManager()
                    .getAsynchronousManager()
                    .signalPacketTransmission(packetEvent);
        }
    }

    private void verify() {
        Logger log = plugin.getLogger();
        PrivateKey privateKey = serverKey.getPrivate();

        // ── Step 1: Decrypt shared secret ────────────────────────────────────
        SecretKey loginKey;
        try {
            loginKey = EncryptionUtil.decryptSharedKey(privateKey, sharedSecret);
        } catch (GeneralSecurityException ex) {
            kickAndLog("Cannot decrypt shared secret from " + player.getName(), ex.getMessage());
            return;
        }

        // ── Step 2: Enable server-side encryption ────────────────────────────
        try {
            if (!enableEncryption(loginKey)) return;
        } catch (Exception ex) {
            kickAndLog("Cannot enable encryption for " + player.getName(), ex.getMessage());
            return;
        }

        // ── Step 3: Compute serverId hash and verify with Mojang ─────────────
        String serverId = EncryptionUtil.getServerIdHashString(session.getServerId(), loginKey, serverKey.getPublic());
        String requestedUsername = session.getUsername();
        InetSocketAddress socketAddress = player.getAddress();

        try {
            MojangResolver resolver = plugin.getMojangResolver();
            // We pass null for the IP to avoid verification failures if the player is behind a proxy, TCPShield, or NAT
            Optional<Verification> response = resolver.hasJoined(requestedUsername, serverId, null);

            if (response.isPresent()) {
                Verification verification = response.get();
                log.info("[Verify] " + requestedUsername + " has a verified premium account ✓");

                String realUsername = verification.getName();
                if (realUsername == null) {
                    kickAndLog("Username null for verified player " + requestedUsername, "null name from Mojang");
                    return;
                }

                session.setRealUsername(realUsername);
                session.setPremiumUuid(verification.getId());
                session.setVerifiedPremium(true);

                // Set spoofed UUID so the server assigns the premium UUID
                setPremiumUUID(verification.getId());

                // Resend a fake LOGIN_START packet so Bukkit completes the login handshake
                receiveFakeStartPacket(realUsername, session.getClientPublicKey(), verification.getId());

            } else {
                // Mojang rejected the session — player tried to bypass authentication
                log.warning("[Verify] Mojang rejected session for " + requestedUsername
                        + " (" + socketAddress.getAddress() + ")");
                kickPlayer("§cInvalid session. Make sure you are logged in to Minecraft.com");
            }
        } catch (Exception ioEx) {
            kickAndLog("Failed to process Mojang verification for " + requestedUsername, ioEx.getMessage());
        }
    }

    // ── Encryption helpers ─────────────────────────────────────────────────────

    private boolean enableEncryption(SecretKey loginKey) {
        if (encryptKeyMethod == null && encryptMethod == null) {
            Class<?> networkManagerClass = MinecraftReflection.getNetworkManagerClass();
            try {
                encryptKeyMethod = FuzzyReflection.fromClass(networkManagerClass)
                        .getMethodByParameters("a", SecretKey.class);
            } catch (IllegalArgumentException ignored) {
                encryptMethod = FuzzyReflection.fromClass(networkManagerClass)
                        .getMethodByParameters("a", Cipher.class, Cipher.class);
                Class<?> encClass = MinecraftReflection.getMinecraftClass(
                        "util." + ENCRYPTION_CLASS_NAME, ENCRYPTION_CLASS_NAME);
                cipherMethod = FuzzyReflection.fromClass(encClass)
                        .getMethodByParameters("a", int.class, Key.class);
            }
        }

        try {
            Object networkManager = getNetworkManager();
            if (encryptKeyMethod != null) {
                encryptKeyMethod.invoke(networkManager, loginKey);
            } else {
                Object decCipher = cipherMethod.invoke(null, Cipher.DECRYPT_MODE, loginKey);
                Object encCipher = cipherMethod.invoke(null, Cipher.ENCRYPT_MODE, loginKey);
                encryptMethod.invoke(networkManager, decCipher, encCipher);
            }
            return true;
        } catch (Exception ex) {
            kickAndLog("Couldn't enable encryption for " + player.getName(), ex.getMessage());
            return false;
        }
    }

    private Object getNetworkManager() {
        NettyChannelInjector injector = (NettyChannelInjector) Accessors
                .getMethodAccessorOrNull(TemporaryPlayerFactory.class, "getInjectorFromPlayer", Player.class)
                .invoke(null, player);
        FieldAccessor accessor = Accessors.getFieldAccessorOrNull(
                NettyChannelInjector.class, "networkManager", Object.class);
        return accessor.get(injector);
    }

    private void setPremiumUUID(UUID premiumUUID) {
        if (premiumUUID == null) return;
        try {
            Object networkManager = getNetworkManager();
            FieldAccessor accessor = Accessors.getFieldAccessorOrNull(
                    networkManager.getClass(), "spoofedUUID", UUID.class);
            if (accessor != null) accessor.set(networkManager, premiumUUID);
        } catch (Exception ex) {
            plugin.getLogger().warning("[Verify] Could not set premium UUID for " + player.getName()
                    + ": " + ex.getMessage());
        }
    }

    /** Re-inject a fake LOGIN_START packet so Bukkit completes the login as premium player. */
    private void receiveFakeStartPacket(String username, ClientPublicKey clientKey, UUID uuid) {
        PacketContainer startPacket;

        if (new MinecraftVersion(1, 20, 2).atOrAbove()) {
            startPacket = new PacketContainer(START);
            startPacket.getStrings().write(0, username);
            startPacket.getUUIDs().write(0, uuid);

        } else if (new MinecraftVersion(1, 19, 3).atOrAbove()) {
            startPacket = new PacketContainer(START);
            startPacket.getStrings().write(0, username);
            startPacket.getOptionals(Converters.passthrough(UUID.class)).write(0, Optional.of(uuid));

        } else if (new MinecraftVersion(1, 19, 0).atOrAbove()) {
            startPacket = new PacketContainer(START);
            startPacket.getStrings().write(0, username);
            var converter = BukkitConverters.getWrappedPublicKeyDataConverter();
            Optional<WrappedProfileKeyData> wrappedKey = Optional.ofNullable(clientKey)
                    .map(k -> new WrappedProfileKeyData(k.expiry(), k.key(), k.signature()));
            startPacket.getOptionals(converter).write(0, wrappedKey);

        } else {
            WrappedGameProfile fakeProfile = new WrappedGameProfile(UUID.randomUUID(), username);
            Class<?> packetHandleType = PacketRegistry.getPacketClassFromType(START);
            ConstructorAccessor cons = Accessors.getConstructorAccessorOrNull(
                    packetHandleType, fakeProfile.getHandleType());
            startPacket = new PacketContainer(START, cons.invoke(fakeProfile.getHandle()));
        }

        // Inject as if the client sent it — but skip our own listener to avoid loops
        ProtocolLibrary.getProtocolManager().receiveClientPacket(player, startPacket, false);
    }

    // ── Utility ───────────────────────────────────────────────────────────────

    @SuppressWarnings("deprecation")
    private void kickPlayer(String message) {
        PacketContainer kickPacket = new PacketContainer(DISCONNECT);
        kickPacket.getChatComponents().write(0, WrappedChatComponent.fromText(message));
        ProtocolLibrary.getProtocolManager().sendServerPacket(player, kickPacket);
        player.kickPlayer("Disconnect");
    }

    private void kickAndLog(String logMessage, String detail) {
        plugin.getLogger().warning("[Verify] " + logMessage + " — " + detail);
        kickPlayer("§cAn authentication error occurred. Please try again.");
    }
}
