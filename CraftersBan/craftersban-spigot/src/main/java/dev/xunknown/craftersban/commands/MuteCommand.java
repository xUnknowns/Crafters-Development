package dev.xunknown.craftersban.commands;
import com.google.inject.Inject;
import dev.xunknown.craftersban.api.PunishmentRepository;

import dev.xunknown.craftersban.CraftersBan;
import dev.xunknown.craftersban.api.models.PlayerData;

import dev.xunknown.craftersban.managers.MessageManager;
import dev.xunknown.craftersban.api.models.Punishment;
import dev.xunknown.craftersban.api.models.PunishmentType;
import dev.xunknown.craftersban.utils.DurationParser;
import java.util.Arrays;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class MuteCommand implements CommandExecutor {
    private final CraftersBan plugin;
    private final MessageManager messageManager;
    
    private final PunishmentRepository punishmentRepository;


    
    @Inject
    public MuteCommand(CraftersBan plugin) {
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
            sender.sendMessage(messageManager.get("errors.usage-mute"));
            return true;
        }

        if (!sender.hasPermission("craftersban.mute")) {
            sender.sendMessage(messageManager.get("errors.no-permission"));
            return true;
        }

        String targetName = args[argOffset];

        if (sender instanceof Player && sender.getName().equalsIgnoreCase(targetName)) {
            sender.sendMessage(messageManager.get("errors.cannot-punish-self"));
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
                sender.sendMessage(messageManager.get("errors.player-not-found", "%craftersban_player%", targetName));
                return true;
            }
            targetUUID = data.getUuid();
            actualTargetName = data.getName();
        }

        if (plugin.isProtected(actualTargetName, sender)) {
            return true;
        }

        Punishment existingMute = punishmentRepository.getActivePunishment(targetUUID, PunishmentType.MUTE);
        if (existingMute != null && existingMute.isActive()) {
            sender.sendMessage(messageManager.get("errors.already-muted"));
            return true;
        }

        String durationArg = (args.length - argOffset >= 2) ? args[argOffset + 1] : null;
        long duration = -1L;
        int reasonStart = argOffset + 1;
        if (durationArg != null) {
            long parsed = DurationParser.parse(durationArg);
            if (parsed != -2L) {
                duration = parsed;
                reasonStart = argOffset + 2;
            }
        }

        if (duration == -1L && !sender.hasPermission("craftersban.mute.permanent")) {
            sender.sendMessage(messageManager.get("errors.no-permanent-permission"));
            return true;
        }

        String reason = String.join(" ", Arrays.copyOfRange(args, reasonStart, args.length));
        if (reason.matches("\\[\\d+\\]")) {
            int quickId = Integer.parseInt(reason.replaceAll("[\\[\\]]", ""));
            String quickReason = plugin.getConfigManager().getQuickReason(quickId);
            if (quickReason != null) {
                reason = quickReason;
            } else {
                sender.sendMessage(messageManager.get("errors.quick-reason-not-found", "%craftersban_id%", String.valueOf(quickId)));
                return true;
            }
        }
        if (reason.isEmpty()) {
            reason = plugin.getConfigManager().getDefaultReason();
        }

        dev.xunknown.craftersban.core.models.PunishmentImpl mute = new dev.xunknown.craftersban.core.models.PunishmentImpl();
        mute.setUuid(targetUUID);
        mute.setName(actualTargetName);
        mute.setType(PunishmentType.MUTE);
        mute.setReason(reason);
        mute.setStaffUuid(getStaffUUID(sender));
        mute.setStaffName(sender.getName());
        mute.setServer(plugin.getConfigManager().getServerName());
        mute.setDuration(duration);
        mute.setStart(System.currentTimeMillis());
        mute.setEnd(duration == -1L ? -1L : mute.getStart() + duration);
        mute.setActive(true);
        mute.setSilent(silent);

        // Calculate type-specific sequential ID before insert
        int nextTypeId = punishmentRepository.countPlayerPunishments(targetUUID, PunishmentType.MUTE) + 1;
        mute.setTypeId(nextTypeId);

        try {
            int generatedId = punishmentRepository.insert(mute);
            mute.setId(generatedId);
        } catch (Exception exception) {
            sender.sendMessage(messageManager.get("errors.database-error"));
            plugin.getLogger().severe("Error inserting mute: " + exception.getMessage());
            return true;
        }

        
        String durationText = duration == -1L ? messageManager.get("duration.permanent") : DurationParser.formatDuration(duration);
        if (targetOnline != null && targetOnline.isOnline()) {
            targetOnline.sendMessage(messageManager.get(
                "mute.player-notify",
                "%craftersban_id%", String.valueOf(mute.getTypeId()),
                "%craftersban_reason%", reason,
                "%craftersban_duration%", durationText,
                "%craftersban_staff%", sender.getName()
            ));
        }

        sender.sendMessage(messageManager.get(
            "mute.executor",
            "%craftersban_player%", actualTargetName,
            "%craftersban_reason%", reason,
            "%craftersban_duration%", durationText,
            "%craftersban_id%", String.valueOf(mute.getTypeId())
        ));

        String staffMessage = messageManager.get(
            "mute.staff-notify",
            "%craftersban_player%", actualTargetName,
            "%craftersban_staff%", sender.getName(),
            "%craftersban_reason%", reason,
            "%craftersban_duration%", durationText,
            "%craftersban_id%", String.valueOf(mute.getTypeId()),
            "%craftersban_server%", mute.getServer(),
            "%craftersban_server_online%", String.valueOf(Bukkit.getOnlinePlayers().size())
        );

        String broadcastMessage = null;
        if (!silent) {
            broadcastMessage = messageManager.get("mute.broadcast", "%craftersban_player%", actualTargetName, "%craftersban_reason%", reason);
            Bukkit.broadcast(plugin.getMessageManager().parseComponent(broadcastMessage));
        }
        plugin.syncPunishmentApplied(mute, broadcastMessage, staffMessage, "craftersban.notify");

        for (Player online : Bukkit.getOnlinePlayers()) {
            if (online.hasPermission("craftersban.notify")) {
                if (!silent && online.equals(sender)) {
                    continue;
                }
                online.sendMessage(staffMessage);
            }
        }

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> plugin.getPunishmentLogger().log(mute));
        return true;
    }

    private UUID getStaffUUID(CommandSender sender) {
        if (sender instanceof Player) {
            return ((Player) sender).getUniqueId();
        }
        return UUID.fromString("00000000-0000-0000-0000-000000000000");
    }
}


