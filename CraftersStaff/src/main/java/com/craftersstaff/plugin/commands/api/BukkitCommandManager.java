package com.craftersstaff.plugin.commands.api;

import com.craftersstaff.plugin.CraftersStaffPlugin;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabCompleter;

@Singleton
public class BukkitCommandManager implements CommandManager {

    private final CraftersStaffPlugin plugin;

    @Inject
    public BukkitCommandManager(CraftersStaffPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public void registerCommand(String name, CommandExecutor command) {
        PluginCommand pluginCommand = plugin.getCommand(name);
        if (pluginCommand != null) {
            pluginCommand.setExecutor(command);
            if (command instanceof TabCompleter) {
                pluginCommand.setTabCompleter((TabCompleter) command);
            }
            plugin.getLogger().info("Registrado comando inyectado: /" + name);
        } else {
            plugin.getLogger().warning("No se pudo registrar el comando /" + name + " (Asegurate de que este en el plugin.yml)");
        }
    }
}
