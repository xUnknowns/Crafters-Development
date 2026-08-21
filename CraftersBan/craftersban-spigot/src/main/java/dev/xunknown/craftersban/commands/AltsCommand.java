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

import dev.xunknown.craftersban.api.PunishmentRepository;
import dev.xunknown.craftersban.api.models.PlayerData;
import java.util.UUID;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;

public class AltsCommand implements CommandExecutor {

    private final CraftersBan plugin;
    private final MessageManager messageManager;
    
    private final PunishmentRepository punishmentRepository;

        @Inject
    public AltsCommand(CraftersBan plugin) {
        this.plugin = plugin;
        this.messageManager = plugin.getMessageManager();
        this.punishmentRepository = plugin.getPunishmentRepository();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {

        // PASO 1 — Verificar args y permiso
        if (args.length < 1) {
            sender.sendMessage(messageManager.get("errors.usage-alts"));
            return true;
        }

        if (!sender.hasPermission("craftersban.alts")) {
            sender.sendMessage(messageManager.get("errors.no-permission"));
            return true;
        }

        // PASO 2 — Resolver objetivo (Regla G-3)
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

        // PASO 3 — Consultar IPs conocidas del objetivo
        try {
            List<String> knownIps = punishmentRepository.getKnownIps(targetUUID);
            if (knownIps.isEmpty()) {
                sender.sendMessage(messageManager.get("alts.no-ips",
                    "%craftersban_player%", actualTargetName));
                return true;
            }

            // PASO 4 — Para cada IP, buscar otros UUIDs
            Map<String, List<PlayerData>> altsByIp = new LinkedHashMap<>();
            int totalAlts = 0;

            for (String ip : knownIps) {
                List<PlayerData> alts = punishmentRepository.getPlayersFromIp(ip);
                // Filtrar para excluir al jugador objetivo
                alts.removeIf(alt -> alt.getUuid().equals(targetUUID));
                
                if (!alts.isEmpty()) {
                    altsByIp.put(ip, alts);
                    totalAlts += alts.size();
                }
            }

            // PASO 5 — Mostrar resultados
            if (altsByIp.isEmpty()) {
                sender.sendMessage(messageManager.get("alts.no-alts",
                    "%craftersban_player%", actualTargetName));
                return true;
            }

            // Enviar header
            sender.sendMessage(messageManager.get("alts.header",
                "%craftersban_player%", actualTargetName,
                "%craftersban_total%", String.valueOf(totalAlts)));

            // Mostrar resultados por IP
            for (Map.Entry<String, List<PlayerData>> entry : altsByIp.entrySet()) {
                String ip = entry.getKey();
                List<PlayerData> alts = entry.getValue();
                
                sender.sendMessage(messageManager.get("alts.ip-header",
                    "%craftersban_ip%", ip));
                
                for (PlayerData alt : alts) {
                    // Verificar si el alt tiene baneo activo
                    boolean isBanned = (punishmentRepository.getActivePunishment(alt.getUuid(), dev.xunknown.craftersban.api.models.PunishmentType.BAN) != null);
                    String banTag = isBanned ? messageManager.get("alts.banned-tag") : "";
                    
                    sender.sendMessage(messageManager.get("alts.entry",
                        "%craftersban_name%", alt.getName(),
                        "%craftersban_uuid%", alt.getUuid().toString(),
                        "%craftersban_ban_tag%", banTag));
                }
            }

            // Enviar footer
            sender.sendMessage(messageManager.get("alts.footer",
                "%craftersban_total_ips%", String.valueOf(altsByIp.size()),
                "%craftersban_total_alts%", String.valueOf(totalAlts)));

        } catch (Exception e) {
            sender.sendMessage(messageManager.get("errors.database-error"));
            plugin.getLogger().severe("Error querying alts: " + e.getMessage());
        }

        return true;
    }
}

