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
import dev.xunknown.craftersban.managers.GeoIpManager;
import dev.xunknown.craftersban.models.GeoData;

public class GeoIpCommand implements CommandExecutor {

    private final CraftersBan plugin;
    private final MessageManager messageManager;
    private final PunishmentRepository punishmentRepository;
    private final GeoIpManager geoIpManager;


    
    @Inject
    public GeoIpCommand(CraftersBan plugin) {
        this.plugin = plugin;
        this.messageManager = plugin.getMessageManager();
                this.punishmentRepository = plugin.getPunishmentRepository();
        this.geoIpManager = plugin.getGeoIpManager();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {

        // PASO 1 — Verificar args y permiso
        if (args.length < 1) {
            sender.sendMessage(messageManager.get("errors.usage-geoip"));
            return true;
        }

        if (!sender.hasPermission("craftersban.geoip")) {
            sender.sendMessage(messageManager.get("errors.no-permission"));
            return true;
        }

        // PASO 2 — Verificar que GeoIP está habilitado
        if (!geoIpManager.isEnabled()) {
            sender.sendMessage(messageManager.get("errors.geoip-disabled"));
            return true;
        }

        // PASO 3 — Obtener IP del jugador
        String targetName = args[0];
        String ip;

        Player online = Bukkit.getPlayerExact(targetName);
        if (online != null && online.getAddress() != null) {
            // Jugador está online: obtener IP directa
            ip = online.getAddress().getAddress().getHostAddress();
        } else {
            // Jugador está offline: resolver UUID y obtener última IP conocida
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
            ip = punishmentRepository.getLastKnownIp(data.getUuid());
            if (ip == null) {
                sender.sendMessage(messageManager.get("errors.ip-not-found",
                    "%craftersban_player%", targetName));
                return true;
            }
        }

        // PASO 4 — Consultar base de datos GeoIP (de forma asíncrona)
        final String finalIp = ip;
        final String finalTargetName = online != null ? online.getName() : targetName;
        
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            GeoData geo = geoIpManager.lookup(finalIp);
            
            // Volver al hilo principal para enviar el mensaje
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (geo == null) {
                    sender.sendMessage(messageManager.get("geoip.not-found",
                        "%craftersban_ip%", finalIp));
                } else {
                    // Enviar header
                    sender.sendMessage(messageManager.get("geoip.header",
                        "%craftersban_player%", finalTargetName,
                        "%craftersban_ip%", finalIp));
                    
                    // Enviar información geográfica
                    sender.sendMessage(messageManager.get("geoip.country",
                        "%craftersban_country%", geo.getCountryName(),
                        "%craftersban_country_code%", geo.getCountryCode()));
                    
                    if (geo.getCity() != null && !geo.getCity().isEmpty()) {
                        sender.sendMessage(messageManager.get("geoip.city",
                            "%craftersban_city%", geo.getCity()));
                    }
                    
                    // Información adicional si está disponible
                    if (geo.getTimezone() != null && !geo.getTimezone().isEmpty()) {
                        sender.sendMessage(messageManager.get("geoip.timezone",
                            "%craftersban_timezone%", geo.getTimezone()));
                    }
                    
                    if (geo.getAsn() != null && !geo.getAsn().isEmpty()) {
                        sender.sendMessage(messageManager.get("geoip.asn",
                            "%craftersban_asn%", geo.getAsn()));
                    }
                    
                    if (geo.getOrganization() != null && !geo.getOrganization().isEmpty()) {
                        sender.sendMessage(messageManager.get("geoip.organization",
                            "%craftersban_organization%", geo.getOrganization()));
                    }
                    
                    // Enviar footer
                    sender.sendMessage(messageManager.get("geoip.footer",
                        "%craftersban_player%", finalTargetName));
                }
            });
        });

        return true;
    }
}

