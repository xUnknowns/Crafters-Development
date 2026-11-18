package com.craftersstaff.plugin.managers;

import com.craftersstaff.plugin.CraftersStaffPlugin;
import com.craftersstaff.plugin.managers.vault.IVaultHook;
import com.craftersstaff.plugin.utils.ConsoleUtil;
import com.google.inject.Inject;
import com.google.inject.Singleton;

@Singleton
public class DependencyManager {

    private final CraftersStaffPlugin plugin;
    private IVaultHook vaultHook;
    private boolean hasVault;

    @Inject
    public DependencyManager(CraftersStaffPlugin plugin) {
        this.plugin = plugin;
        setupVault();
    }

    private void setupVault() {
        if (plugin.getServer().getPluginManager().getPlugin("Vault") == null) {
            hasVault = false;
            return;
        }
        hasVault = true;
        try {
            // Instantiate VaultHookImpl reflectively or directly 
            // as long as Vault is present, the classloader won't throw NoClassDefFoundError
            vaultHook = new com.craftersstaff.plugin.managers.vault.VaultHookImpl();
        } catch (Throwable t) {
            ConsoleUtil.warn(plugin, "Vault is installed but could not be hooked, so economy features stay off: "
                    + t.getMessage());
            hasVault = false;
        }
    }

    public double getBalance(String playerName) {
        if (hasVault && vaultHook != null) {
            return vaultHook.getBalance(playerName);
        }
        return 0.0;
    }

    public String getRank(String playerName) {
        if (hasVault && vaultHook != null) {
            return vaultHook.getRank(playerName);
        }
        return "None";
    }

    public String getPrefix(org.bukkit.entity.Player player) {
        if (hasVault && vaultHook != null) {
            return vaultHook.getPrefix(player);
        }
        return "";
    }

    public boolean hasVault() {
        return hasVault;
    }
}
