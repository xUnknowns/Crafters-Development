package dev.xunknown.craftersban.commands;
import com.google.inject.Inject;
import dev.xunknown.craftersban.api.PunishmentRepository;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import dev.xunknown.craftersban.CraftersBan;
import dev.xunknown.craftersban.managers.MessageManager;
import dev.xunknown.craftersban.api.models.Punishment;
import dev.xunknown.craftersban.api.models.PunishmentType;
import dev.xunknown.craftersban.utils.TimeFormatter;
import java.util.List;

public class WarnListCommand implements CommandExecutor {

    private final CraftersBan plugin;
    private final MessageManager messageManager;
    private final PunishmentRepository punishmentRepository;


    
    @Inject
    public WarnListCommand(CraftersBan plugin) {
        this.plugin = plugin;
        this.messageManager = plugin.getMessageManager();
                this.punishmentRepository = plugin.getPunishmentRepository();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {

        // PASO 1 — Verificar permiso
        if (!dev.xunknown.craftersban.utils.CommandPermissions.has(sender, "craftersban.warnlist")) {
            messageManager.sendComponent(sender, "errors.no-permission");
            return true;
        }

        // PASO 2 — Parsear página
        int page = 1;
        if (args.length > 0 && args[0].matches("\\d+")) {
            page = Math.max(1, Integer.parseInt(args[0]));
        }

        // PASO 3 — Consultar DB
        try {
            int pageSize = 10;
            List<Punishment> actives = punishmentRepository.getActivePunishments(PunishmentType.WARN, page, pageSize);
            int total = punishmentRepository.countActivePunishments(PunishmentType.WARN);
            int totalPages = (int) Math.ceil((double) total / pageSize);

            // PASO 4 — Mostrar resultados
            if (actives.isEmpty()) {
                messageManager.sendComponent(sender, "warnlist.empty");
                return true;
            }

            // Enviar header
            messageManager.sendComponent(sender, "warnlist.header",
                "%craftersban_total%", String.valueOf(total));

            // Enviar cada entrada
            for (Punishment p : actives) {
                messageManager.sendComponent(sender, "warnlist.entry",
                    "%craftersban_player%", p.getName(),
                    "%craftersban_reason%", p.getReason(),
                    "%craftersban_staff%", p.getStaffName(),
                    "%craftersban_date%", TimeFormatter.formatDate(p.getStart()),
                    "%craftersban_id%", String.valueOf(p.getTypeId()));
            }

            // Enviar footer
            messageManager.sendComponent(sender, "warnlist.footer",
                "%craftersban_page%", String.valueOf(page),
                "%craftersban_total_pages%", String.valueOf(totalPages));

        } catch (Exception e) {
            messageManager.sendComponent(sender, "errors.database-error");
            plugin.getLogger().severe("Failed to query warnlist: " + e.getMessage());
        }

        return true;
    }
}

