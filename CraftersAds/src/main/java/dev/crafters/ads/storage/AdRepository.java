package dev.crafters.ads.storage;

import dev.crafters.ads.model.Ad;
import java.util.List;
import java.util.UUID;

public interface AdRepository {
    void initialize();
    void close();
    void saveAd(Ad ad);
    void updateAd(Ad ad);
    Ad getAd(String id);
    List<Ad> getActiveAds();
    List<Ad> getAllAds();
    List<Ad> getAdsByOwner(UUID owner, int page, int pageSize);
    int getTotalAdsByOwner(UUID owner);
    void cancelAllAds();

    void mutePlayer(UUID uuid, long expiresAt, String reason);
    void unmutePlayer(UUID uuid);
    dev.crafters.ads.model.Mute getMute(UUID uuid);
}
