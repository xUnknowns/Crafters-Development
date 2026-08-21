package com.github.games647.fastlogin.bukkit;

import org.bukkit.plugin.java.JavaPlugin;
import com.github.games647.fastlogin.core.FastLoginCore;
import org.bukkit.entity.Player;
import org.bukkit.command.CommandSender;

public class FastLoginBukkit extends JavaPlugin {
    public FastLoginCore<Player, CommandSender, FastLoginBukkit> getCore() {
        return null;
    }
}
