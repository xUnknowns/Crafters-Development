package dev.crafters.ads.command;

import org.bukkit.command.CommandSender;

import java.util.Collections;
import java.util.List;

public abstract class SubCommand {

    public abstract String getName();
    
    public abstract String getDescription();
    
    public abstract String getSyntax();
    
    public abstract String getPermission();

    public abstract void execute(CommandSender sender, String[] args);
    
    public List<String> getTabCompletions(CommandSender sender, String[] args) {
        return Collections.emptyList();
    }
}
