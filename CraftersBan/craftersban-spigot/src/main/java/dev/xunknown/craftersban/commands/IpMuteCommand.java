package dev.xunknown.craftersban.commands;
import net.kyori.adventure.text.Component;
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

public class IpMuteCommand implements CommandExecutor {
    private final CraftersBan plugin;
    private final MessageManager messageManager;
    
    private final PunishmentRepository punishmentRepository;


    
    @Inject
    public IpMuteCommand(CraftersBan plugin) {
        this.plugin = plugin;
        this.messageManager = plugin.getMessageManager();
                        this.punishmentRepository = plugin.getPunishmentRepository();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!dev.xunknown.craftersban.utils.CommandPermissions.has(sender, "craftersban.ipmute", "craftersban.mute.ip")) {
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
            messageManager.sendComponent(sender, "errors.usage-ipmute");
            return true;
        }


        final String targetArg = args[argOffset];

        if (sender.getName().equalsIgnoreCase(targetArg)) {
            messageManager.send(sender, "errors.cannot-punish-self");
            return true;
        }


        String targetIp;
        String targetName;
        UUID targetUUID;
        boolean isIpLiteral = targetArg.matches(
            "^((25[0-5]|2[0-4]\\d|[01]?\\d\\d?)\\.){3}(25[0-5]|2[0-4]\\d|[01]?\\d\\d?)$"
        );

        if (isIpLiteral) {
            targetIp = targetArg;
            targetName = targetArg;
            targetUUID = UUID.fromString("00000000-0000-0000-0000-000000000000");
        } else {
            Player targetOnline = Bukkit.getPlayerExact(targetArg);
            String resolvedName = targetArg;

            if (targetOnline != null) {
                targetUUID = targetOnline.getUniqueId();
                resolvedName = targetOnline.getName();
            } else {
                PlayerData data = punishmentRepository.getPlayerData(targetArg);
                if (data == null) {
                    data = plugin.getUuidFetcher().fetch(targetArg);
                }
                if (data == null) {
                    messageManager.sendComponent(sender, "errors.player-not-found", "%craftersban_player%", targetArg);
                    return true;
                }
                targetUUID = data.getUuid();
                resolvedName = data.getName();
            }

            Player online = Bukkit.getPlayerExact(resolvedName);
            if (online != null && online.getAddress() != null) {
                targetIp = online.getAddress().getAddress().getHostAddress();
            } else {
                targetIp = punishmentRepository.getLastKnownIp(targetUUID);
            }
            if (targetIp == null) {
                messageManager.sendComponent(sender, "errors.ip-not-found", "%craftersban_player%", resolvedName);
                return true;
            }

            targetName = resolvedName;
        }

        if (!isIpLiteral && plugin.isProtected(targetName, sender)) {
            return true;
        }

        Punishment existingIpMute = punishmentRepository.getActivePunishmentByIp(targetIp, PunishmentType.IP_MUTE);
        if (existingIpMute != null && existingIpMute.isActive()) {
            messageManager.sendComponent(sender, "errors.already-muted");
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

        if (duration == -1L && !dev.xunknown.craftersban.utils.CommandPermissions.has(sender, "craftersban.mute.permanent")) {
            messageManager.sendComponent(sender, "errors.no-permanent-permission");
            return true;
        }

        if (duration > 0L) {
            long maxDurationMs = plugin.getConfigManager().getMaxDurationMs();
            if (maxDurationMs > 0L && duration > maxDurationMs
                    && !dev.xunknown.craftersban.utils.CommandPermissions.has(sender, "craftersban.bypass.maxduration")) {
                messageManager.sendComponent(sender, "errors.duration-too-long",
                    "%craftersban_max_duration%", dev.xunknown.craftersban.utils.TimeFormatter.formatDuration(maxDurationMs));
                return true;
            }
        }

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

        dev.xunknown.craftersban.core.models.PunishmentImpl mute = new dev.xunknown.craftersban.core.models.PunishmentImpl();
        mute.setUuid(targetUUID);
        mute.setName(targetName);
        mute.setIp(targetIp);
        mute.setType(PunishmentType.IP_MUTE);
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
        int nextTypeId = punishmentRepository.getNextTypeId(PunishmentType.IP_MUTE, duration == -1L);
        mute.setTypeId(nextTypeId);

        try {
            int generatedId = punishmentRepository.insert(mute);
            mute.setId(generatedId);
        } catch (Exception exception) {
            messageManager.sendComponent(sender, "errors.database-error");
            plugin.getLogger().severe("Error inserting IP mute: " + exception.getMessage());
            return true;
        }

                if (!isIpLiteral) {
                    }

        String durationText = duration == -1L 
            ? (messageManager.getRawString("duration.permanent") != null ? messageManager.getRawString("duration.permanent") : "Permanent") 
            : DurationParser.formatDuration(duration);
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (online.getAddress() == null) {
                continue;
            }
            String onlineIp = online.getAddress().getAddress().getHostAddress();
            if (onlineIp.equals(targetIp)) {
                messageManager.sendComponent(online, 
                    "ipmute.player-notify",
                    "%craftersban_reason%", reason,
                    "%craftersban_duration%", durationText,
                    "%craftersban_staff%", sender.getName()
                );
            }
        }

        String targetDisplay = isIpLiteral ? targetIp : targetName;
        messageManager.sendComponent(sender, 
            "ipmute.executor",
            "%craftersban_player%", targetDisplay,
            "%craftersban_target%", targetDisplay,
            "%craftersban_ip%", targetIp,
            "%craftersban_reason%", reason,
            "%craftersban_duration%", durationText,
            "%craftersban_id%", String.valueOf(mute.getTypeId())
        );

        Component staffMessage = messageManager.getComponent(
            "ipmute.staff-notify",
            "%craftersban_player%", targetDisplay,
            "%craftersban_target%", targetDisplay,
            "%craftersban_ip%", targetIp,
            "%craftersban_staff%", sender.getName(),
            "%craftersban_reason%", reason,
            "%craftersban_duration%", durationText,
            "%craftersban_id%", String.valueOf(mute.getTypeId()),
            "%craftersban_server%", mute.getServer(),
            "%craftersban_server_online%", String.valueOf(Bukkit.getOnlinePlayers().size())
        );

        messageManager.broadcastLocal(
            "ipmute.broadcast",
            silent,
            "%craftersban_player%", targetDisplay,
            "%craftersban_target%", targetDisplay,
            "%craftersban_ip%", targetIp,
            "%craftersban_staff%", sender.getName(),
            "%craftersban_reason%", reason,
            "%craftersban_duration%", durationText,
            "%craftersban_id%", String.valueOf(mute.getTypeId()),
            "%craftersban_server%", mute.getServer()
        );
        String broadcastMessage = messageManager.buildProxyBroadcast(
            "ipmute.proxy-broadcast",
            silent,
            "%craftersban_player%", targetDisplay,
            "%craftersban_target%", targetDisplay,
            "%craftersban_ip%", targetIp,
            "%craftersban_staff%", sender.getName(),
            "%craftersban_reason%", reason,
            "%craftersban_duration%", durationText,
            "%craftersban_id%", String.valueOf(mute.getTypeId()),
            "%craftersban_server%", mute.getServer()
        );
        plugin.syncPunishmentApplied(mute, broadcastMessage, staffMessage, "craftersban.notify");

        for (Player online : Bukkit.getOnlinePlayers()) {
            if (dev.xunknown.craftersban.utils.CommandPermissions.has(online, "craftersban.notify")) {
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



