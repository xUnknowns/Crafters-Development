package dev.xunknown.crafterslogin.commands;

import com.google.inject.Inject;
import dev.xunknown.crafterslogin.CraftersLogin;
import dev.xunknown.crafterslogin.managers.SpawnManager;
import dev.xunknown.crafterslogin.models.SpawnType;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class SpawnCommand {
    private final CraftersLogin plugin;
    private final SpawnManager spawnManager;

    @Inject
    public SpawnCommand(CraftersLogin plugin, SpawnManager spawnManager) {
        this.plugin = plugin;
        this.spawnManager = spawnManager;
    }

    public boolean execute(CommandSender sender, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(plugin.getMessageManager().getMessage("admin.player-only"));
            return true;
        }
        
        Player player = (Player) sender;

        if (args.length < 2) { // args[0] is "spawn"
            sendHelp(player);
            return true;
        }

        String action = args[1].toLowerCase();

        if (action.equals("list")) {
            player.sendMessage(plugin.getMessageManager().getMessageNoPrefix("spawn.list-header"));
            for (SpawnType type : SpawnType.values()) {
                String status = spawnManager.hasSpawn(type) ? "§aCONFIGURED" : "§cNOT SET";
                String msg = plugin.getMessageManager().getMessageNoPrefix("spawn.list-format", 
                    "spawn_type", type.name(),
                    "description", type.getDescription(),
                    "status", status);
                player.sendMessage(msg);
            }
            return true;
        }

        if (args.length < 3) {
            sendHelp(player);
            return true;
        }

        SpawnType type;
        try {
            // Support friendly names: firstjoin -> FIRST_JOIN
            String rawType = args[2].toUpperCase().replace("FIRSTJOIN", "FIRST_JOIN");
            type = SpawnType.valueOf(rawType);
        } catch (IllegalArgumentException e) {
            player.sendMessage(plugin.getMessageManager().getMessage("spawn.invalid-type"));
            return true;
        }

        switch (action) {
            case "set":
                spawnManager.setSpawn(type, player.getLocation());
                player.sendMessage(plugin.getMessageManager().getMessage("spawn.set-success", "spawn_type", type.name()));
                break;
            case "unset":
                spawnManager.unsetSpawn(type);
                player.sendMessage(plugin.getMessageManager().getMessage("spawn.unset-success", "spawn_type", type.name()));
                break;
            case "teleport":
                if (!spawnManager.hasSpawn(type)) {
                    player.sendMessage(plugin.getMessageManager().getMessage("spawn.not-found", "spawn_type", type.name()));
                } else {
                    spawnManager.teleportToSpawn(player, type);
                    player.sendMessage(plugin.getMessageManager().getMessage("spawn.teleport-success", "spawn_type", type.name()));
                }
                break;
            default:
                sendHelp(player);
                break;
        }

        return true;
    }
    
    private void sendHelp(Player player) {
        player.sendMessage(plugin.getMessageManager().colorize("&cUsage: /crafterslogin spawn <set|unset|teleport|list> <JOIN|FIRST_JOIN|AUTH|RESPAWN>"));
    }
}
