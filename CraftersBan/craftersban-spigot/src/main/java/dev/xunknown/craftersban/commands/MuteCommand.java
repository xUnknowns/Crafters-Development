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
        if (!dev.xunknown.craftersban.utils.CommandPermissions.has(sender, "craftersban.mute")) {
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
            messageManager.sendComponent(sender, "errors.usage-mute");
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

        Punishment existingMute = punishmentRepository.getActivePunishment(targetUUID, PunishmentType.MUTE);
        if (existingMute != null && existingMute.isActive()) {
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
        int nextTypeId = punishmentRepository.getNextTypeId(PunishmentType.MUTE, duration == -1L);
        mute.setTypeId(nextTypeId);

        try {
            int generatedId = punishmentRepository.insert(mute);
            mute.setId(generatedId);
        } catch (Exception exception) {
            messageManager.sendComponent(sender, "errors.database-error");
            plugin.getLogger().severe("Error inserting mute: " + exception.getMessage());
            return true;
        }

        
        String durationText = duration == -1L ? messageManager.getRawString("duration.permanent") : DurationParser.formatDuration(duration);
        if (targetOnline != null && targetOnline.isOnline()) {
            messageManager.sendComponent(targetOnline, 
                "mute.player-notify",
                "%craftersban_id%", String.valueOf(mute.getTypeId()),
                "%craftersban_reason%", reason,
                "%craftersban_duration%", durationText,
                "%craftersban_staff%", sender.getName()
            );
        }

        messageManager.sendComponent(sender, 
            "mute.executor",
            "%craftersban_player%", actualTargetName,
            "%craftersban_reason%", reason,
            "%craftersban_duration%", durationText,
            "%craftersban_id%", String.valueOf(mute.getTypeId())
        );

        Component staffMessage = messageManager.getComponent(
            "mute.staff-notify",
            "%craftersban_player%", actualTargetName,
            "%craftersban_staff%", sender.getName(),
            "%craftersban_reason%", reason,
            "%craftersban_duration%", durationText,
            "%craftersban_id%", String.valueOf(mute.getTypeId()),
            "%craftersban_server%", mute.getServer(),
            "%craftersban_server_online%", String.valueOf(Bukkit.getOnlinePlayers().size())
        );

        messageManager.broadcastLocal(
            "mute.broadcast",
            silent,
            "%craftersban_player%", actualTargetName,
            "%craftersban_staff%", sender.getName(),
            "%craftersban_reason%", reason,
            "%craftersban_duration%", durationText,
            "%craftersban_id%", String.valueOf(mute.getTypeId()),
            "%craftersban_server%", mute.getServer()
        );
        String broadcastMessage = messageManager.buildProxyBroadcast(
            "mute.proxy-broadcast",
            silent,
            "%craftersban_player%", actualTargetName,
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



