package dev.xunknown.craftersban.commands;
import net.kyori.adventure.text.Component;
import com.google.inject.Inject;
import dev.xunknown.craftersban.api.PunishmentRepository;

import dev.xunknown.craftersban.CraftersBan;
import dev.xunknown.craftersban.managers.MessageManager;
import dev.xunknown.craftersban.api.models.PunishmentType;
import java.util.Arrays;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class KickCommand implements CommandExecutor {
    private final CraftersBan plugin;
    private final MessageManager messageManager;
    private final PunishmentRepository punishmentRepository;


    
    @Inject
    public KickCommand(CraftersBan plugin) {
        this.plugin = plugin;
        this.messageManager = plugin.getMessageManager();
                this.punishmentRepository = plugin.getPunishmentRepository();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!dev.xunknown.craftersban.utils.CommandPermissions.has(sender, "craftersban.kick")) {
            messageManager.sendComponent(sender, "errors.no-permission");
            return true;
        }

        boolean silent = false;
        int argOffset = 0;

        if (args.length > 0 && args[0].equalsIgnoreCase("-s")
                && dev.xunknown.craftersban.utils.CommandPermissions.has(sender, "craftersban.silent")) {
            silent = true;
            argOffset = 1;
        }

        if (args.length - argOffset < 1) {
            messageManager.sendComponent(sender, "errors.usage-kick");
            return true;
        }

        String targetName = args[argOffset];
        if (sender instanceof Player && sender.getName().equalsIgnoreCase(targetName)) {
            messageManager.sendComponent(sender, "errors.cannot-punish-self");
            return true;
        }

        Player targetOnline = Bukkit.getPlayerExact(targetName);
        if (targetOnline == null || !targetOnline.isOnline()) {
            messageManager.sendComponent(sender, "errors.player-not-online");
            return true;
        }

        if (plugin.isProtected(targetOnline.getName(), sender)) {
            return true;
        }

        String reason = String.join(" ", Arrays.copyOfRange(args, argOffset + 1, args.length));
        if (reason.matches("\\[\\d+\\]")) {
            int quickId = Integer.parseInt(reason.replaceAll("[\\[\\]]", ""));
            String quickReason = plugin.getConfigManager().getQuickReason(quickId);
            if (quickReason != null) {
                reason = quickReason;
            } else {
                messageManager.sendComponent(sender, "errors.quick-reason-not-found", "%craftersban_id%", String.valueOf(quickId));
                return true;
            }
        }
        if (reason.isEmpty()) {
            reason = plugin.getConfigManager().getDefaultReason();
        }

        dev.xunknown.craftersban.core.models.PunishmentImpl kick = new dev.xunknown.craftersban.core.models.PunishmentImpl();
        kick.setUuid(targetOnline.getUniqueId());
        kick.setName(targetOnline.getName());
        kick.setType(PunishmentType.KICK);
        kick.setReason(reason);
        kick.setStaffUuid(getStaffUUID(sender));
        kick.setStaffName(sender.getName());
        kick.setServer(plugin.getConfigManager().getServerName());
        kick.setDuration(0L);
        kick.setStart(System.currentTimeMillis());
        kick.setEnd(-1L);
        kick.setActive(false);
        kick.setSilent(silent);

        // Calculate type-specific sequential ID before insert
        int nextTypeId = punishmentRepository.getNextTypeId(PunishmentType.KICK, false);
        kick.setTypeId(nextTypeId);

        try {
            int generatedId = punishmentRepository.insert(kick);
            kick.setId(generatedId);
        } catch (Exception exception) {
            messageManager.sendComponent(sender, "errors.database-error");
            plugin.getLogger().severe("Error inserting kick: " + exception.getMessage());
            return true;
        }

        net.kyori.adventure.text.Component kickScreen = messageManager.getKickScreenComponent("kick", kick);
        if (Bukkit.isPrimaryThread()) {
            if (targetOnline.isOnline()) targetOnline.kick(kickScreen);
        } else {
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (targetOnline.isOnline()) targetOnline.kick(kickScreen);
            });
        }

        messageManager.sendComponent(sender, 
            "kick.executor",
            "%craftersban_player%", targetOnline.getName(),
            "%craftersban_reason%", reason,
            "%craftersban_id%", String.valueOf(kick.getTypeId())
        );

        Component staffMessage = messageManager.getComponent(
            "kick.staff-notify",
            "%craftersban_player%", targetOnline.getName(),
            "%craftersban_staff%", sender.getName(),
            "%craftersban_reason%", reason,
            "%craftersban_id%", String.valueOf(kick.getTypeId()),
            "%craftersban_server%", kick.getServer(),
            "%craftersban_server_online%", String.valueOf(Bukkit.getOnlinePlayers().size())
        );

        messageManager.broadcastLocal(
            "kick.broadcast",
            silent,
            "%craftersban_player%", targetOnline.getName(),
            "%craftersban_staff%", sender.getName(),
            "%craftersban_reason%", reason,
            "%craftersban_id%", String.valueOf(kick.getTypeId()),
            "%craftersban_server%", kick.getServer()
        );
        String broadcastMessage = messageManager.buildProxyBroadcast(
            "kick.proxy-broadcast",
            silent,
            "%craftersban_player%", targetOnline.getName(),
            "%craftersban_staff%", sender.getName(),
            "%craftersban_reason%", reason,
            "%craftersban_id%", String.valueOf(kick.getTypeId()),
            "%craftersban_server%", kick.getServer()
        );
        plugin.syncPunishmentApplied(kick, broadcastMessage, staffMessage, "craftersban.notify");

        for (Player online : Bukkit.getOnlinePlayers()) {
            if (dev.xunknown.craftersban.utils.CommandPermissions.has(online, "craftersban.notify")) {
                if (!silent && online.equals(sender)) {
                    continue;
                }
                online.sendMessage(staffMessage);
            }
        }

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> plugin.getPunishmentLogger().log(kick));
        return true;
    }

    private UUID getStaffUUID(CommandSender sender) {
        if (sender instanceof Player) {
            return ((Player) sender).getUniqueId();
        }
        return UUID.fromString("00000000-0000-0000-0000-000000000000");
    }
}



