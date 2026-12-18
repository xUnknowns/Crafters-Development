package dev.xunknown.craftersban.commands;
import com.google.inject.Inject;
import dev.xunknown.craftersban.api.PunishmentRepository;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import dev.xunknown.craftersban.CraftersBan;
import dev.xunknown.craftersban.managers.MessageManager;
import dev.xunknown.craftersban.api.models.Punishment;
import dev.xunknown.craftersban.api.models.PlayerData;
import dev.xunknown.craftersban.utils.TimeFormatter;
import java.util.UUID;
import java.util.List;

public class HistoryCommand implements CommandExecutor {

    private final CraftersBan plugin;
    private final MessageManager messageManager;
    private final PunishmentRepository punishmentRepository;


    
    @Inject
    public HistoryCommand(CraftersBan plugin) {
        this.plugin = plugin;
        this.messageManager = plugin.getMessageManager();
                this.punishmentRepository = plugin.getPunishmentRepository();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {

        if (!dev.xunknown.craftersban.utils.CommandPermissions.has(sender, "craftersban.history")) {
            messageManager.sendComponent(sender, "errors.no-permission");
            return true;
        }

        if (args.length < 1) {
            messageManager.sendComponent(sender, "errors.usage-history");
            return true;
        }

        String targetNameCheck = args[0];
        if (!targetNameCheck.equalsIgnoreCase(sender.getName())
                && !dev.xunknown.craftersban.utils.CommandPermissions.has(sender, "craftersban.history.others")) {
            messageManager.sendComponent(sender, "errors.no-permission");
            return true;
        }

        // PASO 2 — Parsear página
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
                messageManager.sendComponent(sender, "errors.player-not-found",
                    "%craftersban_player%", targetName);
                return true;
            }
            targetUUID = data.getUuid();
            actualTargetName = data.getName();
        }

        // PASO 4 — Consultar DB
        try {
            int pageSize = 10;
            List<Punishment> history = punishmentRepository.getPlayerHistory(targetUUID, page, pageSize);
            int total = punishmentRepository.countPlayerHistory(targetUUID);
            int totalPages = (int) Math.ceil((double) total / pageSize);

            // PASO 5 — Mostrar resultados
            if (history.isEmpty()) {
                messageManager.sendComponent(sender, "history.empty",
                    "%craftersban_player%", actualTargetName);
                return true;
            }

            // Enviar header
            messageManager.sendComponent(sender, "history.header",
                "%craftersban_player%", actualTargetName,
                "%craftersban_page%", String.valueOf(page),
                "%craftersban_total%", String.valueOf(total));

            // Enviar cada entrada
            for (Punishment p : history) {
                String duration = p.isPermanent()
                    ? messageManager.getRawString("duration.permanent")
                    : TimeFormatter.formatDuration(p.getDuration());

                boolean revoked = p.getRemovedAt() != null && p.getRemovedAt() > 0L;
                String status;
                String context = "";
                if (revoked) {
                    status = messageManager.getRawString("history.revoked");
                    context = " <dark_gray>|</dark_gray> <gray>Revoked:</gray> <white>"
                        + TimeFormatter.formatDate(p.getRemovedAt()) + " "
                        + TimeFormatter.formatTime(p.getRemovedAt()) + "</white>";
                } else if (p.isActive()) {
                    status = messageManager.getRawString("history.active");
                } else if (p.isExpired()) {
                    status = messageManager.getRawString("history.expired");
                } else {
                    status = messageManager.getRawString("history.inactive");
                }

                String serverName = (p.getServer() != null && !p.getServer().isBlank())
                    ? p.getServer()
                    : plugin.getConfigManager().getServerName();
                String staffName = (p.getStaffName() != null && !p.getStaffName().isBlank())
                    ? p.getStaffName()
                    : "CONSOLE";
                String reason = (p.getReason() != null && !p.getReason().isBlank())
                    ? p.getReason()
                    : plugin.getConfigManager().getDefaultReason();

                messageManager.sendComponent(sender, "history.entry",
                    "%craftersban_sanction_id%", String.valueOf(p.getId()),
                    "%craftersban_id%", String.valueOf(p.getTypeId()),
                    "%craftersban_type%", p.getType().toString(),
                    "%craftersban_reason%", reason,
                    "%craftersban_duration%", duration,
                    "%craftersban_date%", TimeFormatter.formatDate(p.getStart()),
                    "%craftersban_time%", TimeFormatter.formatTime(p.getStart()),
                    "%craftersban_staff%", staffName,
                    "%craftersban_server%", serverName,
                    "%craftersban_status%", status,
                    "%craftersban_context%", context);
            }

            // Enviar footer
            messageManager.sendComponent(sender, "history.footer",
                "%craftersban_page%", String.valueOf(page),
                "%craftersban_total_pages%", String.valueOf(totalPages));

        } catch (Exception e) {
            messageManager.sendComponent(sender, "errors.database-error");
            plugin.getLogger().severe("Error querying history: " + e.getMessage());
        }

        return true;
    }
}

