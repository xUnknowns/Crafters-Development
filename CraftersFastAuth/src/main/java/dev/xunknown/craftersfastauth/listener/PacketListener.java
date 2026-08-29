package dev.xunknown.craftersfastauth.listener;

/*
 * Adapted from FastLogin ProtocolLibListener (MIT License)
 * Copyright (c) 2015-2024 games647 and contributors
 *
 * Intercepts LOGIN_START and ENCRYPTION_BEGIN packets from connecting players.
 */

import com.comphenix.protocol.PacketType;
import com.comphenix.protocol.ProtocolLibrary;
import com.comphenix.protocol.events.PacketAdapter;
import com.comphenix.protocol.events.PacketContainer;
import com.comphenix.protocol.events.PacketEvent;
import com.comphenix.protocol.reflect.FuzzyReflection;
import com.comphenix.protocol.utility.MinecraftVersion;
import com.comphenix.protocol.wrappers.BukkitConverters;
import com.comphenix.protocol.wrappers.WrappedGameProfile;
import com.comphenix.protocol.wrappers.WrappedProfilePublicKey.WrappedProfileKeyData;
import dev.xunknown.craftersfastauth.CraftersFastAuth;
import dev.xunknown.craftersfastauth.crypto.ClientPublicKey;
import dev.xunknown.craftersfastauth.crypto.EncryptionUtil;
import dev.xunknown.craftersfastauth.session.PremiumSession;
import dev.xunknown.craftersfastauth.task.NameCheckTask;
import dev.xunknown.craftersfastauth.task.VerifyEncryptionTask;
import org.bukkit.entity.Player;

import java.net.InetSocketAddress;
import java.security.KeyPair;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.util.Optional;
import java.util.function.Function;

import static com.comphenix.protocol.PacketType.Login.Client.ENCRYPTION_BEGIN;
import static com.comphenix.protocol.PacketType.Login.Client.START;

public class PacketListener extends PacketAdapter {

    private final CraftersFastAuth plugin;
    private final SecureRandom random = new SecureRandom();
    private final KeyPair keyPair;

    @SuppressWarnings("null")
    public PacketListener(CraftersFastAuth plugin) {
        super(params()
                .plugin(plugin)
                .types(START, ENCRYPTION_BEGIN)
                .optionAsync());
        this.plugin = plugin;
        this.keyPair = EncryptionUtil.generateKeyPair();
    }

    public static void register(CraftersFastAuth plugin) {
        ProtocolLibrary.getProtocolManager()
                .getAsynchronousManager()
                .registerAsyncHandler(new PacketListener(plugin))
                .start();
    }

    @Override
    public void onPacketReceiving(PacketEvent event) {
        if (event.isCancelled() || !plugin.isServerReady()) return;

        Player sender = event.getPlayer();
        PacketType type = resolveType(event.getPacketType());

        plugin.getLogger().info("[Packet] Incoming " + type + " from " + sender.getName());

        if (type == START) {
            onLoginStart(event, sender);
        } else if (type == ENCRYPTION_BEGIN) {
            onEncryptionBegin(event, sender);
        }
    }

    // ── LOGIN_START handler ────────────────────────────────────────────────────

