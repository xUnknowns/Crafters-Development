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

public class CheckBanCommand implements CommandExecutor {

    private final CraftersBan plugin;
    private final MessageManager messageManager;
    
    private final PunishmentRepository punishmentRepository;


    
    @Inject
    public CheckBanCommand(CraftersBan plugin) {
        this.plugin = plugin;
        this.messageManager = plugin.getMessageManager();
                        this.punishmentRepository = plugin.getPunishmentRepository();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {

        if (!dev.xunknown.craftersban.utils.CommandPermissions.has(sender, "craftersban.checkban")) {
            messageManager.sendComponent(sender, "errors.no-permission");
            return true;
        }

        if (args.length < 1) {
            messageManager.sendComponent(sender, "errors.usage-checkban");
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
            // Para /checkban: puede ser nombre o IP
            active = punishmentRepository.getActivePunishmentByIp(targetArg, PunishmentType.IP_BAN);
            if (active == null) {
                active = punishmentRepository.getActivePunishmentByIp(targetArg, PunishmentType.BAN);
            }
        } else {
            // Resolver jugador (Regla G-3)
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

            active = punishmentRepository.getActivePunishment(targetUUID, PunishmentType.BAN);
            if (active == null) {
                active = punishmentRepository.getActivePunishment(targetUUID, PunishmentType.IP_BAN);
            }
        }

        // PASO 4 — Mostrar resultado
        if (active == null || !active.isActive()) {
            messageManager.sendComponent(sender, "checkban.not-banned",
                "%craftersban_player%", targetArg);
        } else {
            // Enviar header
            messageManager.sendComponent(sender, "checkban.header",
                "%craftersban_player%", active.getName());

            // Enviar detalles
            messageManager.sendComponent(sender, "checkban.id",
                "%craftersban_id%", String.valueOf(active.getTypeId()));
            
            messageManager.sendComponent(sender, "checkban.reason",
                "%craftersban_reason%", active.getReason());
            
            messageManager.sendComponent(sender, "checkban.staff",
                "%craftersban_staff%", active.getStaffName());
            
            messageManager.sendComponent(sender, "checkban.date",
                "%craftersban_date%", TimeFormatter.formatDate(active.getStart()),
                "%craftersban_time%", TimeFormatter.formatTime(active.getStart()));
            
            String duration = active.isPermanent() 
                ? messageManager.getRawString("duration.permanent")
                : TimeFormatter.formatDuration(active.getDuration());
            messageManager.sendComponent(sender, "checkban.duration",
                "%craftersban_duration%", duration);
            
            String expires = active.isPermanent()
                ? messageManager.getRawString("duration.permanent")
                : TimeFormatter.formatDate(active.getEnd());
            messageManager.sendComponent(sender, "checkban.expires",
                "%craftersban_expires%", expires);
            
            messageManager.sendComponent(sender, "checkban.server",
                "%craftersban_server%", active.getServer());

            // Si el sender tiene craftersban.admin: mostrar también la IP
            if (dev.xunknown.craftersban.utils.CommandPermissions.has(sender, "craftersban.admin") && active.getIp() != null) {
                messageManager.sendComponent(sender, "checkban.ip",
                    "%craftersban_ip%", active.getIp());
            }
        }

        return true;
    }
}

