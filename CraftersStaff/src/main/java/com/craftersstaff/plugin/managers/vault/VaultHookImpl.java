package com.craftersstaff.plugin.managers.vault;

import net.milkbowl.vault.chat.Chat;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.plugin.RegisteredServiceProvider;

public class VaultHookImpl implements IVaultHook {

    private Economy economy;
    private Chat chat;

    public VaultHookImpl() {
        setupEconomy();
        setupChat();
    }

    private void setupEconomy() {
        RegisteredServiceProvider<Economy> rsp = Bukkit.getServer().getServicesManager().getRegistration(Economy.class);
        if (rsp != null) {
            economy = rsp.getProvider();
        }
    }

    private void setupChat() {
        RegisteredServiceProvider<Chat> rsp = Bukkit.getServer().getServicesManager().getRegistration(Chat.class);
        if (rsp != null) {
            chat = rsp.getProvider();
        }
    }

    @SuppressWarnings("deprecation")
    @Override
    public double getBalance(String playerName) {
        if (economy != null) {
            OfflinePlayer offlinePlayer = Bukkit.getOfflinePlayer(playerName);
            if (economy.hasAccount(offlinePlayer)) {
                return economy.getBalance(offlinePlayer);
            }
        }
        return 0.0;
    }

    @SuppressWarnings("deprecation")
    @Override
    public String getRank(String playerName) {
        if (chat != null) {
            OfflinePlayer offlinePlayer = Bukkit.getOfflinePlayer(playerName);
            // Default world is often null for global rank
            return chat.getPrimaryGroup(null, offlinePlayer);
        }
        return "None";
    }

    @Override
    public String getPrefix(org.bukkit.entity.Player player) {
        if (chat != null) {
            try {
                String prefix = chat.getPlayerPrefix(player);
                if (prefix != null) return prefix;
            } catch (Exception e) {}
        }
        return "";
    }
}
