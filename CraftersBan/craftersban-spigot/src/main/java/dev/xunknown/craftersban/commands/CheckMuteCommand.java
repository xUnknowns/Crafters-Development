package dev.xunknown.craftersban.commands;
import com.google.inject.Inject;
import dev.xunknown.craftersban.api.PunishmentRepository;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import dev.xunknown.craftersban.CraftersBan;

import dev.xunknown.craftersban.managers.MessageManager;
import dev.xunknown.craftersban.api.models.Punishment;
import dev.xunknown.craftersban.api.models.PunishmentType;
import dev.xunknown.craftersban.api.models.PlayerData;
import dev.xunknown.craftersban.utils.TimeFormatter;
import java.util.UUID;

public class CheckMuteCommand implements CommandExecutor {

    private final CraftersBan plugin;
    private final MessageManager messageManager;
    
    private final PunishmentRepository punishmentRepository;


    
    @Inject
    public CheckMuteCommand(CraftersBan plugin) {
        this.plugin = plugin;
        this.messageManager = plugin.getMessageManager();
                        this.punishmentRepository = plugin.getPunishmentRepository();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {

        if (!sender.hasPermission("craftersban.checkmute") && !sender.hasPermission("craftersban.admin")) {
            messageManager.sendComponent(sender, "errors.no-permission");
            return true;
        }

        if (args.length < 1) {
            messageManager.sendComponent(sender, "errors.usage-checkmute");
            return true;
        }

        // PASO 2 — Determinar si es IP o nombre
        String targetArg = args[0];
        boolean isIp = targetArg.matches(
            "^((25[0-5]|2[0-4]\\d|[01]?\\d\\d?)\\.){3}(25[0-5]|2[0-4]\\d|[01]?\\d\\d?)$"
        );

        // PASO 3 — Buscar castigo activo
        Punishment active = null;

        if (isIp) {
            // Buscar por IP (MUTE o IPMUTE)
            active = punishmentRepository.getActivePunishmentByIp(targetArg, PunishmentType.IP_MUTE);
            if (active == null) {
                active = punishmentRepository.getActivePunishmentByIp(targetArg, PunishmentType.MUTE);
            }
        } else {
            // Buscar por UUID (MUTE o IPMUTE)
            Player targetOnline = Bukkit.getPlayerExact(targetArg);
            UUID targetUUID;

            if (targetOnline != null) {
                targetUUID = targetOnline.getUniqueId();
            } else {
                // Jugador está offline: buscar en base de datos
                PlayerData data = punishmentRepository.getPlayerData(targetArg);
                if (data == null) {
                    // No está en DB: consultar API de Mojang
                    data = plugin.getUuidFetcher().fetch(targetArg);
                }
                if (data == null) {
                    messageManager.sendComponent(sender, "errors.player-not-found",
                        "%craftersban_player%", targetArg);
                    return true;
                }
                targetUUID = data.getUuid();
            }

            active = punishmentRepository.getActivePunishment(targetUUID, PunishmentType.MUTE);
            if (active == null) {
                active = punishmentRepository.getActivePunishment(targetUUID, PunishmentType.IP_MUTE);
            }
        }

        // PASO 4 — Mostrar resultado
        if (active == null || !active.isActive()) {
            messageManager.sendComponent(sender, "checkmute.not-muted",
                "%craftersban_player%", targetArg);
        } else {
            // Enviar header
            messageManager.sendComponent(sender, "checkmute.header",
                "%craftersban_player%", active.getName());

            // Enviar detalles
            messageManager.sendComponent(sender, "checkmute.id",
                "%craftersban_id%", String.valueOf(active.getTypeId()));
            
            messageManager.sendComponent(sender, "checkmute.reason",
                "%craftersban_reason%", active.getReason());
            
            messageManager.sendComponent(sender, "checkmute.staff",
                "%craftersban_staff%", active.getStaffName());
            
            messageManager.sendComponent(sender, "checkmute.date",
                "%craftersban_date%", TimeFormatter.formatDate(active.getStart()),
                "%craftersban_time%", TimeFormatter.formatTime(active.getStart()));
            
            String duration = active.isPermanent() 
                ? messageManager.getRawString("duration.permanent")
                : TimeFormatter.formatDuration(active.getDuration());
            messageManager.sendComponent(sender, "checkmute.duration",
                "%craftersban_duration%", duration);
            
            String expires = active.isPermanent()
                ? messageManager.getRawString("duration.permanent")
                : TimeFormatter.formatDate(active.getEnd());
            messageManager.sendComponent(sender, "checkmute.expires",
                "%craftersban_expires%", expires);
            
            messageManager.sendComponent(sender, "checkmute.server",
                "%craftersban_server%", active.getServer());
        }

        return true;
    }
}

