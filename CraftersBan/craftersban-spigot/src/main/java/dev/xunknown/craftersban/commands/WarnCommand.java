package dev.xunknown.craftersban.commands;
import net.kyori.adventure.text.Component;
import com.google.inject.Inject;
import dev.xunknown.craftersban.api.PunishmentRepository;

import dev.xunknown.craftersban.CraftersBan;
import dev.xunknown.craftersban.api.models.PlayerData;
import dev.xunknown.craftersban.managers.MessageManager;
import dev.xunknown.craftersban.api.models.PunishmentType;

import java.util.Arrays;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class WarnCommand implements CommandExecutor {
    private final CraftersBan plugin;
    private final MessageManager messageManager;
    private final PunishmentRepository punishmentRepository;


    
    @Inject
    public WarnCommand(CraftersBan plugin) {
        this.plugin = plugin;
        this.messageManager = plugin.getMessageManager();
                this.punishmentRepository = plugin.getPunishmentRepository();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        boolean silent = false;
        int argOffset = 0;

        if (args.length > 0 && args[0].equalsIgnoreCase("-s") && sender.hasPermission("craftersban.silent")) {
            silent = true;
            argOffset = 1;
        }

        if (args.length - argOffset < 1) {
            messageManager.sendComponent(sender, "errors.usage-warn");
            return true;
        }

        if (!sender.hasPermission("craftersban.warn")) {
            messageManager.sendComponent(sender, "errors.no-permission");
            return true;
        }

        String targetName = args[argOffset];
        if (sender instanceof Player && sender.getName().equalsIgnoreCase(targetName)) {
            messageManager.sendComponent(sender, "errors.cannot-punish-self");
            return true;
        }

        Player targetOnline = Bukkit.getPlayerExact(targetName);
        UUID targetUUID;
        String actualTargetName = targetName;

        if (targetOnline != null) {
            targetUUID = targetOnline.getUniqueId();
            actualTargetName = targetOnline.getName();
        } else {
            PlayerData data = punishmentRepository.getPlayerData(targetName);
            if (data == null) {
                data = plugin.getUuidFetcher().fetch(targetName);
            }
            if (data == null) {
                messageManager.sendComponent(sender, "errors.player-not-found", "%craftersban_player%", targetName);
                return true;
            }
            targetUUID = data.getUuid();
            actualTargetName = data.getName();
        }

        if (plugin.isProtected(actualTargetName, sender)) {
            return true;
        }

        // Warns are always permanent — no duration argument is accepted
        int reasonStart = argOffset + 1;

        String reason = String.join(" ", Arrays.copyOfRange(args, reasonStart, args.length));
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

        dev.xunknown.craftersban.core.models.PunishmentImpl warn = new dev.xunknown.craftersban.core.models.PunishmentImpl();
        warn.setUuid(targetUUID);
        warn.setName(actualTargetName);
        warn.setType(PunishmentType.WARN);
        warn.setReason(reason);
        warn.setStaffUuid(getStaffUUID(sender));
        warn.setStaffName(sender.getName());
        warn.setServer(plugin.getConfigManager().getServerName());
        warn.setDuration(-1L); // warns are always permanent
        long now = System.currentTimeMillis();
        warn.setStart(now);
        warn.setEnd(-1L);
        warn.setActive(true);
        warn.setSilent(silent);
        // Calculate type-specific sequential ID before insert
        // WARNING: This is subject to a race condition if multiple warnings are issued
        // to the same player concurrently across the network. A robust solution would 
        // require atomic increments at the database level or synchronized blocks.
        int nextTypeId = punishmentRepository.countPlayerPunishments(targetUUID, PunishmentType.WARN) + 1;
        warn.setTypeId(nextTypeId);

        try {
            int generatedId = punishmentRepository.insert(warn);
            warn.setId(generatedId);
        } catch (Exception exception) {
            messageManager.sendComponent(sender, "errors.database-error");
            plugin.getLogger().severe("Error inserting warning: " + exception.getMessage());
            return true;
        }

        String durationText = messageManager.getRawString("duration.permanent");

        if (targetOnline != null && targetOnline.isOnline()) {
            messageManager.sendComponent(targetOnline, 
                "warn.player-notify",
                "%craftersban_id%", String.valueOf(warn.getTypeId()),
                "%craftersban_reason%", reason,
                "%craftersban_staff%", sender.getName(),
                "%craftersban_duration%", durationText
            );
        }

        messageManager.sendComponent(sender, 
            "warn.executor",
            "%craftersban_player%", actualTargetName,
            "%craftersban_reason%", reason,
            "%craftersban_id%", String.valueOf(warn.getTypeId()),
            "%craftersban_duration%", durationText
        );

        Component staffMessage = messageManager.getComponent(
            "warn.staff-notify",
            "%craftersban_player%", actualTargetName,
            "%craftersban_staff%", sender.getName(),
            "%craftersban_reason%", reason,
            "%craftersban_id%", String.valueOf(warn.getTypeId()),
            "%craftersban_server%", warn.getServer(),
            "%craftersban_server_online%", String.valueOf(Bukkit.getOnlinePlayers().size()),
            "%craftersban_duration%", durationText
        );

        String broadcastMessage = null;
        if (!silent) {
            broadcastMessage = messageManager.getRawString("warn.broadcast", "%craftersban_player%", actualTargetName, "%craftersban_reason%", reason, "%craftersban_duration%", durationText);
            Bukkit.broadcast(plugin.getMessageManager().parseComponent(broadcastMessage));
        }
        plugin.syncPunishmentApplied(warn, broadcastMessage, staffMessage, "craftersban.notify");

        for (Player online : Bukkit.getOnlinePlayers()) {
            if (online.hasPermission("craftersban.notify")) {
                if (!silent && online.equals(sender)) {
                    continue;
                }
                online.sendMessage(staffMessage);
            }
        }

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> plugin.getPunishmentLogger().log(warn));
        return true;
    }

    private UUID getStaffUUID(CommandSender sender) {
        if (sender instanceof Player) {
            return ((Player) sender).getUniqueId();
        }
        return UUID.fromString("00000000-0000-0000-0000-000000000000");
    }

}



