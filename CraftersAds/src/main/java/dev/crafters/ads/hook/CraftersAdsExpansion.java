package dev.crafters.ads.hook;

import dev.crafters.ads.CraftersAds;
import dev.crafters.ads.storage.AdRepository;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;
import org.jetbrains.annotations.NotNull;

public class CraftersAdsExpansion extends PlaceholderExpansion {

    private final CraftersAds plugin;
    private final AdRepository repository;

    public CraftersAdsExpansion(CraftersAds plugin, AdRepository repository) {
        this.plugin = plugin;
        this.repository = repository;
    }

    @Override
    public @NotNull String getIdentifier() {
        return "craftersads";
    }

    @Override
    public @NotNull String getAuthor() {
        return "CraftersDev";
    }

    @Override
    public @NotNull String getVersion() {
        return plugin.getDescription().getVersion();
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public String onRequest(OfflinePlayer player, @NotNull String params) {
        if (player == null) return "";

        if (params.equalsIgnoreCase("total_sent")) {
            return String.valueOf(repository.getTotalAdsByOwner(player.getUniqueId()));
        }

        // Additional placeholders like %craftersads_published_at% or others could go here if they depended on the player.
        // Usually those depend on the Ad itself, so they are replaced manually before sending, 
        // as implemented in BroadcastUtil.java.

        return null;
    }
}
