package com.craftersstaff.plugin.commands.api;

import org.bukkit.command.CommandExecutor;

public interface CommandManager {
    /**
     * Registra un comando en el servidor.
     * @param name Nombre del comando (declarado en plugin.yml)
     * @param command Instancia del comando (Inyectada por Guice)
     */
    void registerCommand(String name, CommandExecutor command);
}
