package dev.crafters.ads.manager;

import dev.crafters.ads.CraftersAds;
import dev.crafters.ads.model.Ad;
import dev.crafters.ads.model.AdSession;
import dev.crafters.ads.model.AdStatus;
import dev.crafters.ads.storage.AdRepository;
import dev.crafters.ads.util.BroadcastUtil;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.entity.Player;
import org.bukkit.plugin.RegisteredServiceProvider;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class AdManager {

    private final CraftersAds plugin;
    private final AdRepository repository;
    private Economy econ = null;
    
    private final Map<UUID, AdSession> activeSessions = new HashMap<>();

    public AdManager(CraftersAds plugin, AdRepository repository) {
        this.plugin = plugin;
        this.repository = repository;
        setupEconomy();
    }

    private boolean setupEconomy() {
        if (plugin.getServer().getPluginManager().getPlugin("Vault") == null) {
            return false;
        }
        RegisteredServiceProvider<Economy> rsp = plugin.getServer().getServicesManager().getRegistration(Economy.class);
        if (rsp == null) {
            return false;
        }
        econ = rsp.getProvider();
        return econ != null;
    }

    public AdSession getOrCreateSession(UUID uuid) {
        return activeSessions.computeIfAbsent(uuid, AdSession::new);
    }

    public AdSession getSession(UUID uuid) {
        return activeSessions.get(uuid);
    }

    public void removeSession(UUID uuid) {
        activeSessions.remove(uuid);
    }

    public void createAndPublish(Player player, AdSession session) {
        if (!session.isComplete()) return;

        String tierName = session.getTier();
        double price = plugin.getConfig().getDouble("tiers." + tierName + ".price", 0.0);

        if (econ != null && price > 0) {
            if (!econ.has(player, price)) {
                String msg = plugin.getConfig().getString("messages.errors.insufficient-funds", "<red>Insufficient funds.")
                        .replace("%price%", String.valueOf(price));
                player.sendMessage(MiniMessage.miniMessage().deserialize(msg));
                return;
            }
            econ.withdrawPlayer(player, price);
        }

        // Create Ad
        long now = System.currentTimeMillis();
        // Parse duration (e.g. "1h", "30m") - simplified for this implementation
        long durationMs = parseDuration(session.getDurationRaw());
        
        Ad ad = new Ad(
                UUID.randomUUID().toString(),
                player.getUniqueId(),
                session.getMessage(),
                session.getTier(),
                session.getColor(),
                session.getTitle(),
                session.isDiscord(),
                now,
                now + durationMs,
                AdStatus.ACTIVE
        );

        // Save to DB
        repository.saveAd(ad);

        // Remove session
        removeSession(player.getUniqueId());

        // Publish
        BroadcastUtil.broadcastAd(plugin, ad);

        // Success message
        String msg = plugin.getConfig().getString("messages.success.published", "<green>Ad published!")
                .replace("%price%", String.valueOf(price));
        player.sendMessage(MiniMessage.miniMessage().deserialize(msg));
    }

    public void cancelAd(Player player, String adId) {
        Ad ad = repository.getAd(adId);
        if (ad == null || !ad.getOwner().equals(player.getUniqueId()) || ad.getStatus() != AdStatus.ACTIVE) {
            String msg = plugin.getConfig().getString("messages.errors.cannot-cancel", "<red>Cannot cancel this ad.");
            player.sendMessage(MiniMessage.miniMessage().deserialize(msg));
            return;
        }

        ad.setStatus(AdStatus.CANCELLED);
        repository.updateAd(ad);

        String msg = plugin.getConfig().getString("messages.success.cancelled", "<yellow>Ad cancelled.");
        player.sendMessage(MiniMessage.miniMessage().deserialize(msg));
    }

    private long parseDuration(String raw) {
        if (raw == null || raw.isEmpty()) return 3600000; // 1h default
        long multiplier = 1000; // default seconds
        if (raw.endsWith("m")) multiplier = 60000;
        else if (raw.endsWith("h")) multiplier = 3600000;
        else if (raw.endsWith("d")) multiplier = 86400000;
        
        try {
            String num = raw.replaceAll("[^0-9]", "");
            return Long.parseLong(num) * multiplier;
        } catch (Exception e) {
            return 3600000;
        }
    }
}
