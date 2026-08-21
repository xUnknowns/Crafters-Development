package dev.xunknown.craftersfastauth.listener;

/*
 * Adapted from FastLogin ProtocolLibLoginSource (MIT License)
 * Copyright (c) 2015-2024 games647 and contributors
 *
 * Handles sending the ENCRYPTION_REQUEST packet to trigger online-mode for a single player.
 */

import com.comphenix.protocol.ProtocolLibrary;
import com.comphenix.protocol.ProtocolManager;
import com.comphenix.protocol.events.PacketContainer;
import com.comphenix.protocol.reflect.StructureModifier;
import com.comphenix.protocol.wrappers.WrappedChatComponent;
import dev.xunknown.craftersfastauth.crypto.ClientPublicKey;
import dev.xunknown.craftersfastauth.crypto.EncryptionUtil;
import org.bukkit.entity.Player;

import java.net.InetSocketAddress;
import java.security.PublicKey;
import java.util.Random;

import static com.comphenix.protocol.PacketType.Login.Server.DISCONNECT;
import static com.comphenix.protocol.PacketType.Login.Server.ENCRYPTION_BEGIN;

/**
 * Responsible for sending the Encryption Request packet to the client,
 * which signals the client to switch to online-mode encryption for this session.
 */
public class LoginSource {

    private final Player player;
    private final Random random;
    private final PublicKey serverPublicKey;
    private final ClientPublicKey clientKey;

    private byte[] verifyToken;

    public LoginSource(Player player, Random random, PublicKey serverPublicKey, ClientPublicKey clientKey) {
        this.player = player;
        this.random = random;
        this.serverPublicKey = serverPublicKey;
        this.clientKey = clientKey;
    }

    /**
     * Sends the Encryption Request packet to the client.
     * After this, the client will respond with ENCRYPTION_BEGIN.
     * @return the randomly generated serverId sent to the client
     */
    public String enableOnlineMode() {
        verifyToken = EncryptionUtil.generateVerifyToken(random);
        String serverId = Long.toString(random.nextLong(), 16);

        /*
         * Packet: https://wiki.vg/Protocol#Encryption_Request
         * ServerID = random 20 char string
         * PublicKey = server RSA public key (encoded)
         * VerifyToken = 4 random bytes
         */
        PacketContainer packet = new PacketContainer(ENCRYPTION_BEGIN);
        packet.getStrings().write(0, serverId); // ServerID

        StructureModifier<PublicKey> keyModifier = packet.getSpecificModifier(PublicKey.class);
        int verifyField = 0;
        if (keyModifier.getFields().isEmpty()) {
            // Since 1.16.4 public key is a raw byte array
            packet.getByteArrays().write(0, serverPublicKey.getEncoded());
            verifyField++;
        } else {
            keyModifier.write(0, serverPublicKey);
        }

        packet.getByteArrays().write(verifyField, verifyToken);
        // shouldAuthenticate field (present since 1.19.3)
        packet.getBooleans().writeSafely(0, true);

        ProtocolLibrary.getProtocolManager().sendServerPacket(player, packet);
        return serverId;
    }

    /**
     * Kick the player at login state (before play state begins).
     */
    @SuppressWarnings("deprecation")
    public void kick(String message) {
        ProtocolManager pm = ProtocolLibrary.getProtocolManager();
        PacketContainer kickPacket = new PacketContainer(DISCONNECT);
        kickPacket.getChatComponents().write(0, WrappedChatComponent.fromText(message));
        try {
            pm.sendServerPacket(player, kickPacket);
        } finally {
            player.kickPlayer("Disconnect");
        }
    }

    public InetSocketAddress getAddress() {
        return player.getAddress();
    }

    public byte[] getVerifyToken() {
        return verifyToken != null ? verifyToken.clone() : new byte[0];
    }

    public ClientPublicKey getClientPublicKey() {
        return clientKey;
    }
}
