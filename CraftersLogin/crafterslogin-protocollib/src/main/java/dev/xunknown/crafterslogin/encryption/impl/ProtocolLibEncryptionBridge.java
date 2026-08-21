package dev.xunknown.crafterslogin.encryption.impl;

import com.comphenix.protocol.ProtocolLibrary;
import com.comphenix.protocol.ProtocolManager;
import dev.xunknown.crafterslogin.CraftersLogin;
import dev.xunknown.crafterslogin.encryption.EncryptionBridge;
import dev.xunknown.crafterslogin.encryption.LoginPacketListener;

import java.util.logging.Level;

public class ProtocolLibEncryptionBridge implements EncryptionBridge {
    private final CraftersLogin plugin;
    private final ProtocolManager protocolManager;
    private LoginPacketListener listener;

    public ProtocolLibEncryptionBridge(CraftersLogin plugin) {
        this.plugin = plugin;
        this.protocolManager = ProtocolLibrary.getProtocolManager();
    }

    @Override
    public void enable() {
        try {
            listener = new dev.xunknown.crafterslogin.encryption.LoginPacketListener(plugin);
            protocolManager.addPacketListener(listener);
            plugin.getLogger().info("ProtocolLib premium profile listener registered.");
        } catch (Exception e) {
            plugin.getLogger().log(Level.WARNING, "Failed to register ProtocolLib listener", e);
        }
    }

    @Override
    public void disable() {
        try {
            if (listener != null) protocolManager.removePacketListener(listener);
        } catch (Exception ignored) {}
    }
}
