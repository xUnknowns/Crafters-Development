package com.craftersstaff.plugin.managers.vault;

import org.bukkit.entity.Player;

public interface IVaultHook {
    double getBalance(String playerName);
    String getRank(String playerName);
    String getPrefix(Player player);
}