    private void onLoginStart(PacketEvent event, Player player) {
        PacketContainer packet = event.getPacket();
        String username = getUsername(packet);
        InetSocketAddress address = player.getAddress();

        // Clear any stale session from previous connection attempts
        plugin.removeSession(address);

        // Read client public key (1.19 - 1.19.2 only; 1.19.3+ sends it separately)
        Optional<ClientPublicKey> clientKey = Optional.empty();
        if (!new MinecraftVersion(1, 19, 3).atOrAbove() && new MinecraftVersion(1, 19, 0).atOrAbove()) {
            Optional<Optional<WrappedProfileKeyData>> profileKey = packet
                    .getOptionals(BukkitConverters.getWrappedPublicKeyDataConverter())
                    .optionRead(0);
            clientKey = profileKey.flatMap(Function.identity()).flatMap(data ->
                    Optional.of(ClientPublicKey.of(data.getExpireTime(), data.getKey(), data.getSignature()))
            );
        }

        PublicKey serverPubKey = keyPair.getPublic();
        LoginSource source = new LoginSource(player, random, serverPubKey, clientKey.orElse(null));

        event.getAsyncMarker().incrementProcessingDelay();

        Runnable nameCheck = new NameCheckTask(plugin, player, username, event, source);
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, nameCheck);
    }

    // ── ENCRYPTION_BEGIN handler ──────────────────────────────────────────────

    @SuppressWarnings("deprecation")
    private void onEncryptionBegin(PacketEvent event, Player player) {
        byte[] sharedSecret = event.getPacket().getByteArrays().read(0);

        PremiumSession session = plugin.getSession(player.getAddress());
        if (session == null) {
            plugin.getLogger().warning("[Packet] No session for encryption response from " + player.getAddress());
            player.kickPlayer("§cInvalid login state.");
            return;
        }

        // Verify the nonce to confirm we're talking to the same player
        if (!verifyNonce(player, event.getPacket(), session)) {
            player.kickPlayer("§cInvalid verify token.");
            return;
        }

        event.getAsyncMarker().incrementProcessingDelay();

        Runnable verifyTask = new VerifyEncryptionTask(plugin, event, player, session, sharedSecret, keyPair);
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, verifyTask);
    }

    // ── Nonce verification ────────────────────────────────────────────────────

    private boolean verifyNonce(Player player, PacketContainer packet, PremiumSession session) {
        try {
            byte[] expected = session.getVerifyToken();

            if (new MinecraftVersion(1, 19, 0).atOrAbove()
                    && !new MinecraftVersion(1, 19, 3).atOrAbove()) {
                // 1.19 - 1.19.2: either nonce or signature depending on client key presence
                @SuppressWarnings("unchecked")
                com.mojang.datafixers.util.Either<byte[], ?> either =
                        (com.mojang.datafixers.util.Either<byte[], ?>) packet.getSpecificModifier(com.mojang.datafixers.util.Either.class).read(0);

                ClientPublicKey clientKey = session.getClientPublicKey();
                if (clientKey == null) {
                    Optional<byte[]> left = either.left();
                    return left.isPresent() && EncryptionUtil.verifyNonce(expected, keyPair.getPrivate(), left.get());
                } else {
                    Optional<?> optSig = either.right();
                    if (optSig.isEmpty()) return false;
                    Object sigData = optSig.get();
                    long salt = FuzzyReflection.getFieldValue(sigData, Long.TYPE, true);
                    byte[] sig = FuzzyReflection.getFieldValue(sigData, byte[].class, true);
                    return EncryptionUtil.verifySignedNonce(expected, clientKey.key(), salt, sig);
                }
            } else {
                // 1.13 - 1.18.x and 1.19.3+: simple encrypted nonce
                byte[] nonce = packet.getByteArrays().read(1);
                return EncryptionUtil.verifyNonce(expected, keyPair.getPrivate(), nonce);
            }
        } catch (Exception ex) {
            plugin.getLogger().warning("[Packet] Nonce verification error for " + player.getName()
                    + ": " + ex.getMessage());
            return false;
        }
    }

    // ── Utilities ─────────────────────────────────────────────────────────────

    /** Resolve dynamic packet types (fixes ProtocolLib bug with 1.20.4). */
    private PacketType resolveType(PacketType type) {
        if (type.isDynamic()) {
            String name = type.getPacketClass().getName();
            if (name.endsWith("ServerboundHelloPacket")) return START;
            if (name.endsWith("ServerboundKeyPacket"))  return ENCRYPTION_BEGIN;
        }
        return type;
    }

    private String getUsername(PacketContainer packet) {
        WrappedGameProfile profile = packet.getGameProfiles().readSafely(0);
        if (profile != null) return profile.getName();
        return packet.getStrings().read(0);
    }
}
