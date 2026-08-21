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
import dev.xunknown.craftersban.api.PunishmentRepository;
import dev.xunknown.craftersban.api.models.Punishment;
import dev.xunknown.craftersban.api.models.PunishmentType;
import dev.xunknown.craftersban.api.models.PlayerData;
import dev.xunknown.craftersban.utils.TimeFormatter;
import java.util.UUID;
import java.util.List;

public class CheckWarnCommand implements CommandExecutor {

    private final CraftersBan plugin;
    private final MessageManager messageManager;
    private final PunishmentRepository punishmentRepository;


    
    @Inject
    public CheckWarnCommand(CraftersBan plugin) {
        this.plugin = plugin;
        this.messageManager = plugin.getMessageManager();
                this.punishmentRepository = plugin.getPunishmentRepository();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {

        // PASO 1 — Verificar args y permiso
        if (args.length < 1) {
            sender.sendMessage(messageManager.get("errors.usage-checkwarn"));
            return true;
        }

        if (!sender.hasPermission("craftersban.checkwarn")) {
            sender.sendMessage(messageManager.get("errors.no-permission"));
            return true;
        }

        // PASO 2 — Parsear página (opcional)
        int page = 1;
        if (args.length > 1 && args[1].matches("\\d+")) {
            page = Math.max(1, Integer.parseInt(args[1]));
        }

        // PASO 3 — Resolver jugador (Regla G-3)
        String targetName = args[0];
        Player targetOnline = Bukkit.getPlayerExact(targetName);
        UUID targetUUID;
        String actualTargetName = targetName;

        if (targetOnline != null) {
            targetUUID = targetOnline.getUniqueId();
            actualTargetName = targetOnline.getName();
        } else {
            // Jugador está offline: buscar en base de datos
            PlayerData data = punishmentRepository.getPlayerData(targetName);
            if (data == null) {
                // No está en DB: consultar API de Mojang
                data = plugin.getUuidFetcher().fetch(targetName);
            }
            if (data == null) {
                sender.sendMessage(messageManager.get("errors.player-not-found",
                    "%craftersban_player%", targetName));
                return true;
            }
            targetUUID = data.getUuid();
            actualTargetName = data.getName();
        }

        // PASO 4 — Consultar DB
        try {
            int pageSize = 10;
            int offset = (page - 1) * pageSize;
            List<Punishment> warns = punishmentRepository.getPlayerPunishments(targetUUID, PunishmentType.WARN, pageSize, offset);
            int total = punishmentRepository.countPlayerPunishments(targetUUID, PunishmentType.WARN);
            int totalPages = (int) Math.ceil((double) total / pageSize);

            // PASO 5 — Mostrar resultados
            if (warns.isEmpty()) {
                sender.sendMessage(messageManager.get("checkwarn.not-warned",
                    "%craftersban_player%", actualTargetName));
                return true;
            }

            // Enviar header
            sender.sendMessage(messageManager.get("checkwarn.header",
                "%craftersban_player%", actualTargetName,
                "%craftersban_total%", String.valueOf(total)));

            // Enviar cada entrada
            for (Punishment p : warns) {
                sender.sendMessage(messageManager.get("checkwarn.entry",
                    "%craftersban_id%", String.valueOf(p.getTypeId()),
                    "%craftersban_reason%", p.getReason(),
                    "%craftersban_staff%", p.getStaffName(),
                    "%craftersban_date%", TimeFormatter.formatDate(p.getStart())));
            }

            // Enviar footer si hay múltiples páginas
            if (totalPages > 1) {
                sender.sendMessage(messageManager.get("checkwarn.footer",
                    "%craftersban_page%", String.valueOf(page),
                    "%craftersban_total_pages%", String.valueOf(totalPages)));
            }

        } catch (Exception e) {
            sender.sendMessage(messageManager.get("errors.database-error"));
            plugin.getLogger().severe("Error al consultar checkwarn: " + e.getMessage());
        }

        return true;
    }
}

